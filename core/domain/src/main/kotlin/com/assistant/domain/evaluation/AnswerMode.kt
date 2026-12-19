package com.assistant.domain.evaluation

import kotlinx.serialization.Serializable

/**
 * How the evaluated answer reached the app (PLAN.md U2a, ARCHITECTURE.md decision 108).
 *
 * A [TEXT] answer is a chat message, typed or dictated: only its words exist, so how the user
 * sounded cannot be judged from it and delivery dimensions are not rated.
 */
@Serializable
enum class AnswerMode {
    /** A recording: the words and the voice, with measured speech facts. */
    SPOKEN,

    /** Text only: a chat message, typed or dictated. */
    TEXT
}

/**
 * Rubric dimensions that judge the voice rather than the words. They need audio, so they are
 * left out of a [AnswerMode.TEXT] evaluation. A pack that rates delivery uses one of these keys.
 */
object DeliveryDimensions {

    val KEYS: Set<String> = setOf(
        "articulation",
        "pronunciation",
        "pace",
        "fluency",
        "intonation",
        "vocal_variety",
        "delivery"
    )

    fun isDelivery(key: String): Boolean = key.lowercase() in KEYS

    /** [rubric] as scored for [mode]: unchanged when spoken, without delivery dimensions when text. */
    fun rubricFor(rubric: Rubric, mode: AnswerMode): Rubric = when (mode) {
        AnswerMode.SPOKEN -> rubric
        AnswerMode.TEXT -> rubric.copy(dimensions = rubric.dimensions.filterNot { isDelivery(it.key) })
    }

    /**
     * [record] as shown: a text assessment never shows a delivery rating. Assessments of typed
     * answers saved before U2a may hold one, and it was never a fair judgement.
     */
    fun forDisplay(record: AssessmentRecord): AssessmentRecord {
        if (record.answerMode == AnswerMode.SPOKEN) return record
        val report = record.report
        return record.copy(
            report = report.copy(
                dimensions = report.dimensions.filterNot { isDelivery(it.key) },
                notAssessable = report.notAssessable.filterNot { isDelivery(it) }
            )
        )
    }
}
