# Product Specification

Offline Personal Communication Coach for spoken English (Android). Named Vaagmi. (Until 2026-12-19 this was an interview assistant; see section 17.)

This is the requirements source of truth. Every requirement has an ID; PLAN.md tasks and tests refer to these IDs.
Where this file and ARCHITECTURE.md disagree on *what* to build, this file wins. On *how* to build it, ARCHITECTURE.md wins.

## 1. Product

A personal coach, not a generic chatbot. It builds an understanding of how one user communicates in English, finds their weaknesses with evidence, and gives them a plan to break those weaknesses that adapts every day to how they performed. It covers clarity and structure, storytelling, delivery (pace, pauses, fluency, voice) and language (grammar, vocabulary, sentence construction), and it takes the user's native language into account as a possible influence on their spoken English (section 17).

Everything runs on the device. After installation and model provisioning, no internet connection is needed or used.

## 2. Principles

| ID | Principle |
|----|-----------|
| P1 | **The AI is not limited to its knowledge repository.** The model uses its pretrained knowledge to ask questions, generate original and hypothetical questions, follow up, challenge assumptions, evaluate answers on any topic, find reasoning gaps, explain concepts, and hold open discussions. The repository adds context, evidence, frameworks and references. |
| P2 | **Intelligence is separate from memory.** Six sources stay distinct and are never merged into one store: foundation model knowledge, imported knowledge, personal user memory, session history, coaching policies, evaluation rubrics. |
| P3 | **Learning without retraining.** Improvement comes from profiles, history, recurring-weakness detection, feedback, adaptive policies, exercise recommendations, retrieval and spaced repetition. Fine-tuning is an optional future capability. |
| P4 | **Communication and knowledge are evaluated independently.** A correct answer explained badly and a fluent wrong answer must both be visible as such. |
| P5 | **Privacy by design.** Recordings, transcripts, assessments, memory and documents stay on the device. Nothing is uploaded. |

## 3. Phase 1 requirements

### F1 Core application
F1.1 first-launch onboarding · F1.2 local user profile · F1.3 goals and preferences · F1.4 model installation and management · F1.5 model availability checks · F1.6 storage management · F1.7 offline indicator · F1.8 settings · F1.9 session history · F1.10 data export and deletion · F1.11 error handling · F1.12 model load/unload · F1.13 memory-usage management · F1.14 battery-conscious inference · F1.15 all essential features work in airplane mode.

### F2 Local LLM engine
F2.1 load quantized instruction-tuned models · F2.2 local generation · F2.3 multi-turn · F2.4 configurable context length · F2.5 streaming tokens · F2.6 cancellation · F2.7 structured JSON output · F2.8 temperature and sampling parameters · F2.9 inference memory management · F2.10 conversations persisted · F2.11 graceful load failure · F2.12 model registry, no hardcoded model · F2.13 benchmark 2B–4B quantized models · F2.14 never run several large models at once unless the device justifies it.

### F3 General AI conversation
F3.1 discuss technical and non-technical topics · F3.2 explain concepts · F3.3 ask questions · F3.4 challenge the user's ideas · F3.5 help the user express thoughts · F3.6 identify unclear explanations · F3.7 suggest better sentence structures · F3.8 open-ended conversation · F3.9 questions need not exist in the repository · F3.10 clearly distinguish model knowledge, retrieved evidence, and uncertainty.

### F4 Communication coaching engine
F4.1 Evaluate ten dimensions: articulation, logical structure, clarity, conciseness, storytelling, sentence construction, vocabulary, grammar, transitions, explanation quality.
F4.2 Each evaluation gives: what went well, specific problems, why each problem hurts communication, suggested improvements, one improved example, one practical exercise.
F4.3 Do not rewrite every response automatically; preserve the user's meaning and speaking style.
F4.4 Output is structured.

### F5 Speech recognition and audio capture
F5.1 recording · F5.2 playback · F5.3 pause/resume · F5.4 offline speech-to-text · F5.5 timestamped transcription · F5.6 speech segmentation · F5.7 microphone permission handling · F5.8 audio format validation · F5.9 recording storage management · F5.10 audio deletion · F5.11 transcription confidence where available · F5.12 incremental processing where possible · F5.13 no remote speech API.

### F6 Speech intelligence engine (first-class; analyses audio, not only transcripts)
F6.1 **Pace:** overall words per minute, articulation rate, pace consistency, pace variation, total duration, actual speech duration.
F6.2 **Pauses:** count, average duration, maximum duration, frequency, pause ratio, locations, between-sentence pauses, within-sentence pauses, extended silence.
F6.3 Differentiate natural, thinking, hesitation, emphasis and potentially unnecessary pauses. Silence is not automatically penalized.
F6.4 **Fluency:** filler words, repeated words, unnecessary restarts, hesitations, incomplete phrases where detectable.
F6.5 Default fillers: um, uh, hmm, basically, actually, you know, like, so. The filler vocabulary is user-configurable.
F6.6 **Acoustics:** pitch / fundamental frequency, pitch variability, loudness / intensity, speech energy, voice activity, speech rhythm, basic intonation.
F6.7 Every session produces: speech metrics, transcript, timestamped observations, improvement areas, positive observations, suggested exercises.
F6.8 Every metric carries measurement confidence and limitations.
F6.9 Never infer personality, intelligence or psychological confidence from acoustics.
F6.10 Use personalized baselines, not universal speaking-rate or voice norms.

### F7 Interview intelligence engine — removed 2026-12-19
Interview practice (technical, behavioural, scenario, loops, interviewer styles) was removed from the product by the owner (PLAN.md Phase 3, decision 87). The requirements F7.1–F7.9, D5–D7, G4 and G7 are void. Behavioural stories live on as storytelling (section 17).

### F8 Knowledge repository
F8.1 Formats: PDF, EPUB, TXT, Markdown, JSON.
F8.2 import · F8.3 metadata extraction · F8.4 categorization · F8.5 chunking · F8.6 local embeddings · F8.7 keyword search · F8.8 semantic search · F8.9 hybrid retrieval · F8.10 document references · F8.11 source attribution · F8.12 deletion · F8.13 re-indexing.
F8.14 Categories: technical knowledge, storytelling, communication techniques, evaluation rubrics, coaching methodologies, user notes.
F8.15 The repository never restricts general question generation or reasoning (P1).

### F9 Coaching policies and packs
F9.1 Configurable packs, e.g. Communication Mastery, Technical Interview, Senior Engineer Interview, System Design Interview, Storytelling, Leadership Communication.
F9.2 A pack may contain: coaching instructions, evaluation criteria, exercises, question-generation guidance, assessment rubrics, reference documents.
F9.3 Packs are versioned, validated, reversible and stored locally.
F9.4 Imported content can never override the app's core safety and privacy instructions.

### F10 Personal memory and learning engine
F10.1 Track: strengths, weaknesses, communication preferences, technical knowledge gaps, interview performance, recurring mistakes, speech patterns, attempted exercises, improvements, regressions, learning goals.
F10.2 Implement: skill profiles, historical assessments, recurring-pattern detection, confidence tracking, adaptive exercise recommendations, spaced repetition, difficulty adaptation.
F10.3 One isolated response never changes a skill score.
F10.4 Supporting evidence is retained for every assessment.
F10.5 The user can inspect, correct, export and delete personal memory.

### F11 Daily practice and exercises
F11.1 Exercises: explain a concept in 60 seconds; the same concept in two minutes; describe a project with STAR; summarize a complex idea; answer an unexpected interview question; explain a trade-off; speak without filler words; practise structured explanation; practise transitions.
F11.2 Recommendations are driven by weaknesses.

### F12 Progress dashboard
F12.1 Shows: communication progress, interview performance, pace trends, pause trends, filler trends, articulation and clarity assessments, technical correctness, recurring weaknesses, exercise completion, historical comparison.
F12.2 Clear visualizations.
F12.3 Subjective AI scores are never presented as objectively measured facts.

### F13 Screens
Home dashboard · AI conversation · Speaking practice · Communication evaluation · Speech analytics · Knowledge library · Coaching packs · Progress dashboard · Exercise recommendations · Personal profile · Model management · Settings and privacy.
F13.1 Navigation is simple; a speaking exercise starts within two taps from Home.

## 4. Non-functional requirements

| ID | Requirement |
|----|-------------|
| N1 Offline | No cloud inference, remote speech processing, authentication server, remote analytics, mandatory connection, or hidden network request. |
| N2 Performance | Optimized model loading, streaming generation, managed inference memory, no unnecessary simultaneous models, cancellation, efficient recording processing, no excessive background CPU. |
| N3 Reliability | Interrupted sessions handled, restart recovery, persisted session state, no database corruption, imported resources validated, incompatible models handled gracefully. |
| N4 Privacy | Encrypted local storage for sensitive data, explicit recording consent, user-controlled retention, recording deletion, memory deletion, data export, transparent permissions. |
| N5 Extensibility | Model-runtime, ASR and TTS abstractions; pluggable rubrics; versioned policies; versioned database migrations. |

## 5. Engineering standards

E1 Clean Architecture where it adds real separation · E2 domain logic independent of Android UI · E3 strongly typed domain models · E4 JSON schemas for LLM evaluation output · E5 validate every LLM output before storing · E6 the LLM never mutates application state directly · E7 deterministic metrics kept separate from model judgments · E8 unit tests for evaluation logic · E9 integration tests for model and speech pipelines · E10 offline acceptance tests · E11 all model dependencies and licenses documented · E12 no unnecessary abstraction or premature optimization · E13 no placeholder screens presented as finished · E14 no engine is claimed to work until tested on a real device · E15 every AI assessment stores rubric version, model version, evidence and confidence.

## 6. Phase 1 Definition of Done

Phase 1 is complete only when a user can do all of the following on a real device, with none of it mocked:

| # | Workflow |
|---|----------|
| D1 | Install the application and its model assets |
| D2 | Use the AI without internet connectivity |
| D3 | Have a meaningful text conversation |
| D4 | Ask questions outside imported knowledge |
| D5 | ~~Conduct a mock technical interview~~ (void, section 17) |
| D6 | ~~Conduct a behavioural interview~~ (void, section 17) |
| D7 | ~~Answer dynamically generated follow-up questions~~ (void, section 17) |
| D8 | Practise speaking through the microphone |
| D9 | Receive offline speech transcription |
| D10 | View speaking pace and pause analysis |
| D11 | Identify filler words and repetitions |
| D12 | Receive communication feedback |
| D13 | Import personal knowledge resources |
| D14 | Ask questions grounded in those resources |
| D15 | Receive assessments based on personal history |
| D16 | See progress across multiple sessions |
| D17 | Receive recommended exercises |
| D18 | Close and reopen the app without losing history |
| D19 | Manage personal data locally |
| D20 | Use all essential features in airplane mode |

## 7. Phase 2 requirements (extends Phase 1; still fully offline)

G1 **Adaptive learning:** persistent weaknesses, context-specific weaknesses, regression, topic-level knowledge gaps, difficulty tolerance, exercise effectiveness; learning plan personalized from historical evidence.
G2 **Advanced speech:** better word-level alignment, advanced pause classification, better hesitation detection, prosody, detailed pitch and intonation, pronunciation assessment, phoneme-level analysis where suitable, breath groups, context-aware delivery assessment, speaking-style comparison. Delivery replay with synchronized transcript, waveform, pause markers and filler highlights.
G3 **Live coach:** detect excessive pauses, prolonged hesitation and excessive speed; discreet feedback; configurable interruption; never constant interruption; detailed feedback still available afterwards.
G4 *(void 2026-12-19, section 17)* Advanced interviews.
G5 *(removed from the roadmap 2026-12-08, decision 78; only the fixes in section 16 were built)* **Knowledge intelligence:** pack import/export, versioned bundles, knowledge-graph relationships, cross-document reasoning, resource quality assessment, conflicting-source detection, stronger hybrid retrieval; packs updated through local files.
G6 *(removed from the roadmap 2026-12-08, decision 78; not built)* **Optional model personalization (LoRA or similar):** user-approved data, example curation, privacy-preserving export, external training workflow, adapter compatibility checks, evaluation before installation, versioning and rollback. Never train automatically on every interaction; unreviewed feedback is never treated as correct training data.
G7 *(void 2026-12-19, section 17)* Coaching styles for interviewers.

## 8. Amendments to the original brief

The original brief was reviewed before this file was written. These changes were made and are binding:

| ID | Amendment | Why |
|----|-----------|-----|
| A1 | **The network is used for one thing only: downloading model files when the user taps Download.** Nothing else in the app may touch the network, no user data is ever sent, and manual import from a local file remains available. (Owner decision, 2026-11-17.) | The brief allows "initial model provisioning"; confining network code to one class keeps N1 checkable by an automated test. |
| A2 | **Five Gradle modules**, not eighteen; the suggested modules become packages. | Eighteen modules before any code exists is cost with no benefit (E12). |
| A3 | **Two native runtimes only:** llama.cpp (chat and embeddings) and sherpa-onnx (ASR, VAD, optionally TTS). | Each native dependency is an ABI, size and maintenance burden. |
| A4 | **One heavy model resident at a time**, enforced by a residency manager. | A 3–4B model, an ASR model and an embedding model do not fit together in a phone's RAM budget. |
| A5 | **LLM scores are 1–5 bands with mandatory quoted evidence**, not 0–100. | Small models cannot produce stable fine-grained scores; false precision violates F12.3. |
| A6 | **Deterministic speech metrics appear immediately; LLM feedback streams in afterwards.** | On-device generation takes tens of seconds; the user should not wait on it to see pace and pauses. |
| A7 | **Filler detection is a named technical risk with a go/no-go gate**, not an assumption. | Common ASR models silently drop "um" and "uh". See ARCHITECTURE.md risk R1. |
| A8 | **Technical and behavioural and scenario interviews are one screen with three modes** and three Home entry points. | Same state machine; three copies would triple the bugs. F13 is still satisfied from the user's view. |
| A9 | **Target device: arm64-v8a, Android 10 (API 29) or later, 8 GB RAM.** All benchmarks and performance targets are for 8 GB. 6 GB devices are supported with a smaller model on a best-effort basis. (Owner decision, 2026-11-17.) | The brief named no device; benchmarks need a target. |
| A10 | **English only in Phase 1.** (Owner decision, 2026-11-17.) | Filler lexicons, sentence segmentation and ASR choice are language-specific. Other languages are a later, explicit decision. |

## 9. Personalized home (M10; owner-approved 2026-12-06)

Source: the "Homepage Redesign — Product & Implementation Specification" brief. This section refines F1.3, F11.2, F12 and F13 for the Home screen; everything above still applies.

| ID | Requirement |
|----|-------------|
| H1 | **Learning tracks.** Communication and Interview, each with on/off, a share of a priority split (in steps of 10%; the enabled tracks' shares add up to 100% and each enabled track has at least 10%; a disabled track has 0%), chosen objectives from a fixed list per track, and preferred session length (5, 10, 15, 20 or 30 minutes). At least one track is on. The defaults are both on at 50/50; onboarding suggests both but never forces an equal split. Changing them affects future recommendations only and never deletes history. |
| H2 | **Deterministic recommendation** from track preferences, due review cards, weak non-provisional skills, recent practice balance, unpractised activities, and installed models. Activities in a disabled track, or needing a model role that is not installed, are never recommended. Every reason is built from stored data only; no observation is invented. No LLM call (E6). |
| H3 | **Recommendation contents:** activity id and type, track, target skill, reason, estimated minutes, score, required model role, required pack id if any, and the time it was computed. |
| H4 | **Fallbacks**, each a typed result: first-time user → a starting point (below); returning user with no personal signal → a general practice activity; missing model → name the missing model and offer activities that can run; nothing eligible → an empty state that says why. |
| H5 | **Track progress** is the mean 1–5 band of the track's non-provisional AI-judged skills, shown with "based on N sessions", never as a percentage (A5, F12.3). Measured speech metrics are shown beside it as trends and never mixed into it (P4, E7). Interview progress is also broken down by mode: technical, behavioural, scenario. |
| H6 | **Combined progress** = Σ wₜ·vₜ / Σ wₜ over enabled tracks that have data, where vₜ is the H5 value and wₜ the track's share of the priority split. It is marked provisional when any enabled track has no data, and hidden when none has data. A track with no data is left out, never counted as zero. Practice completed is shown separately from measured skill. |
| H7 | **Continue learning:** the most recent resumable session (an interview with an unanswered question, else a chat) opens in its own screen. The section is hidden when nothing can be resumed. |
| H8 | **Model status** has three states: loaded and ready; installed but not loaded (normal, loads when needed); required model missing. It is checked against the model role the recommended activity needs, not only the chat model. No general "ready" sign is shown while a required model is missing. |
| H9 | **Home order:** header and status → today's practice → progress (with day streak and estimated practice time) → continue learning. A bottom bar gives Home, Practice, Progress and Library. The Practice tab holds the practice modes grouped by track and the secondary resources (owner decision O5, 2026-12-06). A first-time user (no priorities saved) sees track setup and a starting point, with no progress section. Every existing feature stays reachable within two taps of Home (F13.1). |

**Starting point (H4):** existing activities only, one at a time: the `explain_60s` drill for Communication, a technical interview for Interview. The higher-priority enabled track goes first (Communication on a tie); the other track's starting point follows once the first is done.

## 10. Screen redesign (M11; owner-approved 2026-12-06)

Source: the owner's ten-screen mockup set. These screens follow the mockups' structure, within sections 3–9 above: AI ratings are 1–5 bands (A5, F12.3), measured and AI values are kept apart (P4, E7), and no change is shown from one answer (F10.3).

| ID | Requirement |
|----|-------------|
| S1 | **Progress dashboard** has Overview, Communication and Interview tabs. Overview: the combined rating ring with its 7-day change (S8), session, practice-time and day-streak tiles, a band bar per track, and "Recent improvement" (skills whose trend is improving). |
| S2 | **Track progress** (Communication; Interview by mode) has Overview, Skills and Trends tabs. Skills lists measured values with units in one section and AI-rated skills as band bars with "based on N sessions" in another. Trends keeps the existing charts. |
| S3 | **Speaking practice** puts the prompt in a large question card above the waveform and timer, with a round record button between restart and notes controls. One prompt per drill; no set counter. Consent, permission, pause/resume and analysis behave as before. |
| S4 | **Session feedback** opens with one "AI rating x.x / 5" ring: the mean of that assessment's scored bands. Under it is a one-line verdict chosen by fixed rules (S9), then a tappable band bar per dimension that opens its evidence, problem and suggestion. Strengths, the improved example and the exercise stay below. |
| S5 | **Recommended drills** uses the same ranking as Home, with All, Communication, Interview and Revision filters, and each row shows track, minutes and its reason. |
| S6 | **Knowledge library** shows the document categories (F8.14) as folders with document counts, a folder's documents on tap, and search across all documents. |
| S7 | **Model management** opens with a status banner using the three states of H8 across installed roles, then one row per model with its size, an "Active" badge when loaded, and its actions in a menu. Only catalog models appear. |
| S8 | **Change over 7 days** is shown in band units only when the level is established both now and 7 days ago, the difference is at least 0.3 band, and the 7 days hold new answers from at least two sessions. Otherwise no change is shown. The two-session condition keeps one answer from producing a change (F10.3). |
| S9 | **Verdict lines** are fixed sentences from string resources, chosen by the mean band and the top-rated dimension. The model writes none of them. |

## 11. Delivery replay (P2.1; owner-approved 2026-12-06)

Part of G2. Replay lets the user see how an answer was delivered, in time with the audio.

| ID | Requirement |
|----|-------------|
| DR1 | Replay plays the recording with a playhead on a waveform of the audio. |
| DR2 | The transcript highlights the word being spoken. Tapping a word seeks playback to it. |
| DR3 | Pauses appear as bands on the waveform and fillers as marks, both also marked in the transcript. Tapping one seeks to it. |
| DR4 | When word times are estimated rather than produced by the speech model, the screen says "Word timing is approximate". Estimates are never shown as measurements. |
| DR5 | If the audio was deleted under the retention policy, replay shows the transcript and markers without playback and says why. |
| DR6 | Replay works offline and sends nothing anywhere. |

## 12. Advanced speech (P2.2; owner-approved 2026-12-06)

Part of G2. Pronunciation and phoneme analysis are excluded from P2.2 (decision 44).

| ID | Requirement |
|----|-------------|
| AS1 | With the optional speech-timing model installed, word times come from forced alignment of the transcript to the audio; words it cannot place are interpolated and labelled approximate. |
| AS2 | *Withdrawn 2026-12-06 (decision 47):* the forced aligner cannot hear words missing from the transcript, so fillers the recogniser drops are covered by AS3 only. |
| AS3 | Without that model, likely filled pauses are found from the audio and shown as "possible" with low confidence. They never change the word count. |
| AS4 | Breath groups: the words, length and rate of each run of speech between pauses. |
| AS5 | Per-sentence pitch range and intonation, and flat-pitch stretches of at least 5 s, are described in measured units. Nothing about the speaker's state is inferred (F6.9, Hard Rule 7). |
| AS6 | Pause classification uses the better timings, and its confidence follows the timing source. |
| AS7 | New metrics are stored under `metricsVersion` 2. Older reports open unchanged and are not re-analysed. |
| AS8 | All of it runs offline. The speech-timing model is downloaded only when the user taps Download (Hard Rule 1). |

## 13. Live coach (P2.3; owner-approved 2026-12-08)

Part of G3. Applies to Speaking practice only for now (decision 54).

| ID | Requirement |
|----|-------------|
| LC1 | Nudges appear only while a speaking drill is being recorded, and only from measured signals. No LLM is involved (Hard Rule 4). |
| LC2 | Four nudge types: long silence, long run without a pause, possible filled pause, faster than usual. |
| LC3 | Nudges are rate-limited: a minimum gap between them, a cap per recording, none in the first 10 s, and the same type not repeated within 60 s. Never constant interruption. |
| LC4 | "Faster than usual" compares only with the user's own earlier recordings and stays off until 5 analysed recordings exist (F6.10). |
| LC5 | The level is configurable: off, gentle (default) or active. Vibration is a separate setting, off by default. |
| LC6 | Nudges are visual, and optionally haptic, never audible. |
| LC7 | The full analysis after recording is unchanged. Nudges shown are kept with the recording and marked in replay. |
| LC8 | All of it runs offline on the VAD model. Nothing about the speaker's state is inferred (Hard Rule 7). |

## 14. Adaptive learning (P2.4; owner-approved 2026-12-08)

Part of G1. Computed by code from stored assessments and measurements; no LLM.

| ID | Requirement |
|----|-------------|
| AL1 | A context-specific weakness needs at least 3 observations from at least 2 sessions in that context, with a mean at least 1 band below the same skill elsewhere and at most 3.0. |
| AL2 | A recent slip is shown for an established skill whose last 3 observations average at least 1 band below the 3 before, or for a speech metric whose last 3 recordings' median lies beyond the user's own baseline range in the worse direction. Measured and AI-judged slips are shown apart (Hard Rule 5). |
| AL3 | Each interview topic gets its own knowledge skill from content assessments, under the usual provisional rule. Stored interviews are back-filled once. |
| AL4 | The difficulty range uses only answers whose difficulty was recorded: the highest difficulty at which content bands average 3 or more over at least 3 answers from at least 2 interviews. |
| AL5 | Drill effects are shown as before-and-after averages with counts, labelled as an association, not proof, and do not change rankings. |
| AL6 | Recent slips and context weaknesses inform activity ranking, each with its own reason shown. Weak topics come first in interview topic suggestions. |
| AL7 | The 7-day plan respects track priorities, preferred minutes and installed models, is recomputed from history each day, and is the same for the same history and date. |
| AL8 | No LLM is involved. Nothing is inferred about personality, psychology or intelligence (Hard Rule 7). No single response moves a level (Hard Rule 6). |
| AL9 | New data (per-question difficulty, topic observations) is included in export and removed by delete-everything. |

## 15. Interview simulation (P2.5; owner-approved 2026-12-08)

Part of G4 and G7. Interviewer styles, multi-stage loops, deep-dive probes, system-design and coding discussion, voice answers, and fairer content scoring.

| ID | Requirement |
|----|-------------|
| IS1 | The interviewer style changes only how questions are asked and which follow-up actions are allowed; it never changes scores, rubrics or evaluation prompts. |
| IS2 | Style limits (follow-up budget, challenges, hints) are enforced in code, whatever the model returns. The last style chosen is remembered per mode; nothing is inferred about the user. |
| IS3 | A loop runs its stages in order in one session, saves after every step and resumes at the same stage and question. Interviews saved before P2.5 open as one stage. |
| IS4 | Carry-over notes between stages come only from stored assessments, are labelled as reference material, and never reach evaluation. |
| IS5 | A project deep-dive probes in a fixed order (context, role, decisions and trade-offs, result, what you would change); a probe already covered is not offered again. |
| IS6 | System design is answered through a text outline; code typed in a coding stage is shown, never executed. |
| IS7 | A voice answer stores its transcript and speech report; measured delivery and AI content judgments stay apart in the report (Hard Rule 5). |
| IS8 | Content bands depend on substance; wording, grammar and fluency are scored only in the communication rubric (F7.9 both ways). |
| IS9 | Everything stays offline and on the device; no new dependency. |

## 16. Library fixes kept from the withdrawn P2.6 (2026-12-08)

P2.6 Knowledge intelligence was removed from the roadmap (decision 78). These two requirements were built before that and stay in force; the others planned for P2.6 (KI1–KI3, KI5, KI7–KI10) were withdrawn.

| ID | Requirement |
|----|-------------|
| KI4 | Retrieval uses only ready documents embedded with the installed embedding model; other documents are shown as needing re-index. Every source shown names its document. |
| KI6 | Document quality is recorded as measured facts with their definitions; there is no overall quality score and no AI quality rating. (Recorded at index time; not yet shown on any screen.) |

## 17. Communication coach (Phase 3; owner-approved 2026-12-19)

The owner turned the product into a communication coach (PLAN.md Phase 3, decisions 87–90). Interview practice is gone: F7, D5–D7, G4, G7 and section 15 (P2.5) are void. Where sections 9 and 10 speak of the Interview track, the Interview track is gone and the Communication track is replaced by the four focus areas below.

| ID | Requirement |
|----|-------------|
| CC1 | **Focus areas.** Clarity and structure, Storytelling, Delivery, Language. They replace the two learning tracks (H1): each has on/off, a share of the priority split (steps of 5%, enabled shares add up to 100%, each enabled area at least 10%), chosen objectives, and a preferred session length. At least one area is on; the default is all four at 25%. A user's earlier Communication choices are mapped, not reset. |
| CC2 | **Area progress** (H5, H6) uses the established AI-rated dimensions of each area: Clarity and structure = clarity, logical structure, conciseness, explanation quality, transitions; Storytelling = storytelling and, from P3.2, the six story-structure parts (CC7); Delivery = articulation; Language = sentence construction, vocabulary, grammar. Measured speech metrics stay beside, never inside, a band (Hard Rule 5). |
| CC3 | **Old interview sessions** stay in History as read-only transcripts; no interview screen opens, nothing continues them. Their communication observations stay in the user's skills. Interview-only skills (content and topic knowledge) are no longer shown. |
| CC4 | **Baseline, storytelling, native-language lens, weakness plans, daily re-plan** are specified when each milestone (P3.1–P3.5) is planned in detail. Rules that hold for all of them: the user's native language is told by the user and never inferred from their voice, name or text; the app never calls an accent wrong, only says which patterns may affect being understood, with evidence and a confidence label; a weakness is never declared fixed by one session; one response never changes a skill score (Hard Rule 6). |
| CC5 | **Communication profile and baseline (P3.1).** (a) Onboarding and Profile ask, optionally: first language (a pick from a fixed list or "not listed"), other languages, how long English has been used, where it is used, and what the user wants to speak better for. Answers are told by the user, stay on the device, and are never inferred. (b) The baseline is five spoken tasks (introduce yourself, explain something you know, tell a story, describe a process, give an opinion), recorded and analysed like any practice recording; it is optional, and can be repeated, with a prompt after four weeks. (c) Nothing is ranked until all five tasks are recorded. (d) Measured weaknesses (filler words, pace) need at least three usable recordings and use the median; AI-judged weaknesses need at least three AI-reviewed answers, are labelled as AI opinion, and never show high confidence. Each shows its evidence count and a confidence label; when the data is short the screen says "not enough data" and how much is missing. (e) Measured and AI results are shown apart. (f) The AI review of a baseline recording is started by the user, never automatically. (g) The baseline can be done over several sessions: recorded tasks are kept, and the screen shows the tasks still to do and the minutes left. While a round is under way it may show early measured values (median pace and fillers so far), labelled incomplete and never ranked. A finished round with answers not yet AI-reviewed is labelled incomplete; its measured results never wait for the reviews (decision 121). |
| CC6 | **Story bank (P3.2).** (a) The user keeps their own stories on the device: a title (up to 80 characters), one of five kinds (a moment, a problem solved, a lesson, an explanation by example, a short pitch) and optional notes (up to 1,000 characters). (b) Notes are for the user and are never put into a prompt; the AI judges only what was said. (c) Each telling is a practice recording linked to its story; a story offers its kind's telling and five structure drills (opening, scene, turn, point, the same story in half the time). (d) Stories can be edited, archived and deleted; deleting a story keeps its recordings as ordinary practice. (e) Stories are included in export and in "delete everything". |
| CC7 | **Story rubric and retelling (P3.2).** (a) Every story recording (story drills, story-bank tellings, the older "Tell a story" drill and the baseline story task) is scored on a six-part story rubric (hook, setting, tension, turn, resolution, point), whatever coaching pack is active; other recordings keep the active pack's rubric. The six parts count toward the Storytelling area. (b) There is no golden set for the story rubric, so its scores are AI opinion of unknown reliability and labelled so. (c) A story page shows each telling's measured facts (length, words a minute, fillers per 100 words, pauses a minute) apart from its AI story bands, and puts the first and latest telling side by side. (d) A change between tellings is described only from the third telling on; small differences are reported as about the same. (e) Showing these values never changes a skill: skills move only through the normal intake (Hard Rule 6). (f) The rubric is checked against a labelled story golden set of six shapes, for agreement, shape probes, run-to-run consistency and whether flawed stories get a problem named; until that has run on a device, story scores are labelled as AI opinion of unknown reliability (decision 117). |
| CC8 | **Native-language lens: rules (P3.3).** (a) The lens is on only when the user's own answer names a first language that has a shipped language profile (Telugu, Hindi, Tamil); it is off for "not listed", for other languages and when the question is unanswered. (b) A profile is a curated, versioned list of documented tendencies of Indian English, each with what it is, why it may matter to a listener, how the app checks it (measured, AI opinion, or explained only), something to practise, and at least one checked citation. Profiles ship with the app, are validated on load and cannot be imported; a profile that fails validation switches the lens off. (c) Wording: the app never says "wrong" or "accent" and never rates how someone sounds; it says a pattern "may make some words harder to understand". The validator rejects either word. (d) The chat model is never told the user's first language. (e) An AI-judged weakness that a tendency relates to may carry the tag "possible native-language influence": a hypothesis, never a verdict. (f) Nothing is decided from one recording. (g) Each pattern is shown as four separate parts: possible influence (never stated as certain), the evidence observed, the confidence with its reason, and a suggested exercise. A check not validated on Indian English speech is low confidence however much evidence there is; no lens finding is high confidence (decision 118). |
| CC9 | **Native-language lens: measured checks (P3.3).** (a) **Rhythm**: from the speech-timing model's phone times, the report (version 3) stores vowel-duration variability (nPVI-V), vowel share (%V), VarcoV and consonant-interval spread (ΔC); low confidence unless at least 90% of words were aligned and 40 vowel intervals timed (then medium, never high); null without that model or with fewer than 12 vowel intervals. The lens shows the median over the latest recordings (at least 2, at most 10) and, from 4, an earlier and a recent median. It is never flagged, because published ranges depend on the measuring method. (b) **Read-aloud checks**: fixed texts for the th sound and for w and v; the result is the share of target words the speech recogniser heard as written, labelled as such and never as a pronunciation score. A check suggests the pattern may affect understanding when under 60% of target words were heard as written, pooled over at least 2 readings. (c) **AI hints**: a tendency tied to AI-judged skills is hinted when one of those skills is established below 3.5, labelled AI opinion. (d) Phone times are not stored; read-aloud results are worked out from the stored transcript when shown. |
| CC10 | **Weakness plans and the daily loop (P3.4).** (a) After a baseline is finished, its weaknesses become plan items, at most three open at a time (the rest wait), each with the baseline value, a target, the current value and a status. Items are worked out from stored recordings, skills and the baseline each time; nothing new is stored. (b) Targets: fillers under 3 per 100 words; pace 120 to 160 words a minute; an AI-judged skill at an established level of 3.5 or more. (c) A measured current value needs at least three recordings made after the baseline (the median of the last three); an AI-judged one is the established skill level, never one assessment. (d) An item is done only when the target is met on three separate days (measured) or in two separate sessions (AI-judged); it reopens by itself if later values fall back. (e) Open items add to the ranking of the drills that train them, labelled measured or AI opinion, at most one drill per item a day; reviews and slips still come first. (f) Today's session is the first day of the plan, rebuilt on every change, and the user may choose 10, 20 or 30 minutes for today only (not saved). (g) "Since your last practice" shows changes only when both an earlier and a current value exist and the move passes a fixed margin, and lists what was planned for yesterday and not done. (h) From seven days after the baseline a review shows baseline, now and target per item. (i) None of this changes a skill score (Hard Rule 6); with no baseline the plan is as before. (j) The pace and filler targets are the user's own: the defaults (120 to 160 words a minute, at most 3 fillers per 100 words) are starting points that the user can change in Settings, which shows their usual values from five measured recordings as a reference (decision 119). |
| CC11 | **Home and Progress (P3.5).** (a) Home shows, in order: the single recommended activity (unchanged, with the model-missing states), today's plan (up to three planned activities with ticks for practice done today and the planned minutes), the open weakness items, the baseline card only when a baseline is not started, under way or due for a repeat, a row to the story bank, the progress summary and the continue card. (b) A weakness line on Home shows its name, a Measured or AI opinion label, the current value against the target with a bar, and "not enough data" when there is no current value. (c) Progress Overview, with a baseline, shows baseline, now and target for every weakness, measured items and AI opinion in separate labelled groups; an AI item whose skill a language profile relates to carries "possible native-language influence" (CC8e); finished items are marked done. (d) Nothing here is new data: Home and Progress show what the plan, baseline and recordings already give, and never change a skill (Hard Rule 6). |
| CC12 | **Speak instead of typing.** (a) Every text field in the app has a microphone button: chat message, library search, onboarding and Settings name and goals, Profile goals and memory items, the filler-word field and the story title and notes. (b) Tap to start, tap again to stop (or it stops itself after two minutes); the spoken words go into the field, where they can be edited; a name, title, search or single word is replaced, free text is added after what is there. (c) It uses the installed speech model on the device. Without one it says so and points to Model Manager; without the microphone permission it says so and offers Settings. (d) The audio is a temporary encrypted file deleted straight after transcribing; it is not a recording, belongs to no session and changes no score or report (Hard Rules 1, 6). (e) Only one field listens at a time; a field that leaves the screen throws its recording away. (f) What the recogniser returns is data: sound tags are dropped and nothing in it acts (Hard Rule 8). Not required: live words while speaking, voice commands, or removing the keyboard. |
