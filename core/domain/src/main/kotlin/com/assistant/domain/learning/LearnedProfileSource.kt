package com.assistant.domain.learning

import com.assistant.domain.prompt.ProfileSource
import kotlinx.coroutines.flow.firstOrNull

/** [ProfileSource] built from confirmed memory items and measured skills (F7.7, PRAGMA_FINDINGS S5). */
class LearnedProfileSource(private val learningRepository: LearningRepository) : ProfileSource {

    override suspend fun profileSection(): String? {
        val confirmedItems = learningRepository.getConfirmedMemoryItems()
        val skills = learningRepository.getSkillsFlow().firstOrNull() ?: emptyList()
        return LearningEngine.buildUserProfilePromptSection(confirmedItems, skills, maxTokens = MAX_TOKENS)
            .takeIf { it.isNotBlank() }
    }

    private companion object {
        const val MAX_TOKENS = 250
    }
}
