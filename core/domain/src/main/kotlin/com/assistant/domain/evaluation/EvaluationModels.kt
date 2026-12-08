package com.assistant.domain.evaluation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Score and qualitative feedback for a single rubric dimension (F4.1, ARCHITECTURE.md section 7).
 *
 * @property key Rubric dimension key (e.g. "clarity", "conciseness").
 * @property band Discrete band 1 to 5 per Amendment A5.
 * @property evidence Verbatim quotes from the user's answer supporting this score.
 * @property rationale One or two sentences explaining the band assignment based on the rubric.
 */
@Serializable
data class DimensionScore(
    val key: String,
    val band: Int,
    val evidence: List<String> = emptyList(),
    val rationale: String = ""
)

/**
 * Positive communication strength identified in the user's answer (F4.2).
 *
 * @property point Description of what went well.
 * @property evidence Exact quote from the answer demonstrating the strength.
 */
@Serializable
data class StrengthItem(
    val point: String,
    val evidence: String
)

/**
 * Communication problem identified in the user's answer (F4.2).
 *
 * @property point Description of the issue.
 * @property evidence Exact quote from the answer demonstrating the problem.
 * @property impact Why this hurts communication or listener comprehension.
 * @property suggestion Actionable advice for improvement.
 */
@Serializable
data class ProblemItem(
    val point: String,
    val evidence: String,
    val impact: String,
    val suggestion: String
)

/**
 * Concrete rewrite of a single passage from the user's answer (F4.2, F4.3).
 *
 * Preserves the user's core meaning and speaking style while demonstrating how to apply feedback.
 * Must rewrite one passage, not the entire response.
 *
 * @property original Verbatim quote of the passage to improve.
 * @property improved Rewritten alternative.
 */
@Serializable
data class ImprovedExample(
    val original: String,
    val improved: String
)

/**
 * Validated output of an LLM evaluation call conforming to ARCHITECTURE.md section 7.
 *
 * @property dimensions List of evaluated dimensions with bands 1-5 and evidence.
 * @property strengths List of communication strengths.
 * @property problems List of communication problems with impact and suggestions.
 * @property improvedExample One improved passage rewrite, or null if no improvement needed.
 * @property exerciseId The ID of a targeted practice exercise from the active pack.
 * @property notAssessable List of dimension keys that the answer gave no basis to judge.
 */
@Serializable
data class EvaluationReport(
    val dimensions: List<DimensionScore>,
    val strengths: List<StrengthItem> = emptyList(),
    val problems: List<ProblemItem> = emptyList(),
    @SerialName("improved_example") val improvedExample: ImprovedExample? = null,
    @SerialName("exercise_id") val exerciseId: String? = null,
    @SerialName("not_assessable") val notAssessable: List<String> = emptyList()
)

/**
 * Assessment confidence levels per E15 and ARCHITECTURE.md section 7.
 *
 * In Phase 1:
 * - [LOW]: Short answer (< 40 words), low ASR confidence, or > 1/3 dimensions not assessable.
 * - [MEDIUM]: Normal, adequately evidenced evaluation.
 * - [HIGH]: Reserved for Phase 2 once cross-evaluation agreement is measured.
 */
enum class AssessmentConfidence {
    LOW,
    MEDIUM,
    HIGH
}

/**
 * Type of evaluation call (ARCHITECTURE.md section 7).
 */
enum class AssessmentKind {
    CONTENT,
    COMMUNICATION
}

/**
 * Provenance and storage record for an evaluation assessment per E15 and ARCHITECTURE.md section 7.
 *
 * @property id Unique assessment identifier.
 * @property turnId Associated conversation turn or practice recording ID.
 * @property kind Call kind: CONTENT or COMMUNICATION.
 * @property rubricId Identifier of the rubric used.
 * @property rubricVersion Version of the rubric used.
 * @property packId Identifier of the coaching pack used.
 * @property packVersion Version of the coaching pack used.
 * @property promptVersion Version of the evaluation prompt template used.
 * @property modelId Identifier of the LLM model that generated the evaluation.
 * @property samplingParameters JSON string or parameter representation of sampling config.
 * @property evidence Aggregate list of all verbatim quotes cited across the report.
 * @property confidence Code-derived confidence level (LOW or MEDIUM in Phase 1).
 * @property report Validated typed evaluation report.
 * @property createdAtMs Timestamp of creation in epoch milliseconds.
 */
@Serializable
data class AssessmentRecord(
    val id: String,
    val turnId: String,
    val kind: AssessmentKind,
    val rubricId: String,
    val rubricVersion: String,
    val packId: String,
    val packVersion: String,
    val promptVersion: String,
    val modelId: String,
    val samplingParameters: String,
    val evidence: List<String>,
    val confidence: AssessmentConfidence,
    val report: EvaluationReport,
    val createdAtMs: Long
)

/**
 * The mean band over every scored dimension of [records], or null when none was scored. A model
 * opinion, shown as one (Hard Rule 5); it never changes a skill score (G4: was in the report screen).
 */
fun meanBand(records: List<AssessmentRecord>): Double? =
    records.flatMap { record -> record.report.dimensions.map { it.band } }.takeIf { it.isNotEmpty() }?.average()

/**
 * Deterministically computes assessment confidence according to ARCHITECTURE.md section 7.
 *
 * Confidence is [AssessmentConfidence.LOW] if:
 * 1. The answer is under 40 words, OR
 * 2. The transcript's ASR confidence is low, OR
 * 3. More than a third of dimensions are marked not_assessable.
 *
 * Otherwise [AssessmentConfidence.MEDIUM]. [AssessmentConfidence.HIGH] is reserved for Phase 2.
 */
fun computeAssessmentConfidence(
    answerWordCount: Int,
    asrConfidenceLow: Boolean,
    notAssessableCount: Int,
    totalDimensionsCount: Int
): AssessmentConfidence {
    if (answerWordCount < 40) {
        return AssessmentConfidence.LOW
    }
    if (asrConfidenceLow) {
        return AssessmentConfidence.LOW
    }
    if (totalDimensionsCount > 0 && (notAssessableCount.toDouble() / totalDimensionsCount) > (1.0 / 3.0)) {
        return AssessmentConfidence.LOW
    }
    return AssessmentConfidence.MEDIUM
}
