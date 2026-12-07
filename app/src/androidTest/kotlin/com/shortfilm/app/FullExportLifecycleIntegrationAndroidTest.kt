package com.shortfilm.app

import android.content.Context
import android.graphics.Color
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.Log
import androidx.core.net.toUri
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import com.shortfilm.core.common.AppResult
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.ProjectStatus
import com.shortfilm.domain.model.RenderJob
import com.shortfilm.domain.model.RenderJobStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.engine.renderer.ActiveRenderState
import com.shortfilm.engine.renderer.FilmRenderForegroundService
import com.shortfilm.engine.renderer.RenderRequestOptions
import dagger.hilt.android.EntryPointAccessors
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class FullExportLifecycleIntegrationAndroidTest {

    private lateinit var appContext: Context
    private lateinit var entryPoint: AppQualificationEntryPoint
    private lateinit var workDir: File
    private lateinit var outputDir: File

    @Before
    fun setUp() {
        appContext = InstrumentationRegistry.getInstrumentation().targetContext
        entryPoint = EntryPointAccessors.fromApplication(appContext, AppQualificationEntryPoint::class.java)
        workDir = File(appContext.cacheDir, "qual_lifecycle_work").apply {
            deleteRecursively()
            mkdirs()
        }
        outputDir = (appContext.getExternalFilesDir("qualification_frames")
            ?: File(appContext.filesDir, "qualification_frames")).apply {
            mkdirs()
        }
        entryPoint.filmRenderEngine().resetIfFinished()
    }

    @Test
    fun fullForegroundServiceExportLifecyclePublishesToMediaStoreAndUpdatesRoom() = runBlocking<Unit> {
        val engine = entryPoint.filmRenderEngine()
        val projectRepo = entryPoint.projectRepository()
        val templateRepo = entryPoint.templateRepository()
        val jobRepo = entryPoint.renderJobRepository()

        templateRepo.ensureSeeded()
        val customTitle = "LifecycleQual_${System.currentTimeMillis()}"
        val projectId = (projectRepo.createProject(
            templateId = "travel_cinematic_001",
            customTitle = customTitle,
            experienceMode = ExperienceMode.QUICK_CINEMA,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9
        ) as AppResult.Success).data

        var publishedUri: Uri? = null
        try {
            val loadedProject = checkNotNull(projectRepo.getProjectById(projectId))
            val take0 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "lc_take0.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_400L,
                primaryColor = Color.rgb(180, 50, 30),
                secondaryColor = Color.rgb(240, 180, 60),
                label = "LC_0",
                toneHz = 220.0
            )
            val take1 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "lc_take1.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_400L,
                primaryColor = Color.rgb(30, 110, 190),
                secondaryColor = Color.rgb(90, 210, 240),
                label = "LC_1",
                toneHz = 330.0
            )
            projectRepo.registerRecordedTake(projectId, loadedProject.shots[0].id, take0.absolutePath, 0.9f)
            projectRepo.registerRecordedTake(projectId, loadedProject.shots[1].id, take1.absolutePath, 0.9f)

            val observedStates = mutableListOf<String>()
            val observedStatuses = mutableListOf<RenderJobStatus>()
            val observedProgress = mutableListOf<Int>()
            var sawTempWhileRunning = false
            var tempPublishedPrematurely = false

            val stateCollector = launch {
                engine.renderState.collect { st ->
                    val tag = st::class.simpleName ?: "Unknown"
                    if (observedStates.lastOrNull() != tag) {
                        observedStates += tag
                    }
                    if (st is ActiveRenderState.Rendering) {
                        val exportsDir = File(appContext.filesDir, "projects/$projectId/exports")
                        val tmpFiles = exportsDir.listFiles()?.filter { it.name.endsWith(".mp4.tmp") }.orEmpty()
                        if (tmpFiles.isNotEmpty()) {
                            sawTempWhileRunning = true
                            // No MediaStore entry matching this project title may exist while only .mp4.tmp is present
                            if (findMediaStoreVideosMatching(customTitle).isNotEmpty()) {
                                tempPublishedPrematurely = true
                            }
                        }
                    }
                }
            }
            val jobCollector = launch {
                jobRepo.observeJobsForProject(projectId).collect { jobs ->
                    val latest = jobs.firstOrNull() ?: return@collect
                    if (observedStatuses.lastOrNull() != latest.status) {
                        observedStatuses += latest.status
                    }
                    if (observedProgress.lastOrNull() != latest.progressPercent) {
                        observedProgress += latest.progressPercent
                    }
                }
            }

            FilmRenderForegroundService.launchRender(
                context = appContext,
                projectId = projectId,
                options = RenderRequestOptions(
                    keepOriginalAudio = true,
                    showOpeningTitle = false,
                    shortEdgePx = 720,
                    multiVersion = false
                )
            )

            val finalState = withTimeout(120_000L) {
                engine.renderState.first {
                    it is ActiveRenderState.Completed ||
                        it is ActiveRenderState.Failed ||
                        it is ActiveRenderState.Cancelled ||
                        it is ActiveRenderState.Interrupted
                }
            }
            delay(400L)
            stateCollector.cancel()
            jobCollector.cancel()

            assertThat(finalState).isInstanceOf(ActiveRenderState.Completed::class.java)
            val completed = finalState as ActiveRenderState.Completed
            assertThat(completed.outputs).hasSize(1)
            val artifact = completed.outputs.first()
            publishedUri = artifact.galleryContentUri?.toUri()
            assertThat(publishedUri).isNotNull()

            // Verify Room RenderJob progression & completion
            val finalJob = jobRepo.observeJobsForProject(projectId).first().firstOrNull()
            assertThat(finalJob).isNotNull()
            assertThat(finalJob!!.status).isEqualTo(RenderJobStatus.COMPLETED)
            assertThat(finalJob.progressPercent).isEqualTo(100)
            assertThat(finalJob.tempFilePath).isNull()
            assertThat(finalJob.outputUri).isEqualTo(publishedUri.toString())
            assertThat(finalJob.errorMessage).isNull()
            assertThat(observedStatuses).containsAtLeast(RenderJobStatus.RUNNING, RenderJobStatus.COMPLETED).inOrder()
            assertThat(observedProgress.any { it in 1..99 }).isTrue()
            assertThat(observedStates).containsAtLeast("Rendering", "PublishingToGallery", "Completed")
            assertThat(tempPublishedPrematurely).isFalse()

            // Verify no .mp4.tmp files remain on disk
            val exportsDir = File(appContext.filesDir, "projects/$projectId/exports")
            val leftoverTmps = exportsDir.listFiles()?.filter { it.name.endsWith(".mp4.tmp") }.orEmpty()
            assertThat(leftoverTmps).isEmpty()

            // Verify published MediaStore item exists, is IS_PENDING=0, and is readable with A/V tracks
            val resolver = appContext.contentResolver
            val projection = arrayOf(
                MediaStore.Video.Media._ID,
                MediaStore.Video.Media.IS_PENDING,
                MediaStore.Video.Media.SIZE
            )
            var isPending = -1
            var mediaSize = 0L
            resolver.query(publishedUri!!, projection, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    isPending = c.getInt(c.getColumnIndexOrThrow(MediaStore.Video.Media.IS_PENDING))
                    mediaSize = c.getLong(c.getColumnIndexOrThrow(MediaStore.Video.Media.SIZE))
                }
            }
            assertThat(isPending).isEqualTo(0)
            assertThat(mediaSize).isGreaterThan(10_000L)

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, publishedUri!!)
                assertThat(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO)).isEqualTo("yes")
                assertThat(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)).isEqualTo("yes")
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                assertThat(durMs).isGreaterThan(3_000L)
            } finally {
                runCatching { retriever.release() }
            }

            // Project marked EXPORTED
            val exportedProject = checkNotNull(projectRepo.getProjectById(projectId))
            assertThat(exportedProject.status).isEqualTo(ProjectStatus.EXPORTED)

            appendReport("LIFECYCLE_SUCCESS|states=$observedStates|statuses=$observedStatuses|progress=$observedProgress|sawTmp=$sawTempWhileRunning|uri=$publishedUri|size=$mediaSize")
        } finally {
            engine.resetIfFinished()
            publishedUri?.let { runCatching { appContext.contentResolver.delete(it, null, null) } }
            runCatching { projectRepo.deleteProject(projectId) }
        }
    }

    @Test
    fun foregroundServiceCancellationCleansTempFileAndKeepsProjectIntact() = runBlocking<Unit> {
        val engine = entryPoint.filmRenderEngine()
        val projectRepo = entryPoint.projectRepository()
        val templateRepo = entryPoint.templateRepository()
        val jobRepo = entryPoint.renderJobRepository()

        templateRepo.ensureSeeded()
        val customTitle = "LifecycleCancel_${System.currentTimeMillis()}"
        val projectId = (projectRepo.createProject(
            templateId = "travel_cinematic_001",
            customTitle = customTitle,
            experienceMode = ExperienceMode.QUICK_CINEMA,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9
        ) as AppResult.Success).data

        try {
            val loaded = checkNotNull(projectRepo.getProjectById(projectId))
            val take0 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "cancel_0.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 6_000L,
                primaryColor = Color.rgb(120, 40, 140),
                secondaryColor = Color.rgb(200, 120, 220),
                label = "CANCEL_0"
            )
            val take1 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "cancel_1.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 6_000L,
                primaryColor = Color.rgb(40, 140, 120),
                secondaryColor = Color.rgb(120, 220, 200),
                label = "CANCEL_1"
            )
            val take2 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "cancel_2.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 6_000L,
                primaryColor = Color.rgb(180, 120, 30),
                secondaryColor = Color.rgb(240, 200, 80),
                label = "CANCEL_2"
            )
            projectRepo.registerRecordedTake(projectId, loaded.shots[0].id, take0.absolutePath, 0.85f)
            projectRepo.registerRecordedTake(projectId, loaded.shots[1].id, take1.absolutePath, 0.85f)
            projectRepo.registerRecordedTake(projectId, loaded.shots[2].id, take2.absolutePath, 0.85f)

            FilmRenderForegroundService.launchRender(
                context = appContext,
                projectId = projectId,
                options = RenderRequestOptions(
                    keepOriginalAudio = true,
                    showOpeningTitle = false,
                    shortEdgePx = 1080,
                    multiVersion = true
                )
            )

            withTimeout(45_000L) {
                engine.renderState.first { it is ActiveRenderState.Rendering }
            }
            FilmRenderForegroundService.cancelRender(appContext)

            val terminalState = withTimeout(30_000L) {
                engine.renderState.first {
                    it is ActiveRenderState.Cancelled ||
                        it is ActiveRenderState.Completed ||
                        it is ActiveRenderState.Failed
                }
            }
            delay(400L)

            assertThat(terminalState).isInstanceOf(ActiveRenderState.Cancelled::class.java)
            val job = jobRepo.observeJobsForProject(projectId).first().firstOrNull()
            assertThat(job).isNotNull()
            assertThat(job!!.status).isEqualTo(RenderJobStatus.CANCELLED)
            assertThat(job.tempFilePath).isNull()
            assertThat(job.outputUri).isNull()

            val exportsDir = File(appContext.filesDir, "projects/$projectId/exports")
            val leftoverTmps = exportsDir.listFiles()?.filter { it.name.endsWith(".mp4.tmp") }.orEmpty()
            assertThat(leftoverTmps).isEmpty()
            assertThat(findMediaStoreVideosMatching(customTitle)).isEmpty()

            val projectAfter = checkNotNull(projectRepo.getProjectById(projectId))
            assertThat(projectAfter.status).isNotEqualTo(ProjectStatus.EXPORTED)
            assertThat(projectAfter.shots[0].selectedTake).isNotNull()
            assertThat(projectAfter.shots[1].selectedTake).isNotNull()
            appendReport("LIFECYCLE_CANCEL|status=${job.status}|projectStatus=${projectAfter.status}")
        } finally {
            engine.resetIfFinished()
            runCatching { projectRepo.deleteProject(projectId) }
        }
    }

    @Test
    fun corruptTakeFailurePersistsErrorKeepsProjectIntactAndRecoversOnReexport() = runBlocking<Unit> {
        val engine = entryPoint.filmRenderEngine()
        val projectRepo = entryPoint.projectRepository()
        val templateRepo = entryPoint.templateRepository()
        val jobRepo = entryPoint.renderJobRepository()

        templateRepo.ensureSeeded()
        val customTitle = "LifecycleFailRecover_${System.currentTimeMillis()}"
        val projectId = (projectRepo.createProject(
            templateId = "travel_cinematic_001",
            customTitle = customTitle,
            experienceMode = ExperienceMode.QUICK_CINEMA,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9
        ) as AppResult.Success).data

        var recoveredUri: Uri? = null
        try {
            val loaded = checkNotNull(projectRepo.getProjectById(projectId))
            val validMp4 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "fail_valid.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_000L,
                primaryColor = Color.rgb(60, 120, 180),
                secondaryColor = Color.rgb(160, 210, 240),
                label = "RECOVER_OK"
            )
            // Register valid first, then overwrite shot 0 file with corrupt non-MP4 bytes so Transformer fails
            val registeredTake = (projectRepo.registerRecordedTake(
                projectId,
                loaded.shots[0].id,
                validMp4.absolutePath,
                0.8f
            ) as AppResult.Success).data
            val corruptFile = File(registeredTake.localUri)
            corruptFile.writeBytes(ByteArray(4096) { 0x5A })

            FilmRenderForegroundService.launchRender(
                context = appContext,
                projectId = projectId,
                options = RenderRequestOptions(
                    keepOriginalAudio = false,
                    showOpeningTitle = false,
                    shortEdgePx = 720,
                    multiVersion = false
                )
            )

            val failedState = withTimeout(60_000L) {
                engine.renderState.first {
                    it is ActiveRenderState.Failed || it is ActiveRenderState.Completed
                }
            }
            delay(300L)
            assertThat(failedState).isInstanceOf(ActiveRenderState.Failed::class.java)

            val failedJob = jobRepo.observeJobsForProject(projectId).first().firstOrNull()
            assertThat(failedJob).isNotNull()
            assertThat(failedJob!!.status).isEqualTo(RenderJobStatus.FAILED)
            assertThat(failedJob.errorMessage).isNotEmpty()
            assertThat(failedJob.tempFilePath).isNull()
            assertThat(failedJob.outputUri).isNull()

            // Project remains intact & unexported after render failure
            val intactProject = checkNotNull(projectRepo.getProjectById(projectId))
            assertThat(intactProject.status).isNotEqualTo(ProjectStatus.EXPORTED)
            assertThat(intactProject.shots[0].selectedTake).isNotNull()

            // Recover by recording/replacing valid take & re-exporting through production pipeline
            engine.resetIfFinished()
            val replacementMp4 = SyntheticMp4Generator.generateColorBarsClip(
                outputFile = File(workDir, "recover_valid.mp4"),
                width = 1280,
                height = 720,
                fps = 30,
                durationMs = 2_000L,
                primaryColor = Color.rgb(40, 170, 90),
                secondaryColor = Color.rgb(120, 235, 160),
                label = "RECOVERED"
            )
            projectRepo.registerRecordedTake(projectId, loaded.shots[0].id, replacementMp4.absolutePath, 0.92f)

            FilmRenderForegroundService.launchRender(
                context = appContext,
                projectId = projectId,
                options = RenderRequestOptions(
                    keepOriginalAudio = true,
                    showOpeningTitle = false,
                    shortEdgePx = 720,
                    multiVersion = false
                )
            )

            val recoveredState = withTimeout(90_000L) {
                engine.renderState.first {
                    it is ActiveRenderState.Completed || it is ActiveRenderState.Failed
                }
            }
            delay(300L)
            assertThat(recoveredState).isInstanceOf(ActiveRenderState.Completed::class.java)
            val completed = recoveredState as ActiveRenderState.Completed
            recoveredUri = completed.outputs.first().galleryContentUri?.toUri()
            assertThat(recoveredUri).isNotNull()

            val jobsAfter = jobRepo.observeJobsForProject(projectId).first()
            assertThat(jobsAfter.size).isAtLeast(2)
            assertThat(jobsAfter.first().status).isEqualTo(RenderJobStatus.COMPLETED)
            appendReport("LIFECYCLE_FAIL_RECOVER|failedMsg=${failedJob.errorMessage}|recoveredUri=$recoveredUri")
        } finally {
            engine.resetIfFinished()
            recoveredUri?.let { runCatching { appContext.contentResolver.delete(it, null, null) } }
            runCatching { projectRepo.deleteProject(projectId) }
        }
    }

    @Test
    fun simulatedOrphanedRenderJobRecoveryRestoresProjectAndCleansTempFile() = runBlocking<Unit> {
        // Explicit note: simulates an interrupted RUNNING RenderJob row + .mp4.tmp file in Room
        // (does not perform an OS SIGKILL of the instrumentation process itself).
        val projectRepo = entryPoint.projectRepository()
        val templateRepo = entryPoint.templateRepository()
        val jobRepo = entryPoint.renderJobRepository()

        templateRepo.ensureSeeded()
        val projectId = (projectRepo.createProject(
            templateId = "travel_cinematic_001",
            customTitle = "SimulatedOrphan_${System.currentTimeMillis()}",
            experienceMode = ExperienceMode.QUICK_CINEMA,
            renderProfile = RenderProfile.CINEMATIC,
            aspectRatio = AspectRatio.HORIZONTAL_16_9
        ) as AppResult.Success).data

        val orphanId = "orphan_${UUID.randomUUID()}"
        val fakeTmp = File(appContext.cacheDir, "orphan_leftover.mp4.tmp").apply {
            writeBytes(ByteArray(1024) { 0x11 })
        }
        try {
            jobRepo.createQueuedJob(
                RenderJob(
                    id = orphanId,
                    projectId = projectId,
                    renderProfile = RenderProfile.CINEMATIC,
                    aspectRatio = AspectRatio.HORIZONTAL_16_9,
                    resolutionHeight = 1080,
                    status = RenderJobStatus.QUEUED,
                    progressPercent = 0,
                    outputUri = null,
                    errorMessage = null,
                    createdAtEpochMs = System.currentTimeMillis() - 10_000L,
                    optionsJson = "{}",
                    tempFilePath = null,
                    startedAtEpochMs = null,
                    finishedAtEpochMs = null
                )
            )
            jobRepo.markRunning(orphanId, System.currentTimeMillis() - 9_000L, fakeTmp.absolutePath)
            jobRepo.updateProgress(orphanId, 45)
            assertThat(fakeTmp.exists()).isTrue()

            val reconciled = jobRepo.reconcileOrphanedJobs(System.currentTimeMillis())
            assertThat(reconciled.any { it.id == orphanId }).isTrue()
            assertThat(fakeTmp.exists()).isFalse()

            val recoveredJob = checkNotNull(jobRepo.getJobById(orphanId))
            assertThat(recoveredJob.status).isEqualTo(RenderJobStatus.INTERRUPTED)
            assertThat(recoveredJob.tempFilePath).isNull()
            assertThat(recoveredJob.errorMessage).isNotEmpty()

            val latestInterrupted = jobRepo.observeLatestInterruptedJob(projectId).first()
            assertThat(latestInterrupted?.id).isEqualTo(orphanId)

            val intactProject = checkNotNull(projectRepo.getProjectById(projectId))
            assertThat(intactProject.status).isNotEqualTo(ProjectStatus.EXPORTED)
            appendReport("LIFECYCLE_SIMULATED_ORPHAN_RECOVERY|orphanId=$orphanId|status=${recoveredJob.status}")
        } finally {
            runCatching { fakeTmp.delete() }
            runCatching { projectRepo.deleteProject(projectId) }
        }
    }

    private fun findMediaStoreVideosMatching(titlePrefix: String): List<Uri> {
        val uris = mutableListOf<Uri>()
        val projection = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME)
        val selection = "${MediaStore.Video.Media.DISPLAY_NAME} LIKE ?"
        val args = arrayOf("${titlePrefix}%")
        appContext.contentResolver.query(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            null
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                uris += Uri.withAppendedPath(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id.toString())
            }
        }
        return uris
    }

    private fun appendReport(line: String) {
        Log.i(TAG, line)
        File(outputDir, "lifecycle_integration_report.txt").appendText(line + "\n")
    }

    companion object {
        private const val TAG = "ShortFilmQualLifecycle"
    }
}
