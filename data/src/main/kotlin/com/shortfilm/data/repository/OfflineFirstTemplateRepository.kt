package com.shortfilm.data.repository

import com.shortfilm.core.common.AppResult
import com.shortfilm.core.database.dao.MusicTrackDao
import com.shortfilm.core.database.dao.TemplateDao
import com.shortfilm.data.mapper.EntityMappers.toDomain
import com.shortfilm.data.sync.AssetTemplateSynchronizer
import com.shortfilm.domain.model.FilmTemplate
import com.shortfilm.domain.model.MusicTrack
import com.shortfilm.domain.model.TemplateCategory
import com.shortfilm.domain.repository.TemplateRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class OfflineFirstTemplateRepository @Inject constructor(
    private val templateDao: TemplateDao,
    private val musicTrackDao: MusicTrackDao,
    private val synchronizer: AssetTemplateSynchronizer
) : TemplateRepository {

    override suspend fun ensureSeeded(): AppResult<Int> = synchronizer.ensureSynced()

    override fun observeTemplates(category: TemplateCategory?): Flow<List<FilmTemplate>> {
        val source = if (category == null) {
            templateDao.observeAllTemplatesWithShots()
        } else {
            templateDao.observeTemplatesByCategoryWithShots(category.id)
        }
        return source
            .onStart { synchronizer.ensureSynced() }
            .map { relations -> relations.map { it.toDomain() } }
    }

    override fun observeTemplateById(templateId: String): Flow<FilmTemplate?> =
        templateDao.observeTemplateWithShots(templateId)
            .onStart { synchronizer.ensureSynced() }
            .map { it?.toDomain() }

    override suspend fun getTemplateById(templateId: String): FilmTemplate? {
        synchronizer.ensureSynced()
        return templateDao.getTemplateWithShots(templateId)?.toDomain()
    }

    override fun observeMusicTracks(): Flow<List<MusicTrack>> =
        musicTrackDao.observeAllMusicTracks()
            .onStart { synchronizer.ensureSynced() }
            .map { list -> list.map { it.toDomain() } }
}
