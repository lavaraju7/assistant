package com.assistant.domain.evaluation

import com.assistant.domain.interview.BehaviouralFramework

/**
 * Extends the active communication rubric with one dimension per behavioural framework element
 * (ARCHITECTURE.md section 9, F7.2): "the communication rubric adds one dimension per framework
 * element." These score how well the answer's STRUCTURE follows the chosen framework - whether a
 * Situation, Task, Action or Result (etc.) is identifiable - which is a communication/structure
 * concern for Call B, not a content-correctness concern for Call A (P4).
 *
 * The extension is applied at evaluation time, not baked into a pack's static rubric, because the
 * framework is chosen per interview (or per pack), not fixed to one communication pack.
 */
object BehaviouralFrameworkRubric {

    /**
     * Returns [base] unchanged, or with the chosen framework's elements appended as extra
     * dimensions. The returned rubric's id is suffixed with the framework so provenance (E15)
     * reflects exactly which dimensions were actually used for a given assessment.
     */
    fun extend(base: Rubric, framework: BehaviouralFramework?): Rubric {
        if (framework == null) return base
        val extraDimensions = dimensionsFor(framework)
        return base.copy(
            id = "${base.id}+${framework.name.lowercase()}",
            dimensions = base.dimensions + extraDimensions
        )
    }

    private fun dimensionsFor(framework: BehaviouralFramework): List<RubricDimension> = when (framework) {
        BehaviouralFramework.STAR -> listOf(
            structureDimension("star_situation", "STAR: Situation", "a concrete Situation"),
            structureDimension("star_task", "STAR: Task", "a clear Task or responsibility"),
            structureDimension("star_action", "STAR: Action", "the candidate's specific Action"),
            structureDimension("star_result", "STAR: Result", "a stated Result")
        )
        BehaviouralFramework.CAR -> listOf(
            structureDimension("car_challenge", "CAR: Challenge", "a concrete Challenge"),
            structureDimension("car_action", "CAR: Action", "the candidate's specific Action"),
            structureDimension("car_result", "CAR: Result", "a stated Result")
        )
        BehaviouralFramework.SOAR -> listOf(
            structureDimension("soar_situation", "SOAR: Situation", "a concrete Situation"),
            structureDimension("soar_obstacle", "SOAR: Obstacle", "a clear Obstacle"),
            structureDimension("soar_action", "SOAR: Action", "the candidate's specific Action"),
            structureDimension("soar_result", "SOAR: Result", "a stated Result")
        )
    }

    private fun structureDimension(key: String, name: String, elementDescription: String): RubricDimension =
        RubricDimension(
            key = key,
            name = name,
            bandDescriptors = listOf(
                "$elementDescription is entirely missing from the answer.",
                "$elementDescription is only implied or has to be inferred by the listener.",
                "$elementDescription is identifiable but underdeveloped.",
                "$elementDescription is clearly and specifically stated.",
                "$elementDescription is vividly and specifically developed, anchoring the rest of the answer."
            )
        )
}
