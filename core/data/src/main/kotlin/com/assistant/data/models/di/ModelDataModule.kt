package com.assistant.data.models.di

import com.assistant.domain.common.AppDispatchers
import com.assistant.data.models.catalog.ModelCatalogDataSource
import com.assistant.data.models.catalog.ModelCatalogSource
import com.assistant.data.models.download.DownloadClient
import com.assistant.data.models.download.ModelDownloader
import com.assistant.data.models.install.ModelInstallScope
import com.assistant.data.models.repository.ModelRepositoryImpl
import com.assistant.data.residency.RepositoryModelResolver
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.residency.ModelResolver
import dagger.Binds
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class ModelDataModule {

    @Binds
    @Singleton
    abstract fun bindModelRepository(impl: ModelRepositoryImpl): ModelRepository

    @Binds
    @Singleton
    abstract fun bindModelCatalogSource(impl: ModelCatalogDataSource): ModelCatalogSource

    @Binds
    @Singleton
    abstract fun bindModelResolver(impl: RepositoryModelResolver): ModelResolver

    @Binds
    @Singleton
    abstract fun bindDownloadClient(impl: ModelDownloader): DownloadClient

    companion object {
        @Provides
        @Singleton
        @ModelInstallScope
        fun provideModelInstallScope(dispatchers: AppDispatchers): CoroutineScope =
            CoroutineScope(SupervisorJob() + dispatchers.default)
    }
}
