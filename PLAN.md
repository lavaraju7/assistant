# Implementation Plan

What is built, and what comes next. Requirements are in [docs/SPEC.md](docs/SPEC.md), the design in [ARCHITECTURE.md](ARCHITECTURE.md), the running state in [PROGRESS.md](PROGRESS.md).

The full plans for Phases 0 to 3 (M0–M11, P2.1–P2.5, P3.0–P3.5, with every task list and owner question) are archived in [docs/archive/PLAN-phases-0-3.md](docs/archive/PLAN-phases-0-3.md). Read them only for the history behind a decision.

**How to use this plan**
- Work one milestone at a time, top to bottom. Within a milestone, one task at a time: implement, test, update PROGRESS.md.
- A milestone that changes the product or the design is proposed here first, with recommended answers to its open questions; the owner accepts or changes them before code is written (AGENTS.md).
- "Device check" means run on a real arm64 phone in airplane mode. An emulator result does not count.
- A milestone is done when every acceptance check is ticked in PROGRESS.md with its evidence, or marked *pending device verification*.
- If a task turns out to be wrong or impossible, stop, record why under Known issues in PROGRESS.md, and change this plan before continuing.

## What Vaagmi is

An offline Android app that coaches one person to speak English clearly, tell stories well and fix their own communication weaknesses. Everything runs on the phone; the network is used only to download models (Hard Rule 1). Interview practice was removed in Phase 3.

## Standing owner decisions

| Topic | Decision |
|-------|----------|
| Network | Allowed for model download only (Q2) |
| Distribution | Personal use only; models with non-commercial licences are acceptable, licence recorded (Q3) |
| Language of practice | English speech only; native-language words are not transcribed (A10, Phase 3 D10) |
| Chat model | Gemma 4 E2B Instruct through LiteRT-LM, CPU backend (the GPU backend ignores the JSON schema) |
| Speech models | Whisper Base English (recognition), Silero VAD, the English MFA forced aligner (optional word and phone timing) |
| Brand | Vaagmi, plum colours |
| Focus areas | Clarity and structure, Storytelling, Delivery, Language; the user ranks them (Phase 3 D3) |
| Native language | Told by the user, never inferred from the voice; the app never calls an accent wrong, only says which patterns may affect being understood. Profiles for Telugu, Hindi and Tamil, written from cited sources (D6, Hard Rule 7) |
| Daily adaptation | Today's session is rebuilt each day from evidence; a skill needs several separate sessions to move, so one session cannot declare a weakness fixed (D9, Hard Rule 6) |

## What is built (Phases 0 to 3)

All of it is covered by unit tests and a passing `./gradlew build`; none of Phase 3 has been run on a device yet (see PROGRESS.md).

| Area | What exists |
|------|-------------|
| Foundation | Offline guard, encrypted database and audio, model catalog with download, verify and install, residency manager (heavy models never resident together), idle unload |
| Chat | Offline AI conversation with source labels, Markdown rendering, history |
| Speech | Recording, VAD, Whisper, speech report (pace, pauses, fillers, pitch, breath groups, rhythm), forced aligner timing, delivery replay, live coach, speech analytics |
| Evaluation | Ten communication dimensions on the Gemma model, schema-validated output, one retry, typed failure, evidence quotes checked against the transcript, golden set 15/20 within one band |
| Coaching packs and library | Three built-in communication packs, imported documents (encrypted) with search and citations |
| Learning | Skills with provisional/established rule, observations, review cards, regression watch, exercise effectiveness, activity ranker, 7-day planner |
| Baseline and plan | Profile of the user's English, five-task baseline with a ranked weakness list, weakness plan items with targets and a mastery rule, daily "why today" plan |
| Storytelling | Story bank, story types, story rubric, retelling comparison |
| Native-language lens | Language profiles (te, hi, ta), rhythm metrics, read-aloud checks |
| Home and Progress | One recommended activity, today's plan, weaknesses, baseline-to-now card, measured results kept apart from AI opinion |
| Dictation | A mic beside every text field (SPEC CC12) |

---

## Phase 4 — UX foundation (approved 2026-12-19: owner accepted X1 to X6 as written)

Source: two documents the owner supplied, a product audit and a screen-by-screen redesign specification, kept in [docs/ux/UX-AUDIT.md](docs/ux/UX-AUDIT.md) and [docs/ux/UX-REDESIGN.md](docs/ux/UX-REDESIGN.md). Their own scope note applies: they are proposals written without a screenshot of every screen, so each item is checked against the running build before it is built (U0).

The audit's central idea is already the product's shape: understand how the person communicates, find recurring weaknesses, decide what to practise next, give a focused exercise, measure change, adapt. Phase 3 built that loop. Phase 4 is about making it easy to start, trustworthy when something fails, and clear to read.

### What the documents ask for and where the app stands (read from the code 2026-12-19)

| Item in the documents | Where the app stands | Phase 4 |
|-----------------------|----------------------|---------|
| First run: goal, device check, recommended models, total size, pause and resume, integrity check, microphone and speech test, first practice | Onboarding collects name, goals, native language and priorities, then shows a privacy note. It does not check the device, recommend models, install them or test the microphone; models are installed from Model Manager, whose installer already pauses, resumes, retries and verifies checksums | U1 |
| Home answers "what should I practise today?" | Built (M10, P3.4, P3.5): one recommendation with a reason, today's plan, continue, progress | Device check only |
| Processing stages, cancel, retry, never lose a recording | The recording is saved before analysis; Practice shows speech steps; the Evaluation screen has retry and opens from a saved recording by its id. Analysis does not survive the app being killed (F18). There is no single staged view, and it is unchecked whether a failed evaluation is offered again from History and Recordings | U2 |
| Typed and spoken answers assessed differently | **Done 2026-12-19 (U2a).** A chat message is rated without delivery dimensions and labelled as rated from its words | U2 |
| AI evaluation sometimes fails | Output is validated, bad quotes are dropped, one retry, then a typed failure and nothing stored. Failures on long recordings were common on the phone | U2 |
| Feedback in three levels: one strength, one priority, one next exercise; detail on demand; practise again and compare | Session feedback has a rating ring, a verdict sentence, expandable dimensions with evidence, measured apart from AI. No single "next exercise", no practise-again, no before-and-after for an ordinary drill (story retellings are compared) | U3 |
| Transcript with evidence highlighted | Evidence quotes are shown and checked against the transcript; replay marks pauses and fillers. Evidence is not highlighted inside the transcript | U3 |
| Practice catalogue filters | Recommended drills filters by area and Revision; none by duration, difficulty or new versus done; no situation tags | U4 |
| Consistent navigation, landscape, status bar, plural forms, History tap target, Markdown | Fixed in code 2026-12-06 (navigation rail, status-bar scrim, plural resources, plain chip, chat Markdown with simple symbols); never re-checked on a device. Full LaTeX is not rendered | U0, then U4 |
| Inspectable, correctable profile of strengths and weaknesses | Profile lists memory items the user can add, edit and delete; Progress shows measured results apart from AI opinion; weaknesses cannot be dismissed or corrected, and no evidence is shown per weakness | U5 |
| Settings grouped by intent; privacy and retention; accessibility | Not reviewed in the build yet | U0, U5 |
| Weakness detection, daily recommendation, revision schedule, roadmap | Built (P2.4, P3.4): review cards, context weaknesses, regression watch, 7-day plan. Missing: reschedule or skip, a plan that reacts to a changed goal or time, an overdue backlog that stays small | U6 |
| Role-play, adaptive difficulty, vocabulary coaching, exercises from imported documents | Not built (interview loops and difficulty went with the interviews; document exercises were withdrawn in P2.6) | Later |
| Weekly summary, milestones, reminders, achievements | Streak and week count exist on Home; the rest does not | Later |
| Local product measures | No analytics library may be added (Hard Rule 1); everything below can be computed on the phone from stored data | U6 |

### Where the documents do not fit this product

- **Interview scenarios** in the practice filters are dropped; situations are presentation, workplace discussion, casual conversation and storytelling.
- **"Communication fingerprint"** is built only from measured speech habits and checked skill evidence, with the user able to correct it; it never describes personality or psychology (Hard Rule 7).
- **Streaks and session counts** are never the measure of success; the north-star measure (a measurable improvement in at least one skill over four weeks) is defined only after comparable-exercise rules exist (U6).
- **Cloud sync, social feed, leaderboards, several AI agents, custom model training** stay out, as the audit itself recommends.

### Milestones (one at a time; each ends in a green `./gradlew build`)

**U0 Device walk-through.** *Part 1 done 2026-12-19 on the tablet without models (screens, themes, orientation; findings in PROGRESS.md); the parts that need models and a voice remain.* On a phone: install the release build, walk every flow in portrait and landscape and in light and dark themes, capture screenshots, and record for each of the audit's eight documented issues whether it is really fixed. Result: a short findings list in PROGRESS.md that sets the order of U1, U4 and U5. Needs a device and the owner; no code. It also settles the open Phase 3 device checks listed in PROGRESS.md.

**U1 First-run setup.** Explicit setup states (`Welcome`, `CheckingDevice`, `Downloading`, `Verifying`, `Ready`, `Failed`) in a `ModelSetupViewModel`, saved so an interrupted setup resumes. Checks memory and free storage, recommends the one default set of models with the total size shown, installs it through the existing `ModelInstaller`, then a microphone and speech test (say a sentence, see the words, using `DictationController`) and the first practice or the baseline.
- Acceptance: the user sees what each stage is doing; a failed download retries without restarting onboarding; leaving and returning loses nothing; models are checked before the features that need them are offered; unsupported devices get a plain explanation and a fallback.
- Test cases (redesign 7): fresh install, insufficient storage, interrupted download, failed checksum, unsupported device, permission denied, resume after restart.

**U2 Honest scoring and recoverable evaluation.** *(a) and (b) done 2026-12-19.* (a) A typed answer is scored only on text dimensions; delivery dimensions are not rated and the result says it came from typed text. (b) One staged view of saving, transcribing, metrics, evaluating and preparing feedback, with the measured metrics shown as soon as they exist. (c) An evaluation that failed can be retried later, from History and Recordings as well as from the Evaluation screen, without recording again; the message says which stage failed. (d) Analysis that was running when the app was killed is offered again on the next start. (e) Recording session (redesign 3.4): "Record again" today throws the last take away without asking; it will keep the previous take until the user confirms discarding it, and stopping by accident is guarded.
- Acceptance: no invalid or partial AI output is shown as an assessment; a recording is never lost; typed and spoken results are labelled and scored separately (Hard Rules 4 and 5).
- Test cases (redesign 7): transcription failure, invalid model JSON, evidence mismatch, model timeout, cancellation, retry without re-recording, metrics present with the AI assessment unavailable (unit tests); microphone unavailable, recording interrupted, retake, discard, app sent to the background while recording, long and short recordings (device).

**U3 Feedback you can act on.** Level 1: one thing done well, one priority, one next exercise, and a practise-again button. Level 2: the existing detail in expandable sections, with the transcript passage highlighted where the evidence matches exactly. Level 3: repeat the same prompt and compare with the previous attempt on measured values first, AI opinion second. Every claim is labelled measured, AI opinion or uncertain; nothing is hidden.
- Acceptance: the main takeaway reads in a few seconds; a single response never changes a skill score (Hard Rule 6); a comparison is offered only between attempts of the same prompt.
- Test cases: same exercise attempted repeatedly; comparison asked for between attempts that are not comparable (refused with a reason).

**U4 Practice catalogue and navigation.** Filters that combine and clear: area, situation, duration, difficulty, recommended for me; each exercise card says new, due for revision or done (the area and Revision filters already exist). Fix whatever U0 found in navigation, landscape and system bars.
- Acceptance: the catalogue works offline; the user can tell a revision exercise from a new one.
- Test cases (redesign 7): portrait and landscape, small and large displays, light and dark themes, large font, back from nested screens, repeated taps on nested controls.

**U5 Profile, settings and accessibility.** Settings grouped by intent (learning, personal profile, models and storage, privacy, appearance). A communication profile screen showing each strength and weakness with its evidence and confidence, where the user can correct or dismiss an observation. Large-font, touch-target, contrast and chart text-alternative pass.
- Acceptance: a dismissed observation stops steering the plan; storage use and recording retention are understandable.

**U6 Revision, plan changes and local measures.** The user can dismiss or swap today's recommendation, and the app records locally whether a recommendation was started and finished (audit 4, steps 6 and 7); the user can reschedule or skip a plan item; changing a goal or the daily time rebuilds the plan; overdue items never form an intimidating list. A local-only "How it is going" view computed from stored data: practice days per week, recommendations accepted, repeat-exercise change, weaknesses resolved, evaluation failure rate, setup failures. The four-week improvement measure is defined first, with the minimum evidence and the comparable exercises it needs.
- Acceptance: each recommendation has a reason; no improvement is implied without comparable evidence; a dismissed recommendation is not offered again that day.
- Test cases (redesign 7): no history, insufficient evidence, several recurring weaknesses, goal priority changed, revision postponed.

**Later, each needing its own proposal:** smart follow-up questions on a weak answer (audit 3.2), scenario role-play, adaptive drill difficulty, vocabulary exercises, exercises from imported documents with source attribution, weekly summaries, milestones, opt-in reminders (a scheduler and the notification permission, checked against Hard Rule 1 first).

### How the rest of the documents are covered

| Section | How it is handled |
|---------|-------------------|
| Audit 2.6, documented device issues | Listed in the table above; fixed in code 2026-12-06 except typed scoring (U2) and evaluation failures (U2); all re-checked in U0 |
| Audit 4, recommendation engine | Already deterministic: `ActivityRanker` weighs weakness, area priority (the user's goal), due reviews and plan items, excludes provisional skills from weakness weight, matches minutes and gives a typed reason. The audit's 0.35/0.25/0.25/0.15 formula is not adopted, because the ranker's weights are documented and tested (ARCHITECTURE section 11); what it adds is dismiss or swap and acceptance tracking (U6). The LLM never schedules or ranks |
| Audit 5, architecture and data entities | No new tables. `learning_goal` is the area priorities and plan targets; `skill_observation` and `exercise_attempt` exist; `weakness_pattern` and `learning_plan` are derived each time, not stored (decision 102); `revision_schedule` is the review cards; `practice_exercise` is the activity catalog. New code goes into existing packages (AGENTS.md: no module or package the task does not need) |
| Audit 8 and redesign 8, product measures | Local view in U6 (X5) |
| Audit 9, quality requirements | Offline-first, validated model output, traceable evidence and labelled AI opinion are Hard Rules 1, 4, 5 and 8 already; resumable installs (U1); never losing a recording (U2); accessibility, landscape and system bars (U0, U4, U5); correctable personal data (U5) |
| Audit 7, features to defer | Kept out, as listed above |
| Redesign 1, principles | Applied to every milestone; "one primary action per screen" is checked screen by screen in U0 |
| Redesign 3.4, recording session | U2 (e) |
| Redesign 3.10, Library | Document status is already shown (indexing, ready, failed, needs reindex); "use this document for practice" waits for document exercises (Later) |
| Redesign 4, design system | The processing-stage indicator, error and empty panels and expandable sections are built once in `ui.components` in U2 and U3 and reused; U5 checks font scaling, touch targets, contrast and chart text alternatives |
| Redesign 5, Compose guidance | Already the project's rules (AGENTS.md conventions: one `StateFlow<UiState>` per ViewModel, no business logic in UI, typed errors) |
| Redesign 7, acceptance test plan | Each milestone above lists its test cases: onboarding cases in U1, practice and evaluation in U2, navigation and layout in U0 and U4, learning in U3 and U6 |
| Audit 10 and redesign 9, execution order | Both start with a device walk-through. No device is available now, so X1 recommends starting with U2 and U3, which unit tests can prove, and running U0 before the layout work |

### Decisions (accepted 2026-12-19, all as recommended)

| # | Question | Recommendation |
|---|----------|----------------|
| X1 | Order | U2 and U3 first: they are logic that unit tests can prove and they fix the open scoring bug. U0 whenever a phone is available, and before U1, U4 and U5, which are layout-heavy. Alternative: U0 first, which waits for a device |
| X2 | Model setup | One recommended set (chat, speech recognition, VAD, embedding) shown with its total size from the catalog and installed in one go; the choice of individual models stays in Model Manager. Alternative: let the user choose during onboarding (more technical terms up front) |
| X3 | Typed answers | Score text dimensions only and label the result typed (U2a). Alternative: keep one rating for both |
| X4 | Situations | Tag activities with presentation, workplace discussion, casual conversation or storytelling; no interview tag |
| X5 | Product measures | Computed and shown on the phone only; nothing leaves it; no analytics library |
| X6 | Engagement | Weekly summary and milestones after U6; reminders only if you ask for them |

### Phase 4 risks

- Gemma 4 E2B on the phone is the limit on evaluation reliability and speed (about 2.4 minutes per evaluation); U2 makes failure recoverable, it does not make the model better.
- Nothing in Phase 3 or Phase 4 has been seen on a phone yet; U0 may change the order or the content of U1, U4 and U5.
- First-run model download is about 2.6 GB on Wi-Fi (chat 2.4 GB, Whisper 153 MB, embeddings 35 MB, VAD 0.6 MB, plus 49 MB for the optional timing model, as Model Management shows); setup must survive the app being killed, which U1 has to prove on a device.

## Open device checks

Phase 3 and dictation checks, and the older speech checks, are listed under *Pending device verification* in PROGRESS.md. They are part of U0.
