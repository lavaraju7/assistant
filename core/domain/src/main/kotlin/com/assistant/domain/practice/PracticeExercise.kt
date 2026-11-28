package com.assistant.domain.practice

/**
 * Built-in speaking practice exercises per docs/SPEC.md F11.1.
 * Pure JVM domain model (Hard Rule 9: zero Android imports).
 */
data class PracticeExercise(
    val id: String,
    val title: String,
    val description: String,
    val targetDurationSec: Int? = null,
    val prompt: String,
    val targetSkills: List<String> = emptyList()
) {
    companion object {
        val BUILT_IN_EXERCISES: List<PracticeExercise> = listOf(
            PracticeExercise(
                id = "explain_60s",
                title = "Explain a concept in 60 seconds",
                description = "Deliver a concise, punchy explanation of a technical concept within 1 minute.",
                targetDurationSec = 60,
                prompt = "Choose a concept (e.g. caching, binary search, REST APIs) and explain it clearly in 60 seconds.",
                targetSkills = listOf("conciseness", "clarity", "pace_wpm")
            ),
            PracticeExercise(
                id = "explain_120s",
                title = "Deep dive in 2 minutes",
                description = "Expand on a concept with architecture, trade-offs, and examples in 2 minutes.",
                targetDurationSec = 120,
                prompt = "Explain a complex concept or system in depth, covering why it matters and key trade-offs.",
                targetSkills = listOf("depth", "explanation_quality", "conceptual_understanding")
            ),
            PracticeExercise(
                id = "star_story",
                title = "Describe a project with STAR",
                description = "Structure a past project experience using Situation, Task, Action, and Result.",
                targetDurationSec = 120,
                prompt = "Tell the story of a challenging engineering project you delivered using the STAR framework.",
                targetSkills = listOf("storytelling", "logical_structure", "situation_framing")
            ),
            PracticeExercise(
                id = "summarize_idea",
                title = "Summarize a complex idea",
                description = "Distill a complex distributed systems or architectural principle down to essentials.",
                targetDurationSec = 90,
                prompt = "Summarize CAP theorem, eventual consistency, or consensus algorithms for a team member.",
                targetSkills = listOf("conciseness", "articulation", "clarity")
            ),
            PracticeExercise(
                id = "unexpected_question",
                title = "Unexpected interview question",
                description = "Think on your feet and give a structured answer to an off-guard technical question.",
                targetDurationSec = 90,
                prompt = "What happens under the hood from the moment you type a URL into a browser until the page renders?",
                targetSkills = listOf("problem_solving_approach", "articulation")
            ),
            PracticeExercise(
                id = "explain_tradeoff",
                title = "Explain a trade-off",
                description = "Articulate both sides of an architectural decision clearly and objectively.",
                targetDurationSec = 90,
                prompt = "Compare relational vs NoSQL databases, or monolithic vs microservice architecture.",
                targetSkills = listOf("trade_off_analysis", "completeness")
            ),
            PracticeExercise(
                id = "no_fillers",
                title = "Speak without filler words",
                description = "Focus on clean delivery, using comfortable pauses instead of 'um', 'uh', or 'like'.",
                targetDurationSec = 60,
                prompt = "Introduce yourself and your technical background without using any filler words.",
                targetSkills = listOf("filler_rate", "fluency", "articulation")
            ),
            PracticeExercise(
                id = "structured_explanation",
                title = "Structured explanation",
                description = "Organize thoughts into clear distinct points: overview, 3 key pillars, conclusion.",
                targetDurationSec = 90,
                prompt = "Explain your favourite programming language or framework using a 3-part structured breakdown.",
                targetSkills = listOf("logical_structure", "sentence_construction")
            ),
            PracticeExercise(
                id = "practise_transitions",
                title = "Practise transitions",
                description = "Deliver a narrative with smooth transitions between problem, approach, and outcome.",
                targetDurationSec = 90,
                prompt = "Describe how your team resolved a major production incident, emphasizing transitions between stages.",
                targetSkills = listOf("transitions", "articulation")
            )
        )
    }
}
