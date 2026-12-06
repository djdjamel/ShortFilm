package com.shortfilm.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import com.shortfilm.core.database.dao.MusicTrackDao
import com.shortfilm.core.database.dao.ProjectDao
import com.shortfilm.core.database.dao.RenderJobDao
import com.shortfilm.core.database.dao.TemplateDao
import com.shortfilm.core.database.entity.MusicTrackEntity
import com.shortfilm.core.database.entity.ProjectEntity
import com.shortfilm.core.database.entity.ProjectShotEntity
import com.shortfilm.core.database.entity.RenderJobEntity
import com.shortfilm.core.database.entity.TemplateEntity
import com.shortfilm.core.database.entity.TemplateShotEntity
import com.shortfilm.core.database.entity.VideoTakeEntity

@Database(
    entities = [
        TemplateEntity::class,
        TemplateShotEntity::class,
        ProjectEntity::class,
        ProjectShotEntity::class,
        VideoTakeEntity::class,
        MusicTrackEntity::class,
        RenderJobEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class ShortFilmDatabase : RoomDatabase() {
    abstract fun templateDao(): TemplateDao
    abstract fun projectDao(): ProjectDao
    abstract fun musicTrackDao(): MusicTrackDao
    abstract fun renderJobDao(): RenderJobDao
}
