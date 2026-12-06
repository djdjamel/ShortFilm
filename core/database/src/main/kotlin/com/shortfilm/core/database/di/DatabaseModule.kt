package com.shortfilm.core.database.di

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStoreFile
import androidx.room.Room
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.ShortFilmDatabase
import com.shortfilm.core.database.dao.MusicTrackDao
import com.shortfilm.core.database.dao.ProjectDao
import com.shortfilm.core.database.dao.RenderJobDao
import com.shortfilm.core.database.dao.TemplateDao
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideShortFilmDatabase(
        @ApplicationContext context: Context
    ): ShortFilmDatabase = Room.databaseBuilder(
        context,
        ShortFilmDatabase::class.java,
        "short_film_maker.db"
    )
        .addMigrations(
            ShortFilmDatabase.MIGRATION_1_2,
            ShortFilmDatabase.MIGRATION_2_3
        )
        .fallbackToDestructiveMigrationOnDowngrade(true)
        .build()

    @Provides
    fun provideTemplateDao(db: ShortFilmDatabase): TemplateDao = db.templateDao()

    @Provides
    fun provideProjectDao(db: ShortFilmDatabase): ProjectDao = db.projectDao()

    @Provides
    fun provideMusicTrackDao(db: ShortFilmDatabase): MusicTrackDao = db.musicTrackDao()

    @Provides
    fun provideRenderJobDao(db: ShortFilmDatabase): RenderJobDao = db.renderJobDao()

    @Provides
    @Singleton
    fun providePreferencesDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> = PreferenceDataStoreFactory.create {
        context.preferencesDataStoreFile("short_film_settings")
    }

    @Provides
    @Dispatcher(SfDispatchers.IO)
    fun provideIoDispatcher(): CoroutineDispatcher = Dispatchers.IO

    @Provides
    @Dispatcher(SfDispatchers.Default)
    fun provideDefaultDispatcher(): CoroutineDispatcher = Dispatchers.Default

    @Provides
    @Dispatcher(SfDispatchers.Main)
    fun provideMainDispatcher(): CoroutineDispatcher = Dispatchers.Main
}
