package com.shortfilm.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.core.graphics.scale
import androidx.core.net.toUri
import com.shortfilm.core.common.AppResult
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.dao.ProjectDao
import com.shortfilm.core.database.dao.TemplateDao
import com.shortfilm.core.database.entity.ProjectEntity
import com.shortfilm.core.database.entity.ProjectShotEntity
import com.shortfilm.core.database.entity.VideoTakeEntity
import com.shortfilm.core.database.preferences.UserPreferencesDataSource
import com.shortfilm.data.mapper.EntityMappers.toDomain
import com.shortfilm.data.sync.AssetTemplateSynchronizer
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.FilmProject
import com.shortfilm.domain.model.ProjectStatus
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.ShotCaptureStatus
import com.shortfilm.domain.model.VideoTake
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.engine.analyzer.SourceAnalyzer
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.roundToInt

@Singleton
class OfflineFirstProjectRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val projectDao: ProjectDao,
    private val templateDao: TemplateDao,
    private val synchronizer: AssetTemplateSynchronizer,
    private val preferencesDataSource: UserPreferencesDataSource,
    private val sourceAnalyzer: SourceAnalyzer,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : ProjectRepository {

    override fun observeAllProjects(): Flow<List<FilmProject>> = flow {
        synchronizer.ensureSynced()
        emitAll(
            combine(
                projectDao.observeAllProjects(),
                templateDao.observeAllTemplatesWithShots()
            ) { projects, templates ->
                val templatesMap = templates.associate { it.template.id to it.toDomain() }
                projects.mapNotNull { rel ->
                    val tpl = templatesMap[rel.project.templateId] ?: return@mapNotNull null
                    rel.toDomain(tpl)
                }
            }
        )
    }

    override fun observeRecentActiveProject(): Flow<FilmProject?> = flow {
        synchronizer.ensureSynced()
        emitAll(
            combine(
                projectDao.observeMostRecentActiveProject(),
                templateDao.observeAllTemplatesWithShots()
            ) { recent, templates ->
                if (recent == null) return@combine null
                val tpl = templates.firstOrNull { it.template.id == recent.project.templateId }?.toDomain()
                    ?: return@combine null
                recent.toDomain(tpl)
            }
        )
    }

    override fun observeProjectById(projectId: String): Flow<FilmProject?> = flow {
        synchronizer.ensureSynced()
        emitAll(
            combine(
                projectDao.observeProjectById(projectId),
                templateDao.observeAllTemplatesWithShots()
            ) { rel, templates ->
                if (rel == null) return@combine null
                val tpl = templates.firstOrNull { it.template.id == rel.project.templateId }?.toDomain()
                    ?: return@combine null
                rel.toDomain(tpl)
            }
        )
    }

    override suspend fun getProjectById(projectId: String): FilmProject? = withContext(ioDispatcher) {
        synchronizer.ensureSynced()
        val rel = projectDao.getProjectByIdOnce(projectId) ?: return@withContext null
        val tpl = templateDao.getTemplateWithShots(rel.project.templateId)?.toDomain()
            ?: return@withContext null
        rel.toDomain(tpl)
    }

    override suspend fun createProject(
        templateId: String,
        customTitle: String?,
        experienceMode: ExperienceMode,
        renderProfile: RenderProfile,
        aspectRatio: AspectRatio
    ): AppResult<String> = withContext(ioDispatcher) {
        try {
            synchronizer.ensureSynced()
            val tplRelation = templateDao.getTemplateWithShots(templateId)
                ?: return@withContext AppResult.Error("Template introuvable: $templateId")
            val template = tplRelation.toDomain()

            val projectId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()

            File(context.filesDir, "projects/$projectId/takes").mkdirs()
            File(context.filesDir, "projects/$projectId/thumbs").mkdirs()

            val projectEntity = ProjectEntity(
                id = projectId,
                templateId = template.id,
                title = customTitle ?: template.name,
                experienceMode = experienceMode.id,
                renderProfile = renderProfile.id,
                aspectRatio = aspectRatio.code,
                status = ProjectStatus.DRAFT.id,
                currentShotIndex = 0,
                createdAtEpochMs = now,
                updatedAtEpochMs = now
            )

            val shotEntities = template.allShots.map { tShot ->
                ProjectShotEntity(
                    id = UUID.randomUUID().toString(),
                    projectId = projectId,
                    templateShotUid = "${template.id}:${tShot.id}",
                    orderIndex = tShot.orderIndex,
                    selectedTakeId = null,
                    customTrimStartMs = null,
                    customTrimEndMs = null,
                    status = ShotCaptureStatus.PENDING.id
                )
            }

            projectDao.insertProjectWithShots(projectEntity, shotEntities)
            AppResult.Success(projectId)
        } catch (e: Exception) {
            AppResult.Error("Impossible de créer le projet: ${e.message}", e)
        }
    }

    override suspend fun updateProjectConfig(
        projectId: String,
        experienceMode: ExperienceMode,
        renderProfile: RenderProfile,
        aspectRatio: AspectRatio
    ): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            projectDao.updateProjectConfig(
                projectId = projectId,
                experienceMode = experienceMode.id,
                renderProfile = renderProfile.id,
                aspectRatio = aspectRatio.code,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible de mettre à jour la configuration: ${e.message}", e)
        }
    }

    override suspend fun updateCurrentShotIndex(
        projectId: String,
        shotIndex: Int
    ): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            projectDao.updateCurrentShotIndex(projectId, shotIndex, System.currentTimeMillis())
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible de mettre à jour le plan courant: ${e.message}", e)
        }
    }

    override fun prepareNextTakeFilePath(projectId: String, projectShotId: String): String {
        val dir = File(context.filesDir, "projects/$projectId/takes").apply { mkdirs() }
        val fileName = "shot_${projectShotId.take(8)}_${System.currentTimeMillis()}.mp4"
        return File(dir, fileName).absolutePath
    }

    override suspend fun registerRecordedTake(
        projectId: String,
        projectShotId: String,
        videoFilePath: String,
        qualityScore: Float?
    ): AppResult<VideoTake> = withContext(ioDispatcher) {
        try {
            val videoFile = File(videoFilePath)
            if (!videoFile.exists() || videoFile.length() == 0L) {
                return@withContext AppResult.Error("Fichier vidéo enregistré introuvable ou vide")
            }

            val takeId = UUID.randomUUID().toString()
            val now = System.currentTimeMillis()
            val existingTakes = projectDao.getTakesForShot(projectShotId)
            val nextTakeNumber = (existingTakes.maxOfOrNull { it.takeNumber } ?: 0) + 1

            var durationMs = 0L
            var width = 1920
            var height = 1080
            var rotation = 0
            var fps = 30f
            var thumbPath: String? = null

            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(videoFile.absolutePath)
                durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                    ?.toIntOrNull() ?: 1920
                height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                    ?.toIntOrNull() ?: 1080
                rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                    ?.toIntOrNull() ?: 0
                fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toFloatOrNull() ?: 30f

                val sampleTimeUs = ((durationMs * 1000L) / 3L).coerceAtLeast(100_000L)
                val frame = retriever.getFrameAtTime(sampleTimeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                if (frame != null) {
                    val thumbsDir = File(context.filesDir, "projects/$projectId/thumbs").apply { mkdirs() }
                    val outThumb = File(thumbsDir, "thumb_$takeId.jpg")
                    val targetW = 360
                    val ratio = frame.height.toFloat() / frame.width.coerceAtLeast(1).toFloat()
                    val targetH = (targetW * ratio).roundToInt().coerceAtLeast(200)
                    val scaled = frame.scale(targetW, targetH)
                    FileOutputStream(outThumb).use { fos ->
                        scaled.compress(Bitmap.CompressFormat.JPEG, 82, fos)
                    }
                    if (scaled !== frame) scaled.recycle()
                    frame.recycle()
                    thumbPath = outThumb.absolutePath
                }
            } finally {
                runCatching { retriever.release() }
            }

            val entity = VideoTakeEntity(
                id = takeId,
                projectShotId = projectShotId,
                takeNumber = nextTakeNumber,
                localUri = videoFile.absolutePath,
                thumbnailUri = thumbPath,
                proxyUri = null,
                durationMs = durationMs,
                width = width,
                height = height,
                fps = fps,
                rotationDegrees = rotation,
                qualityScore = qualityScore,
                isPreferred = true,
                createdAtEpochMs = now
            )
            try {
                projectDao.registerRecordedTakeTransaction(
                    projectId = projectId,
                    projectShotId = projectShotId,
                    take = entity,
                    nowMs = now
                )
            } catch (dbError: Exception) {
                thumbPath?.let { runCatching { File(it).delete() } }
                throw dbError
            }

            AppResult.Success(
                VideoTake(
                    id = entity.id,
                    projectShotId = entity.projectShotId,
                    takeNumber = entity.takeNumber,
                    localUri = entity.localUri,
                    thumbnailUri = entity.thumbnailUri,
                    proxyUri = entity.proxyUri,
                    durationMs = entity.durationMs,
                    width = entity.width,
                    height = entity.height,
                    fps = entity.fps,
                    rotationDegrees = entity.rotationDegrees,
                    qualityScore = entity.qualityScore,
                    isPreferred = entity.isPreferred,
                    createdAtEpochMs = entity.createdAtEpochMs
                )
            )
        } catch (e: Exception) {
            AppResult.Error("Impossible d'enregistrer la prise: ${e.message}", e)
        }
    }

    override suspend fun importTakeFromContentUri(
        projectId: String,
        projectShotId: String,
        contentUri: String
    ): AppResult<VideoTake> = withContext(ioDispatcher) {
        val project = getProjectById(projectId)
            ?: return@withContext AppResult.Error("Projet introuvable pour l'importation.")
        val projectShot = project.shots.firstOrNull { it.id == projectShotId }
            ?: return@withContext AppResult.Error("Plan introuvable pour l'importation.")

        val parsedUri = runCatching { contentUri.toUri() }.getOrNull()
            ?: return@withContext AppResult.Error("URI vidéo invalide.")
        val targetFile = File(prepareNextTakeFilePath(projectId, projectShotId))

        try {
            val inputStream = if (parsedUri.scheme.equals("file", ignoreCase = true) && !parsedUri.path.isNullOrBlank()) {
                File(parsedUri.path!!).takeIf { it.exists() }?.inputStream()
            } else {
                context.contentResolver.openInputStream(parsedUri)
            } ?: return@withContext AppResult.Error("Impossible d'ouvrir la vidéo sélectionnée.")

            val copyResult = inputStream.use { stream ->
                ImportedVideoValidator.copyStreamToTarget(stream, targetFile)
            }
            if (copyResult is AppResult.Error) {
                return@withContext copyResult
            }

            val inspection = ImportedVideoValidator.inspectVideoFile(targetFile)
            if (inspection is AppResult.Error) {
                runCatching { targetFile.delete() }
                return@withContext inspection
            }

            val templateShot = projectShot.templateShot
            val analysis = sourceAnalyzer.evaluateTakeQuality(
                videoFilePath = targetFile.absolutePath,
                targetDurationMs = templateShot.effectiveDurationMs(project.activeProfileSpec),
                weights = templateShot.scoringWeights,
                expectedMovement = templateShot.cameraMovement,
                framingGuide = templateShot.framingGuide,
                shotType = templateShot.shotType
            )
            val computedScore = (analysis.windowScore * 100f).coerceIn(0f, 100f)

            val registered = registerRecordedTake(
                projectId = projectId,
                projectShotId = projectShotId,
                videoFilePath = targetFile.absolutePath,
                qualityScore = computedScore
            )
            if (registered is AppResult.Error) {
                runCatching { targetFile.delete() }
            }
            registered
        } catch (e: Exception) {
            runCatching { targetFile.delete() }
            AppResult.Error("Impossible d'importer la vidéo : ${e.message}", e)
        }
    }

    override suspend fun selectPreferredTake(
        projectId: String,
        projectShotId: String,
        takeId: String
    ): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            projectDao.selectPreferredTakeTransaction(
                projectId = projectId,
                projectShotId = projectShotId,
                takeId = takeId,
                nowMs = System.currentTimeMillis()
            )
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible de sélectionner cette prise: ${e.message}", e)
        }
    }

    override suspend fun deleteTake(
        projectId: String,
        projectShotId: String,
        takeId: String
    ): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            executeDeleteTakeWithPostCommitCleanup(
                commitDbDeletion = {
                    projectDao.deleteTakeTransaction(
                        projectId = projectId,
                        projectShotId = projectShotId,
                        takeId = takeId,
                        nowMs = System.currentTimeMillis()
                    )
                },
                deleteFile = { path -> runCatching { File(path).delete() } }
            )
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible de supprimer la prise: ${e.message}", e)
        }
    }

    override suspend fun updateShotCustomTrim(
        projectId: String,
        projectShotId: String,
        trimStartMs: Long?,
        trimEndMs: Long?
    ): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            projectDao.updateShotCustomTrim(projectShotId, trimStartMs, trimEndMs)
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible d'enregistrer le découpage: ${e.message}", e)
        }
    }

    override suspend fun markProjectExported(projectId: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            projectDao.updateProjectStatus(
                projectId = projectId,
                status = ProjectStatus.EXPORTED.id,
                updatedAtEpochMs = System.currentTimeMillis()
            )
            val keepUnused = preferencesDataSource.userSettings.first().keepUnusedTakes
            executePostExportRetention(
                keepUnusedTakes = keepUnused,
                purgeUnusedTakesInDb = { projectDao.deleteUnusedTakesForProject(projectId) },
                deleteFile = { path -> runCatching { File(path).delete() } }
            )
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible de mettre à jour le statut exporté: ${e.message}", e)
        }
    }

    override suspend fun deleteProject(projectId: String): AppResult<Unit> = withContext(ioDispatcher) {
        try {
            projectDao.deleteProjectById(projectId)
            val projectDir = File(context.filesDir, "projects/$projectId")
            if (projectDir.exists()) {
                projectDir.deleteRecursively()
            }
            AppResult.Success(Unit)
        } catch (e: Exception) {
            AppResult.Error("Impossible de supprimer le projet: ${e.message}", e)
        }
    }

    companion object {
        internal suspend fun executeDeleteTakeWithPostCommitCleanup(
            commitDbDeletion: suspend () -> VideoTakeEntity?,
            deleteFile: (String) -> Unit
        ) {
            val deleted = commitDbDeletion()
            deleted?.let {
                deleteFile(it.localUri)
                it.thumbnailUri?.let(deleteFile)
            }
        }

        internal suspend fun executePostExportRetention(
            keepUnusedTakes: Boolean,
            purgeUnusedTakesInDb: suspend () -> List<VideoTakeEntity>,
            deleteFile: (String) -> Unit
        ): Int {
            if (keepUnusedTakes) return 0
            val deletedTakes = purgeUnusedTakesInDb()
            deletedTakes.forEach { take ->
                deleteFile(take.localUri)
                take.thumbnailUri?.let(deleteFile)
            }
            return deletedTakes.size
        }
    }
}
