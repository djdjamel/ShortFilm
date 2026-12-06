package com.shortfilm.app

import android.app.Application
import com.shortfilm.core.common.Dispatcher
import com.shortfilm.core.common.SfDispatchers
import com.shortfilm.domain.repository.RenderJobRepository
import dagger.hilt.android.HiltAndroidApp
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import javax.inject.Inject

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
