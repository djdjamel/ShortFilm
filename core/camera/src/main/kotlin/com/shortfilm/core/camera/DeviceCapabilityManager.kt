package com.shortfilm.core.camera

import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import android.util.Range
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.SessionConfig
import androidx.camera.core.UseCase
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.VideoCapture
import androidx.core.content.ContextCompat
import com.shortfilm.domain.model.DeviceCapabilities
import com.shortfilm.domain.model.HardwareProfileTier
import com.shortfilm.domain.model.LensZoomPreset
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.suspendCancellableCoroutine
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

internal object DeviceCapabilityResolver {

    fun resolveTier(
        supports4K: Boolean,
        supports60Fps: Boolean,
        supportsVideoStabilization: Boolean,
        minZoomRatio: Float
    ): HardwareProfileTier = when {
        supports4K && supports60Fps && (supportsVideoStabilization || minZoomRatio < 0.9f) ->
            HardwareProfileTier.PREMIUM
        supports4K || supports60Fps ->
            HardwareProfileTier.ADVANCED
        else ->
            HardwareProfileTier.STANDARD
    }

    fun supportsExact60Fps(ranges: Collection<Pair<Int, Int>>): Boolean =
        ranges.any { (lower, upper) -> lower == 60 && upper == 60 }

    fun selectCaptureFrameRate(
        prefer4K: Boolean,
        prefer60Fps: Boolean,
        supports1080p60Fps: Boolean,
        supports4K60Fps: Boolean
    ): Int = when {
        prefer60Fps && prefer4K && supports4K60Fps -> 60
        prefer60Fps && !prefer4K && supports1080p60Fps -> 60
        else -> 30
    }

    fun buildZoomPresets(minZoom: Float, maxZoom: Float): List<LensZoomPreset> {
        val candidates = mutableListOf<LensZoomPreset>()
        if (minZoom <= 0.75f) {
            val ultraWide = minZoom.coerceIn(0.5f, 0.7f)
            candidates += LensZoomPreset(
                label = "%.1fx".format(java.util.Locale.US, ultraWide),
                zoomRatio = ultraWide
            )
        }
        candidates += LensZoomPreset("1x", 1.0f.coerceIn(minZoom, maxZoom))
        if (maxZoom >= 2.0f) {
            candidates += LensZoomPreset("2x", 2.0f)
        }
        if (maxZoom >= 3.2f) {
            candidates += LensZoomPreset("3.2x", 3.2f)
        }
        if (maxZoom >= 5.0f) {
            candidates += LensZoomPreset("5x", 5.0f)
        }
        return candidates.distinctBy { it.label }
    }
}

@Singleton
class DeviceCapabilityManager @Inject constructor(
    @ApplicationContext private val context: Context
) {
    @Volatile
    private var cachedCapabilities: DeviceCapabilities? = null

    suspend fun queryCapabilities(forceRefresh: Boolean = false): DeviceCapabilities {
        cachedCapabilities?.takeIf { !forceRefresh }?.let { return it }

        val provider = awaitCameraProvider(context)
        val backInfo = provider.availableCameraInfos.firstOrNull { info ->
            runCatching {
                info.lensFacing == CameraSelector.LENS_FACING_BACK
            }.getOrDefault(false)
        } ?: provider.availableCameraInfos.firstOrNull()

        val hasFront = provider.availableCameraInfos.any { info ->
            runCatching { info.lensFacing == CameraSelector.LENS_FACING_FRONT }.getOrDefault(false)
        }

        var supports4K = false
        var supports1080p = true
        var supportsStabilization = false
        var supports1080p60Fps = false
        var supports4K60Fps = false
        var supportsHdr = false
        var minZoom = 1f
        var maxZoom = 4f

        if (backInfo != null) {
            val videoCaps = Recorder.getVideoCapabilities(backInfo)
            val dynamicRanges = videoCaps.supportedDynamicRanges
            supportsHdr = dynamicRanges.any { dr ->
                dr.bitDepth == DynamicRange.BIT_DEPTH_10_BIT &&
                    dr.encoding != DynamicRange.ENCODING_SDR &&
                    dr.encoding != DynamicRange.ENCODING_UNSPECIFIED
            }
            val supportedQualities = videoCaps.getSupportedQualities(DynamicRange.SDR)
            supports4K = Quality.UHD in supportedQualities
            supports1080p = Quality.FHD in supportedQualities || supports4K
            supportsStabilization = videoCaps.isStabilizationSupported

            backInfo.zoomState.value?.let { zs ->
                minZoom = zs.minZoomRatio
                maxZoom = zs.maxZoomRatio
            }

            supports1080p60Fps = if (Quality.FHD in supportedQualities) {
                probePipeline60FpsSupport(backInfo, Quality.FHD)
            } else {
                false
            }
            supports4K60Fps = if (supports4K) {
                probePipeline60FpsSupport(backInfo, Quality.UHD)
            } else {
                false
            }
        }

        val supports60Fps = supports1080p60Fps || supports4K60Fps
        val presets = DeviceCapabilityResolver.buildZoomPresets(minZoom, maxZoom)
        val tier = DeviceCapabilityResolver.resolveTier(
            supports4K = supports4K,
            supports60Fps = supports60Fps,
            supportsVideoStabilization = supportsStabilization,
            minZoomRatio = minZoom
        )

        val statFs = StatFs(context.filesDir.absolutePath)
        val freeMb = statFs.availableBytes / (1024L * 1024L)

        val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val thermalNominal = powerManager?.currentThermalStatus
            ?.let { it <= PowerManager.THERMAL_STATUS_MODERATE }
            ?: true

        val modelLabel = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}".trim()

        val result = DeviceCapabilities(
            deviceModel = modelLabel,
            tier = tier,
            supports4K = supports4K,
            supports1080p = supports1080p,
            supports60Fps = supports60Fps,
            supportsVideoStabilization = supportsStabilization,
            hasFrontCamera = hasFront,
            minZoomRatio = minZoom,
            maxZoomRatio = maxZoom,
            zoomPresets = presets,
            availableStorageMb = freeMb,
            isThermalNominal = thermalNominal,
            supportsHdr = supportsHdr,
            supports1080p60Fps = supports1080p60Fps,
            supports4K60Fps = supports4K60Fps
        )
        cachedCapabilities = result
        return result
    }

    /**
     * Vérifie que le pipeline réel [Preview + VideoCapture(quality) + ImageAnalysis] prend bien en
     * charge la cadence fixe `[60, 60]` via CameraX [SessionConfig] sur la caméra sélectionnée.
     * Utilise un sélecteur de qualité strict (sans fallback silencieux vers une résolution inférieure)
     * et retourne `false` en cas d'incertitude pour préserver le fallback 30 FPS.
     */
    private fun probePipeline60FpsSupport(cameraInfo: CameraInfo, quality: Quality): Boolean = runCatching {
        val recorder = Recorder.Builder()
            .setQualitySelector(QualitySelector.from(quality))
            .build()
        // Ne pas appeler setTargetFrameRate sur VideoCapture ici : CameraX SessionConfig.validateFrameRate()
        // lève IllegalArgumentException si un UseCase et SessionConfig fixent tous deux une plage FPS.
        val aspect16x9Selector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_16_9_FALLBACK_AUTO_STRATEGY)
            .build()
        val videoCapture = VideoCapture.Builder(recorder).build()
        val preview = Preview.Builder()
            .setResolutionSelector(aspect16x9Selector)
            .build()
        val analysis = ImageAnalysis.Builder()
            .setResolutionSelector(aspect16x9Selector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
        val useCases = listOf<UseCase>(preview, videoCapture, analysis)
        val baseSessionConfig = SessionConfig.Builder(useCases).build()
        val fps60SessionConfig = SessionConfig.Builder(useCases)
            .setFrameRateRange(Range(60, 60))
            .build()
        val supportedRanges = cameraInfo.getSupportedFrameRateRanges(baseSessionConfig)
            .map { it.lower to it.upper }
        cameraInfo.isSessionConfigSupported(fps60SessionConfig) &&
            DeviceCapabilityResolver.supportsExact60Fps(supportedRanges)
    }.getOrDefault(false)

    companion object {
        suspend fun awaitCameraProvider(context: Context): ProcessCameraProvider =
            suspendCancellableCoroutine { cont ->
                val future = ProcessCameraProvider.getInstance(context)
                future.addListener(
                    {
                        try {
                            cont.resume(future.get())
                        } catch (e: Exception) {
                            cont.resumeWithException(e)
                        }
                    },
                    ContextCompat.getMainExecutor(context)
                )
            }
    }
}
