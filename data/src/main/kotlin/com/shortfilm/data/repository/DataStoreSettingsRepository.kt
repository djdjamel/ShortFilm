package com.shortfilm.data.repository

import android.content.Context
import com.shortfilm.core.common.AppResult
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.core.database.preferences.UserPreferencesDataSource
import com.shortfilm.domain.model.AspectRatio
import com.shortfilm.domain.model.ExperienceMode
import com.shortfilm.domain.model.RenderProfile
import com.shortfilm.domain.model.UserSettings
import com.shortfilm.domain.repository.SettingsRepository
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesDataSource: UserPreferencesDataSource,
    @Dispatcher(SfDispatchers.IO) private val ioDispatcher: CoroutineDispatcher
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

    override suspend fun setHasCompletedOnboarding(completed: Boolean) {
        preferencesDataSource.setHasCompletedOnboarding(completed)
    }

    override suspend fun clearTemporaryCache(): AppResult<Long> = withContext(ioDispatcher) {
        try {
            val freed = clearTemporaryCacheFiles(context.cacheDir)
            AppResult.Success(freed)
        } catch (e: Exception) {
            AppResult.Error("Erreur lors du nettoyage du cache : ${e.message}", e)
        }
    }

    companion object {
        private val TEMP_SUBDIRS = setOf("pack_staging", "transitions", "render_tmp", "renders")

        internal fun clearTemporaryCacheFiles(cacheRoot: File): Long {
            if (!cacheRoot.exists()) return 0L
            var freedBytes = 0L
            cacheRoot.listFiles()?.forEach { child ->
                val isTempDir = child.isDirectory && child.name in TEMP_SUBDIRS
                val isTempFile = child.isFile && (
                    child.name.endsWith(".tmp", ignoreCase = true) ||
                        child.name.endsWith(".part", ignoreCase = true) ||
                        child.name.endsWith(".mp4", ignoreCase = true)
                    )
                if (isTempDir || isTempFile) {
                    freedBytes += sizeBytesOf(child)
                    child.deleteRecursively()
                }
            }
            return freedBytes
        }

        private fun sizeBytesOf(target: File): Long =
            if (target.isFile) target.length()
            else target.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
