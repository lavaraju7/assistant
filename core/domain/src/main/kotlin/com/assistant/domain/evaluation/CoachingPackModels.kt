package com.assistant.domain.evaluation

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/**
 * Single dimension within an evaluation rubric (F4.1, ARCHITECTURE.md section 12).
 *
 * @property key Unique identifier for the dimension (e.g., "clarity", "conciseness").
 * @property name Human-readable name for the dimension.
 * @property bandDescriptors Exactly five descriptors corresponding to bands 1 through 5.
 */
@Serializable
data class RubricDimension(
    val key: String,
    val name: String,
    @SerialName("bandDescriptors") val bandDescriptors: List<String>
)

/**
 * Evaluation rubric containing a collection of dimensions (ARCHITECTURE.md section 12).
 *
 * @property id Unique identifier for the rubric within the pack.
 * @property version Semver version string (e.g. "1.0.0").
 * @property dimensions Ordered list of assessment dimensions.
 */
@Serializable
data class Rubric(
    val id: String,
    val version: String,
    val dimensions: List<RubricDimension>
)

/**
 * Practical exercise linked to specific skills and target dimensions (F4.2, ARCHITECTURE.md section 12).
 *
 * @property id Unique identifier for the exercise.
 * @property title Human-readable title of the practice drill.
 * @property prompt Specific challenge or question instruction presented to the user.
 * @property durationSec Recommended practice duration in seconds.
 * @property targetSkills List of dimension keys or skill areas targeted by this exercise.
 */
@Serializable
data class PackExercise(
    val id: String,
    val title: String,
    val prompt: String,
    val durationSec: Int,
    val targetSkills: List<String>
)

/**
 * Coaching pack definition conforming to ARCHITECTURE.md section 12 and F9.
 *
 * A coaching pack provides instructions, question guidance, rubrics for evaluation,
 * and targeted exercises.
 *
 * Constraints:
 * - Closed set of fields (unknown fields rejected).
 * - Maximum 2,000 chars for [instructions] and [questionGuidance].
 * - Zero executable code, URLs to fetch, or system settings.
 */
@Serializable
data class CoachingPack(
    val id: String,
    val version: String,
    val name: String,
    val description: String,
    val instructions: String = "",
    val questionGuidance: String = "",
    val rubrics: List<Rubric> = emptyList(),
    val exercises: List<PackExercise> = emptyList(),
    val references: List<String> = emptyList()
)
