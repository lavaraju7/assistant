package com.assistant.domain.common

// Shared by learning (preferences, ranking) and practice (what each activity serves); kept here so
// neither package depends on the other for them (PRAGMA_FINDINGS S5).

/**
 * The two learning tracks the user can prioritise (SPEC.md H1).
 */
enum class LearningTrack {
    COMMUNICATION,
    INTERVIEW
}

/**
 * Objectives the user can pick within a track (SPEC.md H1). Each belongs to exactly one track.
 * Which skills and activities an objective favours is defined by the activity catalog (M10 Task 3).
 */
enum class LearningObjective(val track: LearningTrack) {
    SPEAK_CLEARLY(LearningTrack.COMMUNICATION),
    STRUCTURE_ANSWERS(LearningTrack.COMMUNICATION),
    TECHNICAL_INTERVIEWS(LearningTrack.INTERVIEW),
    BEHAVIOURAL_STORIES(LearningTrack.INTERVIEW),
    REAL_WORLD_SCENARIOS(LearningTrack.INTERVIEW)
}
