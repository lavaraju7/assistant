# Progress

The running record of the project. Update it at the end of every working session (rules in [AGENTS.md](AGENTS.md)). Keep it short and factual; the next person or model starts from here.

The full Phase 1 log (every task, device run, benchmark and superseded investigation, 2026-11-17 to 2026-11-27) is archived in [docs/archive/PROGRESS-phase1.md](docs/archive/PROGRESS-phase1.md). Read it only when you need the history behind a decision.

## Current state

- **Phase:** 1 implementation complete; **Phase 1 sign-off open** (three hands-on device checks, below). Phase 2 has not started.
- **Why not "Phase 1 complete":** PLAN.md says Phase 1 is complete only when M9 passes. Every M9 task that can be done in code or by automated test is done; three need a person using the phone.
- **Next step:** run the Phase 1 sign-off checks below on a fresh install of `dist/Assistant-0.1.0-test.apk`, record each result here, then mark Phase 1 complete and plan P2.1 in PLAN.md.
- **Blocked on:** nothing in code. The sign-off checks need the owner (or a tester) with the phone.
- **Device state (2026-11-27):** `com.assistant` and its test packages (`com.assistant.test`, `com.assistant.data.test`) uninstalled from the Motorola. Test model files in `/data/local/tmp/llama/models` (Gemma 4 E2B `.litertlm`, Qwen2.5-3B `.gguf`, 4.3 GB) deleted at the owner's request. **Before running any device test suite that loads a model, push `gemma-4-E2B-it.litertlm` back to `/data/local/tmp/llama/models/`.**

## Phase 1 summary

| Milestone | Status | Finished |
|-----------|--------|----------|
| M0 Project skeleton | Done | 2026-11-17 |
| M1 Feasibility spikes and benchmarks | Done | 2026-11-17 |
| M2 Foundation | Done | 2026-11-17 |
| M3 Conversation | Done | 2026-11-17 |
| M4 Speaking practice and speech analytics | Done | 2026-11-18 |
| M5 Communication evaluation and built-in packs | Done — golden set 12/20 (60.0%) within one band on Gemma 4 E2B / LiteRT-LM, gate met | 2026-11-21 |
| M6 Interviews | Done — golden set v1.4.0: 10/10 `wrong_but_fluent`, content 11/20 (55.0%), communication 17/20 (85.0%) | 2026-11-27 |
| M7 Knowledge library and pack management | Done | 2026-11-18 |
| M8 Personal memory, exercises and progress | Done — 3-day progression verified on device | 2026-11-24 |
| M-TOOLCHAIN LiteRT-LM migration | Done — Gradle 9.1.0, AGP 9.0.1, Kotlin 2.4.21, Room 2.8.5, Hilt 2.60.1; `LiteRtLmEngine` (CPU) is the chat engine, llama.cpp kept for embeddings only | 2026-11-20 |
| M9 Hardening and Phase 1 validation | Tasks 1, 2, 3, 4, 6 (zero-bytes proof) and 8 done; sign-off checks below open | |

## Phase 1 sign-off checks (open)

Run on a fresh install of `dist/Assistant-0.1.0-test.apk`. Record what was observed for each.

- [ ] **M9 Task 7 — D1–D20 walkthrough** in airplane mode, in order, one line per workflow (definitions in docs/SPEC.md). Models must be downloaded first, with the network on.
- [ ] **M9 Task 5 — 20-minute voice interview on battery** (unplugged): record battery drop, peak memory and temperature behaviour.
- [ ] **M9 Task 6 — download host capture:** capture one model download and confirm only allow-listed hosts are contacted (zero bytes outside downloads is already verified via `dumpsys netstats`).
- [ ] **M4 acceptance — speech metrics appear before the LLM feedback finishes** (wiring exists; ordering not re-confirmed on device).
- [ ] **Whisper transcription accuracy on a real voice** in the release build (only a speaker-to-mic sample was tried; it loaded and ran, but heard music).
- [ ] **Model download recovery** (unit-tested only): an unrecorded model file is recovered on opening Models, and a model whose test load kills the app shows as failed rather than vanishing.

## Phase 2 — planned, not started

Plan each milestone in detail in PLAN.md when it starts (AGENTS.md: one milestone at a time). Scope from PLAN.md:

| Milestone | Scope | Depends on |
|-----------|-------|-----------|
| P2.1 Delivery replay | Synchronized waveform, transcript, pause and filler markers (G2) | M4 data |
| P2.2 Advanced speech | Better alignment, pause and hesitation classification, prosody, breath groups, pronunciation (G2) | P2.1, M1 findings |
| P2.3 Live coach | Real-time pace, pause and hesitation nudges from the VAD stream, rate-limited, configurable (G3) | M4 |
| P2.4 Adaptive learning | Context-specific weaknesses, regression, exercise effectiveness, learning plan (G1) | M8 history |
| P2.5 Interview simulation | Multi-stage loops, personas, follow-up trees, whiteboard and coding discussion, deep-dives (G4), coaching styles (G7) | M6 |
| P2.6 Knowledge intelligence | Pack export, bundles, relations, conflict detection, quality assessment (G5) | M7 |
| P2.7 Model personalization | Curation UI, export for external training, adapter load, evaluation, rollback (G6) | M5–M8 data; explicit owner go-ahead |

Carried in from Phase 1, to fold into the matching milestone when it is planned:

- **Voice answers in interviews** (P2.5): deliberately not built in M6 Task 6; interviews take typed answers only. Needs the record → VAD → ASR pipeline from `PracticeViewModel` extracted for reuse.
- **Interview content-evaluation quality** (P2.5): content agreement is 55% with a systematic halo effect (fluent answers scored too high on correctness). Communication agreement is fine (85%).

## Known issues and risks carried forward

- **Evaluation is slow:** one JSON-constrained evaluation takes about 2.4 minutes per item on Gemma 4 E2B / LiteRT-LM CPU (down from 12.7 minutes on llama.cpp). Users wait for feedback.
- **Do not use the LiteRT-LM GPU backend:** it silently ignores the JSON-schema constraint (verified 2026-11-20). CPU only.
- **`LiteRtLmEngine` acceptance test has one open content assertion:** on the rambling item of `DeviceEvaluationBenchmarkTest#testAcceptance_RamblingAndClearAnswersOnDevice`, the model left `problems` empty. Output was valid and on time; this is model reliability, not an engine bug.
- **`LlmConfig.contextTokens` default is 8192;** the change was made to stop truncated evaluation output and has not been separately device-verified as the cause of any fix.
- **Model downloads are redirected to CDN hosts outside the allow-list.** `ModelDownloader.validateUrl` checks only the first URL; `DownloadManager` follows redirects itself. Hugging Face files land on `us.aws.cdn.hf.co` (not covered by `*.huggingface.co`); GitHub release files land on `release-assets.githubusercontent.com` (covered). The M9 Task 6 host capture must record these; decide whether to add `hf.co` CDN hosts to the documented allow-list.
- **Lint crashed once during `./gradlew build` (2026-11-27)** with an internal error; the immediate rerun and a full `--rerun-tasks` build both passed. If it recurs, run with `LINT_PRINT_STACKTRACE=true` and record the trace here.
- **R8 warns it cannot parse Kotlin 2.4 metadata** (AGP 9.0.1's bundled R8 predates Kotlin 2.4). Harmless while the app uses no Kotlin reflection and release builds are not obfuscated; recheck if `kotlin-reflect` is ever added or AGP is upgraded.
- **Release builds are signed with the local debug key** (`app/build.gradle.kts`) so the test APK installs anywhere. Fine for personal use (owner decision Q3); replace with a real keystore before any public distribution.
- **Light theme not checked on device** after the Plum rebrand; only dark mode was.
- **Portrait layout not checked on device** after the 2026-11-27 layout pass; only landscape (2944x1840) was.

## Recent work (2026-11-27)

| What | Evidence |
|------|----------|
| Model download bugs fixed: concurrent downloads, downloads surviving navigation, crash-safe install, orphan-file recovery, wait reasons, verify stage; new `ModelInstaller` and `DownloadClient` | `ModelInstallerTest` 9/9, `ModelManagerViewModelTest` 2/2; on device: Gemma and bge downloaded together, leave-and-return kept progress, both installed |
| Layout pass: headers clear the status bar (edge-to-edge), content capped at 840 dp and centred, top gaps, chat input above the gesture bar, spec codes removed from UI text and pack descriptions | `./gradlew build`; screenshots of 11 screens on device (landscape) |
| Rebrand to Plum: new adaptive launcher icon with monochrome layer, plum/pink/peach light and dark colour schemes, `AssistantGradients.brand/accent` | `./gradlew build`; Home, Chat, Models and launcher icon checked on device (dark mode) |
| Test APK: release build signed with the debug key, copied to `dist/Assistant-0.1.0-test.apk` (`/dist/` git-ignored) | Installed on the Motorola, launched to onboarding, not debuggable; then uninstalled |
| Speech models added to the download catalog: Whisper Base English (int8, three files, 153 MB, installed as a folder) and Silero VAD (643 KB). Catalog entries can now list several files, each with its own URL and SHA-256; `ModelInstaller` downloads them in order with combined progress, `ModelRepositoryImpl.registerDownloadedFiles` verifies every file before moving any into the folder; delete and storage stats handle folders | `ModelInstallerTest` 14/14 (5 new multi-file cases); `./gradlew build`; on device (release build): both downloaded and installed, Speaking Practice recording ran Silero VAD segmentation and Whisper transcription with no crash. App, sample clip and test files then removed from the phone |
| `SherpaVadEngine` resolves the installed `VAD` model through `ModelResolver` instead of searching fixed file names and `/data/local/tmp`; energy fallback kept when none is installed. `DeviceSpeechEngineTest` passes its pushed model in through a resolver | `SherpaVadModelLookupTest` 3/3 (installed model used whatever its file name; none installed or file missing → fallback); `./gradlew build` and device-test compile pass; on device (release build): sherpa-onnx logged Silero loading from the installed model's recorded path, recording analysed with no crash. App then removed |
| Speaking Practice no longer falls back to a Whisper folder under `/data/local/tmp`; it loads the first installed ASR model whose status is `INSTALLED` (a model that failed its install check is skipped), else shows acoustic metrics only. No `/data/local/tmp` path remains in app code | `PracticeViewModelTest` 11/11 (2 new: installed model loaded; `INCOMPATIBLE` one skipped and analysis still completes); `./gradlew build --rerun-tasks` passed. Not re-run on device (same load path verified on device earlier the same day) |
| Release APK shrunk 326 MB → 80.4 MB: `app` given an `ndkVersion` so AGP can strip native debug symbols (it was silently skipping them, 326 → 167 MB); release packages arm64 only (→ 134 MB); R8 code and resource shrinking without obfuscation (dex 57 → 5.9 MB, → 82 MB); unused `libmtmd.so` excluded (→ 80.4 MB). Keep rules added for sherpa-onnx, LiteRT-LM, SQLCipher; `-dontwarn` for PdfBox's optional JP2 decoder | Shrunk release on the Motorola: onboarding, both models downloaded and installed (Gemma smoke test via LiteRT-LM passed), chat reply received, TXT import indexed with bge embeddings via llama.cpp, no crash; `./gradlew build` passed. App and test file then removed from the phone |

## How to build the test APK

```
./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (about 80 MB). Installs on Android 10+ (minSdk 29) phones with 64-bit ARM CPUs (arm64-v8a; release builds leave out x86_64, which only emulators use — emulators should use the debug build). Native libraries are stored uncompressed (Android's default); compressing them would roughly halve the APK file but use more space after install. Running the chat model needs about 3.1 GB of free RAM (8 GB phones recommended).

## Owner decisions

| # | Question | Answer |
|---|----------|--------|
| Q1 | Benchmark target phone(s) | 8 GB arm64 phone (Motorola Edge 60 Pro, Dimensity 8300, Android 17) |
| Q2 | Network access | Allowed for model download only |
| Q3 | Commercial distribution intended | No, personal use only |
| Q4 | English only for Phase 1 | Yes |
| — | Chat model | Gemma 4 E2B Instruct via LiteRT-LM, CPU backend (2026-11-20) |
| — | Brand | Plum (2026-11-27) |

## Decisions made during implementation

Phase 1 decisions are in [docs/archive/PROGRESS-phase1.md](docs/archive/PROGRESS-phase1.md) and ARCHITECTURE.md section 17. Add new ones here and a row in ARCHITECTURE.md section 17 whenever the design changes.

| Date | Decision | Why |
|------|----------|-----|
| 2026-11-27 | Model downloads owned by an app-scoped `ModelInstaller` behind a `DownloadClient` seam; the model row is written before the smoke test | Downloads were lost when the screen closed or the smoke test killed the process |
| 2026-11-27 | Built-in pack description text edited without a version bump | Description is display-only and built-ins are re-read from assets each launch; a bump would orphan the active-pack pointer and stored assessments |
| 2026-11-27 | Release builds signed with the debug key | Personal-use test distribution (Q3) |
| 2026-11-27 | Catalog entries may list several files (`files`), installed together as a folder | Whisper ships as encoder, decoder and token list; archives would need a decompression library |
| 2026-11-27 | Release builds: R8 shrinking on, obfuscation off; arm64 only; `libmtmd.so` not packaged; `app` pins the NDK so native libraries are stripped | APK 326 MB → 80 MB. No obfuscation keeps enum names stored in the database, JNI lookups and stack traces safe |
