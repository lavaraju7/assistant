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
```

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
- `improved_example` rewrites one quoted passage, not the whole answer (F4.3).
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

## 9. Interview engine (F7)

One state machine, three modes (A8):

```
Configure(mode, topic, difficulty, pack) → Ask → AwaitAnswer(text | voice) → Decide ─┬─► FollowUp → AwaitAnswer
                                                                                    ├─► Challenge → AwaitAnswer
                                                                                    └─► NextQuestion → Ask … → Report
```

- **Question generation** uses the model's own knowledge, guided by the pack's question guidance, the topic, the difficulty, and a list of recent question summaries to avoid (F7.6). Retrieved evidence is offered only when the user chose "from my library".
- **Decide** is a small grammar-constrained call returning `{ "action": "follow_up" | "challenge" | "next", "reason": "…" }`. Code enforces limits: at most two follow-ups per question, challenge only when challenge mode is on.
- **Adaptive selection (F7.7):** topic is sampled with weight toward weak and due-for-review skills (section 11); difficulty moves one step up after two consecutive answers with content bands of 4 or more, one step down after two of 2 or less.
- **Behavioural mode** applies a framework (STAR, CAR or SOAR, chosen by the user or the pack); the communication rubric adds one dimension per framework element.
- **Persistence:** state is written after every transition, so an interview killed mid-answer resumes at the same question (N3).
- **Report:** per-question content and communication assessments, speech report when voice was used, and a summary produced from the stored assessments — not by asking the model to re-judge the whole interview.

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
- **Exercise recommendation (F11.2):** exercises declare the skills they target. Ranking = due review cards first, then weakest non-provisional skills, then least recently practised. Deterministic; no LLM call.
- **User control (F10.5):** the profile screen lists every memory item and skill with its evidence. The user can edit, mark wrong (status `rejected`, excluded everywhere, pattern suppressed), delete, export, or wipe all.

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
| `exercise_attempt` | practice log | exercise id, pack id, session id, at, outcome |
| `review_card` | spaced repetition | skill key or topic, box, due date |
| `document` | library items | id, title, category, format, path, status, metadata JSON |
| `chunk` (+ FTS) | retrieval units | document id, index, section, page, text, embedding BLOB, embedding model id |
| `coaching_pack` | every version | id, version, JSON, active flag, origin |

Settings (filler lexicon, thresholds, retention period, theme) live in DataStore.

**Files:** recordings, imported documents and models live in app-private internal storage. Recordings are encrypted with AES-GCM using a Keystore key and decrypted to a cache file for playback and analysis, deleted afterwards. Models and imported documents are not additionally encrypted (they are not personal recordings and re-encrypting gigabytes is wasteful); they rely on Android file-based encryption.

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
| G1 adaptive learning | `skill_observation` history already stores context (topic, mode, difficulty) |
| G2 advanced speech, replay | `transcript_word` timings and `speech_observation` rows drive the synchronized replay; new metrics add fields under a new `metricsVersion` |
| G3 live coach | consumes the live VAD segment flow and windowed rate; no LLM involved |
| G4 advanced interviews | new states and personas in the interview state machine and policy block |
| G5 knowledge intelligence | pack import/export reuses the pack validator; graph relations are new tables |
| G6 LoRA | `LlmConfig` gains an adapter path; curation reads `assessment` rows the user approves |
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
