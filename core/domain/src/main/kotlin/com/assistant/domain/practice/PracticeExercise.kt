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
        /**
         * One drill per weak part of a story (PLAN.md P3.2 ST4). They work with any story; opened
         * from the story bank they are told about one of the user's own stories. Their target
         * skills are story rubric keys (`domain.evaluation.StoryRubric`), so recordings of them are
         * scored on the story rubric.
         */
        val STORY_DRILLS: List<PracticeExercise> = listOf(
            PracticeExercise(
                id = "story_opening",
                title = "Open a story in 20 seconds",
                description = "Only the opening: make the listener want the rest.",
                targetDurationSec = 30,
                prompt = "Give only the first 20 seconds of a story you know. Start where something is already happening or at stake, not with background.",
                targetSkills = listOf("story_hook", "story_setting")
            ),
            PracticeExercise(
                id = "story_scene",
                title = "Set the scene in two sentences",
                description = "When, where and who, with one detail the listener can picture.",
                targetDurationSec = 45,
                prompt = "Set the scene of a story in two sentences: when, where, who, and one concrete detail. Then say in one sentence what went wrong.",
                targetSkills = listOf("story_setting", "story_tension")
            ),
            PracticeExercise(
                id = "story_turn",
                title = "Slow down the turn",
                description = "Tell the moment everything changed, slowly and concretely.",
                targetDurationSec = 60,
                prompt = "Tell only the turning point of a story: the moment something changed or a choice was made. Slow down and say exactly what you saw, heard or said.",
                targetSkills = listOf("story_turn", "story_tension")
            ),
            PracticeExercise(
                id = "story_point",
                title = "End on the point",
                description = "How it ended, then the point in one sentence.",
                targetDurationSec = 45,
                prompt = "Say how a story ended in two or three sentences, then give its point in one sentence someone could repeat.",
                targetSkills = listOf("story_resolution", "story_point")
            ),
            PracticeExercise(
                id = "story_half_time",
                title = "The same story in half the time",
                description = "Retell a story you know in about a minute, keeping only what it needs.",
                targetDurationSec = 60,
                prompt = "Retell a story you have told before in about one minute. Keep the hook, the turn and the point; drop everything else.",
                targetSkills = listOf("story_hook", "story_turn", "story_point")
            )
        )

        val BUILT_IN_EXERCISES: List<PracticeExercise> = listOf(
            PracticeExercise(
                id = "explain_60s",
                title = "Explain a concept in 60 seconds",
                description = "Deliver a concise, clear explanation of something you know well within 1 minute.",
                targetDurationSec = 60,
                prompt = "Choose something you know well (a process at work, a hobby, an idea) and explain it clearly in 60 seconds.",
                targetSkills = listOf("conciseness", "clarity", "pace_wpm")
            ),
            PracticeExercise(
                id = "explain_120s",
                title = "Deep dive in 2 minutes",
                description = "Expand on an idea with reasons, examples and what it means in practice, in 2 minutes.",
                targetDurationSec = 120,
                prompt = "Explain something complex that you understand well, covering why it matters and one example.",
                targetSkills = listOf("explanation_quality", "clarity", "logical_structure")
            ),
            PracticeExercise(
                id = "star_story",
                title = "Tell a story from your work or life",
                description = "Tell a real experience with a clear beginning, a turning point and an ending that makes a point.",
                targetDurationSec = 120,
                prompt = "Tell the story of a time something was hard and you worked it out: the situation, what you did, what happened and what you took from it.",
                targetSkills = listOf("storytelling", "logical_structure", "transitions")
            ),
            PracticeExercise(
                id = "summarize_idea",
                title = "Summarize a complex idea",
                description = "Distil a complex idea down to its essentials.",
                targetDurationSec = 90,
                prompt = "Pick an idea or a long article you know and summarise it for a friend who has two minutes.",
                targetSkills = listOf("conciseness", "articulation", "clarity")
            ),
            PracticeExercise(
                id = "explain_tradeoff",
                title = "Explain a trade-off",
                description = "Lay out both sides of a decision clearly and fairly, then say which you would choose.",
                targetDurationSec = 90,
                prompt = "Compare two options you know (two ways to travel to work, two tools, two plans) and say which you would pick and why.",
                targetSkills = listOf("logical_structure", "clarity", "conciseness")
            ),
            PracticeExercise(
                id = "no_fillers",
                title = "Speak without filler words",
                description = "Focus on clean delivery, using comfortable pauses instead of 'um', 'uh', or 'like'.",
                targetDurationSec = 60,
                prompt = "Introduce yourself and what you do without using any filler words.",
                targetSkills = listOf("filler_rate", "articulation")
            ),
            PracticeExercise(
                id = "pace_slow",
                title = "Slow down: a steady pace",
                description = "Speak a little slower than feels natural, pausing at the end of each sentence.",
                targetDurationSec = 60,
                prompt = "Explain how you get to work or school, one short sentence at a time. Take a breath after every sentence and keep each sentence calm and even.",
                targetSkills = listOf("pace_wpm")
            ),
            PracticeExercise(
                id = "pace_steady",
                title = "Keep the pace up",
                description = "Explain without long gaps, linking one idea straight to the next.",
                targetDurationSec = 60,
                prompt = "Explain something you know well without stopping for more than a moment. If you lose the word, say it another way and keep going.",
                targetSkills = listOf("pace_wpm")
            ),
            PracticeExercise(
                id = "structured_explanation",
                title = "Structured explanation",
                description = "Organize thoughts into clear distinct points: overview, 3 key pillars, conclusion.",
                targetDurationSec = 90,
                prompt = "Explain a favourite subject, tool or skill using a 3-part structured breakdown.",
                targetSkills = listOf("logical_structure", "sentence_construction")
            ),
            PracticeExercise(
                id = "practise_transitions",
                title = "Practise transitions",
                description = "Deliver a narrative with smooth transitions between the problem, what you did and the outcome.",
                targetDurationSec = 90,
                prompt = "Describe how a problem you faced was solved, emphasising the transitions between stages.",
                targetSkills = listOf("transitions", "articulation")
            ),
            PracticeExercise(
                id = "full_sentences",
                title = "Speak in complete sentences",
                description = "Say each thought as one complete, correct sentence, and use the exact word instead of a vague one.",
                targetDurationSec = 60,
                prompt = "Describe what you did yesterday, in complete sentences, choosing precise words.",
                targetSkills = listOf("sentence_construction", "vocabulary", "grammar")
            )
        ) + STORY_DRILLS
    }
}
