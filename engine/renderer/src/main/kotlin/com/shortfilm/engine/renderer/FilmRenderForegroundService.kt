package com.shortfilm.engine.renderer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.shortfilm.domain.model.ColorGradingProfile
import com.shortfilm.domain.model.SpeedProfile
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class FilmRenderForegroundService : Service() {

    @Inject
    lateinit var renderEngine: FilmRenderEngine

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var notificationObserverJob: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL -> {
                renderEngine.cancelActiveRender()
                stopForegroundSafely()
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START -> {
                val projectId = intent.getStringExtra(EXTRA_PROJECT_ID) ?: run {
                    stopSelf()
                    return START_NOT_STICKY
                }
                val optionsJson = intent.getStringExtra(EXTRA_OPTIONS_JSON)
                val options = if (!optionsJson.isNullOrBlank()) {
                    RenderRequestOptionsCodec.decodeOrDefault(optionsJson)
                } else {
                    val gradingId = intent.getStringExtra(EXTRA_COLOR_GRADING)
                    val keepAudio = intent.getBooleanExtra(EXTRA_KEEP_AUDIO, false)
                    val showTitle = intent.getBooleanExtra(EXTRA_SHOW_TITLE, true)
                    val shortEdge = intent.getIntExtra(EXTRA_SHORT_EDGE, 1080)
                    val multiVersion = intent.getBooleanExtra(EXTRA_MULTI_VERSION, false)
                    val speedOverrides = decodeSpeedOverrides(intent.getStringExtra(EXTRA_SPEED_OVERRIDES))
                    RenderRequestOptions(
                        colorGradingOverride = gradingId?.let(ColorGradingProfile::fromId),
                        speedOverridesByShotId = speedOverrides,
                        keepOriginalAudio = keepAudio,
                        showOpeningTitle = showTitle,
                        shortEdgePx = shortEdge,
                        multiVersion = multiVersion
                    )
                }

                val initialNotif = buildProgressNotification(
                    title = "Assemblage du film en cours...",
                    progress = 0,
                    indeterminate = true
                )
                promoteToForeground(initialNotif)
                observeEngineProgress()

                renderEngine.startRender(
                    projectId = projectId,
                    options = options,
                    onFinishedCallback = {
                        stopForegroundSafely()
                        stopSelf()
                    }
                )
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        val reason = "Limite système d'exécution atteinte — relancez l'export en un clic."
        renderEngine.interruptActiveRender(reason)
        postInterruptedNotification(reason)
        stopForegroundSafely()
        stopSelf()
    }

    override fun onDestroy() {
        notificationObserverJob?.cancel()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun observeEngineProgress() {
        notificationObserverJob?.cancel()
        notificationObserverJob = serviceScope.launch {
            renderEngine.renderState.collect { state ->
                val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                    ?: return@collect
                when (state) {
                    is ActiveRenderState.PreparingTimeline -> {
                        nm.notify(
                            NOTIFICATION_ID,
                            buildProgressNotification("Analyse des séquences...", 0, true)
                        )
                    }
                    is ActiveRenderState.Rendering -> {
                        val versionPrefix = if (state.totalVersions > 1) {
                            "[${state.versionIndex}/${state.totalVersions}] "
                        } else ""
                        val detailText = when {
                            state.thermalDowngradedTo1080p && state.heavyEffectsFilteredForThermal ->
                                "Température élevée : export 1080p et grain/halo GPU désactivés"
                            state.thermalDowngradedTo1080p ->
                                "Température élevée : export ajusté en 1080p pour protéger l'appareil"
                            state.heavyEffectsFilteredForThermal ->
                                "Température élevée : grain/halo GPU désactivés (LUT 3D et vignette conservés)"
                            state.thermalWarning ->
                                "Température élevée : passe en cours maintenue sans modification"
                            else -> "Montage cinéma local Media3 · Annulable sans perte"
                        }
                        nm.notify(
                            NOTIFICATION_ID,
                            buildProgressNotification(
                                title = "${versionPrefix}Export « ${state.timeline.title} » (${state.progressPercent}%)",
                                contentText = detailText,
                                progress = state.progressPercent,
                                indeterminate = false
                            )
                        )
                    }
                    is ActiveRenderState.PublishingToGallery -> {
                        val versionPrefix = if (state.totalVersions > 1) {
                            "[${state.versionIndex}/${state.totalVersions}] "
                        } else ""
                        nm.notify(
                            NOTIFICATION_ID,
                            buildProgressNotification(
                                title = "${versionPrefix}Publication dans la Galerie...",
                                contentText = "Copie vérifiée vers Movies/ShortFilmMaker",
                                progress = 99,
                                indeterminate = true
                            )
                        )
                    }
                    else -> Unit
                }
            }
        }
    }

    private fun promoteToForeground(notification: Notification) {
        val fgsType = ForegroundServiceTypeSelector.resolveForegroundServiceType(Build.VERSION.SDK_INT)
        ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, fgsType)
    }

    private fun stopForegroundSafely() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    private fun ensureNotificationChannel() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Exports vidéo Short Film Maker",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "Progression de l'encodage local des courts-métrages"
        }
        nm.createNotificationChannel(channel)
    }

    private fun buildProgressNotification(
        title: String,
        progress: Int,
        indeterminate: Boolean,
        contentText: String = "Montage cinéma local Media3 · Annulable sans perte"
    ): Notification {
        val cancelIntent = Intent(this, FilmRenderForegroundService::class.java).apply {
            action = ACTION_CANCEL
        }
        val cancelPending = PendingIntent.getService(
            this,
            101,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.presence_video_online)
            .setContentTitle(title)
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, progress, indeterminate)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Annuler", cancelPending)
            .build()
    }

    private fun postInterruptedNotification(reason: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val notif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_notify_error)
            .setContentTitle("Export interrompu")
            .setContentText(reason)
            .setStyle(NotificationCompat.BigTextStyle().bigText(reason))
            .setAutoCancel(true)
            .build()
        nm.notify(INTERRUPTED_NOTIFICATION_ID, notif)
    }

    companion object {
        private const val CHANNEL_ID = "shortfilm_render_channel"
        private const val NOTIFICATION_ID = 4201
        private const val INTERRUPTED_NOTIFICATION_ID = 4202
        private const val ACTION_START = "com.shortfilm.engine.renderer.START"
        private const val ACTION_CANCEL = "com.shortfilm.engine.renderer.CANCEL"

        private const val EXTRA_PROJECT_ID = "extra_project_id"
        private const val EXTRA_OPTIONS_JSON = "extra_options_json"
        private const val EXTRA_COLOR_GRADING = "extra_color_grading"
        private const val EXTRA_KEEP_AUDIO = "extra_keep_audio"
        private const val EXTRA_SHOW_TITLE = "extra_show_title"
        private const val EXTRA_SHORT_EDGE = "extra_short_edge"
        private const val EXTRA_MULTI_VERSION = "extra_multi_version"
        private const val EXTRA_SPEED_OVERRIDES = "extra_speed_overrides"

        fun encodeSpeedOverrides(map: Map<String, SpeedProfile>): String =
            map.entries.joinToString(",") { "${it.key}=${it.value.id}" }

        fun decodeSpeedOverrides(encoded: String?): Map<String, SpeedProfile> {
            if (encoded.isNullOrBlank()) return emptyMap()
            return encoded.split(",")
                .mapNotNull { entry ->
                    val parts = entry.split("=")
                    if (parts.size == 2 && parts[0].isNotBlank()) {
                        parts[0] to SpeedProfile.fromId(parts[1])
                    } else null
                }
                .toMap()
        }

        fun launchRender(
            context: Context,
            projectId: String,
            options: RenderRequestOptions
        ) {
            val intent = Intent(context, FilmRenderForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_PROJECT_ID, projectId)
                putExtra(EXTRA_OPTIONS_JSON, RenderRequestOptionsCodec.encode(options))
                options.colorGradingOverride?.let { putExtra(EXTRA_COLOR_GRADING, it.id) }
                putExtra(EXTRA_KEEP_AUDIO, options.keepOriginalAudio)
                putExtra(EXTRA_SHOW_TITLE, options.showOpeningTitle)
                putExtra(EXTRA_SHORT_EDGE, options.shortEdgePx)
                putExtra(EXTRA_MULTI_VERSION, options.multiVersion)
                if (options.speedOverridesByShotId.isNotEmpty()) {
                    putExtra(EXTRA_SPEED_OVERRIDES, encodeSpeedOverrides(options.speedOverridesByShotId))
                }
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelRender(context: Context) {
            val intent = Intent(context, FilmRenderForegroundService::class.java).apply {
                action = ACTION_CANCEL
            }
            context.startService(intent)
        }
    }
}
