package com.shortfilm.data.sync

import android.content.Context
import android.util.Log
import com.shortfilm.core.common.AppResult
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.dao.MusicTrackDao
import com.shortfilm.core.database.dao.TemplateDao
import com.shortfilm.data.mapper.EntityMappers.toEntities
import com.shortfilm.data.mapper.EntityMappers.toEntity
import com.shortfilm.domain.model.PackSource
import com.shortfilm.engine.template.TemplateParser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AssetTemplateSynchronizer @Inject constructor(
    @ApplicationContext private val context: Context,
    private val templateDao: TemplateDao,
    private val musicTrackDao: MusicTrackDao,
    private val templateParser: TemplateParser,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
) {
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var hasSyncedInSession = false

    suspend fun ensureSynced(): AppResult<Int> = mutex.withLock {
        if (hasSyncedInSession) {
            return AppResult.Success(0)
        }
        withContext(ioDispatcher) {
            try {
                val indexRaw = readAssetText("templates/index.json")
                val indexResult = templateParser.parseIndex(indexRaw)
                if (indexResult is AppResult.Error) {
                    Log.e(TAG, "parseIndex failed: ${indexResult.message}", indexResult.cause)
                    return@withContext indexResult
                }
                val indexDto = (indexResult as AppResult.Success).data

                if (indexDto.musicTracks.isNotEmpty()) {
                    val musicEntities = indexDto.musicTracks
                        .map(templateParser::mapMusicTrack)
                        .map { it.toEntity() }
                    musicTrackDao.upsertMusicTracks(musicEntities)
                }

                val existingHashes = templateDao.getTemplateHashes()
                    .associate { it.id to it.rawJsonHash }

                val knownMusicIds = indexDto.musicTracks
                    .map { it.id }
                    .toSet()
                    .takeIf { it.isNotEmpty() }

                var updatedCount = 0
                for (filePath in indexDto.templateFiles) {
                    val rawJson = readAssetText(filePath)
                    val hash = templateParser.computeSha256(rawJson)
                    val parsed = templateParser.parseAndValidate(rawJson, knownMusicIds)
                    if (parsed is AppResult.Error) {
                        Log.e(TAG, "Validation failed for $filePath: ${parsed.message}", parsed.cause)
                        return@withContext parsed
                    }
                    val domainTemplate = (parsed as AppResult.Success).data
                    if (existingHashes[domainTemplate.id] != hash) {
                        val (templateEntity, shotEntities) = domainTemplate.toEntities(hash)
                        templateDao.upsertTemplateWithShots(templateEntity, shotEntities)
                        updatedCount++
                    }
                }

                // Refresh already-installed bundled pack templates if their asset JSON changed (e.g. schema v1 -> v2 previews)
                val catalogEntries = runCatching {
                    val packCatalogRaw = readAssetText("packs/packs_catalog.json")
                    json.decodeFromString(TemplatePackCatalogDto.serializer(), packCatalogRaw).packs
                }.getOrDefault(emptyList())

                for (pack in catalogEntries) {
                    if (pack.toPackSource() !is PackSource.BundledAsset) continue
                    for (filePath in pack.templateFiles) {
                        val rawJson = runCatching { readAssetText(filePath) }.getOrNull() ?: continue
                        val hash = templateParser.computeSha256(rawJson)
                        val parsed = templateParser.parseAndValidate(rawJson, knownMusicIds)
                        if (parsed is AppResult.Error) {
                            Log.w(TAG, "Bundled pack template validation skipped ($filePath): ${parsed.message}")
                            continue
                        }
                        val domainTemplate = (parsed as AppResult.Success).data
                        val oldHash = existingHashes[domainTemplate.id]
                        if (oldHash != null && oldHash != hash) {
                            val (templateEntity, shotEntities) = domainTemplate.toEntities(hash)
                            templateDao.upsertTemplateWithShots(templateEntity, shotEntities)
                            updatedCount++
                        }
                    }
                }

                hasSyncedInSession = true
                AppResult.Success(updatedCount)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to synchronize bundled templates: ${e.message}", e)
                AppResult.Error("Failed to synchronize bundled templates: ${e.message}", e)
            }
        }
    }

    private fun readAssetText(assetPath: String): String =
        context.assets.open(assetPath).bufferedReader(Charsets.UTF_8).use { it.readText() }

    companion object {
        private const val TAG = "AssetTemplateSync"
    }
}
