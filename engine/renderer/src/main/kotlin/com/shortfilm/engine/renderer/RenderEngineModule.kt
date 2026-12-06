package com.shortfilm.engine.renderer

import com.shortfilm.engine.effects.GlTransitionRenderer
import com.shortfilm.engine.effects.TransitionRenderer
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class RenderEngineModule {

    @Binds
    @Singleton
    abstract fun bindThermalMonitor(impl: AndroidThermalMonitor): ThermalMonitor

    @Binds
    @Singleton
    abstract fun bindStorageSpaceProvider(impl: StatFsStorageSpaceProvider): StorageSpaceProvider

    @Binds
    @Singleton
    abstract fun bindMediaContainerValidator(impl: AndroidMediaContainerValidator): MediaContainerValidator

    companion object {
        @Provides
        @Singleton
        fun provideTransitionRenderer(): TransitionRenderer = GlTransitionRenderer()
    }
}
