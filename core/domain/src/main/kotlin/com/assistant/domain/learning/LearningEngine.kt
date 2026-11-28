package com.assistant.domain.learning

import com.assistant.domain.practice.PracticeExercise
import com.assistant.domain.prompt.HeuristicTokenizer
import com.assistant.domain.prompt.Tokenizer
import com.assistant.domain.speech.metrics.MetricBaseline
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure JVM Learning Engine implementing rules from ARCHITECTURE.md section 11 and docs/SPEC.md F10, F11, F12.
 *
 * Hard Rules enforced:
 * - Hard Rule 4: LLM output is untrusted; suggestions are separate and unconfirmed by default.
 * - Hard Rule 5: Measured values and model opinions stay separate.
 * - Hard Rule 6: A single response never changes a skill score.
 * - Hard Rule 7 & F6.9: Nothing about the user's psychology, personality, or intelligence is inferred or displayed.
 * - Hard Rule 9: Pure JVM, zero Android imports.
 */
object LearningEngine {

    private val tokenizer: Tokenizer = HeuristicTokenizer()

    // Forbidden psychological / personality words per Hard Rule 7 & F6.9
    val FORBIDDEN_PSYCHOLOGICAL_TERMS: Set<String> = setOf(
        "confident",
        "confidence",
        "nervous",
        "nervousness",
        "anxious",
        "anxiety",
        "shy",
        "shyness",
        "timid",
        "introvert",
        "introverted",
        "extrovert",
        "extroverted",
        "arrogant",
        "smart",
        "stupid",
        "personality",
        "psychological",
        "fearful",
        "insecure",
        "neurotic",
        "neuroticism"
    )

    /**
     * Computes a skill's level, provisional status, spread, and performance trend.
     *
     * Rules (ARCHITECTURE.md section 11):
     * - Hard Rule 6 / F10.3: One isolated response never changes a skill score.
     *   A skill's level is provisional (null level, not used for adaptation) until it has
     *   at least 3 observations from at least 2 distinct sessions.
     * - When established, level is the exponentially weighted mean of observations (recent observations weighted higher).
     * - Spread is standard deviation of scores across observations.
     * - Improvement/regression: mean of last 3 observations vs 3 before, flagged when difference >= 1.0 band.
     */
    fun computeSkillStatus(
        skillId: String,
        category: SkillCategory,
        name: String,
        observations: List<SkillObservation>,
        customTrendThreshold: Double? = null
    ): Skill {
        if (observations.isEmpty()) {
            return Skill(
                id = skillId,
                category = category,
                name = name,
                level = null,
                isProvisional = true,
                observationCount = 0,
                sessionCount = 0,
                spread = 0.0,
                trend = SkillTrend.INSUFFICIENT_DATA,
                lastAssessedAt = 0L
            )
        }

        val sorted = observations.sortedBy { it.timestamp }
        val observationCount = sorted.size
        val distinctSessions = sorted.map { it.sessionId }.distinct()
        val sessionCount = distinctSessions.size
        val lastAssessedAt = sorted.last().timestamp

        // Provisional Rule (F10.3 / Hard Rule 6):
        // Provisional until >= 3 observations from >= 2 sessions.
        val isProvisional = observationCount < 3 || sessionCount < 2

        val level = if (isProvisional) {
            null
        } else {
            // Exponentially weighted mean: weight = (1 - alpha)^(age) with alpha = 0.20
            val alpha = 0.20
            var weightedSum = 0.0
            var totalWeight = 0.0
            for (i in 0 until observationCount) {
                val age = observationCount - 1 - i
                val weight = (1.0 - alpha).pow(age.toDouble())
                weightedSum += sorted[i].score * weight
                totalWeight += weight
            }
            val rawWeighted = if (totalWeight > 0.0) weightedSum / totalWeight else sorted.last().score
            (rawWeighted * 100.0).roundToInt() / 100.0
        }

        // Spread: standard deviation across observations
        val meanScore = sorted.map { it.score }.average()
        val variance = sorted.map { (it.score - meanScore).pow(2.0) }.average()
        val spread = ((sqrt(variance) * 100.0).roundToInt() / 100.0)

        // Trend: Improvement and regression rule (ARCHITECTURE.md section 11)
        // Mean of last 3 observations vs 3 before, flagged when difference >= threshold (default 1.0 band)
        val trend = if (observationCount < 6) {
            SkillTrend.INSUFFICIENT_DATA
        } else {
            val recentMean = sorted.takeLast(3).map { it.score }.average()
            val priorMean = sorted.dropLast(3).takeLast(3).map { it.score }.average()
            val delta = recentMean - priorMean
            val threshold = customTrendThreshold ?: 1.0

            when {
                delta >= threshold -> SkillTrend.IMPROVING
                delta <= -threshold -> SkillTrend.REGRESSING
                else -> SkillTrend.STABLE
            }
        }

        return Skill(
            id = skillId,
            category = category,
            name = name,
            level = level,
            isProvisional = isProvisional,
            observationCount = observationCount,
            sessionCount = sessionCount,
            spread = spread,
            trend = trend,
            lastAssessedAt = lastAssessedAt
        )
    }

    /**
     * Recurring pattern detection (ARCHITECTURE.md section 11 / F10.2):
     * "the same problem key in at least three of the last eight relevant sessions creates a `recurring_mistake` item."
     *
     * User control (F10.5):
     * If the user previously marked this item as REJECTED, it is suppressed everywhere and NOT recreated.
     */
    fun detectRecurringMistakes(
        occurrences: List<ProblemOccurrence>,
        existingMemoryItems: List<MemoryItem>,
        recentSessionIdsInOrder: List<String>,
        maxSessionsToLookBack: Int = 8,
        minSessionsThreshold: Int = 3
    ): List<RecurringMistakeCandidate> {
        val windowSessionIds = recentSessionIdsInOrder.takeLast(maxSessionsToLookBack).toSet()
        val relevantOccurrences = occurrences.filter { it.sessionId in windowSessionIds }

        val byProblem = relevantOccurrences.groupBy { it.problemKey }
        val candidates = mutableListOf<RecurringMistakeCandidate>()

        for ((problemKey, items) in byProblem) {
            val distinctSessions = items.map { it.sessionId }.distinct()
            if (distinctSessions.size >= minSessionsThreshold) {
                // Check against existing items for suppression or duplication
                val existingMatch = existingMemoryItems.find { item ->
                    item.type == MemoryItemType.RECURRING_MISTAKE &&
                            (item.skillId.equals(problemKey, ignoreCase = true) ||
                                    item.content.contains(problemKey.replace("_", " "), ignoreCase = true))
                }

                // If user rejected it, suppress completely!
                if (existingMatch?.status == MemoryItemStatus.REJECTED) {
                    continue
                }

                // If already confirmed or suggested, do not produce a duplicate
                if (existingMatch != null) {
                    continue
                }

                val quotes = items.map { it.quote }.filter { it.isNotBlank() }.distinct()
                val formattedProblem = problemKey.replace("_", " ").lowercase()
                val content = "Watch for recurring issue: $formattedProblem."

                // Verify content does not violate Hard Rule 7
                if (containsForbiddenPsychologicalTerms(content)) {
                    continue
                }

                candidates.add(
                    RecurringMistakeCandidate(
                        problemKey = problemKey,
                        sessionIds = distinctSessions,
                        evidenceExcerpts = quotes,
                        suggestedContent = content
                    )
                )
            }
        }

        return candidates
    }

    /**
     * Spaced repetition: updates review card along Leitner schedule (1, 3, 7, 14, 30 days).
     * A good result promotes, a poor one resets to box 1 (ARCHITECTURE.md section 11).
     */
    fun updateReviewCard(
        card: ReviewCard,
        isSuccess: Boolean,
        nowMs: Long
    ): ReviewCard {
        return if (isSuccess) {
            val nextBox = minOf(card.box + 1, ReviewCard.LEITNER_SCHEDULE_DAYS.size)
            val nextDue = ReviewCard.computeNextDue(nextBox, nowMs)
            card.copy(
                box = nextBox,
                nextReviewDue = nextDue,
                lastReviewedAt = nowMs,
                consecutiveSuccesses = card.consecutiveSuccesses + 1
            )
        } else {
            val nextDue = ReviewCard.computeNextDue(1, nowMs)
            card.copy(
                box = 1,
                nextReviewDue = nextDue,
                lastReviewedAt = nowMs,
                consecutiveSuccesses = 0
            )
        }
    }

    /**
     * Creates a new review card for a weak skill or missed topic, placed in box 1 (due in 1 day).
     */
    fun createReviewCard(
        skillId: String,
        topic: String? = null,
        nowMs: Long
    ): ReviewCard {
        return ReviewCard(
            id = "card_${skillId}_${nowMs}",
            skillId = skillId,
            topic = topic,
            box = 1,
            nextReviewDue = ReviewCard.computeNextDue(1, nowMs),
            lastReviewedAt = null,
            consecutiveSuccesses = 0
        )
    }

    /**
     * Deterministic exercise recommendation ranking (F11.2, ARCHITECTURE.md section 11):
     * Ranking = due review cards first, then weakest non-provisional skills, then least recently practised.
     * Zero LLM call.
     */
    fun rankExerciseRecommendations(
        availableExercises: List<PracticeExercise>,
        skills: List<Skill>,
        reviewCards: List<ReviewCard>,
        attempts: List<ExerciseAttempt>,
        nowMs: Long,
        limit: Int = 3
    ): List<ExerciseRecommendation> {
        val recommendations = mutableListOf<ExerciseRecommendation>()
        val selectedExerciseIds = mutableSetOf<String>()

        val attemptsByExercise = attempts.groupBy { it.exerciseId }

        // 1. Due review cards first (sorted by most overdue)
        val dueCards = reviewCards
            .filter { it.nextReviewDue <= nowMs }
            .sortedBy { it.nextReviewDue } // older due date = more overdue

        for (card in dueCards) {
            val matchingExercise = availableExercises.find { ex ->
                ex.id !in selectedExerciseIds &&
                        (ex.targetSkills.any { it.equals(card.skillId, ignoreCase = true) } ||
                                (card.topic != null && ex.prompt.contains(card.topic, ignoreCase = true)))
            }
            if (matchingExercise != null) {
                selectedExerciseIds.add(matchingExercise.id)
                recommendations.add(
                    ExerciseRecommendation(
                        exerciseId = matchingExercise.id,
                        title = matchingExercise.title,
                        prompt = matchingExercise.prompt,
                        reason = "Review drill due: Practise ${card.skillId.replace('_', ' ')}",
                        priority = 1,
                        targetSkillId = card.skillId,
                        reviewCardId = card.id
                    )
                )
                if (recommendations.size >= limit) return recommendations
            }
        }

        // 2. Weakest non-provisional skills (lowest level first)
        val weakSkills = skills
            .filter { !it.isProvisional && it.level != null }
            .sortedBy { it.level } // lowest level first (e.g. 2.0 before 3.5)

        for (skill in weakSkills) {
            val matchingExercise = availableExercises.find { ex ->
                ex.id !in selectedExerciseIds &&
                        ex.targetSkills.any { it.equals(skill.id, ignoreCase = true) }
            }
            if (matchingExercise != null) {
                selectedExerciseIds.add(matchingExercise.id)
                val formattedSkill = skill.name.ifBlank { skill.id.replace('_', ' ') }
                recommendations.add(
                    ExerciseRecommendation(
                        exerciseId = matchingExercise.id,
                        title = matchingExercise.title,
                        prompt = matchingExercise.prompt,
                        reason = "Focus area: Strengthen $formattedSkill (current level ${skill.level})",
                        priority = 2,
                        targetSkillId = skill.id
                    )
                )
                if (recommendations.size >= limit) return recommendations
            }
        }

        // 3. Least recently practised (unpractised exercises first, then oldest completed)
        val remainingExercises = availableExercises
            .filter { it.id !in selectedExerciseIds }
            .sortedBy { ex ->
                val exAttempts = attemptsByExercise[ex.id]
                exAttempts?.maxOfOrNull { it.completedAt } ?: 0L
            }

        for (exercise in remainingExercises) {
            selectedExerciseIds.add(exercise.id)
            val lastAttempt = attemptsByExercise[exercise.id]?.maxOfOrNull { it.completedAt }
            val reason = if (lastAttempt == null || lastAttempt == 0L) {
                "Recommended drill: New exercise to try"
            } else {
                "Routine practice: Maintain broad skills"
            }
            recommendations.add(
                ExerciseRecommendation(
                    exerciseId = exercise.id,
                    title = exercise.title,
                    prompt = exercise.prompt,
                    reason = reason,
                    priority = 3,
                    targetSkillId = exercise.targetSkills.firstOrNull()
                )
            )
            if (recommendations.size >= limit) return recommendations
        }

        return recommendations
    }

    /**
     * Personalized baseline calculation (F6.10):
     * After at least 5 analysed sessions, computes median, IQR (Q3 - Q1), and P90.
     */
    fun computeMetricBaseline(
        values: List<Double>,
        sessionCount: Int
    ): MetricBaseline? {
        if (sessionCount < 5 || values.size < 5) return null

        val sorted = values.sorted()
        val n = sorted.size

        val median = computeMedian(sorted)
        val q1 = computeMedian(sorted.subList(0, n / 2))
        val q3 = computeMedian(sorted.subList((n + 1) / 2, n))
        val iqr = ((q3 - q1) * 100.0).roundToInt() / 100.0

        val p90Index = ((0.90 * n).toInt()).coerceIn(0, n - 1)
        val p90 = sorted[p90Index]

        return MetricBaseline(
            median = ((median * 100.0).roundToInt() / 100.0),
            iqr = iqr,
            p90 = ((p90 * 100.0).roundToInt() / 100.0),
            sessionCount = sessionCount
        )
    }

    private fun computeMedian(sorted: List<Double>): Double {
        if (sorted.isEmpty()) return 0.0
        val size = sorted.size
        return if (size % 2 == 1) {
            sorted[size / 2]
        } else {
            (sorted[size / 2 - 1] + sorted[size / 2]) / 2.0
        }
    }

    /**
     * Builds the <user_profile> prompt section (ARCHITECTURE.md section 6, 11).
     *
     * Rules:
     * - Only CONFIRMED memory items and non-provisional skills are included.
     * - REJECTED items are strictly excluded everywhere (and never reappear).
     * - SUGGESTED items are excluded until confirmed.
     * - Token budget: capped at [maxTokens] (250 tokens by default).
     * - Hard Rule 7: Zero psychological/personality terms.
     */
    fun buildUserProfilePromptSection(
        items: List<MemoryItem>,
        skills: List<Skill>,
        maxTokens: Int = 250
    ): String {
        val confirmedItems = items.filter {
            it.status == MemoryItemStatus.CONFIRMED && !containsForbiddenPsychologicalTerms(it.content)
        }
        val establishedSkills = skills.filter {
            !it.isProvisional && it.level != null && !containsForbiddenPsychologicalTerms(it.name)
        }

        if (confirmedItems.isEmpty() && establishedSkills.isEmpty()) {
            return ""
        }

        val lines = mutableListOf<String>()

        val goals = confirmedItems.filter { it.type == MemoryItemType.GOAL }
        if (goals.isNotEmpty()) {
            lines.add("Goals:")
            goals.forEach { lines.add("- ${it.content}") }
        }

        val preferences = confirmedItems.filter { it.type == MemoryItemType.PREFERENCE }
        if (preferences.isNotEmpty()) {
            lines.add("Preferences:")
            preferences.forEach { lines.add("- ${it.content}") }
        }

        val recurringMistakes = confirmedItems.filter { it.type == MemoryItemType.RECURRING_MISTAKE }
        if (recurringMistakes.isNotEmpty()) {
            lines.add("Recurring areas to watch:")
            recurringMistakes.forEach { lines.add("- ${it.content}") }
        }

        val strengths = confirmedItems.filter { it.type == MemoryItemType.STRENGTH }
        if (strengths.isNotEmpty()) {
            lines.add("Strengths:")
            strengths.forEach { lines.add("- ${it.content}") }
        }

        if (establishedSkills.isNotEmpty()) {
            lines.add("Established skills:")
            establishedSkills.forEach { skill ->
                lines.add("- ${skill.name}: level ${skill.level}/5.0 (based on ${skill.sessionCount} sessions)")
            }
        }

        var result = lines.joinToString("\n")
        var currentTokens = tokenizer.countTokens(result)

        // Truncate from bottom if exceeding token budget
        if (currentTokens > maxTokens) {
            val truncatedLines = lines.toMutableList()
            while (truncatedLines.isNotEmpty() && currentTokens > maxTokens) {
                truncatedLines.removeAt(truncatedLines.size - 1)
                result = truncatedLines.joinToString("\n")
                currentTokens = tokenizer.countTokens(result)
            }
        }

        return result
    }

    /**
     * Checks whether text contains any forbidden psychological or personality terms (Hard Rule 7 & F6.9).
     */
    fun containsForbiddenPsychologicalTerms(text: String): Boolean {
        if (text.isBlank()) return false
        val normalized = text.lowercase()
        return FORBIDDEN_PSYCHOLOGICAL_TERMS.any { term ->
            Regex("\\b${Regex.escape(term)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(normalized)
        }
    }
}
