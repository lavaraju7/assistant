# Setting up on a new machine

This zip was exported from a working checkout with build caches removed (regenerated
automatically) and the `spikes/` research directory deleted (M1 benchmark scratch work —
downloaded model weights and a vendored llama.cpp/sherpa-onnx build tree, ~8GB, not needed to
build or run the app; see PROGRESS.md and docs/MODELS.md for what it found).

## 1. Install prerequisites

- **JDK 21** (OpenJDK or Eclipse Temurin). Set `JAVA_HOME` to it.
- **Android Studio** (any recent version) or just the command-line SDK tools.
- **Android SDK**: API 35 (`platforms;android-35`), Build Tools `35.0.0`, Platform Tools.
- **Android NDK 27.2.12479018** — exact version required by `engine/llm`'s CMake build. This is
  no longer needed for the chat path (see note below) but is still required to build
  `engine/llm`'s native glue for the llama.cpp embedding model. Install via Android Studio's SDK
  Manager (SDK Tools tab → NDK, pick that exact version) or
  `sdkmanager --install "ndk;27.2.12479018"`.
- A physical **arm64-v8a Android device** (API 29+, **8GB RAM recommended**) for anything beyond
  unit tests — this app has no emulator-friendly path for on-device LLM/speech inference tests.
- Build toolchain versions are pinned in `gradle/libs.versions.toml` and
  `gradle/wrapper/gradle-wrapper.properties` (Gradle 9.1.0, AGP 9.0.1, Kotlin 2.4.21, Room 2.8.5,
  Hilt 2.60.1) — the wrapper downloads the right Gradle automatically, nothing to install by hand.

**Engine note (as of 2026-11-20, M-TOOLCHOOL milestone):** the chat/evaluation engine is
`LiteRtLmEngine` (`engine/llm`), backed by the `com.google.ai.edge.litertlm:litertlm-android`
Maven AAR (`google()`/`mavenCentral()`, declared in `gradle/libs.versions.toml`) — **not**
llama.cpp, and **no NDK/CMake build is involved in the chat path**. llama.cpp is kept in
`engine/llm`'s native build *only* for the `bge-small-en-v1.5` embedding model used by document
retrieval (hence the NDK requirement above still applies for a full build). Do not reintroduce a
llama.cpp chat path or assume model-specific prompt templates live anywhere outside
`domain.prompt`/the model catalog (Hard Rule 10).

## 2. Point Gradle at your SDK

Create `local.properties` in the project root (it's gitignored, not included in the zip):

```
sdk.dir=/path/to/your/Android/Sdk
```

## 3. Build

```bash
./gradlew build          # compiles everything, runs unit tests, lint
./gradlew test           # unit tests only
```

The first build will be slow — Gradle has to re-download its own distribution and all
dependencies, and `engine/llm` compiles its native JNI glue code (`engine/llm/src/main/cpp`)
against the prebuilt `.so` libraries already committed under
`engine/*/src/main/jniLibs/arm64-v8a/` (these are kept in the zip; nothing needs to be
cross-compiled from source for a normal build).

## 4. Install models on a device

No model is bundled (see AGENTS.md Hard Rule 1 — network is model-download only, user-initiated).
Either:

- Install the app and use **Models → Download** in-app, or
- `adb push` a GGUF file and use **Models → Import**, or
- For device *tests* specifically, push a model to `/data/local/tmp/llama/models/` and
  `chmod 644` it (world-unreadable permissions from a plain `adb push`/`cp` silently break
  on-device evaluation — see the M5 entry in PROGRESS.md's Known issues for the full story).

Default chat model: **Gemma 4 E2B Instruct** (`.litertlm` format, LiteRT-LM runtime) — see
`*/model_catalog.json` for the exact URL/SHA256 (`gemma-4-E2B-it.litertlm`, ~2.6GB). A separate
embedding model, `bge-small-en-v1.5` (GGUF, llama.cpp runtime), is also in the catalog for
document retrieval. Device tests expect the chat model at
`/data/local/tmp/llama/models/gemma-4-E2B-it.litertlm` (the path is hardcoded in several
`DeviceXxxTest.kt` files' `@Before` setup — grep for `gemma-4-E2B-it.litertlm` if renaming).
Evaluation calls (communication/content scoring, JSON-grammar-constrained) are genuinely slow on
this model — budget ~5 minutes per golden-set item, multiple hours for a full 20-item run; see
PROGRESS.md for current measured throughput and golden-set results.

## 5. Running device tests

```bash
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.assistant.SomeDeviceTest#someTestMethod
```

Run one test class/method at a time, with the device fully idle first
(`adb shell ps -A | grep assistant` should show nothing) — overlapping runs or force-stopping
mid-test produce "Process crashed" artifacts that look like app bugs but aren't. Several of
these tests run real on-device LLM inference and take many minutes to hours for a full
20-item golden-set run; see PROGRESS.md for current results and known issues.

## 6. Where to pick up the actual work

Read, in this order: **AGENTS.md** (working rules), **PROGRESS.md** (what's done, what's next,
known issues), **PLAN.md** (milestone tasks and acceptance checks), **ARCHITECTURE.md**
(design). PROGRESS.md's "Current state" and "Next step" lines are the single source of truth
for where to resume.
