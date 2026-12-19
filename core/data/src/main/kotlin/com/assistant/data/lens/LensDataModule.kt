package com.assistant.data.lens

import com.assistant.domain.lens.LanguageProfileRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LensDataModule {

    @Binds
    @Singleton
    abstract fun bindLanguageProfileRepository(impl: LanguageProfileRepositoryImpl): LanguageProfileRepository
}
