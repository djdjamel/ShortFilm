package com.shortfilm.core.camera

import android.content.Context
import android.media.CamcorderProfile
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
import androidx.camera.core.DynamicRange
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.Quality
import androidx.camera.video.Recorder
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

    @OptIn(ExperimentalCamera2Interop::class)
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
        var supports60Fps = false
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

            val cameraId = runCatching { Camera2CameraInfo.from(backInfo).cameraId }.getOrNull()
            supports60Fps = cameraId?.let(::detectHardware60FpsSupport) ?: false
        }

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
            supportsHdr = supportsHdr
        )
        cachedCapabilities = result
        return result
    }

    @Suppress("DEPRECATION")
    private fun detectHardware60FpsSupport(cameraId: String): Boolean = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val highSpeed = CamcorderProfile.getAll(cameraId, CamcorderProfile.QUALITY_HIGH_SPEED_1080P)
                ?.videoProfiles
                ?.any { it.frameRate >= 60 } == true
            val standard1080 = CamcorderProfile.getAll(cameraId, CamcorderProfile.QUALITY_1080P)
                ?.videoProfiles
                ?.any { it.frameRate >= 60 } == true
            highSpeed || standard1080
        } else {
            val idInt = cameraId.toIntOrNull() ?: return@runCatching false
            CamcorderProfile.hasProfile(idInt, CamcorderProfile.QUALITY_HIGH_SPEED_1080P) &&
                CamcorderProfile.get(idInt, CamcorderProfile.QUALITY_HIGH_SPEED_1080P).videoFrameRate >= 60
        }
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
