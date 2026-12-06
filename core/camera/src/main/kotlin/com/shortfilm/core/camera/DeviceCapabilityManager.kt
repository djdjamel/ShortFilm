package com.shortfilm.core.camera

import android.content.Context
import android.hardware.camera2.CameraCharacteristics
import android.os.Build
import android.os.PowerManager
import android.os.StatFs
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.CameraSelector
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
        var minZoom = 1f
        var maxZoom = 4f

        if (backInfo != null) {
            val videoCaps = Recorder.getVideoCapabilities(backInfo)
            val dynamicRange = androidx.camera.core.DynamicRange.SDR
            val supportedQualities = videoCaps.getSupportedQualities(dynamicRange)
            supports4K = Quality.UHD in supportedQualities
            supports1080p = Quality.FHD in supportedQualities || supports4K
            supportsStabilization = videoCaps.isStabilizationSupported

            backInfo.zoomState.value?.let { zs ->
                minZoom = zs.minZoomRatio
                maxZoom = zs.maxZoomRatio
            }

            val fpsRanges = runCatching {
                Camera2CameraInfo.from(backInfo)
                    .getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
            }.getOrNull()
            supports60Fps = fpsRanges?.any { range -> range.upper >= 60 } == true
        }

        val presets = buildZoomPresets(minZoom, maxZoom)
        val tier = when {
            supports4K && supports60Fps && (supportsStabilization || minZoom < 0.9f) -> HardwareProfileTier.PREMIUM
            supports4K || supports60Fps -> HardwareProfileTier.ADVANCED
            else -> HardwareProfileTier.STANDARD
        }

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
            isThermalNominal = thermalNominal
        )
        cachedCapabilities = result
        return result
    }

    private fun buildZoomPresets(minZoom: Float, maxZoom: Float): List<LensZoomPreset> {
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
