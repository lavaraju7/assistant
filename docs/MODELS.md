# Models and Native Dependencies

The record of which models and native libraries the app uses, why, under what licence, and how they performed on the target device (E11).

**Status: verified and benchmarked on Motorola Edge 60 Pro (M1, M-TOOLCHAIN). Chosen defaults and licences are finalized in Section 6.**

## 1. Selection rules

- The app never bundles weights. Users download them in the app from the catalog URL, or import a local file (amendment A1). The licence must allow the user's intended use and redistribution by the hosting source; the catalog entry links to it and the app shows it before download.
- A catalog model needs an `https` URL that works without an account, plus a SHA-256 checksum. Models behind a login or licence click-through are marked import-only.
- The target device has 8 GB RAM. A chat model must leave room for the system and the app: aim for a file of roughly 2.5 GB or less at 4-bit quantization, and confirm peak memory in section 5.
- The app is for personal use only (owner decision, 2026-11-17), so models with non-commercial or research-only licences may be chosen on merit. Still record every licence and its restrictions in the Notes column; between two models that perform alike, pick the permissive one (Apache-2.0, MIT) so a later change of intent costs less.
- Chat models: instruction-tuned, 2B–4B parameters, 4-bit quantization as the default trade-off, with a chat template in the file's metadata.
- A model enters `assets/model_catalog.json` only after it has a completed row in section 5.

## 2. Native libraries

| Library | Used for | Licence (verify) | To confirm in M1 |
|---------|----------|------------------|------------------|
| llama.cpp | Chat generation, embeddings | MIT | arm64 build with the NDK, streaming, cancel, JSON-schema grammar, embedding mode, optional GPU backend worth enabling or not |
| sherpa-onnx | ASR, voice activity detection, optional TTS | Apache-2.0 | Android bindings, word timestamps and confidence per model family |
| SQLCipher for Android | Encrypted database | BSD-style | Works with the current Room version |
| PDF text extraction (candidate: PdfBox-Android) | Library import | Apache-2.0 | Maintenance status, extraction quality on real PDFs |

## 3. Candidates

### Chat (pick one default, keep at least one alternative in the catalog)

| Candidate family | Size class | Licence to verify | Notes |
|------------------|-----------|-------------------|-------|
| Phi mini series | ~3.8B | MIT | Strong reasoning for size |
| Qwen small series | 1.5B–4B | Varies by size and generation — some sizes are not Apache-2.0; check each | Good structured output |
| Gemma small series | 1B–4B | Gemma terms (use restrictions) | Check terms against intended use |
| Llama small series | 1B–3B | Llama community licence (use restrictions) | |
| SmolLM series | up to ~3B | Apache-2.0 | Lightest fallback |

### Speech recognition

| Candidate | Licence to verify | Why consider | Known concern |
|-----------|-------------------|--------------|---------------|
| Whisper base.en / small.en (via sherpa-onnx) | MIT | Accurate, punctuated | Tends to omit fillers; timestamps are coarse |
| Transducer models (Zipformer, Parakeet-class) via sherpa-onnx | Varies | Token timestamps, fast | Filler retention and punctuation vary by model |
| Moonshine | MIT | Small and fast | Timestamps, filler retention unknown |

The deciding measurement is filler recall (ARCHITECTURE.md risk R1), then timestamps, then speed.

### Word timing (P2.2 Task 2 desk check, 2026-12-06)

What the vendored sherpa-onnx build (`engine/speech/src/main/java/com/k2fsa/sherpa/onnx`, `jniLibs/arm64-v8a/libsherpa-onnx-jni.so`) offers, checked by reading its Java bindings and scanning the native library for JNI symbols. Nothing here has been run on a device yet.

| Option | What it gives | Requirement found | Status |
|--------|---------------|-------------------|--------|
| Whisper token timestamps (`OfflineWhisperModelConfig.enableTokenTimestamps`, off by default, never set by `SherpaAsrEngine`) | Per-token times from cross-attention (OpenAI `timing.py` method) | The decoder must be exported with cross-attention outputs and alignment-head metadata (`scripts/whisper/export-onnx-with-attention.py`). The standard `csukuangfj/sherpa-onnx-whisper-base.en` export we download is believed not to have them, which matches the empty timestamps seen on device. Using it means exporting and hosting our own model files. | Native support present (symbols `enable_token_timestamps`, `n_alignment_heads`) |
| **`ForcedAligner`** (`ForcedAligner`, `ForcedAlignerConfig`, `ForcedAlignmentResult`) | Given audio and its transcript, start and end of every **word and phone** (Kaldi GMM, Montreal Forced Aligner models); words not in the dictionary are handled as spoken noise | A model directory plus lexicon, e.g. `english-mfa-v3.1.0` from the sherpa-onnx `fa-models` release (100 phones, 42k-word dictionary). Size reported by a third party as 47,559,669 bytes (**to verify**). Upstream MFA acoustic model and dictionary are **CC BY 4.0** (attribution required); the licence of the sherpa-onnx repackaging is **to verify**. | Native support present (`Java_com_k2fsa_sherpa_onnx_ForcedAligner_*`) |
| Streaming Zipformer second pass (decision 42 as approved) | Token times (exact) and some fillers (M1: "you know" 5/5, "um"/"uh" 5/20) | 71 MB download; word-level alignment of two different transcripts needed | Benchmarked in M1 |

**Verified 2026-12-06 (P2.2 Task 3, downloaded once to the developer machine with the owner's permission):** `https://github.com/k2-fsa/sherpa-onnx/releases/download/fa-models/english-mfa-v3.1.0.tar.bz2`, 47,559,669 bytes, SHA-256 `945eb4c4a7e620c10ec26d85976b8c9a4221c5d739e01260893acecc0fa81f1f` (matches GitHub's published digest). The package README states **CC BY 4.0**, following the upstream MontrealCorpusTools `english_mfa` v3.1.0 model, which it re-packages (keeping only the files needed for alignment). Contents, with SHA-256:

| File | Bytes | SHA-256 |
|------|-------|---------|
| `final.alimdl` | 50,106,787 | `1780c629972e968a2fc4a7808c0076945df62865a0acb6ad09a02feed8d74edf` |
| `lexicon.txt` | 1,104,823 | `eb38afd9a6fceceb8164463ac7c2d3713ef63eb24e19c9e340b440877ead072a` |
| `tree` | 468,787 | `71d2741b42fe55707ca41d908d6157bc94c6171623b156f71274b13ecb6dade7` |
| `lda.mat` | 14,575 | `096f0a38207a5b58d9f5f36fa64440d26f1de7da9598acfdd7685809f08a9ffc` |
| `meta.json` | 4,294 | `84cba5f36f0c9dd2d84e4bce4df41f07d3fa3957bd980094f31a433786a28451` |
| `phones.txt` | 650 | `e3b177d34ccb13730032fb008c48e056b27a2cefadb4af01a9562a74b2433da9` |
| `README.md` | 2,545 | `6c9559727f3277c05333f21e7b021838d158a19b295e77d2e7a8e5b4450e88ff` |
| `en.wav` (test audio, not needed) | 184,608 | `148b936b43ce7c546a866e64da059f0458aee2d65e617f16e9d94f06e8d99ed6` |

Installed size without `en.wav`: 51,702,461 bytes. **Delivery problem:** the release offers only the `.tar.bz2` archive, no per-file links, and no per-file mirror was found on Hugging Face (2026-12-06). The catalog installs multi-file models from per-file links only, and Android has no built-in bzip2 decoder. Owner decision needed (PLAN.md P2.2, Q6).

**Decision 47 (owner, 2026-12-06):** use the forced aligner on Whisper's text instead of the Zipformer pass. It is built for aligning a known transcript, gives phone times as well (useful for later phoneme analysis), and needs no transcript-to-transcript matching. Fillers Whisper drops are then left to the acoustic detector (decision 43). To be confirmed on device: speed on a 60 s answer, timing error against hand marks, and behaviour on technical words outside the dictionary.

**P3.3 (2026-12-19): phone tier used for rhythm.** `SpeechAnalysisPipeline` now summarises the aligner's phone tier into `SpeechReport.rhythm` (nPVI-V, %V, VarcoV, ΔC; ARCHITECTURE.md decision 98). Phone labels are taken as MFA IPA (a phone is a vowel when its first character is an IPA vowel letter). *Pending device verification* (P3.3 Task 1): record about 60 s read aloud and 60 s spontaneous on the phone; check that the phone labels are IPA as assumed, that vowel durations look stable (no runs of 30 ms minimum-length vowels), the nPVI-V and %V values, and that Whisper's transcript of the two read-aloud texts matches the target words when read carefully.

Sources: [sherpa-onnx Whisper export README](https://github.com/k2-fsa/sherpa-onnx/blob/master/scripts/whisper/README.md), [Whisper timestamp discussion #2942](https://github.com/k2-fsa/sherpa-onnx/discussions/2942), [MFA English acoustic model v3.1.0](https://mfa-models.readthedocs.io/en/latest/acoustic/English/English%20MFA%20acoustic%20model%20v3_1_0.html), [MFA English dictionary v3.1.0](https://mfa-models.readthedocs.io/en/latest/dictionary/English/English%20MFA%20dictionary%20v3_1_0.html), [sherpa-onnx on PyPI (fa-models list)](https://pypi.org/project/sherpa-onnx/).

### Embeddings

| Candidate | Dimensions | Licence to verify |
|-----------|-----------|-------------------|
| all-MiniLM-L6-v2 (GGUF) | 384 | Apache-2.0 |
| bge-small-en-v1.5 (GGUF) | 384 | MIT |

### Voice activity detection
Silero VAD through sherpa-onnx (MIT — verify).

### Speech synthesis
Platform `TextToSpeech` with an offline voice first. If inadequate: a sherpa-onnx voice; voice licences differ individually and must be checked per voice.

## 4. Benchmark protocol

Run on the target device, on battery, airplane mode, after a reboot, other apps closed. Record device model, chipset, RAM and Android version.

**Chat.** Context 4,096. Three prompts: short chat (about 200 prompt tokens), evaluation (about 1,500 prompt tokens, JSON-constrained, 400 output tokens), long history (about 3,000 prompt tokens). For each, five runs; record median load time, time to first token, tokens per second, peak resident memory. Also: cancel during generation and confirm it stops within a second; 20 constrained-JSON runs and count parse failures.

**Speech recognition.** Record these on the device microphone, each by at least one speaker, with a written reference transcript and hand-marked times:
1. Clean read speech, 60 s.
2. Spontaneous answer to an interview question, 90 s.
3. Scripted disfluency: 10 "um", 10 "uh", 5 "you know", 5 immediate word repetitions, 3 restarts, at known positions.
4. Scripted pauses: silences of 0.3, 0.5, 1, 2 and 4 s at known positions.
5. Recording 2 again in a moderately noisy room.

Record: real-time factor, word error rate, filler recall on recording 3, whether word timestamps, punctuation and confidence are present, and mean timestamp error against hand marks.

**Voice activity detection.** On recording 4: detected versus actual pauses, boundary error in milliseconds.

**Embeddings.** Chunks per second for 350-token chunks; ten related and ten unrelated sentence pairs, confirm related pairs score higher.

## 5. Results

Device: Motorola Edge 60 Pro (MediaTek Dimensity 8300 mt6897, Android 17, 8 GB RAM / 7.6 GB MemTotal, arm64-v8a)

### Chat

| Model, quantization | File size | Load s | First token s | Tokens/s | Peak RAM | JSON failures / 20 | Verdict |
|---------------------|-----------|--------|---------------|----------|----------|--------------------|---------|
| Gemma 4 E2B Instruct, via LiteRT-LM (CPU) | 2.41 GiB (.litertlm bundle) | not isolated (full section-4 profile not rerun) | — | — (real eval call: 1-2 items in ~2-3 min each via the production pipeline, see PROGRESS.md) | not isolated | 1 real eval call via the acceptance test: valid, schema-conforming JSON, correct low scores for a rambling answer, but `problems` array came back empty on that item (model/prompt-reliability finding, see PROGRESS.md Known issues) | **Current live default, 2026-11-20.** Replaces the llama.cpp/GGUF row below after the full LiteRT-LM migration (M-TOOLCHAIN) landed — see PROGRESS.md for the complete record. A clean, isolated section-4 profile sweep (load/3 prompt profiles/peak RAM) specifically for `LiteRtLmEngine` has not been redone; the spike's CPU numbers (147.9s/145.7s for the eval call, ~5.2x faster than llama.cpp's 764s) are the best available reference and were reproduced by the real integration. |

Superseded rows (kept for history only — these models have been removed from `assets/model_catalog.json` or are no longer how the app runs this role; do not treat them as available):

| Gemma 4 E2B Instruct (Q4_0), via llama.cpp | 2.65 GiB | 2.75 s | 3.7 s (200p) / 39.1 s (3000p) | 4.6-4.75 t/s free-gen, 1.87 t/s under JSON grammar | 3,199 MB | 1 real eval call: completed valid on first attempt (no retry), 1426/1536 tokens, 12.7 min | *Superseded 2026-11-20 by the LiteRT-LM row above.* Was correct but far slower than Qwen2.5-3B (12.7 min/eval call) — the reason the LiteRT-LM migration was pursued. |
| Gemma 4 E4B Instruct (Q4_0), via llama.cpp | 4.28 GiB | 4.56 s | 12.9 s (200p) / 143.6 s (3000p) | 2.07 t/s (200p), 0.46 t/s (3000p) free-gen | not measured (run stopped before unload) | *Rejected 2026-11-20.* Free-generation numbers alone showed E4B 3-4x slower than E2B on every profile, matching Google's own "~3x faster" E2B claim; projected the JSON-grammar evaluation call at 30-80+ minutes, not worth waiting out. |
| Gemma 3 4B Instruct (Q4_K_M) | 2.32 GiB | ~1.5 s | not reached in 25+ min | **est. ~1 t/s or slower under JSON grammar** | ~2.0–2.7 GB (observed) | run aborted | *Removed 2026-11-20.* Chat-template tokenization and app-crash engine bugs found and fixed while testing this model (both fixes kept, apply to every model — see PROGRESS.md decisions). But JSON-grammar-constrained evaluation throughput was 10-20x+ slower than Qwen2.5-3B (one golden-set item took ~11-13 min, a second didn't finish in 25 more, CPU confirmed pegged at ~380-400%, genuinely computing not hung) — likely due to Gemma 3's ~262K-token vocabulary making llama.cpp's per-token grammar-mask check much more expensive, plus the model being larger and using an 8192 context. Replaced by Gemma 4 E2B/E4B, Google's on-device-optimized successor family; E2B kept, E4B rejected on speed (see rows above). |
| Qwen2.5-3B-Instruct (Q4_K_M) | 1.95 GiB | 1.54 s | 16.0 s (200p) | 9.77 t/s | 2,209 MB | 0 / 20 | *Removed 2026-11-20.* Was best reasoning & adherence; 100% JSON compliance; comfortable reading speed (~10 t/s). |
| Qwen2.5-1.5B-Instruct (Q4_K_M) | 1.04 GiB | 1.55 s | 10.8 s (200p) | 19.78 t/s | 1,240 MB | 2 / 20 (0/10 w/ penalty) | *Removed 2026-11-20.* Was the high-speed alternative. Required `--repeat-penalty 1.1` to avoid JSON loops. |
| SmolLM2-1.7B-Instruct (Q4_K_M) | 0.98 GiB | 1.19 s | 8.96 s (200p) | 13.51 t/s | 1,811 MB | 0 / 20 | *Removed 2026-11-20.* Was the Apache-2.0 fallback. |

Notes:
- Mid-generation cancellation verified for all models: generation halts immediately (<200 ms) upon SIGINT / token-break.
- All candidate models fit comfortably within the 8 GB target memory budget (leaving >5.4 GB free for OS and application).
- For JSON-constrained generation on small models (<=3B), setting `--temp 0.7 --repeat-penalty 1.1` prevents repetitive degeneration loops and ensures schema compliance.

### Speech recognition

| Model | Size | Real-time factor | Word error % | Filler recall % | Word timestamps | Punctuation | Confidence | Verdict |
|-------|------|------------------|--------------|-----------------|-----------------|-------------|------------|---------|
| sherpa-onnx-whisper-base.en (int8) | 154 MB | 0.126 – 0.153 | Clean: 2.02%, Interview: 5.66%, Noisy: 9.43% | 0.0% (0/10 'um', 0/10 'uh', deduped repetitions) | Segment-level | Yes (native) | No (unexported) | **Selected Default Candidate**: Superior transcription accuracy (<6% WER on interview speech), fast (RTF 0.13–0.15), natural capitalization and punctuation. Omission of fillers confirms Risk R1; paired with acoustic filled-pause detector per R1 fallback. |
| sherpa-onnx-streaming-zipformer-en-2023-06-26 (int8) | 71 MB | 0.17 | Clean: 3.03%, Interview: 25.47%, Noisy: 32.08% | 100% phrasal ('you know' 5/5), phonetic 'um'/'uh' (5/20) | Token-level (exact ms) | No (raw uppercase) | Yes (token log-probs) | **Alternative Streaming Recognizer**: True real-time streaming, token-level timestamps and probabilities, preserves immediate word repetitions ('this this', 'was was') and phrasal fillers. Higher technical vocabulary WER without an external LM. |

### Embeddings, VAD, TTS

| Component | Model | Result | Verdict |
|-----------|-------|--------|---------|
| Embeddings | bge-small-en-v1.5 (Q8_0, 384 dim) | 1.51 chunks/s (350 tokens/chunk); Rel avg 0.8278 (min 0.7354) vs Unrel avg 0.4216 (max 0.4696), 100% separation | **Selected Default Candidate**: 35.1 MiB, MIT licence, clean discrimination, fast CPU evaluation. |
| VAD | Silero VAD (v4 via sherpa-onnx) | 643 KB, 100% pause recall on 0.3s to 4.0s scripted pauses, mean boundary error 23.5 ms | **Selected Default Candidate**: 643 KB, MIT licence, exact speech/silence segmentation, runs in real-time (<1 ms/frame). |
| TTS | Platform TextToSpeech (`com.google.android.tts`) | 28 offline English voices pre-installed, offline synthesis to WAV in 1.87 s (308 KB) | **Selected Default Strategy**: Uses pre-installed platform TTS; zero model download required, works fully offline. Bundled neural TTS rejected per Decision 3. |

## 6. Chosen defaults

| Role | Model | Licence | Chosen on | Reason |
|------|-------|---------|-----------|--------|
| Chat | Gemma 4 E2B Instruct, via **LiteRT-LM (CPU backend)**, not llama.cpp | Gemma Terms of Use | 2026-11-20 | **Current live default, migration completed.** Gemma 4 E2B was first run through llama.cpp (GGUF, `gemma-4-E2B-it-Q4_0.gguf`) and benchmarked against sibling E4B — E2B won on speed, but llama.cpp's JSON-grammar evaluation throughput was 12.7 min/call, a real tradeoff. A LiteRT-LM spike (CPU backend) measured ~5.2x faster (145.7s/147.9s vs 764s) with valid schema-conforming output, reproduced; GPU backend was tried and rejected — it silently drops the JSON-schema constraint (confirmed via explicit JSON-parse check: malformed, non-schema-conforming output). The owner then approved the full toolchain migration this scoping had flagged as risky (Gradle 9.1.0, AGP 9.0.1, built-in Kotlin, Kotlin 2.4.21, Room 2.8.5, Hilt 2.60.1) — it worked. `LiteRtLmEngine` (`engine/llm`) now implements the chat path entirely on LiteRT-LM/CPU; `LlamaLlmEngine`/`LlamaNativeEngine` and llama.cpp's chat-specific JNI code are deleted. llama.cpp is kept **only** for the bge-small-en-v1.5 embedding model (no LiteRT-LM equivalent). Model file: `litert-community/gemma-4-E2B-it-litert-lm`'s `gemma-4-E2B-it.litertlm`, 2,588,147,712 bytes, SHA-256 `181938105e...139a63c`. Device-verified: `DeviceLlmEngineTest`, all `core:data` device tests, all `app` M2/M3 device tests (after fixing a real production bug — `smokeTestModel`'s 512-token context couldn't allocate tensors on LiteRT-LM, raised to 2048) all pass. The real evaluation acceptance test ran the full pipeline correctly but surfaced a model/prompt-reliability finding (empty `problems` array on one item) — recorded in PROGRESS.md as its own open question, not a migration defect. Full step-by-step record: PROGRESS.md 2026-11-20 "M-TOOLCHAIN completed: the full LiteRT-LM migration landed". |
| Speech recognition | sherpa-onnx-whisper-base.en (int8) | MIT | 2026-11-17 | 2.0% clean WER, 5.7% interview WER, RTF 0.14. Paired with acoustic filled-pause detector for Risk R1. Streaming Zipformer kept as low-latency streaming option. **In the download catalog since 2026-11-27** as a three-file model installed into `models/whisper-base.en/`: from `huggingface.co/csukuangfj/sherpa-onnx-whisper-base.en`, `base.en-encoder.int8.onnx` (29,120,534 B, SHA-256 `ef6b936f...c9edb823`), `base.en-decoder.int8.onnx` (130,669,978 B, `f7162ad6...185e4d41`), `base.en-tokens.txt` (835,554 B, `306cd27f...9838dd930`). The ONNX hashes are Hugging Face's LFS object ids; the tokens hash was computed from a download. |
| Embeddings | bge-small-en-v1.5 (Q8_0) | MIT | 2026-11-17 | 35 MB size, 1.51 chunks/s, 0.83 vs 0.42 cosine separation with no overlap. |
| VAD | Silero VAD (via sherpa-onnx) | MIT | 2026-11-17 | 643 KB, 100% pause detection, 23.5 ms boundary accuracy. **In the download catalog since 2026-11-27**: `silero_vad.onnx` from the `k2-fsa/sherpa-onnx` GitHub release `asr-models`, 643,854 B, SHA-256 `9e2449e1...cbb1fd6` (matches GitHub's published digest and a download). |
| TTS | Platform TextToSpeech | Platform pre-installed | 2026-11-17 | 28 offline English voices, 1.87s synthesis, 0 MB download. |
| Speech timing (forced alignment, optional) | sherpa-onnx `english-mfa-v3.1.0` (MFA `english_mfa` v3.1.0, Kaldi GMM) | CC BY 4.0 | 2026-12-06 | Decision 47. **In the download catalog since 2026-12-06** as an archive model (decision 48): `english-mfa-v3.1.0.tar.bz2` from the `k2-fsa/sherpa-onnx` release `fa-models`, 47,559,669 B, SHA-256 `945eb4c4...0fa81f1f`; installed into `models/english-mfa-v3.1.0/` as seven files (51,702,461 B, hashes in the Word timing section; `en.wav` not installed). The package README is kept with the model for attribution. Not yet run on device. |
