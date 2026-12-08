package com.assistant.domain.practice

import com.assistant.domain.interview.InterviewMode
import com.assistant.domain.interview.LoopCatalog
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningTrack
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.isSatisfiedBy

enum class ActivityType {
    DRILL,
    CONVERSATION,
    INTERVIEW
}

/**
 * Something the user can be sent to practise from Home (M10 Task 3, SPEC.md H2–H3).
 *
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
    val track: LearningTrack,
    val targetSkills: List<String>,
    val objectives: Set<LearningObjective>,
    val estimatedMinutes: Int,
    val requiredModelRoles: Set<ModelRole>,
    val exerciseId: String? = null,
    val interviewMode: InterviewMode? = null,
    val requiredPackId: String? = null,
    /** For an interview loop (P2.5): the [com.assistant.domain.interview.LoopTemplate] id. */
    val loopId: String? = null
) {
    /** The session mode an interview activity records: the loop id, or the interview mode in lower case. */
    val interviewSessionMode: String?
        get() = if (type == ActivityType.INTERVIEW) loopId ?: interviewMode?.name?.lowercase() else null

    /** The roles from [requiredModelRoles] that [installedRoles] does not cover. */
    fun missingRoles(installedRoles: Set<ModelRole>): Set<ModelRole> =
        requiredModelRoles.filterNot { role -> role.isSatisfiedBy(installedRoles) }.toSet()

    fun isAvailableWith(installedRoles: Set<ModelRole>): Boolean = missingRoles(installedRoles).isEmpty()
}

/**
 * Every activity Home can recommend: the built-in drills, AI conversation and the three
 * interview modes. Drills need no model to run (without a speech model they give acoustic
 * metrics only); conversation and interviews need a chat model.
 */
object PracticeActivityCatalog {

    private const val DRILL_FEEDBACK_MINUTES = 4
    private const val CONVERSATION_MINUTES = 10
    private const val INTERVIEW_MINUTES = 15

    private val drillPlacement: Map<String, Pair<LearningTrack, Set<LearningObjective>>> = mapOf(
        "explain_60s" to (LearningTrack.COMMUNICATION to setOf(LearningObjective.SPEAK_CLEARLY)),
        "explain_120s" to (LearningTrack.INTERVIEW to setOf(LearningObjective.TECHNICAL_INTERVIEWS)),
        "star_story" to (LearningTrack.INTERVIEW to setOf(LearningObjective.BEHAVIOURAL_STORIES)),
        "summarize_idea" to (LearningTrack.COMMUNICATION to setOf(LearningObjective.SPEAK_CLEARLY)),
        "unexpected_question" to (LearningTrack.INTERVIEW to setOf(LearningObjective.TECHNICAL_INTERVIEWS)),
        "explain_tradeoff" to (LearningTrack.INTERVIEW to setOf(
            LearningObjective.TECHNICAL_INTERVIEWS,
            LearningObjective.REAL_WORLD_SCENARIOS
        )),
        "no_fillers" to (LearningTrack.COMMUNICATION to setOf(LearningObjective.SPEAK_CLEARLY)),
        "structured_explanation" to (LearningTrack.COMMUNICATION to setOf(LearningObjective.STRUCTURE_ANSWERS)),
        "practise_transitions" to (LearningTrack.COMMUNICATION to setOf(LearningObjective.STRUCTURE_ANSWERS))
    )

    private val drills: List<PracticeActivity> = PracticeExercise.BUILT_IN_EXERCISES.map { exercise ->
        val (track, objectives) = drillPlacement[exercise.id]
            ?: error("Built-in exercise ${exercise.id} has no track in PracticeActivityCatalog")
        val speakingMinutes = ((exercise.targetDurationSec ?: 60) + 59) / 60
        PracticeActivity(
            id = "drill:${exercise.id}",
            title = exercise.title,
            type = ActivityType.DRILL,
            track = track,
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
        track = LearningTrack.COMMUNICATION,
        targetSkills = listOf("clarity", "logical_structure", "explanation_quality"),
        objectives = setOf(LearningObjective.SPEAK_CLEARLY, LearningObjective.STRUCTURE_ANSWERS),
        estimatedMinutes = CONVERSATION_MINUTES,
        requiredModelRoles = setOf(ModelRole.CHAT)
    )

    private val interviews: List<PracticeActivity> = listOf(
        PracticeActivity(
            id = "interview:technical",
            title = "Technical Interview",
            type = ActivityType.INTERVIEW,
            track = LearningTrack.INTERVIEW,
            targetSkills = listOf(
                "technical_correctness", "conceptual_understanding", "depth",
                "problem_solving_approach", "trade_off_analysis", "completeness"
            ),
            objectives = setOf(LearningObjective.TECHNICAL_INTERVIEWS),
            estimatedMinutes = INTERVIEW_MINUTES,
            requiredModelRoles = setOf(ModelRole.CHAT),
            interviewMode = InterviewMode.TECHNICAL
        ),
        PracticeActivity(
            id = "interview:behavioural",
            title = "Behavioural Interview",
            type = ActivityType.INTERVIEW,
            track = LearningTrack.INTERVIEW,
            targetSkills = listOf(
                "situation_framing", "ownership_and_action", "outcome_and_impact",
                "reflection_and_learning", "collaboration_and_influence"
            ),
            objectives = setOf(LearningObjective.BEHAVIOURAL_STORIES),
            estimatedMinutes = INTERVIEW_MINUTES,
            requiredModelRoles = setOf(ModelRole.CHAT),
            interviewMode = InterviewMode.BEHAVIOURAL
        ),
        PracticeActivity(
            id = "interview:scenario",
            title = "Scenario Interview",
            type = ActivityType.INTERVIEW,
            track = LearningTrack.INTERVIEW,
            targetSkills = listOf("problem_solving_approach", "trade_off_analysis", "completeness"),
            objectives = setOf(LearningObjective.REAL_WORLD_SCENARIOS),
            estimatedMinutes = INTERVIEW_MINUTES,
            requiredModelRoles = setOf(ModelRole.CHAT),
            interviewMode = InterviewMode.SCENARIO
        )
    )

    /** The built-in loops (P2.5, decision 64): interview activities whose target skills span their stages. */
    private val loops: List<PracticeActivity> = LoopCatalog.ALL.map { loop ->
        val modes = loop.stages.map { it.mode }.toSet()
        PracticeActivity(
            id = "loop:${loop.id.removePrefix("loop_")}",
            title = loop.title,
            type = ActivityType.INTERVIEW,
            track = LearningTrack.INTERVIEW,
            targetSkills = interviews.filter { it.interviewMode in modes }.flatMap { it.targetSkills }.distinct(),
            objectives = interviews.filter { it.interviewMode in modes }.flatMap { it.objectives }.toSet(),
            estimatedMinutes = loop.estimatedMinutes,
            requiredModelRoles = setOf(ModelRole.CHAT),
            loopId = loop.id
        )
    }

    val ALL: List<PracticeActivity> = drills + conversation + interviews + loops

    private val byId: Map<String, PracticeActivity> = ALL.associateBy { it.id }

    fun byId(id: String): PracticeActivity? = byId[id]
}
