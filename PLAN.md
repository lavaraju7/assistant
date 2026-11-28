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

## Phase 2 (after Phase 1 is complete; plan each in detail when started)

| Milestone | Scope | Depends on |
|-----------|-------|-----------|
| P2.1 Delivery replay | Synchronized waveform, transcript, pause and filler markers (G2) | M4 data |
| P2.2 Advanced speech | Better alignment, pause and hesitation classification, prosody, breath groups, pronunciation (G2) | P2.1, M1 findings |
| P2.3 Live coach | Real-time pace, pause and hesitation nudges from the VAD stream, rate-limited, configurable (G3) | M4 |
| P2.4 Adaptive learning | Context-specific weaknesses, regression, exercise effectiveness, learning plan (G1) | M8 history |
| P2.5 Interview simulation | Multi-stage loops, personas, follow-up trees, whiteboard and coding discussion, deep-dives (G4), coaching styles (G7) | M6 |
| P2.6 Knowledge intelligence | Pack export, bundles, relations, conflict detection, quality assessment (G5) | M7 |
| P2.7 Model personalization | Curation UI, export for external training, adapter load, evaluation, rollback (G6) | M5–M8 data; explicit owner go-ahead |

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
