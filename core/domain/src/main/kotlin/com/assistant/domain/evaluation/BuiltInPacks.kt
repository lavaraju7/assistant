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

    val STORYTELLING_PACK = CoachingPack(
        id = "pack-storytelling",
        version = "1.0.0",
        name = "Storytelling",
        description = "Master the craft of narrative persuasion, dramatic conflict, emotional stakes, sensory immersion, and memorable takeaways.",
        instructions = "Evaluate the speaker's narrative technique. Focus on how effectively the speaker hooks the listener, builds tension, describes stakes and sensory details, and extracts an authentic resolution. Never evaluate psychological confidence or personality.",
        questionGuidance = "Prompt the user for personal stories of technical breakthroughs, leadership challenges, unexpected crises, or transformative lessons learned.",
        rubrics = listOf(
            Rubric(
                id = "rubric-storytelling",
                version = "1.0.0",
                dimensions = listOf(
                    RubricDimension(
                        key = "hook_and_opening",
                        name = "Hook & Opening",
                        bandDescriptors = listOf(
                            "No discernible hook; begins in confusion or flat abstraction.",
                            "Generic or sluggish opening that fails to capture attention.",
                            "Clear opening establishing context and topic promptly.",
                            "Compelling hook that raises immediate curiosity or stakes.",
                            "Unforgettable opening that immediately grips the audience and establishes the core theme."
                        )
                    ),
                    RubricDimension(
                        key = "narrative_arc",
                        name = "Narrative Arc",
                        bandDescriptors = listOf(
                            "Rambling collection of anecdotes without beginning, middle, or end.",
                            "Incomplete arc; missing clear climax or ending abruptly without resolution.",
                            "Standard narrative progression with setup, event, and outcome.",
                            "Well-paced arc with intentional tension, turning point, and satisfying release.",
                            "Masterfully orchestrated dramatic tension, pacing, and transformative climax."
                        )
                    ),
                    RubricDimension(
                        key = "conflict_and_stakes",
                        name = "Conflict & Stakes",
                        bandDescriptors = listOf(
                            "Zero conflict or stakes; event feels trivial or unmotivated.",
                            "Vague obstacle described without clear consequences or difficulty.",
                            "Clear problem or challenge with identifiable consequences.",
                            "Vividly articulated stakes; difficulty and personal or team risk are tangible.",
                            "High-stakes drama with nuanced competing pressures and critical turning decisions."
                        )
                    ),
                    RubricDimension(
                        key = "sensory_and_detail",
                        name = "Sensory & Detail",
                        bandDescriptors = listOf(
                            "Wholly abstract statements with no concrete details or specifics.",
                            "Sparse detail; generic descriptions without sensory grounding.",
                            "Concrete nouns and specifics that anchor the story in reality.",
                            "Evocative details and dialogue that bring scenes to life.",
                            "Masterful imagery and precise micro-details that make the experience palpable."
                        )
                    ),
                    RubricDimension(
                        key = "resolution_and_takeaway",
                        name = "Resolution & Takeaway",
                        bandDescriptors = listOf(
                            "Story ends abruptly with no point, moral, or lesson learned.",
                            "Cliché takeaway appended without real connection to the story.",
                            "Clear takeaway or reflection connected to the experience.",
                            "Insightful takeaway that extracts broader wisdom or professional insight.",
                            "Profound reflection that illuminates human or organizational nature with enduring impact."
                        )
                    )
                )
            )
        ),
        exercises = listOf(
            PackExercise(
                id = "ex-story-hook",
                title = "The 15-Second Hook",
                prompt = "Open a narrative about a production outage or critical deadline with an immediate, gripping first sentence that creates instant tension.",
                durationSec = 30,
                targetSkills = listOf("hook_and_opening", "conciseness")
            ),
            PackExercise(
                id = "ex-story-stakes",
                title = "High Stakes Turning Point",
                prompt = "Narrate the exact moment when everything was on the line during a launch or critical decision. Describe the pressure, the sensory details, and the choice you had to make.",
                durationSec = 90,
                targetSkills = listOf("conflict_and_stakes", "sensory_and_detail")
            ),
            PackExercise(
                id = "ex-story-resolution",
                title = "Insightful Resolution & Takeaway",
                prompt = "Describe how a team conflict or setback was finally resolved, ending with the single most important lesson that changed how you operate.",
                durationSec = 90,
                targetSkills = listOf("resolution_and_takeaway", "narrative_arc")
            ),
            PackExercise(
                id = "ex-story-full",
                title = "Complete Three-Minute Story",
                prompt = "Tell a complete 3-minute story about a failure that taught you a vital professional lesson. Include a hook, rising tension, stakes, turning point, and reflection.",
                durationSec = 180,
                targetSkills = listOf("narrative_arc", "hook_and_opening", "resolution_and_takeaway")
            )
        ),
        references = listOf(
            "ref-narrative-arc",
            "ref-storytelling-stakes"
        )
    )

    /**
     * Shared technical-interview content rubric (F7.8) reused by the three technical packs below.
     * Scores only technical content — never communication delivery, which the separate
     * Communication Mastery pack's rubric evaluates independently (ARCHITECTURE.md section 7, P4).
     */
    private val INTERVIEW_CONTENT_TECHNICAL_RUBRIC = Rubric(
        id = "rubric-interview-content-technical",
        version = "1.0.0",
        dimensions = listOf(
            RubricDimension(
                key = "technical_correctness",
                name = "Technical Correctness",
                bandDescriptors = listOf(
                    "Core claims are factually wrong or contradict basic principles of the subject.",
                    "Mostly correct but contains at least one significant factual or conceptual error.",
                    "Technically accurate on the main points, with at most minor imprecision.",
                    "Fully correct and precise, including edge cases or exceptions where relevant.",
                    "Fully correct with expert-level precision that anticipates and addresses subtleties."
                )
            ),
            RubricDimension(
                key = "conceptual_understanding",
                name = "Conceptual Understanding",
                bandDescriptors = listOf(
                    "Shows no grasp of the underlying concept, only surface-level or memorized phrases.",
                    "Partial understanding; relies on the right vocabulary without showing why it applies.",
                    "Solid grasp of how and why the concept works, not just what it is called.",
                    "Connects the concept to related ideas and explains the reasoning behind it.",
                    "Demonstrates first-principles understanding that could teach the concept to someone else."
                )
            ),
            RubricDimension(
                key = "depth",
                name = "Depth",
                bandDescriptors = listOf(
                    "Stays at a surface level; never goes beyond a definition or a single sentence.",
                    "Adds a little detail but stops short of mechanics, internals, or real constraints.",
                    "Goes into how the thing actually works, not just what it does.",
                    "Covers internals, constraints, and failure modes relevant to the question.",
                    "Explores the problem at a level most candidates would not reach unprompted."
                )
            ),
            RubricDimension(
                key = "problem_solving_approach",
                name = "Problem-Solving Approach",
                bandDescriptors = listOf(
                    "No discernible method; jumps to an answer without reasoning through the problem.",
                    "Some reasoning present but disorganized or skips necessary steps.",
                    "Works through the problem in a clear, logical sequence of steps.",
                    "Breaks the problem down methodically and checks its own reasoning along the way.",
                    "Systematic, efficient approach that would generalize well to a harder variant."
                )
            ),
            RubricDimension(
                key = "trade_off_analysis",
                name = "Trade-off Analysis",
                bandDescriptors = listOf(
                    "Presents one option with no acknowledgment that alternatives or trade-offs exist.",
                    "Mentions an alternative exists but does not weigh its costs or benefits.",
                    "Compares at least two viable approaches and states their key trade-off.",
                    "Weighs multiple approaches against the specific constraints of the question.",
                    "Reasons about trade-offs the way someone who has shipped this kind of decision would."
                )
            ),
            RubricDimension(
                key = "completeness",
                name = "Completeness",
                bandDescriptors = listOf(
                    "Leaves out requirements or constraints central to the question.",
                    "Addresses the main ask but misses a secondary requirement or constraint.",
                    "Covers every part of the question that was actually asked.",
                    "Covers the question fully and anticipates a related requirement unprompted.",
                    "Thorough treatment of every explicit and reasonably implicit requirement."
                )
            )
        )
    )

    /**
     * Shared behavioural-interview content rubric (F7.2, F7.8). Evaluates what the candidate
     * actually did and decided, independent of how well they told the story (that is the
     * Communication Mastery pack's job, including the STAR/CAR/SOAR framework elements added
     * per ARCHITECTURE.md section 9).
     */
    private val INTERVIEW_CONTENT_BEHAVIOURAL_RUBRIC = Rubric(
        id = "rubric-interview-content-behavioural",
        version = "1.0.0",
        dimensions = listOf(
            RubricDimension(
                key = "situation_framing",
                name = "Situation Framing",
                bandDescriptors = listOf(
                    "No real situation is described; stays abstract or hypothetical.",
                    "Situation is named but lacks the context needed to judge what happened.",
                    "Gives enough concrete context to understand the situation and its stakes.",
                    "Context makes clear why the situation mattered and what was at risk.",
                    "Precisely scoped context that makes the difficulty and stakes immediately clear."
                )
            ),
            RubricDimension(
                key = "ownership_and_action",
                name = "Ownership & Action",
                bandDescriptors = listOf(
                    "Describes only what 'the team' did; the candidate's own role is unclear.",
                    "Some personal action described, but mixed with team-level generalities.",
                    "Clearly states what the candidate personally decided or did.",
                    "Specific, personal actions with the reasoning behind each decision.",
                    "Demonstrates clear personal accountability for a decision with real consequences."
                )
            ),
            RubricDimension(
                key = "outcome_and_impact",
                name = "Outcome & Impact",
                bandDescriptors = listOf(
                    "No outcome is given, or the story ends before any result is known.",
                    "An outcome is mentioned but is vague or not clearly tied to the action.",
                    "States a concrete outcome that resulted from the action taken.",
                    "States a measurable or verifiable outcome tied directly to the action.",
                    "Quantified outcome with its broader significance to the team or business made clear."
                )
            ),
            RubricDimension(
                key = "reflection_and_learning",
                name = "Reflection & Learning",
                bandDescriptors = listOf(
                    "No reflection; the story just stops after the outcome.",
                    "A generic lesson is stated that could follow from almost any story.",
                    "States a specific lesson that follows directly from this situation.",
                    "Explains how the lesson changed later decisions or behaviour.",
                    "Reflection reveals real self-awareness about trade-offs made and what they would change."
                )
            ),
            RubricDimension(
                key = "collaboration_and_influence",
                name = "Collaboration & Influence",
                bandDescriptors = listOf(
                    "Describes working in isolation from, or in conflict with, everyone else involved.",
                    "Others are mentioned but their perspective or role is not addressed.",
                    "Shows awareness of other people's perspectives and how the candidate worked with them.",
                    "Shows how the candidate influenced or aligned others without formal authority.",
                    "Demonstrates building genuine buy-in across differing or competing perspectives."
                )
            )
        )
    )

    val TECHNICAL_INTERVIEW_PACK = CoachingPack(
        id = "pack-technical-interview",
        version = "1.0.0",
        name = "Technical Interview",
        description = "General technical interview practice across programming fundamentals, data structures and algorithms, backend and frontend engineering, databases, networking, operating systems, and framework-specific topics.",
        instructions = "Ask realistic technical interview questions and evaluate the candidate's technical content independently of their delivery. Judge only what was said, not how well it was said.",
        questionGuidance = "Draw questions from: programming fundamentals, data structures and algorithms, backend engineering, frontend engineering, databases, networking, operating systems, and framework-specific topics. Prefer concrete, answerable questions over trivia.",
        rubrics = listOf(INTERVIEW_CONTENT_TECHNICAL_RUBRIC),
        exercises = listOf(
            PackExercise(
                id = "ex-interview-tradeoff",
                title = "Explain a Trade-off",
                prompt = "Pick a technical decision you made recently and explain the alternative you rejected and why.",
                durationSec = 90,
                targetSkills = listOf("trade_off_analysis", "problem_solving_approach")
            ),
            PackExercise(
                id = "ex-interview-depth",
                title = "Go One Level Deeper",
                prompt = "Explain how a hash map actually works internally, including what happens on a collision.",
                durationSec = 120,
                targetSkills = listOf("depth", "conceptual_understanding")
            )
        ),
        references = listOf("ref-f7-technical-topics")
    )

    val SYSTEM_DESIGN_INTERVIEW_PACK = CoachingPack(
        id = "pack-system-design-interview",
        version = "1.0.0",
        name = "System Design Interview",
        description = "System design, distributed systems, and architecture interview practice, emphasizing scale, consistency, and trade-off reasoning.",
        instructions = "Pose open-ended system design scenarios (scale, storage, caching, consistency, availability) and evaluate the candidate's design reasoning and trade-off analysis independently of delivery.",
        questionGuidance = "Draw questions from: system design, distributed systems, low-level design, architecture, and networking. Favor scenarios with real constraints (scale, latency, consistency) over generic 'design X' prompts with no constraints given.",
        rubrics = listOf(INTERVIEW_CONTENT_TECHNICAL_RUBRIC),
        exercises = listOf(
            PackExercise(
                id = "ex-design-constraints",
                title = "State Your Constraints First",
                prompt = "Before designing anything, state the scale, latency, and consistency requirements you would need to know, and why each one changes your design.",
                durationSec = 90,
                targetSkills = listOf("completeness", "trade_off_analysis")
            ),
            PackExercise(
                id = "ex-design-failure-mode",
                title = "Design for Failure",
                prompt = "Describe one critical component of a system you know well and exactly what happens when it fails.",
                durationSec = 120,
                targetSkills = listOf("depth", "problem_solving_approach")
            )
        ),
        references = listOf("ref-f7-system-design-topics")
    )

    val SENIOR_ENGINEER_INTERVIEW_PACK = CoachingPack(
        id = "pack-senior-engineer-interview",
        version = "1.0.0",
        name = "Senior Engineer Interview",
        description = "Senior-level technical interview practice combining architecture, low-level design, and framework-specific depth with the judgment expected at senior scope.",
        instructions = "Ask senior-level technical questions that require judgment under ambiguity and trade-offs at a larger scope, not just correct syntax. Evaluate technical content independently of delivery.",
        questionGuidance = "Draw questions from: architecture, low-level design, distributed systems, and framework-specific depth, framed at the scope a senior engineer would be expected to own (cross-team impact, long-term maintainability, migration risk).",
        rubrics = listOf(INTERVIEW_CONTENT_TECHNICAL_RUBRIC),
        exercises = listOf(
            PackExercise(
                id = "ex-senior-migration-risk",
                title = "Explain a Migration's Risk",
                prompt = "Describe a migration or large refactor you were involved in and the single biggest risk you had to manage.",
                durationSec = 120,
                targetSkills = listOf("trade_off_analysis", "completeness")
            )
        ),
        references = listOf("ref-f7-senior-engineering-topics")
    )

    val LEADERSHIP_COMMUNICATION_PACK = CoachingPack(
        id = "pack-leadership-communication",
        version = "1.0.0",
        name = "Leadership Communication",
        description = "Behavioural interview practice on leadership, ownership, conflict resolution, decision-making, problem-solving, failure and learning, collaboration, and project ownership, using STAR, CAR, or SOAR.",
        instructions = "Ask behavioural questions about real situations the candidate has faced. Evaluate what the candidate actually did and decided, independently of how well the story was told (the Communication Mastery pack's rubric and the active framework's elements cover delivery).",
        questionGuidance = "Draw questions from: leadership, ownership, conflict resolution, decision-making, problem-solving, failure and learning, collaboration, and project ownership. Ask for a specific past situation, not a hypothetical.",
        rubrics = listOf(INTERVIEW_CONTENT_BEHAVIOURAL_RUBRIC),
        exercises = listOf(
            PackExercise(
                id = "ex-behavioural-ownership",
                title = "Own a Decision",
                prompt = "Describe a decision you made that you were personally accountable for, using STAR: Situation, Task, Action, Result.",
                durationSec = 180,
                targetSkills = listOf("ownership_and_action", "outcome_and_impact")
            ),
            PackExercise(
                id = "ex-behavioural-conflict",
                title = "Resolve a Conflict",
                prompt = "Describe a time you disagreed with a teammate or manager and how you resolved it.",
                durationSec = 150,
                targetSkills = listOf("collaboration_and_influence", "reflection_and_learning")
            )
        ),
        references = listOf("ref-f7-behavioural-topics", "ref-star-framework")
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

    val TECHNICAL_INTERVIEW_JSON: String by lazy {
        prettyJson.encodeToString(TECHNICAL_INTERVIEW_PACK)
    }

    val SYSTEM_DESIGN_INTERVIEW_JSON: String by lazy {
        prettyJson.encodeToString(SYSTEM_DESIGN_INTERVIEW_PACK)
    }

    val SENIOR_ENGINEER_INTERVIEW_JSON: String by lazy {
        prettyJson.encodeToString(SENIOR_ENGINEER_INTERVIEW_PACK)
    }

    val LEADERSHIP_COMMUNICATION_JSON: String by lazy {
        prettyJson.encodeToString(LEADERSHIP_COMMUNICATION_PACK)
    }

    val ALL_BUILT_IN_PACKS: List<CoachingPack> = listOf(
        COMMUNICATION_MASTERY_PACK,
        STORYTELLING_PACK,
        TECHNICAL_INTERVIEW_PACK,
        SYSTEM_DESIGN_INTERVIEW_PACK,
        SENIOR_ENGINEER_INTERVIEW_PACK,
        LEADERSHIP_COMMUNICATION_PACK
    )
}
