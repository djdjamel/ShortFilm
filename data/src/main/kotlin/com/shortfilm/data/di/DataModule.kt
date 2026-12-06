package com.shortfilm.data.di

import com.shortfilm.data.entitlement.LocalBillingEntitlementManager
import com.shortfilm.data.repository.DataStoreSettingsRepository
import com.shortfilm.data.repository.OfflineFirstProjectRepository
import com.shortfilm.data.repository.OfflineFirstRenderJobRepository
import com.shortfilm.data.repository.OfflineFirstTemplateRepository
import com.shortfilm.data.sync.WorkManagerTemplatePackManager
import com.shortfilm.domain.repository.EntitlementManager
import com.shortfilm.domain.repository.ProjectRepository
import com.shortfilm.domain.repository.RenderJobRepository
import com.shortfilm.domain.repository.SettingsRepository
import com.shortfilm.domain.repository.TemplatePackManager
import com.shortfilm.domain.repository.TemplateRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class DataModule {

    @Binds
    @Singleton
    abstract fun bindTemplateRepository(
        impl: OfflineFirstTemplateRepository
    ): TemplateRepository

    @Binds
    @Singleton
    abstract fun bindProjectRepository(
        impl: OfflineFirstProjectRepository
    ): ProjectRepository

    @Binds
    @Singleton
    abstract fun bindSettingsRepository(
        impl: DataStoreSettingsRepository
    ): SettingsRepository

    @Binds
    @Singleton
    abstract fun bindEntitlementManager(
        impl: LocalBillingEntitlementManager
    ): EntitlementManager

    @Binds
    @Singleton
    abstract fun bindTemplatePackManager(
        impl: WorkManagerTemplatePackManager
    ): TemplatePackManager

    @Binds
    @Singleton
    abstract fun bindRenderJobRepository(
        impl: OfflineFirstRenderJobRepository
    ): RenderJobRepository
}
