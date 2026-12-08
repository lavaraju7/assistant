package com.assistant.domain.learning

import com.assistant.domain.evaluation.AssessmentListener
import com.assistant.domain.evaluation.AssessmentKind
import com.assistant.domain.evaluation.AssessmentRecord
import com.assistant.domain.learning.adaptive.TopicKnowledge
import kotlinx.coroutines.flow.first
import java.util.UUID

/**
 * Turns a saved, validated assessment into learning data (M10 Task 3a, ARCHITECTURE.md section 11).
 *
 * For each scored rubric dimension it records one observation, recomputes that skill with
 * [LearningEngine.computeSkillStatus], opens a review card when an established skill is weak,
 * reviews a due card, and runs recurring-mistake detection over low scores.
 *
 * Deterministic; no LLM call (E6). Dimensions marked "not assessable" produce nothing. One
 * response never changes a skill level on its own (the provisional rule, Hard Rule 6).
 * Speech metrics are not handled here: they stay measured values in speech reports (Hard Rule 5).
 */
class SkillIntake(
    private val learningRepository: LearningRepository,
    private val clock: () -> Long = System::currentTimeMillis
) : AssessmentListener {

    override suspend fun onAssessmentStored(
        assessment: AssessmentRecord,
        sessionId: String,
        dimensionNames: Map<String, String>,
        topic: String?
    ) {
        record(assessment, sessionId, dimensionNames, topic)
    }

    data class Summary(
        val observationsRecorded: Int,
        val skillsUpdated: Int,
        val reviewCardsCreated: Int,
        val reviewCardsReviewed: Int,
        val recurringMistakesCreated: Int
    )

    /**
     * @param sessionId the session the assessed answer belongs to; observations require one.
     * @param dimensionNames display names by dimension key, from the rubric used.
     */
    suspend fun record(
        assessment: AssessmentRecord,
        sessionId: String,
        dimensionNames: Map<String, String>,
        /** The interview's topic; adds one topic-knowledge observation for content (P2.4, AL3). */
        topic: String? = null
    ): Summary {
        val now = clock()
        val category = categoryFor(assessment.kind)
        val newObservations = observationsFor(assessment, sessionId)
        val topicObservation = TopicKnowledge.observationFor(assessment, sessionId, topic)
        topicObservation?.let { recordTopic(it, topic.orEmpty()) }
        if (newObservations.isEmpty()) return Summary(0, 0, 0, 0, 0)

        val existingSkills = learningRepository.getSkillsFlowSnapshot()
        val cards = learningRepository.getReviewCardsSnapshot()
        var cardsCreated = 0
        var cardsReviewed = 0

        for (observation in newObservations) {
            val history = learningRepository.getObservationsForSkill(observation.skillId)
            val name = dimensionNames[observation.skillId]
                ?: existingSkills[observation.skillId]?.name
                ?: observation.skillId.replace('_', ' ').replaceFirstChar { it.uppercase() }
            val skill = LearningEngine.computeSkillStatus(
                skillId = observation.skillId,
                category = existingSkills[observation.skillId]?.category ?: category,
                name = name,
                observations = history + observation
            )
            // The skill row must exist before its observation (foreign key).
            learningRepository.saveSkill(skill)
            learningRepository.recordObservations(listOf(observation))

            val card = cards[observation.skillId]
            when (val decision = reviewDecision(skill, card, observation, now)) {
                ReviewDecision.None -> Unit
                ReviewDecision.Create -> {
                    learningRepository.saveReviewCard(LearningEngine.createReviewCard(skill.id, nowMs = now))
                    cardsCreated++
                }
                is ReviewDecision.Review -> {
                    learningRepository.saveReviewCard(
                        LearningEngine.updateReviewCard(decision.card, decision.isSuccess, now)
                    )
                    cardsReviewed++
                }
            }
        }

        val mistakes = recordRecurringMistakes(now)
        return Summary(
            observationsRecorded = newObservations.size + (if (topicObservation != null) 1 else 0),
            skillsUpdated = newObservations.map { it.skillId }.distinct().size,
            reviewCardsCreated = cardsCreated,
            reviewCardsReviewed = cardsReviewed,
            recurringMistakesCreated = mistakes
        )
    }

    /**
     * Saves a topic-knowledge observation and recomputes its skill (decision 57). Topic skills get
     * no review card and are not recurring mistakes: no activity targets them and they carry no
     * quote; they inform Insights and topic suggestions.
     */
    suspend fun recordTopic(observation: SkillObservation, topic: String) {
        val history = learningRepository.getObservationsForSkill(observation.skillId)
        if (history.any { it.id == observation.id }) return
        val existing = learningRepository.getSkillsFlowSnapshot()[observation.skillId]
        val skill = LearningEngine.computeSkillStatus(
            skillId = observation.skillId,
            category = SkillCategory.TOPIC_KNOWLEDGE,
            name = existing?.name ?: TopicKnowledge.displayName(topic),
            observations = history + observation
        )
        learningRepository.saveSkill(skill)
        learningRepository.recordObservations(listOf(observation))
    }

    private suspend fun recordRecurringMistakes(now: Long): Int {
        val all = learningRepository.getAllObservations().filterNot { it.skillId.startsWith(TopicKnowledge.SKILL_PREFIX) }
        val occurrences = all.filter { it.score <= LOW_SCORE }.map {
            ProblemOccurrence(problemKey = it.skillId, sessionId = it.sessionId, quote = it.evidence, timestamp = it.timestamp)
        }
        if (occurrences.isEmpty()) return 0
        val sessionsInOrder = all.groupBy { it.sessionId }
            .mapValues { (_, obs) -> obs.maxOf { it.timestamp } }
            .entries.sortedBy { it.value }.map { it.key }
        val candidates = LearningEngine.detectRecurringMistakes(
            occurrences = occurrences,
            existingMemoryItems = learningRepository.getMemoryItemsSnapshot(),
            recentSessionIdsInOrder = sessionsInOrder
        )
        for (candidate in candidates) {
            val itemId = learningRepository.saveMemoryItem(
                MemoryItem(
                    id = UUID.randomUUID().toString(),
                    type = MemoryItemType.RECURRING_MISTAKE,
                    status = MemoryItemStatus.CONFIRMED,
                    content = candidate.suggestedContent,
                    skillId = candidate.problemKey,
                    createdAt = now,
                    updatedAt = now
                )
            )
            val evidence = occurrences
                .filter { it.problemKey == candidate.problemKey && it.sessionId in candidate.sessionIds }
                .distinctBy { it.sessionId }
                .map {
                    MemoryEvidence(
                        id = UUID.randomUUID().toString(),
                        memoryItemId = itemId,
                        sessionId = it.sessionId,
                        excerpt = it.quote,
                        timestamp = it.timestamp
                    )
                }
            learningRepository.addMemoryEvidence(evidence)
        }
        return candidates.size
    }

    private suspend fun LearningRepository.getSkillsFlowSnapshot(): Map<String, Skill> =
        getSkillsFlow().first().associateBy { it.id }

    private suspend fun LearningRepository.getReviewCardsSnapshot(): Map<String, ReviewCard> =
        getReviewCardsFlow().first().associateBy { it.skillId }

    private suspend fun LearningRepository.getMemoryItemsSnapshot(): List<MemoryItem> =
        getMemoryItemsFlow().first()

    sealed interface ReviewDecision {
        data object None : ReviewDecision
        data object Create : ReviewDecision
        data class Review(val card: ReviewCard, val isSuccess: Boolean) : ReviewDecision
    }

    companion object {
        /** Bands at or below this count as a problem for recurring-mistake detection. */
        const val LOW_SCORE = 2.0

        /** An established skill below this level is weak and gets a review card. */
        const val WEAK_LEVEL = 3.0

        /** A review succeeds when the new observation reaches this band. */
        const val REVIEW_PASS_SCORE = 3.0

        fun categoryFor(kind: AssessmentKind): SkillCategory = when (kind) {
            AssessmentKind.COMMUNICATION -> SkillCategory.COMMUNICATION
            AssessmentKind.CONTENT -> SkillCategory.INTERVIEW_CONTENT
        }

        /**
         * One observation per scored dimension. Dimensions listed as not assessable, or with a band
         * outside 1–5, are skipped. Evidence is the first quoted passage.
         */
        fun observationsFor(assessment: AssessmentRecord, sessionId: String): List<SkillObservation> {
            val notAssessable = assessment.report.notAssessable.toSet()
            return assessment.report.dimensions
                .filter { it.key !in notAssessable && it.band in 1..5 }
                .distinctBy { it.key }
                .map { dimension ->
                    SkillObservation(
                        id = "${assessment.id}:${dimension.key}",
                        skillId = dimension.key,
                        sessionId = sessionId,
                        score = dimension.band.toDouble(),
                        timestamp = assessment.createdAtMs,
                        evidence = dimension.evidence.firstOrNull().orEmpty(),
                        turnId = assessment.turnId.ifBlank { null },
                        isPositive = dimension.band >= REVIEW_PASS_SCORE
                    )
                }
        }

        /**
         * No card and the skill is established and weak → create one. A due card → review it with
         * this observation. Anything else → leave it.
         */
        fun reviewDecision(skill: Skill, card: ReviewCard?, observation: SkillObservation, nowMs: Long): ReviewDecision {
            if (card == null) {
                val level = skill.level
                return if (!skill.isProvisional && level != null && level < WEAK_LEVEL) {
                    ReviewDecision.Create
                } else {
                    ReviewDecision.None
                }
            }
            if (card.nextReviewDue > nowMs) return ReviewDecision.None
            return ReviewDecision.Review(card, isSuccess = observation.score >= REVIEW_PASS_SCORE)
        }
    }
}
