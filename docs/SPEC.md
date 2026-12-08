# Product Specification

Offline AI Interview Assistant & Personal Communication Coach (Android).

This is the requirements source of truth. Every requirement has an ID; PLAN.md tasks and tests refer to these IDs.
Where this file and ARCHITECTURE.md disagree on *what* to build, this file wins. On *how* to build it, ARCHITECTURE.md wins.

## 1. Product

A personal coach, not a generic chatbot. It builds an understanding of how one user thinks, communicates, explains concepts and performs in interviews, and helps them improve: verbal communication, articulation, storytelling, technical explanation, professional communication, technical and behavioural interview performance, presentation skills, and delivery (pace, pauses, fluency, voice).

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

### F7 Interview intelligence engine
F7.1 **Technical:** programming fundamentals, data structures and algorithms, backend, frontend, databases, distributed systems, networking, operating systems, system design, low-level design, architecture, framework-specific.
F7.2 **Behavioural:** leadership, ownership, conflict resolution, decision-making, problem-solving, failure and learning, collaboration, project ownership, communication. Supports STAR, CAR, SOAR and similar frameworks.
F7.3 **Scenario-based:** generate realistic situations and evaluate reasoning.
F7.4 **Follow-ups** based on the user's answer.
F7.5 **Challenge mode:** challenge assumptions, counter-question, find missing considerations.
F7.6 **Unseen questions:** concepts and situations the user has not practised.
F7.7 **Adaptive:** difficulty and topic chosen from previous performance.
F7.8 **Evaluation**, each scored independently: technical correctness, conceptual understanding, depth, problem-solving approach, trade-off analysis, completeness, communication, structure, conciseness.
F7.9 Good speaking style never compensates for incorrect technical content.

### F8 Knowledge repository
F8.1 Formats: PDF, EPUB, TXT, Markdown, JSON.
F8.2 import · F8.3 metadata extraction · F8.4 categorization · F8.5 chunking · F8.6 local embeddings · F8.7 keyword search · F8.8 semantic search · F8.9 hybrid retrieval · F8.10 document references · F8.11 source attribution · F8.12 deletion · F8.13 re-indexing.
F8.14 Categories: technical knowledge, interview preparation, communication techniques, evaluation rubrics, coaching methodologies, user notes.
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
Home dashboard · AI conversation · Speaking practice · Communication evaluation · Technical interview · Behavioural interview · Scenario interview · Interview report · Speech analytics · Knowledge library · Coaching packs · Progress dashboard · Exercise recommendations · Personal profile · Model management · Settings and privacy.
F13.1 Navigation is simple; a speaking exercise or mock interview starts within two taps from Home.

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
| D5 | Conduct a mock technical interview |
| D6 | Conduct a behavioural interview |
| D7 | Answer dynamically generated follow-up questions |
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
G4 **Advanced interviews:** multi-stage simulations, interviewer personalities and difficulty profiles, follow-up trees, system-design whiteboard exercises, coding-problem discussion, project deep-dives, senior-level interviews, leadership and management scenarios; interviewer adapts to earlier answers.
G5 **Knowledge intelligence:** pack import/export, versioned bundles, knowledge-graph relationships, cross-document reasoning, resource quality assessment, conflicting-source detection, stronger hybrid retrieval; packs updated through local files.
G6 **Optional model personalization (LoRA or similar):** user-approved data, example curation, privacy-preserving export, external training workflow, adapter compatibility checks, evaluation before installation, versioning and rollback. Never train automatically on every interaction; unreviewed feedback is never treated as correct training data.
G7 **Coaching styles:** strict interviewer, patient mentor, direct communication coach, technical reviewer, presentation coach; preferences learned but always configurable.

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

## 16. Knowledge intelligence (P2.6; owner-approved 2026-12-08)

Part of G5. Pack export, versioned bundles, document relations, conflict checks, measured document quality, and answers that attribute claims across documents.

| ID | Requirement |
|----|-------------|
| KI1 | Packs and bundles move only through local files the user picks; nothing is fetched, and a bundle may not contain URLs, code or settings. |
| KI2 | Every pack in a bundle passes the pack validator and every document goes through the normal import pipeline; a failing hash or size limit rejects the whole bundle before anything is installed. |
| KI3 | An exported pack re-imports unchanged; bundle and pack versions are semver, every pack version is kept, and rollback stays one tap. An imported pack may not reuse a built-in pack's id and version. |
| KI4 | Retrieval uses only ready documents embedded with the installed embedding model; other documents are shown as needing re-index. Every source shown names its document. |
| KI5 | Relations between documents are computed from stored vectors and text only, are deterministic for the same data, and are deleted with their documents. |
| KI6 | Document quality is reported as measured facts with their definitions; there is no overall quality score and no AI quality rating. |
| KI7 | A conflict result is stored only if its schema validates and both quoted claims are found verbatim in their passages; it is labelled an AI opinion and never changes retrieval, documents or packs. |
| KI8 | Conflict checks run only when the user asks, check at most five passage pairs per run, and can be cancelled. |
| KI9 | An answer drawing on two or more documents attributes each claim to its source; the "may disagree" note comes from stored conflict results, not from the reply. |
| KI10 | Everything stays offline and on the device; no new dependency. |
