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
| Brand | Vaagmi, "Find your voice. Shape your ideas." Coral `#E66B45`, teal `#27786D`, paper `#FAF7F2`, charcoal `#1F1D1B` (logo, 2026-12-22) |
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
| Evaluation | Ten communication dimensions on the Gemma model, schema-validated output, one retry, typed failure, evidence quotes checked against the transcript, golden set 15/20 within one band (on the earlier set; replaced 2026-12-22, decision 137, not yet run) |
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

### Remaining work, in order (planned 2026-12-19, before any of it is coded)

One task at a time, top to bottom; each ends with tests, a green `./gradlew build` and PROGRESS.md updated. "Device" lists what only a phone can prove; those checks go to *Pending device verification* until run. Decisions Y1 to Y7 below were accepted by the owner on 2026-12-19.

U2 to U6 are done in code (PROGRESS.md): steps 1 to 9 and 11 to 31 below, each unit-tested and none run on a device. Step 10, the device walk-through with models installed, needs the owner and the tablet and is still open; step 31 is a proposal awaiting the owner's yes.

| Step | Task | What it does | Proven by |
|------|------|--------------|-----------|
| 1 | **U2e-1 Retake keeps the take** | "Record again" asks first ("Discard this take and record again?"); cancelling keeps the take ready to play and analyse; confirming deletes its encrypted file (today it is left on disk) | ViewModel tests: cancel keeps state and file, confirm deletes the file. Device: retake, discard |
| 2 | **U2e-2 No accidental loss** | Back or leaving Practice while recording, or with a take not yet analysed, asks first. A stopped, unanalysed take gets the U2d marker at Stop, so Home offers it ("not analysed yet") if it is left behind (Y2) | ViewModel tests for the guard and the marker at Stop; store test for the Home offer. Device: back while recording, leaving with a take |
| 3 | **U2e-3 Recording continues in the background** | Recording runs in a foreground service of type microphone with an ongoing notification ("Vaagmi is recording", with Stop and Pause), so leaving the app or turning the screen off does not silence or end it (Y1). Started only from a visible screen, as Android requires; stops with the recording. The notification permission is asked at the first recording, with context; recording still works if it is denied. No network, nothing leaves the phone | Service state tests on the JVM where possible. Device: app backgrounded and screen off during recording, notification Stop, permission denied, Android 14+ rules |
| 4 | **U2e-4 Delete means delete** | "Delete all recordings" and Clear data also delete takes no recording row names, and their markers (Y2) | Store test with orphan files. Device: storage figure drops to zero |
| 5 | **U3a Shared pieces** | `ui.components`: an expandable section, an error panel (what failed, what is kept, one action) and an empty-state panel, used from here on instead of each screen's own (redesign 4) | Compose previews; used by U3b–U3e |
| 6 | **U3b Takeaway first** | Above the fold on Evaluation: one-line outcome, one or two strengths, one priority, the next exercise with a Start button, and "Practise again" (same exercise). Chosen by a pure domain rule from the validated report; every line labelled AI opinion; nothing new is inferred | Domain tests for the rule (ties, no strengths, no problems, nothing scored). Device: reads in a few seconds |
| 7 | **U3c Details by area** | The rest of the report in expandable sections: Clarity and structure, Storytelling, Delivery, Language, Alternative phrasing. Each dimension maps to its area in the domain (one mapping, shared with Progress); delivery shows measured values beside the AI opinion, kept apart | Mapping test over every built-in rubric key |
| 8 | **U3d Transcript with evidence** | A transcript section on Evaluation: quoted evidence highlighted only where it matches the transcript exactly; tapping a strength or problem scrolls to its passage; transcript text and AI commentary styled differently; text selectable | Domain tests for exact matching (case, repeated phrases, no match → no highlight). Device: long transcript scrolling |
| 9 | **U3e Compare attempts** | On a second or later attempt of the same exercise, "Compare with last time": measured values first (pace, fillers, pauses), then AI bands; refused with a reason when the attempts are not comparable (different exercise, too short, no transcript). Generalises the story comparison | Domain tests: same exercise repeated; non-comparable refused; one attempt only |
| 10 | **U0 part 2 Device walk-through** | With the models installed on the tablet (about 2.6 GB): every flow that needs a model or a voice, in both orientations and themes, plus the whole *Pending device verification* list. Findings may change steps 11 to 25 | Needs the owner and the device; no code |
| 11 | **U1a Onboarding survives restart** | The onboarding step and entered values are kept across the app being killed (today it restarts at step 1) | ViewModel test with a restored state |
| 12 | **U1b Device check** | Pure rules: device memory against each model's minimum, free storage against the recommended set's total size; plain messages for "not enough space" and "this phone cannot run the chat model", with what still works | Domain tests for each outcome |
| 13 | **U1c Setup screen** | Replaces the text-only model step: the recommended set (X2) with its total size, one Install, a step list per model (U2b component), retry and cancel per model, resume after a restart; Wi-Fi only by default. Fixes multi-file downloads being dropped on restart | Domain state-machine tests; installer test for multi-file recovery. Device: fresh install, interrupted download, failed checksum, insufficient storage, resume after restart |
| 14 | **U1d Microphone and speech test** | Say one sentence, see the words (`DictationController`), with recovery steps for a denied permission or no input | Controller already tested; ViewModel test for the step. Device: permission denied, no microphone |
| 15 | **U1e First practice** | Setup ends in the baseline, or a first short exercise if the user prefers; Home's "model unavailable" line opens setup at the missing model | Navigation test of the end state |
| 16 | **U4a Exercise labels** | Each activity gets a situation (presentation, workplace discussion, casual conversation, storytelling; X4) and a difficulty (Y5), as data in the catalog | Catalog test: every activity labelled |
| 17 | **U4b Exercise card** | One shared card: title, skill, minutes, difficulty, one-line outcome, and new / due for revision / done / last practised, computed from attempts and review cards | Domain test for the status rule |
| 18 | **U4c Catalogue filters** | Area, situation, duration, difficulty and "recommended for me" combine and clear; the result count is shown; works offline | ViewModel tests for combinations and clearing |
| 19 | **U4d Navigation and layout** | Whatever U0 found; the landscape rail chosen by window width rather than height under 480 dp; back from nested screens; repeated taps do not open a screen twice | Device: portrait and landscape, small and large screens, large font |
| 20 | **U5a Settings by intent** | Groups: Learning (goals, priorities, daily time), My profile, Models and storage, Privacy (retention, export, clear data), Appearance; AI generation settings move under Advanced; the chat 4096 against evaluation 8192 context difference is settled | Device: every setting reachable in at most two taps |
| 21 | **U5b Appearance** | Theme: system, light or dark (Y6); text follows the system font size everywhere | ViewModel test for the stored choice. Device: largest font |
| 22 | **U5c What the app has noticed** | A screen of observed strengths and weaknesses, each with its evidence (sessions, quotes, measured values) and confidence; the user can mark one wrong or dismiss it, and a dismissed one stops steering the plan and Home (Y3: schema change with migration) | Domain test: dismissed skill leaves ranking and plan; migration test. Device: dismiss, then Home changes |
| 23 | **U5d Storage and retention** | Recordings and Models and storage say in plain words what is kept, for how long, and how much space it uses | ViewModel test for the figures |
| 24 | **U5e Accessibility pass** | Touch targets of at least 48 dp, contrast in both themes, colour never the only signal, chart text summaries on Progress, content descriptions; the U3a panels used on every remaining screen | Device: TalkBack walk, largest font, both themes |
| 25 | **U6a Dismiss or swap today's pick** | On Home: "Not today" or "Something else"; a dismissed pick is not offered again that day and the reason is kept | Ranker tests |
| 26 | **U6b Was it started and finished** | Stored locally when a recommendation is started and finished (Y4: shares U5c's schema change if they are built close together) | Repository and migration tests |
| 27 | **U6c Skip or move a plan item** | On Your plan: skip today or move to tomorrow | Planner tests |
| 28 | **U6d Plan follows your choices** | Changing a goal, priority order or daily time rebuilds the plan at once; overdue reviews are capped to a few a day and the rest are shown as a count, never as a long list | Planner tests: goal changed, revision postponed, many overdue |
| 29 | **U6e Four-week measure defined** | Written down first: which exercises count as comparable, the minimum evidence, and what "improved" means; a pure rule with tests; no improvement claimed without it (Hard Rule 6) | Domain tests: insufficient evidence, non-comparable attempts |
| 30 | **U6f How it is going** | A local-only view: practice days per week, recommendations started and finished, repeat-exercise change, weaknesses resolved, evaluation and setup failure rates (X5) | ViewModel tests over seeded history |
| 31 | **Engagement (X6)** | Weekly summary and milestones, proposed in this file first once U6 is done; reminders only if asked for | Its own proposal |

Why this order: steps 1 to 9 finish recovery and then make feedback, the screen used most, readable; unit tests can prove them without the device (X1). Step 10 needs the models on the tablet and the owner, and it decides details of the layout-heavy work, so it comes before U1, U4 and U5. U6 last, because its measures need U3e's comparison and U5c's dismissals.

### Decisions for the remaining work (accepted 2026-12-19: Y1 changed by the owner, the rest as recommended)

| # | Question | Recommendation |
|---|----------|----------------|
| Y1 | Recording when the app goes to the background | **Owner chose: keep recording**, through a foreground service with a notification (U2e-3). The recommendation was to pause and explain |
| Y2 | A take that was stopped but never analysed | Mark it at Stop (U2d's marker), so Home offers it if left behind, and let "Delete all recordings" and Clear data remove such takes too. Today they stay on disk unseen |
| Y3 | Dismissing an observation (U5c) | A schema change (version 9) with a migration and exported schema: a dismissed flag on skills and observations |
| Y4 | Recommendation tracking (U6b) | A small table in the same schema version as Y3 when they are built close together, otherwise its own migration |
| Y5 | Exercise difficulty | Three levels (starter, standard, stretch), assigned by me from each exercise's length and demands, listed in PROGRESS.md for the owner to review |
| Y6 | Theme | A system / light / dark choice in Appearance; the brand colours stay |
| Y7 | Order | As in the table: U2e, U3, U0 part 2, U1, U4, U5, U6. Alternative: U3 before U2e for visible change sooner |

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

### Engagement proposal (X6, step 31: proposed 2026-12-19, items 1 and 2 accepted and built 2026-12-20; reminders not asked for)

Principle: engagement here means the person can see that practising works, never pressure to come back. Everything is computed on the device from data that already exists; nothing is sent anywhere (Hard Rule 1), and nothing is invented to make a week look good (Hard Rule 6).

**Proposed, in this order:**
1. **Weekly summary.** One card on Home on the first day of the week the app is opened (dismissible, shown once): the practice days of the last seven days, what was started and finished, and, only when `FourWeekMeasure` has enough evidence, the measured change. With no evidence it says what to repeat to get some. It reuses `HowItsGoing` and `FourWeekMeasure`; no new storage beyond a "last summary shown" date in the profile preferences.
2. **Milestones, from facts only.** A short, fixed list that can be checked from stored data: first recording, first baseline finished, first exercise repeated, 4 and 12 practice days in a month, a weakness plan item mastered. Each is shown once, in words, with the date. No streak counter that resets, no points, no levels, nothing inferred about the person (Hard Rule 7). The set is data in a catalog, like activities.
3. **Reminders: not built unless asked for.** A reminder needs a notification schedule (`WorkManager` or exact alarms, a new permission flow, and a background component). The owner's decision X6 was "only if you ask for them". If wanted, the smallest form is one optional daily reminder at a time the user picks, off by default, with the notification permission already handled in U2e.

**Not proposed:** streak loss warnings, leaderboards, badges that expire, anything that compares the person with others, any figure that is not a count or a measured value.

**Cost:** items 1 and 2 are about two tasks each (a pure rule with tests, then a card); neither changes the database schema. Item 3 adds a dependency and a permission and should be its own milestone.

**Left out of "How it is going" on purpose:** the evaluation and setup failure rates the redesign asked for (X5). A failed evaluation stores nothing by design (decision 110), so there is nothing to count; counting them needs a small local counter table, which this plan does not propose without the owner's say.

### Phase 4 risks

- Gemma 4 E2B on the phone is the limit on evaluation reliability and speed (about 2.4 minutes per evaluation); U2 makes failure recoverable, it does not make the model better.
- Nothing in Phase 3 or Phase 4 has been seen on a phone yet; U0 may change the order or the content of U1, U4 and U5.
- First-run model download is about 2.6 GB on Wi-Fi (chat 2.4 GB, Whisper 153 MB, embeddings 35 MB, VAD 0.6 MB, plus 49 MB for the optional timing model, as Model Management shows); setup must survive the app being killed, which U1 has to prove on a device.

## Phase 5 — Visual redesign (direction approved 2026-12-19)

Source: the redesign mockups the owner approved with refinements ([docs/ux/mockups/2026-12-19-redesign-mockups.pdf](docs/ux/mockups/2026-12-19-redesign-mockups.pdf)) and the specification written from that review, [docs/ux/DESIGN-SPEC.md](docs/ux/DESIGN-SPEC.md) (decision 122). The spec holds the tokens, navigation, component contracts, screen layouts for tablet and phone, and acceptance criteria; this section only orders the work.

| Step | Task | Done when |
|------|------|-----------|
| V0 | Design: refresh the mockups with the owner's refinements, phone layouts for the five core screens, mockups for the screens in spec 6.6, a dark-theme sheet (spec section 9) | Owner has reviewed them. Drawn 2026-12-19 (phone versions of the 6.6 screens still to draw) |
| V1 | Foundation: tokens in `ui/theme` (light and dark), bundled heading font within 200 KB, the section 4 components with previews, navigation as Home, Learn, Practice, Improve with a profile control | Spec phase 1 checks: `ContrastTest` covers every spec 2.2 pair, route-to-tab test, APK size difference recorded. Done 2026-12-19 (APK +76,456 bytes) |
| V2 | Core: Home (states A, B, C), Practice, Recording, Feedback | Spec 6.1 to 6.4 acceptance lists. Built 2026-12-20; screen tests not yet run on a device |
| V3 | Learning intelligence: Progress, recommendations, baseline screens, story bank, plan | Spec 6.5 and its 6.6 rows. Built 2026-12-20; layout pending device verification |
| V4 | Supporting: Learn and library, profile and learning memory, settings and model management, onboarding | The remaining 6.6 rows. Built 2026-12-20; layout pending device verification |

V1 may start once the owner accepts DESIGN-SPEC.md; V2 waits for V0. Domain rules a screen needs (for example the "not comparable" condition in spec 6.4) ship first in `:core:domain` with JVM tests.

## Open device checks

Phase 3 and dictation checks, and the older speech checks, are listed under *Pending device verification* in PROGRESS.md. They are part of U0.
