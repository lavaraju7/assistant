package com.assistant.domain.model

/** The three model states Home shows (SPEC.md H8). */
enum class ModelReadiness {
    /** Every checked model is loaded in memory and ready to answer. */
    LOADED,

    /** Every checked model is installed; it loads when needed. This is the normal state. */
    INSTALLED_NOT_LOADED,

    /** At least one checked model is not installed. Never shown as "ready". */
    MISSING
}

data class ModelAvailability(
    val readiness: ModelReadiness,
    val checkedRoles: Set<ModelRole>,
    val missingRoles: Set<ModelRole>
)

/** A chat requirement is met by the fallback chat model too; every other role needs itself. */
fun ModelRole.isSatisfiedBy(available: Set<ModelRole>): Boolean =
    this in available || (this == ModelRole.CHAT && ModelRole.CHAT_FALLBACK in available)

/**
 * The installed model work for [role] runs on: the first installed model of that role, and for chat
 * the fallback chat model when no main one is installed. The residency resolver loads this one, so
 * every screen that names the model must use it too (PRAGMA_FINDINGS G4).
 */
fun activeModelFor(role: ModelRole, models: List<InstalledModel>): InstalledModel? {
    fun installed(r: ModelRole) = models.firstOrNull { it.role == r && it.status == ModelStatus.INSTALLED }
    return installed(role) ?: if (role == ModelRole.CHAT) installed(ModelRole.CHAT_FALLBACK) else null
}

object ModelAvailabilityRule {

    /** What a spoken drill needs to give its full result: a transcript and AI feedback. */
    val DRILL_ROLES: Set<ModelRole> = setOf(ModelRole.ASR, ModelRole.CHAT)

    /**
     * @param requiredRoles roles the activity about to be offered needs. When it needs none (a spoken
     *   drill, which runs without models), speech recognition and the chat model are checked instead:
     *   without the first a recording has no transcript, without the second there is no AI feedback.
     * @param installedRoles roles with an installed, usable model.
     * @param loadedRoles roles whose model is in memory now.
     */
    fun availability(
        requiredRoles: Set<ModelRole>,
        installedRoles: Set<ModelRole>,
        loadedRoles: Set<ModelRole>
    ): ModelAvailability {
        val checked = requiredRoles.ifEmpty { DRILL_ROLES }
        val missing = checked.filterNot { it.isSatisfiedBy(installedRoles) }.toSet()
        val readiness = when {
            missing.isNotEmpty() -> ModelReadiness.MISSING
            checked.all { it.isSatisfiedBy(loadedRoles) } -> ModelReadiness.LOADED
            else -> ModelReadiness.INSTALLED_NOT_LOADED
        }
        return ModelAvailability(readiness, checked, missing)
    }
}
