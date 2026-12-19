# UX Redesign Specification --- Vaagmi

**Repository:** https://github.com/lavaraju7/assistant\
**Purpose:** Screen-by-screen UX redesign blueprint and implementation
acceptance criteria.\
**Status:** Proposed specification. Validate against the current Android
build before implementation.\
**Update 2026-12-19:** The owner approved the redesign mockups
([mockups/2026-12-19-redesign-mockups.pdf](mockups/2026-12-19-redesign-mockups.pdf))
as the visual source of truth. Look, layout, design tokens, component
contracts and tablet and phone layouts are now specified in
[DESIGN-SPEC.md](DESIGN-SPEC.md), which wins on look and layout. This
document still describes behaviour. Section 2 below is updated to the
approved navigation.

> Scope note: The earlier repository review identified product-level
> risks and several device-testing observations, but did not establish a
> complete visual inspection of every Compose screen. This document
> specifies the target experience; it does not claim that every proposed
> layout is a screenshot-verified diagnosis of the current app.

------------------------------------------------------------------------

## 1. UX principles

1.  **Action before analytics:** The next useful practice action should
    be obvious.
2.  **One primary action per screen:** Avoid competing calls to action.
3.  **Progressive disclosure:** Show a short, actionable summary first;
    make detailed analysis optional.
4.  **Evidence over vague judgment:** Feedback should link to transcript
    evidence or measured metrics.
5.  **Recoverability:** Preserve recordings and partial results when
    inference fails.
6.  **Offline-first clarity:** Explain setup and local processing
    without exposing unnecessary technical detail.
7.  **User agency:** Let users change goals, dismiss recommendations and
    correct their profile.
8.  **Accessible by default:** Support readable text, contrast, touch
    targets, dynamic font sizes and landscape layouts.

------------------------------------------------------------------------

## 2. Proposed information architecture

Primary navigation (approved 2026-12-19, see DESIGN-SPEC.md section 3):

| Destination | Purpose | Holds |
|---|---|---|
| Home | Daily recommendation and learning overview | Weekly objective, today's exercise, learning progress, upcoming practice |
| Learn | Learning material | Knowledge library and documents, coaching packs, communication techniques |
| Practice | Speaking practice | Speaking exercises, AI conversation, baseline, story bank, drills, session history |
| Improve | Progress and insight | Progress and skill trends, how it is going, communication profile, native-language lens |

Profile and Settings are reached from a profile control (the bottom of
the navigation rail, or the header on phones), not a fifth destination.

Use consistent destination icons and labels. Do not use back-arrow icons
as primary destination icons. Back navigation belongs to the navigation
hierarchy, not the destination bar.

Secondary destinations such as feedback details, roadmap details and
session history should be reachable from their parent screen.

------------------------------------------------------------------------

## 3. Screen specifications

## 3.1 Onboarding

**User goal:** Understand the product and get to a first practice
session without needing to understand AI infrastructure.

### Layout

1.  Product value proposition.
2.  Goal selection.
3.  Device compatibility check.
4.  Recommended setup.
5.  Model download and verification.
6.  Microphone check.
7.  First practice.

### Interaction requirements

-   Show the total required download size before download begins.
-   Explain storage requirements and model purpose in plain language.
-   Provide pause, resume, retry and cancel.
-   Preserve setup progress across process death/restart.
-   Explain unsupported-device states and available alternatives.
-   Request microphone permission at the point it is needed, with
    context.
-   Do not ask for unrelated permissions during onboarding.

### Acceptance criteria

-   A user can understand what setup is doing at every stage.
-   A failed download can be retried without restarting the entire
    onboarding.
-   A user can leave setup and return without losing completed work.
-   Model readiness is verified before enabling dependent practice
    features.

------------------------------------------------------------------------

## 3.2 Home

**User goal:** Know what to practice today and why.

### Content hierarchy

1.  Greeting and learning status.
2.  Recommended exercise card.
3.  Reason for recommendation.
4.  Continue previous session, if one exists.
5.  Skill progress summary.
6.  Weekly practice consistency.
7.  Recent improvement.

### Recommended exercise card

Display: - Exercise title. - Target skill. - Estimated duration. -
One-sentence recommendation reason. - Start action.

Example recommendation:

> Practice explaining a technical concept in two minutes. Your recent
> answers are logically structured, but your transitions are repetitive.

### Empty states

-   New user: guide them to choose a goal and start a baseline exercise.
-   No recommendation: offer a short diagnostic exercise.
-   No recent session: show a clear start action.
-   Model unavailable: explain which capability needs setup and link to
    setup.

### Acceptance criteria

-   The primary action is visible without scrolling on common phone
    sizes.
-   The recommendation reason is understandable.
-   The screen does not overwhelm users with detailed charts.
-   Users can reach the previous session and skill details.

------------------------------------------------------------------------

## 3.3 Practice catalogue

**User goal:** Find an exercise matching a skill, situation and
available time.

### Filters

-   Skill: clarity, structure, storytelling, delivery, language.
-   Scenario: interview, presentation, workplace discussion, casual
    conversation.
-   Duration.
-   Difficulty.
-   Recommended for me.

### Exercise card

Display: - Exercise name. - Skill focus. - Duration. - Difficulty. -
Short description. - Whether it is new, due for revision or completed.

### Acceptance criteria

-   Filters can be combined and cleared.
-   Exercise details explain the expected outcome.
-   Users can distinguish a new exercise from a revision exercise.
-   The catalogue remains useful offline.

------------------------------------------------------------------------

## 3.4 Recording session

**User goal:** Understand the prompt, record comfortably and know the
recording state.

### Layout

1.  Exercise prompt and objective.
2.  Optional preparation guidance.
3.  Recording timer.
4.  Waveform or clear audio-level indicator.
5.  Start, pause, resume and stop controls as supported.
6.  Retake and submit actions.
7.  Recording duration and relevant limits.

### Interaction requirements

-   Make the active recording state unmistakable.
-   Show microphone permission errors with recovery instructions.
-   Avoid accidental recording termination.
-   Confirm destructive discard actions.
-   Preserve a completed recording before evaluation begins.
-   Support retake without losing the previous attempt unless the user
    explicitly discards it.

### Acceptance criteria

-   Recording state is always visible.
-   The primary recording control is easy to reach.
-   Users can recover from permission and audio-capture errors.
-   A recording remains available if evaluation fails.

------------------------------------------------------------------------

## 3.5 Processing and evaluation

**User goal:** Know that the recording is being processed and understand
what remains.

### Suggested stages

1.  Saving recording.
2.  Transcribing speech.
3.  Calculating speech metrics.
4.  Evaluating communication.
5.  Preparing feedback.

Show completed, current and pending stages. Do not imply a precise
remaining-time estimate unless it is based on reliable measurements.

### Failure states

**Transcription failed** - Explain that speech could not be
transcribed. - Preserve the audio. - Offer retry.

**Metrics unavailable** - Show which metrics could not be calculated. -
Continue with supported feedback where appropriate.

**AI assessment failed** - Preserve transcript and deterministic
metrics. - Explain that the detailed assessment is unavailable. - Offer
retry without requiring another recording.

### Acceptance criteria

-   Every long-running operation has a visible state.
-   Users can distinguish a slow operation from a failed one.
-   Errors have a clear next action.
-   No invalid or partial AI output is presented as a successful
    assessment.

------------------------------------------------------------------------

## 3.6 Feedback summary

**User goal:** Understand the most important lesson and know what to do
next.

### Above-the-fold hierarchy

1.  Short session outcome.
2.  One or two strengths.
3.  One priority improvement.
4.  Suggested next action.
5.  Practice-again button.

Do not make a single opaque score the entire assessment. If a score is
shown, explain what it measures and how it was derived.

### Detailed feedback

Use expandable sections:

-   Clarity and structure.
-   Storytelling.
-   Delivery.
-   Language.
-   Transcript and evidence.
-   Suggested alternative phrasing.

For every important observation, show evidence or clearly label it as a
model-generated interpretation.

### Acceptance criteria

-   Users can understand the main takeaway quickly.
-   Feedback does not present unsupported certainty.
-   Detailed findings remain available.
-   The next exercise is actionable.

------------------------------------------------------------------------

## 3.7 Transcript and annotations

**User goal:** Connect feedback to the words they actually said.

### Requirements

-   Render Markdown safely and consistently.
-   Render supported mathematical notation where relevant.
-   Highlight transcript passages associated with feedback.
-   Distinguish transcript text from AI commentary.
-   Provide timestamps when reliable alignment data exists.
-   Support copy and text selection.
-   Avoid highlighting evidence that does not exactly match the
    transcript.

### Acceptance criteria

-   No raw Markdown or LaTeX syntax is exposed when it should be
    rendered.
-   Evidence references resolve to the correct transcript passage.
-   Missing alignment data does not break the transcript view.

------------------------------------------------------------------------

## 3.8 Progress

**User goal:** See whether communication skills are improving.

### Layout

1.  Overall learning summary.
2.  Individual skill cards.
3.  Trend over time.
4.  Recurring strengths and weaknesses.
5.  Recent practice history.
6.  Suggested next focus.

### Important distinctions

-   Practice volume is not the same as skill improvement.
-   A single-session score is not a reliable long-term trend.
-   Compare equivalent exercises or normalized skill measures.
-   Show confidence or insufficient-data states where appropriate.

### Acceptance criteria

-   Charts have labels and accessible text alternatives.
-   Users can inspect the sessions behind a trend.
-   The app does not imply improvement when there is insufficient
    comparable evidence.

------------------------------------------------------------------------

## 3.9 Roadmap and revision

**User goal:** Understand the learning path and what is due next.

### Layout

-   Current goal.
-   Weekly focus.
-   Upcoming exercises.
-   Revision items due.
-   Completed milestones.

### Revision behavior

Use spaced repetition as a scheduling aid, not as a rigid claim about
learning. Let users reschedule or skip an exercise.

### Acceptance criteria

-   Each recommendation has a reason.
-   Users can change goals and available practice time.
-   Overdue items do not create an intimidating backlog.
-   The plan adapts when a user changes priorities.

------------------------------------------------------------------------

## 3.10 Library

**User goal:** Use learning materials as a source for relevant practice.

### Requirements

-   Clear imported-document status.
-   Search and browse.
-   Explain how a document can be used for practice.
-   Offer contextual prompts based on selected material.
-   Show indexing or retrieval errors with recovery steps.
-   Keep source material and generated coaching separate.

### Acceptance criteria

-   Users can tell whether a document is ready for use.
-   Generated exercises can identify their source material.
-   Missing or unavailable source passages are not fabricated.

------------------------------------------------------------------------

## 3.11 Profile and settings

Organize settings into clear groups:

**Learning** - Goals and priorities. - Available practice time. -
Reminder preferences.

**Personal learning profile** - Communication fingerprint. - Observed
strengths and weaknesses. - Corrections and dismissed observations.

**Models and storage** - Installed models. - Storage usage. - Model
updates and setup recovery.

**Privacy** - Local data controls. - Recording and transcript
retention. - Any optional data-sharing behavior.

**Accessibility and appearance** - Theme. - Text size support. - Audio
and visual preferences.

### Acceptance criteria

-   Users can inspect and correct personal learning observations.
-   Storage usage is understandable.
-   Privacy behavior is explicit.
-   Settings are grouped by user intent rather than internal
    architecture.

------------------------------------------------------------------------

## 4. Cross-screen design system

### Visual hierarchy

-   Use one prominent screen title.
-   Use consistent spacing and card styles.
-   Reserve strong visual emphasis for the primary action and important
    state.
-   Avoid using color alone to communicate success, failure or recording
    state.
-   Keep secondary metadata visually quieter.

### Components to standardize

-   Primary and secondary buttons.
-   Skill progress indicators.
-   Exercise cards.
-   Recommendation cards.
-   Feedback insight cards.
-   Expandable detail sections.
-   Processing-stage indicators.
-   Error and empty-state panels.
-   Transcript annotation components.
-   Confirmation dialogs and bottom sheets.

### Accessibility and responsive behavior

-   Support Android font scaling.
-   Provide meaningful content descriptions.
-   Ensure adequate touch targets.
-   Maintain text/background contrast.
-   Support portrait and landscape.
-   Respect system bar contrast in light and dark themes.
-   Test small screens and large font settings.
-   Ensure charts have non-visual summaries.

------------------------------------------------------------------------

## 5. Compose implementation guidance

Keep Composables focused on rendering state and forwarding user actions.
Keep business logic in ViewModels/use cases and persistence behind
repositories.

Suggested screen state pattern:

``` kotlin
data class HomeUiState(
    val isLoading: Boolean = false,
    val recommendation: DailyRecommendation? = null,
    val skillProgress: List<SkillProgressUi> = emptyList(),
    val recentSession: SessionSummaryUi? = null,
    val error: UiMessage? = null
)
```

Suggested one-way data flow:

``` text
User action
   ↓
Composable
   ↓
ViewModel
   ↓
Use case
   ↓
Repository
   ↓
Local data / model service
   ↓
UiState
   ↓
Composable
```

Implementation rules:

-   Use stable UI models rather than exposing database entities
    directly.
-   Model loading, empty, success and failure explicitly.
-   Keep long-running work cancellable where appropriate.
-   Preserve user data before invoking model inference.
-   Avoid running expensive inference on the main thread.
-   Use lifecycle-aware collection of state.
-   Keep navigation events separate from persistent screen state.
-   Test domain decisions independently from Compose rendering.

------------------------------------------------------------------------

## 6. Prioritized implementation backlog

### P0 --- Foundation

-   [ ] Reproduce and fix documented UI defects.
-   [ ] Improve onboarding and model setup.
-   [ ] Establish consistent navigation.
-   [ ] Redesign Home around one daily recommendation.
-   [ ] Improve recording and processing states.
-   [ ] Preserve recordings on evaluation failure.
-   [ ] Validate structured AI output.
-   [ ] Redesign feedback summary.
-   [ ] Render Markdown and supported math.
-   [ ] Correct typed-versus-spoken assessment behavior.
-   [ ] Test portrait, landscape and accessibility settings.

### P0 --- Personalization

-   [ ] Aggregate validated skill observations.
-   [ ] Detect recurring weaknesses.
-   [ ] Implement deterministic recommendation scoring.
-   [ ] Add recommendation explanations.
-   [ ] Add revision scheduling.
-   [ ] Add repeat-practice comparison.
-   [ ] Add a user-correctable communication profile.

### P1 --- Advanced coaching

-   [ ] Add scenario-based role-play.
-   [ ] Add adaptive exercise difficulty.
-   [ ] Add pronunciation and rhythm analysis where technically
    reliable.
-   [ ] Add personalized vocabulary exercises.
-   [ ] Generate exercises from imported material with source
    attribution.

### P2 --- Engagement

-   [ ] Weekly summaries.
-   [ ] Meaningful milestones.
-   [ ] Opt-in reminders.
-   [ ] Advanced progress views.

------------------------------------------------------------------------

## 7. Acceptance test plan

### Onboarding

-   Fresh install.
-   Insufficient storage.
-   Interrupted download.
-   Failed checksum.
-   Unsupported device.
-   Permission denied.
-   Resume after app restart.

### Practice

-   Microphone unavailable.
-   Recording interrupted.
-   User retakes.
-   User discards recording.
-   App backgrounded during recording.
-   Long and short recordings.

### Evaluation

-   Successful transcription and evaluation.
-   Transcription failure.
-   Invalid model JSON.
-   Evidence mismatch.
-   Model timeout.
-   Cancellation.
-   Retry without re-recording.
-   Partial metrics with unavailable AI assessment.

### Navigation and layout

-   Portrait and landscape.
-   Small and large displays.
-   System light and dark themes.
-   Large font settings.
-   Back navigation from nested destinations.
-   Repeated taps on nested controls.

### Learning

-   No historical data.
-   Insufficient evidence.
-   Multiple recurring weaknesses.
-   Goal priority changed.
-   Revision postponed.
-   Same exercise attempted repeatedly.
-   Improvement comparison with non-comparable attempts.

------------------------------------------------------------------------

## 8. Product success criteria

Track:

-   Onboarding completion.
-   Time to first practice.
-   Practice completion rate.
-   Weekly active practice days.
-   Recommendation acceptance.
-   Repeat-exercise improvement.
-   Weakness resolution.
-   Assessment failure rate.
-   Model setup failure rate.

The primary outcome should be the percentage of active users who
demonstrate measurable improvement in at least one communication skill
over a rolling four-week period.

Define comparable exercises, scoring reliability and minimum evidence
thresholds before using this as a product KPI.

------------------------------------------------------------------------

## 9. Implementation sequence

1.  Capture current screenshots and navigation flows.
2.  Reproduce documented defects on a real device.
3.  Fix functional and accessibility problems.
4.  Implement onboarding and setup improvements.
5.  Redesign Home and primary navigation.
6.  Improve recording, processing and recovery.
7.  Redesign feedback and transcript evidence.
8.  Add repeat-practice comparison.
9.  Implement weakness detection and recommendations.
10. Add roadmap and revision scheduling.
11. Validate role-play and advanced coaching.
12. Add engagement features only after the core learning loop works.

**Design outcome:** A calm, focused coaching experience in which the
user always understands what to practice, why it matters, what they did
well, what to improve and how progress is changing.
