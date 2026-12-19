package com.assistant.data.learning

import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.RecommendationChoiceRepository
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class LearningDataModule {

    @Binds
    @Singleton
    abstract fun bindLearningRepository(impl: LearningRepositoryImpl): LearningRepository

    @Binds
    @Singleton
    abstract fun bindRecommendationChoiceRepository(
        impl: RecommendationChoiceRepositoryImpl
    ): RecommendationChoiceRepository

    @Binds
    @Singleton
    abstract fun bindLearningPreferencesRepository(
        impl: LearningPreferencesRepositoryImpl
    ): LearningPreferencesRepository
}
