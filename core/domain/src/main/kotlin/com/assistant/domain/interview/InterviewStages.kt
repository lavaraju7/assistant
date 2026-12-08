package com.assistant.domain.interview

import com.assistant.domain.common.BehaviouralFramework
import kotlinx.serialization.Serializable

/** What a stage asks for (P2.5, decisions 65 and 66). */
@Serializable
enum class StageKind {
    /** Today's flow: a question, follow-ups and challenges within the style's limits. */
    STANDARD,
    /** A project the user picks, probed in a fixed order ([DeepDiveProbe]). */
    DEEP_DIVE,
    /** A design problem answered through a text outline. */
    SYSTEM_DESIGN,
    /** A coding problem discussed in words; code is shown, never run (IS6). */
    CODING
}

/**
 * One stage of an interview (P2.5 Task 3, decision 64). An interview saved before P2.5 has no
 * stages and is treated as one standard stage built from its own fields ([InterviewState.effectiveStages]).
 */
@Serializable
data class InterviewStage(
    val title: String,
    val kind: StageKind = StageKind.STANDARD,
    val mode: InterviewMode,
    val topic: String,
    val packId: String,
    val packVersion: String = "",
    val questionCount: Int,
    val framework: BehaviouralFramework? = null
)

/** A stage in a loop template, before the user's focus is filled in. */
data class LoopStageTemplate(
    val title: String,
    val kind: StageKind,
    val mode: InterviewMode,
    /** `{focus}` is replaced with what the user typed (for example "backend engineering in Kotlin"). */
    val topicTemplate: String,
    val packId: String,
    val questionCount: Int,
    val framework: BehaviouralFramework? = null
) {
    fun toStage(focus: String, packVersion: String = "") = InterviewStage(
        title = title, kind = kind, mode = mode, topic = topicTemplate.replace("{focus}", focus.trim()),
        packId = packId, packVersion = packVersion, questionCount = questionCount, framework = framework
    )
}

/** A built-in interview loop (decision 64): stages run in order in one session. */
data class LoopTemplate(
    val id: String,
    val title: String,
    val description: String,
    val stages: List<LoopStageTemplate>,
    val estimatedMinutes: Int
) {
    val questionCount: Int get() = stages.sumOf { it.questionCount }
}

/**
 * The built-in interview packs and which modes offer them (F7.1-F7.3, PRAGMA_FINDINGS S3). The
 * three technical packs also cover scenario-based reasoning (F7.3).
 */
object InterviewPacks {
    const val TECHNICAL = "pack-technical-interview"
    const val SYSTEM_DESIGN = "pack-system-design-interview"
    const val SENIOR_ENGINEER = "pack-senior-engineer-interview"
    const val LEADERSHIP = "pack-leadership-communication"

    private val TECHNICAL_PACKS = listOf(TECHNICAL, SYSTEM_DESIGN, SENIOR_ENGINEER)

    fun eligibleFor(mode: InterviewMode): List<String> = when (mode) {
        InterviewMode.TECHNICAL, InterviewMode.SCENARIO -> TECHNICAL_PACKS
        InterviewMode.BEHAVIOURAL -> listOf(LEADERSHIP)
    }
}

/**
 * The built-in loops. Ids double as the session mode, so history and ranking can tell loops apart.
 * Minutes assume about 4 minutes per answer plus evaluation in the background (decision 68).
 */
object LoopCatalog {
    private const val TECHNICAL_PACK = InterviewPacks.TECHNICAL
    private const val DESIGN_PACK = InterviewPacks.SYSTEM_DESIGN
    private const val SENIOR_PACK = InterviewPacks.SENIOR_ENGINEER
    private const val LEADERSHIP_PACK = InterviewPacks.LEADERSHIP

    val SOFTWARE_ENGINEER = LoopTemplate(
        id = "loop_software_engineer",
        title = "Software engineer loop",
        description = "Warm-up, technical, coding, system design and a behavioural close.",
        stages = listOf(
            LoopStageTemplate("Warm-up", StageKind.STANDARD, InterviewMode.BEHAVIOURAL,
                "Introducing yourself and your recent work in {focus}", LEADERSHIP_PACK, 1, BehaviouralFramework.STAR),
            LoopStageTemplate("Technical", StageKind.STANDARD, InterviewMode.TECHNICAL, "{focus} fundamentals", TECHNICAL_PACK, 1),
            LoopStageTemplate("Coding discussion", StageKind.CODING, InterviewMode.TECHNICAL,
                "A coding problem relevant to {focus}", TECHNICAL_PACK, 1),
            LoopStageTemplate("System design", StageKind.SYSTEM_DESIGN, InterviewMode.TECHNICAL,
                "Designing a system for {focus}", DESIGN_PACK, 1),
            LoopStageTemplate("Behavioural", StageKind.STANDARD, InterviewMode.BEHAVIOURAL,
                "Collaboration, ownership and handling setbacks", LEADERSHIP_PACK, 1, BehaviouralFramework.STAR)
        ),
        estimatedMinutes = 35
    )

    val SENIOR_LEAD = LoopTemplate(
        id = "loop_senior_lead",
        title = "Senior / lead loop",
        description = "A project deep-dive, system design and a leadership scenario.",
        stages = listOf(
            LoopStageTemplate("Project deep-dive", StageKind.DEEP_DIVE, InterviewMode.BEHAVIOURAL,
                "A significant project you led in {focus}", SENIOR_PACK, 1),
            LoopStageTemplate("System design", StageKind.SYSTEM_DESIGN, InterviewMode.TECHNICAL,
                "Designing a large-scale system for {focus}", DESIGN_PACK, 1),
            LoopStageTemplate("Leadership scenario", StageKind.STANDARD, InterviewMode.SCENARIO,
                "Leading a team through a difficult decision in {focus}", LEADERSHIP_PACK, 1)
        ),
        estimatedMinutes = 30
    )

    val ALL: List<LoopTemplate> = listOf(SOFTWARE_ENGINEER, SENIOR_LEAD)

    fun byId(id: String): LoopTemplate? = ALL.firstOrNull { it.id == id }
}

/**
 * The fixed probe order of a project deep-dive (decision 65, SPEC IS5). The opening question
 * covers [CONTEXT]; each answer moves to the next probe, asked by code without a `Decide` call.
 */
@Serializable
enum class DeepDiveProbe(val instruction: String) {
    CONTEXT("Ask the candidate to choose one significant project they worked on and describe its context: the goal, the users and the constraints."),
    ROLE("Ask what the candidate personally owned and did on this project, as distinct from the team."),
    DECISIONS("Ask about the most important technical or product decision they made on this project and the trade-offs they weighed."),
    RESULT("Ask what the result was and how they know: metrics, feedback or other evidence."),
    CHANGE("Ask what they would do differently if they ran this project again, and why.");

    companion object {
        /** The probe after [covered], or null when all are done. */
        fun next(covered: List<DeepDiveProbe>): DeepDiveProbe? = entries.firstOrNull { it !in covered }
    }
}

/** Joins a system-design outline into one answer (decision 66); empty sections are left out. */
object SystemDesignOutline {
    val SECTIONS = listOf("Requirements", "Components", "Data", "Scale", "Trade-offs")

    fun join(sections: Map<String, String>): String =
        SECTIONS.mapNotNull { name -> sections[name]?.trim()?.takeIf { it.isNotEmpty() }?.let { "$name:\n$it" } }
            .joinToString("\n\n")
}

/** Joins a coding discussion and optional code into one answer; the code is text, never run (IS6). */
object CodingAnswer {
    fun join(discussion: String, code: String): String {
        val words = discussion.trim()
        val snippet = code.trimEnd()
        return if (snippet.isBlank()) words else "$words\n\nCode:\n```\n$snippet\n```".trim()
    }
}

/**
 * Carry-over between stages (P2.5 Task 5, SPEC IS4): built by code from earlier stages' stored
 * content assessments, never by the model. Names the weakest dimensions averaging at most
 * [MAX_BAND]; null when there is nothing to say.
 */
object CarryOver {
    const val MAX_BAND = 3.0
    const val MAX_DIMENSIONS = 3

    fun note(earlierContent: List<com.assistant.domain.evaluation.AssessmentRecord>): String? {
        val bands = earlierContent.flatMap { record ->
            val notAssessable = record.report.notAssessable.toSet()
            record.report.dimensions.filter { it.key !in notAssessable && it.band in 1..5 }.map { it.key to it.band }
        }
        val weakest = bands.groupBy({ it.first }, { it.second })
            .mapValues { (_, values) -> values.average() }
            .filterValues { it <= MAX_BAND }
            .entries.sortedWith(compareBy<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .take(MAX_DIMENSIONS)
        if (weakest.isEmpty()) return null
        val names = weakest.joinToString(", ") { (key, mean) ->
            "${key.replace('_', ' ')} (${String.format(java.util.Locale.ROOT, "%.1f", mean)} of 5)"
        }
        return "Earlier answers in this interview were weakest on: $names. Where it fits this stage, give the candidate a chance to show these."
    }
}
