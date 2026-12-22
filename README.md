# Vaagmi: an offline communication coach

![Vaagmi. Find your voice. Shape your ideas.](docs/social/logo-with-tagline.png)

An Android app that coaches one person to speak English clearly, tell stories well and fix their own communication weaknesses — and runs entirely on the phone. It holds conversations, listens to spoken answers, measures pace, pauses and filler words from the audio, gives structured feedback, and tracks progress over time. Interview practice was removed on 2026-12-19; old interview sessions stay readable in History. Where the work is heading (storytelling, a plan that adapts daily, and the effect of your first language) is in [PLAN.md](PLAN.md) Phase 3.

No account and no cloud. The only time the app uses the internet is to download its AI models when you ask it to; after that it works in airplane mode. Recordings, transcripts, assessments and documents never leave the device.

## Status

**Phases 1 to 3 are built and unit-tested; Phase 3 has not been run on a device yet.** Phase 4 (UX foundation) is proposed in [PLAN.md](PLAN.md). Current state and device checks are in [PROGRESS.md](PROGRESS.md).

## Documents

| File | What it is |
|------|-----------|
| [docs/SPEC.md](docs/SPEC.md) | What to build: numbered requirements, Definition of Done, and the amendments made to the original brief |
| [ARCHITECTURE.md](ARCHITECTURE.md) | How it is built: modules, interfaces, pipelines, metric definitions, database, risks, decisions |
| [PLAN.md](PLAN.md) | What is built, and the next milestones (Phase 4, UX foundation); old plans are in `docs/archive/` |
| [docs/MODELS.md](docs/MODELS.md) | Model and library candidates, licences, benchmark protocol and results |
| [AGENTS.md](AGENTS.md) | Working rules for any AI coding agent (or human) contributing |
| [PROGRESS.md](PROGRESS.md) | Current state: done, pending device checks, known issues, next step; old logs are in `docs/archive/` |

To continue the project with any AI model, give it this instruction:

> Read AGENTS.md and follow it. Do the next step listed in PROGRESS.md.

## What it does (Phase 1)

- **Conversation coach** — open discussion on any topic using the model's own knowledge, with answers grounded in your imported documents when relevant and labelled as such.
- **Speaking practice** — record an answer; get an offline transcript, speaking rate, pause analysis, filler words and repetitions, pitch and loudness summaries, each with a stated confidence.
- **Communication feedback** — strengths, specific problems with the reason they matter, a suggested improvement, one improved example, one exercise.
- **Four focus areas** — clarity and structure, storytelling, delivery and language. You choose how your practice is split between them.
- **Knowledge library** — import PDF, EPUB, TXT, Markdown and JSON; searched by keyword and meaning; cited when used.
- **Coaching packs** — versioned sets of instructions, rubrics and exercises.
- **Personal memory** — strengths, weaknesses and recurring patterns built from evidence across sessions; fully inspectable, correctable and deletable.
- **Progress** — trends over time, with measured values and AI opinions clearly distinguished.

## How it is built

Kotlin and Jetpack Compose. Five modules: `:app`, `:core:domain` (pure Kotlin), `:core:data` (encrypted Room/SQLCipher database), `:engine:llm` (LiteRT-LM for chat; llama.cpp for embeddings), `:engine:speech` (sherpa-onnx + platform TTS). One large model is loaded at a time. See [ARCHITECTURE.md](ARCHITECTURE.md).

## Requirements

- Android 10 or later, 64-bit ARM.
- 8 GB RAM (the device the app is designed and benchmarked for).
- Roughly 3–5 GB of free storage for models (exact figures after benchmarking).

## Building

### Prerequisites

- **JDK:** OpenJDK or Eclipse Temurin 21 (`JAVA_HOME` pointing to JDK 21).
- **Android SDK:** API 35 (`platforms;android-35`), Build Tools `35.0.0`, Platform Tools (`platform-tools`). Set `ANDROID_HOME` or define `sdk.dir` in `local.properties`.
- **Target ABI:** `arm64-v8a` (with `x86_64` for development/testing).
- **Application ID:** `com.assistant`.

### Build and Test Commands

All lint, unit-test, and build tasks can be executed with a single command:

```bash
# Run all unit tests, Android lint checks, and assemble all modules
./gradlew build
```

Other common commands:

```bash
# Run unit tests only across all modules
./gradlew test

# Run Android Lint across all modules
./gradlew lint

# Run network confinement guard tests specifically
./gradlew :app:testDebugUnitTest --tests com.assistant.security.NetworkConfinementTest

# Assemble debug APK
./gradlew assembleDebug

# Install debug APK on connected device/emulator
./gradlew installDebug
```

## Installing models

Models are not bundled with the app. Add them once, either way:

- **Download in the app** — open **Models**, pick a model, tap **Download**. The app shows where the file comes from, its size and its licence, downloads it (Wi-Fi only unless you allow mobile data), verifies its checksum and test-loads it.
- **Import a file** — copy a model file to the phone yourself and use **Models → Import**. This needs no connection at all.

After that, no internet is needed.

The chosen default models (Gemma 4 E2B Instruct via LiteRT-LM, Whisper `base.en`, `bge-small-en-v1.5`, and Silero VAD) and their licences are documented in [docs/MODELS.md](docs/MODELS.md) section 6.

## Quick User Guide

1. **First Launch & Models:** Complete onboarding (name and coaching goals), then open **Models** to download or import the Chat (`gemma-4-E2B-it.litertlm`), Speech (`whisper-base.en` + `silero_vad.onnx`), and Embedding (`bge-small-en-v1.5`) weights. Once installed, turn on Airplane Mode — all features work 100% offline.
2. **Speaking Practice & Analytics:** Tap **Speaking Practice** from Home, choose an exercise prompt, grant microphone permission on first use, and record your answer. View deterministic pace/pause/filler analytics immediately, followed by AI communication evaluation.
3. **Focus areas:** Open **Learning priorities** to choose how much of your practice goes to each focus area. Home recommends one activity at a time from that split and from your recent results.
4. **Knowledge Library & Coaching Packs:** Import PDF, EPUB, TXT, Markdown, or JSON study materials in **Knowledge Library**, and manage or roll back rubrics in **Coaching Packs**.
5. **Memory, Progress & Data Control:** Inspect or reject memory items in **Profile**, track trends in **Progress Dashboard**, and use **Settings → Export Personal Data (ZIP)** or **Delete Everything** at any time.

## Privacy

- Internet access is used only to download model files, only when you tap Download, and sends nothing about you. Automated tests on every build fail if any other part of the app touches the network.
- The database is encrypted; recordings are encrypted files in app-private storage; device backup is disabled.
- You choose how long recordings are kept, and can export or delete everything from Settings.

## Honest limits

- AI assessments are opinions from a small on-device model. They are shown as coarse bands with quoted evidence and a confidence level, not as facts.
- Speech measurements depend on microphone quality and background noise; each one states its limitations.
- The app does not, and will not, infer personality, intelligence or emotional state from your voice.
- English only in Phase 1.
