package com.assistant.domain.evaluation

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Built-in coaching packs shipping with the application per PLAN.md M5 Task 1 and F9.
 */
object BuiltInPacks {

    val COMMUNICATION_MASTERY_PACK = CoachingPack(
        id = "pack-communication-mastery",
        version = "1.0.0",
        name = "Communication Mastery",
        description = "Core communication coaching covering ten dimensions: articulation, structure, clarity, conciseness, storytelling, sentence construction, vocabulary, grammar, transitions, and explanation quality.",
        instructions = "Evaluate the speaker's response across the ten core communication dimensions. Focus on structural coherence, conciseness, and clarity. Ground all feedback in verbatim evidence from the response. Never evaluate or speculate on the speaker's personality, confidence, or intelligence.",
        questionGuidance = "Prompt the user with open-ended scenarios, professional explanations, conceptual challenges, or impromptu thought experiments that elicit sustained verbal explanations.",
        rubrics = listOf(
            Rubric(
                id = "rubric-communication-f4",
                version = "1.0.0",
                dimensions = listOf(
                    RubricDimension(
                        key = "articulation",
                        name = "Articulation",
                        bandDescriptors = listOf(
                            "Muffled or slurred speech; words frequently lost, dropped, or unintelligible.",
                            "Uneven articulation; frequent dropped word endings, mumbling, or clipped syllables.",
                            "Clear enunciation throughout; speech easily understood without listener strain.",
                            "Crisp, precise diction with dynamic vocal modulation and deliberate pacing.",
                            "Exemplary vocal polish; effortless diction, resonant cadence, and impeccable clarity."
                        )
                    ),
                    RubricDimension(
                        key = "logical_structure",
                        name = "Logical Structure",
                        bandDescriptors = listOf(
                            "Disjointed thoughts with no identifiable progression, outline, or coherence.",
                            "Fragmented points, abrupt topic jumps, or confusing ordering.",
                            "Discernible flow with beginning, middle, and logical conclusion.",
                            "Clear signposted progression following a top-down premise-evidence-synthesis framework.",
                            "Masterful structure (e.g. Pyramid Principle); seamless thematic hierarchy and inevitable conclusion."
                        )
                    ),
                    RubricDimension(
                        key = "clarity",
                        name = "Clarity",
                        bandDescriptors = listOf(
                            "Vague and convoluted; leaves the listener confused about the core message.",
                            "Ambiguous phrasing with points requiring listener interpretation or inference.",
                            "Main message stated clearly; uncomplicated language with little ambiguity.",
                            "Exceptionally transparent explanations; complex ideas distilled without loss of substance.",
                            "Crystal-clear precision; eliminates all ambiguity with memorable, lucid phrasing."
                        )
                    ),
                    RubricDimension(
                        key = "conciseness",
                        name = "Conciseness",
                        bandDescriptors = listOf(
                            "Excessive rambling, circular repetition, and irrelevant filler.",
                            "Overly wordy with repetitive tangents that obscure the central message.",
                            "Appropriately paced; delivers key points without excessive digression.",
                            "Lean and crisp; high density of substance with minimal unnecessary words.",
                            "Maximum impact with minimum words; razor-sharp brevity without loss of nuance."
                        )
                    ),
                    RubricDimension(
                        key = "storytelling",
                        name = "Storytelling",
                        bandDescriptors = listOf(
                            "Dry listing of facts or abstract statements with zero narrative context.",
                            "Attempted storytelling but lacks narrative tension, stakes, or resolution.",
                            "Includes relevant examples or scenarios with basic context and outcome.",
                            "Engaging narrative with clear setup, obstacle/action, and demonstrable result.",
                            "Compelling storytelling that illustrates principles, creates resonance, and inspires action."
                        )
                    ),
                    RubricDimension(
                        key = "sentence_construction",
                        name = "Sentence Construction",
                        bandDescriptors = listOf(
                            "Severely broken sentence fragments or incomprehensible run-ons.",
                            "Monotonous sentence patterns; frequent awkward run-ons or fragments.",
                            "Well-formed sentences with standard grammatical structure and basic variety.",
                            "Strong variety of simple, compound, and complex sentences with natural cadence.",
                            "Sophisticated rhetorical control, balanced parallelisms, and rhythmic elegance."
                        )
                    ),
                    RubricDimension(
                        key = "vocabulary",
                        name = "Vocabulary",
                        bandDescriptors = listOf(
                            "Extremely limited, inaccurate, or misuse of common terms.",
                            "Repetitive, generic vocabulary with occasional imprecise terms.",
                            "Accurate and appropriate vocabulary for professional communication.",
                            "Rich, precise word choice that conveys nuanced meaning without jargon.",
                            "Masterful lexical range; words selected for exact nuance and evocative power."
                        )
                    ),
                    RubricDimension(
                        key = "grammar",
                        name = "Grammar",
                        bandDescriptors = listOf(
                            "Frequent severe grammatical errors that impede understanding.",
                            "Noticeable grammatical mistakes (tense inconsistency, subject-verb disagreement).",
                            "Sound grammatical foundation with only rare minor slips.",
                            "Consistently correct grammar with natural, idiomatic fluency.",
                            "Flawless grammatical control across complex sentence structures."
                        )
                    ),
                    RubricDimension(
                        key = "transitions",
                        name = "Transitions",
                        bandDescriptors = listOf(
                            "Jarring disconnects between ideas with zero bridges or signposts.",
                            "Clunky, formulaic transitions (e.g., 'and then', 'next thing').",
                            "Logical connective words that guide listener between points.",
                            "Smooth thematic bridges that link context, evidence, and conclusions.",
                            "Elegant, organic pivots where each point naturally introduces the next."
                        )
                    ),
                    RubricDimension(
                        key = "explanation_quality",
                        name = "Explanation Quality",
                        bandDescriptors = listOf(
                            "Fails to explain concept or produces misleading, incoherent explanations.",
                            "Superficial explanation leaving critical steps or terms unexplained.",
                            "Adequate explanation covering core mechanics and key definitions.",
                            "Thorough explanation using intuitive analogies and concrete examples.",
                            "World-class explanation that demystifies complexity and illuminates first principles."
                        )
                    )
                )
            )
        ),
        exercises = listOf(
            PackExercise(
                id = "ex-concise-pitch",
                title = "The 60-Second Executive Summary",
                prompt = "Explain a complex project or technical system you worked on in under 60 seconds. State what it is, why it was needed, your key approach, and the measured outcome.",
                durationSec = 60,
                targetSkills = listOf("conciseness", "clarity", "logical_structure")
            ),
            PackExercise(
                id = "ex-explain-simple",
                title = "Explain to a Non-Expert",
                prompt = "Explain how distributed caching works to a 10-year-old using a real-world kitchen or library analogy. Avoid technical buzzwords.",
                durationSec = 120,
                targetSkills = listOf("explanation_quality", "clarity", "vocabulary")
            ),
            PackExercise(
                id = "ex-star-narrative",
                title = "STAR Method Response",
                prompt = "Describe a situation where a project fell behind schedule. Clearly outline the Situation, Task, your specific Action, and the quantifiable Result.",
                durationSec = 180,
                targetSkills = listOf("storytelling", "logical_structure", "transitions")
            ),
            PackExercise(
                id = "ex-technical-breakdown",
                title = "First-Principles Breakdown",
                prompt = "Take a foundational technology (such as DNS, TLS handshakes, or indexing in B-Trees) and walk through its mechanics step-by-step from fundamental physical principles.",
                durationSec = 150,
                targetSkills = listOf("explanation_quality", "articulation", "vocabulary")
            ),
            PackExercise(
                id = "ex-persuasive-transition",
                title = "Connect Contradictory Ideas",
                prompt = "Deliver a short argument balancing two competing priorities: moving fast to ship features versus maintaining zero-defect software reliability. Focus on fluid transitions.",
                durationSec = 90,
                targetSkills = listOf("transitions", "sentence_construction", "logical_structure")
            )
        ),
        references = listOf(
            "ref-f4-rubric-spec",
            "ref-pyramid-principle",
            "ref-star-framework"
        )
    )

    /**
     * 2.0.0 (P3.2): the rubric is [StoryRubric] and the exercises are the story drills, so a user who
     * activates this pack sees storytelling progress (the six keys belong to FocusArea.STORYTELLING).
     * 1.0.0's five keys belonged to no area.
     */
    val STORYTELLING_PACK = CoachingPack(
        id = "pack-storytelling",
        version = "2.0.0",
        name = "Storytelling",
        description = "Tell stories with a clear shape: a hook, a setting, tension, a turn, a resolution and a point.",
        instructions = "Evaluate the speaker's story structure: the hook, the setting, the tension, the turning point, the resolution and the point. Judge only what was said. Never evaluate psychological confidence or personality.",
        questionGuidance = "Ask for real stories from everyday life or work: a moment, a problem solved, a lesson learned, an example that explains an idea, or a short pitch.",
        rubrics = listOf(StoryRubric.RUBRIC),
        // The story drills of practice.PracticeExercise.STORY_DRILLS, written out because evaluation
        // must not depend on practice (decision 84); StoryTest keeps the two equal.
        exercises = listOf(
            PackExercise(
                id = "story_opening",
                title = "Open a story in 20 seconds",
                prompt = "Give only the first 20 seconds of a story you know. Start where something is already happening or at stake, not with background.",
                durationSec = 30,
                targetSkills = listOf("story_hook", "story_setting")
            ),
            PackExercise(
                id = "story_scene",
                title = "Set the scene in two sentences",
                prompt = "Set the scene of a story in two sentences: when, where, who, and one concrete detail. Then say in one sentence what went wrong.",
                durationSec = 45,
                targetSkills = listOf("story_setting", "story_tension")
            ),
            PackExercise(
                id = "story_turn",
                title = "Slow down the turn",
                prompt = "Tell only the turning point of a story: the moment something changed or a choice was made. Slow down and say exactly what you saw, heard or said.",
                durationSec = 60,
                targetSkills = listOf("story_turn", "story_tension")
            ),
            PackExercise(
                id = "story_point",
                title = "End on the point",
                prompt = "Say how a story ended in two or three sentences, then give its point in one sentence someone could repeat.",
                durationSec = 45,
                targetSkills = listOf("story_resolution", "story_point")
            ),
            PackExercise(
                id = "story_half_time",
                title = "The same story in half the time",
                prompt = "Retell a story you have told before in about one minute. Keep the hook, the turn and the point; drop everything else.",
                durationSec = 60,
                targetSkills = listOf("story_hook", "story_turn", "story_point")
            )
        )
    )

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = false
    }

    val COMMUNICATION_MASTERY_JSON: String by lazy {
        prettyJson.encodeToString(COMMUNICATION_MASTERY_PACK)
    }

    val STORYTELLING_JSON: String by lazy {
        prettyJson.encodeToString(STORYTELLING_PACK)
    }

    val ALL_BUILT_IN_PACKS: List<CoachingPack> = listOf(
        COMMUNICATION_MASTERY_PACK,
        STORYTELLING_PACK
    )
}
