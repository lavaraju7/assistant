package com.assistant.domain.learning

/**
 * Skill categories representing dimensions evaluated in the system (ARCHITECTURE.md section 11).
 */
enum class SkillCategory {
    COMMUNICATION,     // The 10 F4 communication dimensions (clarity, conciseness, etc.)
    INTERVIEW_CONTENT, // The 6 technical + 5 behavioural content dimensions
    SPEECH,            // Measured speech metrics (pace_wpm, pause_duration, filler_rate, etc.)
    TOPIC_KNOWLEDGE    // Per-topic knowledge (e.g. distributed_systems, algorithms)
}

/**
 * Skill performance trend comparing recent performance against prior baseline (ARCHITECTURE.md section 11).
 */
enum class SkillTrend {
    IMPROVING,
    REGRESSING,
    STABLE,
    INSUFFICIENT_DATA
}

/**
 * A tracked skill row (F10.1). Derived only by code from stored assessments and metrics.
 *
 * Hard Rule 6 / F10.3: One isolated response never changes a skill score.
 * A skill's level is provisional (null level, not used for adaptation) until it has
 * at least 3 observations from at least 2 sessions.
 */
data class Skill(
    val id: String,
    val category: SkillCategory,
    val name: String,
    val level: Double? = null, // null when provisional; weighted 1.0..5.0 or metric value when established
    val isProvisional: Boolean = true,
    val observationCount: Int = 0,
    val sessionCount: Int = 0,
    val spread: Double = 0.0, // standard deviation of scores across observations
    val trend: SkillTrend = SkillTrend.INSUFFICIENT_DATA,
    val lastAssessedAt: Long = 0L
)

/**
 * An individual observation feeding a skill (F10.1, F10.4).
 */
data class SkillObservation(
    val id: String,
    val skillId: String,
    val sessionId: String,
    val score: Double, // 1.0..5.0 band or measured metric value
    val timestamp: Long,
    val evidence: String,
    val turnId: String? = null,
    val recordingId: String? = null,
    val isPositive: Boolean = true
)

/**
 * Types of personal memory items (ARCHITECTURE.md section 11).
 */
enum class MemoryItemType {
    PREFERENCE,
    GOAL,
    RECURRING_MISTAKE,
    STRENGTH
}

/**
 * Status of personal memory items (F10.5, ARCHITECTURE.md section 11).
 * Suggested items from LLM require confirmation; rejected items are suppressed and excluded everywhere.
 */
enum class MemoryItemStatus {
    SUGGESTED,
    CONFIRMED,
    REJECTED
}

/**
 * Personal memory item (F10.1, F10.5).
 */
data class MemoryItem(
    val id: String,
    val type: MemoryItemType,
    val status: MemoryItemStatus = MemoryItemStatus.CONFIRMED,
    val content: String,
    val skillId: String? = null,
    val createdAt: Long,
    val updatedAt: Long
)

/**
 * Quality rating for evidence (Task 7 / F10.4).
 */
enum class EvidenceQuality {
    UNRATED,
    POSITIVE, // Thumbs up
    NEGATIVE  // Thumbs down
}

/**
 * Supporting evidence linked to a memory item (F10.4).
 */
data class MemoryEvidence(
    val id: String,
    val memoryItemId: String,
    val sessionId: String,
    val turnId: String? = null,
    val recordingId: String? = null,
    val assessmentId: String? = null,
    val excerpt: String,
    val timestamp: Long,
    val quality: EvidenceQuality = EvidenceQuality.UNRATED
)

/**
 * Spaced repetition review card on a Leitner schedule (1, 3, 7, 14, 30 days) per ARCHITECTURE.md section 11.
 */
data class ReviewCard(
    val id: String,
    val skillId: String,
    val topic: String? = null,
    val box: Int = 1, // 1 to 5
    val nextReviewDue: Long,
    val lastReviewedAt: Long? = null,
    val consecutiveSuccesses: Int = 0
) {
    companion object {
        val LEITNER_SCHEDULE_DAYS = listOf(1, 3, 7, 14, 30)
        const val DAY_MS = 24 * 60 * 60 * 1000L

        fun computeNextDue(box: Int, fromTimeMs: Long): Long {
            val clampedBox = box.coerceIn(1, LEITNER_SCHEDULE_DAYS.size)
            val intervalDays = LEITNER_SCHEDULE_DAYS[clampedBox - 1]
            return fromTimeMs + intervalDays * DAY_MS
        }
    }
}

/**
 * Historical record of an exercise attempt (F10.1).
 */
data class ExerciseAttempt(
    val id: String,
    val exerciseId: String,
    val sessionId: String? = null,
    val completedAt: Long,
    val score: Double? = null,
    val notes: String? = null
)

/**
 * Exercise recommendation output from deterministic ranking (F11.2).
 */
data class ExerciseRecommendation(
    val exerciseId: String,
    val title: String,
    val prompt: String,
    val reason: String,
    val priority: Int, // 1 = highest (due review card), 2 = weakest skill, 3 = unpractised / routine
    val targetSkillId: String? = null,
    val reviewCardId: String? = null
)

/**
 * Candidate problem occurrence for recurring pattern detection.
 */
data class ProblemOccurrence(
    val problemKey: String,
    val sessionId: String,
    val quote: String,
    val timestamp: Long
)

/**
 * Result of recurring pattern detection.
 */
data class RecurringMistakeCandidate(
    val problemKey: String,
    val sessionIds: List<String>,
    val evidenceExcerpts: List<String>,
    val suggestedContent: String
)
