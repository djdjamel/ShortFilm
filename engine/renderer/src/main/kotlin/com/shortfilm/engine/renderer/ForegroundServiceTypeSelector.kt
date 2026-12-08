package com.shortfilm.engine.renderer

import android.annotation.SuppressLint
import android.content.pm.ServiceInfo

/**
 * Resolves the active foreground service type passed to `ServiceCompat.startForeground()`
 * in strict alignment with the merged manifest declaration (`dataSync|mediaProcessing`):
 * - API 35/36+ (Android 15/16): `FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING`
 * - API 29..34 (Android 10..14): `FOREGROUND_SERVICE_TYPE_DATA_SYNC`
 */
object ForegroundServiceTypeSelector {
    const val TYPE_DATA_SYNC: Int = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
    @SuppressLint("InlinedApi")
    const val TYPE_MEDIA_PROCESSING: Int = ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING

    fun resolveForegroundServiceType(sdkInt: Int): Int =
        if (sdkInt >= 35) TYPE_MEDIA_PROCESSING else TYPE_DATA_SYNC
}
