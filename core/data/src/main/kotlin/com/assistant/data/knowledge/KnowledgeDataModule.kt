package com.assistant.data.knowledge

import com.assistant.domain.knowledge.DocumentImporter
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.retrieval.KeywordSearch
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class KnowledgeDataModule {

    @Binds
    @Singleton
    abstract fun bindKnowledgeRepository(impl: KnowledgeRepositoryImpl): KnowledgeRepository

    @Binds
    @Singleton
    abstract fun bindKeywordSearch(impl: KeywordSearchImpl): KeywordSearch

    @Binds
    abstract fun bindDocumentImporter(impl: ImportDocumentUseCase): DocumentImporter
}
