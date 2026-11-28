package com.assistant.engine.llm

import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.llm.LlmEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class EngineLlmModule {

    @Binds
    @Singleton
    abstract fun bindLlmEngine(impl: LiteRtLmEngine): LlmEngine

    @Binds
    @Singleton
    abstract fun bindEmbeddingEngine(impl: LlamaEmbeddingEngine): EmbeddingEngine
}
