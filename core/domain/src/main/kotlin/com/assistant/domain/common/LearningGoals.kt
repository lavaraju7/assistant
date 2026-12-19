package com.assistant.domain.common

// Shared by learning (preferences, ranking) and practice (what each activity serves); kept here so
// neither package depends on the other for them (PRAGMA_FINDINGS S5).

/**
 * The focus areas the user can prioritise (SPEC.md CC1, ARCHITECTURE.md decision 88). They
 * replaced the Communication and Interview tracks on 2026-12-19.
 *
 * @property dimensions the communication rubric dimension keys whose AI ratings make up the
 *   area's progress (SPEC.md CC2). Every one of the ten F4 dimensions and the six story-structure
 *   dimensions belongs to exactly one area.
 */
enum class FocusArea(val dimensions: Set<String>) {
    CLARITY_STRUCTURE(setOf("clarity", "logical_structure", "conciseness", "explanation_quality", "transitions")),
    // The six story-structure keys are StoryRubric's (P3.2, SPEC.md CC7); a test keeps them equal.
    STORYTELLING(setOf("storytelling", "story_hook", "story_setting", "story_tension", "story_turn", "story_resolution", "story_point")),
    DELIVERY(setOf("articulation")),
    LANGUAGE(setOf("sentence_construction", "vocabulary", "grammar"))
}

/**
 * Objectives the user can pick within an area (SPEC.md CC1). Each belongs to exactly one area.
 * Which skills and activities an objective favours is defined by the activity catalog.
 */
enum class LearningObjective(val area: FocusArea) {
    STRUCTURE_ANSWERS(FocusArea.CLARITY_STRUCTURE),
    EXPLAIN_SIMPLY(FocusArea.CLARITY_STRUCTURE),
    TELL_STORIES(FocusArea.STORYTELLING),
    SPEAK_CLEARLY(FocusArea.DELIVERY),
    SOUND_NATURAL(FocusArea.LANGUAGE)
}
