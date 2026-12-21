package com.assistant.domain.learning

import kotlinx.coroutines.flow.Flow

/**
 * Domain port for personal memory, skills, spaced repetition review cards,
 * and exercise tracking (ARCHITECTURE.md section 11 & docs/SPEC.md F10, F11, F12).
 * Pure JVM interface with zero Android imports (Hard Rule 9).
 */
interface LearningRepository {

    // --- Skills & Observations ---
    fun getSkillsFlow(): Flow<List<Skill>>
    fun getSkill(id: String): Flow<Skill?>
    suspend fun saveSkill(skill: Skill)
    suspend fun recordObservations(observations: List<SkillObservation>)
    suspend fun getObservationsForSkill(skillId: String): List<SkillObservation>
    suspend fun getAllObservations(): List<SkillObservation>

    /** Stops [skillId] steering recommendations and the plan; its measurements stay. Reversible with [restoreSkill]. */
    suspend fun dismissSkill(skillId: String, nowMs: Long)
    suspend fun restoreSkill(skillId: String)

    /**
     * Removes the rating with its observations and review cards, for good. Recordings and their
     * measurements stay, and a later evaluation can notice the skill again.
     */
    suspend fun deleteSkill(skillId: String): Unit = throw UnsupportedOperationException("deleteSkill")

    // --- Personal Memory Items & Evidence ---
    fun getMemoryItemsFlow(): Flow<List<MemoryItem>>
    suspend fun getConfirmedMemoryItems(): List<MemoryItem>
    suspend fun saveMemoryItem(item: MemoryItem): String
    suspend fun updateMemoryItemStatus(id: String, status: MemoryItemStatus)
    suspend fun deleteMemoryItem(id: String)
    suspend fun addMemoryEvidence(evidence: List<MemoryEvidence>)
    suspend fun getEvidenceForMemoryItem(memoryItemId: String): List<MemoryEvidence>

    // --- Leitner Review Cards ---
    fun getReviewCardsFlow(): Flow<List<ReviewCard>>
    suspend fun getDueReviewCards(nowMs: Long): List<ReviewCard>
    suspend fun saveReviewCard(card: ReviewCard)
    suspend fun deleteReviewCard(id: String)

    // --- Exercise Attempts ---
    fun getExerciseAttemptsFlow(): Flow<List<ExerciseAttempt>>
    suspend fun recordExerciseAttempt(attempt: ExerciseAttempt)
    suspend fun getExerciseAttempts(): List<ExerciseAttempt>

    // --- Assessment Feedback (Task 7) ---
    suspend fun updateAssessmentFeedback(assessmentId: String, quality: EvidenceQuality)

    // --- Clear / Wipe (F10.5) ---
    suspend fun clearAll()
}
