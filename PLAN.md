# Implementation Plan

Milestones for building the app in [docs/SPEC.md](docs/SPEC.md) with the design in [ARCHITECTURE.md](ARCHITECTURE.md).

**How to use this plan**
- Work one milestone at a time, top to bottom. Do not start a milestone until the previous one's acceptance checks pass.
- Within a milestone, do one task at a time: implement, test, update [PROGRESS.md](PROGRESS.md), commit.
- "Device check" means run on a real arm64 phone in airplane mode. An emulator result does not count (E14).
- A milestone is done when every acceptance check is ticked in PROGRESS.md with the evidence (test name, benchmark number, or a one-line description of what was observed on the device).
- If a task turns out to be wrong or impossible, stop, record why in PROGRESS.md, and change the plan and architecture before continuing.

## Owner decisions (all answered 2026-11-17)

| # | Question | Answer |
|---|----------|--------|
| Q1 | Which phone is the benchmark target? | **Answered:** an 8 GB arm64 phone. Record its exact model and chipset in docs/MODELS.md when M1 starts. |
| Q2 | Network access? | **Answered:** allowed for model download only (amendment A1). |
| Q3 | Will the app be distributed commercially? Affects which model licences are acceptable. | **Answered:** personal use only. Models with non-commercial or research-only licences are acceptable; record the licence regardless. Revisit every model licence if this ever changes. |
| Q4 | English only for Phase 1? | **Answered:** yes (amendment A10). |

---

## M0 — Project skeleton

**Goal:** an empty app that builds, with the guardrails that keep it offline.

Tasks
1. Gradle project with the five modules, version catalog, Kotlin, Compose, Hilt, KSP, Room. Check current stable versions of each at the time of setup; do not copy version numbers from memory.
2. `:core:domain` configured as a pure JVM Kotlin module.
3. Manifest with `allowBackup="false"`, cleartext traffic disabled, and only the permissions listed in ARCHITECTURE.md section 13.
4. Network confinement guards (ARCHITECTURE.md section 4): a source scan that fails if `DownloadManager`, `java.net`, `javax.net` or `android.net.http` is referenced outside `data.models.download`; a dependency scan that fails on any networking library (OkHttp, Retrofit, Ktor, Volley) or any `com.google.firebase`, `com.google.android.gms`, analytics or crash-reporting artifact; a manifest test that fails on any permission not on the approved list.
5. Lint, unit-test and build tasks runnable with one command; document the command in README.md.
6. An app shell: one Compose activity, navigation host, empty Home.

Acceptance
- [ ] `./gradlew build` passes on a clean checkout.
- [ ] Each guard fails when violated by hand (a `java.net.URL` in a feature package, an OkHttp dependency, an extra permission) and passes when the violation is removed.
- [ ] The app installs and opens on the device.

## M1 — Feasibility spikes and benchmarks

**Goal:** prove each engine on the target phone and choose models with numbers. Spike code lives in `spikes/` and is thrown away; only the findings and the chosen libraries carry forward.

Tasks
1. **LLM:** build llama.cpp for arm64, load each chat candidate from docs/MODELS.md, measure load time, time to first token, tokens per second, peak memory. Confirm streaming, cancellation mid-generation, and JSON-schema-constrained output.
2. **ASR:** run each ASR candidate through sherpa-onnx on the scripted test recordings (docs/MODELS.md section 4). Measure real-time factor, word error rate, **filler recall**, and whether word timestamps, punctuation and confidence are available.
3. **VAD:** Silero through sherpa-onnx on the same recordings; compare detected pauses with the hand-marked ones.
4. **TTS:** list the platform `TextToSpeech` voices on the device, find ones that need no network, judge intelligibility. Decide whether a bundled TTS is needed.
5. **DSP:** implement YIN and RMS in pure Kotlin; test against synthetic sine waves of known frequency and amplitude on the JVM; time a five-minute recording on the device.
6. **Embeddings:** load the embedding candidate through llama.cpp, measure throughput in chunks per second, sanity-check that related sentences score higher than unrelated ones.
7. **PDF:** extract text from three real PDFs (a textbook chapter, a two-column paper, a slide deck) with the candidate library.
8. **Memory:** run ASR then LLM back to back through load and unload ten times; watch for leaks and out-of-memory kills.
9. Record everything in docs/MODELS.md and pick the default chat, ASR and embedding models.

Acceptance (go/no-go gates)
- [ ] One chat model meets ARCHITECTURE.md section 4 targets (6 tokens/s, 4 s to first token, 10 s load), or a smaller model is chosen and the gap is recorded.
- [ ] Constrained JSON output parses on 20 out of 20 runs.
- [ ] One ASR model transcribes faster than 0.5× real time with word error rate under 15 % on the test recordings.
- [ ] Filler recall of at least 80 % on unambiguous fillers, **or** the fallback from risk R1 is chosen and written into ARCHITECTURE.md.
- [ ] YIN is within 2 % on synthetic tones from 80 to 300 Hz.
- [ ] Ten load/unload cycles complete with stable memory.
- [ ] Every chosen model has its licence recorded.
- [ ] Each chosen model has a download URL that works without an account, or is marked import-only.
## M2 — Foundation

**Goal:** the shell a user lives in, with a working model manager. Covers F1, D1, D18 (partially).

Tasks
1. Database: SQLCipher-backed Room with Keystore-wrapped key; tables `user_profile`, `installed_model`, `session`, `turn`; exported schema; a migration test harness.
2. Domain ports from ARCHITECTURE.md section 3 and `ModelResidencyManager` with fake engines and unit tests for its rules.
3. `:engine:llm` implementing `LlmEngine` (and `EmbeddingEngine` later in M7).
4. Model management screen: catalog list, storage used and free, status, delete. Two ways to add a model, sharing the verify → move → smoke-test pipeline:
   - **Download:** `ModelDownloader` over the platform `DownloadManager`; confirmation sheet showing host, size and licence; progress, pause on lost connection, resume, cancel; Wi-Fi-only by default; mandatory checksum; https and host allow-list enforced, with unit tests for both.
   - **Import:** file picker, copy with progress, checksum when known.
5. Onboarding: welcome, what stays on the device, profile and goals, model import guide, ready state.
6. Home with quick-start entries (disabled with a reason when the needed model is missing), offline indicator, settings screen with the privacy section stubbed only where the feature does not exist yet — hide, do not fake (E13).
7. Session history list.

Acceptance
- [ ] Device check: fresh install → onboarding → download a chat model → smoke test passes → Home shows chat as available. Then turn on airplane mode: everything already installed keeps working.
- [ ] Device check: a download interrupted by airplane mode resumes when the connection returns; a cancelled download leaves no file.
- [ ] A download whose checksum does not match is deleted and reported; a URL that is not https or not on the allow-list is refused (unit tests).
- [ ] Importing a model from a local file works with no connection.
- [ ] Importing a corrupt or non-model file shows a clear error and leaves no partial file.
- [ ] Residency unit tests: conflicting lease unloads the other model; trim-memory unloads; 12 GB profile allows coexistence.
- [ ] Killing and reopening the app keeps profile, models and settings.

## M3 — Conversation

**Goal:** a useful offline chat coach. Covers F2, F3, D2, D3, D4, D18.

Tasks
1. `PromptBuilder` with the core system prompt, token budgeting and running summary; unit tests for budget and section order.
2. `SessionOrchestrator` for chat: persist turn, stream, cancel, finish.
3. Conversation screen: streaming text, stop button, retry, new chat, resume from history, generation settings (temperature, context length) in settings.
4. Source chip showing *Model knowledge* (retrieval arrives in M7).
5. Error states: no model, load failure, out of memory, generation cancelled.
6. Debug-build-only prompt viewer showing the exact assembled prompt for the last request (used by later acceptance checks).

Acceptance
- [ ] Device check, airplane mode: a twenty-turn conversation on a technical topic stays coherent; older turns are summarized, not dropped silently.
- [ ] Stop halts generation within one second and the partial reply is kept.
- [ ] Force-stop mid-reply, reopen: the conversation is intact up to the last shown token.
- [ ] Asking about a topic with an empty library gets a real answer (P1).

## M4 — Speaking practice and speech analytics

**Goal:** record, transcribe and measure. Covers F5, F6, D8–D11.

Tasks
1. `:engine:speech`: `AudioRecorder` on `AudioRecord`, WAV writer with AES-GCM encryption, `VadEngine`, `AsrEngine`.
2. Recording consent screen, permission flow, pause and resume, live level meter and timer.
3. Playback with seek.
4. `SpeechMetrics` in `:core:domain` exactly as defined in ARCHITECTURE.md section 8.1, with `Measured<T>` confidence and limitations. Unit tests on synthetic input for every metric: known word timings give known rates; known gaps give known pause statistics; filler, repetition and restart fixtures; YIN and RMS fixtures.
5. Filler lexicon settings (add, remove, reset).
6. Speech analytics screen: pace with windowed chart, pause timeline with likely type, fillers and repetitions highlighted in the transcript, pitch and loudness summaries, observations list, each metric showing its confidence and limitation on tap.
7. Speaking practice screen: pick an exercise prompt (the nine from F11.1 as a built-in list), countdown for timed ones, record, then analytics.
8. Recording storage screen: list, size, delete one, delete all; retention setting enforced at startup.
9. Tables: `recording`, `transcript_word`, `speech_report`, `speech_observation`.

Acceptance
- [ ] All metric unit tests pass on the JVM.
- [ ] Device check, airplane mode: a 60-second answer is transcribed and analysed; pace matches a hand count within 5 %; pause count matches a hand count within one.
- [ ] A recording with five deliberate "um"s and two word repetitions shows them (or shows the low-confidence state decided in M1).
- [ ] Under 20 seconds of speech shows metrics marked low confidence, not an error and not confident numbers.
- [ ] No sentence anywhere in the output refers to confidence as a feeling, nervousness or personality.
- [ ] Deleting a recording removes the file and its rows.

## M5 — Communication evaluation and built-in packs

**Goal:** structured, validated feedback on any answer. Covers F4, F9 (built-in), D12.

Tasks
1. Pack schema, validator and loader; built-in packs *Communication Mastery* and *Storytelling* with rubrics for the ten F4 dimensions and their exercises. Validator unit tests including rejection cases.
2. Evaluation schema, grammar generation, parser and `Validator` with the rules from ARCHITECTURE.md section 7. Unit tests: fabricated quote rejected, out-of-range band rejected, unknown dimension rejected, whole-answer rewrite rejected.
3. Communication evaluation call wired into speaking practice and into "evaluate this message" in chat. Streams progress; cancellable; retry once on validation failure.
4. Communication evaluation screen: strengths, problems with impact and suggestion, one improved example beside the original, the recommended exercise, band per dimension labelled as AI opinion with confidence, and "not assessable" where applicable.
5. `assessment` table with all E15 provenance fields.
6. Golden set: twenty hand-labelled answers (good, vague, rambling, grammatically weak, well-structured but wrong); a device test that runs them and records band agreement in PROGRESS.md.

Acceptance
- [ ] Validator tests pass.
- [ ] Device check: a rambling answer gets conciseness and structure problems with real quotes; a clear answer gets strengths and few problems.
- [ ] The improved example changes one passage and keeps the user's meaning.
- [x] Golden-set agreement is measured and written down, whatever the number is. Below 60 % within-one-band agreement triggers a prompt or model revision before M6. (Gate met 2026-11-21: 60.0% (12/20) on Gemma 4 E2B/LiteRT-LM after two prompt tightenings; see PROGRESS.md Known issues.)
- [ ] Speech metrics are visible before the LLM feedback finishes.

## M6 — Interviews

**Goal:** technical, behavioural and scenario interviews with follow-ups. Covers F7, D5–D7.

Tasks
1. Interview state machine in `:core:domain` with persistence after each transition; unit tests with a fake LLM for every transition, follow-up limits and resume.
2. Built-in packs *Technical Interview*, *System Design Interview*, *Senior Engineer Interview*, *Leadership Communication*, with topic lists from F7.1 and F7.2 and the nine F7.8 rubric dimensions.
3. Question generation with the avoid-list; `Decide` call; follow-up and challenge prompts.
4. Separate content and communication evaluation calls (ARCHITECTURE.md section 7).
5. Behavioural frameworks STAR, CAR, SOAR as rubric extensions.
6. Interview screen (one screen, three modes; three Home entry points): configure, question, answer by text or voice, progress, end early.
7. Interview report screen: per question, content bands and communication bands side by side, evidence, speech report link, summary built from stored assessments.
8. Optional question read-aloud through `TtsEngine`.
9. Golden set extension: ten technically wrong but fluent answers and ten correct but clumsy ones.

Acceptance
- [ ] State-machine tests pass.
- [ ] Device check, airplane mode: a five-question technical interview completes with at least one follow-up that refers to something the user actually said.
- [ ] A behavioural interview with STAR identifies a missing Result.
- [ ] Challenge mode produces a counter-question to a stated assumption.
- [ ] A fluent but wrong answer gets low correctness and adequate communication, measured on the golden set; the rate is recorded. (Measured 2026-11-21 on Gemma 4 E2B/LiteRT-LM: content 15.0% (3/20), communication 60.0% (12/20) within one band. Communication clears the 60% gate; content does not — a systematic halo effect where fluent-but-wrong answers score too high and correct-but-clumsy answers score too low on content. See PROGRESS.md Known issues for the full breakdown. Not yet met — needs a content-prompt fix.)
- [ ] Force-stop mid-interview, reopen: resumes at the same question.

## M7 — Knowledge library and pack management

**Goal:** import documents and ground answers in them. Covers F8, F9 (import, versions), D13, D14.

Tasks
1. Parsers for TXT, Markdown, JSON, EPUB, PDF with size and structure validation; unit tests with fixture files including malformed ones.
2. Chunker with tests for boundaries, overlap and attribution fields.
3. `EmbeddingEngine` implementation; resumable indexing job under a residency lease with progress notification.
4. FTS table, cosine scan, reciprocal rank fusion in `:core:domain`; unit tests with fixed vectors.
5. Retrieval wired into `PromptBuilder`; citation verification; source chips with tap-through to the passage.
6. Knowledge library screen: import, category, status, search, open, delete, re-index.
7. "From my library" option for interview questions.
8. Coaching packs screen: list, details, activate, import from file, version history, roll back.
9. Tune the similarity threshold on a small set of in-library and out-of-library questions.

Acceptance
- [ ] Device check: import one file of each format; each reaches *ready* or fails with a specific reason.
- [ ] A question answerable only from an imported document is answered with a citation that opens the right passage.
- [ ] A question unrelated to the library is answered from model knowledge with no citation.
- [ ] Deleting a document removes its chunks and it stops being cited.
- [ ] A pack file with an unknown field or instructions telling the model to ignore its rules is rejected or has no effect on the core prompt (test both).
- [ ] Rolling a pack back restores the previous rubric for new sessions.

## M8 — Personal memory, exercises and progress

**Goal:** the app learns the user and shows it. Covers F10, F11, F12, D15–D17.

Tasks
1. `LearningEngine` in `:core:domain`: observation intake, weighted levels, provisional rule, recurring-pattern rule, improvement and regression, baselines, Leitner cards, recommendation ranking. Unit tests for each rule, especially "one response changes nothing".
2. Tables `skill`, `skill_observation`, `memory_item`, `memory_evidence`, `exercise_attempt`, `review_card`.
3. `<user_profile>` section built from confirmed memory; interview topic and difficulty adaptation.
4. Personal profile screen: goals, skills with "based on N sessions", memory items with evidence, edit, reject, delete.
5. Exercise recommendations screen and Home "today's practice".
6. Progress dashboard: trends for pace, pauses, fillers (measured — plain line charts); communication and interview bands over time (AI opinion — visually distinct and labelled); recurring weaknesses; exercise completion; this period versus the previous one.
7. Assessment feedback: thumbs up or down on any assessment, stored as evidence quality.

Acceptance
- [ ] Rule unit tests pass.
- [ ] Device check: after one session, skills show as "not enough data"; after sessions on three days (use a debug clock), a weakness appears with its evidence and a matching exercise is recommended.
- [ ] Rejecting a memory item removes it from prompts (verify through the debug prompt viewer) and it does not reappear.
- [ ] Measured and AI-judged charts are visibly different and labelled.
- [ ] An interview after the weakness is established asks about that area.

## M9 — Hardening and Phase 1 validation

**Goal:** prove the Definition of Done. Covers N1–N5, D19, D20.

Tasks
1. Export all personal data to a ZIP; delete everything; both from settings.
2. Review every permission prompt and every error path.
3. Database migration test from the M2 schema to current.
4. Accessibility pass: content descriptions, touch targets, font scaling, contrast.
5. Performance and battery: twenty-minute voice interview; record battery drop, peak memory, temperature behaviour.
6. Network proof: after models are installed, reset the device's per-app data counter (or start a packet capture), run the full acceptance script, and confirm zero bytes. Separately, capture one model download and confirm the only hosts contacted are on the allow-list.
7. Offline acceptance script: perform D1–D20 in order in airplane mode on a fresh install, recording the result of each in PROGRESS.md.
8. docs/MODELS.md finalized with licences; README user guide complete.

Acceptance
- [ ] All twenty Definition-of-Done workflows pass on the device in airplane mode, each with a note of what was observed.
- [ ] Zero network bytes attributed to the app outside model downloads; downloads contact only allow-listed hosts.
- [ ] Export produces a readable archive; delete-everything leaves no user files.
- [ ] No screen in the app is a placeholder.

**Phase 1 is complete only when M9 passes.**

---

## M-TOOLCHAIN — Build toolchain upgrade for LiteRT-LM (done 2026-11-20)

**Goal:** unblock a faster on-device chat model (LiteRT-LM, CPU backend, measured ~5.2x faster than llama.cpp on the real evaluation call — see PROGRESS.md 2026-11-20) by raising the Gradle/AGP/Kotlin toolchain far enough that Hilt's annotation processor can read the metadata LiteRT-LM's Kotlin bindings require. **Done, per owner decision 2026-11-20** — see PROGRESS.md's "M-TOOLCHAIN completed" entry for the full step-by-step record. `LiteRtLmEngine` is now the live chat engine; llama.cpp remains only for the bge-small-en-v1.5 embedding model. Each task below was done as its own small, verified step, not batched.

Tasks
1. Gradle wrapper 8.14.7 → the minimum AGP 9.x actually being targeted requires (≥9.1.0 for AGP 9.0; higher for 9.1+/9.2+ — pick the Gradle floor and the AGP version together, not independently). Verify the project still configures and a no-op build succeeds before touching AGP.
2. AGP 8.13.2 → 9.0.x or newer. Check whether `compileSdk`/`targetSdk` (currently 35) need raising against that AGP version's own release notes at the time.
3. Remove the explicit `org.jetbrains.kotlin.android` plugin application (`alias(libs.plugins.kotlin.android)`) from the four Android modules (`app`, `core:data`, `engine:llm`, `engine:speech`) and migrate to AGP 9's built-in Kotlin, per Google's official migration guide at the time. `core:domain` (plain `kotlin.jvm`, not Android) is unaffected. Do not use the temporary `android.builtInKotlin=false` escape hatch as a long-term fix — Google's docs say it is removed before AGP 10.
4. Re-verify `compilerOptions`/`ksp` configuration under built-in Kotlin; run the full test suite before proceeding.
5. Kotlin 2.1.21 → 2.4.21 (or whatever current stable version satisfies LiteRT-LM's metadata requirement at the time — check, do not assume 2.4.21 is still current).
6. Room 2.6.1 → 2.8.5 (already proven in the 2026-11-20 spike to fix the pre-existing KSP2 DAO-processor bug cleanly); confirm `ksp.useKSP2=true` works end to end.
7. Hilt 2.58 → a version that both applies under the new AGP and reads Kotlin 2.4's metadata (confirm this is actually fixed now that AGP ≥9.0.0 is satisfied — it was the one open question in the 2026-11-20 scoping).
8. Add `com.google.ai.edge.litertlm:litertlm-android` to `engine:llm`; implement a `LiteRtLmEngine` behind the existing `LlmEngine` interface (CPU backend only — GPU silently drops the JSON-schema constraint, confirmed 2026-11-20, do not use it), replacing `LlamaLlmEngine`/`LlamaNativeEngine` and the llama.cpp native build entirely.
9. Update `assets/model_catalog.json` to the `.litertlm` bundle format and every device/JVM test fixture that references the old GGUF file/id, the same way the 2026-11-20 model swaps did.
10. Re-run the full device test suite (`DeviceLlmEngineTest`, `DeviceModelRepositoryTest`, `AppDatabaseTest`, the M2/M3 device suites, `DeviceEvaluationBenchmarkTest`, `DeviceInterviewGoldenSetTest`) and confirm chat-template handling, cancellation (<1s), and streaming still behave as the two llama.cpp engine bugs fixed on 2026-11-20 required.

Acceptance
- [x] `./gradlew build` passes with Gradle 9.1.0/AGP 9.0.1/Kotlin 2.4.21/Room 2.8.5/Hilt 2.60.1, no explicit `kotlin.android` plugin remaining on the four Android modules. Verified 2026-11-20.
- [x] `hiltJavaCompileDebug` (and the equivalent for every module) succeeds — the metadata-version error from 2026-11-20 does not reproduce. Verified 2026-11-20.
- [x] `LiteRtLmEngine` passes the real device test suite: `DeviceLlmEngineTest` (load/stream/cancel/unload), `core:data`'s 31 device tests, and all 13 `app` M2/M3 device tests (foundation, 20-turn conversation + summarization, mid-reply cancellation, visual) — the last of these required fixing a real production bug (`smokeTestModel`'s 512-token context couldn't allocate tensors on LiteRT-LM; raised to 2048). Verified 2026-11-20.
- [ ] A real golden-set evaluation call via `LiteRtLmEngine` completes correctly in well under llama.cpp's 12.7-minute baseline. **Partially verified**: the real 2-item acceptance test (`DeviceEvaluationBenchmarkTest#testAcceptance_RamblingAndClearAnswersOnDevice`) ran the actual pipeline and produced valid, schema-conforming, sensibly-scored output in line with the spike's ~2.4 min/item timing, but failed one content assertion (model left `problems` empty on the rambling item) — a model/prompt-reliability finding, not a timing or engine failure; see PROGRESS.md Known issues. The full 20-item `DeviceInterviewGoldenSetTest` rerun was **not** attempted (not required to unblock this milestone; remains part of the pre-existing M5 gate decision).

---

## M10 — Personalized home (complete, 2026-12-06; device checks done in M11 Task 11)

**Status:** written 2026-12-06 from the "Homepage Redesign — Product & Implementation Specification" and approved by the owner the same day, with the recommended answers to O1–O4 (see the end of this section). Task 1 (docs) is done; nothing in code is built. Starts after the Phase 1 sign-off checks pass and before P2.1.

**Goal:** Home answers "what should I practise today, why, and am I improving?" One recommended activity driven by the user's own track priorities, separate communication and interview progress with an honest combined view, and a way back into unfinished sessions. Everything stays offline, deterministic and inside the existing five modules.

**What already exists (reuse, do not rebuild):** `LearningEngine.rankExerciseRecommendations` (due review cards → weakest non-provisional skill → least recently practised), the provisional-skill rule, Leitner review cards, the Progress dashboard's split between measured and AI-judged results, the Today's Practice card, `InterviewEngine.resume`, `ModelResidencyManager.loadedModel`, and Home links to every feature.

**How the brief's suggested services map here** (no new modules, no service per box, AGENTS.md "Keep it simple"):

| Brief | Here |
|-------|------|
| RecommendationService | `domain.learning.ActivityRanker`, pure functions that replace `rankExerciseRecommendations` |
| ProgressAggregationService | `domain.learning.ProgressAggregator`, pure functions |
| LearningPreferenceService | `LearningPreferencesRepository` port in `:core:domain`, Room implementation in `:core:data` |
| SessionHistoryService | one new query on the existing `SessionRepository` |
| HomeDashboardService | `HomeViewModel` (already combines the flows into one `HomeUiState`) |
| The nine UI components | private composables in `feature.home` |

### Requirements (docs/SPEC.md section 9, summarized)

H1 Learning tracks: Communication and Interview, each with on/off, a share of a percentage priority split (decision 26), chosen objectives, and preferred session length. At least one track must be on. Changing them affects future recommendations only and never deletes history.
H2 Deterministic recommendation from: track preferences, due review cards, weak non-provisional skills, recent practice balance, unpractised activities, and the models installed. Every reason is built from stored data only (E6, decision 8).
H3 Each recommendation carries: activity id and type, track, target skill, reason, estimated minutes, score, required model role, required pack id (if any), and the time it was computed.
H4 Typed fallbacks: first-time user (starting assessment), returning user with no personal signal (general practice), missing model (names it and offers activities that can run), nothing eligible (empty state).
H5 Progress per track from non-provisional AI-judged skills; measured speech metrics are shown beside it as trends, never mixed into it (Hard Rule 5). Interview progress is broken down by mode (technical, behavioural, scenario).
H6 Combined progress = priority-weighted mean of the tracks that have enough data, with weights normalized over those tracks. It is marked provisional when any enabled track lacks data and hidden when none has data. A track without data is left out, never counted as zero. Practice completed is shown separately from measured skill.
H7 Continue learning: the most recent resumable session (an interview with an unanswered question, or a chat), opened in its own screen.
H8 Model status with three states: loaded and ready, installed but not loaded (normal; loads when needed), required model missing.
H9 Home order: header and status → today's practice → progress → continue learning → practice modes (grouped by track) → secondary resources. First-time users see track setup and a starting activity instead of empty progress.

### Tasks

1. **Docs first.** *(Done 2026-12-06.)* H1–H9 added to docs/SPEC.md section 9. ARCHITECTURE.md section 11 gained the activity-ranking and progress-aggregation rules, which apply from Task 4 and Task 5. Decisions 22–25 added to section 17.
2. **Track preferences (domain + storage).** *(Done 2026-12-06; device tests pending.)* `LearningTrack`, `LearningObjective` (the mockup's five objectives, each tied to one track), `TrackPreference` (enabled, weight percent, objectives, preferred minutes), `LearningPreferences` with its rules and split-preserving edits, and the `LearningPreferencesRepository` port. Room table `learning_track_preference`, migration 5 → 6, exported schema, migration test. Included in data export and delete-everything. Nothing saved reads as null (first-time user); the default is both tracks on at 50/50.
3. **Activity catalog.** *(Done 2026-12-06.)* `PracticeActivity` and `PracticeActivityCatalog` in `domain.practice`: 9 drills (track and objectives assigned per drill; minutes = speaking time rounded up + 4 for feedback; no model required), AI Conversation (10 min) and the three interview modes (15 min each), which need a chat model, with the fallback chat model accepted. `missingRoles`/`isAvailableWith` keep that rule in one place. The `no_fillers` drill no longer targets `fluency`, which is not a skill id anywhere.
3a. **Skill intake.** *(Approved and done 2026-12-06; device check pending.)* Built as `SkillIntake` in `domain.learning`, called by both evaluation use cases right after a successful save when the request has a session. Practice recordings now save a completed PRACTICE session (`PracticeSessions`). The evaluation screen finds the session from the chat turn or the practice recording. History opens each session type in its own screen (part of Task 6, pulled forward because practice sessions now appear there). Speech metrics were deliberately left out: they stay measured values in speech reports (Hard Rule 5). The original proposal follows. **Proposal:** Nothing in the app turns assessments into skill observations. `recordObservations`, `saveSkill` and `saveReviewCard` are called only by tests, and recurring-mistake detection is never run. In the real app, skills and review cards therefore stay empty. Tasks 4 and 5 rank and aggregate from skills, so without this they can only ever fall back. Proposed: one domain use case, called after every validated assessment is saved (communication and interview content) and after each speech report. It records one observation per scored dimension (evidence = the quoted evidence; nothing for "not assessable"), recomputes each touched skill with `LearningEngine.computeSkillStatus`, creates or updates review cards for weak non-provisional skills, and runs recurring-mistake detection. Unit tests for each step, plus a device check that a real practice session updates Progress.
4. **ActivityRanker.** *(Done 2026-12-06; not yet used by any screen, which is Task 9.)* Built in `domain.learning` with `RankingInput`, `RecommendationResult` (`Recommended` with an optional `blocked` activity and its missing roles, or `NothingEligible`), and typed `RecommendationReason`s, including `StartingPoint`. The reason is picked by precedence (ARCHITECTURE.md section 11). The original spec follows. Filter out disabled tracks and activities whose required model role is not installed. Score each remaining activity as a weighted sum of: review card due (and how overdue), weakness (5 − level, non-provisional skills only), track priority weight, a focus-skill match, a balance term (track and activity time since last practised), and an exploration term (never tried). Factor weights are named constants in one place. Ties break by activity id so the result is reproducible. Pick the top one; the reason comes from the factor that contributed most. Return a sealed result: `Recommended` or one of the H4 fallbacks. JVM tests: due review beats a weak skill; a disabled track is never chosen; a missing model is excluded and named in the fallback; a high-priority track wins when signals are equal; one response does not change the ranking (provisional skills ignored); the same inputs always give the same output.
5. **ProgressAggregator.** *(Done 2026-12-06; not yet used by any screen, which is Task 9.)* Built in `domain.learning`. It returns a `ProgressOverview` with a `TrackProgress` per track (level, established and provisional skill counts, sessions assessed, activities completed), `ModeProgress` per interview mode, and `CombinedProgress` (`Hidden`, or `Shown` with included tracks and a provisional flag). Interview-by-mode re-rates each skill from that mode's observations with the same provisional rule. Activities completed: drills from exercise attempts, conversations from chat sessions, interviews from non-cancelled interview sessions. The original spec follows. Track values (mean band of non-provisional skills in the track, 1–5), interview by mode (from assessments grouped by `Session.mode`), combined value per H6, provisional and hidden flags, plus activity counts kept separate. JVM tests: no data → hidden; one track with data → provisional and equal to that track; weights normalized; a disabled track is excluded; a track without data never contributes zero.
6. **Resumable session query.** *(Done 2026-12-06; device check pending.)* Built as a pure rule, `ResumableSessions.mostRecent` in `domain.session`, rather than a repository query; Home will call it in Task 9. It uses `InterviewEngine.isAwaitingAnswer`, which reads the saved interview phase, because interview sessions keep the ACTIVE status even after they finish. The interview route takes an optional `sessionId`, and `InterviewViewModel` resumes at the waiting question with the pack and settings restored. History sends an unfinished interview there and a finished one to its report. The original spec follows. `SessionRepository.getMostRecentResumable()` (an `ACTIVE` interview with a pending question, else the latest chat). Route an interview to the interview screen with `sessionId`; check `InterviewViewModel` can resume from an id and add that if it cannot. Tests for the query and the route choice. (The History routing fix was done in Task 3a. History currently sends interviews to their report; switch an unfinished one to the interview screen here.)
7. **Model status.** *(Done 2026-12-06; device check pending.)* `ModelAvailabilityRule` in `domain.model` returns `LOADED`, `INSTALLED_NOT_LOADED` or `MISSING`, with the checked and missing roles. An activity that needs no model checks the chat model. The chat-fallback rule (`ModelRole.isSatisfiedBy`) now lives there and is shared with `PracticeActivity`. The Home header shows the three states from string resources and never shows "ready" when the model is missing. Loaded state is a snapshot of `ModelResidencyManager.isLoaded`, which has no stream. Home checks the chat model until Task 9 passes the recommended activity's roles. The Home view-model test for each state moves to Task 9, which needs those fakes anyway; the rule itself is fully unit-tested. The original spec follows. Expose installed roles and the loaded model in `HomeUiState`; show the three H8 states, checked against the role the recommended activity needs, not only the chat model. ViewModel test for each state.
8. **Preferences UI.** *(Done 2026-12-06; device check pending.)* There is one stateless `LearningPrioritiesEditor` (`feature.goals`), with track cards, a 10–90% split slider shown only when both tracks are on, objectives for the enabled tracks, and session-length chips. Onboarding uses it as step 3 of 4 and saves the priorities when onboarding finishes. The `LearningPrioritiesScreen` (route `learning_priorities`) opens from a Profile card and closes on save. The mockup's objective "Speak with clarity and confidence" is worded "Speak with clarity" (Hard Rule 7). The original spec follows. An onboarding step after the profile (pick tracks and priority; both on by default, priorities not forced equal), and a "Learning priorities" card on the Profile screen that opens the same editor. Strings in resources.
9. **Home restructure.** *(Done 2026-12-06; device check pending.)* Split into four parts.
   - **9a.** `PracticeStatsCalculator`: day streak, estimated minutes, sessions this week (decision 29).
   - **9b.** `HomeViewModel` rebuilt on `ActivityRanker`, `ProgressAggregator`, `ResumableSessions`, `ModelAvailabilityRule` (checking the recommended activity's roles) and the stats. First-time means no priorities saved. Greeting by local time.
   - **9c.** `HomeScreen` layout: header with greeting and model status, a setup card for first-time users, today's practice with typed reasons worded from resources (AI ratings labelled), and progress rings filled from 1–5 bands with streak, time and week tiles.
   - **9d.** Continue learning; a bottom bar (Home, Practice, Progress, Library) with `navigateToTab`; a new `PracticeHubScreen` with the modes grouped by track and resources as compact rows. `Destinations.sessionRoute` and `activityRoute` are shared by History, Continue and Start.
   The Recommended drills list still uses the old drill ranking. The original spec follows. Lay Home out in the H9 order. Today's Practice shows track, focus skill, reason, minutes and a Start button that opens the activity directly. Two progress cards (each opens the Progress dashboard at its section) and the combined line with its provisional label. Continue learning (hidden when there is nothing to resume). Practice modes grouped Communication / Interview. Resources as compact secondary links. First-time state per H9. Recomputing the recommendation on every state change must not create sessions or activities. `HomeViewModelTest` covers first-time, returning, missing-model and no-data states.
10. **Validation.** `./gradlew build`, offline guard tests, and a device check in airplane mode.

### Acceptance

- [ ] Track preferences can be set in onboarding and changed later; history is untouched afterwards (migration test plus device check).
- [ ] The recommendation follows priorities, weaknesses and due reviews (ranker unit tests) and only offers activities whose models are installed.
- [ ] Start opens the recommended activity; Continue opens an unfinished interview at its pending question; History opens each session type in the right screen.
- [ ] Combined progress follows the documented formula; it is provisional when data is missing and hidden when there is none (aggregator unit tests).
- [ ] Device check, fresh install: a first-time user sees track setup and a starting activity, with no empty charts.
- [ ] Device check: with the chat model deleted, Home names the missing model and still offers speaking practice.
- [ ] Device check: every existing feature is reachable from Home.
- [ ] Offline guard tests pass; the device check above is done in airplane mode.

### Owner decisions (answered 2026-12-06)

| # | Question | Answer |
|---|----------|--------|
| O1 | Placement | After the Phase 1 sign-off checks pass, before P2.1. It builds only on M8 data and makes P2.4 easier to show. |
| O2 | Progress units | 1–5 bands with "based on N sessions", never percentages (A5, F12.3). Decision 23. |
| O3 | Starting assessment | Existing activities only, one at a time, labelled "Starting point": the `explain_60s` drill for Communication, a technical interview for Interview. The higher-priority enabled track goes first (Communication on a tie); the other track's starting point follows once the first is done. No new evaluation flow. Decision 24. |
| O4 | Ranking change | Replace the fixed three-tier order with weighted scoring that is still deterministic. Decision 22 (amends decision 8). |
| O5 | Mockups (2026-12-06) | Priority is a percentage split (decision 26). Progress keeps the mockup layout but shows 1–5 bands. **Bottom navigation bar: add it in M10** (Home / Practice / Progress / Library; decision 28). **Day streak and practice hours: add them**; hours are labelled as an estimate (decision 29). "Delivery & Confidence" becomes "Delivery" (Hard Rule 7). The mockup's model list (Qwen 3.5, GLM, Kimi) is catalog data and out of scope: no new model integrations (brief section 12). |

---

## M11 — Screen redesign from the owner's mockups (complete, 2026-12-06)

**Status:** drafted and approved 2026-12-06, with the recommended answers to R1–R6 (table at the end). **Started the same day at the owner's request, before M10's remaining device checks** (this overrides the order in R6 / decision 35). Task 1 (docs) is done. Tasks 2 and 3 are written; their build and tests are in progress.

**Goal:** bring the seven screens M10 did not cover into line with the owner's ten-screen mockup set (2026-12-06): Progress dashboard, Communication progress, Speaking practice, Session feedback, Recommended drills, Knowledge library and Model management. Home, Practice, Learning priorities and the bottom bar were done in M10. This is a presentation milestone: it reuses the M10 domain pieces (`ProgressAggregator`, `ActivityRanker`, `PracticeStatsCalculator`, `ModelAvailabilityRule`) and adds no model, network or evaluation feature.

**Rules that shape every screen here** (unchanged; they decide where the mockups are followed literally):
- AI ratings are 1–5 bands with "based on N sessions", never percentages (A5, F12.3, decision 23). Rings and bars keep the mockup's look but are filled from the band.
- Measured speech values (pace in words per minute, pauses, fillers) and AI ratings sit in visibly separate sections and are never averaged together (Hard Rule 5).
- A change is shown only when a rule finds one: no "+9%" made from two single answers (Hard Rule 6).
- Nothing about confidence or personality: "Confidence & Delivery" becomes "Delivery" (Hard Rule 7).
- No new models: the mockup's model list is illustrative; Model management shows the catalog (brief section 12).

### What each mockup asks for, and the gap

| Screen | Mockup | Today | Gap |
|--------|--------|-------|-----|
| Progress dashboard | Overview / Communication / Interview tabs. Overall ring with change vs last 7 days; sessions, practice time and day-streak tiles; per-track bars; "Recent improvement" list | One long list: measured trends, AI skill sections, recurring weaknesses, exercise counts, plus the M10 stat tiles | Tabs; overview layout; weekly change rule; recent-improvement list |
| Communication progress | Overview / Skills / Trends tabs; a bar per skill with its change | AI skill rows on the dashboard only | New screen: skills tab with measured and AI sections; trends tab with the existing charts |
| Speaking practice | Mode chip and "1 / 5" counter; large question card; waveform; timer "00:00 / 05:00"; round mic button between restart and notes buttons | Exercise card, level meter, wide Record button | Layout; counter depends on R4 |
| Session feedback | Overall ring; one-line verdict; tappable detailed rows with bars per dimension | Evaluation screen with dimension bands, strengths, problems, example, exercise | Layout; overall figure and verdict depend on R2, R3 |
| Recommended drills | All / Communication / Interview / Revision filters; rows with track, minutes, reason tag, play button | Old drill-only list (`rankExerciseRecommendations`) | Switch to `ActivityRanker.rank`; filters; reason tags |
| Knowledge library | Search; folders with document counts | Search and a flat document list | Folders depend on R5 |
| Model management | "System ready, N models installed" banner; rows with size, Active badge, overflow menu | Catalog and installed list with actions | Banner from `ModelAvailabilityRule`; row layout |

### Tasks

1. **Docs.** *(Done 2026-12-06.)* Screen requirements S1–S7 are in docs/SPEC.md section 10, and decisions 30–35 in ARCHITECTURE.md section 17.
2. **Shared components** *(written 2026-12-06 in `ui/components/RatingComponents.kt`; Home now uses the shared `BandRing`)* in `ui.components`: `BandRing` (moved from Home), `BandBar` (a labelled bar filled from a band, with "based on N sessions"), `MeasuredValueRow` (value with unit and its trend), and a segmented `TabRow` styled like the mockups. Compose previews for each.
3. **Change rule (domain).** *(Written 2026-12-06 as `ProgressChange` in `domain.learning`.)* It also requires new observations from at least two sessions within the 7 days; without that, one answer on an established skill could pass 0.3 band. The original spec follows. `ProgressAggregator` gains "level as of a date": skills recomputed from observations up to then, using the same provisional rule. Track and combined changes over 7 days are reported only when both ends have established skills and the difference reaches the threshold chosen in R1. "Recent improvement" lists skills whose `SkillTrend` is `IMPROVING`. JVM tests: no change shown from provisional data; a single answer never creates a change; the threshold is respected.
4. **Progress dashboard.** *(Written 2026-12-06; build and device check pending.)* `ProgressViewModel` adds the tab, `ProgressOverview`, `ProgressChanges`, recent improvements, and recurring weaknesses split by track. The dashboard now has three tabs.
   - **Overview:** the overall ring with its 7-day change or "No change to show yet", practice activity tiles, track bars, recent improvement, and exercise completion.
   - **Communication:** the measured speech metrics, then the AI-rated communication skills under their "AI model opinions" header, then communication weaknesses.
   - **Interview:** interview by mode, then the AI-rated interview skills with the same header, then interview weaknesses.
   Nothing was deleted. The original spec follows. Tabs: Overview (overall ring, change, stat tiles, track bars, recent improvement), Communication and Interview (opening the per-track screens). Existing measured trends and recurring weaknesses move under the track tabs, not deleted. ViewModel tests for empty, provisional and full states.
5. **Communication progress screen** *(Written 2026-12-06; build and device check pending.)* `TrackProgressScreen(track)` at route `track_progress/{track}`, opened from a button at the top of each dashboard track tab. It reuses `ProgressViewModel` (new `TrackTab` state) and the dashboard's chart pieces, now `internal`.
   - **Overview:** the track ring, its 7-day change, sessions assessed and practised, interview by mode (Interview only), and the track's recurring weaknesses.
   - **Skills:** for Communication only, a measured section (latest value with unit and period averages); then AI-rated skills as band bars with session counts and passing changes, under the "AI model opinions" header.
   - **Trends:** the existing charts.
   The original spec follows. (and the same pattern for Interview, by mode): Overview (track level, sessions, recurring weaknesses), Skills (measured section with units, then AI-rated section with bands), Trends (existing charts).
6. **Recommended drills.** *(Written 2026-12-06; build and device check pending.)* The list starts with exactly what Home recommends (`ActivityRanker.recommend`, including starting points), then the rest of `ActivityRanker.rank`. It has All, Communication, Interview and Revision filters (Revision = review due). Rows show an icon, title, track · minutes, a reason tag, the full reason (wording shared with Home via `feature/home/RecommendationText.kt`) and a play button. Activities needing a missing model stay listed but cannot start. `LearningEngine.rankExerciseRecommendations` and `ExerciseRecommendation` are removed. Its unit test is dropped as covered by `ActivityRankerTest`; the M8 device test now asks `ActivityRanker`. The original spec follows. Use `ActivityRanker.rank` so the list matches Home; filter chips; reason tags worded from `RecommendationReason`; a play button opens `Destinations.activityRoute`. Retire `LearningEngine.rankExerciseRecommendations` once nothing uses it, with its tests moved or removed and decision 22 noted.
7. **Session feedback.** *(Written 2026-12-06; build and device check pending.)* `FeedbackSummaries.of(report)` in `domain.evaluation` gives the mean of the scored bands (not-assessable ones excluded; rounded to one decimal), the top dimension (ties go to the first listed) and a verdict level (≥4 strong, ≥3 solid, ≥2 developing, else early). It returns null when nothing was scored, so no headline is shown. The screen opens with an "AI rating" ring and a fixed verdict sentence naming the top dimension. "Detailed feedback" follows, with an AI-opinion badge and one tappable band bar per dimension that shows its rationale and quoted evidence. Strengths, problems, the improved example, the exercise and the thumbs feedback stay below; the provenance card moves to the end. The original spec follows. Restyle the evaluation screen: headline per R2/R3, tappable dimension rows with `BandBar` that open the existing detail (evidence, problem, suggestion). Strengths, improved example and exercise stay below. "AI rating" label kept.
8. **Speaking practice.** *(Written 2026-12-06; build and device check pending.)* The exercise title is now a chip with "Change exercise" beside it. The prompt is a large centred question card with the description under it. The status pill, timer, target bar, waveform, level meter, playback and analyse flow are unchanged. Controls are three round buttons with short labels: Record again (reset), Record / Pause / Resume (large, centre) and Done (stop). The labels use the old string resources, so `DevicePracticeVisualTest` still finds them. The mockup's "notes" button has no existing feature, so that slot is Done. The "Target: N s" chip was removed because the timer already shows the target. Consent, permission and recording logic were not touched. The original spec follows. Restyle around the question card, waveform and round mic button; keep consent, permission, pause/resume and analysis flows unchanged. The counter per R4.
9. **Knowledge library.** *(Written 2026-12-06; build and device check pending.)* The opening view is one folder row per F8.14 category in fixed order, with its document count. An "Other" folder appears only when an older document's category is outside the list, so nothing is hidden. Case-insensitive matching, so "Technical Knowledge" files with "technical knowledge". Tapping a folder lists its documents with "All folders" and the system back gesture to return. Search covers every document wherever you are. Import, open, re-index and delete are unchanged. Logic is in `KnowledgeLibraryUiState` (`KnowledgeLibraryUiStateTest`). The original spec follows. Folders per R5 with counts; tapping a folder shows its documents; search across all.
10. **Model management.** *(Written 2026-12-06; build and device check pending.)* The screen opens with a status banner from `ModelAvailabilityRule`, which checks the chat model plus every installed role. It reads "System ready — N models installed…" (noting whether one is loaded now), or "No chat model installed" with what to do. Below are the installed models as compact rows: icon, name, size and runtime, role chip, a green "Active" badge when the residency manager has that model loaded (a snapshot), the incompatible warning, and Delete in an overflow menu. Storage, the download catalog and import follow. `ModelManagerViewModelTest` +3. The original spec follows. Banner from `ModelAvailabilityRule` over all installed roles; rows with size and an Active badge for the model the residency manager has loaded; existing actions in an overflow menu.
11. **Validation.** `./gradlew build`, offline guard, ViewModel tests per screen; device walkthrough in airplane mode in portrait and landscape, light and dark.

### Acceptance

- [ ] Each of the seven screens matches its mockup's structure, with the deviations listed under "Rules" and the R answers, checked side by side on the device.
- [ ] No percentage is shown for an AI rating anywhere in the app (grep for `%` in progress and feedback strings, plus a device check).
- [ ] Measured and AI-rated values never share a bar, ring or average (code review plus `ProgressAggregatorTest`).
- [ ] No change indicator comes from provisional data (unit tests).
- [ ] Recommended drills and Home show the same top activity for the same data (ViewModel test).
- [ ] All existing features still reachable; consent, permission and recording flows unchanged (device check).

### Owner decisions (answered 2026-12-06)

| # | Question | Answer |
|---|----------|--------|
| R1 | Change indicators | A 7-day change in band units ("+0.4 vs last 7 days"), shown only when both ends have established skills and the change is at least 0.3 band. Decision 30. |
| R2 | Session feedback headline | One "AI rating x.x / 5" ring: the mean of that assessment's scored bands. Decision 31. |
| R3 | Verdict line | Fixed sentences from string resources, chosen by the mean band and the top-rated dimension. No model-written text. Decision 32. |
| R4 | Speaking practice counter | No "1 / 5" counter; one prompt per drill. Prompt sets are a later, separate decision. Decision 33. |
| R5 | Library folders | Folders are the existing document categories (F8.14); no schema change. Decision 34. |
| R6 | Placement | After M10's pending device checks, before P2.1. Decision 35. |
| R7 | Practice tab (added 2026-12-06) | Practice only: five modes, then "Your practice" with Recommended drills and Session history. Decision 36. |

---

## Phase 2 (after Phase 1 is complete; plan each in detail when started)

| Milestone | Scope | Depends on |
|-----------|-------|-----------|
| P2.1 Delivery replay | Synchronized waveform, transcript, pause and filler markers (G2). **Planned in detail below; started 2026-12-06.** | M4 data |
| P2.2 Advanced speech | Better alignment, pause and hesitation classification, prosody, breath groups, pronunciation (G2). **Planned in detail below; approved 2026-12-06.** | P2.1, M1 findings |
| P2.3 Live coach | Real-time pace, pause and hesitation nudges from the VAD stream, rate-limited, configurable (G3). **Planned in detail below; approved 2026-12-08.** | M4 |
| P2.4 Adaptive learning | Context-specific weaknesses, regression, exercise effectiveness, learning plan (G1). **Planned in detail below; approved 2026-12-08.** | M8 history |
| P2.5 Interview simulation | Multi-stage loops, personas, follow-up trees, whiteboard and coding discussion, deep-dives (G4), coaching styles (G7) | M6 |
| P2.6 Knowledge intelligence | Pack export, bundles, relations, conflict detection, quality assessment (G5). **Planned in detail below; approved 2026-12-08.** | M7 |
| P2.7 Model personalization | Curation UI, export for external training, adapter load, evaluation, rollback (G6) | M5–M8 data; explicit owner go-ahead |

## P2.1 — Delivery replay (started 2026-12-06)

**Status:** planned 2026-12-06 when the owner asked to start Phase 2 straight after the M11 device fixes. **Tasks 1–6 done in code 2026-12-06; Task 7 device checks deferred by the owner.** The decisions below were confirmed by the owner on 2026-12-06. Device checks are deferred at the owner's request and listed under Acceptance.

**Goal (G2, replay part only):** after a recording, the user can play it back and see, in sync, a waveform, the transcript with the current word highlighted, pause markers, and filler highlights, and can tap a word or a marker to jump there. The rest of G2 (better alignment, prosody, pronunciation) is P2.2.

### What M4 gives us, and the gap (found 2026-12-06 reading code and the M11 device run)

- `transcript_word` stores words with `startMs`/`endMs`, and the speech report stores pauses and fillers with times. Replay can be built on these.
- **Gap 1, long recordings lose words.** `PracticeViewModel` sends the whole recording to Whisper in one `transcribe(pcm)` call. Whisper's encoder covers 30 s of audio, so a longer answer is likely cut: the owner's 36 s answer ended mid-sentence ("…but how"). To confirm on device with a 60 s answer.
- **Gap 2, word times are estimates.** sherpa-onnx returns no timestamps for Whisper, so `SherpaAsrEngine` spreads words evenly over the audio it was given. Over one 36 s call this flattened pace (10 s windows all 120 wpm, CV 0.00). Transcribing per speech region bounds each estimate to that region.

### Tasks

1. **Docs.** SPEC section 11 (DR1–DR6 below), ARCHITECTURE section on replay data and timing honesty, decisions 38–41.
2. **Transcribe per speech region.** A pure `AsrChunkPlanner` in `domain.speech` groups VAD speech segments into chunks of at most 28 s (splitting a longer segment), with JVM tests. `PracticeViewModel` transcribes each chunk with its `offsetMs` and joins the words. Fixes Gap 1 and bounds Gap 2.
3. **Timing source.** `AsrWord` timing is labelled `MODEL` or `ESTIMATED` (from engine capabilities), stored with the recording; no schema change if the capability already says it, otherwise a migration with exported schema.
4. **Waveform envelope.** A pure `WaveformEnvelope` (peak per bucket, about 100 buckets per minute, normalised 0–1) computed from the decrypted audio when replay opens; nothing new stored. JVM tests.
5. **Delivery timeline.** A pure `DeliveryTimeline` builds words, pause bands and filler marks on one time axis and answers "which word is active at t" and "where does item i start", with JVM tests.
6. **Replay screen.** `feature.replay`: waveform with pause bands and filler ticks, a playhead, the transcript with the active word highlighted and fillers marked, tap to seek, play/pause. Uses the existing encrypted playback. Opened from Speech Analytics ("Replay delivery"), which History's practice rows already open.
7. **Validation.** JVM tests and `./gradlew build`; device checks listed below.

### Requirements (docs/SPEC.md section 11)

- **DR1** Replay plays the recording with a playhead on a waveform.
- **DR2** The transcript highlights the word being spoken; tapping a word seeks there.
- **DR3** Pauses show as bands on the waveform and fillers as marks, and tapping one seeks there.
- **DR4** When word times are estimated, the screen says so ("Word timing is approximate"); it never presents estimates as measured (Hard Rule 3 spirit, Hard Rule 5).
- **DR5** With the audio deleted by the retention policy, replay shows transcript and markers without playback, and says why.
- **DR6** All of it works offline; nothing new leaves the device.

### Acceptance

- JVM tests for `AsrChunkPlanner`, `WaveformEnvelope` and `DeliveryTimeline`; `./gradlew build` passes; offline guard tests pass.
- **Pending device verification (owner, later):** a 60 s answer is transcribed to the end; replay highlights words in step with the audio within about one second; tapping a pause or filler seeks there; the approximate-timing note shows with Whisper; replay of a recording whose audio was deleted.

### Owner decisions (confirmed 2026-12-06)

| # | Question | Recommendation |
|---|----------|----------------|
| P1 | Chunk length for Whisper | At most 28 s per call, split on VAD speech regions. Decision 38. |
| P2 | Store the waveform? | No: compute it from the audio when replay opens. Decision 39. |
| P3 | Estimated word timing | Show replay anyway, labelled "approximate". Better alignment is P2.2. Decision 40. |
| P4 | Where replay opens | From Speech Analytics, which History's practice rows open. Decision 41. |

## P2.2 — Advanced speech (approved 2026-12-06)

**Status:** drafted 2026-12-06 at the owner's request ("Start P2.2 planning"). The owner accepted the recommended Q1–Q5 the same day (decisions 42–46). Task 1 (docs) done; nothing in code is built.

**Goal (rest of G2):** real word timing instead of estimates, filler and hesitation detection that works with Whisper, breath groups, and more detailed pitch and intonation. Everything is a measurement with its confidence, described rather than scored (F6.9, F6.10, Hard Rule 5).

### Where we start (found 2026-12-06)

- **Word timing is estimated.** With Whisper, sherpa-onnx returns no token timestamps in our build, so words are spread evenly over each chunk (P2.1, decision 40). It is not confirmed whether a newer sherpa-onnx can give Whisper timestamps; Task 2 checks.
- **Fillers are missed.** M1 measured Whisper at 0 % filler recall (0/10 "um", 0/10 "uh"). Risk R1's fallback, an acoustic filled-pause detector, was never built; Phase 1 shipped the "may be underestimated" low-confidence label instead. The owner's 36 s device answer showed 0 fillers.
- **The alternative recogniser exists.** M1 benchmarked the streaming Zipformer (71 MB, int8): exact token timestamps, all phrasal fillers ("you know" 5/5) and 5 of 20 "um"/"uh", but 25 % word error on interview speech against Whisper's 5.7 %. It is better at *when* and *what was hesitated*, worse at *which words*.
- **Prosody today:** median pitch, spread in semitones, loudness, rhythm, and one intonation label per sentence (ARCHITECTURE.md 8.1).

### Tasks

1. **Docs.** SPEC section 12 (AS1–AS8 below), ARCHITECTURE section 8.3, decisions 42–46. **Done 2026-12-06.** (The MODELS.md entry moves to Task 3, where licence and hashes are verified.)
2. **Timestamp check (desk, then device).** Read the sherpa-onnx source and changelog for the version in the catalog: can Whisper return token timestamps? If yes, Task 4 shrinks to using them. Record the answer in MODELS.md. **Desk check done 2026-12-06** (MODELS.md "Word timing"): Whisper token timestamps need a specially exported model we would have to host; the vendored library also has a **forced aligner** (word and phone times for a known transcript, MFA English model, CC BY 4.0). Owner chose the forced aligner (Q1b, decision 47); device timing still to run.
3. **Aligner model in the catalog and MODELS.md.** The sherpa-onnx forced-alignment model `english-mfa-v3.1.0` (decision 47) as an optional download with a new role `ASR_ALIGNER` (model is data, Hard Rule 10); size, SHA-256 and licence verified from the release; CC BY 4.0 attribution shown in Model management, labelled "Speech timing (optional)". Residency: loaded after Whisper unloads, never both at once. **Done in code 2026-12-06** (archive install per decision 48; the model is not yet used by any engine, which is Task 4).
4. **Forced alignment.** An engine adapter runs `ForcedAligner` on each P2.1 chunk with Whisper's text and returns the word and phone tiers. A pure `TranscriptAligner` in `domain.speech` maps the word tier back onto Whisper's words (punctuation and case differ; out-of-dictionary words come back as spoken noise): matched words take the aligner's times (`MODEL`), unmatched ones are interpolated between neighbours (`ESTIMATED`). Phone times are kept with the words for later use. JVM tests on scripted cases. Without the aligner installed, P2.1 behaviour stays. **Done in code 2026-12-06** with one change: phone times are returned by the engine but **not stored**, since phoneme analysis is out of P2.2 (decision 44) and storing them needs a schema change with no reader; per-word timing source is summarised as `SpeechReport.alignedWordShare` instead of a per-word column.
5. **Acoustic filled-pause detector (R1 fallback).** A pure detector: voiced stretches of at least 250 ms, flat pitch and steady energy, not covered by a word. Reported as "possible filler (from the sound)" with low confidence, never merged into the word count. Works with Whisper alone. JVM tests on synthetic audio. **Done in code 2026-12-06:** `FilledPauseDetector` (runs of voiced 10 ms frames within ±1 semitone and ±4 dB, 250 ms–2 s, inside VAD speech; dropped when overlapping a text filler, or when measured word times put a word over most of it); stored as `SpeechReport.possibleFillers`; shown in the UI in Task 9.
6. **Breath groups.** Speech runs between pauses: words, seconds and rate per group; very long runs noted as information. Pure, tested. **Done in code 2026-12-06:** `BreathGroups` (250 ms pause rule, words by midpoint or nearest group, text fillers excluded, groups of 10 s or more marked long; confidence medium with measured word times, low otherwise); `SpeechReport.breathGroups`.
7. **Pitch and intonation detail.** Per sentence: pitch range in semitones and the final contour; stretches of at least 5 s with under 2 semitones of movement noted as "flat pitch" (described, not judged). Pure, tested on synthetic tones. **Done in code 2026-12-06:** `PitchDetail` (10th–90th percentile range per sentence with at least 200 ms voiced, final contour from the existing intonation label; flat stretches built from 1 s blocks, a single quiet block bridged); `SpeechReport.pitchDetail`.
8. **Pause and hesitation classification v2.** Uses real timings, fillers from both sources and breath groups. Confidence may reach high only when word times are `MODEL` (F6.3 kept the cap at medium because times were estimates). **Done in code 2026-12-06:** possible fillers from the sound now count toward *hesitation*; confidence is high with measured word times and punctuation, otherwise medium with a note. Breath groups are **not** used: no rule tying them to pause labels could be justified without real data.
9. **Report and UI.** `metricsVersion` 2 for new recordings (old ones keep their report). Speech Analytics gains breath-group and pitch-detail cards; replay shows detected fillers by source and real-versus-approximate timing per word. **Done in code 2026-12-06:** `METRICS_VERSION` 2; `feature.analytics.DeliveryDetailCards` (word-timing note, "likely filled pauses heard in the sound" line, Breath Groups and Pitch Detail cards with confidence badges, shown only for version 2 reports); replay draws sound fillers as a teal band with a legend and its timing note follows the aligned share (no note at 100 %, "measured for N %" otherwise, "approximate" without the model). Timing is summarised per recording, not per word (Task 4).
10. **Validation.** JVM tests and `./gradlew build`; device checks listed below.

### Requirements (docs/SPEC.md section 12)

- **AS1** With the aligner installed, word times come from forced alignment of the transcript; words it cannot place are interpolated and labelled approximate.
- **AS2** *Dropped by decision 47:* the forced aligner does not hear words missing from the transcript, so fillers Whisper drops come only from the acoustic detector (AS3).
- **AS3** Without the aligner, likely filled pauses are found from the audio and shown as "possible" with low confidence; they never change the word count.
- **AS4** Breath groups: words, length and rate of each run of speech between pauses.
- **AS5** Per-sentence pitch range and intonation, and long flat-pitch stretches, are described in measured units; nothing about the speaker's state is inferred (F6.9, Hard Rule 7).
- **AS6** Pause classification uses the better timings; its confidence follows the timing source.
- **AS7** New metrics are stored under `metricsVersion` 2; older reports still open unchanged.
- **AS8** All of it runs offline. The aligner is downloaded only when the user taps Download (Hard Rule 1).

### Acceptance

- JVM tests for `TranscriptAligner`, the filled-pause detector, breath groups and pitch detail; `./gradlew build` passes; offline guard tests pass.
- **Device checks (owner, when ready):** on a 60 s answer with five deliberate "um"s, report filler recall with and without the aligner; word timing in replay within about 0.3 s with the aligner; analysis time with the aligner on the Motorola stays under 1.5× the time without it.

### Owner decisions (accepted 2026-12-06)

| # | Question | Recommendation |
|---|----------|----------------|
| Q1 | How to get real word timing | Two passes: keep Whisper for the text, add the Zipformer (71 MB, optional download) for timing and fillers, and align them. Alternatives: keep estimates (no gain), or switch the main recogniser to Zipformer (4× the word errors on interview speech). |
| Q2 | Fillers without the aligner | Build the acoustic filled-pause detector from risk R1, shown as "possible" with low confidence. |
| Q3 | Pronunciation and phoneme analysis | **Not in P2.2.** It needs a phoneme model of about 360 MB, and its scores can penalise accents rather than clarity. Propose a separate spike (P2.2b) only with the owner's go-ahead, deciding size, licence, fairness and what is shown. |
| Q4 | How the new measurements are used | Described and compared with the user's own baseline only, like Phase 1 metrics (F6.10); they feed observations, never skill bands. |
| Q5 | Older recordings | Not re-analysed; they keep their version 1 report. A "re-analyse" action can come later if wanted. |
| Q1b | **Accepted by the owner 2026-12-06 (decision 47, supersedes 42):** replace Q1's Zipformer pass with the sherpa-onnx forced aligner on Whisper's text | Forced alignment is made for a known transcript, returns word and phone times, needs no matching of two transcripts, and the library already contains it. Costs: about 48 MB optional download (to verify), CC BY 4.0 attribution shown in Model management. Tasks 3–4 change accordingly: role `ASR_ALIGNER` becomes the forced-alignment model, and `TranscriptAligner` maps the aligner's word tier onto Whisper's words. AS2 (fillers from the second recogniser) is dropped; fillers rely on the acoustic detector (Q2). |
| Q6 | **Accepted 2026-12-06: (a), decision 48.** How the app gets the aligner files. The release has only a 47.6 MB `.tar.bz2`; the catalog installs per-file links only, and Android cannot decode bzip2 by itself. | **Recommended: (a)** teach `ModelDownloader` to install an archive: download it, check its SHA-256, extract only the listed files with path checks, check each file's SHA-256. Needs Apache Commons Compress for bzip2 (pure Java, Apache-2.0; its dependencies commons-io, commons-codec and commons-lang3 have no network code; to be checked at the exact version). **(b)** The owner hosts the seven files somewhere with direct links (e.g. their own Hugging Face repo, keeping the CC BY 4.0 credit); no code change, but an outside account to maintain. |

Context-aware delivery assessment and speaking-style comparison (also G2) are left for after P2.2: they need the G7 coaching styles to say what style is wanted.

## P2.3 — Live coach (approved 2026-12-08)

**Status:** drafted 2026-12-08 when the owner asked to continue implementation and leave the P2.2 voice checks for the end. The owner accepted L1–L6 on 2026-12-08 (decisions 49–54). **Tasks 1–8 done in code 2026-12-08**, JVM-tested; device checks deferred to the end with P2.2's (owner, 2026-12-08).

**Goal (G3, SPEC section 7):** while the user records a speaking drill, the app notices a long silence, a long run without a pause, a likely filled pause or speaking much faster than usual, and shows a brief, discreet nudge. It never interrupts constantly, can be turned down or off, and the full analysis afterwards is unchanged.

### Where we start (found 2026-12-08 reading code)

- Speech detection (Silero VAD) runs only **after** recording, over the whole file (`PracticeViewModel`, analysis step). During recording the screen gets level and timer only.
- `SherpaVadEngine.segments` takes a `Flow<AudioFrame>`, so it can run on the live frames, but it emits a segment only once it closes. "Silence so far" and "speaking so far" come from the gap since the last segment and from the open one.
- There is no live word count: Whisper runs on 28 s chunks after recording, too slow to run alongside. Live pace needs a proxy (decision L1).
- `FilledPauseDetector` (P2.2) is a pure function over pitch and energy frames, so it can run on a sliding window of recent audio.
- `SpeechBaseline` gives the user's own medians after 5 analysed sessions (F6.10); `articulationWpm` exists.
- Interviews take typed answers only (voice is P2.5), so live coaching applies to Speaking practice only.

### Tasks

1. **Docs.** SPEC section 13 (LC1–LC8), ARCHITECTURE section 8.4 and decisions for L1–L6. **Done 2026-12-08** (decisions 49–54).
2. **Live speech state (domain, pure).** **Done 2026-12-08:** `LiveFrameAnalyzer` (the offline 40 ms/10 ms frames, rebuilt across recorder chunks), `LiveSpeechTracker`, `LiveCoachSession`; the VAD port gained `activity()` (per-chunk "speaking now" from Silero's `isSpeechDetected`), since closed segments arrive too late. Planned: `LiveSpeechTracker` folds frames and closed VAD segments into a state: current silence length, current speaking run length, speaking time in the last 30 s. JVM tests with scripted frames and segments.
3. **Live pace proxy (domain, pure).** **Done 2026-12-08**, with `SpeechReport.syllableRateP90` per recording and `personalThreshold` (median of the last 20, once 5 exist). `SyllableRateEstimator`: syllable nuclei from energy-envelope peaks in voiced frames, counted over a sliding 10 s window. It is compared only with the same estimate from the user's own past recordings, never with a universal rate (F6.10, decision L1). JVM tests on synthetic pulsed tones.
4. **Coach rules and rate limit (domain, pure).** **Done 2026-12-08.** `LiveCoachPolicy` turns tracker state into at most one nudge type at a time: long silence, long run without a pause, possible filled pause, faster than usual. Rules: thresholds from the user's baseline when one exists, otherwise only the absolute-time rules; a minimum gap between nudges; a per-recording cap; no nudge in the first 10 s; the same type not repeated within 60 s. Settings: off, gentle (default) and active (decision L4). JVM tests for every rule, including that a long recording can never exceed the cap.
5. **Live pipeline in Practice.** **Done 2026-12-08.** During recording, frames also feed the VAD engine and the tracker on the speech dispatcher. This needs the VAD model loaded during recording (it is light, so residency allows it). Without a VAD model there is no live coach, with a plain note. Tests in `PracticeViewModelTest` with fakes.
6. **Nudge UI.** **Done 2026-12-08** (`LiveNudgeArea`; vibration through Compose haptic feedback, so no VIBRATE permission). A small chip above the record button for 3 s with an icon and a short text ("Long pause — take your time or continue", "Faster than your usual pace"), labelled as a measurement, not an AI opinion. Optional vibration (decision L3). Nothing is played as sound, since it would be recorded. Strings in resources; accessible content descriptions.
7. **Settings and storage.** **Done 2026-12-08** (Settings, Speech section; reset by delete-everything). Live coach level and vibration in `SpeechSettingsRepository` (DataStore). Nudges shown are stored with the recording in its report JSON (`SpeechReport.liveNudges`, no schema change), so replay can mark them (decision L5).
8. **Replay markers.** **Done 2026-12-08** (purple triangles on the waveform, with a legend entry). Replay shows a small marker where each nudge appeared.
9. **Validation.** JVM tests and `./gradlew build`; offline guard. Device checks are listed under Acceptance; at the owner's request (2026-12-08) they run with the P2.2 checks at the end.

### Requirements (docs/SPEC.md section 13)

- **LC1** Nudges appear only while recording a speaking drill, and only from measured signals. No LLM is involved (Hard Rule 4).
- **LC2** Four nudge types: long silence, long run without a pause, possible filled pause, faster than usual.
- **LC3** Rate-limited: a minimum gap, a per-recording cap, none in the first 10 s, and no repeats of one type within 60 s. Never constant interruption.
- **LC4** "Faster than usual" uses the user's own baseline only, and is off until one exists (F6.10).
- **LC5** The level is configurable (off, gentle, active). Vibration is separate and off by default.
- **LC6** Nudges are visual (and optionally haptic), never audible.
- **LC7** The full analysis after recording is unchanged. Nudges shown are kept with the recording and marked in replay.
- **LC8** All of it runs offline on the light VAD model. Nothing about the speaker's state is inferred (Hard Rule 7).

### Acceptance

- JVM tests for the tracker, the syllable-rate estimator and every coach rule and limit; `./gradlew build` passes; offline guard passes.
- **Device checks (deferred to the end with P2.2's):** a scripted 90 s answer with one 5 s silence, one 25 s run without a pause and two drawn-out "um"s; each nudge appears within 2 s of its cause, at most the cap appears, and recording audio contains no nudge sound. CPU use while recording stays low enough that the level meter does not stutter on the Motorola.

### Owner decisions (accepted 2026-12-08)

| # | Question | Recommendation |
|---|----------|----------------|
| L1 | How to sense speed live without a live word count | **Syllable-rate proxy** from the audio, compared only with the user's own past recordings, and off until 5 analysed recordings exist. Alternatives: no speed nudge (pauses and fillers only), or a live streaming recogniser (a new model download of about 70 MB, more CPU while recording). |
| L2 | Default thresholds | Long silence 4 s; long run without a pause 20 s; possible filled pause as P2.2 detects it; faster than usual when the 10 s rate is above the user's 90th percentile for 10 s. First guesses, tuned at the device check. |
| L3 | How nudges are shown | A visual chip for 3 s, plus optional vibration, off by default. Never sound. |
| L4 | How often | Gentle (default): at most one nudge every 30 s and 4 per recording. Active: every 15 s, 8 per recording. Off. |
| L5 | Keep nudges after recording | Yes, in the report JSON, marked in replay, so the user can see what triggered them. |
| L6 | Where it applies | Speaking practice only, for now. Voice interviews (P2.5) can reuse it later. |

## P2.4 — Adaptive learning (approved 2026-12-08)

**Status:** drafted 2026-12-08 at the owner's request after P2.3; the owner accepted A1–A7 the same day (decisions 55–61). Tasks 1–10 done in code and JVM-tested; device checks deferred to the end.

**Goal (G1, SPEC section 7):** the app learns from the user's history where they are weak (overall and in particular situations), notices when something slips, knows which interview topics need work and at what interview difficulty their answers hold up, shows whether a drill seems to help, and turns this into a short weekly plan. All of it is computed by code from stored assessments and measurements. No LLM, nothing about the user's psychology (Hard Rule 7), and no single response moves anything (Hard Rule 6).

### Where we start (found 2026-12-08 reading code)

- **Persistent weaknesses** exist: established skills below 3 open review cards, and recurring mistakes (the same problem in 3 of the last 8 sessions) become memory items (M8, M10 Task 3a).
- **Regression is computed but not used:** `computeSkillStatus` sets `Skill.trend` (mean of the last 3 observations against the 3 before, ±1 band), and the Profile and Progress screens show it. Nothing alerts the user, and the ranking ignores it. Speech metrics are not skills, so they have no regression check.
- **Context:** `SkillObservation` stores no context, contrary to ARCHITECTURE section 16 ("already stores context"). Context can be derived without a schema change: observation → `sessionId` → `Session.type` and `Session.mode` (drill id, chat, interview mode), plus `packId`.
- **Topic knowledge:** category `TOPIC_KNOWLEDGE` exists but is never written. Interviews have a topic (`InterviewState.topic`, free text).
- **Difficulty:** `InterviewState.difficulty` holds only the current level; per-question difficulty is not recorded (`InterviewQuestionRecord` has none). Past interviews cannot be split by difficulty.
- **Exercise effectiveness:** `ExerciseAttempt` is recorded for every drill (`score` always null). Activities declare `targetSkills`, so target-skill observations before and after a drill's attempts can be compared.
- **Plan:** Home shows one "today's practice" pick from `ActivityRanker`. There is no multi-day plan.

### Tasks

1. **Docs.** SPEC section 14 (AL1–AL9), ARCHITECTURE section 11 additions and decisions for A1–A7; correct the section 16 note about context. **Done 2026-12-08** (decisions 55–61).
2. **Observation context (domain, pure).** `ObservationContext` (session type, activity or interview mode, difficulty when known) resolved from sessions; `LearningRepository` gets the sessions for a set of observations in one query. No schema change. JVM tests. **Done 2026-12-08.** Sessions come from the existing `SessionRepository.getAllSessions()`; no new repository query was needed.
3. **Context-specific weaknesses.** `ContextWeaknesses`: a skill counts as weak in a context when that context has at least 3 observations from at least 2 sessions and its mean is at least 1 band below the same skill's mean elsewhere, and at most 3.0 (decision A2). JVM tests, including that one bad session never qualifies. **Done 2026-12-08.**
4. **Regression watch.** `RegressionWatch`: established skills with trend `REGRESSING`, and speech metrics whose last 3 recordings' median is beyond the user's baseline interquartile range in the worse direction (F6.10, needs an established baseline). Measured and AI-judged results stay in separate lists (Hard Rule 5). JVM tests. **Done 2026-12-08.**
5. **Topic knowledge.** `SkillIntake` writes one `TOPIC_KNOWLEDGE` observation per interview answer: skill `topic:<normalised topic>`, score the mean of that answer's content-dimension bands. Same provisional rule as other skills. A one-time back-fill from stored interview assessments (decision A3). JVM tests for normalisation, intake and back-fill. **Done 2026-12-08.** The back-fill runs when Progress opens and skips existing observations.
6. **Difficulty range.** `InterviewQuestionRecord.difficulty` recorded from now on (stored in the existing state JSON); `DifficultyRange`: the highest difficulty at which the user's content bands average 3 or more over at least 3 answers from at least 2 interviews. Older interviews excluded (decision A4). JVM tests. **Done 2026-12-08.**
7. **Exercise effectiveness.** `ExerciseEffect`: for each drill with at least 3 attempts, the mean of its target skills' observations in the 14 days before the first attempt against those after, with at least 3 observations on each side. Shown as "your clarity averaged 2.6 before and 3.3 since", labelled as an association, not proof. Not used in ranking (decision A5). JVM tests. **Done 2026-12-08.**
8. **Ranking.** `ActivityRanker` gains two factors and reasons: a regressing skill scores like a due review ("slipped recently"); a context weakness adds the weakness weight to activities in that context. Interview topic suggestions put weak topics first (decision A6). Existing ranking tests keep passing; new tests for both factors. **Done 2026-12-08.**
9. **Learning plan.** `LearningPlanner`: a 7-day plan from today. Each day gets activities filling the user's preferred minutes, chosen by `ActivityRanker` with the plan's own earlier picks counted as practised, so days vary and both tracks get their share. Recomputed each day from history, not stored; a day's item counts as done when matching practice exists that day (decision A7). JVM tests: the time budget, the track split over the week, determinism, and done marking. **Done 2026-12-08.**
10. **UI.** A "Your plan" screen opened from Home and Progress. A Progress "Insights" section with weak spots by situation, recent slips, topics to work on, the difficulty range and drill effects. Each item is labelled measured or AI opinion and says "based on N sessions". Strings in resources. ViewModel tests. **Done 2026-12-08.**
11. **Validation.** JVM tests and `./gradlew build`; offline guard. Device checks with the deferred P2.2/P2.3 checks at the end (owner, 2026-12-08). **JVM tests and build done 2026-12-08** (416 domain, 54 data, 123 app); device checks pending.

### Requirements (docs/SPEC.md section 14)

- **AL1** Context-specific weaknesses come only from at least 3 observations in at least 2 sessions of that context, compared with the same skill elsewhere.
- **AL2** A recent slip is shown for an established skill whose recent observations fall at least 1 band below the earlier ones, or a speech metric beyond the user's own baseline range. Measured and AI-judged slips are shown apart.
- **AL3** Interview topics get their own knowledge skills from content assessments, under the usual provisional rule.
- **AL4** Difficulty range uses only answers whose difficulty was recorded.
- **AL5** Drill effects are described as associations with counts, never as proof, and do not change rankings.
- **AL6** Regressions and context weaknesses inform the ranking, each with its own reason shown.
- **AL7** The weekly plan respects track priorities, preferred minutes and installed models, and is reproducible from the same history.
- **AL8** No LLM is involved in any of it. Nothing is inferred about personality, psychology or intelligence (Hard Rule 7).
- **AL9** Everything is exported with personal data and removed by delete-everything. Nothing new is stored except per-question difficulty and topic observations.

### Acceptance

- JVM tests for every new rule and for the ranker and planner changes; `./gradlew build` passes; offline guard passes.
- **Device checks (deferred to the end):** with a seeded history (as in `DeviceLearningProgressionTest`), Insights shows the expected context weakness, slip, topic and difficulty range; the plan covers 7 days within the preferred minutes and marks a completed drill done.

### Owner decisions (accepted 2026-12-08)

| # | Question | Recommendation |
|---|----------|----------------|
| A1 | Where context comes from | Derive it from each observation's session (type, drill or interview mode, difficulty when recorded). No database change. Alternative: add context columns to observations (a migration, and old rows still lack them). |
| A2 | When a situation counts as a weak spot | At least 3 observations from at least 2 sessions there, mean at least 1 band below the same skill elsewhere, and at most 3.0. |
| A3 | Topic knowledge | One observation per interview answer (mean of its content bands) for the answer's topic, with a one-time back-fill from stored interviews. It only adds new topic skills; existing skills are unchanged. |
| A4 | Interview difficulty | Record difficulty with each question from now on; show the highest difficulty at which answers average band 3 or more over 3+ answers. Older interviews are left out. |
| A5 | Drill effectiveness | Show before-and-after averages with counts, labelled an association, not proof. Do not use them in ranking yet; too little data and too many causes. |
| A6 | Ranking changes | A slipping skill weighs like a due review; a weak spot boosts activities in that situation; weak topics come first in interview topic suggestions. |
| A7 | Learning plan | A 7-day plan recomputed every day from history, filling the preferred minutes per day; nothing stored; done items ticked from actual practice. Alternative: a fixed weekly plan saved on Monday (needs storage, goes stale). |

## P2.5 — Interview simulation (approved 2026-12-08)

**Status:** drafted 2026-12-08 at the owner's request after P2.4; the owner accepted B1–B8 the same day (decisions 62–69). Tasks 1–10 done in code 2026-12-08; Task 11 build passed, device checks pending (PROGRESS.md).

**Goal (G4, G7, SPEC section 7):** interviews that feel like a real loop. Several stages in one sitting, interviewers with a chosen style, project deep-dives that probe in a planned order, system-design and coding discussions, spoken answers, and later stages that take earlier answers into account. Scoring stays independent of the style, and content correctness is scored more fairly than today.

### Where we start (found 2026-12-08 reading code)

- **One state machine, three modes** (technical, behavioural, scenario; ARCHITECTURE section 9). Each interview has one topic, one pack, one difficulty that adapts (F7.7), at most two follow-ups per question, and challenge mode as a switch. The model's `Decide` call picks follow-up, challenge or next; code enforces the limits.
- **No interviewer style:** the question prompt has one fixed voice. `<coaching_policy>` was designed to take a second style block (ARCHITECTURE section 8), but no style exists.
- **No stages:** an interview is a flat list of questions. Earlier answers reach later questions only through the asked-question summaries (to avoid repeats), not through how the user did.
- **Packs:** six built in. `pack-senior-engineer-interview` and `pack-leadership-communication` already cover senior and leadership questions.
- **Typed answers only.** The record → VAD → ASR → speech report pipeline lives inside `PracticeViewModel` (685 lines) and is not reusable as it stands. The live coach (P2.3) is Practice-only (decision 54).
- **Content evaluation is weak where it matters** (golden set 2026-12-08, Gemma 4 E2B): content 10/20 within one band. `correct_but_clumsy` gets 0/10: correct answers that are badly expressed get 1–3 instead of 5. `wrong_but_fluent` is 10/10. Each evaluation takes about 2.4 minutes on the phone.
- `InterviewEngine.suggestAdaptiveTopics()` exists but nothing calls it. P2.4 added topic chips in the interview ViewModel instead.

### Tasks

1. **Docs.** SPEC section 15 (requirement ids IS1–IS9), ARCHITECTURE section 9 (stages, styles, probes, voice) and decisions for B1–B8. **Done 2026-12-08** (decisions 62–69).
2. **Interviewer styles (domain).** *(Done 2026-12-08.)* A built-in catalog `InterviewerStyle`: strict interviewer, patient mentor, technical reviewer, direct communication coach, presentation coach. Each has a short validated text block for `<coaching_policy>` and code-enforced policy: follow-up budget, whether challenges are allowed, whether a hint may be offered. Question prompt version bump. The evaluation prompts do not see the style. JVM tests: policy limits, and that the evaluation prompt is the same for every style.
3. **Stages (domain).** *(Done 2026-12-08.)* `InterviewState` gains a list of stages (mode, topic, pack, question count, optional probe plan) and the current stage. Older saved interviews decode as one stage. The engine moves to the next stage when a stage's questions are done and writes state after every step (N3). JVM tests, including resuming mid-stage.
4. **Loop templates.** *(Done 2026-12-08: software engineer loop has 1 technical and 1 coding stage instead of 2 technical.)* A built-in catalog of loops, for example "Software engineer loop" (warm-up behavioural, 2 technical, 1 system design, 1 behavioural) and "Senior / lead loop" (project deep-dive, system design, leadership scenario), each with its estimated minutes. Loops appear as activities in `PracticeActivityCatalog`, so the ranker and the plan can offer them.
5. **Carry-over between stages.** *(Done 2026-12-08.)* Before each new stage, code builds a short note from the stored assessments of earlier stages (for example "earlier answers were weakest on trade-off analysis"). It goes into the question prompt as reference material, never into evaluation. JVM tests: the note comes only from stored bands.
6. **Project deep-dive with a probe plan.** *(Done 2026-12-08.)* A stage type that asks the user to pick a project, then probes in a fixed order: context, your role, key decisions and trade-offs, result and evidence, what you would change. Code tracks which probes are covered and asks the next one after each answer, with no `Decide` call (B4). JVM tests for the probe order and the budget.
7. **System design and coding discussion.** *(Done 2026-12-08.)* A system-design stage gives a text outline to fill (requirements, components, data, scale, trade-offs) that is joined into the answer. A coding stage discusses approach, complexity and edge cases, with an optional code field shown in monospace. Code is never run. Rubric dimensions unchanged.
8. **Voice answers.** *(Done in code 2026-12-08; model swap time pending device.)* Extract the record → VAD → ASR → speech-report pipeline from `PracticeViewModel` into one reusable class, without changing Practice's behaviour (its existing tests must pass unchanged). Interviews offer "Answer by voice": the transcript becomes the answer, and the speech report is stored with the turn and shown in the interview report. The live coach applies if the owner wants (B6). Device check of the model swap time between Whisper and the chat model.
9. **Content evaluation fix.** *(Prompt 1.5.0 done 2026-12-08; golden-set rerun pending device.)* Interview content prompt version bump: score correctness and depth from the substance only, and say explicitly that clumsy wording, grammar and filler must not lower content bands (the mirror of F7.9). Rerun both interview golden-set gates at the end.
10. **UI.** *(Done 2026-12-08.)* Interview setup: choose single interview or loop, and the interviewer style (remembered per mode). Stage progress ("Stage 2 of 4: System design") and a per-stage section in the report. Strings in resources. ViewModel tests.
11. **Validation.** *(`./gradlew build` passed 2026-12-08; device checks pending.)* JVM tests, `./gradlew build`, offline guard. Device checks with the deferred P2.2–P2.4 checks: a full loop with resume after killing the app, a voice answer, and the interview golden set.

### Requirements (SPEC section 15)

- **IS1** The interviewer style changes only how questions are asked and which follow-up actions are allowed; it never changes scores, rubrics or evaluation prompts.
- **IS2** Style limits (follow-up budget, challenges, hints) are enforced in code, whatever the model returns.
- **IS3** A loop runs its stages in order in one session, saves after every step and resumes at the same stage and question.
- **IS4** Carry-over notes come only from stored assessments, are labelled as reference material, and never reach evaluation.
- **IS5** A deep-dive probes in a fixed order, and a probe already covered is not offered again.
- **IS6** Code typed in a coding stage is never executed.
- **IS7** A voice answer stores its transcript and speech report; measured delivery and AI content judgments stay apart in the report (Hard Rule 5).
- **IS8** Content bands depend on substance; delivery and wording are scored only in the communication rubric (F7.9 both ways).
- **IS9** Everything stays offline and on the device; no new dependency.

### Acceptance

- JVM tests for styles, stages, carry-over, probes and the extracted voice pipeline; Practice tests unchanged and passing; `./gradlew build` and the offline guard pass.
- Device (deferred to the end): a 4-stage loop survives killing the app mid-stage; a voice answer produces transcript, report and speech section; interview golden set reaches content ≥ 12/20 within one band, `correct_but_clumsy` ≥ 6/10, and `wrong_but_fluent` stays 10/10.

### Risks

- **Time:** a 5-question loop with content and communication evaluation after each answer is about 25 minutes of model time on the phone (2.4 minutes per evaluation). B7 proposes evaluating at the end of each stage in the background so the interview keeps moving.
- **Model swaps for voice:** Whisper and the chat model may not both fit in memory, so every voice answer may unload and reload the chat model. Not measured yet.
- **Small-model instruction following:** styles and probe plans rely on Gemma 4 E2B keeping to a short instruction. That is why the limits are in code (IS2, IS5).

### Owner decisions (accepted 2026-12-08)

| # | Question | Recommendation |
|---|----------|----------------|
| B1 | Scope of P2.5 | Styles, loops with carry-over, deep-dive probes, text system-design and coding stages, voice answers and the content-evaluation fix, all in P2.5. Alternative: split into P2.5a (styles, loops, voice) and P2.5b (deep-dive, design and coding stages, evaluation fix). |
| B2 | Interviewer styles | The five G7 styles as a fixed built-in catalog with code-enforced limits; the last choice is remembered per mode. "Learned preferences" means remembering choices only, never inferring anything about the user (Hard Rule 7). Styles never affect scoring (IS1). |
| B3 | Loops | Two or three built-in loop templates in code, not in packs, shown as activities so Home and the plan can suggest them. One session per loop. User-made loops later. |
| B4 | Follow-up trees | Fixed probe plans for deep-dives, tracked in code; other stages keep today's `Decide` with style limits. Alternative: let the model draft a follow-up tree up front (fragile on a small model, hard to validate). |
| B5 | Whiteboard and coding | Text only: an outline for system design and an optional code field for coding, never executed. No drawing canvas (large UI work; the chat model would need images). |
| B6 | Voice answers | Yes: extract Practice's pipeline into a shared class and offer voice in every stage. The live coach follows the Practice setting, off by default in interviews. |
| B7 | When answers are evaluated | Evaluate each stage's answers in the background when the stage ends, so the next stage starts at once; the report waits for all of them. Today's behaviour (evaluate after each question) stays for single interviews. |
| B8 | Content evaluation fix | Change the content prompt (version bump) so wording and fluency cannot lower content bands, and rerun the golden set; keep it only if content and `correct_but_clumsy` improve and `wrong_but_fluent` stays 10/10. |

## P2.6 — Knowledge intelligence (approved 2026-12-08)

**Status:** drafted 2026-12-08 at the owner's request after P2.5; the owner accepted C1–C8 the same day (decisions 70–77). Task 1 (docs) done 2026-12-08. Tasks 2–3 done in code 2026-12-08 (build passed; device checks pending).

**Goal (G5, SPEC section 7):** the library and the packs become something the user can move, version and trust. Packs and libraries travel as local files (export, versioned bundles); the app shows how documents relate, where sources may disagree, and measured facts about each document's quality; answers that draw on several documents say which one said what.

### Where we start (found 2026-12-08 reading code)

- **Packs are files, not a table.** `CoachingPackRepositoryImpl` keeps imported packs as `packsDir/<id>_<version>.json` and the active pointer in DataStore. ARCHITECTURE section 13 still lists a `coaching_pack` table that does not exist (doc drift; fix in Task 1).
- **Import exists, export does not.** `installPack` validates and writes the raw JSON. A pack with a built-in's id and version silently replaces the built-in in the list (disk entries are added after assets).
- **Pack `references` are dangling.** Built-in packs list ids such as `ref-f7-technical-topics`; nothing resolves them.
- **No document metadata.** `document` has no metadata column, though ARCHITECTURE section 13 lists one; F8.3 is only the file name as title.
- **Retrieval bugs:** `getAllChunks()` returns chunks of every document, not only `READY` ones as its contract says, and does not filter by embedding model id, so a model change mixes vector spaces until re-index. Evidence titles fall back to `Document <uuid>` because the chunk does not carry the document title; the citation chip shows the section title only.
- **Retrieval shape:** top 3 chunks by reciprocal rank fusion, dropped if best cosine < 0.60 (M7 Task 9). Nothing spreads results across documents, so cross-document answers happen only by chance.
- **Reusable pieces:** zip safety limits in `EpubDocumentParser` (30 MB per entry, 200 MB total), the system file picker export in Settings (ZIP of personal data), citation verification in `SessionOrchestrator`, and evidence-quote verification in the evaluation pipeline.
- **Cost on the phone:** a chat-model call is about 1–2.4 minutes on Gemma 4 E2B; embedding vectors already exist for every chunk, so similarity work needs no model.

### Tasks

1. **Docs.** SPEC section 16 (requirement ids KI1–KI10), ARCHITECTURE sections 10, 12 and 13 (bundles, relations, conflicts, quality, pack storage as files), decisions for C1–C8. **Done 2026-12-08** (decisions 70–77).
2. **Retrieval fixes and attribution (domain + data).** `getAllChunks()` returns only `READY` documents embedded with the installed embedding model; documents embedded with another model are listed as "needs re-index". Evidence carries the document title and the chip reads "Title · section · page". JVM tests for the filter; DAO test for the query. *(Done in code 2026-12-08: `RetrievalEligibility` in `domain.knowledge`; keyword hits are kept only when they are retrievable candidates; the cited-passages dialog shows the document title; the library shows "Needs re-index". The device DAO test is updated and compiles but has not been run.)*
3. **Metadata and measured quality (C6).** Migration 6 → 7 adds `document.metadata_json` and `document.quality_json` (with `qualityVersion`). Parsers return title, author and date where the format has them (EPUB OPF, PDF info, Markdown first heading). A pure `DocumentQuality` rule in `domain.knowledge` computes, at index time: extracted characters per file byte, pages or sections with no text, share of garbled chunks (low letter ratio), very short chunks, headings found, and duplicate share (from Task 5). Shown as measured facts with plain explanations, no overall score. Existing documents get it on re-index. JVM tests with fixture text. *(Done in code 2026-12-08: `DocumentMetadata` and `DocumentQuality` in `domain.knowledge`, stored by the indexing job through `KnowledgeRepository.saveAnalysis`. Duplicate share is left to Task 5, which computes the relations it depends on. Display is in Task 9; nothing is shown yet.)*
4. **Pack export and file updates (C3).** Export any installed pack version (built-in included) as JSON through the system file picker; the exported file re-imports through `PackValidator` unchanged (round-trip test). Importing a higher version of an installed pack id adds a version and offers "Activate version x.y.z"; an import that collides with a built-in id and version is rejected. JVM and repository tests.
5. **Document relations (C4).** After indexing, compare the new document's chunks with every other ready document's chunks using the stored vectors (new × all, no model). Store `document_relation` rows: `duplicate` (cosine ≥ 0.95 or identical normalised text), `overlap`, `related`, each with a score, the top chunk pairs as evidence and the embedding model id. Pack `references` resolve to bundle documents (Task 6) as `pack_reference` links. Recomputed on re-index and deleted with either document. Thresholds are constants with JVM tests on fixed vectors; a timing check at 20,000 chunks.
6. **Versioned bundles (C2).** A bundle is a `.zip` with a closed-schema `bundle.json` (id, semver version, name, description, packs[], documents[] with file name, category and sha256) plus the pack JSON files and documents. Import checks zip limits, the manifest, every hash, every pack through `PackValidator` and every document through the normal parse → chunk → embed job. Migration adds a `bundle` table and `document.bundle_id`. Installing a newer bundle version replaces that bundle's documents and adds its pack versions (pack history keeps rollback); uninstalling removes its documents and leaves its pack versions installed but inactive. Export a bundle from chosen packs and library documents. No URLs, no code, no settings. JVM tests for the manifest validator; repository tests for install, upgrade, uninstall; a malformed and an oversize bundle are rejected.
7. **Conflict checks (C5).** Candidates are chunk pairs from different documents with cosine 0.75–0.95 (similar topic, not duplicates), at most 5 per run, best first. The user starts "Check for conflicts" on a document; each pair goes to the chat model with a new versioned prompt and a schema: `{verdict: agree | conflict | unrelated | unsure, claimA, claimB, explanation}`. Both claims must be verbatim spans of their chunks or the result is discarded (Hard Rule 4). Valid results are stored in `source_conflict` with model and prompt version and shown as "AI opinion: these passages may disagree". Runs in the background with progress and cancel, under the residency lease. JVM tests: candidate selection, schema validation, quote verification.
8. **Cross-document answers (C7, C8).** When at least two documents clear the similarity threshold, the 3 evidence slots include the best chunk of the second document. When evidence spans two or more documents, the conversation prompt (version bump) asks the model to say which source said what and to say so when they differ. If two supplied chunks have a stored `conflict` result, the UI (not the model) shows "Your library has passages that may disagree" with both citations. Threshold unchanged. JVM tests for the diversity rule and the conflict note; prompt test that evidence stays inside `<retrieved_evidence>`.
9. **UI.** Library document view gains Measured quality, Related documents (tap to open) and Possible conflicts sections; "needs re-index" badge. Packs screen gains Export, the update offer, and a Bundles section (install from file, version, contents, export, uninstall). Strings in resources; AI results labelled as AI opinions. ViewModel tests.
10. **Validation.** JVM tests, migration test 6 → 7, `./gradlew build`, offline guard. Device checks: install, upgrade and uninstall a bundle; export a pack and re-import it; import two overlapping documents and see the relation; run a conflict check on two deliberately contradictory documents; a cross-document question cites both.

### Requirements (SPEC section 16)

- **KI1** Packs and bundles move only through local files the user picks; nothing is fetched, and a bundle may not contain URLs, code or settings.
- **KI2** Every pack in a bundle passes `PackValidator`; every document goes through the normal import pipeline; a failing hash or limit rejects the whole bundle before anything is installed.
- **KI3** An exported pack re-imports unchanged; bundle and pack versions are semver, every pack version is kept, and rollback stays one tap.
- **KI4** Retrieval uses only ready documents embedded with the installed embedding model.
- **KI5** Relations are computed from stored vectors and text only, are deterministic for the same data, and are deleted with their documents.
- **KI6** Quality is reported as measured facts with their definitions; there is no AI quality score.
- **KI7** A conflict result is stored only if its schema validates and both quoted claims are found verbatim in their passages; it is labelled an AI opinion and never changes retrieval, documents or packs.
- **KI8** Conflict checks run only when the user asks, are bounded per run, and can be cancelled.
- **KI9** An answer drawing on two or more documents attributes each claim to its source; the "may disagree" note comes from stored results, not from the reply.
- **KI10** Everything stays offline and on the device; no new dependency (zip and JSON use what the app already has).

### Acceptance

- JVM tests for retrieval filters, quality rules, relation thresholds, manifest validation, conflict candidates and quote verification, the diversity rule; migration test 6 → 7; `./gradlew build` and the offline guard pass.
- Device: a bundle installs, upgrades (old documents gone, pack history kept) and uninstalls; an exported pack re-imports; two overlapping documents show a relation; two contradictory documents produce a verified conflict in at most 5 pair checks; a question spanning both cites both and shows the note.

### Risks

- **Conflict quality on a small model.** Gemma 4 E2B may call agreeing passages conflicts or miss real ones. Quote verification stops invented claims, not wrong verdicts; results are opinions, and the plan measures them on a small hand-made set (5 conflicting, 5 agreeing pairs) before the UI goes in.
- **Time.** Up to 5 pair checks is about 5–12 minutes on the phone, hence on demand only (C5).
- **Relation cost at scale.** New × all at 20,000 chunks is about 2 million dot products of 384 floats per imported document of ~100 chunks; expected seconds, measured in Task 5.
- **Bundle upgrades delete documents.** Documents the user imported separately are never touched; only rows with that `bundle_id` are replaced.

### Owner decisions (accepted 2026-12-08)

| # | Question | Recommendation |
|---|----------|----------------|
| C1 | Scope of P2.6 | All of G5 in one milestone: retrieval fixes, metadata and quality, pack export, bundles, relations, conflict checks, cross-document answers. Alternative: P2.6a (fixes, metadata, quality, export, bundles) then P2.6b (relations, conflicts, cross-document). |
| C2 | Bundle format | A `.zip` with a closed-schema manifest holding packs and documents, semver-versioned, with hashes. Upgrade replaces the bundle's documents and adds pack versions; uninstall removes its documents, keeps pack versions inactive. Alternative: JSON-only bundles of packs, documents imported separately. |
| C3 | Export | Export one pack version as JSON, or a bundle of chosen packs and library documents, through the system file picker only. Built-in packs can be exported as templates. |
| C4 | Knowledge-graph relations | Document-to-document relations (duplicate, overlap, related) from the stored vectors, plus pack-reference links, shown as lists. No model-extracted entities and no graph drawing (slow and unreliable on a small model; large UI). |
| C5 | Conflict detection | Deterministic candidate pairs, then an on-demand chat-model check of at most 5 pairs, with verified quotes, stored and labelled as AI opinion. Alternative: check automatically after every import (battery and minutes of model time per import). |
| C6 | Quality assessment | Measured facts only (extraction ratio, empty pages, garbled and short chunks, duplicates, headings, metadata present), no overall score and no AI rating. Alternative: add a labelled AI opinion of quality. |
| C7 | Stronger hybrid retrieval | Fix the status and embedding-model filters, add document titles, and reserve one slot for a second document that clears the threshold. Keep the 0.60 threshold and RRF; no reranker model and no keyword-only rescue. |
| C8 | Cross-document reasoning | A conversation-prompt instruction (version bump) to attribute claims per source and say when sources differ, plus a UI note from stored conflict results. No multi-step agent. |

## Requirement coverage

| Definition of Done | Milestone |
|--------------------|-----------|
| D1 | M2 |
| D2, D3, D4 | M3 |
| D5, D6, D7 | M6 |
| D8, D9, D10, D11 | M4 |
| D12 | M5 |
| D13, D14 | M7 |
| D15, D16, D17 | M8 |
| D18 | M2, M3, M6 |
| D19, D20 | M9 |
