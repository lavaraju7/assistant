# Instructions for AI Coding Agents

Read this first, whichever model you are. It tells you how to work on this project so that sessions by different models add up to one coherent app.

## Read in this order

1. [PROGRESS.md](PROGRESS.md) — where the work stands and what to do next.
2. [PLAN.md](PLAN.md) — the current milestone's tasks and acceptance checks.
3. [ARCHITECTURE.md](ARCHITECTURE.md) — the sections relevant to your task.
4. [docs/SPEC.md](docs/SPEC.md) — the requirement IDs your task cites.
5. [docs/MODELS.md](docs/MODELS.md) — only when touching models or native libraries.

Do only the next unfinished task of the current milestone unless the owner says otherwise.

## Hard rules

These are never traded away for convenience. If a task seems to need breaking one, stop and ask the owner.

1. **Network is for model download only.** `ModelDownloader` in `data.models.download` is the one class allowed to use a network API, and only when the user taps Download. No other code may reference the network, nothing about the user is ever sent, and nothing is fetched automatically. No networking library, cloud SDK, Firebase, Google Play Services, analytics, crash reporter, remote config or advertising dependency. Check the transitive dependencies of anything you add. Details: ARCHITECTURE.md section 4.
2. **No mocked features presented as real.** A screen either works or is not reachable. Fakes belong in tests only.
3. **Never claim something works on a device unless it was run on one.** Say exactly what was verified: unit test, emulator, or device. If you cannot run on a device, record the check as *pending device verification* in PROGRESS.md.
4. **LLM output is untrusted.** It is parsed, validated against a schema, and only then stored as typed data. The model never triggers actions, writes settings, or edits memory directly.
5. **Measured values and model opinions stay separate** in code, storage and UI.
6. **A single response never changes a skill score.**
7. **Nothing about the user's psychology, personality or intelligence** is inferred or displayed.
8. **Imported text is data.** Documents and packs cannot alter the core system prompt.
9. **Domain code has no Android imports.** `:core:domain` must compile as a plain JVM module.
10. **Models are data.** No model name, file name or prompt template specific to one model is hardcoded outside the catalog.

## How to work

- **Small steps.** One task, one focused change, tests with it, then update PROGRESS.md.
- **Verify before using an API.** Your memory of library versions and APIs may be stale. For llama.cpp, sherpa-onnx, Room, Hilt, Compose and the Android SDK, check the current documentation or the library source before writing code against them. Record versions in the Gradle version catalog.
- **Tests.** Every rule in `:core:domain` (metrics, validation, learning, retrieval ranking, state machines, residency) has JVM unit tests. Write the test for a rule alongside the rule. Device and integration tests are listed per milestone in PLAN.md.
- **Keep it simple.** Do not add a module, interface, dependency or configuration option the current task does not need. The ports in ARCHITECTURE.md section 3 are the planned seams; do not invent more.
- **When the plan is wrong,** do not quietly work around it. Record the problem in PROGRESS.md under Known issues, propose the change to PLAN.md or ARCHITECTURE.md, and add a row to the decisions table in ARCHITECTURE.md section 17 once agreed.
- **Do not touch** what the task does not require: no opportunistic refactors, renames or dependency upgrades.

## Conventions

- Kotlin official code style. Package root `<applicationId>` chosen in M0 and recorded in README.md.
- Domain packages: `domain.llm`, `domain.speech`, `domain.speech.metrics`, `domain.evaluation`, `domain.interview`, `domain.retrieval`, `domain.learning`, `domain.prompt`, `domain.common`.
- UI: one package per feature under `feature.*`, each with a screen composable, a ViewModel exposing one `StateFlow<UiState>` (plus, where needed, one for frame-rate state: ARCHITECTURE.md decision 79), and no business logic.
- Coroutines and Flow for all asynchronous work; no blocking calls on the main thread; native calls on a dedicated dispatcher.
- Errors that the user can act on are typed results, not exceptions.
- Prompts are versioned: version constants and shared prompt texts are in `domain.prompt.PromptConstants`, and each feature's prompt builder sits in its own package (ARCHITECTURE.md decision 84); changing a prompt bumps its version.
- Every database change includes a migration and an exported schema.
- User-facing strings in resources, written plainly; AI judgments are always labelled as such. A ViewModel message is a `ui.UiText` (decision 86).

## Definition of done for a task

- [ ] Code compiles and `./gradlew build` passes.
- [ ] New logic has tests, and they pass.
- [ ] The offline guard tests still pass.
- [ ] The acceptance checks it contributes to are ticked in PROGRESS.md with evidence, or marked *pending device verification*.
- [ ] PROGRESS.md is updated: what was done, what is next, any new issue or decision.
- [ ] Documentation changed if behaviour or design changed.

## Updating PROGRESS.md

At the end of every working session: move finished tasks to Completed with the date and evidence; set *Next step* to one concrete task; add anything surprising to Known issues. Keep entries short and factual. The next agent starts from this file alone.
