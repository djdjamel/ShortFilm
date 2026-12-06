package com.shortfilm.core.database

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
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
    version = 3,
    exportSchema = true
)
abstract class ShortFilmDatabase : RoomDatabase() {
    abstract fun templateDao(): TemplateDao
    abstract fun projectDao(): ProjectDao
    abstract fun musicTrackDao(): MusicTrackDao
    abstract fun renderJobDao(): RenderJobDao

    companion object {
        val MIGRATION_1_2_STATEMENTS: List<String> = listOf(
            "ALTER TABLE render_jobs ADD COLUMN optionsJson TEXT",
            "ALTER TABLE render_jobs ADD COLUMN tempFilePath TEXT",
            "ALTER TABLE render_jobs ADD COLUMN startedAtEpochMs INTEGER",
            "ALTER TABLE render_jobs ADD COLUMN finishedAtEpochMs INTEGER"
        )

        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_1_2_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }

        val MIGRATION_2_3_STATEMENTS: List<String> = listOf(
            "ALTER TABLE templates ADD COLUMN thumbnailUri TEXT",
            "ALTER TABLE templates ADD COLUMN previewVideoUri TEXT"
        )

        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                MIGRATION_2_3_STATEMENTS.forEach { sql -> db.execSQL(sql) }
            }
        }
    }
}
