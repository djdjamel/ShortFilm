package com.shortfilm.core.database.preferences

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.UserSettings
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class UserPreferencesDataSource @Inject constructor(
    private val dataStore: DataStore<Preferences>
) {
    private object Keys {
        val DEFAULT_EXPERIENCE_MODE = stringPreferencesKey("default_experience_mode")
        val PREFERRED_RENDER_PROFILE = stringPreferencesKey("preferred_render_profile")
        val PREFERRED_ASPECT_RATIO = stringPreferencesKey("preferred_aspect_ratio")
        val KEEP_UNUSED_TAKES = booleanPreferencesKey("keep_unused_takes")
        val HAS_COMPLETED_ONBOARDING = booleanPreferencesKey("has_completed_onboarding")
        val INSTALLED_PACK_IDS = stringSetPreferencesKey("installed_pack_ids")
    }

    val userSettings: Flow<UserSettings> = dataStore.data.map { prefs ->
        UserSettings(
            defaultExperienceMode = prefs[Keys.DEFAULT_EXPERIENCE_MODE]
                ?.let(ExperienceMode::fromId)
                ?: ExperienceMode.QUICK_CINEMA,
            preferredRenderProfile = prefs[Keys.PREFERRED_RENDER_PROFILE]
                ?.let(RenderProfile::fromId)
                ?: RenderProfile.CINEMATIC,
            preferredAspectRatio = prefs[Keys.PREFERRED_ASPECT_RATIO]
                ?.let(AspectRatio::fromCode)
                ?: AspectRatio.VERTICAL_9_16,
            keepUnusedTakes = prefs[Keys.KEEP_UNUSED_TAKES] ?: true,
            hasCompletedOnboarding = prefs[Keys.HAS_COMPLETED_ONBOARDING] ?: false
        )
    }

    val installedPackIds: Flow<Set<String>> = dataStore.data.map { prefs ->
        prefs[Keys.INSTALLED_PACK_IDS] ?: emptySet()
    }

    suspend fun setDefaultExperienceMode(mode: ExperienceMode) {
        dataStore.edit { it[Keys.DEFAULT_EXPERIENCE_MODE] = mode.id }
    }

    suspend fun setPreferredRenderProfile(profile: RenderProfile) {
        dataStore.edit { it[Keys.PREFERRED_RENDER_PROFILE] = profile.id }
    }

    suspend fun setPreferredAspectRatio(ratio: AspectRatio) {
        dataStore.edit { it[Keys.PREFERRED_ASPECT_RATIO] = ratio.code }
    }

    suspend fun setKeepUnusedTakes(keep: Boolean) {
        dataStore.edit { it[Keys.KEEP_UNUSED_TAKES] = keep }
    }

    suspend fun setHasCompletedOnboarding(completed: Boolean) {
        dataStore.edit { it[Keys.HAS_COMPLETED_ONBOARDING] = completed }
    }

    suspend fun markPackInstalled(packId: String) {
        dataStore.edit { prefs ->
            val current = prefs[Keys.INSTALLED_PACK_IDS] ?: emptySet()
            prefs[Keys.INSTALLED_PACK_IDS] = current + packId
        }
    }
}
