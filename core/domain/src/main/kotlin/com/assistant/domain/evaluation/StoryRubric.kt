package com.assistant.domain.evaluation

/**
 * The story-structure rubric (SPEC.md CC7, PLAN.md P3.2 ST2). Every story recording is scored on
 * these six parts, whatever pack is active, and it is also the rubric of the built-in
 * Storytelling pack (2.0.0). [StoryGoldenSet] checks it, but it has not been run on a device
 * yet, so its scores are AI opinion of unknown reliability and are labelled that way.
 */
object StoryRubric {

    val RUBRIC = Rubric(
        id = "rubric-story-structure",
        version = "1.0.0",
        dimensions = listOf(
            RubricDimension(
                key = "story_hook",
                name = "Hook",
                bandDescriptors = listOf(
                    "No opening: starts with background or a list, and the listener does not know why to listen.",
                    "A slow or generic opening; the reason to listen comes late.",
                    "A clear opening that says what the story is about.",
                    "An opening that raises a question or a stake within the first sentences.",
                    "A first line that makes the listener need to hear the rest, and it fits the story's point."
                )
            ),
            RubricDimension(
                key = "story_setting",
                name = "Setting",
                bandDescriptors = listOf(
                    "No when, where or who; the listener cannot picture anything.",
                    "Some context, but vague or buried in detail that does not matter.",
                    "Enough when, where and who to follow the story.",
                    "A short, concrete scene with only the details the story needs.",
                    "A vivid scene in very few words; every detail is used later."
                )
            ),
            RubricDimension(
                key = "story_tension",
                name = "Tension",
                bandDescriptors = listOf(
                    "Nothing is at stake; events are listed with no problem or goal.",
                    "A problem is named but it is unclear why it mattered.",
                    "A clear problem or goal with a stated consequence.",
                    "The difficulty builds; the listener feels what could go wrong.",
                    "Stakes are clear and rise step by step towards the turn."
                )
            ),
            RubricDimension(
                key = "story_turn",
                name = "Turn",
                bandDescriptors = listOf(
                    "No turning point; the story drifts to an end.",
                    "A change happens but is told in passing or out of order.",
                    "A clear moment where something changes or a choice is made.",
                    "The turn is a distinct moment, slowed down with a concrete detail or a line of speech.",
                    "The turn lands as the high point; everything before it leads to it."
                )
            ),
            RubricDimension(
                key = "story_resolution",
                name = "Resolution",
                bandDescriptors = listOf(
                    "The story stops without saying how it ended.",
                    "An ending is mentioned but loose threads are left or it is rushed.",
                    "A clear ending that says what happened as a result.",
                    "A clear ending with a concrete result or a change shown.",
                    "A satisfying ending that closes the tension in a few precise words."
                )
            ),
            RubricDimension(
                key = "story_point",
                name = "Point",
                bandDescriptors = listOf(
                    "No point: the listener does not know why they heard it.",
                    "A point is attached at the end but does not follow from the story.",
                    "A clear point that follows from what happened.",
                    "A point said in one sentence that the story earns.",
                    "A memorable point that reframes the story and the listener could repeat."
                )
            )
        )
    )

    /** The six dimension keys, in rubric order. */
    val KEYS: List<String> = RUBRIC.dimensions.map { it.key }
}
