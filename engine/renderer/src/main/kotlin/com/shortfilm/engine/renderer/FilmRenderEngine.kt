package com.shortfilm.engine.renderer

import android.content.Context
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.engine.analyzer.SourceAnalyzer
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.TimelineGenerator
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
@OptIn(UnstableApi::class)
class FilmRenderEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val projectRepository: ProjectRepository,
    private val sourceAnalyzer: SourceAnalyzer,
    private val timelineGenerator: TimelineGenerator,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    @Dispatcher(SfDispatchers.Main) private val mainDispatcher: CoroutineDispatcher
) {
    private val engineScope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _renderState = MutableStateFlow<ActiveRenderState>(ActiveRenderState.Idle)
    val renderState: StateFlow<ActiveRenderState> = _renderState.asStateFlow()

    private var activeTransformer: Transformer? = null
    private var activeRenderJob: Job? = null
    private var currentTempOutputFile: File? = null
    private var activeProjectId: String? = null

    @Volatile
    private var isThermalElevated: Boolean = false

    private data class RenderPassSpec(
        val versionLabel: String,
        val fileSuffix: String,
        val renderProfileOverride: RenderProfile?,
        val aspectRatioOverride: AspectRatio?
    )

    suspend fun buildAnalyzedTimeline(
        project: FilmProject,
        options: RenderRequestOptions = RenderRequestOptions(),
        renderProfileOverride: RenderProfile? = null,
        aspectRatioOverride: AspectRatio? = null,
        shortEdgeOverridePx: Int? = null
    ): FilmTimeline {
        val targetProfile = renderProfileOverride ?: project.renderProfile
        val spec = project.template.profileSpec(targetProfile)
        val autoWindows = mutableMapOf<String, Pair<Long, Long>>()

        for (pShot in project.shots) {
            val take = pShot.selectedTake ?: continue
            if (pShot.customTrimStartMs != null && pShot.customTrimEndMs != null) continue
            val targetMs = pShot.templateShot.effectiveDurationMs(spec)
            val window = sourceAnalyzer.analyzeBestSubClip(
                videoFilePath = take.localUri,
                sourceDurationMsHint = take.durationMs,
                targetDurationMs = targetMs,
                weights = pShot.templateShot.scoringWeights,
                expectedMovement = pShot.templateShot.cameraMovement,
                framingGuide = pShot.templateShot.framingGuide
            )
            autoWindows[take.id] = window.startMs to window.endMs
        }

        return timelineGenerator.generate(
            project = project,
            autoWindowsByTakeId = autoWindows,
            colorGradingOverride = if (renderProfileOverride != null && options.multiVersion) {
                null
            } else {
                options.colorGradingOverride
            },
            speedOverridesByShotId = options.speedOverridesByShotId,
            renderProfileOverride = renderProfileOverride,
            aspectRatioOverride = aspectRatioOverride,
            keepOriginalAudio = options.keepOriginalAudio,
            showOpeningTitle = options.showOpeningTitle,
            shortEdgePx = shortEdgeOverridePx ?: options.shortEdgePx
        )
    }

    fun startRender(
        projectId: String,
        options: RenderRequestOptions,
        onFinishedCallback: () -> Unit = {}
    ) {
        if (_renderState.value is ActiveRenderState.Rendering ||
            _renderState.value is ActiveRenderState.PreparingTimeline
        ) {
            return
        }

        activeProjectId = projectId
        _renderState.value = ActiveRenderState.PreparingTimeline(projectId)

        activeRenderJob = engineScope.launch {
            val powerManager = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            isThermalElevated = (powerManager?.currentThermalStatus ?: 0) >= PowerManager.THERMAL_STATUS_SEVERE
            val thermalListener = PowerManager.OnThermalStatusChangedListener { status ->
                isThermalElevated = status >= PowerManager.THERMAL_STATUS_SEVERE
            }
            runCatching { powerManager?.addThermalStatusListener(thermalListener) }

            var downgradedForThermal = false

            try {
                val project = projectRepository.getProjectById(projectId)
                if (project == null) {
                    _renderState.value = ActiveRenderState.Failed(projectId, "Projet introuvable")
                    return@launch
                }

                val passes = if (options.multiVersion) {
                    listOf(
                        RenderPassSpec(
                            versionLabel = "Cinema Edition (16:9)",
                            fileSuffix = "Cinema_16x9",
                            renderProfileOverride = RenderProfile.CINEMATIC,
                            aspectRatioOverride = AspectRatio.HORIZONTAL_16_9
                        ),
                        RenderPassSpec(
                            versionLabel = "Social Edition (9:16)",
                            fileSuffix = "Social_9x16",
                            renderProfileOverride = RenderProfile.SOCIAL,
                            aspectRatioOverride = AspectRatio.VERTICAL_9_16
                        )
                    )
                } else {
                    listOf(
                        RenderPassSpec(
                            versionLabel = "${project.renderProfile.labelFr} (${project.aspectRatio.code})",
                            fileSuffix = "${project.renderProfile.id}_${project.aspectRatio.code.replace(':', 'x')}",
                            renderProfileOverride = null,
                            aspectRatioOverride = null
                        )
                    )
                }

                val artifacts = mutableListOf<ExportedFilmArtifact>()
                val exportsDir = File(context.filesDir, "projects/$projectId/exports").apply { mkdirs() }

                for ((passIdx, pass) in passes.withIndex()) {
                    val effectiveShortEdge = if (options.shortEdgePx >= 2160 && isThermalElevated) {
                        downgradedForThermal = true
                        1080
                    } else {
                        options.shortEdgePx
                    }

                    val timeline = withContext(ioDispatcher) {
                        buildAnalyzedTimeline(
                            project = project,
                            options = options,
                            renderProfileOverride = pass.renderProfileOverride,
                            aspectRatioOverride = pass.aspectRatioOverride,
                            shortEdgeOverridePx = effectiveShortEdge
                        )
                    }

                    if (timeline.clips.isEmpty()) {
                        _renderState.value = ActiveRenderState.Failed(
                            projectId,
                            "Aucune prise vidéo disponible à assembler. Filmez au moins un plan."
                        )
                        return@launch
                    }

                    val outFile = File(exportsDir, "render_${pass.fileSuffix}_${System.currentTimeMillis()}.mp4")
                    currentTempOutputFile = outFile

                    val composition = withContext(ioDispatcher) {
                        Media3CompositionFactory.buildComposition(context, timeline)
                    }

                    val exportResult = runTransformerPass(
                        projectId = projectId,
                        composition = composition,
                        timeline = timeline,
                        outputPath = outFile.absolutePath,
                        versionIndex = passIdx + 1,
                        totalVersions = passes.size,
                        versionLabel = pass.versionLabel
                    )

                    val galleryUri = withContext(ioDispatcher) {
                        GalleryMediaExporter.exportMp4ToGallery(
                            context = context,
                            sourceFile = outFile,
                            displayTitle = "${project.title}_${pass.fileSuffix}"
                        )
                    }

                    artifacts += ExportedFilmArtifact(
                        versionLabel = pass.versionLabel,
                        renderProfile = timeline.renderProfile,
                        aspectRatio = timeline.aspectRatio,
                        localMp4Path = outFile.absolutePath,
                        galleryContentUri = galleryUri?.toString(),
                        durationMs = exportResult.durationMs.takeIf { it > 0 } ?: timeline.totalDurationMs,
                        fileSizeBytes = outFile.length(),
                        resolutionLabel = "${timeline.outputWidth}x${timeline.outputHeight}"
                    )
                    currentTempOutputFile = null
                }

                projectRepository.markProjectExported(projectId)
                _renderState.value = ActiveRenderState.Completed(
                    projectId = projectId,
                    outputs = artifacts,
                    thermalDowngradedTo1080p = downgradedForThermal
                )
            } catch (_: CancellationException) {
                currentTempOutputFile?.let { runCatching { it.delete() } }
                currentTempOutputFile = null
                _renderState.value = ActiveRenderState.Cancelled(projectId)
            } catch (e: ExportException) {
                currentTempOutputFile?.let { runCatching { it.delete() } }
                currentTempOutputFile = null
                val causeDetail = e.cause?.message ?: e.localizedMessage ?: "erreur interne"
                _renderState.value = ActiveRenderState.Failed(
                    projectId = projectId,
                    errorMessage = "Échec d'encodage (${e.errorCodeName}) : $causeDetail"
                )
            } catch (e: Exception) {
                currentTempOutputFile?.let { runCatching { it.delete() } }
                currentTempOutputFile = null
                _renderState.value = ActiveRenderState.Failed(
                    projectId = projectId,
                    errorMessage = "Impossible d'exporter le film : ${e.message ?: "erreur inconnue"}"
                )
            } finally {
                activeTransformer = null
                runCatching { powerManager?.removeThermalStatusListener(thermalListener) }
                onFinishedCallback()
            }
        }
    }

    private suspend fun runTransformerPass(
        projectId: String,
        composition: Composition,
        timeline: FilmTimeline,
        outputPath: String,
        versionIndex: Int,
        totalVersions: Int,
        versionLabel: String
    ): ExportResult {
        var progressPollingJob: Job? = null
        return try {
            suspendCancellableCoroutine { cont ->
                val transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            progressPollingJob?.cancel()
                            activeTransformer = null
                            if (cont.isActive) cont.resume(exportResult)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            progressPollingJob?.cancel()
                            activeTransformer = null
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()

                activeTransformer = transformer
                _renderState.value = ActiveRenderState.Rendering(
                    projectId = projectId,
                    progressPercent = 1,
                    timeline = timeline,
                    versionIndex = versionIndex,
                    totalVersions = totalVersions,
                    versionLabel = versionLabel,
                    thermalWarning = isThermalElevated
                )

                cont.invokeOnCancellation {
                    progressPollingJob?.cancel()
                    runCatching { transformer.cancel() }
                    activeTransformer = null
                }

                transformer.start(composition, outputPath)

                val progressHolder = ProgressHolder()
                progressPollingJob = engineScope.launch {
                    while (isActive && activeTransformer === transformer) {
                        val stateCode = transformer.getProgress(progressHolder)
                        if (stateCode == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = progressHolder.progress.coerceIn(1, 99)
                            _renderState.value = ActiveRenderState.Rendering(
                                projectId = projectId,
                                progressPercent = pct,
                                timeline = timeline,
                                versionIndex = versionIndex,
                                totalVersions = totalVersions,
                                versionLabel = versionLabel,
                                thermalWarning = isThermalElevated
                            )
                        }
                        delay(200L)
                    }
                }
            }
        } finally {
            progressPollingJob?.cancel()
        }
    }

    fun cancelActiveRender() {
        val pid = activeProjectId ?: return
        activeRenderJob?.cancel()
        activeRenderJob = null
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        currentTempOutputFile?.let { runCatching { it.delete() } }
        currentTempOutputFile = null
        _renderState.value = ActiveRenderState.Cancelled(pid)
    }

    fun resetIfFinished() {
        val s = _renderState.value
        if (s !is ActiveRenderState.Rendering && s !is ActiveRenderState.PreparingTimeline) {
            _renderState.value = ActiveRenderState.Idle
        }
    }
}
