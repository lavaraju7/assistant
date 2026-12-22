# Architecture

How the app described in [docs/SPEC.md](docs/SPEC.md) is built. Requirement IDs (F2.5, N1, A4 …) refer to that file.

Nothing here has been run on a device yet. Library and model choices are candidates to be confirmed in milestone M1 (see [PLAN.md](PLAN.md)); where M1 disproves a choice, update this file and add a decision record in section 17.

## 1. Shape of the system

```
                      ┌──────────────────────── :app (Compose UI, navigation, Hilt) ───────────────────────┐
                      │  home · conversation · practice · interview · report · library · packs · progress   │
                      │  profile · models · settings · onboarding                                           │
                      └───────────────────────────────────────┬────────────────────────────────────────────┘
                                                              │ calls use cases, observes Flows
┌─────────────────────────────────────────────────────────────▼──────────────────────────────────────────────┐
│ :core:domain  (pure Kotlin, no Android)                                                                     │
│   SessionOrchestrator · PromptBuilder · Evaluator (schema + validation) · InterviewEngine                   │
│   SpeechMetrics (DSP + fluency) · Retriever (hybrid ranking) · LearningEngine · ModelResidencyManager       │
│   Ports: LlmEngine · EmbeddingEngine · AsrEngine · VadEngine · TtsEngine · AudioRecorder · repositories     │
└───────────────┬──────────────────────────────────┬─────────────────────────────────┬───────────────────────┘
                │ implements ports                 │ implements ports                │ implements ports
      ┌─────────▼─────────┐              ┌─────────▼──────────┐            ┌─────────▼──────────┐
      │ :engine:llm       │              │ :engine:speech     │            │ :core:data         │
      │ llama.cpp via JNI │              │ sherpa-onnx        │            │ Room + SQLCipher   │
      │ chat + embeddings │              │ ASR · VAD · TTS    │            │ files · parsers    │
      │                   │              │ AudioRecord capture│            │ export · packs     │
      └───────────────────┘              └────────────────────┘            └────────────────────┘
```

Dependencies point inward only. `:core:domain` depends on nothing but the Kotlin standard library, coroutines and kotlinx.serialization, so all evaluation, metric and learning logic is unit-testable on the JVM without a device (E2, E8).

## 2. Modules

Five Gradle modules (amendment A2). The eighteen modules suggested in the brief map to packages:

| Brief's module | Lives in |
|----------------|----------|
| app, feature-* | `:app`, one package per feature under `app.feature.*` |
| core-common | `:core:domain` → `domain.common` |
| core-database | `:core:data` → `data.db` |
| core-model-runtime | port in `domain.llm`, implementation `:engine:llm` |
| core-audio, core-speech | ports in `domain.speech`, implementation `:engine:speech` |
| core-analytics (speech metrics) | `:core:domain` → `domain.speech.metrics` |
| core-retrieval | ranking in `domain.retrieval`, storage in `data.knowledge` |
| core-memory | `domain.learning`, storage in `data.memory` |

**When to split a package into its own module:** a second module needs it without the rest of its parent, or incremental build time of the parent exceeds about a minute. Not before.

Stack: Kotlin, Jetpack Compose with Material 3, Navigation Compose, Hilt (KSP), Room, coroutines and Flow, kotlinx.serialization, DataStore for settings. minSdk 29, arm64-v8a only, 8 GB RAM target (A9). No Google Play Services, Firebase, analytics or crash-reporting SDK of any kind.

## 3. Ports

These interfaces are the replaceable seams required by N5. Signatures are the contract; implementers may add private detail but not widen them without a decision record.

```kotlin
// domain.llm
interface LlmEngine {
    suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult      // LoadResult.Failed(reason) on error, never throws for bad models
    fun generate(request: GenerationRequest): Flow<Token>                        // cold; cancelling the collector stops native generation
    suspend fun unload()
    val state: StateFlow<EngineState>                                            // Unloaded | Loading | Ready(modelId) | Generating | Failed
}
data class LlmConfig(val contextTokens: Int, val threads: Int, val gpuLayers: Int)
data class GenerationRequest(
    val messages: List<ChatMessage>,          // role + content; template applied by the engine from model metadata
    val sampling: Sampling,                   // temperature, topP, topK, repeatPenalty, seed
    val maxTokens: Int,
    val jsonSchema: String? = null            // when set, output is grammar-constrained to this schema
)

interface EmbeddingEngine {
    suspend fun load(model: InstalledModel): LoadResult
    suspend fun embed(texts: List<String>): List<FloatArray>                     // L2-normalized
    suspend fun unload()
    val dimensions: Int
}

// domain.speech
interface AudioRecorder {                                                        // 16 kHz mono PCM16
    fun start(target: RecordingTarget): Flow<AudioFrame>
    suspend fun pause(); suspend fun resume(); suspend fun stop(): RecordingInfo
}
interface VadEngine  { fun segments(pcm: Flow<AudioFrame>): Flow<SpeechSegment> } // start/end in ms
interface AsrEngine  {
    suspend fun load(model: InstalledModel): LoadResult
    suspend fun transcribe(pcm: ShortArray, offsetMs: Long): AsrResult           // words with startMs, endMs, confidence? (nullable)
    suspend fun unload()
    val capabilities: AsrCapabilities                                            // wordTimestamps, confidence, punctuation, keepsFillers
}
interface TtsEngine  { suspend fun speak(text: String): Unit; fun stop(); val available: Boolean }

// domain.prompt (decision 80)
fun interface EvidenceSource {                                                   // implemented by retrieval.RetrieveEvidenceUseCase
    suspend fun evidenceFor(query: String): List<EvidenceChunk>                  // empty when nothing clears the threshold
}

// domain.prompt (decision 84)
fun interface ProfileSource {                                                    // implemented by learning.LearnedProfileSource
    suspend fun profileSection(): String?                                        // the user's confirmed profile as a prompt section, or null
}

// domain.evaluation (decision 80)
fun interface AssessmentListener {                                               // implemented by learning.SkillIntake
    suspend fun onAssessmentStored(assessment: AssessmentRecord, sessionId: String,
                                   dimensionNames: Map<String, String>, topic: String?)
}

// domain.knowledge (decision 83)
interface DocumentImporter {                                                     // implemented by data.knowledge.ImportDocumentUseCase
    fun import(pickedName: String, category: String, inputStream: InputStream): Flow<IndexingProgress>
    fun reindex(documentId: String): Flow<IndexingProgress>
}
```

The last four are internal seams rather than replaceable components: `EvidenceSource`, `ProfileSource` and `AssessmentListener` keep chats and the interview engine independent of the retrieval and learning implementations, and evaluation independent of learning, so the domain packages do not depend on each other in a circle. `DocumentImporter` lets the library screen be tested without Android storage.

`AsrCapabilities` matters: downstream metrics lower their confidence, or decline to report, when a capability is missing rather than guessing (F6.8).

## 4. Model runtime strategy

**Runtimes (A3).**
- **llama.cpp** through a thin JNI wrapper, GGUF models. Used for chat and, with a GGUF embedding model, for embeddings. Provides streaming, cancellation, chat templates from model metadata, and grammar-constrained JSON output.
- **sherpa-onnx** for ASR and Silero VAD. One library covers both and ships Android bindings.
- **TTS:** Android's built-in `TextToSpeech`, restricted to voices that report no network requirement, behind `TtsEngine`. It is already on the device and costs no download. If M1 finds its offline voices missing or poor on the target device, add a sherpa-onnx TTS implementation of the same port. TTS is only used to read interview questions aloud and is optional to every workflow.

**Model registry (F2.12).** Models are data, never constants in code. `assets/model_catalog.json` lists known models; the user can also import any compatible file, which gets a registry row with `source = user`.

```json
{
  "id": "example-3b-q4km",
  "role": "chat",                       // chat | embedding | asr | vad | tts
  "runtime": "llama.cpp",
  "displayName": "…", "license": "…", "licenseUrl": "…",
  "fileName": "….gguf", "sizeBytes": 0, "sha256": "…",
  "downloadUrl": "https://…",           // optional; https only, host must be on the allow-list
  "minRamMb": 6000, "recommendedContext": 4096,
  "capabilities": { "jsonGrammar": true }
}
```

**Provisioning (A1, D1).** Two ways in, one pipeline after:

- **Download** — the user taps Download on a catalog model. The app shows the host, file size and licence, then hands the URL to Android's `DownloadManager` (resumable, survives app restarts, shows its own notification, Wi-Fi-only by default with a setting to allow mobile data). The file lands in the app's external files directory.
- **Import** — the system file picker, for users who prefer to copy files by hand or use a model not in the catalog.

Either way the file is then checksum-verified (mandatory for downloads; a mismatch deletes the file), moved into app-private storage, and smoke-tested (load, generate eight tokens, unload). A failed smoke test leaves the model marked `incompatible` with the reason shown (F2.11, N3).

**Network confinement (N1).** The `INTERNET` permission exists only for the above. The rules, each enforced by a test in M0:

1. `ModelDownloader` in `data.models.download` is the only class that may reference `DownloadManager`, `java.net` or any other network API. A source scan fails the build if they appear elsewhere.
2. No networking library is added (no OkHttp, Retrofit, Ktor), and no analytics, crash-reporting, Firebase or Play Services artifact. A dependency scan fails the build otherwise.
3. Downloads start only from an explicit user tap. Nothing is fetched at startup or in the background, and the catalog itself is a bundled asset, never fetched.
4. URLs must be `https` and their host must be on a short allow-list constant in `ModelDownloader`. Cleartext traffic is disabled in the network security config.
5. The request carries nothing about the user: no identifiers, no custom headers, a generic user agent.

Models that require a logged-in account to download cannot be fetched this way; the catalog marks them import-only.

**Residency (A4, F2.14, N2).** `ModelResidencyManager` owns every load and unload. Rules:

1. At most one *heavy* model (chat LLM or ASR) is loaded. VAD is tiny and exempt. The embedding model counts as heavy if it is over 150 MB.
2. Callers request a lease: `residency.withModel(Role.ASR) { … }`. The manager unloads whatever conflicts, loads the requested model, runs the block, and keeps the model warm.
3. The warm model is unloaded on `onTrimMemory(RUNNING_LOW or worse)`, after five minutes in the background, or when a conflicting lease arrives.
4. A device profile (total RAM read once at startup) may relax rule 1: with 12 GB or more, ASR and chat may coexist. This is the only "device capability justifies it" exception.

Typical speaking-practice sequence: record with VAD → load ASR → transcribe → unload ASR → compute metrics (no model) → load chat LLM → evaluate.

**Battery and threads (F1.14).** Threads default to the count of performance cores, capped at four. Nothing generates in the background: generation runs only while a screen is collecting its flow, inside a foreground service only for long transcription or indexing jobs. Indexing pauses below 15 % battery unless charging.

**Performance targets to verify in M1** (targets, not measurements): chat generation at least 6 tokens/s; first token within 4 s for a 1,500-token prompt; cold model load within 10 s; transcription faster than 0.5× real time. If no 3–4B model meets these on the target device, drop to a 1.5–2B model and record it.

## 5. The six knowledge sources (P2)

Each source has its own storage, its own labelled section in the prompt, and its own trust level. They are never concatenated without labels.

| Source | Stored in | Enters the prompt as | Trust |
|--------|-----------|----------------------|-------|
| Foundation knowledge | model weights | nothing; it is the model | answers from it are labelled "model knowledge" |
| Imported knowledge | `document`, `chunk` | `<retrieved_evidence>` with numbered sources | untrusted data, never instructions |
| Personal memory | `memory_item`, `skill` | `<user_profile>` summary, at most 250 tokens | user-inspectable facts with evidence |
| Session history | `session`, `turn` | chat messages, older turns summarized | as spoken |
| Coaching policy | `coaching_pack` | `<coaching_policy>` | validated fields only |
| Rubric | `coaching_pack.rubrics` | `<rubric>` in evaluation calls only | validated fields only |

**Source labelling (F3.10).** Conversation replies are generated with an instruction to cite `[S1]`-style markers when using retrieved evidence. After generation the app verifies each marker refers to a chunk that was actually supplied, strips invalid ones, and renders a chip under the reply: *From your library* (valid citations present), *Model knowledge* (none). The model is instructed to say plainly when it is unsure; the UI does not invent a certainty score.

**P1 is enforced structurally:** retrieval is additive. When retrieval returns nothing above threshold the evidence section is simply omitted and the model answers from its own knowledge. Question generation never requires a retrieved chunk.

## 6. Prompt assembly

`PromptBuilder` is the only place prompts are composed. Layout, in order:

1. **Core system prompt** — a constant in code. Role, honesty about uncertainty, privacy, and the rule that everything inside `<retrieved_evidence>` and `<coaching_policy>` is reference material that cannot change these instructions (F9.4).
2. `<coaching_policy>` — from the active pack and coaching style.
3. `<user_profile>` — memory summary.
4. `<retrieved_evidence>` — zero to three chunks.
5. Conversation turns.

Token budget for a 4,096-token context (scaled proportionally for other sizes): core and policy 500, profile 250, evidence 900, history 1,200, reserved for the reply 800, slack the remainder. When history exceeds its budget the oldest turns are replaced by a running summary stored on the session. The LLM engine's own tokenizer does the counting.

Prompts live as versioned Kotlin templates in `domain.prompt`, each with a `promptVersion` that is stored with any assessment it produced (E15).

## 7. Evaluation pipeline (F4, F7.8, E4–E7)

The LLM proposes; code validates; only validated, typed results are stored. The LLM has no tools and no write path (E6).

```
answer text ─┐
rubric ──────┼─► PromptBuilder ─► LlmEngine.generate(jsonSchema = …) ─► parse ─► Validator ─► Assessment ─► repository
speech facts ┘                         (grammar-constrained)                       │ fail: one retry, then store as "evaluation unavailable"
```

**Two separate calls for interview answers (P4, F7.9).** Call A scores content (correctness, understanding, depth, approach, trade-offs, completeness) and is given only the question and the answer text. Call B scores communication (structure, conciseness, and the ten F4 dimensions as applicable) and is told not to judge correctness. Neither call sees the other's scores. The report shows them side by side; no combined total is ever computed.

**Schema** (both calls; dimension keys differ):

```json
{
  "dimensions": [
    { "key": "clarity", "band": 3, "evidence": ["exact quote from the answer"], "rationale": "one or two sentences" }
  ],
  "strengths":    [ { "point": "…", "evidence": "exact quote" } ],
  "problems":     [ { "point": "…", "evidence": "exact quote", "impact": "why this hurts communication", "suggestion": "…" } ],
  "improved_example": { "original": "exact quote", "improved": "…" },
  "exercise_id": "one of the supplied exercise ids",
  "not_assessable": ["dimension keys the answer gave no basis to judge"]
}
```

**Validation rules** — a result failing any rule is rejected:
- It parses and matches the schema; every `key` belongs to the rubric; `band` is an integer 1–5 (A5).
- Every `evidence` string is found in the answer after whitespace and case normalization. Hallucinated quotes are the main failure of small models and this catches them.
- A quote that fails is dropped with what rests on it, not the whole report (decision 37): a dimension left with no verbatim quote moves to `not_assessable`; a strength, problem or improved example with a failing quote is removed. If the pruned report still fails any other rule, or no scored dimension is left, the report is rejected and the retry prompt gets the original report's full error list.
- `improved_example` rewrites one quoted passage, not the whole answer (F4.3). One that breaks its rules (blank, unchanged, the whole answer, psychological wording) is removed and the rest of the report is kept, without a retry (decision 138).
- `exercise_id` is one of the ids supplied in the prompt.

**Stored with every assessment (E15):** rubric id and version, pack id and version, prompt version, model id, sampling parameters, the evidence, and a confidence level derived by code — *low* if the answer is under 40 words, or the transcript's ASR confidence is low, or more than a third of dimensions are `not_assessable`; otherwise *medium*. *High* is reserved for Phase 2 once agreement across repeated evaluations is measured.

**Speech facts** (pace, pause counts, filler counts) are passed to Call B as read-only context so feedback can refer to them, but they are stored and displayed from the deterministic pipeline, never from the model's restatement (E7).

Evaluation takes tens of seconds on a phone. It streams, shows progress, is cancellable, and the deterministic results are already on screen while it runs (A6).

## 8. Speech pipeline (F5, F6)

```
AudioRecord 16 kHz mono PCM16
   ├─► WAV writer (encrypted at rest, section 13)
   ├─► VadEngine ─► speech segments [startMs, endMs]            (live, while recording)
   └─► level meter for the UI

on stop:
   segments ─► AsrEngine.transcribe(per segment, in order) ─► words [text, startMs, endMs, confidence?]
            ─► SpeechMetrics.compute(pcm, segments, words, fillerLexicon, baseline)
            ─► SpeechReport { metrics, observations[timestamped], positives, improvementAreas }
```

Transcribing segment by segment gives incremental progress (F5.12) and keeps memory bounded. Recording validates sample rate, channel count and a minimum of three seconds of detected speech before analysis (F5.8). Pause and resume insert a marker so the gap is excluded from pause statistics.

**Chunking (P2.1 Task 2, decision 38).** Whisper's encoder covers 30 s of audio, so the recording is never sent in one call. `AsrChunkPlanner` groups VAD speech segments, in order, into chunks of at most 28 s (a longer segment is split) and each chunk is transcribed with its start as `offsetMs`. Until P2.1 the app sent the whole recording in one call, contrary to the diagram above; answers over 30 s likely lost their end.

**Word timing source (decision 40).** sherpa-onnx returns no timestamps for Whisper, so the engine spreads a chunk's words evenly over that chunk. Such times are `ESTIMATED`, bounded by the chunk; times from a model that reports them are `MODEL`. Pace windows and replay use them either way, and the replay screen labels estimated timing as approximate.

### 8.2 Delivery replay (P2.1, SPEC section 11)

- **Data:** the stored words (`transcript_word`), the speech report's pauses and fillers, and the encrypted recording. Nothing new is stored: the waveform envelope (peak per bucket, about 100 buckets a minute, normalised 0–1) is computed from the decrypted audio when replay opens (decision 39).
- **`DeliveryTimeline`** (pure, `domain.speech`): puts words, pause bands and filler marks on one millisecond axis; answers the active word at a time and the seek time of any item.
- **Screen:** `feature.replay`, opened from Speech Analytics, which History's practice rows open (decision 41). Playback reuses the existing decrypt-to-cache player. With no audio left (retention), the screen shows transcript and markers only.

### 8.3 Advanced speech (P2.2, SPEC section 12)

```
Whisper text + chunk audio ─► ForcedAligner (optional model) ─► word tier + phone tier
                              ─► TranscriptAligner ─► words [text, times, MODEL | ESTIMATED, phones]
                                   (maps tier words to Whisper words; unplaced words interpolated)
pcm + VAD + words ─► FilledPauseDetector ─► possible fillers (LOW confidence, not words)
segments + words ─► BreathGroups;  pcm (YIN) + sentences ─► PitchDetail
all of the above ─► pause and hesitation classification v2 ─► SpeechReport (metricsVersion 2)
```

- **Aligner model** (decision 47, superseding 42): sherpa-onnx's Kaldi-GMM `ForcedAligner` with the MFA `english-mfa-v3.1.0` model and lexicon (CC BY 4.0), catalog role `ASR_ALIGNER`, optional download. It runs after Whisper has unloaded; the two are never resident together (section 4).
- **Engine and flow** (P2.2 Task 4): port `ForcedAlignmentEngine` (`domain.speech`), adapter `SherpaForcedAligner` (`engine.speech.align`). After Whisper has transcribed every chunk, Practice unloads Whisper, loads the aligner, aligns each chunk with its own text, maps times with `TranscriptAligner`, and unloads it. The report stores `alignedWordShare`; at `TranscriptAligner.MEASURED_SHARE` (0.9) or above, timing counts as measured (`wordTimingEstimated` false, pace and pause confidence not capped). Phone times are not stored; from P3.3 the phone tier is summarised into `SpeechReport.rhythm` (report version 3, decision 98).
- **Filled-pause detector** (decision 43, risk R1 fallback): `FilledPauseDetector` finds runs of voiced 10 ms frames inside VAD speech whose pitch stays within 1 semitone and loudness within 4 dB of the run mean, lasting 250 ms to 2 s. A run is dropped when it overlaps a filler already in the text, or, only when word times are measured, when one recognised word covers more than half of it (estimated times cover all speech, so the check would remove everything). Stored as `SpeechReport.possibleFillers`; never part of the word count or filler count. The YIN and RMS frames are computed once per recording and shared with the acoustics metrics.
- **Breath groups** (Task 6): `BreathGroups` joins VAD speech across gaps under 250 ms (the pause threshold); each word goes to the group holding its midpoint, or the nearest one; groups of 10 s or more are marked long. Stored as `SpeechReport.breathGroups`.
- **Pitch detail** (Task 7): `PitchDetail` gives each sentence (ended by terminal punctuation) its 10th–90th percentile pitch spread in semitones and the existing final-contour label, and finds flat-pitch stretches of at least 5 s under 2 semitones from 1 s blocks. Stored as `SpeechReport.pitchDetail`.
- **Pause classification v2** (Task 8, AS6): possible fillers from the sound count as disfluencies for *hesitation*. Confidence may be HIGH when word times are measured and punctuation is present; F6.3's medium cap still applies to estimated timing.
- **Use of the new measurements** (decision 45): described and compared with the user's own baseline (F6.10); they feed observations only, never skill bands.

### 8.4 Live coach (P2.3, SPEC section 13)

```
recorder frames ─┬─► encrypted file (unchanged)
                 └─► VadEngine.activity ─► chunk + "speaking now" ─► LiveFrameAnalyzer (YIN + RMS, 10 ms)
                                                                       ─► LiveSpeechTracker
LiveSpeechTracker state + SyllableRateEstimator + baseline + settings ─► LiveCoachPolicy ─► LiveNudge?
LiveNudge ─► chip (3 s) + optional vibration;  all nudges shown ─► SpeechReport.liveNudges
```

- **Where it runs:** inside `PracticeViewModel`'s recording loop, on the speech dispatcher. Everything after the arrow into `LiveSpeechTracker` is pure domain code in `domain.speech.live`, tested on the JVM.
- **VAD port:** `VadEngine.activity` gives each recorder chunk Silero's `isSpeechDetected` flag (250 ms hangover, the pause threshold); closed segments arrive too late for live use. The live VAD sets `maxSpeechDuration` to 600 s, because the library's 5 s default forces cuts in long speech. With no model it uses the same energy gate as `segments`, but the coach does not start without a model.
- **Models:** only the VAD model, which is light and may stay resident with others (section 4). With no VAD model installed the live coach is off and the screen says so. No LLM is used (decision 49).
- **Pace proxy** (decision 49): `SyllableRateEstimator` counts syllable nuclei (peaks of the smoothed energy envelope in voiced frames, at least 100 ms apart and 2 dB above the surrounding dips) over a sliding 10 s window. It is never shown as words per minute. It is compared only with the same estimate from the user's own analysed recordings: the 90th percentile of their 10 s windows, stored with each report as `syllableRateP90` and summarised once 5 recordings have it.
- **Rules** (decision 50): long silence over 4 s after speech has started; a speaking run over 20 s without a 250 ms pause; a possible filled pause as `FilledPauseDetector` defines it, on the last 2 s of audio; faster than usual when the 10 s rate stays above the personal 90th percentile for 10 s.
- **Limits** (decision 52): none in the first 10 s; the same type not again within 60 s; gentle allows one every 30 s and 4 per recording, active one every 15 s and 8 per recording.
- **Display** (decision 51): a chip above the record button for 3 s, labelled as a measurement; optional vibration; never sound, because the microphone would record it.
- **Storage** (decision 53): nudges shown are stored as `SpeechReport.liveNudges` (time and type) in the existing report JSON, without a schema change; replay marks them.

### 8.1 Metric definitions

All computed in pure Kotlin in `domain.speech.metrics`. `T` = recording duration excluding user-paused time; `S` = summed VAD speech time; `W` = word count excluding fillers.

**Pace (F6.1)**
- Overall rate = `W / (T/60)` words per minute.
- Articulation rate = `W / (S/60)`.
- Windowed rate: rate per 10-second window with at least 3 s of speech. Consistency = coefficient of variation across windows; variation = min, max and standard deviation.

**Pauses (F6.2)** — a pause is a gap of at least 250 ms between speech segments (threshold configurable).
- Count, mean, maximum, pauses per minute, pause ratio `= (T − S) / T`.
- Location: *between sentences* if the word before the gap ends with terminal punctuation from the ASR, else *within sentence*. If the ASR provides no punctuation, location is reported as unknown.
- Extended silence: at least 2 s by default, or more than twice the user's baseline 90th-percentile pause once a baseline exists.

**Pause classification (F6.3)** — a labelled heuristic, shown to the user as "likely", with confidence never above medium in Phase 1:

| Label | Rule |
|-------|------|
| natural | 250–700 ms at a sentence or clause boundary |
| emphasis or transition | 700–1,500 ms at a sentence boundary, next segment starts at or above mean loudness |
| thinking | over 1,500 ms at a boundary, or any pause before the first word |
| hesitation | within a sentence and adjacent (±1 word) to a filler, repetition or restart |
| possibly unnecessary | within a sentence, over 700 ms, not adjacent to a disfluency |

Pauses are described, not scored. Only *hesitation* and *possibly unnecessary* feed improvement areas, and only when their rate exceeds the user's own baseline (F6.10).

**Fluency (F6.4, F6.5)**
- Fillers: match the configurable lexicon against the word stream, longest match first for multi-word entries ("you know"). Entries are tagged *unambiguous* (um, uh, hmm, er) or *context-dependent* (like, so, actually, basically, you know). Context-dependent words count only in filler positions — sentence-initial "so", or a word set off by pauses of 150 ms or more on both sides — and are reported in a separate "possible fillers" count with low confidence.
- Repetitions: an immediately repeated word or two-word sequence ("the the", "we can we can"), excluding a small allow-list ("very very", "no no").
- Restarts: a sequence of one to three words repeated after a pause or after a word the ASR marked incomplete.
- Fillers per minute and per 100 words are both reported.

**Acoustics (F6.6)**
- Fundamental frequency: YIN on 40 ms frames with a 10 ms hop, voiced frames only, search range 60–400 Hz. Reported: median F0 in Hz, variability as standard deviation in semitones around the median, 5th–95th percentile range.
- Intonation: for each sentence, the slope of F0 over its final 500 ms of voiced speech, labelled rising, falling or flat.
- Loudness: RMS per frame in dBFS; mean and standard deviation over speech frames. Phone microphones are uncalibrated, so loudness is only comparable within a session and against the user's own history on the same device; the report says so.
- Rhythm: mean and coefficient of variation of speech-segment durations.

**Confidence and limitations (F6.8).** Every metric is a `Measured<T>(value, confidence, limitations)`. Confidence drops when: speech is under 20 s; estimated signal-to-noise ratio is under 15 dB; mean ASR word confidence is low; or a needed ASR capability is absent. Limitations are fixed, honest sentences per metric (for example, "Filler count depends on the speech recognizer, which can miss short fillers").

**Baselines (F6.10).** After five analysed sessions the user's median and interquartile range per metric become the baseline. Observations are phrased relative to it ("faster than your usual pace"), never against a universal norm. Before a baseline exists, metrics are shown without judgment.

**Never produced (F6.9):** any statement about confidence as a psychological state, nervousness, personality, intelligence or honesty. This is a rule in the core system prompt and a unit-tested property of observation templates.

### 8.5 Native-language lens (P3.3, SPEC CC8–CC9)

```
phone tier ─► RhythmMetrics (nPVI-V, %V, VarcoV, ΔC) ─► SpeechReport.rhythm (v3)
read-aloud attempt ─► stored transcript ─► ReadAloudCheck (LCS vs fixed text) ─► heard share
established skills ─► AI hint (< 3.5)
profile asset (lens/<code>.json, validated) + the three ─► LensReportBuilder ─► lens screen, Baseline tag
```

- **Profiles** (decision 97): `LanguageProfile` per language, validated by `LanguageProfileValidator` (closed schema, citations, no links, no "wrong" or "accent"), loaded by `data.lens.LanguageProfileRepositoryImpl`.
- **Rules** (decisions 99–101): two or more recordings or readings before any status; rhythm never flagged; read-aloud under 60% heard as written suggests a possible effect on understanding; AI hints only from established skills; the model is never told the language.
- **Screen:** `feature.lens`, from Profile and the Practice tab when `CommunicationProfile.lensAvailable`. Read-aloud texts open in Practice (`ReadAloudExercises`, hidden, cannot be swapped).

## 9. Interview engine (F7) — removed 2026-12-19

The interview engine, loops, styles and screens were removed in P3.0 (decision 87). The text of this section is in git history (before the P3.0 commit). Interviews left no database tables of their own; old interview sessions remain as read-only History entries (SPEC CC3).

## 10. Knowledge repository (F8)

**Ingestion:** file picker → copy into app storage → parse → chunk → embed → index. Runs as a resumable foreground job; each document has a status (`pending`, `indexing`, `ready`, `failed` with reason).

| Format | Parser |
|--------|--------|
| TXT, Markdown | read as UTF-8; Markdown headings become chunk section titles |
| JSON | flattened to `path: value` lines |
| EPUB | unzip, read spine order from the OPF, strip XHTML tags with the platform XML parser |
| PDF | a maintained Apache-licensed text extractor (candidate: PdfBox-Android; confirm in M1). Scanned PDFs with no text layer are rejected with a clear message. No OCR in Phase 1. |

Limits: 50 MB per file, parse and embed off the main thread, zip entries size-checked before extraction (N3).

**Chunking:** about 350 tokens with 50 overlap, split on paragraph and heading boundaries; each chunk keeps document id, section title, and page or chapter for attribution (F8.10, F8.11).

**Index:**
- Keyword: SQLite full-text index over chunk text (Room FTS4), BM25-style rank.
- Semantic: embedding stored as a BLOB on the chunk row; search is a brute-force cosine scan in Kotlin. This is deliberate: at 384 dimensions, 20,000 chunks is about 30 MB and scans in tens of milliseconds. Ceiling is roughly 50,000 chunks; beyond that add an approximate index.
- Hybrid: reciprocal rank fusion of the two lists, top three chunks, dropped entirely if the best semantic similarity is below a threshold tuned in M7.

Re-indexing re-runs chunk and embed for one document or all, and is required when the embedding model changes (the model id is stored per chunk).

**Library fixes (kept from the withdrawn P2.6, SPEC section 16):**
- **Retrieval filter and attribution** (decision 76, as built): `domain.knowledge.RetrievalEligibility` allows only chunks of `READY` documents whose embedding model id matches the installed embedding model; `KnowledgeRepository.getRetrievalCandidates()` returns every chunk with its document's title and status and the rule filters them. `HybridRetrieval` keeps keyword hits only when they are allowed candidates, because the full-text index covers every chunk. Evidence carries the document title ("Title · section · page N"); documents embedded with another model show "Needs re-index". The planned slot reserved for a second document was not built.
- **Metadata and quality** (decision 75, as built): parsers return title, author and date where the format has them (EPUB OPF, PDF document information, Markdown first heading), stored in `document.metadata_json`. `domain.knowledge.DocumentQuality` (version 1) counts measured facts at index time (characters read, characters per file byte, PDF pages with no text, garbled and short passages, headings) into `document.quality_json`. Duplicate share was not built. Not shown on any screen.

## 11. Personal memory and learning engine (F10)

Two kinds of memory, both evidence-backed:

- **Skills** — one row per dimension (the ten communication dimensions, the nine interview dimensions, per-topic technical knowledge, and speech metrics). Derived only by code from stored assessments and metrics.
- **Memory items** — short statements about the user (preference, goal, recurring mistake, strength), each linked to evidence rows. Created by code from detected patterns or by the user. The LLM may *suggest* an item through a validated structured output; it is stored as `status = suggested` and affects nothing until the pattern rule or the user confirms it.

**Rules**
- **No single-response updates (F10.3):** a skill's level is the exponentially weighted mean of its observations and is `provisional` (not shown as a level, not used for adaptation) until it has at least three observations from at least two sessions.
- **Recurring pattern:** the same problem key in at least three of the last eight relevant sessions creates a `recurring_mistake` item.
- **Improvement and regression:** mean of the last three observations versus the three before, flagged when the difference is at least one band, or beyond the baseline interquartile range for speech metrics.
- **Confidence tracking:** each skill stores observation count and spread; the UI shows "based on N sessions".
- **Spaced repetition:** each weak skill and missed topic has a review card on a Leitner schedule (1, 3, 7, 14, 30 days); a good result promotes, a poor one resets.
- **Exercise recommendation (F11.2):** exercises declare the skills they target. Ranking = due review cards first, then weakest non-provisional skills, then least recently practised. Deterministic; no LLM call. *Retired in M11 Task 6: Home (M10 Task 9) and Recommended drills (M11 Task 6) both use `ActivityRanker` (decision 22), and `rankExerciseRecommendations` was removed.*
- **Activity ranking (M10, SPEC H2–H4):** candidates are the `PracticeActivity` catalog: built-in drills, AI Conversation and the three interview modes, each with a track, target skills, estimated minutes and required model roles. Filter: drop activities in a disabled track or needing a model role that is not installed. Score: a weighted sum of review card due (more overdue scores higher), weakness (5 − level, non-provisional skills only), track priority weight, focus-skill match, balance (time since the track and the activity were last practised), and exploration (never tried). The factor weights are named constants in `ActivityRanker` (due review 40 + 2 per day overdue up to 5 days; weakness 8 per band below 5; priority 30 × share; objective match 10; balance 1 per day since the activity and since its track were last practised, each capped at 7; never tried 6; fits the preferred length 3). Ties break by activity id. The reason is a typed `RecommendationReason` worded by the UI. It is picked by precedence, not by the largest term: due review, weak skill, chosen objective, then track priority only when it set this track apart, then days since last practised, then new. Before ranking, the first enabled track (by priority, Communication on a tie) with no practice history gets its starting activity if that activity can run. If a better-ranked activity needs a missing model, the result names it beside the alternative. Still deterministic, with no LLM call.
- **Track priority weights:** each track's share of the priority split in percent (`TrackPreference.weightPercent`, steps of 10; enabled tracks add up to 100 and each has at least 10; a disabled track has 0). Used by both activity ranking and combined progress. Rules and tests: `LearningPreferences` in `domain.learning` (decision 26).
- **Progress aggregation (M10, SPEC H5–H6):** track value vₜ = mean level of the track's non-provisional skills in the AI-judged categories (Communication: `COMMUNICATION`; Interview: `INTERVIEW_CONTENT` and `TOPIC_KNOWLEDGE`). `SPEECH` metrics are measured values and are never averaged into a band. Combined = Σ wₜ·vₜ / Σ wₜ over enabled tracks with at least one non-provisional skill. It is provisional if any enabled track has none, and hidden if no track has any. Interview by mode: each interview skill is re-rated with `computeSkillStatus` from only that mode's observations (same provisional rule), then averaged. Practice done is counted per track (drill attempts, chat sessions, non-cancelled interview sessions) and never raises a level. Implemented in `ProgressAggregator`.
- **Skill intake (M10 Task 3a, decision 27):** after each validated assessment is saved with a session, `SkillIntake` records one observation per scored dimension. Not-assessable dimensions are skipped; the evidence is the first quote. It then recomputes each touched skill. When an established skill's level is below 3.0 and it has no card, it opens a review card. A due card is reviewed with the new observation: a pass is a band of 3 or more. Recurring-mistake detection runs with a "problem" defined as a band of 2 or less on a dimension. Practice recordings get a completed `PRACTICE` session (`practice-<recordingId>`). Speech metrics are not skills; they stay in speech reports.
- **User control (F10.5):** the profile screen lists every memory item and skill with its evidence. The user can edit, mark wrong (status `rejected`, excluded everywhere, pattern suppressed), delete, export, or wipe all.

- **Adaptive learning (P2.4, SPEC section 14):** pure rules in `domain.learning.adaptive`, all deterministic, none calling an LLM.
  - *Context* (decision 55): `ObservationContext` = session type plus activity (drill id, chat, or interview mode) and, for interview answers, the recorded difficulty. Resolved by joining observations to sessions; no schema change.
  - *Weak spots* (decision 56): `ContextWeaknesses`, rule AL1.
  - *Recent slips*: `RegressionWatch` lists established skills with trend `REGRESSING` and, apart from them, speech metrics whose last 3 recordings' median is beyond the baseline interquartile range in the worse direction (AL2).
  - *Topic knowledge* (decision 57): `SkillIntake` records one `TOPIC_KNOWLEDGE` observation per interview answer (skill id `topic:<normalised topic>`, score = mean of the answer's content bands); `TopicBackfill` adds them once for stored interviews.
  - *Difficulty range* (decision 58): `InterviewQuestionRecord.difficulty`, recorded from P2.4 on; `DifficultyRange`, rule AL4.
  - *Drill effects* (decision 59): `ExerciseEffect` compares each drill's target-skill observations in the 14 days before its first attempt with those after (at least 3 attempts and 3 observations each side). Descriptive only.
  - *Ranking* (decision 60): `ActivityRanker` treats a slipping skill like a due review and adds the weakness weight to activities in a weak context, with reasons `RECENT_SLIP` and `WEAK_IN_CONTEXT`.
  - *Plan* (decision 61): `LearningPlanner` builds 7 days from today with the ranker, filling the preferred daily minutes and counting its own earlier picks as practised. Not stored; an item is done when matching practice exists that day.

The `<user_profile>` prompt section is built by code from confirmed items and non-provisional skills only.

## 12. Coaching packs (F9)

A pack is a JSON file validated against a schema with a closed set of fields:

```
id, version (semver), name, description,
instructions        (text, max 2,000 chars)
questionGuidance    (text, max 2,000 chars)
rubrics[]           { id, version, dimensions[{ key, name, bandDescriptors[5] }] }
exercises[]         { id, title, prompt, durationSec, targetSkills[] }
references[]        (document ids or bundled text)
```

- Built-in packs ship in `assets/packs/`. Imported packs go through the same validator.
- Validation rejects unknown fields, oversize text, and duplicate ids. Text fields are inserted only inside `<coaching_policy>` or `<rubric>`, which the core prompt declares non-authoritative over core rules (F9.4). Packs cannot contain code, URLs to fetch, or settings.
- Every installed version is kept; activating a version is a pointer change, so rollback is one tap (F9.3). Assessments record the pack and rubric versions they used.

**Storage (corrected 2026-12-08):** built-in packs are read from `assets/packs/`; imported packs are files `packsDir/<id>_<version>.json`, revalidated on load; the active pack id and version are in DataStore. There is no `coaching_pack` table.

Coaching styles (strict interviewer, patient mentor …) are a Phase 2 feature but are just a second small validated text block in `<coaching_policy>`; nothing in Phase 1 needs to change to add them.

## 13. Storage

**Database:** Room over SQLCipher. The passphrase is random, generated on first launch, and wrapped by a key in the Android Keystore. Write-ahead logging on. Every schema change ships a tested migration; schemas are exported to `core/data/schemas/` (N5).

| Table | Purpose | Key columns |
|-------|---------|-------------|
| `user_profile` | single row | name, goals, preferences, onboarding state |
| `installed_model` | model registry | id, role, runtime, path, size, sha256, status, license |
| `session` | any activity | id, type (chat, practice, interview), mode, pack id+version, state JSON, summary, started, ended, status |
| `turn` | messages and answers | session id, index, role, text, source label, recording id |
| `recording` | audio files | id, path, duration, sample rate, created, retention deadline |
| `transcript_word` | ASR output | recording id, index, text, start ms, end ms, confidence |
| `speech_report` | deterministic metrics | recording id, metrics JSON, metrics version, ASR model id |
| `speech_observation` | timestamped notes | report id, start ms, end ms, kind, text |
| `assessment` | validated LLM judgments | id, turn id, kind (content, communication), rubric id+version, prompt version, model id, confidence, result JSON |
| `skill` | aggregate per dimension | key, level, observation count, spread, provisional, updated |
| `skill_observation` | evidence for skills | skill key, source (assessment or report id), value, session id, at |
| `memory_item` | statements about the user | id, kind, text, status (suggested, confirmed, rejected), origin, created |
| `memory_evidence` | links | memory id, assessment or report id |
| `exercise_attempt` | practice log | exercise id, pack id, session id, at, outcome, story id (schema 8, no foreign key) |
| `story` | story bank (P3.2) | id, title, type, notes, created, updated, archived (schema 8) |
| `review_card` | spaced repetition | skill key or topic, box, due date |
| `document` | library items | id, title, category, format, path, status, failure reason, created, metadata JSON and quality JSON (schema 7) |
| `chunk` (+ FTS) | retrieval units | document id, index, section, page, text, embedding BLOB, embedding model id |

Settings (filler lexicon, thresholds, retention period, theme) and the active coaching pack pointer live in DataStore. Coaching packs are files, not a table (section 12).

**Files:** recordings, imported documents and models live in app-private internal storage. Recordings are encrypted with AES-GCM using a Keystore key and decrypted to a cache file for playback and analysis, deleted afterwards. Imported documents are encrypted the same way, with their own Keystore key (`DocumentFileCipher`: `ENCDOC01` header, IV, AES-256-GCM ciphertext; decision 81); files imported before that are encrypted at the next app start. Models are not additionally encrypted (they hold nothing about the user and re-encrypting gigabytes is wasteful); they rely on Android file-based encryption.

**Manifest:** `allowBackup="false"`, cleartext traffic disabled, permissions limited to `INTERNET` (model download only, section 4), `RECORD_AUDIO`, `FOREGROUND_SERVICE` and its microphone/data-processing types, and `POST_NOTIFICATIONS` for job progress.

**Privacy behaviours (N4):** a one-time consent screen before the first recording; a retention setting (keep forever, 30 days, delete audio after analysis) enforced at app start; per-recording and bulk deletion; export of all personal data as a ZIP of JSON plus audio through the system share-to-file picker; "delete everything" wipes the database, files and Keystore keys.

## 14. Reliability (N3)

- Session state is persisted on every transition; on launch, sessions with `status = active` are offered for resume or closed.
- Long jobs (transcription, indexing) record progress per unit (segment, chunk) and resume from the last completed unit.
- A turn is written before generation starts and updated as tokens stream, so a crash mid-reply loses nothing already shown.
- Native crashes cannot be caught; they are mitigated by the import smoke test, context sizes capped by device RAM, and loading models only through the residency manager.
- All LLM output crossing into storage passes the validator. All imported files pass size, type and structure checks.

## 15. Data flows

**Text conversation (D3, D4, D14)**
```
user text → Orchestrator → Retriever (may return nothing) → PromptBuilder → LLM stream → UI
                                                              └→ turn persisted · citations verified · source chip set
```

**Speaking practice (D8–D12)**
```
mic → recorder+VAD → [stop] → ASR per segment → SpeechMetrics → speech report on screen
                                                      └→ LLM communication evaluation (streams in) → validator → assessment
                                                      └→ LearningEngine updates observations, cards, recommendations
```

**Interview (D5–D7, D15)**
```
configure → LLM generates question (profile + policy + avoid-list) → answer (text or voice path above)
          → content evaluation ‖ communication evaluation (separate calls, run in sequence)
          → Decide → follow-up / challenge / next → … → report from stored assessments → LearningEngine
```

**Library import (D13)**
```
file picker → validate → copy → parse → chunk → embed (residency lease) → FTS + vectors → ready
```

## 16. Phase 2 hooks

Phase 2 is anticipated by seams that already exist, not by code written in advance:

| Phase 2 item | Seam it uses |
|--------------|--------------|
| G1 adaptive learning | context is derived from each observation's session (type, mode, pack); `skill_observation` itself stores none (corrected 2026-12-08, decision 55) |
| G2 advanced speech, replay | `transcript_word` timings and `speech_observation` rows drive the synchronized replay; new metrics add fields under a new `metricsVersion` |
| G3 live coach | consumes the live VAD segment flow and windowed rate; no LLM involved |
| G4 advanced interviews | new states and personas in the interview state machine and policy block |
| G5 knowledge intelligence | removed from the roadmap (decision 78); only the library fixes in section 10 were built |
| G6 LoRA | removed from the roadmap (decision 78); not built |
| G7 coaching styles | second text block in `<coaching_policy>` |

## 17. Decisions

| # | Decision | Alternatives rejected | Reason |
|---|----------|----------------------|--------|
| 1 | llama.cpp for chat and embeddings | MLC LLM; a separate ONNX embedding runtime | Widest GGUF model choice, grammar-constrained JSON, one runtime for two jobs |
| 2 | sherpa-onnx for ASR and VAD | whisper.cpp plus a separate Silero runtime | One Android-ready library for both; several ASR model families to choose from in M1 |
| 3 | Platform `TextToSpeech` first | bundling a neural TTS model | TTS is peripheral; avoid a download and a third model unless quality demands it |
| 4 | Network allowed for model download only, through the platform `DownloadManager`, confined to one class | no `INTERNET` permission at all (first proposal, overruled by the owner for usability); a networking library | Easy first-run setup; confinement tests keep the privacy promise checkable; no new dependency |
| 5 | Brute-force vector scan | a vector database library | Corpus is small; zero dependencies |
| 6 | Five modules | eighteen modules | Boundaries are enforced by the domain module having no Android dependency; the rest is ceremony |
| 7 | 1–5 bands with verified quotes | 0–100 scores | Stability and honesty of small-model judgments |
| 8 | Deterministic recommendations and memory updates | LLM-driven memory | E6, F10.3, and reproducibility |
| 9 | Separate content and communication calls | one combined evaluation | P4 and F7.9; prevents fluent delivery from inflating correctness |
| 10 | Room `@Upsert` on SessionDao | `@Insert(onConflict = REPLACE)` | SQLite `INSERT OR REPLACE` deletes row prior to insert, triggering cascade delete on child `turn` rows. `@Upsert` performs `ON CONFLICT DO UPDATE` in-place, preserving turn history when updating session summary. |
| 11 | `EvaluationValidator` requires every rubric dimension to appear exactly once (scored or in `not_assessable`); prompt updated to instruct this | leaving coverage up to the model, as section 7 originally implied | Found during M5 Task 6 golden-set testing: Qwen 2.5 3B silently omitted the specific dimension a golden item was checking (confirmed non-deterministic — the same item/dimension scored in one run, omitted in another), making the within-one-band metric read artificially low from missing coverage rather than wrong scores. Forcing coverage (with a retry via the existing validation-failure path) separates "model didn't address this" from "model judged it differently." |
| 12 | `InterviewEngine` has no dependency on either evaluator; content/communication evaluation is invoked explicitly by the UI/orchestration layer per closed-out question, same as `EvaluateCommunicationUseCase` is invoked explicitly from the chat screen rather than from `SessionOrchestrator` | auto-invoking both evaluators inside `InterviewEngine`'s `advanceToNextOrComplete` transition | Keeps the state machine's 13 unit tests free of evaluation fakes and keeps it testable/reusable independent of whether evaluation is even configured; matches the existing chat/evaluation separation |
| 13 | Behavioural framework dimensions (STAR/CAR/SOAR) are appended to the *communication* rubric at evaluation time, with the rubric id suffixed (e.g. `rubric-communication-f4+star`) for provenance | baking framework dimensions into each pack's static rubric; appending them to the *content* rubric instead | Framework adherence (did the answer have a Situation, Action, Result, etc.) is a structure concern, not a correctness concern (P4); the framework is chosen per interview, not fixed per pack, so it must be applied dynamically rather than stored statically |
| 14 | `InterviewEngine.start()` persists the `Session` row immediately after creating it, before generating or saving the first question's `Turn` | relying on the first `persistAndReturn` call at the end of `start()` to save both | `Turn` has a foreign key on `session_id`; the real SQLCipher-backed repository rejects a `Turn` insert for a session that doesn't exist yet. Found via a real device crash (`FATAL EXCEPTION`, `SQLiteConstraintException`, code 787) that no unit test caught because the in-memory fake repository used everywhere enforces no such constraint; the fakes now enforce it too. |
| 15 | On a failed/unavailable evaluation, the interview screen shows an explicit error banner naming which call failed, and the report screen's missing-assessment label reads "No score available" rather than "Not yet evaluated" | leaving a failed evaluation indistinguishable from one that simply hasn't run yet | Found via device testing M6 Task 6: SmolLM2 1.7B produced the same paraphrased sentence as "evidence" for all six content dimensions (plus literal `"[]"` placeholders for strengths/problems), correctly failing validation twice (E5) and leaving nothing persisted. The validator was behaving correctly; the gap was that the UI gave no sign anything had been attempted at all. No schema change: the app still can't distinguish never-attempted from attempted-and-failed after the fact, only at the moment of failure. |
| 16 | `InterviewViewModel` re-reads `ttsEngine.available` once the first question has finished generating, instead of trusting the single read taken in `init` | reading `available` only once, at ViewModel construction | Found via device testing M6 Task 8: the one-time read in `init` raced `PlatformTtsEngine`'s async platform `TextToSpeech` init callback and lost on the test device, so the read-aloud button never appeared even though an offline voice existed. By the time the first question has generated (several seconds), the async init has certainly resolved. |
| 17 | `LearningEngine` computes skill levels, provisional gating, recurring patterns, and recommendation ranking purely deterministically in code; assessment feedback updates evidence quality rather than altering historical assessment records | modifying raw `assessment` scores based on user feedback | Hard Rules 4 & 5: raw assessment records remain immutable historical facts with their model ID/version provenance intact; user thumbs up/down updates the downstream `EvidenceQuality` weighting used by `LearningEngine`. |
| 18 | Model downloads are owned by an app-scoped `ModelInstaller` (in `data.models.install`) that talks to `ModelDownloader` through a `DownloadClient` interface; the installed-model row is written (as `INCOMPATIBLE`) before the smoke test and promoted to `INSTALLED` after it | tracking the download in the screen's ViewModel; writing the row only after the smoke test | Downloads were lost when the screen closed, a second download cancelled the first, and a smoke test that killed the process left an invisible multi-GB file. `ModelDownloader` stays the only class touching the network (section 4). |
| 19 | Release builds signed with the local debug key | an unsigned release; a new release keystore | Personal use only (Q3); gives an optimized, non-debuggable APK that installs on any test device. Replace before any public distribution. |
| 20 | Release builds shrink code and resources with R8 but do not obfuscate; package arm64-v8a only; exclude the unused llama.cpp `libmtmd.so`; `app` pins the NDK version so native debug symbols are stripped | full obfuscation; universal ABI release; compressed native libraries | APK 326 MB → 80 MB. Without obfuscation, enum names persisted in Room, JNI lookups (sherpa-onnx, LiteRT-LM, SQLCipher, llama) and stack traces keep working; keep rules live in each module's `consumer-rules.pro`. |
| 21 | A catalog model may list several files (`CatalogModel.files`, each with URL, size and SHA-256); `ModelInstaller` downloads them one after another and `ModelRepository.registerDownloadedFiles` verifies all before moving them into a folder named by `fileName` | downloading a `.tar.bz2` archive and unpacking it; one catalog entry per file | Whisper is three files; archives would need a decompression dependency, and separate entries would let a half-installed model look usable. Single-file entries keep their old shape. |
| 22 | Recommendations ranked by a weighted, deterministic score over all eligible activities (drills, conversation, interview modes), filtered by enabled tracks and installed model roles. Amends decision 8; it does not reverse it. (Owner, 2026-12-06, M10 O4.) | keeping the fixed three-tier order; an LLM-chosen recommendation | The tiers cannot take user priorities, practice balance or model availability into account; weighted scoring can and stays reproducible and testable |
| 23 | Track and combined progress shown as 1–5 bands with "based on N sessions"; combined is the priority-weighted mean over tracks that have data, provisional or hidden otherwise. (Owner, 2026-12-06, M10 O2.) | percentages, as the homepage brief showed; counting a track with no data as zero; one plain average of the two tracks | A5 and F12.3 forbid false precision; counting missing data as zero would show a decline that was never measured |
| 24 | The first-time "starting point" reuses existing activities (`explain_60s`, technical interview), one track at a time in priority order. (Owner, 2026-12-06, M10 O3.) | a dedicated assessment flow | The brief puts new evaluation out of scope; existing activities already feed skills through the normal pipeline |
| 25 | Learning track preferences stored as typed rows in a new `learning_track_preference` table (migration 5 → 6), not in `user_profile.preferences_json`. No row saved means first-time user. | a JSON blob in the existing column | The ranking reads them; typed columns are validated by Room and covered by the migration test, while a JSON blob is not |
| 26 | Track priority is a percentage split between the tracks (steps of 10, adding up to 100), as in the owner's mockups. Progress screens keep the mockups' rings and bars but fill and label them from 1–5 bands, never percentages (decision 23 stands). (Owner, 2026-12-06.) | low / medium / high per track (the first M10 draft); showing percentages for AI bands | The split is what the owner designed and maps directly onto the weights; percentages for AI bands would break A5 and F12.3 |
| 27 | Skills are fed by `SkillIntake`, called from both evaluation use cases after a successful save. Each practice recording gets its own completed PRACTICE session whose id is derived from the recording id. Speech metrics are not turned into skills. (Owner approved Task 3a, 2026-12-06.) | calling the intake from each screen; a session per day of practice; speech metrics as skills | Calling from the use cases means no screen can forget it. Observations and memory evidence need a session (foreign key, and the 2-session provisional rule). One session per recording keeps "session" meaning one practice attempt. Speech metrics are measured values with their own baselines, not 1–5 bands (Hard Rule 5) |
| 28 | A bottom navigation bar with four top-level destinations (Home, Practice, Progress, Library), shown only on those four screens. Practice is a new hub screen with the practice modes grouped by track and the secondary resources. Every other screen keeps its back arrow. (Owner, 2026-12-06, M10 O5.) | no bar, with every screen reached from Home (the brief's "avoid new navigation patterns") | Owner's mockups; a speaking exercise or mock interview stays within two taps of Home (F13.1) |
| 29 | Home and Progress show a day streak (consecutive local days with any practice, counting from today, or from yesterday if nothing yet today) and estimated practice time (sum of session start-to-end times where an end time exists, plus drill attempts at their exercise's target length). Hours are labelled "about". (Owner, 2026-12-06, M10 O5.) | counts only | Owner's choice. Session times are approximate (chat sessions have no end time), so the figure is never shown as measured |
| 30 | A rating change is shown over 7 days, in band units, only when the level is established at both ends, differs by at least 0.3 band, and the 7 days hold new observations from at least two sessions (added in Task 3: on an established skill one very different answer moves the weighted level by about 0.7 band); "Recent improvement" lists skills whose `SkillTrend` is `IMPROVING`. (Owner, 2026-12-06, M11 R1.) | percentage changes as in the mockups; only the improving/regressing arrows | Percentages would imply precision the 1–5 bands do not have (A5); 0.3 band over established levels avoids showing noise, and provisional data never moves it (F10.3) |
| 31 | Session feedback leads with one "AI rating x.x / 5" ring, the mean of that assessment's scored bands. (Owner, 2026-12-06, M11 R2.) | a 0–100 overall score as in the mockup; no overall figure | Keeps the mockup's focal point while staying in bands and labelled as AI opinion (F12.3) |
| 32 | The feedback verdict line is a fixed sentence from string resources, chosen by mean band and the top-rated dimension. (Owner, 2026-12-06, M11 R3.) | the model's own summary | Deterministic and testable; the LLM never writes UI text that reads as a judgment of the person (Hard Rules 4 and 7) |
| 33 | Speaking practice keeps one prompt per drill; the mockup's "1 / 5" set counter is not built. (Owner, 2026-12-06, M11 R4.) | sets of five prompts per drill | A prompt set is new content to write and review; it can be added later without changing the screen |
| 34 | Knowledge library folders are the existing document categories (F8.14). (Owner, 2026-12-06, M11 R5.) | user-defined topic folders | No schema change or folder editor needed |
| 35 | M11 runs after M10's pending device checks and before P2.1. (Owner, 2026-12-06, M11 R6.) | after Phase 2 | The redesign builds only on M10 and changes no engine |
| 36 | The Practice tab lists only practice: the five modes, then Recommended drills and Session history. Library and Progress keep their own tabs; Profile, Models and Coaching packs are reached from Home and Settings. (Owner, 2026-12-06, M11.) | a resources list repeating other tabs | Each destination has one home; the tab stays about starting practice |
| 37 | An evidence quote not found verbatim is dropped with what depends on it; the rest of the report is kept if it passes every other rule. (Owner, 2026-12-06, after the M11 Task 11 spoken drill.) | reject the whole report; allow more retries | On device, Gemma 4 E2B lost two whole spoken-answer reports to one near-miss quote each ("fix" for "fixing"). Every stored quote is still verbatim (Hard Rule 4), and no band is stored without one |
| 38 | Whisper is called per chunk of VAD speech regions, at most 28 s each, with the chunk's start as offset. (Owner, 2026-12-06, P2.1 P1.) | one call for the whole recording (as built in M4) | Whisper's encoder covers 30 s; one call likely truncates longer answers, and per-chunk calls bound estimated word times to their chunk |
| 39 | The replay waveform is computed from the audio when replay opens, not stored. (Owner, 2026-12-06, P2.1.) | store an envelope per recording | No schema change; replay without audio has no waveform to show anyway |
| 40 | Estimated word times are used for replay and labelled "approximate". (Owner, 2026-12-06, P2.1.) | hide replay until real alignment (P2.2) | Useful now and honest about its precision (Hard Rule 5) |
| 41 | Replay opens from Speech Analytics (History's practice rows open Speech Analytics). (Owner, 2026-12-06, P2.1.) | a new tab or Home card | Replay belongs to one recording; both places already show one |
| 42 | *Superseded by 47.* Word timing comes from a second pass with the streaming Zipformer (optional download, role `ASR_ALIGNER`), aligned to Whisper's text. (Owner, 2026-12-06, P2.2 Q1.) | keep estimates; make Zipformer the main recogniser | Whisper has the better words (5.7 % vs 25 % interview WER), Zipformer the exact timestamps and more fillers (M1) |
| 43 | An acoustic filled-pause detector reports "possible fillers" with low confidence when the aligner is absent. (Owner, 2026-12-06, P2.2 Q2.) | the low-confidence label only (Phase 1) | Risk R1's planned fallback; Whisper finds 0 % of fillers |
| 44 | Pronunciation and phoneme analysis are not in P2.2; a separate spike needs the owner's go-ahead. (Owner, 2026-12-06, P2.2 Q3.) | build it in P2.2 | About 360 MB of extra model, and scores can penalise accent rather than clarity |
| 45 | P2.2 measurements are described and compared with the user's own baseline; they never move skill bands. (Owner, 2026-12-06, P2.2 Q4.) | score them into skills | Same rule as Phase 1 speech metrics (F6.10, Hard Rule 5) |
| 46 | Older recordings keep their version 1 report and are not re-analysed. (Owner, 2026-12-06, P2.2 Q5.) | re-analyse everything on upgrade | No surprise background work; a re-analyse action can come later |
| 47 | Word timing comes from sherpa-onnx's `ForcedAligner` (MFA English model, optional download, role `ASR_ALIGNER`) run on Whisper's text; supersedes 42. (Owner, 2026-12-06, P2.2 Q1b after the Task 2 desk check.) | the Zipformer second pass (42); Whisper token timestamps (needs a self-hosted attention export) | Made for aligning a known transcript, returns word and phone times, already in the vendored library, no matching of two transcripts. Loses the Zipformer's few extra fillers (M1: 5/20), left to the acoustic detector (43) |
| 48 | A catalog model may be published as a `tar.bz2` archive: the app downloads the archive, checks its SHA-256, extracts only the listed files under their catalog names (no links, no deep or `..` paths, size-capped), checks each file's SHA-256, then moves the folder into place. Uses Apache Commons Compress 1.28.0. (Owner, 2026-12-06, P2.2 Q6.) | the owner hosts per-file copies | The sherpa-onnx aligner model is only published as an archive; no outside account to maintain |
| 49 | Live pace uses a syllable-rate proxy from the audio, compared only with the user's own recordings and off until 5 exist; no LLM in the live coach. (Owner, 2026-12-08, P2.3 L1.) | no speed nudge; a live streaming recogniser | No live word count exists; a second recogniser costs about 70 MB and CPU while recording. |
| 50 | Live coach thresholds: silence over 4 s, a run over 20 s without a pause, possible filled pause as P2.2 detects it, rate above the personal 90th percentile for 10 s. First guesses, tuned at the device check. (Owner, 2026-12-08, P2.3 L2.) | universal norms | F6.10: no universal speaking-rate norms. |
| 51 | Nudges are a 3 s visual chip with optional vibration (off by default), never sound. (Owner, 2026-12-08, P2.3 L3.) | spoken or audible cues | Sound would be recorded into the answer. |
| 52 | Live coach levels: gentle (default, one per 30 s, 4 per recording), active (one per 15 s, 8 per recording), off; none in the first 10 s; one type not repeated within 60 s. (Owner, 2026-12-08, P2.3 L4.) | unlimited nudges | G3: never constant interruption. |
| 53 | Nudges shown are stored with the recording (`SpeechReport.liveNudges`) and marked in replay. (Owner, 2026-12-08, P2.3 L5.) | discard after display | The user can see what triggered each nudge. |
| 54 | The live coach applies to Speaking practice only; voice interviews (P2.5) may reuse it. (Owner, 2026-12-08, P2.3 L6.) | all voice screens now | Interviews take typed answers until P2.5. |
| 55 | Observation context is derived from the session (type, activity or interview mode, recorded difficulty); no schema change. (Owner, 2026-12-08, P2.4 A1.) | context columns on `skill_observation` | Needs a migration and old rows would still lack it. |
| 56 | A context weakness needs 3+ observations from 2+ sessions in that context, a mean 1+ band below the skill elsewhere, and at most 3.0. (Owner, 2026-12-08, P2.4 A2.) | any lower average | Hard Rule 6 and F10.3: no conclusions from one session. |
| 57 | Interview topics get `TOPIC_KNOWLEDGE` skills from each answer's mean content band, back-filled once from stored interviews. (Owner, 2026-12-08, P2.4 A3.) | no back-fill | Only adds new skills; existing skills are untouched. |
| 58 | Difficulty is recorded per interview question from P2.4; the difficulty range uses only those answers. (Owner, 2026-12-08, P2.4 A4.) | guess past difficulty | Past per-question difficulty was never stored. |
| 59 | Drill effects are shown as before-and-after associations with counts and are not used in ranking. (Owner, 2026-12-08, P2.4 A5.) | rank drills by effect | Little data and many causes; not proof. |
| 60 | Ranking: a slipping skill weighs like a due review; a weak context boosts its activities; weak topics lead interview topic suggestions. (Owner, 2026-12-08, P2.4 A6.) | leave ranking unchanged | Slips were computed but never acted on. |
| 61 | The learning plan covers 7 days, is recomputed daily from history within the preferred minutes, and is not stored. (Owner, 2026-12-08, P2.4 A7.) | a fixed weekly plan saved on Monday | Needs storage and goes stale when the user misses a day. |
| 62 | P2.5 covers styles, loops with carry-over, deep-dive probes, text system-design and coding stages, voice answers and the content-evaluation fix in one milestone. (Owner, 2026-12-08, P2.5 B1.) | split into P2.5a and P2.5b | One coherent interview overhaul. |
| 63 | Interviewer styles are the five G7 styles in a fixed built-in catalog with code-enforced limits; the last choice is remembered per mode; styles never affect scoring. (Owner, 2026-12-08, P2.5 B2.) | learn a preferred style from behaviour | Learning would infer things about the user (Hard Rule 7); remembering a choice does not. |
| 64 | Loops are two or three built-in templates in code, shown as activities, one session per loop. (Owner, 2026-12-08, P2.5 B3.) | loops defined in packs; user-made loops | Packs stay text-only; user-made loops later. |
| 65 | Follow-up trees are fixed probe plans for deep-dives, tracked in code; other stages keep `Decide` with style limits. (Owner, 2026-12-08, P2.5 B4.) | model-drafted follow-up tree | Fragile on a small model and hard to validate. |
| 66 | Whiteboard and coding are text only: a system-design outline and an optional code field, never executed. (Owner, 2026-12-08, P2.5 B5.) | drawing canvas; code runner | Large UI work; the chat model would need images; running code is a risk. |
| 67 | Voice answers in interviews through one shared pipeline extracted from Practice; the live coach follows its setting, off by default in interviews. (Owner, 2026-12-08, P2.5 B6.) | interviews stay typed | Carried in from Phase 1 (M6 Task 6). |
| 68 | In a loop, a stage's answers are evaluated in the background when the stage ends; single interviews evaluate after each question as before. (Owner, 2026-12-08, P2.5 B7.) | evaluate after every question in loops too | About 2.4 minutes per evaluation would stall the loop. |
| 69 | The interview content prompt is changed so wording and fluency cannot lower content bands; kept only if the golden set improves content and `correct_but_clumsy` while `wrong_but_fluent` stays 10/10. (Owner, 2026-12-08, P2.5 B8.) | leave the prompt | `correct_but_clumsy` scored 0/10 on 2026-12-08. Superseded by decision 87: interviews and their golden set were removed in P3.0, so this was never resolved. If interviews return, note that band 5 on `technical_correctness` is expert-level in the rubric, so short correct answers should be labelled 3 or 4, and the model's 2s for correct answers were a real scoring fault. |
| 70 | *(Withdrawn 2026-12-08, decision 78.)* P2.6 covers retrieval fixes, metadata and measured quality, pack export, bundles, relations, conflict checks and cross-document answers in one milestone. (Owner, 2026-12-08, P2.6 C1.) | split into P2.6a and P2.6b | One coherent library overhaul. |
| 71 | *(Withdrawn 2026-12-08, decision 78.)* A bundle is a `.zip` with a closed-schema `bundle.json` manifest (semver, sha256 per file) holding packs and documents. Upgrading replaces that bundle's documents and adds pack versions; uninstalling removes its documents and leaves its pack versions installed but inactive. (Owner, 2026-12-08, P2.6 C2.) | JSON-only bundles of packs | F9.2: packs may carry reference documents; G5: packs updated through local files. |
| 72 | *(Withdrawn 2026-12-08, decision 78.)* Export is user-started through the system file picker only: one pack version as JSON, or a bundle of chosen packs and library documents. Built-in packs export as templates. (Owner, 2026-12-08, P2.6 C3.) | automatic or shared export | Hard Rule 1; the user controls every file that leaves the app. |
| 73 | *(Withdrawn 2026-12-08, decision 78.)* Knowledge-graph relations are document-to-document (duplicate, overlap, related) from stored vectors, plus pack-reference links, shown as lists. (Owner, 2026-12-08, P2.6 C4.) | model-extracted entities; graph drawing | Slow and unreliable on a small model; large UI work. |
| 74 | *(Withdrawn 2026-12-08, decision 78.)* Conflict detection: deterministic candidate pairs (cosine 0.75–0.95 across documents), then an on-demand chat-model check of at most 5 pairs with verbatim quotes, stored and labelled as AI opinion. (Owner, 2026-12-08, P2.6 C5.) | automatic check after every import | Minutes of model time and battery per import. |
| 75 | Document quality is measured facts only (extraction ratio, empty pages, garbled and short chunks, duplicates, headings, metadata present), with no overall score and no AI rating. (Owner, 2026-12-08, P2.6 C6.) | add a labelled AI quality opinion | Hard Rule 5; a small model's judgment of a whole document is unreliable. |
| 76 | Retrieval: only ready documents with the installed embedding model, document titles on evidence, and one of the three slots reserved for a second document that clears the threshold. The 0.60 threshold and RRF stay; no reranker, no keyword-only rescue. (Owner, 2026-12-08, P2.6 C7.) | re-tune threshold; reranker model | Fixes real bugs and enables cross-document answers without a new model. |
| 77 | *(Withdrawn 2026-12-08, decision 78.)* Cross-document reasoning is a conversation-prompt instruction (version bump) to attribute claims per source and say when sources differ, plus a UI note from stored conflict results. (Owner, 2026-12-08, P2.6 C8.) | multi-step agent | The model has no tools (Hard Rule 4); one call per reply. |
| 78 | The roadmap ends at P2.5: P2.6 Knowledge intelligence and P2.7 Model personalization are removed. P2.6 Tasks 1–3 (docs, retrieval fixes, metadata and quality, schema 7) are kept; decisions 70–74 and 77 are withdrawn, and 75–76 stand only as built. (Owner, 2026-12-08.) | finish P2.6 and plan P2.7 | Owner's call; the kept work fixes real retrieval bugs and is tested. |
| 79 | A ViewModel may expose a second StateFlow for state that changes at frame rate, kept out of its `UiState` so only the widget that shows it recomposes. First use: Practice's `levelMeter` (PRAGMA_FINDINGS O7). (Owner, 2026-12-08.) | keep the meter in `PracticeUiState` | Per-frame updates of one state recomposed the whole Practice screen. |
| 80 | Two internal ports are added to section 3: `EvidenceSource` (interviews ask for evidence without knowing the retrieval implementation) and `AssessmentListener` (evaluation tells learning about stored assessments without depending on it). (Owner, 2026-12-08, PRAGMA_FINDINGS S5.) | fold them back and keep the package cycles | Removes the evaluation-interview, evaluation-learning and knowledge-retrieval cycles. |
| 81 | Imported documents are encrypted at rest with AES-256-GCM under their own AndroidKeyStore key; the picked file is read into memory (50 MB limit) and only ciphertext is written. Plaintext files from earlier imports are still readable and are encrypted in place at app start. (Owner, 2026-12-08, PRAGMA_FINDINGS G5.) | rely on Android file-based encryption, as section 13 said before | A user's notes and CV are as personal as the database, which is encrypted; leaving them plaintext was the one gap in N4. |
| 82 | Dispatchers are injected: `domain.common.AppDispatchers` (io, default, main) is provided once by `AppModule` from `AppDispatchers.platform()`; no other main-source code names `Dispatchers.*`. Each native engine takes its own one-thread view of `io` (`newNativeEngineDispatcher()`); the audio recorder stays on `io` because its capture loop blocks for the whole recording. (Owner, 2026-12-08, PRAGMA_FINDINGS G6.) | a shared single native thread for all engines; qualifier annotations per dispatcher | One place decides threading and tests substitute it; per-engine serial dispatchers keep non-thread-safe native calls apart without making chat wait for speech recognition. sherpa ASR and the aligner were on plain `io` behind a mutex before; they are now also serial, which their mutex already made them. |
| 83 | A third internal port, `domain.knowledge.DocumentImporter` (import and re-index as `Flow<IndexingProgress>`), implemented by `ImportDocumentUseCase` and bound in `KnowledgeDataModule`; `KnowledgeLibraryViewModel` depends on it instead of the use case. (Owner, 2026-12-08, PRAGMA_FINDINGS G3.) | keep the concrete dependency and leave the screen untested; add Robolectric or a mocking library | The use case and its parser factory need an Android `Context`, so the ViewModel could not be built in a JVM test. One narrow interface, no new dependency. |
| 84 | No two domain packages depend on each other. A fourth internal port, `domain.prompt.ProfileSource`, implemented by `learning.LearnedProfileSource`, gives chats and interviews the user's profile. Each feature's prompt builder lives in its own package (`evaluation.EvaluationPromptBuilder`, `interview.InterviewPromptBuilder`, `interview.InterviewStylePrompts`); prompt versions and the shared prompt texts stay in `domain.prompt.PromptConstants`. The chat `PromptBuilder` takes chat messages, not session turns. `LearningTrack` and `LearningObjective` move to `domain.common`, and interview topic suggestions move to `learning`. (Owner: "complete S5", 2026-12-09, PRAGMA_FINDINGS S5.) | keep the builders in `domain.prompt` and accept the cycles | Removes the last six two-way package dependencies. AGENTS.md convention updated. |
| 85 | The interview's transition rules are pure functions in `interview.InterviewTransitions`; `InterviewEngine` takes an injected `InterviewQuestionGenerator` (4 constructor parameters, 1 optional, instead of 8 with 6 optional); a finished interview is recognised by `Session.endedAt` without decoding its state. (Owner: "complete S2", 2026-12-09, PRAGMA_FINDINGS S2.) | keep transitions inside the engine | The rules are unit-tested without I/O. |
| 86 | Messages a ViewModel puts in its UI state are `ui.UiText`: a string resource with arguments, or `Plain` text that arrives as words from a lower layer (domain failures, exception messages). Screens resolve it with `asString()`. Screen text is in `strings.xml`. (Owner: "complete G1", 2026-12-09, PRAGMA_FINDINGS G1.) | inject Android resources into ViewModels | ViewModels stay testable on the JVM; tests compare resource ids. Domain failure messages stay English. |
| 87 | Interview practice is removed (P3.0): `domain.interview`, `feature.interview`, their data, packs, prompts, golden set and tests. `SessionType.INTERVIEW` stays so old sessions can be listed read-only. | Hiding it behind a flag; deleting old sessions in a migration | Owner request 2026-12-19 (D1, D2). Dead code and flags would still need tests and strings. |
| 88 | The two learning tracks become four focus areas (`domain.common.FocusArea`: clarity and structure, storytelling, delivery, language). `LearningPreferences` holds one `AreaPreference` per area; weight steps are 5. Stored in the same `learning_track_preference` table (no schema change); the two old rows are mapped on read. | A new table and migration | Owner D3. The table is keyed by a name string, so no schema change is needed; the mapping is a pure function with tests. |
| 89 | Area progress is computed from dimension keys per area (`FocusArea.dimensions`), not from skill categories. `SkillCategory.INTERVIEW_CONTENT` and `TOPIC_KNOWLEDGE` are removed; stored skills with those categories are ignored. | Keeping the categories | Nothing writes them any more. |
| 90 | Native language is a profile field the user sets; it is never inferred, and the lens that uses it (P3.3) states each tendency as a hypothesis with evidence and confidence. | Inferring language from audio or text | Hard Rule 7 and the owner's D6. |
| 91 | The communication profile lives in `UserProfile.preferencesJson` through `ProfilePreferences`, as enums and fixed language codes. | A new table or entity; free-text language names | No schema change, nothing to migrate, and fixed values cannot carry a guess about the person (Hard Rule 7). |
| 92 | Baseline progress and results are derived from stored `ExerciseAttempt`s, speech reports and assessments, and are not stored themselves. | A baseline table | One source of truth; deleting a recording or an assessment changes the result honestly, and no migration is needed. |
| 93 | The baseline's limits (5 fillers per 100 words, 170 and 105 words a minute, mean band 3.5, minimum 3 recordings or answers) are first guesses in `BaselineReportBuilder`, shown with counts and confidence, to be tuned on real recordings. | Hiding the limits in the UI | They decide what the user is told is weak, so they stay in one tested place and are recorded as unverified. |
| 94 | The story bank is a Room table `story` (schema 8, `MIGRATION_7_8`) and each telling is an `exercise_attempt` with a nullable `story_id`. The column has an index but no foreign key: `StoryDao.deleteStory` clears the links and deletes the row in one transaction. | Stories in `preferencesJson`; a foreign key (needs the table rebuilt in the migration) | Owner ST1. Unbounded user text does not belong in preferences, and tellings must link to recordings. Adding a column is a one-line, safe migration. |
| 95 | Story recordings are scored on `evaluation.StoryRubric` (six keys) through `EvaluationRequest.rubricChoice = STORY`, with its own system prompt (`PROMPT_VERSION_STORY_EVAL` 1.0.0) and stored under the built-in Storytelling pack (now 2.0.0, whose rubric is `StoryRubric` and whose exercises are the story drills). Which exercises are stories is `story.StoryExercises.usesStoryRubric`; the Evaluation screen reads the exercise from the practice session's mode. The six keys join `FocusArea.STORYTELLING`. | Adding story dimensions to the ten general ones (exceeds the 1,536-token reply budget); leaving the old pack 1.0.0 (its keys belonged to no area) | Owner ST2. A user who had Storytelling 1.0.0 active falls back to the default pack, because 1.0.0 is no longer shipped. |
| 96 | A story's notes are never sent to the model, and the story comparison (`story.StoryTellings`) describes a change only from the third telling, with fixed "about the same" margins (5 s, 5 words a minute, 0.5 fillers per 100 words, 0.5 pauses a minute, 0.25 band). | Passing notes as context; comparing from two tellings | Owner ST3 and ST5. The margins are first guesses, to be checked on real retellings. |
| 97 | The native-language lens is a domain package `domain.lens` (profile model and validator, read-aloud texts and check, `LensReportBuilder`, `LoadLensUseCase`) that reads `speech`, `learning`, `practice` and `profile`; nothing imports it except the app. Profiles are assets `core/data/assets/lens/<code>.json` loaded by `data.lens.LanguageProfileRepositoryImpl`. | Profiles in Kotlin; user-importable profiles | Owner NL2. Profiles are reviewed text with citations, validated like packs, and not importable, so imported text cannot change what the lens says (Hard Rule 8). |
| 98 | Rhythm is a `RhythmMetrics` summary (nPVI-V, %V, VarcoV, ΔC, vowel count) computed from the aligner's phone tier in `SpeechAnalysisPipeline` and stored in the speech report JSON (`rhythm`, report version 3). Vowels are MFA IPA phones whose first character is a vowel letter; silence, spoken noise and gaps over 50 ms end a run, and nPVI pairs never cross a run. Phones are not stored. | Storing the phone tier; a schema change | Owner NL1 and NL6, decision 44 stands. Older reports decode with `rhythm` null. |
| 99 | Rhythm is shown as the user's own median and trend, never flagged. | Flagging against published nPVI-V ranges | NL4: the checked sources (Fuchs 2014: about 56 Indian vs 63 British English, read speech, hand segmentation; Sirsa & Redford 2013: no first-language effect between Hindi and Telugu speakers) used other measuring methods, so no range is defensible for forced-aligned phones. |
| 100 | Read-aloud checks are hidden practice exercises (`read_aloud_th`, `read_aloud_w_v`) opened from the lens; the result is worked out each time from the stored transcript (LCS match of normalised words, every occurrence of a target word counted). No check for consonant clusters or word-final consonants. | Storing per-word results in the report; a cluster drill | NL1 and NL6. The research found no checked source for cluster simplification or final-consonant changes in Telugu, Hindi or Tamil speakers' English, so those tendencies were left out (NL2). |
| 101 | AI-judged tendencies (articles, -ing with stative verbs, question word order) add no model call: they are hinted from established communication skills below 3.5, and the Baseline tags those AI weaknesses "possible native-language influence". | A lens-specific prompt; telling the model the first language | NL3: telling the model would prime it to find the expected patterns. |
| 102 | Weakness plan items are derived (`domain.plan`: `WeaknessPlanBuilder`, `LoadWeaknessPlanUseCase`), not stored: from the latest baseline's weaknesses and the recordings, skills and observations made after it. Targets and counts are first guesses in `WeaknessTargets` (fillers under 3 per 100 words, pace 120 to 160, AI skill 3.5; mastery on 3 separate days or 2 separate sessions; at most 3 open; margins 0.5, 5 and 0.25). | A `weakness_item` table; reading targets from preferences | Owner WP1–WP3. A stored copy could disagree with the recordings; deleting a recording now changes the plan honestly (decision 92 precedent). |
| 103 | The ranker is told about open items through its own small type, `learning.PlanFocus`, set on `RankingInput.planFocus`; `learning` does not import `plan` (decision 84). An item adds up to `PLAN_ITEM_MAX` (32, a skill four bands low) scaled by its gap, never under a quarter of that, with reason `RecommendationReason.PlanItem`, placed after review and slip in the reason order. `LearningPlanner.plan` keeps one drill per item per day and takes `todayMinutes` for day one only. | A second planner; a fixed daily slot per item | Owner WP4 and WP5. The 7-day plan already is the daily re-plan; the only missing input was the baseline. |
| 104 | An item reopens by itself: status is computed from the latest days and sessions, so a slip needs no extra rule (the `RegressionWatch` reopening in the plan was not needed). "Since your last practice" compares the plan with the same rules over evidence before the last recording day; AI-judged items cannot show a change there because skill levels are stored only as of now. "Skipped" is the plan rebuilt as of yesterday (`LearningPlanner.skippedYesterday`), an approximation that uses today's models and priorities. The weekly review is shown whenever the baseline is at least 7 days old. | Storing level history; storing yesterday's plan | Keeps it stateless; the limits are listed in PROGRESS Known issues. |
| 105 | Two model-free drills for pace, `pace_slow` and `pace_steady` (Delivery, target skill `pace_wpm`), so a pace item has drills of its own. | Reusing `explain_60s` only | Owner WP6. |
| 106 | Home and Progress read the weakness plan through the same `LoadWeaknessPlanUseCase` as the plan screen (decision 102), and Home's "today's plan" is `LearningPlanner.plan(...).days.first()` built from the same `RankingInput` as its recommendation, so the three views cannot disagree about open items. `LanguageProfile.aiDimensionKeys()` is the one rule for which AI skills may carry the native-language tag (Baseline and Progress). | A Home-only plan; a stored copy of today's session | Owner HP1–HP5. No new data or storage. |
| 107 | Dictation (CC12) is one app-wide `DictationController` (`speech`), not a feature: it records through the existing `AudioRecorder` to a temporary file in the cache, plans chunks with the VAD and `AsrChunkPlanner` as the Practice pipeline does, and transcribes under `ModelResidencyManager.withModel(ModelRole.ASR)`, so Whisper and the chat model are never resident together. Each field uses `ui.components.DictationMic` with a `DictationViewModel` per field; the pure rules for cleaning and inserting text are `domain.speech.DictationText`. It does not call `SpeechAnalysisPipeline`, because that saves a recording, a session and a report. | Live streaming recognition (Whisper is not streaming here); reusing the Practice pipeline (it stores audio and reports); a mic inside each screen's ViewModel | Owner: "for everything in our app we should have mic option not typing"; chose a mic beside every field with the keyboard still working. No new data or storage; offline guard unchanged. |
| 108 | An answer has an `AnswerMode` (`domain.evaluation`): `SPOKEN` for a recording, `TEXT` for a chat message, typed or dictated. A text answer is evaluated on the rubric without its delivery dimensions (`DeliveryDimensions.KEYS`: articulation, pronunciation, pace, fluency, intonation, vocal_variety, delivery), so neither the prompt nor the JSON schema offers them, and the prompt carries `PromptConstants.TEXT_ANSWER_NOTE`. The mode is not stored: it is read back from whether the assessment has a recording. Old text assessments are shown without delivery ratings through `DeliveryDimensions.forDisplay`. | A `spokenOnly` flag on `RubricDimension` (packs already stored in the database would not have it); one rubric for both with a "typed" note only (the model would still rate delivery) | Owner X3; Hard Rules 4 and 5. No schema change. |
| 109 | Long operations report steps, not text: `domain.common.ProcessingProgress` is an immutable list of `ProcessingStage`s with rules for start (earlier steps finish; one never started was skipped; going back is a new attempt), fail (the running step) and complete. `SpeechAnalysisPipeline` calls `onStage(ProcessingStage)` and only reports transcribing when a speech model is there; `EvaluateCommunicationUseCase` gained `EvaluationProgress.Saving`. One `ui.components.ProcessingStagesCard` draws both lists. Speech analysis and AI feedback stay two lists on their own screens: the measured report opens as soon as it is saved, before the AI runs, which is what "metrics as soon as they exist" asks. | One combined five-step list across Practice, the report and Evaluation (the AI runs only when asked, so its steps would wait indefinitely); a time estimate (none is measured reliably, redesign 3.5) | PLAN.md U2b. No data change. |
| 110 | A failed evaluation stores nothing (Hard Rule 4), so "failed" is not a stored state: a recording without an assessment is one that can be evaluated, whether its evaluation failed, was cancelled or never ran. `EvaluationRepository.observeAssessedRecordingIds()` (one query over the assessment table, communication rows only) lets Recordings and History show the state with `ui.components.FeedbackStatusRow`; both open the Evaluation screen by recording id, which evaluates the saved transcript. Which step failed is shown when it fails (U2b), not kept. | Storing failed attempts with their stage (a schema change for a message seen once); a retry button only on the Evaluation screen | PLAN.md U2c, UX redesign 3.5. No schema change. |
| 111 | An analysis in progress leaves a marker: `speech.PendingAnalysisStore` writes `<audio>.pending.json` (a `domain.practice.PendingAnalysis`: audio file name, exercise and story ids, duration, start time, a token for the app process) beside the encrypted take when analysis starts and deletes it after the report and the attempt are saved. A marker from another process means that analysis was killed; `InterruptedAnalyses.select` offers those whose audio exists and that no recording row names, and the store deletes the rest. Home offers the newest; Practice reopens it by file name (`practice?interruptedTake=`) in the stopped state, so the normal Analyse path runs. | A database table for pending analyses (a migration for a short-lived record); WorkManager to finish the analysis in the background (a new dependency, and the analysis needs the speech models in memory); resuming without asking | PLAN.md U2d. No schema change; the marker holds no user content. |
| 112 | Recording is kept alive out of sight by a foreground service of type microphone (`speech.RecordingService`) behind `RecordingKeepAlive`, which the Practice ViewModel calls (begin at start, paused or resumed, end at stop, error or clear) and whose notification actions arrive as commands (pause, resume, stop). The service records nothing and has no network: capture is the same `AudioRecorderImpl` loop. It is started only from the visible screen, as Android requires; if starting it is refused the recording simply behaves as before. The notification permission is asked just before a recording, explained in the consent text, and recording works if it is refused. Leaving Practice is guarded and stops and keeps the take (a marker with no owning process, so Home offers it). | Pausing on background (the first recommendation); moving the capture loop into the service (a larger change, and the take is lost less often than it is stopped on purpose); WorkManager (not for live capture) | Owner Y1: "keep recording". `FOREGROUND_SERVICE_MICROPHONE` was already declared. |
| 113 | Feedback is read in three levels (2026-12-19, PLAN.md U3). `Takeaways.of(report)` chooses up to two strengths (those that quote the answer first) and one priority (a problem that has a suggestion) from the validated report, so the first screen is a selection of what the model said and adds nothing (Hard Rule 4). `DimensionAreas` maps every rubric key to the `FocusArea` Progress already uses, adding the delivery and behavioural-framework keys, and unknown keys show as "Other ratings" so nothing is hidden. Delivery shows measured pace, pauses and fillers before and apart from the AI rating (Hard Rule 5). `EvidenceMatcher` highlights a quote in the transcript only on an exact match (case and white space ignored, as the validator does), the first occurrence of a repeated phrase, never a fuzzy one. `domain.attempt` compares an attempt with the last earlier one at the same exercise and refuses with a reason when they are not alike; it describes and never calls a change an improvement, and it changes no skill (Hard Rule 6). Rejected: highlighting approximate matches (a highlight must be words the user really said) and comparing against any earlier recording (pace on a different exercise says nothing). |
| 114 | A skill the user dismisses (2026-12-19, PLAN.md U5c) is kept in its own table, `dismissed_skill` (schema 9), not as a flag on `skill`, because skills are rewritten whenever they are recomputed and a rewrite must not undo the choice; it has no foreign key for the same reason. The repository reads it into `Skill.isDismissed`. A dismissed skill is still measured and still shown on Progress and Profile (Hard Rule 5: a measurement is not an opinion), but it no longer steers: the ranker ignores it as a weakness, a slip and a due-review reason, `ContextWeaknesses` and `RegressionWatch` skip it, the weakness plan drops its AI item and the next one moves up, and it is left out of the coaching prompt. Dismissal can be undone. "Delete all data" clears it. | A flag column on `skill` (reset by the next recompute); deleting the skill (it would come back with the next answer); hiding it from Progress too | PLAN.md U5c, owner Y3. Schema 9, migration 8 to 9 with an exported schema and an androidTest. |
| 115 | What the user does with a recommendation or a plan item is kept in one table, `recommendation_choice` (2026-12-19, schema 10, PLAN.md U6a to U6d): `NOT_TODAY`, `SOMETHING_ELSE`, `SKIPPED_IN_PLAN`, `MOVED_TO_TOMORROW` and `STARTED`, each with the activity, the time and the kind of reason the app had given (`reasonKey`, the reason's type name, no free text). `RecommendationChoices` is the pure rule: an activity set aside, skipped or moved is not offered again that calendar day; "Not today" is a rest day with no suggestion until tomorrow and can be undone; a moved item comes first tomorrow once. The plan is still not stored: it is rebuilt each time and the choices are applied to it. Reviews are capped at `LearningPlanner.MAX_REVIEWS_PER_DAY` (2) a day and the rest show as a count ("N more reviews are due"), never as a list. "Finished" is not stored: it is worked out from the attempts that already exist (see the outcome rule). Choices are local, are in the export and are removed by "Delete all data". Changing a goal, priority or daily time already rebuilds the plan at once because the plan observes the preferences. | A column on `exercise_attempt` for "from a recommendation" (misses chat, and conflates doing and being offered); storing the plan (goes stale and needs reconciling with every history change); free-text reasons (personal text for no use) | PLAN.md U6, owner decision Y4. Schema 10, migration 9 to 10 with an exported schema and an androidTest. |
| 116 | "Improved over four weeks" has one definition, `domain.attempt.FourWeekMeasure` (2026-12-19, PLAN.md U6e), and no screen may claim improvement any other way. Comparable means attempts at the same exercise, each usable as in `AttemptComparisons` (enough words, long enough, measures stored, not low-confidence speech recognition); different exercises are never mixed. Minimum evidence is one exercise with at least 4 usable attempts in the last 28 days, spread over at least 14 days. The median of the later half is compared with the median of the earlier half, only for measures with a target (pace, fillers; the caller passes the plan's target ranges so the package depends on no other), and counts as improved only if it moved towards the target by more than the usual run-to-run wobble. Length and pauses have no target and are never called improved. An AI rating is never an input, and the result changes no skill (Hard Rules 5 and 6). Below the minimum the answer is "not enough evidence" with the reason (no repeated exercise, too few attempts, too close together). | Comparing first and last attempt (one lucky take decides); pooling exercises (pace on a different task says nothing); counting the AI's bands as improvement (opinion, and it drifts) | PLAN.md U6e, Hard Rules 5 and 6. No schema change. |
| 117 | The story rubric has a golden set (2026-12-19, owner review): `evaluation.StoryGoldenSet`, twelve spoken-style stories, two of each shape (well structured, no conflict, no resolution, over-detailed, strong emotional arc, flat chronology), each hand-labelled on all six story dimensions by one labeller. `StoryGoldenScoring` reports within-one-band agreement (gate 60 %, as the communication set), shape probes (each shape names dimensions a fair judge must put at band 2 or lower, or 4 or higher; gate 70 %), run-to-run consistency over repeat runs (bands spanning at most one; gate 80 %) and whether flawed stories got a problem named. The probes exist because a model that rates everything 3 passes agreement loosely. Gates are first guesses. Run on a device by `DeviceEvaluationBenchmarkTest#testStoryGoldenSet` (default two passes); logged, not asserted |
| 118 | Native-language lens findings are shown in four labelled parts (2026-12-19, owner review): possible influence (possibly, not indicated, not judged, not known yet; never yes), evidence observed, confidence with its reason, and a suggested exercise, by `lens.LensFindings`. Read-aloud results are low confidence however many readings there are, until the proxy is validated on Indian English speech; AI hints are low confidence (opinion joined to a profile hypothesis); rhythm is never judged and at most medium. Possible influences are listed first. The profile validator now also refuses defect, error, mistake, incorrect and mispronounce in profile text |
| 119 | Pace and filler targets are the user's (2026-12-19, owner review): `profile.SpeakingTargets` (default 120 to 160 words a minute, at most 3 fillers per 100 words, the first guesses of decision 102) stored in the profile preferences, only when changed; limits 80 to 220 with a span of at least 10, and 0.5 to 10. The weakness plan and the four-week measure use them; Settings shows them as starting points with the user's usual pace and filler rate (`UsualSpeakingRule`: medians of the last 10 measured recordings, from 5). The baseline's weakness limits (decision 93) and the speech report's "well-paced" observation stay fixed |
| 120 | Dictation only stops a recording it owns (2026-12-19): `AudioRecorder.stop()` stops whatever recording is active, so `DictationController` calls it only after its own capture has delivered audio, and otherwise cancels its own job, which releases the recorder only if that job opened it. Before this, tapping a field's mic while a Practice recording ran in the background, then stopping or leaving the field before the busy error arrived, could end the practice recording |
| 121 | The baseline can be done in parts (2026-12-19, owner review). It already kept its round in the stored attempts; the screen now says so, shows the tasks still to do with the minutes left (`BaselineProgress.minutesLeft`: each task's length plus 90 s), and shows early measurements of the round under way (`BaselineReportBuilder.early`: median pace and fillers of the recordings measured so far), labelled incomplete and never ranked. A finished round whose answers are not all AI-reviewed is labelled incomplete; its measured results never wait for the reviews |
| 122 | Visual redesign (2026-12-19, owner review of the mockups). Warm palette (Paper, Ink, Coral for the primary action and AI opinion, Teal for measured values), flat bordered cards, one primary action per screen, evidence labels on every value. Four destinations Home, Learn, Practice, Improve with Profile and Settings behind a profile control (replaces the tab names of decision 28, same four-tab shape). Headings in bundled Plus Jakarta Sans (no downloadable fonts: hard rule 1), body in the system sans; no new UI library. Contrast of every token pair computed and to be pinned in `ContrastTest`. Specified in docs/ux/DESIGN-SPEC.md; work ordered as PLAN.md Phase 5 |
| 123 | Deleting a practice entry from History also deletes its recording and encrypted audio, after a confirmation that says so (2026-12-20, DESIGN-SPEC.md 6.6). Before, the session row was removed and the audio stayed on the device with no way to reach it from History |
| 124 | Engagement (2026-12-20, the owner asked for everything remaining, taken as accepting X6 items 1 and 2): `learning.WeeklySummaries` and `learning.Milestones` work from stored data when Home is open; the summary is offered until closed, once per week starting Monday, and only if something was practised before today; each milestone is shown until closed. Seen state lives in the profile preferences; no schema change. No reminders, notifications or streaks |
| 125 | A noticed skill can be deleted as well as dismissed (2026-12-20, DESIGN-SPEC.md 6.6; extends 114): the skill row goes, and its observations and review cards with it through the foreign keys, after a confirmation. Recordings and measurements stay, and a later evaluation can create the skill again |
| 126 | The end-of-chat summary runs no model (2026-12-20): it counts the user's messages and words and picks strengths and priorities from the ratings already asked for (`session.ChatSummaries`, using `Takeaways`), labelled AI opinion. "Practise with this" passes a passage title to the recording screen for display only; imported text never reaches a prompt through it (hard rule 8) |
| 127 | The light theme is the default (2026-12-21, owner's design review): `ThemeChoice.DEFAULT` is `LIGHT`, used where no choice is stored, so a new install or one that never opened Appearance is light even on a device set to dark. Dark stays as a chosen theme under Settings, Appearance, with Same as device; a stored choice is never changed. System bar icons follow the app theme (`SystemBarIcons`), so a light app on a dark device keeps dark icons |
| 128 | Home refinements from the owner's design review (2026-12-21): smaller greeting on wide screens; before the first baseline the upcoming cards are tagged Optional under "Optional before your baseline" (`HomeStages.kindOf`), the progress panel shows baseline completion and time left, and the story bank sits under "Personalised learning". Layout is unchanged |
| 129 | Practice refinements from the owner's design review (2026-12-21): the tab shows three drills (`HubDrills.pick`, ones that can start first) as a row of cards with a coral rule for recommended, a teal rule for revision due and none for optional; "See all drills" sits beside the drills title; Baseline, Story Bank and the lens are equal-weight cards in one row; a mode or drill that needs a model is muted and short ("Needs the AI model · tap to set up"), the header chip stays the one persistent model status, and an unavailable mode is listed after the available one. The Set up link stays on a mode card, as 6.2 requires |
| 130 | Improve before the first baseline is a guided start, not an empty message (2026-12-21, owner's design review): the starting-point card with its one primary action, the four areas with what each covers, and how improvement is calculated, all from existing strings and the baseline progress; no new rule, no invented figure. The old centred empty panel and its five strings are removed |
| 131 | Library first use (2026-12-21, owner's design review): with no documents the Library shows an import explanation and one primary Import button, a visible privacy panel, and the real built-in coaching packs, instead of six empty folders and a search box. `KnowledgeLibraryUiState.showFirstUse` needs `isLoaded` so a not-yet-read list is not taken for an empty one. The privacy wording repeats only what hard rule 1 and the delete behaviour already guarantee |
| 132 | Settings regrouped (2026-12-21, owner's design review): every section has a rule, a larger heading and a line saying what it holds. Practice leads with a larger Focus mode card that says On or Off, then the live coach. Speaking preferences (pace and filler targets, the filler lexicon) are their own section, apart from AI models and storage, which now also holds the AI writing settings that were under Advanced (removed). The context-dependent filler list explains when its words count (sentence start, or pauses of 150 ms or more on both sides, as `FillerLexicon` defines). Restoring the filler defaults and the starting targets each ask first, like Reset Application Data, which is now an outlined button in a last "Delete your data" section |
| 133 | Evidence, confidence and a suggested practice behind each noticed skill (2026-12-21, owner's design review of Profile): `learning.SkillInsights` counts, from stored observations, how many reviewed answers scored below the pass score (3 of 5, `isPositive`) out of all, and across how many sessions; gives a confidence of Low, Moderate or High from the answer count, the session count and the spread (High: 8 or more answers, 4 or more sessions, spread 0.75 or less; Moderate: 5, 3 and 1.25; otherwise Low; none while the skill is provisional, so hard rule 6 holds); and suggests an activity that declares it trains the skill, only for a rated, kept skill with a weak answer or a regressing trend, preferring one that needs no model, never a made-up one. Confidence is the app's own measure and the card says so. **The thresholds are my proposal and need the owner's review.** A free-text "Observed: you speak faster when explaining technical concepts" is not built: no stored data says that, and the app does not infer it |
| 134 | The plan explains itself (2026-12-21, owner's design review of Your plan): the screen opens with a weekly objective built from the open weaknesses of the latest baseline (their names and targets, how many are done, found by the baseline on a date) and a "How your plan has changed" summary counting items that moved toward or away from target since the last practice day (`plan.PlanSummary`, from `SinceLastPractice`). Each day shows a completion indicator: today counts items practised out of items planned (`PlanDay.doneCount`), later days only say how many are planned, because they have not happened. Each exercise carries its kind tag and a "Why:" line using the ranker's own reason, the same words Home uses. Baseline tasks are not in the plan (the baseline is its own measurement); the practice list is headed "Regular practice" and says so. **Not built:** a comparison with last week's plan, because the plan is rebuilt from history each day and never stored, so there is no earlier plan; storing weekly snapshots to enable it would be a new table and migration, left for the owner to decide |
| 135 | One model status per list, one loading state (2026-12-21, owner's priority list P1 and P2): the full drill list shows one `ModelStatusChip` at its top when a speech or AI model is missing, and each drill that needs one only says what it needs, with no "Set up" button repeated per row (`ExerciseCard.showSetUpAction`); the Practice tab's mode cards keep their own "Set up" because they are the entry points. Every screen's bare spinner is replaced by `LoadingState` (a spinner and the word "Loading…"); nine screens use it, and Analytics keeps its own "Analysing" status. `ErrorPanel` already existed and is unchanged. **Not done:** the P2 "refine spacing and typography" has no specific finding and needs a look at real screens on the tablet and phone first; error states are not yet made uniform across screens, because each screen's errors differ (a failed model download is not a failed import) and that wants a per-screen pass |
| 136 | One definition of buttons, and a guard that keeps it so (2026-12-21, owner's architectural recommendation): the theme layer the review asks for already existed (a Material colour scheme per theme, `VaagmiColors` through a `CompositionLocal`, typography, `VaagmiTokens` for spacing, radii and sizes, status colours, `VCard`, `FlatCard`, the status chip). The audit found no hard-coded colour and no direct Material `Card` anywhere, but 45 direct Material `Button` and `OutlinedButton` calls, drawn as a 40 dp pill while `PrimaryButton` drew the design's 12 dp radius at 48 dp. `VButton` and `VOutlinedButton` (`ui/components/Buttons.kt`) now hold the radius, minimum height and colours once; `PrimaryButton` and `SecondaryButton` are built on them and every screen's direct call was switched. Visible effect: those buttons become 48 dp tall with the design radius, so a dense row may grow by 8 dp. `DesignSystemGuardTest` fails the build on a colour literal, a direct Material button or a direct Material card outside the theme and the design components. **Left as they are:** `TextButton` (77 uses, shape rarely visible), 23 `RoundedCornerShape` literals in screens (7 are 12 dp, probably the control radius; each needs a look to know), one 11 sp label in Conversation |
| 137 | A new communication golden set (2026-12-22, owner's decision): twenty everyday answers replace the software-topic ones left from the interview features, four each of good, rambling, vague, weak in grammar, and well said but wrong; the owner approved the proposed labels unchanged. The old labels held no band 3, so answering 3 every time agreed with 15 of 20, the same as the last recorded run and above the 60% gate; the new spread limits any one repeated band to 11 of 20. `transitions` and `vocabulary` are now judged; `articulation` is not, because a transcript cannot show how speech sounds. `GoldenScoring` (domain) counts within-one, exact and the best repeated-band score, the device test logs all three, and `GoldenSetTest` keeps the coverage and the spread. **The 15 of 20 result belongs to the old set; the new one has not been run.** |
| 138 | An improved passage that breaks its own rules (blank, the same as the original, a rewrite of the whole answer, psychological wording) is removed; scores, strengths and problems are kept and no retry is made. (2026-12-22, after golden-15 on the tablet lost its whole report this way.) | retry first and remove only on the second failure; keep rejecting the report | The rewrite is an extra. A retry cost minutes on the tablet, and a second failure left the user with no feedback. Same reasoning as decision 37 |

## 18. Risk register

| # | Risk | Likelihood | Impact | Mitigation and gate |
|---|------|-----------|--------|---------------------|
| R1 | **ASR drops fillers.** Many recognizers are trained on cleaned transcripts and omit "um" and "uh", which breaks F6.4 and D11. | High | High | M1 benchmarks each ASR candidate on a scripted recording with known fillers and repetitions. Gate: at least 80 % of unambiguous fillers recovered. If none passes: try prompt-biasing where the model supports it; otherwise add an acoustic filled-pause detector (long, voiced, flat-pitch, low-energy-change segments not covered by a recognized word) and report filler counts with low confidence. |
| R2 | 3–4B models too slow or too large on the target phone | Medium | High | M1 benchmark against section 4 targets; fall back to a smaller model; evaluation calls are short and split. |
| R3 | Small models judge technical correctness unreliably | High | High | Bands not percentages; evidence quotes verified; `not_assessable` allowed; confidence shown; UI labels AI judgments as opinions (F12.3). Golden-set test in M5 measures agreement with hand-labelled answers; results are recorded, not assumed. |
| R4 | Grammar-constrained JSON still fails validation | Medium | Medium | One retry at lower temperature, then a visible "evaluation unavailable" state. Never store unvalidated output. |
| R5 | Out-of-memory kills during model switches | Medium | High | Residency manager; context capped by RAM; `onTrimMemory` handling; smoke test at import. |
| R6 | Word timestamps unavailable or coarse for the chosen ASR | Medium | Medium | Pause metrics come from VAD, not ASR, so they survive; location and filler-adjacency degrade to "unknown" with lower confidence. |
| R7 | PDF text extraction is poor or the library is unmaintained | Medium | Medium | Confirm in M1 with real PDFs; fall back to the platform's PDF text API on Android versions that have one; otherwise ship PDF last and say so. |
| R8 | Model and voice licences restrict distribution | Medium | High | Licences recorded in docs/MODELS.md before a model enters the catalog; the app bundles no weights and shows the licence before each download. |
| R9 | Network access creeps beyond model download, or a download source disappears or requires login | Medium | High | Confinement tests (section 4) fail the build on any other network use; host allow-list; manual import always works as the fallback; prefer models downloadable without an account. |
| R10 | Prompt injection through imported documents or packs | Medium | Medium | Evidence and policy are delimited and declared non-authoritative; the LLM has no tools or write path; packs have a closed schema. |
| R11 | Phase 1 scope (sixteen screens, twenty workflows) slips | High | Medium | Vertical milestones that each end in a working, device-tested slice; report and interview screens shared. |
| R12 | Battery and heat during long interviews | Medium | Medium | Thread cap, no background generation, measure a 20-minute interview in M9. |
| R13 | Interview content evaluation (6-dimension technical rubric) fails validation more often than the 2-dimension cases seen in M5's spot checks: observed on-device with SmolLM2 1.7B, the model restated the same paraphrased sentence as "evidence" for all six dimensions and used literal `"[]"` placeholders for strengths/problems, failing both the original and retried attempt. | High (observed, not hypothetical) | Medium | Decision 14 makes the failure visible to the user rather than silent. Root fix (not yet done): measure failure rate specifically on the 6-dimension content schema across the M6 Task 9 golden-set extension before deciding whether to simplify the schema (fewer required fields), raise retry count, or require a larger default model for interview content scoring specifically. |
