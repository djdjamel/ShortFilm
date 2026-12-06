package com.shortfilm.data.sync

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.shortfilm.core.common.AppResult
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.dao.TemplateDao
import com.shortfilm.core.database.preferences.UserPreferencesDataSource
import com.shortfilm.data.mapper.EntityMappers.toEntities
import com.shortfilm.domain.model.TemplatePackInfo
import com.shortfilm.domain.model.TemplatePackSyncState
import com.shortfilm.domain.repository.TemplatePackManager
import com.shortfilm.engine.template.TemplateParser
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Serializable
data class TemplatePackCatalogDto(
    val packs: List<TemplatePackEntryDto> = emptyList()
)

@Serializable
data class TemplatePackEntryDto(
    val id: String,
    val title: String,
    val description: String,
    val version: Int = 1,
    val isPremium: Boolean = false,
    val accentHex: String = "#F5B841",
    val templateFiles: List<String> = emptyList(),
    val templateIds: List<String> = emptyList()
)

@EntryPoint
@InstallIn(SingletonComponent::class)
interface TemplatePackWorkerEntryPoint {
    fun templatePackManager(): WorkManagerTemplatePackManager
}

class TemplatePackDownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val packId = inputData.getString(KEY_PACK_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Identifiant de pack manquant"))

        val entryPoint = EntryPointAccessors.fromApplication(
            applicationContext,
            TemplatePackWorkerEntryPoint::class.java
        )
        return when (val res = entryPoint.templatePackManager().installPackNow(packId)) {
            is AppResult.Success -> Result.success(
                workDataOf(
                    KEY_PACK_ID to packId,
                    KEY_INSTALLED_COUNT to res.data
                )
            )
            is AppResult.Error -> Result.failure(
                workDataOf(
                    KEY_PACK_ID to packId,
                    KEY_ERROR to res.message
                )
            )
        }
    }

    companion object {
        const val KEY_PACK_ID = "pack_id"
        const val KEY_INSTALLED_COUNT = "installed_count"
        const val KEY_ERROR = "error_message"
    }
}

@Singleton
class WorkManagerTemplatePackManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val templateDao: TemplateDao,
    private val templateParser: TemplateParser,
    private val preferencesDataSource: UserPreferencesDataSource,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) : TemplatePackManager {

    private val json = Json { ignoreUnknownKeys = true }

    private fun readCatalogEntries(): List<TemplatePackEntryDto> = runCatching {
        val raw = context.assets.open("packs/packs_catalog.json")
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        json.decodeFromString<TemplatePackCatalogDto>(raw).packs
    }.getOrDefault(emptyList())

    override fun observeAvailablePacks(): Flow<List<TemplatePackInfo>> {
        val catalogFlow = flow {
            emit(withContext(ioDispatcher) { readCatalogEntries() })
        }
        val workFlow = WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG_PACK_DOWNLOAD)

        return combine(
            catalogFlow,
            preferencesDataSource.installedPackIds,
            workFlow
        ) { entries, installedIds, workInfos ->
            val runningPackIds = workInfos
                .filter { it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED }
                .mapNotNull { info ->
                    info.tags.firstOrNull { it.startsWith(PACK_TAG_PREFIX) }?.removePrefix(PACK_TAG_PREFIX)
                }
                .toSet()

            entries.map { dto ->
                TemplatePackInfo(
                    id = dto.id,
                    title = dto.title,
                    description = dto.description,
                    version = dto.version,
                    templateCount = dto.templateFiles.size,
                    templateIds = dto.templateIds,
                    isPremium = dto.isPremium,
                    isInstalled = dto.id in installedIds,
                    isDownloading = dto.id in runningPackIds,
                    accentHex = dto.accentHex
                )
            }
        }
    }

    override fun observeSyncState(): Flow<TemplatePackSyncState> =
        WorkManager.getInstance(context).getWorkInfosByTagFlow(TAG_PACK_DOWNLOAD)
            .map { infos ->
                val active = infos.firstOrNull {
                    it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.ENQUEUED
                }
                if (active != null) {
                    val packId = active.tags.firstOrNull { it.startsWith(PACK_TAG_PREFIX) }
                        ?.removePrefix(PACK_TAG_PREFIX)
                        ?: ""
                    return@map TemplatePackSyncState.Downloading(packId)
                }

                val latestFailed = infos.firstOrNull { it.state == WorkInfo.State.FAILED }
                if (latestFailed != null) {
                    val packId = latestFailed.outputData.getString(TemplatePackDownloadWorker.KEY_PACK_ID) ?: ""
                    val msg = latestFailed.outputData.getString(TemplatePackDownloadWorker.KEY_ERROR)
                        ?: "Échec du téléchargement"
                    return@map TemplatePackSyncState.Failed(packId, msg)
                }

                val latestSuccess = infos.firstOrNull { it.state == WorkInfo.State.SUCCEEDED }
                if (latestSuccess != null) {
                    val packId = latestSuccess.outputData.getString(TemplatePackDownloadWorker.KEY_PACK_ID) ?: ""
                    val count = latestSuccess.outputData.getInt(TemplatePackDownloadWorker.KEY_INSTALLED_COUNT, 0)
                    return@map TemplatePackSyncState.Completed(packId, count)
                }

                TemplatePackSyncState.Idle
            }

    override fun schedulePackDownload(packId: String) {
        val request = OneTimeWorkRequestBuilder<TemplatePackDownloadWorker>()
            .addTag(TAG_PACK_DOWNLOAD)
            .addTag("$PACK_TAG_PREFIX$packId")
            .setInputData(workDataOf(TemplatePackDownloadWorker.KEY_PACK_ID to packId))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            "pack_download_$packId",
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    override suspend fun installPackNow(packId: String): AppResult<Int> = withContext(ioDispatcher) {
        try {
            val pack = readCatalogEntries().firstOrNull { it.id == packId }
                ?: return@withContext AppResult.Error("Pack introuvable: $packId")

            val packCacheDir = File(context.filesDir, "templates/packs/$packId").apply { mkdirs() }
            var installedCount = 0

            for (assetPath in pack.templateFiles) {
                val rawJson = context.assets.open(assetPath)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val hash = templateParser.computeSha256(rawJson)
                val parsed = templateParser.parseAndValidate(rawJson)
                if (parsed is AppResult.Error) {
                    return@withContext parsed
                }
                val domainTemplate = (parsed as AppResult.Success).data
                File(packCacheDir, "${domainTemplate.id}.json").writeText(rawJson, Charsets.UTF_8)
                val (templateEntity, shotEntities) = domainTemplate.toEntities(hash)
                templateDao.upsertTemplateWithShots(templateEntity, shotEntities)
                installedCount++
            }

            preferencesDataSource.markPackInstalled(packId)
            AppResult.Success(installedCount)
        } catch (e: Exception) {
            AppResult.Error("Erreur d'installation du pack $packId : ${e.message}", e)
        }
    }

    companion object {
        private const val TAG_PACK_DOWNLOAD = "template_pack_download"
        private const val PACK_TAG_PREFIX = "pack:"
    }
}
