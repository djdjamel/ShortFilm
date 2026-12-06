package com.shortfilm.data.repository

import com.shortfilm.core.database.preferences.UserPreferencesDataSource
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.UserSettings
import com.shortfilm.domain.repository.SettingsRepository
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    private val preferencesDataSource: UserPreferencesDataSource
) : SettingsRepository {

    override val userSettings: Flow<UserSettings> = preferencesDataSource.userSettings

    override suspend fun setDefaultExperienceMode(mode: ExperienceMode) {
        preferencesDataSource.setDefaultExperienceMode(mode)
    }

    override suspend fun setPreferredRenderProfile(profile: RenderProfile) {
        preferencesDataSource.setPreferredRenderProfile(profile)
    }

    override suspend fun setPreferredAspectRatio(ratio: AspectRatio) {
        preferencesDataSource.setPreferredAspectRatio(ratio)
    }

    override suspend fun setKeepUnusedTakes(keep: Boolean) {
        preferencesDataSource.setKeepUnusedTakes(keep)
    }
}
