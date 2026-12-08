package com.shortfilm.engine.renderer

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Composition
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.shortfilm.core.common.AppResult
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.domain.model.AnalysisConfidence
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderJobStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.TransitionType
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.RenderJobRepository
import com.shortfilm.domain.repository.TemplateRepository
import com.shortfilm.engine.analyzer.AudioBeatDetector
import com.shortfilm.engine.analyzer.ShotBoundaryExtractor
import com.shortfilm.engine.analyzer.SourceAnalyzer
import com.shortfilm.engine.effects.TransitionRenderer
import com.shortfilm.engine.effects.TransitionRequest
import com.shortfilm.engine.effects.TransitionResult
import com.shortfilm.engine.timeline.BeatGrid
import com.shortfilm.engine.timeline.BeatGridGenerator
import com.shortfilm.engine.timeline.FilmTimeline
import com.shortfilm.engine.timeline.ShotBoundaryVisualProfile
import com.shortfilm.engine.timeline.TimelineGenerator
import com.shortfilm.engine.timeline.TransitionTimelineReconciler
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@Singleton
@OptIn(UnstableApi::class)
class FilmRenderEngine @Inject constructor(
    @ApplicationContext private val context: Context,
    private val projectRepository: ProjectRepository,
    private val templateRepository: TemplateRepository,
    private val renderJobRepository: RenderJobRepository,
    private val thermalMonitor: ThermalMonitor,
    private val storageSpaceProvider: StorageSpaceProvider,
    private val mediaContainerValidator: MediaContainerValidator,
    private val sourceAnalyzer: SourceAnalyzer,
    private val audioBeatDetector: AudioBeatDetector,
    private val shotBoundaryExtractor: ShotBoundaryExtractor,
    private val transitionRenderer: TransitionRenderer,
    private val timelineGenerator: TimelineGenerator,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher,
    @Dispatcher(SfDispatchers.Main) private val mainDispatcher: CoroutineDispatcher
) {
    private val engineScope = CoroutineScope(SupervisorJob() + mainDispatcher)

    private val _renderState = MutableStateFlow<ActiveRenderState>(ActiveRenderState.Idle)
    val renderState: StateFlow<ActiveRenderState> = _renderState.asStateFlow()

    private val activeRenderLock = Any()
    private val renderInFlight = AtomicBoolean(false)
    private var activeTransformer: Transformer? = null
    private var activeRenderJob: Job? = null
    private var currentTempOutputFile: File? = null
    private var activeProjectId: String? = null
    private var activeJobId: String? = null
    private var activeCancellationGate: RenderCancellationGate? = null

    @Volatile
    private var isThermalElevated: Boolean = false

    @Volatile
    private var isPassDowngradedTo1080p: Boolean = false

    @Volatile
    private var isPassHeavyEffectsFiltered: Boolean = false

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
        shortEdgeOverridePx: Int? = null,
        thermalLevel: ThermalLevel? = null
    ): FilmTimeline {
        val targetProfile = renderProfileOverride ?: project.renderProfile
        val spec = project.template.profileSpec(targetProfile)
        val autoWindows = mutableMapOf<String, Pair<Long, Long>>()
        val autoConfidence = mutableMapOf<String, AnalysisConfidence>()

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
                framingGuide = pShot.templateShot.framingGuide,
                shotType = pShot.templateShot.shotType
            )
            autoWindows[take.id] = window.startMs to window.endMs
            autoConfidence[take.id] = window.confidence
        }

        val musicTracks = runCatching { templateRepository.observeMusicTracks().firstOrNull().orEmpty() }
            .getOrDefault(emptyList())
        val musicTrack = musicTracks.firstOrNull { it.id == spec.musicTrackId }
        val musicFile = Media3CompositionFactory.materializeMusicAsset(context, spec.musicAssetPath)
        val gridHorizonMs = maxOf(spec.targetDurationSec * 1_000L, 45_000L)
        val beatGrid: BeatGrid? = when {
            musicTrack != null && BeatGridGenerator.isValidBpm(musicTrack.bpm) -> {
                val firstOnset = musicFile?.let {
                    audioBeatDetector.detectBeatsForAudioFile(it).firstOnsetMs
                } ?: 0L
                BeatGridGenerator.generateFromBpm(
                    bpm = musicTrack.bpm,
                    totalDurationMs = gridHorizonMs,
                    firstOnsetMs = firstOnset
                )
            }
            musicFile != null -> {
                val detected = audioBeatDetector.detectBeatsForAudioFile(musicFile)
                BeatGridGenerator.generateFromOnsets(detected.strongBeatTimestampsMs, gridHorizonMs)
            }
            else -> null
        }

        val capturedShots = project.shots
            .sortedBy { it.templateShot.orderIndex }
            .filter { it.selectedTake != null }
        val boundaryProfiles = mutableMapOf<String, Pair<ShotBoundaryVisualProfile, ShotBoundaryVisualProfile>>()
        for (i in 0 until capturedShots.lastIndex) {
            val effectiveReqTransition = options.transitionOverridesByShotId[capturedShots[i].id]
                ?: capturedShots[i].templateShot.effectiveTransitionOut(spec)
            if (effectiveReqTransition == TransitionType.MATCH_CUT) {
                listOf(capturedShots[i], capturedShots[i + 1]).forEach { shot ->
                    if (!boundaryProfiles.containsKey(shot.id)) {
                        val take = shot.selectedTake ?: return@forEach
                        val win = autoWindows[take.id]
                        val trimStart = shot.customTrimStartMs ?: win?.first ?: 0L
                        val trimEnd = shot.customTrimEndMs ?: win?.second ?: take.durationMs
                        shotBoundaryExtractor.extractBoundaryProfiles(
                            videoFilePath = take.localUri,
                            trimStartMs = trimStart,
                            trimEndMs = trimEnd
                        )?.let { boundaryProfiles[shot.id] = it }
                    }
                }
            }
        }

        val resolvedThermalLevel = thermalLevel ?: thermalMonitor.currentThermalLevel()
        val isMultiVersionPass = renderProfileOverride != null && options.multiVersion
        val baseEffects = if (isMultiVersionPass) {
            spec.visualEffects
        } else {
            options.visualEffectsOverride ?: spec.visualEffects
        }
        val effectiveEffects = ThermalRenderPolicy.filterEffectsForThermal(
            effects = baseEffects,
            level = resolvedThermalLevel
        )

        return timelineGenerator.generate(
            project = project,
            autoWindowsByTakeId = autoWindows,
            colorGradingOverride = if (isMultiVersionPass) {
                null
            } else {
                options.colorGradingOverride
            },
            lutIntensityOverride = if (isMultiVersionPass) {
                null
            } else {
                options.lutIntensityOverride
            },
            visualEffectsOverride = effectiveEffects,
            speedOverridesByShotId = options.speedOverridesByShotId,
            transitionOverridesByShotId = options.transitionOverridesByShotId,
            transitionDurationOverridesMsByShotId = options.transitionDurationOverridesMsByShotId,
            renderProfileOverride = renderProfileOverride,
            aspectRatioOverride = aspectRatioOverride,
            keepOriginalAudio = options.keepOriginalAudio,
            showOpeningTitle = options.showOpeningTitle,
            openingTitleOverride = options.openingTitleOverride,
            openingSubtitleOverride = options.openingSubtitleOverride,
            showClosingTitle = options.showClosingTitle,
            closingTitleOverride = options.closingTitleOverride,
            closingSubtitleOverride = options.closingSubtitleOverride,
            shortEdgePx = shortEdgeOverridePx ?: options.shortEdgePx,
            beatGrid = beatGrid,
            boundaryProfilesByShotId = boundaryProfiles,
            analysisConfidenceByTakeId = autoConfidence
        )
    }

    fun startRender(
        projectId: String,
        options: RenderRequestOptions,
        onFinishedCallback: () -> Unit = {}
    ) {
        if (!renderInFlight.compareAndSet(false, true)) {
            return
        }
        val currentState = _renderState.value
        if (currentState is ActiveRenderState.Rendering ||
            currentState is ActiveRenderState.PreparingTimeline ||
            currentState is ActiveRenderState.PublishingToGallery
        ) {
            renderInFlight.set(false)
            return
        }

        val jobId = UUID.randomUUID().toString()
        val gate = RenderCancellationGate()
        synchronized(activeRenderLock) {
            activeProjectId = projectId
            activeJobId = jobId
            activeCancellationGate = gate
        }
        _renderState.value = ActiveRenderState.PreparingTimeline(projectId)

        activeRenderJob = try {
            engineScope.launch {
            var downgradedForThermal = false
            var filteredHeavyEffectsAnyPass = false
            var lastPersistedProgress = 0
            var thermalWatcherJob: Job? = null
            isThermalElevated = false
            isPassDowngradedTo1080p = false
            isPassHeavyEffectsFiltered = false

            try {
                val project = projectRepository.getProjectById(projectId)
                if (project == null) {
                    _renderState.value = ActiveRenderState.Failed(projectId, "Projet introuvable")
                    return@launch
                }

                val nowCreated = System.currentTimeMillis()
                renderJobRepository.createQueuedJob(
                    RenderJob(
                        id = jobId,
                        projectId = projectId,
                        renderProfile = project.renderProfile,
                        aspectRatio = project.aspectRatio,
                        resolutionHeight = options.shortEdgePx,
                        status = RenderJobStatus.QUEUED,
                        progressPercent = 0,
                        outputUri = null,
                        errorMessage = null,
                        createdAtEpochMs = nowCreated,
                        optionsJson = RenderRequestOptionsCodec.encode(options),
                        tempFilePath = null,
                        startedAtEpochMs = null,
                        finishedAtEpochMs = null
                    )
                )

                val sourcesCheck = withContext(ioDispatcher) {
                    RenderPreflightValidator.validateSources(project)
                }
                if (sourcesCheck is PreflightResult.Invalid) {
                    renderJobRepository.markFailed(jobId, sourcesCheck.errorMessage, System.currentTimeMillis())
                    _renderState.value = ActiveRenderState.Failed(projectId, sourcesCheck.errorMessage)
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

                val exportsDir = File(context.filesDir, "projects/$projectId/exports").apply { mkdirs() }
                withContext(ioDispatcher) {
                    cleanupStaleTempArtifacts(exportsDir)
                }
                val estimatedDurationMs = project.activeProfileSpec.targetDurationSec * 1_000L
                val storageCheck = withContext(ioDispatcher) {
                    RenderPreflightValidator.validateStorage(
                        exportsDir = exportsDir,
                        totalDurationMs = estimatedDurationMs,
                        shortEdgePx = options.shortEdgePx,
                        passCount = passes.size,
                        storageProvider = storageSpaceProvider
                    )
                }
                if (storageCheck is PreflightResult.Invalid) {
                    renderJobRepository.markFailed(jobId, storageCheck.errorMessage, System.currentTimeMillis())
                    _renderState.value = ActiveRenderState.Failed(projectId, storageCheck.errorMessage)
                    return@launch
                }

                val artifacts = mutableListOf<ExportedFilmArtifact>()

                for ((passIdx, pass) in passes.withIndex()) {
                    if (gate.isCancelled()) return@launch

                    val currentLevel = thermalMonitor.currentThermalLevel()
                    val prePassDecision = ThermalRenderPolicy.decideBeforePass(
                        requestedShortEdgePx = options.shortEdgePx,
                        level = currentLevel
                    )
                    if (prePassDecision is PrePassThermalDecision.AbortBeforePass) {
                        if (gate.tryClaimCancel()) {
                            renderJobRepository.markInterrupted(
                                jobId = jobId,
                                reason = prePassDecision.reason,
                                finishedAtEpochMs = System.currentTimeMillis()
                            )
                            _renderState.value = ActiveRenderState.Interrupted(projectId, prePassDecision.reason)
                        }
                        return@launch
                    }

                    val proceed = prePassDecision as PrePassThermalDecision.Proceed
                    if (proceed.downgradedTo1080p) {
                        downgradedForThermal = true
                    }
                    isPassDowngradedTo1080p = proceed.downgradedTo1080p
                    isThermalElevated = proceed.thermalWarning

                    val timeline = withContext(ioDispatcher) {
                        buildAnalyzedTimeline(
                            project = project,
                            options = options,
                            renderProfileOverride = pass.renderProfileOverride,
                            aspectRatioOverride = pass.aspectRatioOverride,
                            shortEdgeOverridePx = proceed.effectiveShortEdgePx,
                            thermalLevel = currentLevel
                        )
                    }
                    val targetProfileForPass = pass.renderProfileOverride ?: project.renderProfile
                    val requestedEffectsBeforeThermal = if (pass.renderProfileOverride != null && options.multiVersion) {
                        project.template.profileSpec(targetProfileForPass).visualEffects
                    } else {
                        options.visualEffectsOverride ?: project.template.profileSpec(targetProfileForPass).visualEffects
                    }
                    val passFilteredHeavy = proceed.disableHeavyGpuEffects &&
                        requestedEffectsBeforeThermal.any { it.type.isHeavyGpu }
                    isPassHeavyEffectsFiltered = passFilteredHeavy
                    if (passFilteredHeavy) {
                        filteredHeavyEffectsAnyPass = true
                    }

                    if (timeline.clips.isEmpty()) {
                        val emptyMsg = "Aucune prise vidéo disponible à assembler. Filmez au moins un plan."
                        renderJobRepository.markFailed(jobId, emptyMsg, System.currentTimeMillis())
                        _renderState.value = ActiveRenderState.Failed(projectId, emptyMsg)
                        return@launch
                    }

                    val tempFile = File(exportsDir, "render_${jobId}_${pass.fileSuffix}.mp4.tmp")
                    val finalFile = File(exportsDir, "render_${jobId}_${pass.fileSuffix}_${System.currentTimeMillis()}.mp4")
                    currentTempOutputFile = tempFile

                    if (passIdx == 0) {
                        renderJobRepository.markRunning(
                            jobId = jobId,
                            startedAtEpochMs = System.currentTimeMillis(),
                            tempFilePath = tempFile.absolutePath
                        )
                    } else {
                        renderJobRepository.updateTempFilePath(jobId, tempFile.absolutePath)
                    }

                    val transitionsDir = File(exportsDir, "transitions_${jobId}_$passIdx").apply { mkdirs() }
                    try {
                        val (effectiveTimeline, preRenderedTransitions) = renderBridgesAndReconcileTimeline(
                            timeline = timeline,
                            transitionsDir = transitionsDir,
                            transitionRenderer = transitionRenderer
                        )

                        val composition = withContext(ioDispatcher) {
                            Media3CompositionFactory.buildComposition(
                                context = context,
                                timeline = effectiveTimeline,
                                preRenderedTransitions = preRenderedTransitions
                            )
                        }

                        thermalWatcherJob?.cancel()
                        thermalWatcherJob = engineScope.launch {
                            thermalMonitor.observeThermalLevels().collect { level ->
                                when (ThermalRenderPolicy.decideDuringActivePass(level)) {
                                    InPassThermalAction.CONTINUE -> Unit
                                    InPassThermalAction.WARN_ONLY -> {
                                        isThermalElevated = true
                                    }
                                    InPassThermalAction.ABORT_CRITICAL -> {
                                        interruptActiveRender(ThermalRenderPolicy.IN_PASS_CRITICAL_MESSAGE)
                                    }
                                }
                            }
                        }

                        val exportResult = runTransformerPass(
                            projectId = projectId,
                            composition = composition,
                            timeline = effectiveTimeline,
                            outputPath = tempFile.absolutePath,
                            versionIndex = passIdx + 1,
                            totalVersions = passes.size,
                            versionLabel = pass.versionLabel,
                            onProgressPct = { passPct ->
                                val overallPct = (((passIdx * 100) + passPct) / passes.size).coerceIn(1, 99)
                                if (overallPct >= lastPersistedProgress + 5 || (passIdx == passes.lastIndex && overallPct == 99)) {
                                    lastPersistedProgress = overallPct
                                    engineScope.launch {
                                        runCatching { renderJobRepository.updateProgress(jobId, overallPct) }
                                    }
                                }
                            }
                        )

                        thermalWatcherJob.cancel()
                        thermalWatcherJob = null

                        val containerValidation = withContext(ioDispatcher) {
                            mediaContainerValidator.validateMp4(tempFile)
                        }
                        if (containerValidation is ContainerValidationResult.Invalid) {
                            runCatching { tempFile.delete() }
                            currentTempOutputFile = null
                            throw IOException(containerValidation.reason)
                        }

                        withContext(ioDispatcher) {
                            if (!tempFile.renameTo(finalFile)) {
                                tempFile.copyTo(finalFile, overwrite = true)
                                tempFile.delete()
                            }
                        }
                        currentTempOutputFile = null
                        renderJobRepository.updateTempFilePath(jobId, null)

                        _renderState.value = ActiveRenderState.PublishingToGallery(
                            projectId = projectId,
                            versionIndex = passIdx + 1,
                            totalVersions = passes.size,
                            versionLabel = pass.versionLabel
                        )

                        val galleryUri = withContext(ioDispatcher) {
                            GalleryMediaExporter.exportMp4ToGallery(
                                context = context,
                                sourceFile = finalFile,
                                displayTitle = "${project.title}_${pass.fileSuffix}"
                            )
                        }

                        artifacts += ExportedFilmArtifact(
                            versionLabel = pass.versionLabel,
                            renderProfile = effectiveTimeline.renderProfile,
                            aspectRatio = effectiveTimeline.aspectRatio,
                            localMp4Path = finalFile.absolutePath,
                            galleryContentUri = galleryUri?.toString(),
                            durationMs = exportResult.durationMs.takeIf { it > 0 } ?: effectiveTimeline.totalDurationMs,
                            fileSizeBytes = finalFile.length(),
                            resolutionLabel = "${effectiveTimeline.outputWidth}x${effectiveTimeline.outputHeight}"
                        )
                    } finally {
                        runCatching { transitionsDir.deleteRecursively() }
                    }
                }

                projectRepository.markProjectExported(projectId)
                renderJobRepository.markCompleted(
                    jobId = jobId,
                    outputUri = artifacts.firstOrNull()?.galleryContentUri ?: artifacts.firstOrNull()?.localMp4Path,
                    finishedAtEpochMs = System.currentTimeMillis()
                )
                _renderState.value = ActiveRenderState.Completed(
                    projectId = projectId,
                    outputs = artifacts,
                    thermalDowngradedTo1080p = downgradedForThermal,
                    heavyEffectsFilteredForThermal = filteredHeavyEffectsAnyPass
                )
            } catch (_: CancellationException) {
                deleteTempFileSafely()
                if (gate.tryClaimCancel()) {
                    withContext(NonCancellable) {
                        runCatching {
                            renderJobRepository.markCancelled(jobId, System.currentTimeMillis())
                        }
                    }
                    _renderState.value = ActiveRenderState.Cancelled(projectId)
                }
            } catch (e: ExportException) {
                deleteTempFileSafely()
                val causeDetail = e.cause?.message ?: e.localizedMessage ?: "erreur interne"
                val message = "Échec d'encodage (${e.errorCodeName}) : $causeDetail"
                if (gate.tryClaimCancel()) {
                    withContext(NonCancellable) {
                        runCatching {
                            renderJobRepository.markFailed(jobId, message, System.currentTimeMillis())
                        }
                    }
                    _renderState.value = ActiveRenderState.Failed(projectId, message)
                }
            } catch (e: Exception) {
                deleteTempFileSafely()
                val message = "Impossible d'exporter le film : ${e.message ?: "erreur inconnue"}"
                if (gate.tryClaimCancel()) {
                    withContext(NonCancellable) {
                        runCatching {
                            renderJobRepository.markFailed(jobId, message, System.currentTimeMillis())
                        }
                    }
                    _renderState.value = ActiveRenderState.Failed(projectId, message)
                }
            } finally {
                thermalWatcherJob?.cancel()
                activeTransformer = null
                isPassDowngradedTo1080p = false
                isPassHeavyEffectsFiltered = false
                synchronized(activeRenderLock) {
                    if (activeJobId == jobId) {
                        activeJobId = null
                        activeCancellationGate = null
                        activeProjectId = null
                    }
                }
                renderInFlight.set(false)
                onFinishedCallback()
            }
        }
        } catch (t: Throwable) {
            renderInFlight.set(false)
            onFinishedCallback()
            throw t
        }
    }

    /**
     * Génère à la demande un aperçu brouillon MP4 540p dans `cacheDir/render_tmp`
     * via le moteur Media3 complet (transitions GPU, speed ramps, titres, mix audio),
     * sans toucher à `_renderState`, à la table `RenderJob` ni à MediaStore.
     */
    suspend fun renderDraftPreviewMp4(
        projectId: String,
        options: RenderRequestOptions,
        onProgressPct: (Int) -> Unit = {}
    ): AppResult<File> {
        if (!renderInFlight.compareAndSet(false, true)) {
            return AppResult.Error("Un rendu ou export est déjà en cours.")
        }
        val currentState = _renderState.value
        if (currentState is ActiveRenderState.Rendering ||
            currentState is ActiveRenderState.PreparingTimeline ||
            currentState is ActiveRenderState.PublishingToGallery
        ) {
            renderInFlight.set(false)
            return AppResult.Error("Un export est déjà en cours.")
        }

        val draftDir = File(context.cacheDir, "render_tmp").apply { mkdirs() }
        val transitionsDir = File(draftDir, "draft_tr_${UUID.randomUUID()}").apply { mkdirs() }
        val tempFile = File(draftDir, "draft_preview_${projectId}.mp4.tmp")
        val finalFile = File(draftDir, "draft_preview_${projectId}.mp4")

        return try {
            val project = withContext(ioDispatcher) { projectRepository.getProjectById(projectId) }
                ?: return AppResult.Error("Projet introuvable pour l'aperçu.")
            val draftOptions = options.copy(shortEdgePx = 540, multiVersion = false)
            val timeline = withContext(ioDispatcher) {
                buildAnalyzedTimeline(
                    project = project,
                    options = draftOptions,
                    shortEdgeOverridePx = 540
                )
            }
            if (timeline.clips.isEmpty()) {
                return AppResult.Error("Aucune prise disponible pour générer l'aperçu.")
            }

            runCatching { tempFile.delete() }
            runCatching { finalFile.delete() }

            val (effectiveTimeline, preRenderedTransitions) = renderBridgesAndReconcileTimeline(
                timeline = timeline,
                transitionsDir = transitionsDir,
                transitionRenderer = transitionRenderer
            )
            val composition = withContext(ioDispatcher) {
                Media3CompositionFactory.buildComposition(
                    context = context,
                    timeline = effectiveTimeline,
                    preRenderedTransitions = preRenderedTransitions
                )
            }

            onProgressPct(1)
            withContext(mainDispatcher) {
                executeTransformerInternal(
                    composition = composition,
                    outputPath = tempFile.absolutePath,
                    onTransformerCreated = { activeTransformer = it },
                    onTransformerCleared = { ref -> if (activeTransformer === ref) activeTransformer = null },
                    onProgressPct = onProgressPct
                )
            }

            val validation = withContext(ioDispatcher) {
                mediaContainerValidator.validateMp4(tempFile)
            }
            if (validation is ContainerValidationResult.Invalid) {
                runCatching { tempFile.delete() }
                return AppResult.Error("Aperçu 540p invalide : ${validation.reason}")
            }

            withContext(ioDispatcher) {
                if (!tempFile.renameTo(finalFile)) {
                    tempFile.copyTo(finalFile, overwrite = true)
                    tempFile.delete()
                }
            }
            onProgressPct(100)
            AppResult.Success(finalFile)
        } catch (ce: CancellationException) {
            runCatching { tempFile.delete() }
            throw ce
        } catch (e: ExportException) {
            runCatching { tempFile.delete() }
            val detail = e.cause?.message ?: e.localizedMessage ?: "erreur interne"
            AppResult.Error("Échec de l'aperçu 540p (${e.errorCodeName}) : $detail", e)
        } catch (e: Exception) {
            runCatching { tempFile.delete() }
            AppResult.Error("Impossible de générer l'aperçu 540p : ${e.message ?: "erreur inconnue"}", e)
        } finally {
            activeTransformer = null
            runCatching { transitionsDir.deleteRecursively() }
            renderInFlight.set(false)
        }
    }

    private suspend fun runTransformerPass(
        projectId: String,
        composition: Composition,
        timeline: FilmTimeline,
        outputPath: String,
        versionIndex: Int,
        totalVersions: Int,
        versionLabel: String,
        onProgressPct: (Int) -> Unit
    ): ExportResult {
        _renderState.value = ActiveRenderState.Rendering(
            projectId = projectId,
            progressPercent = 1,
            timeline = timeline,
            versionIndex = versionIndex,
            totalVersions = totalVersions,
            versionLabel = versionLabel,
            thermalWarning = isThermalElevated,
            thermalDowngradedTo1080p = isPassDowngradedTo1080p,
            heavyEffectsFilteredForThermal = isPassHeavyEffectsFiltered
        )
        return executeTransformerInternal(
            composition = composition,
            outputPath = outputPath,
            onTransformerCreated = { activeTransformer = it },
            onTransformerCleared = { ref -> if (activeTransformer === ref) activeTransformer = null },
            onProgressPct = { pct ->
                _renderState.value = ActiveRenderState.Rendering(
                    projectId = projectId,
                    progressPercent = pct,
                    timeline = timeline,
                    versionIndex = versionIndex,
                    totalVersions = totalVersions,
                    versionLabel = versionLabel,
                    thermalWarning = isThermalElevated,
                    thermalDowngradedTo1080p = isPassDowngradedTo1080p,
                    heavyEffectsFilteredForThermal = isPassHeavyEffectsFiltered
                )
                onProgressPct(pct)
            }
        )
    }

    private suspend fun executeTransformerInternal(
        composition: Composition,
        outputPath: String,
        onTransformerCreated: (Transformer) -> Unit,
        onTransformerCleared: (Transformer) -> Unit,
        onProgressPct: (Int) -> Unit
    ): ExportResult {
        var progressPollingJob: Job? = null
        return try {
            suspendCancellableCoroutine { cont ->
                lateinit var transformer: Transformer
                transformer = Transformer.Builder(context)
                    .setVideoMimeType(MimeTypes.VIDEO_H264)
                    .setAudioMimeType(MimeTypes.AUDIO_AAC)
                    .addListener(object : Transformer.Listener {
                        override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                            progressPollingJob?.cancel()
                            onTransformerCleared(transformer)
                            if (cont.isActive) cont.resume(exportResult)
                        }

                        override fun onError(
                            composition: Composition,
                            exportResult: ExportResult,
                            exportException: ExportException
                        ) {
                            progressPollingJob?.cancel()
                            onTransformerCleared(transformer)
                            if (cont.isActive) cont.resumeWithException(exportException)
                        }
                    })
                    .build()

                onTransformerCreated(transformer)

                cont.invokeOnCancellation {
                    progressPollingJob?.cancel()
                    runCatching { transformer.cancel() }
                    onTransformerCleared(transformer)
                }

                transformer.start(composition, outputPath)

                val progressHolder = ProgressHolder()
                progressPollingJob = engineScope.launch {
                    while (isActive) {
                        val stateCode = transformer.getProgress(progressHolder)
                        if (stateCode == Transformer.PROGRESS_STATE_AVAILABLE) {
                            val pct = progressHolder.progress.coerceIn(1, 99)
                            onProgressPct(pct)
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
        val gate = activeCancellationGate ?: return
        if (!gate.tryClaimCancel()) return
        val pid = activeProjectId ?: return
        val jid = activeJobId
        activeRenderJob?.cancel()
        activeRenderJob = null
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        deleteTempFileSafely()
        _renderState.value = ActiveRenderState.Cancelled(pid)
        if (jid != null) {
            engineScope.launch {
                runCatching {
                    renderJobRepository.markCancelled(jid, System.currentTimeMillis())
                }
            }
        }
    }

    fun interruptActiveRender(reason: String) {
        val gate = activeCancellationGate ?: return
        if (!gate.tryClaimCancel()) return
        val pid = activeProjectId ?: return
        val jid = activeJobId
        activeRenderJob?.cancel()
        activeRenderJob = null
        runCatching { activeTransformer?.cancel() }
        activeTransformer = null
        deleteTempFileSafely()
        _renderState.value = ActiveRenderState.Interrupted(pid, reason)
        if (jid != null) {
            engineScope.launch {
                runCatching {
                    renderJobRepository.markInterrupted(jid, reason, System.currentTimeMillis())
                }
            }
        }
    }

    private fun deleteTempFileSafely() {
        currentTempOutputFile?.let { file ->
            runCatching { file.delete() }
        }
        currentTempOutputFile = null
    }

    fun resetIfFinished() {
        val s = _renderState.value
        if (s !is ActiveRenderState.Rendering &&
            s !is ActiveRenderState.PreparingTimeline &&
            s !is ActiveRenderState.PublishingToGallery
        ) {
            _renderState.value = ActiveRenderState.Idle
        }
    }

    companion object {
        /**
         * Exécute le rendu de chaque pont bi-texture éligible et réconcilie symétriquement
         * la [FilmTimeline] pour convertir tout échec (`FallbackToCut`) ou fichier vide/invalide
         * en coupe franche (`CUT`) sans chevauchement ni effet résiduel.
         */
        suspend fun renderBridgesAndReconcileTimeline(
            timeline: FilmTimeline,
            transitionsDir: File,
            transitionRenderer: TransitionRenderer
        ): Pair<FilmTimeline, Map<Int, File>> {
            transitionsDir.mkdirs()
            val preRenderedTransitions = mutableMapOf<Int, File>()
            val renderedDurationsMs = mutableMapOf<Int, Long>()

            for (clipIdx in 0 until timeline.clips.lastIndex) {
                val outClip = timeline.clips[clipIdx]
                if (outClip.overlapOutMs <= 0L) continue
                if (!outClip.transitionOut.isBridgedTransition) continue

                val inClip = timeline.clips[clipIdx + 1]
                val outRatio = outClip.clipDurationMs.toDouble() / outClip.outputDurationMs.coerceAtLeast(1L)
                val inRatio = inClip.clipDurationMs.toDouble() / inClip.outputDurationMs.coerceAtLeast(1L)
                val srcOverlapOut = (outClip.overlapOutMs * outRatio).toLong().coerceAtLeast(50L)
                val srcOverlapIn = (outClip.overlapOutMs * inRatio).toLong().coerceAtLeast(50L)
                val bridgeOutFile = File(transitionsDir, "bridge_${clipIdx}.mp4")

                val res = runCatching {
                    transitionRenderer.renderTransition(
                        TransitionRequest(
                            transitionType = outClip.transitionOut,
                            outgoingVideoPath = outClip.localVideoPath,
                            outgoingStartMs = (outClip.trimEndMs - srcOverlapOut).coerceAtLeast(outClip.trimStartMs),
                            outgoingEndMs = outClip.trimEndMs,
                            incomingVideoPath = inClip.localVideoPath,
                            incomingStartMs = inClip.trimStartMs,
                            incomingEndMs = (inClip.trimStartMs + srcOverlapIn).coerceAtMost(inClip.trimEndMs),
                            overlapDurationMs = outClip.overlapOutMs,
                            outputWidth = timeline.outputWidth,
                            outputHeight = timeline.outputHeight,
                            outputFile = bridgeOutFile,
                            whipPanDirectionX = outClip.whipPanAxisX,
                            whipPanDirectionY = outClip.whipPanAxisY
                        )
                    )
                }.getOrElse { err ->
                    TransitionResult.FallbackToCut(err.message ?: "Exception rendu transition")
                }

                if (res is TransitionResult.Rendered &&
                    res.outputFile.isFile &&
                    res.outputFile.length() > 0L &&
                    res.durationMs > 0L
                ) {
                    preRenderedTransitions[clipIdx] = res.outputFile
                    renderedDurationsMs[clipIdx] = res.durationMs
                } else {
                    runCatching { bridgeOutFile.delete() }
                }
            }

            // Supprimer tout fichier intermédiaire non retenu
            val activePaths = preRenderedTransitions.values.mapTo(mutableSetOf()) { it.canonicalPath }
            transitionsDir.listFiles()?.forEach { child ->
                if (child.canonicalPath !in activePaths) {
                    runCatching { child.deleteRecursively() }
                }
            }

            val effectiveTimeline = TransitionTimelineReconciler.reconcileAfterBridgeRender(
                timeline = timeline,
                renderedBridgeDurationsMs = renderedDurationsMs
            )
            return effectiveTimeline to preRenderedTransitions
        }

        /**
         * Supprime les fichiers `.mp4.tmp` incomplets et les dossiers temporaires `transitions_*`
         * issus d'une exécution précédente interrompue, tout en préservant les exports `.mp4` valides.
         */
        internal fun cleanupStaleTempArtifacts(exportsDir: File) {
            if (!exportsDir.isDirectory) return
            exportsDir.listFiles()?.forEach { child ->
                val isStaleTmp = child.isFile && child.name.endsWith(".mp4.tmp")
                val isStaleTransitionsDir = child.isDirectory && child.name.startsWith("transitions_")
                if (isStaleTmp || isStaleTransitionsDir) {
                    runCatching { child.deleteRecursively() }
                }
            }
        }
    }
}
