package com.assistant.domain.practice

import com.assistant.domain.common.LearningObjective
import com.assistant.domain.common.FocusArea
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.isSatisfiedBy

enum class ActivityType {
    DRILL,
    CONVERSATION
}

/**
 * Something the user can be sent to practise from Home (M10 Task 3, SPEC.md H2–H3).
 *
 * @property area the focus area the activity belongs to (SPEC.md CC1).
 * @property targetSkills skill ids this activity produces evidence for (rubric dimension keys or
 *   speech metric keys).
 * @property objectives the learning objectives this activity serves; used by ranking for the
 *   focus match.
 * @property estimatedMinutes speaking time plus time to read the feedback.
 * @property requiredModelRoles roles that must be installed for the activity to run at all.
 *   A role satisfied by a fallback (chat) is handled by [isAvailableWith].
 */
data class PracticeActivity(
    val id: String,
    val title: String,
    val type: ActivityType,
    val area: FocusArea,
    val targetSkills: List<String>,
    val objectives: Set<LearningObjective>,
    val estimatedMinutes: Int,
    val requiredModelRoles: Set<ModelRole>,
    val exerciseId: String? = null,
    val requiredPackId: String? = null
) {
    /** The roles from [requiredModelRoles] that [installedRoles] does not cover. */
    fun missingRoles(installedRoles: Set<ModelRole>): Set<ModelRole> =
        requiredModelRoles.filterNot { role -> role.isSatisfiedBy(installedRoles) }.toSet()

    fun isAvailableWith(installedRoles: Set<ModelRole>): Boolean = missingRoles(installedRoles).isEmpty()
}

/**
 * Every activity Home can recommend: the built-in drills and AI conversation. Drills need no
 * model to run (without a speech model they give acoustic metrics only); conversation needs a
 * chat model.
 */
object PracticeActivityCatalog {

    private const val DRILL_FEEDBACK_MINUTES = 4
    private const val CONVERSATION_MINUTES = 10

    private val drillPlacement: Map<String, Pair<FocusArea, Set<LearningObjective>>> = mapOf(
        "explain_60s" to (FocusArea.CLARITY_STRUCTURE to setOf(LearningObjective.EXPLAIN_SIMPLY)),
        "explain_120s" to (FocusArea.CLARITY_STRUCTURE to setOf(LearningObjective.EXPLAIN_SIMPLY)),
        "star_story" to (FocusArea.STORYTELLING to setOf(LearningObjective.TELL_STORIES)),
        "summarize_idea" to (FocusArea.CLARITY_STRUCTURE to setOf(LearningObjective.EXPLAIN_SIMPLY)),
        "explain_tradeoff" to (FocusArea.CLARITY_STRUCTURE to setOf(LearningObjective.STRUCTURE_ANSWERS)),
        "no_fillers" to (FocusArea.DELIVERY to setOf(LearningObjective.SPEAK_CLEARLY)),
        "pace_slow" to (FocusArea.DELIVERY to setOf(LearningObjective.SPEAK_CLEARLY)),
        "pace_steady" to (FocusArea.DELIVERY to setOf(LearningObjective.SPEAK_CLEARLY)),
        "structured_explanation" to (FocusArea.CLARITY_STRUCTURE to setOf(LearningObjective.STRUCTURE_ANSWERS)),
        "practise_transitions" to (FocusArea.CLARITY_STRUCTURE to setOf(LearningObjective.STRUCTURE_ANSWERS)),
        "full_sentences" to (FocusArea.LANGUAGE to setOf(LearningObjective.SOUND_NATURAL))
    ) + PracticeExercise.STORY_DRILLS.associate { it.id to (FocusArea.STORYTELLING to setOf(LearningObjective.TELL_STORIES)) }

    private val drills: List<PracticeActivity> = PracticeExercise.BUILT_IN_EXERCISES.map { exercise ->
        val (area, objectives) = drillPlacement[exercise.id]
            ?: error("Built-in exercise ${exercise.id} has no focus area in PracticeActivityCatalog")
        val speakingMinutes = ((exercise.targetDurationSec ?: 60) + 59) / 60
        PracticeActivity(
            id = "drill:${exercise.id}",
            title = exercise.title,
            type = ActivityType.DRILL,
            area = area,
            targetSkills = exercise.targetSkills,
            objectives = objectives,
            estimatedMinutes = speakingMinutes + DRILL_FEEDBACK_MINUTES,
            requiredModelRoles = emptySet(),
            exerciseId = exercise.id
        )
    }

    private val conversation = PracticeActivity(
        id = "conversation",
        title = "AI Conversation",
        type = ActivityType.CONVERSATION,
        area = FocusArea.LANGUAGE,
        targetSkills = listOf("sentence_construction", "vocabulary", "grammar"),
        objectives = setOf(LearningObjective.SOUND_NATURAL),
        estimatedMinutes = CONVERSATION_MINUTES,
        requiredModelRoles = setOf(ModelRole.CHAT)
    )

    val ALL: List<PracticeActivity> = drills + conversation

    private val byId: Map<String, PracticeActivity> = ALL.associateBy { it.id }

    fun byId(id: String): PracticeActivity? = byId[id]
}
