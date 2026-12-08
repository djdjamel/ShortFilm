package com.shortfilm.app

import android.app.Application
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.RenderJobRepository
import com.shortfilm.domain.repository.SettingsRepository
import com.shortfilm.domain.repository.TemplateRepository
import com.shortfilm.engine.renderer.FilmRenderEngine
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.HiltAndroidApp
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AppQualificationEntryPoint {
    fun filmRenderEngine(): FilmRenderEngine
    fun projectRepository(): ProjectRepository
    fun templateRepository(): TemplateRepository
    fun renderJobRepository(): RenderJobRepository
    fun settingsRepository(): SettingsRepository
}

@HiltAndroidApp
class ShortFilmApplication : Application() {

    @Inject
    lateinit var renderJobRepository: RenderJobRepository

    @Inject
    @Dispatcher(SfDispatchers.IO)
    lateinit var ioDispatcher: CoroutineDispatcher

    private val appScope by lazy { CoroutineScope(SupervisorJob() + ioDispatcher) }

    override fun onCreate() {
        super.onCreate()
        appScope.launch {
            runCatching {
                renderJobRepository.reconcileOrphanedJobs(System.currentTimeMillis())
            }
        }
    }
}
