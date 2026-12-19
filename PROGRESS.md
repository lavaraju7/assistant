# Progress

The running record of the project. Update it at the end of every working session (rules in [AGENTS.md](AGENTS.md)). Keep it short and factual; the next person or model starts from here.

History is archived, not deleted: the Phase 1 task log in [docs/archive/PROGRESS-phase1.md](docs/archive/PROGRESS-phase1.md), and everything from Phase 2 to the end of Phase 3 (device runs, golden-set results, removed interview features, per-task evidence) in [docs/archive/PROGRESS-phases-2-3.md](docs/archive/PROGRESS-phases-2-3.md). Read them only for the history behind a decision.

## Current state

- **Phase:** Phases 0 to 3 are built, plus a mic in every text field. Phase 4 (UX foundation, from the owner's UX audit and redesign documents) is approved: the owner accepted X1 to X6 as written on 2026-12-19, so U2 and U3 come first. U0 part 1 (screens without models) was done the same day on the tablet.
- **Last full build:** `./gradlew build` passed 2026-12-19 after U2d (565 domain, 90 data, 215 app, 12 speech unit tests, none failing; lint, release assemble, the offline guard and the device-test sources compiled).
- **Device:** the tablet XT2571-1 is connected again (2026-12-19). The release build is installed with no models; only the screens were walked (U0 part 1, below). Nothing that needs a model or a voice has been run. Before that, the last device run was the Lenovo-built tablet XT2571-1 (Android 16), before Phase 3; its last run (2026-12-09) passed data 37/37, LLM engine 1/1, speech 6/6 and app 43 of 45, with the communication golden set at 15 of 20 (75%) within one band against a gate of 60%. The Motorola Edge 60 Pro was retired as the test device on 2026-12-08.
- **Models:** Gemma 4 E2B (chat, LiteRT-LM CPU), Whisper Base English, Silero VAD, BGE Small En v1.5 (embeddings, llama.cpp), English MFA forced aligner (optional). Catalog in `core/data/src/main/assets/model_catalog.json`.
- **Version:** 0.1.2. A debug-key-signed release APK of 0.1.0 was published as a GitHub release on 2026-12-08.

## Completed

| What | Finished | Evidence |
|------|----------|----------|
| Phase 1: foundation, chat, speaking practice and speech analytics, communication evaluation and packs, knowledge library, memory and progress, hardening, toolchain move to LiteRT-LM | 2026-11-17 to 2026-12-06 | Owner reported the device sign-off checks done 2026-12-06; communication golden set 12/20 then 15/20 |
| M10 personalised Home, M11 screen redesign | 2026-12-06 | Device run on the Motorola 2026-12-06 |
| P2.1 delivery replay, P2.2 advanced speech (aligner, filled pauses, breath groups, pitch, report v2), P2.3 live coach, P2.4 adaptive learning | 2026-12-06 to 2026-12-08 | Unit tests; automated device run on the tablet 2026-12-09; acceptance scenarios still need a person |
| Code-quality pass (pragma findings, residency unload wiring, battery and heat limits, app-scoped analysis worker, encrypted documents, string resources) | 2026-12-08 to 2026-12-12 | Builds and unit tests; the engine, recorder, cipher and player changes were first run on the tablet 2026-12-09 |
| Rename to Vaagmi, plum brand, logo | 2026-12-12 | Name in `strings.xml` only; the applicationId is unchanged on purpose |
| P3.0 strip interviews (P2.5 interview simulation was built, then removed) | 2026-12-19 | Unit tests, build |
| P3.1 communication profile and baseline | 2026-12-19 | Unit tests, build |
| P3.2 storytelling and story bank (schema 8) | 2026-12-19 | Unit tests, build |
| P3.3 native-language lens (rhythm metrics, language profiles te, hi, ta, read-aloud checks; report version 3) | 2026-12-19 | Unit tests, build |
| P3.4 weakness plans and the daily loop | 2026-12-19 | Unit tests, build |
| P3.5 Home and Progress redesign (no owner mockups) | 2026-12-19 | Unit tests, build |
| Dictation: a mic beside every text field (SPEC CC12, decision 107) | 2026-12-19 | `DictationTextTest` 7, `DictationControllerTest` 7, build |
| U2a typed answers rated on their words only: a chat message is evaluated without delivery dimensions, the prompt says it was written (communication prompt 1.4.0), the assessment is marked text and the Evaluation screen says how you sound was not rated; old typed assessments no longer show an articulation rating (decision 108) | 2026-12-19 | `DeliveryDimensionsTest` 5, four new `EvaluateCommunicationUseCaseTest` cases, one new `EvaluationViewModelTest` case, build |
| U2b processing steps: one `ProcessingStagesCard` (ui.components) shows each step as done, in progress, waiting, skipped or failed, for speech analysis on Practice (opening the recording, finding speech, transcribing, timing words, measuring, saving) and for AI feedback on Evaluation (loading the model, writing, checking, saving); a second attempt after failed checks is said; after a failure the list stays and names the failed step; no time estimates. The measured report already opens before the AI runs (decision 109) | 2026-12-19 | `ProcessingProgressTest` 9, new cases in `SpeechAnalysisPipelineTest`, `PracticeViewModelTest` and `EvaluationViewModelTest`, build |
| U2c retry a failed evaluation later: Recordings and History say for each practice recording whether it has AI feedback, with "Get AI feedback" or "Open feedback"; the Evaluation screen then runs on the saved transcript, so no new recording is needed. The error names the failed step and says what is kept. A recording without a transcript says why it cannot be evaluated instead of an empty screen (decision 110) | 2026-12-19 | New cases in `HistoryViewModelTest`, `RecordingStorageViewModelTest` and `EvaluationViewModelTest`; DAO query added to `AppDatabaseTest` (device), build |
| U2d analysis cut short by the app being killed: a small marker (`<audio>.pending.json`, ids and numbers only) is written beside the encrypted audio when analysis starts and removed once the report is saved. On the next start Home offers the newest such recording first: "Analyse it" reopens it on Practice with its exercise or story, ready to play and analyse; "Delete" asks, then deletes it (decision 111) | 2026-12-19 | `InterruptedAnalysesTest` 5, `PendingAnalysisCodecTest` 2, `PendingAnalysisStoreTest` 6, new cases in `PracticeViewModelTest` and `HomeViewModelTest`, build |
| U2e recording session: "Record again" asks before deleting the take (the unanalysed file is now deleted, it used to stay on disk); back or leaving Practice while recording or with an unanalysed take asks first, and leaving stops and keeps the take; a stopped take gets a marker so Home offers it as "waiting" until analysed or deleted; recording continues with the app out of sight through a foreground microphone service and a notification with Pause, Resume and Stop; "Delete all recordings" also removes takes that never became a recording (decisions 111, 112) | 2026-12-19 | New cases in `PracticeViewModelTest`, `PendingAnalysisStoreTest`, `RecordingStorageViewModelTest`, `InterruptedAnalysesTest`; lint; the service, notification and permission need a device |
| U3a shared pieces: `ui.components.ExpandableSection` (open state survives rotation, announced as expanded or collapsed), `ErrorPanel` (what failed, what is kept, one action) and `EmptyStatePanel` | 2026-12-19 | Compiles; used from U3c onward |
| U3b takeaway first on Evaluation: `Takeaways.of(report)` picks up to two strengths (those quoting the answer first), one priority (a problem with a suggestion, evidence first) and the weakest scored dimension from the validated report; Evaluation shows them with the next exercise (Start) and "Practise this exercise again" for a practice recording, all labelled AI opinion | 2026-12-19 | `TakeawayTest` (12), `EvaluationViewModelTest` (+2); reading time on a device pending |
| U3c details by area: `DimensionAreas` maps every rubric dimension to the focus area Progress uses (delivery keys and behavioural-framework keys added; unknown keys go to "Other ratings"); Evaluation shows Clarity and structure, Storytelling, Delivery, Language, all strengths, all focus points and the alternative phrasing as expandable sections, each AI-labelled; Delivery shows the measured pace, pauses and fillers first and apart from the AI rating, only for a spoken answer | 2026-12-19 | `DimensionAreasTest` (7, including every built-in rubric key), `EvaluationViewModelTest` (+2); lint; layout on a device pending |
| U3d transcript with evidence: `EvidenceMatcher` finds each AI-quoted passage in the transcript by exact match only (letter case and white-space runs ignored, as the validator does; the first occurrence of a repeated phrase; no fuzzy match); Evaluation has a selectable "Your words" section with those passages marked, and "Show in transcript" on a strength, focus point or rating quote opens it and scrolls to the passage; a saved assessment now loads its transcript too | 2026-12-19 | `EvidenceMatcherTest` (10), `EvaluationViewModelTest` (+1); lint; scrolling a long transcript on a device pending |
| U3e compare attempts: `domain.attempt` (`AttemptComparisons`, `LoadAttemptComparisonUseCase`) puts a recording beside the last earlier attempt at the same exercise, measured pace, fillers, pauses and length first, then the AI's bands for dimensions scored in both; refused with a plain reason (no earlier attempt, not an exercise, different exercise, no words, too short, measures gone); a low-confidence flag; the story comparison now shares its "same within" thresholds; Evaluation shows it as "Compare with last time" | 2026-12-19 | `AttemptComparisonTest` (12), `LoadAttemptComparisonUseCaseTest` (7), `EvaluationViewModelTest` (+2); lint |

P2.6 (knowledge intelligence) and P2.7 were withdrawn on 2026-12-08; only the retrieval fixes and the metadata and quality work of its Tasks 2 and 3 stayed (schema 7).

## Pending device verification

Everything below was unit-tested only. Settling it is milestone U0 in PLAN.md.

- **Phase 3 and dictation:** the baseline end to end and the ranked weakness list; the weakness plan, today's plan and the "why today" lines; the two pace drills; story bank, three tellings of one story and an AI review on the story rubric; the 7 to 8 migration on a phone with data; the lens screen, the read-aloud checks, and whether the aligner's phone labels are IPA with stable vowel durations on accented speech; Home and the Baseline-to-now card (layout, scrolling, three plan items above the fold); the mic in each of the 12 fields, Whisper's transcript of real speech, the wait after stopping, chat dictation followed by a reply (the chat model reloads after Whisper), the permission-denied path, tapping a mic during a Practice recording; opening an old interview from History; the four-area priorities screen.
- **Phase 4:** the typed-answer note on a chat evaluation (U2a); the step lists on Practice and Evaluation while a real recording is analysed and evaluated, a skipped step without a model, a failed step, the second-attempt line, and TalkBack reading each step (U2b); killing the app during analysis, the Home card, Analyse it and Delete (U2d); the feedback row on Recordings and History, Get AI feedback after a failed evaluation, the failed-step message, and `AppDatabaseTest` with the new query (U2c).
- **Speech:** P2.2 filler recall with and without the aligner (a 60 s answer with five deliberate "um"s), replay word timing within about 0.3 s, analysis time under 1.5 times the recording; the P2.3 live-coach scenario (silence, a long run, two "um"s, nudge cap); P2.4 plan and insights on seeded history; metrics appearing before the AI feedback finishes; Whisper accuracy on a real voice in the release build.
- **Fixed in code 2026-12-06 after the Motorola run, still to re-check:** landscape navigation rail and shorter headers on a phone (the tablet does not trigger the rail); (no back arrow on the Progress and Library tabs, and the Home status-bar scrim, were seen working on the tablet 2026-12-19); chat Markdown and simple math symbols; the History status chip swallowing taps; plural forms ("1 models installed"); evaluation status lines from string resources. Portrait: Home seen correct on the tablet 2026-12-19; other screens not yet.
- **Models:** download recovery (an unrecorded model file is recovered when Models opens; a model whose test load kills the app shows as failed).
- **Owner review needed before release:** the text of the three language profiles, `core/data/src/main/assets/lens/*.json`, written from cited sources and nearly identical because the research covers Indian English as a whole.

## U0 device walk-through, part 1 (2026-12-19)

Tablet XT2571-1, Android 16, 2944x1840, Wi-Fi on, release build of `6f352fa` installed fresh, **no models installed**. Walked over adb with screenshots and the accessibility tree: onboarding, Home, Practice, Speaking practice, Plan, Baseline, Story bank, the Telugu lens, Progress, Library, Settings, Models and storage, Profile; landscape dark, landscape light, portrait light. The tablet's dark mode and auto-rotate were restored afterwards; the app stays installed.

Seen working: onboarding's four steps and the first-language list; the mic in onboarding, Library and the other fields, the permission prompt and the "speech recognition is not installed" message; the Home status-bar scrim when scrolled (dark and light); no back arrow on the Progress and Library tabs; Home in portrait; the plan, baseline, story bank and lens screens with their "not enough data" states; Models and storage listing all five models with sizes, licences and RAM needs.

Findings (screen fixes for 1 to 5 and 8 made and checked on the tablet the same day, see below):

1. **Old onboarding text.** The welcome step is titled "Private & Offline Assistant" and says "Network Isolated … No servers"; the last step says "this assistant" and "import GGUF model files", though the chat model is a `.litertlm` file and models come from download servers. Fix in U1.
2. **Missing speech models are never mentioned.** Home's banner and Practice name only the chat model; Home, the plan and the Baseline offer spoken tasks that cannot produce a transcript without Whisper, and Speaking practice shows no warning. The audit's "say which capability needs setup". Fix in U1 (and U2 for the recording screen).
3. **Onboarding Continue is under the keyboard** in landscape on the name and goal step; the keyboard has to be closed first. U1.
4. **Onboarding priorities step opens part-scrolled**, carrying the scroll position of the step before, so its title and the progress bar are off-screen. U1.
5. **Home repeats itself and its ticks mislead.** Today's practice is also the first item of Today's plan; unticked plan items show a grey check mark that reads as done. U4.
6. ~~Story bank's add button has no label~~ **Wrong finding:** the button reads "Add a story"; my screen-dump parser missed the text of its child node.
7. **Settings mixes intents:** name and goal are edited in both Settings and Profile; temperature and context window are shown up front; a Progress Dashboard link sits in Settings. U5. Also to check in U2: chat uses the Settings context length (4096 by default) while evaluation uses `LlmConfig`'s 8192, which may force a model reload between chat and evaluation.
8. **Library's empty text says "Tap +"** but the button shows a file icon. U4.
9. **Tablet only:** the system's floating stylus button sits at the top right and, in portrait, covers Home's Settings gear. A device overlay, not the app, but the header actions sit at the edge. Noted for U4.

**Screen fixes, 2026-12-19 (owner: "go ahead with the screen fixes"), checked on the tablet in landscape dark after a fresh install of the new build:**
- Onboarding: welcome reads "Your private speaking coach" with plain wording about downloads; the last step is "One more step: the models" and lists speech recognition (about 150 MB) and the chat model (about 2.4 GB); Continue stays above the keyboard (`imePadding`, button outside the scroll); each step opens at its top. Seen on the tablet.
- Home: the banner names what is missing. `ModelAvailabilityRule` now checks speech recognition and chat for a spoken drill (`DRILL_ROLES`), so with nothing installed it reads "Speech recognition and the chat model are not installed…". Today's plan shows empty circles until done and "Up next" on the item the Today card offers. Seen on the tablet.
- Speaking practice warns before recording when no speech model is installed (`PracticeUiState.speechModelMissing`); the Baseline records through this screen, so its tasks get the warning too. Seen on the tablet.
- Library empty text no longer says "Tap +". Seen on the tablet.
- Tests: `ModelAvailabilityRuleTest` (drill checks ASR and chat; chat alone still misses ASR), `HomeViewModelTest` (three tests updated to the new rule, one added), `PracticeViewModelTest` +1. Not changed: findings 7 (Settings, U5) and 9 (tablet overlay).

Not checked (need models, data or a voice): chat Markdown, History status chip, plural forms above one, the navigation rail (the tablet is not short enough to trigger it), evaluation, baseline results, dictation with a speech model, and every Phase 3 flow behind a recording.

## Known issues and risks

Still-open items from Phase 3 (first guesses and gaps, not bugs):

- **P3.0 leftovers (2026-12-19).** (1) Old recurring-mistake memory items made from interview-content skills stay in the database and still show under Progress and Profile; only new ones are prevented. (2) The `interview_settings` DataStore file of earlier versions stays on the device until "Delete everything". (3) Delivery and Language have one drill each (`no_fillers`, `full_sentences`) plus the conversation, so a user who ranks them first sees the same few activities until P3.1 and P3.4 add more. (4) A new user is now walked through up to four starting-point drills (one per enabled area) before ranking takes over. (5) The daily budget is now a share-weighted average of the areas' preferred minutes, not a sum, so users who had 10 + 10 minutes now see 10. (6) Knowledge-library documents filed under "interview preparation" appear in the "other" folder.
- **P3.4 leftovers (2026-12-19).** (1) Targets, counts and change margins are first guesses (decision 102), not checked on real use. (2) AI-judged items cannot show a change in "since your last practice", because skill levels are stored only as of now. (3) "Skipped yesterday" is the plan rebuilt as of yesterday with today's models and priorities, an approximation. (4) The weekly review is shown whenever the baseline is 7 or more days old, not once a week. (5) A user whose baseline predates P3.4 gets items at once, but only recordings made after the baseline count, so current values start empty. (6) Pace and fillers have no regression watch of their own: a slip shows only through the item reopening. (7) Only items from the latest baseline exist; a repeat baseline replaces them.
- **P3.3 leftovers (2026-12-19).** (1) Consonant clusters and word-final consonants have no checked source and are not in the profiles or read-aloud checks. (2) The read-aloud check is a proxy: Whisper's language model often guesses the intended word, so it can miss real problems, and it is unproven on Indian English. (3) Rhythm has no flag and no reference range; the lens shows the user's own median and trend only. (4) The three profiles share most tendencies; the evidence is for Indian English, not each language. (5) AI-judged tendencies rely on the grammar skills being established, which needs several reviewed recordings. (6) Rhythm only exists for recordings analysed with the optional speech-timing model, from P3.3 on; older recordings have none. (7) Read-aloud results are not stored, so deleting a recording removes that reading.
- **P3.2 leftovers (2026-12-19).** (1) The story rubric has no golden set; its reliability on Gemma 4 E2B is unknown, and no story evaluation has run on a device. (2) A user whose active pack was Storytelling 1.0.0 falls back to Communication Mastery, because 1.0.0 is no longer shipped; assessments stored under 1.0.0 keep its five old keys, which belong to no area. (3) The baseline story task is now scored on the story rubric, so the baseline's AI list no longer gets general dimensions from that task (it needs a dimension in three answers). (4) The comparison margins (decision 96) are first guesses. (5) Home and the baseline results do not link to the story bank yet (P3.5). (6) Story drill and telling titles and prompts are English text in the domain, like the other drills.
- **P3.1 leftovers (2026-12-19).** (1) The report limits (5 fillers per 100 words, 170 and 105 wpm, band 3.5) are first guesses, not checked on real recordings (decision 93). (2) The baseline is not compared with an earlier one yet; that is P3.4 and P3.5. (3) The baseline needs the speech models (Whisper, VAD) and, for the AI opinion, the chat model; without the chat model only the measured list can appear. (4) Each AI review takes about 2.4 minutes on the Motorola, so the AI list can take 12 minutes or more for five answers. (5) A user can finish onboarding without answering the language question, so the native-language lens (P3.3) must handle "unanswered". (6) The first-language list is fixed at 20 languages plus "Not listed"; profiles exist only for Telugu, Hindi and Tamil (P3.3). (7) "Start a new baseline" begins a repeat; while it is under way the task list shows the repeat and the report keeps showing the last finished round.
- **Dictation (2026-12-19).** Not live: Whisper transcribes after the recording stops. A dictation is capped at two minutes. Names are often misheard. In chat, dictating makes the chat model reload for the next reply.
- **Home and Progress (P3.5).** Home shows at most three plan items (the Plan screen shows all); the Baseline-to-now card is on Overview only.
- **A resumed analysis has no live nudges (found 2026-12-19).** The nudges shown while a take was recorded are not in its marker, so a report made after the app was killed has none.
- **Typed answers were rated on articulation (found 2026-12-06, fixed 2026-12-19 by U2a).** Left over: skill observations of articulation already stored from typed answers before the fix still count towards the articulation skill; they were not deleted.
- **Spoken-answer evaluation is unreliable with Gemma 4 E2B (found 2026-12-06, partly fixed by decision 37).** Bad quotes are now dropped and a twice-failed output is a typed failure, but runaway output that breaks the JSON is not helped, and a first attempt failing is common; each attempt takes about 2.5 minutes. Planned: U2.
- **Behaviour changes from the 2026-12-08 code-quality pass, for the owner to confirm.** (1) A chat smoke test loads the model with the default `LlmConfig` (8192 context) through the residency manager, and it stays loaded until the idle timeout. (2) An interrupted document import resumes from the last batch of 16 passages. (3) Live recording frames are dropped, oldest first, if the screen falls 30 s behind; the saved file still has every sample. (4) List dates follow the device locale.

Engine, build and release:

- **Analysis does not survive process death (F18):** the app-wide scope dies with the process; surviving that would need WorkManager, not added.
- **Offline VAD forces cuts in speech over 5 s (found 2026-12-08, not changed).** The vendored `SileroVadModelConfig` defaults `maxSpeechDuration` to 5 s, and `SherpaVadEngine.segments` does not set it, so long speech may be split at short gaps. That can add spurious pauses and shorten breath groups in the post-recording analysis. The live path sets 600 s. Changing the offline value alters Phase 1 metrics, so it needs the owner's go-ahead and a device comparison.
- **Live coach thresholds are first guesses** (decision 50), and the syllable-rate proxy has only been tested on synthetic pulsed tones, not real speech.
- **Evaluation is slow:** one JSON-constrained evaluation takes about 2.4 minutes per item on Gemma 4 E2B / LiteRT-LM CPU (down from 12.7 minutes on llama.cpp). Users wait for feedback.
- **Do not use the LiteRT-LM GPU backend:** it silently ignores the JSON-schema constraint (verified 2026-11-20). CPU only.
- **`LiteRtLmEngine` acceptance test has one open content assertion:** on the rambling item of `DeviceEvaluationBenchmarkTest#testAcceptance_RamblingAndClearAnswersOnDevice`, the model left `problems` empty. Output was valid and on time; this is model reliability, not an engine bug.
- **`LlmConfig.contextTokens` default is 8192;** the change was made to stop truncated evaluation output and has not been separately device-verified as the cause of any fix.
- **Model downloads are redirected to CDN hosts outside the allow-list.** `ModelDownloader.validateUrl` checks only the first URL; `DownloadManager` follows redirects itself. Hugging Face files land on `us.aws.cdn.hf.co` (not covered by `*.huggingface.co`); GitHub release files land on `release-assets.githubusercontent.com` (covered). The M9 Task 6 host capture must record these; decide whether to add `hf.co` CDN hosts to the documented allow-list.
- **Lint crashes intermittently during `./gradlew build`.** First seen 2026-11-27; the immediate rerun and a full `--rerun-tasks` build both passed. **Recurred 2026-12-06:** `lintAnalyzeDebug` failed with "Unexpected failure during lint analysis of InterviewViewModel.kt (this is a bug in lint…)". The Kotlin analysis API threw `KotlinIllegalArgumentExceptionWithAttachments` resolving a function "from ANNOTATION_ARGUMENTS to BODY_RESOLVE" (`LLFirModuleLazyDeclarationResolver`), via `FirKotlinUastResolveProviderService.resolveSyntheticJavaPropertyAccessorCall`. That file was unchanged; another Gradle test run was going at the same time, and the build took 18 minutes. Likely AGP 9.0.1's lint against Kotlin 2.4 (the same version gap as the R8 note below). Workaround: rerun with no other Gradle process running. If it keeps happening, try a newer AGP/lint, or lint baseline/`checkReleaseBuilds` settings, as an owner-approved toolchain change.
- **R8 warns it cannot parse Kotlin 2.4 metadata** (AGP 9.0.1's bundled R8 predates Kotlin 2.4). Harmless while the app uses no Kotlin reflection and release builds are not obfuscated; recheck if `kotlin-reflect` is ever added or AGP is upgraded.
- **Release builds are signed with the local debug key** (`app/build.gradle.kts`) so the test APK installs anywhere. Fine for personal use (owner decision Q3); replace with a real keystore before any public distribution.
- **Native libraries are not 16 KB page-aligned.** On Android 17 the debug build shows a system "Android app compatibility" dialog at launch listing `libsherpa-onnx-jni`, `libonnxruntime`, `libggml*`, `libllama*`, `libassistant_llm`, `liblitertlm_jni`, `libsqlcipher`, `libdatastore_shared_counter` and `libandroidx.graphics.path`. Seen 2026-12-06; predates M10; the app ran normally after dismissing it. A fix needs an NDK/linker change for the project's own libraries (`-Wl,-z,max-page-size=16384`) and aligned releases of the third-party ones. That is a toolchain change for the owner to approve.

## How the work is organised

Decisions go in ARCHITECTURE.md section 17 (the latest is 107, dictation) and, for owner choices, in the table below.

## How to build the test APK

```
./gradlew :app:assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (about 80 MB). Installs on Android 10+ (minSdk 29) phones with 64-bit ARM CPUs (arm64-v8a; release builds leave out x86_64, which only emulators use — emulators should use the debug build). Native libraries are stored uncompressed (Android's default); compressing them would roughly halve the APK file but use more space after install. Running the chat model needs about 3.1 GB of free RAM (8 GB phones recommended).

## Owner decisions

| # | Question | Answer |
|---|----------|--------|
| Q1 | Benchmark target phone | An 8 GB arm64 phone (the Motorola Edge 60 Pro was used, then retired 2026-12-08; the tablet XT2571-1 for automated runs) |
| Q2 | Network access | Allowed for model download only |
| Q3 | Commercial distribution | No, personal use only |
| Q4 | Language | English only |
| — | Chat model | Gemma 4 E2B Instruct via LiteRT-LM, CPU backend (2026-11-20) |
| — | Brand | Plum (2026-11-27); name Vaagmi (2026-12-12) |
| — | Product | Communication coach, interviews removed (2026-12-19, Phase 3 D1 to D10) |
| — | Phase 4 | Approved 2026-12-19 from the owner's UX audit and redesign documents (copies in `docs/ux/`); X1 to X6 accepted as written. U0 scope for the first tablet session: install and screens only, no model download |

## Decisions made during implementation

| Date | Decision | Why |
|------|----------|-----|
| 2026-12-19 | Remaining Phase 4 work planned as 30 ordered tasks; owner accepted Y1 to Y7, changing Y1 to keep recording in the background (foreground service) | Owner asked for the whole plan before more code |
| 2026-12-19 | PLAN.md and PROGRESS.md cut down to current work; old plans and logs archived in `docs/archive/` | Both files had grown to about 1,300 lines, mostly removed interview features and finished-task tracking |
| 2026-11-27 | Model downloads owned by an app-scoped `ModelInstaller` behind a `DownloadClient` seam; the model row is written before the smoke test | Downloads were lost when the screen closed or the smoke test killed the process |
| 2026-11-27 | Built-in pack description text edited without a version bump | Description is display-only and built-ins are re-read from assets each launch; a bump would orphan the active-pack pointer and stored assessments |
| 2026-11-27 | Release builds signed with the debug key | Personal-use test distribution (Q3) |
| 2026-11-27 | Catalog entries may list several files (`files`), installed together as a folder | Whisper ships as encoder, decoder and token list |
| 2026-11-27 | Release builds: R8 shrinking on, obfuscation off; arm64 only; `libmtmd.so` not packaged; `app` pins the NDK so native libraries are stripped | APK 326 MB to 80 MB. No obfuscation keeps enum names stored in the database, JNI lookups and stack traces safe |

## Next step

1. U0 part 2 needs the tablet and the owner (device walk-through with models), so it stays *pending device verification*; continue with U1a, onboarding survives a restart (PLAN.md step 11).
2. **When models can be installed on the tablet:** U0 part 2, the flows that need models and a voice, plus the pending list above.
