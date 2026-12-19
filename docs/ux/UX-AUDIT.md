# Vaagmi --- Product, Usability and Engineering Audit

**Repository:** https://github.com/lavaraju7/assistant\
**Document type:** Consolidated product and engineering recommendations\
**Status:** Recommendations based on the repository discussion and
documented project observations.\
**Important scope note:** The earlier review identified product-level
risks and documented device-testing issues, but did not establish a
complete visual inspection of every Compose screen. Treat
screen-specific visual recommendations as proposed designs until
verified against a running build.

------------------------------------------------------------------------

## 1. Executive summary

Vaagmi should be positioned as a **personalized communication
improvement system**, rather than a collection of AI tools, analytics
screens and practice exercises.

The product loop should be:

1.  Understand how a person communicates.
2.  Identify recurring weaknesses using evidence from multiple sessions.
3.  Decide what the person should practice next.
4.  Provide a focused exercise.
5.  Measure improvement over time.
6.  Adapt the learning plan based on results.

The highest-value investment is to connect the existing speech,
assessment, memory and retrieval capabilities into one coherent learning
journey.

### Recommended priorities

  -----------------------------------------------------------------------
  Priority                Focus                   Outcome
  ----------------------- ----------------------- -----------------------
  P0                      UX foundation and       Users can start,
                          reliability             complete and understand
                                                  practice sessions

  P0                      Personalization         The app recommends
                                                  relevant next steps

  P1                      Advanced coaching       More realistic,
                                                  adaptive communication
                                                  practice

  P2                      Engagement              Consistency and
                                                  progress are reinforced
                                                  without distracting
                                                  from learning
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 2. Product and usability opportunities

### 2.1 Onboarding and model installation --- P0

**Problem / risk:** A first-run flow that exposes model downloads, model
types, storage requirements, compatibility and technical terms can make
setup feel like an engineering task.

**Recommended experience:**

1.  Welcome and explain the product outcome.
2.  Ask for the user's primary communication goal.
3.  Check device compatibility and available storage.
4.  Recommend a model configuration automatically.
5.  Show total download size and installation progress.
6.  Support pause, resume, retry and recovery.
7.  Verify downloaded model integrity.
8.  Run a short microphone and speech test.
9.  Start the first practice session.

**Implementation:**

-   Add a dedicated `ModelSetupViewModel`.
-   Represent setup as explicit states: `Welcome`, `CheckingDevice`,
    `Downloading`, `Verifying`, `Ready`, and `Failed`.
-   Keep download, checksum and model installation operations out of
    Composable UI code.
-   Show which capabilities each model enables, without requiring users
    to understand model architecture.
-   Persist installation state so an interrupted setup can resume.
-   Provide a fallback or a clear explanation when a device cannot run
    the recommended configuration.

Example state model:

``` kotlin
sealed interface SetupState {
    data object Welcome : SetupState
    data object CheckingDevice : SetupState
    data class Downloading(
        val completed: Long,
        val total: Long
    ) : SetupState
    data object Verifying : SetupState
    data object Ready : SetupState
    data class Failed(val reason: String) : SetupState
}
```

### 2.2 Home screen: prioritize the next action --- P0

The home screen should answer one question: **What should I practice
today?**

Recommended hierarchy:

1.  Greeting and today's learning status.
2.  One recommended practice activity.
3.  A short explanation of why it was recommended.
4.  Continue previous session.
5.  Progress across the four core skill areas.
6.  Weekly consistency and recent improvement.

Avoid making the home screen a dense analytics dashboard. The primary
call to action should be visually dominant.

**Implementation:**

Create a `DailyRecommendationUseCase` that returns a presentation-ready
recommendation:

``` kotlin
data class DailyRecommendation(
    val exerciseId: String,
    val focusArea: FocusArea,
    val reason: String,
    val estimatedMinutes: Int,
    val targetSkill: String
)
```

Recommendation inputs should include user-defined goals, validated
assessment history, recurring weaknesses, revision urgency, practice
frequency, available time and exercise difficulty.

### 2.3 Feedback should be actionable --- P0

Detailed feedback is useful, but presenting too many observations at
once can overwhelm users.

Use three levels:

**Level 1 --- Immediate feedback** - One thing the user did well. - One
high-impact improvement area. - One concrete next exercise.

**Level 2 --- Detailed analysis** - Pace and pauses. - Filler words and
repetition. - Sentence structure. - Storytelling structure. - Vocabulary
and grammar. - Other supported speech metrics.

**Level 3 --- Practice again** - Repeat the same prompt. - Focus on one
improvement. - Compare the new attempt with the previous attempt.

Create a `FeedbackSummary` presentation model that prioritizes one or
two improvement areas while preserving access to the complete
assessment.

Do not silently omit findings. Clearly distinguish measured metrics,
model-generated observations and uncertain estimates.

### 2.4 Processing, latency and recovery --- P0

Users should always know whether a recording is being transcribed,
analyzed, completed or has failed.

Recommended behavior:

-   Show explicit processing stages.
-   Display transcription and evaluation progress separately.
-   Present deterministic metrics as soon as they are available.
-   Stream AI feedback when supported.
-   Provide cancel and retry actions.
-   Preserve the recording if assessment fails.
-   Avoid blocking navigation during long-running operations where the
    architecture permits background work.
-   Explain whether a failure affected transcription, metrics or AI
    evaluation.

A failed assessment must not make users feel that their recording was
wasted.

### 2.5 Navigation and information architecture

Recommended primary destinations:

  -----------------------------------------------------------------------
  Destination                         Responsibility
  ----------------------------------- -----------------------------------
  Home                                Daily recommendation and learning
                                      overview

  Practice                            Exercises, prompts and recording

  Progress                            Skill trends, learning history and
                                      insights

  Library                             Learning material and imported
                                      references

  Profile / Settings                  Goals, personal memory, models,
                                      privacy and preferences
  -----------------------------------------------------------------------

Keep the primary navigation limited. Put secondary features inside their
relevant destination rather than adding more top-level tabs.

### 2.6 Documented device-testing issues to address

The prior repository review identified the following issues in the
project's progress/device-testing notes. Re-verify each against the
current branch and build before treating it as unresolved.

  -----------------------------------------------------------------------
  Observed issue          User impact             Recommended fix
  ----------------------- ----------------------- -----------------------
  Raw Markdown and LaTeX  Content looks           Add Markdown and math
  in chat                 unfinished              rendering

  History status chip     Session detail is       Correct nested click
  consumes taps           harder to open          handling and touch
                                                  targets

  Typed responses receive Misleading assessment   Separate typed and
  articulation scores                             spoken assessment
                                                  capabilities

  Header and bottom       Less content visible    Add adaptive landscape
  navigation use too much                         layout
  landscape space                                 

  Progress and Library    Inconsistent navigation Use consistent
  show back arrows as     semantics               destination icons
  tabs                                            

  Status-bar icons have   Reduced visibility      Set system bar
  poor contrast on light                          appearance from theme
  content                                         

  Incorrect pluralization Product feels           Use Android quantity
                          unpolished              strings

  AI evaluation sometimes Loss of trust and       Improve output
  fails on recordings     interrupted learning    validation, recovery
                                                  and fallback UX
  -----------------------------------------------------------------------

For AI evaluation failures: - Validate structured output against a
schema. - Retry with bounded attempts and a repair strategy. - Validate
evidence against the exact transcript. - Return a typed failure state
rather than rendering invalid output. - Preserve the transcript and
deterministic metrics. - Allow the user to retry evaluation without
recording again.

------------------------------------------------------------------------

## 3. Proposed features

### 3.1 Learning experience --- P0/P1

  -----------------------------------------------------------------------
  Feature                 Value                   Suggested
                                                  implementation
  ----------------------- ----------------------- -----------------------
  Weakness revision       Revisits recurring      Aggregate validated
  system                  weaknesses              skill observations and
                                                  schedule review

  Personalized roadmap    Gives users a visible   Generate 7-day and
                          learning path           30-day plans from goals
                                                  and skill gaps

  Before-and-after        Makes improvement       Compare repeated
  comparison              tangible                attempts for the same
                                                  prompt and skill

  Interactive role-play   Simulates real          Add a turn-based
                          communication           conversation
                          situations              orchestrator and
                                                  scenario library

  Pronunciation and       Adds more detailed      Add word/phoneme
  rhythm coaching         spoken-language         alignment and supported
                          practice                pronunciation analysis
  -----------------------------------------------------------------------

### 3.2 Intelligence and personalization

  -----------------------------------------------------------------------
  Feature                 Value                   Suggested
                                                  implementation
  ----------------------- ----------------------- -----------------------
  Communication profile   Tracks strengths and    Aggregate evidence
                          recurring habits        across sessions

  Weakness detection      Identifies repeated     Analyze validated
                          patterns                observations over time

  Adaptive difficulty     Keeps exercises         Score exercise
                          appropriately           difficulty and user
                          challenging             proficiency

  Language-influence      Identifies possible     Use explicit
  coaching                language-transfer       language-specific rules
                          patterns                and evidence; avoid
                                                  unsupported assumptions

  Smart follow-up         Challenges incomplete   Generate follow-ups
  questions               explanations            using the current
                                                  response and coaching
                                                  objective

  Personalized vocabulary Tracks overused and     Analyze transcript
                          underused words         vocabulary and context

  Contextual exercises    Turns reference         Reuse document
                          material into practice  retrieval and
                                                  question-generation
                                                  capabilities
  -----------------------------------------------------------------------

### 3.3 Communication fingerprint

Create an inspectable profile based on multiple sessions. It could
summarize:

-   Logical sequencing.
-   Clarity and concision.
-   Storytelling and transitions.
-   Vocabulary range.
-   Sentence length.
-   Filler words and repetition.
-   Pauses and delivery patterns.

The profile must: - Be based on repeated evidence, not a single
answer. - Show examples or evidence for important claims. - Distinguish
confidence levels. - Allow users to correct or dismiss observations. -
Avoid inferring personal or sensitive traits.

### 3.4 Engagement and retention

  -----------------------------------------------------------------------
  Feature                 Priority                Guidance
  ----------------------- ----------------------- -----------------------
  Daily learning streak   P1                      Encourage consistency,
                                                  not perfection

  Weekly learning summary P1                      Summarize practice and
                                                  demonstrated
                                                  improvement

  Personal milestones     P1                      Celebrate meaningful
                                                  skill progress

  Custom practice goals   P1                      Let users choose time
                                                  and frequency

  Practice reminders      P2                      Make reminders opt-in

  Achievement system      P2                      Reward deliberate
                                                  practice and
                                                  improvement
  -----------------------------------------------------------------------

Do not make streaks or raw session counts the primary measure of
success.

------------------------------------------------------------------------

## 4. Recommendation engine

Start with deterministic prioritization rather than delegating the
entire decision to an LLM.

A possible initial score is:

\[ Priority(s) = 0.35W + 0.25G + 0.25R + 0.15C \]

Where each input is normalized to 0--1:

-   `W`: weakness severity.
-   `G`: user-defined goal priority.
-   `R`: revision urgency.
-   `C`: confidence in available evidence.

The engine should:

1.  Exclude skills without sufficient evidence.
2.  Rank skills using the priority score.
3.  Select exercises matching available time and difficulty.
4.  Avoid repeating the same exercise too frequently.
5.  Explain why the recommendation was made.
6.  Allow users to dismiss or change the recommendation.
7.  Track whether the recommendation was accepted and completed.

Treat the weights as initial hypotheses. Tune them using observed
outcomes and user feedback.

Use the LLM to personalize exercise instructions and examples, but keep
scheduling, prioritization and eligibility rules deterministic.

------------------------------------------------------------------------

## 5. Proposed architecture additions

Extend the existing modules and domain boundaries where possible. Do not
create new modules solely to mirror every feature.

``` text
:app
 └── feature
     ├── home
     ├── practice
     ├── feedback
     ├── progress
     ├── roadmap
     ├── roleplay
     └── profile

:core:domain
 ├── learning
 │   ├── DailyRecommendationEngine
 │   ├── WeaknessDetector
 │   ├── SpacedRepetitionEngine
 │   ├── LearningPlanGenerator
 │   └── AdaptiveDifficultyEngine
 ├── evaluation
 │   ├── FeedbackPrioritizer
 │   └── SessionComparisonEngine
 └── speech
     └── PronunciationAnalyzer

:core:data
 └── learning
     ├── LearningPlanRepository
     ├── RevisionRepository
     └── RecommendationRepository
```

Use the existing session, assessment, skill and memory entities wherever
possible. Keep UI state, domain decisions and persistence
responsibilities separate.

### Suggested data entities

  Entity                Example fields
  --------------------- ------------------------------------------
  `learning_goal`       id, skill, priority, target_date
  `skill_observation`   skill, evidence, confidence, session_id
  `weakness_pattern`    skill, frequency, severity, status
  `revision_schedule`   skill, next_review_at, interval, ease
  `learning_plan`       start_date, end_date, status
  `practice_exercise`   skill, difficulty, duration, prompt
  `exercise_attempt`    exercise_id, assessment_id, completed_at

Before creating these tables, inspect existing schemas and migrations.
Reuse or extend existing concepts to avoid duplicate sources of truth.

------------------------------------------------------------------------

## 6. Release roadmap

### Release 1 --- UX foundation (P0)

-   Fix documented UI bugs.
-   Improve onboarding and model setup.
-   Redesign Home around daily practice.
-   Simplify navigation.
-   Add Markdown and LaTeX rendering.
-   Redesign feedback presentation.
-   Improve loading, error and retry states.
-   Distinguish typed and spoken evaluation.

**Exit criteria:** A new user can install/configure the app, complete a
first practice session, understand the feedback and recover from an
assessment failure.

### Release 2 --- Personalization (P0)

-   Weakness detection.
-   Daily recommendation engine.
-   Personalized learning roadmap.
-   Spaced repetition.
-   Before-and-after comparison.
-   Communication fingerprint.

**Exit criteria:** The app can recommend a relevant next exercise and
explain the evidence behind that recommendation.

### Release 3 --- Advanced coaching (P1)

-   Interactive role-play.
-   Adaptive exercise difficulty.
-   Pronunciation and rhythm coaching.
-   Personalized vocabulary exercises.
-   Contextual practice from imported documents.

**Exit criteria:** Users can practice realistic scenarios and receive
reliable, clearly qualified feedback.

### Release 4 --- Engagement (P2)

-   Weekly learning summaries.
-   Achievement system.
-   Custom reminders.
-   Learning milestones.
-   Advanced progress analytics.

**Exit criteria:** Engagement features reinforce learning without
becoming the primary purpose of the product.

------------------------------------------------------------------------

## 7. Features to defer

  -----------------------------------------------------------------------
  Feature                             Reason to defer
  ----------------------------------- -----------------------------------
  Social feed                         Moderation and privacy complexity

  Public leaderboards                 Can encourage competition over
                                      improvement

  Cloud synchronization               Adds complexity to an offline-first
                                      product

  Multiple AI agents                  More inference complexity without
                                      guaranteed value

  Many analytics dashboards           Risk of cognitive overload

  Custom model training               Not required to validate the core
                                      learning loop

  Live multiplayer practice           Significant infrastructure and
                                      product complexity
  -----------------------------------------------------------------------

------------------------------------------------------------------------

## 8. Product metrics

Prefer local analytics and privacy-preserving aggregation consistent
with the offline-first design.

  -----------------------------------------------------------------------
  Metric                              Definition / purpose
  ----------------------------------- -----------------------------------
  Onboarding completion               Percentage of users reaching first
                                      practice

  Time to first practice              Measures setup friction

  Practice completion rate            Measures exercise usability

  Weekly active practice days         Measures learning consistency

  Recommendation acceptance           Measures perceived relevance

  Repeat exercise improvement         Measures progress on comparable
                                      attempts

  Weakness resolution rate            Measures whether recurring issues
                                      decline

  Assessment failure rate             Measures AI evaluation reliability

  Model setup failure rate            Measures installation reliability
  -----------------------------------------------------------------------

**North-star metric:** Percentage of active users who demonstrate
measurable improvement in at least one communication skill over a
rolling four-week period.

Define skill-specific measurement rules before calculating this metric.
Do not combine incomparable scores into a misleading overall number.

------------------------------------------------------------------------

## 9. Non-functional and quality requirements

-   Preserve offline-first operation.
-   Make model installation resumable and recoverable.
-   Never lose a recording because evaluation failed.
-   Validate all model-generated structured output.
-   Keep evidence traceable to the transcript or source material.
-   Label estimated or model-derived feedback clearly.
-   Support accessibility, readable typography and adequate touch
    targets.
-   Support portrait and landscape layouts.
-   Respect system theme and status-bar contrast.
-   Keep personal learning data inspectable and user-correctable.
-   Avoid sending user recordings or transcripts off-device without
    explicit, informed consent.

------------------------------------------------------------------------

## 10. Recommended execution order

1.  Verify the current branch and reproduce each documented device
    issue.
2.  Capture screenshots and record the existing navigation flows.
3.  Fix functional and accessibility defects.
4.  Redesign onboarding and the Home screen.
5.  Improve processing and assessment failure recovery.
6.  Redesign feedback and add repeat-practice comparison.
7.  Implement evidence-backed weakness detection.
8.  Add deterministic recommendations and revision scheduling.
9.  Add the roadmap and communication profile.
10. Evaluate role-play, pronunciation and engagement features after the
    core learning loop is validated.

**Final product direction:** Make Vaagmi a personal communication coach
that understands a user's recurring communication patterns, prescribes
focused practice and demonstrates measurable improvement over time.
