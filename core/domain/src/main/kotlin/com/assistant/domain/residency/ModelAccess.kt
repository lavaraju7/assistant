package com.assistant.domain.residency

import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus

/**
 * The one way use cases run a model call (PRAGMA_FINDINGS S1, S7): through the residency manager
 * when there is one, otherwise directly (unit tests that pass no manager).
 */
suspend fun <T> ModelResidencyManager?.runWith(model: InstalledModel, block: suspend () -> T): T =
    if (this != null) withModel(model, block) else block()

/** As [runWith], for a role whose active model the manager resolves itself. */
suspend fun <T> ModelResidencyManager?.runWith(role: ModelRole, block: suspend () -> T): T =
    if (this != null) withModel(role, block) else block()

/** Which installed chat model answers and evaluates: the first fully installed one (S1). */
suspend fun ModelRepository.activeChatModel(): InstalledModel? {
    val installed = getInstalledModelsByRole(ModelRole.CHAT)
    return installed.firstOrNull { it.status == ModelStatus.INSTALLED } ?: installed.firstOrNull()
}

/**
 * Loads [model] unless the engine already holds it. Only for callers without a residency manager,
 * which otherwise owns loading (ARCHITECTURE.md section 4).
 *
 * @return null when the model is ready, otherwise the reason it could not be loaded.
 */
suspend fun LlmEngine.loadIfNotReady(model: InstalledModel): String? {
    val current = state.value
    val alreadyHeld = (current is EngineState.Ready && current.modelId == model.id) ||
        (current is EngineState.Generating && current.modelId == model.id)
    if (alreadyHeld) return null
    return when (val result = load(model)) {
        is LoadResult.Success -> null
        is LoadResult.Failed -> result.reason
        else -> "Unknown load error"
    }
}
