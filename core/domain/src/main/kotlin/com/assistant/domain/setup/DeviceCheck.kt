package com.assistant.domain.setup

import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.isSatisfiedBy

/** What the app can do for the user, which depends on which models are installed (PLAN.md U1b). */
enum class Capability {
    /** Recording and the measured sound facts: pace, pauses, loudness. Needs no model. */
    RECORD_AND_MEASURE,

    /** A transcript of a recording, from the speech recognition model. */
    TRANSCRIPT,

    /** AI feedback and chat, from the chat model. */
    AI_FEEDBACK,

    /** Searching the user's own notes and documents, from the embedding model. */
    KNOWLEDGE_SEARCH
}

/** Why the recommended set cannot be installed as it stands. */
sealed interface SetupIssue {
    /** There is not enough free storage for what is left to download, with some room kept free. */
    data class NotEnoughSpace(val neededBytes: Long, val freeBytes: Long) : SetupIssue {
        val missingBytes: Long get() = neededBytes - freeBytes
    }

    /** The device has less memory than this model needs, so it is left out rather than installed and never run. */
    data class CannotRun(val model: CatalogModel, val deviceRamMb: Int) : SetupIssue
}

/**
 * The outcome of checking this device against the recommended set (X2: chat, speech recognition,
 * VAD, embedding). [toInstall] holds only models that are not installed yet and that the device can
 * run; [issues] says, in typed form, why the set cannot be installed whole.
 */
data class DeviceCheck(
    val toInstall: List<CatalogModel>,
    val downloadBytes: Long,
    val neededFreeBytes: Long,
    val issues: List<SetupIssue>,
    val worksNow: Set<Capability>,
    val worksAfterInstall: Set<Capability>
) {
    /** True when everything still to install can be installed: enough space and every model can run. */
    val canInstallAll: Boolean get() = issues.isEmpty()

    /** True when nothing is left to install. */
    val isComplete: Boolean get() = toInstall.isEmpty() && issues.none { it is SetupIssue.CannotRun }
}

object DeviceChecks {

    /** The recommended set, in install order (X2). Choosing other models stays in Model Manager. */
    val RECOMMENDED_ROLES: List<ModelRole> = listOf(ModelRole.CHAT, ModelRole.ASR, ModelRole.VAD, ModelRole.EMBEDDING)

    /** Storage kept free after the install, so the phone is not filled to the last byte. */
    const val FREE_SPACE_MARGIN_BYTES: Long = 256L * 1024 * 1024

    /**
     * Bytes the install needs at its peak: what is downloaded plus, for a model published as an
     * archive, the files extracted from it while the archive is still there.
     */
    fun peakBytes(model: CatalogModel): Long {
        val download = model.downloadFiles.sumOf { it.sizeBytes }
        val extracted = if (model.archive != null) model.sizeBytes else 0L
        return download + extracted
    }

    /**
     * @param installedRoles roles that already have a usable model installed
     * @param totalRamMb the device's memory
     * @param freeBytes free storage where models are kept
     */
    fun check(
        catalog: List<CatalogModel>,
        installedRoles: Set<ModelRole>,
        totalRamMb: Int,
        freeBytes: Long
    ): DeviceCheck {
        val issues = mutableListOf<SetupIssue>()
        val toInstall = mutableListOf<CatalogModel>()
        val runnableRoles = mutableSetOf<ModelRole>()

        RECOMMENDED_ROLES.forEach { role ->
            if (role.isSatisfiedBy(installedRoles)) {
                runnableRoles += role
                return@forEach
            }
            val candidates = catalog.filter { it.role == role }
            val runnable = candidates.firstOrNull { it.minRamMb <= totalRamMb }
            when {
                runnable != null -> {
                    toInstall += runnable
                    runnableRoles += role
                }
                candidates.isNotEmpty() -> issues += SetupIssue.CannotRun(candidates.first(), totalRamMb)
            }
        }

        val downloadBytes = toInstall.sumOf { peakBytes(it) }
        val needed = if (toInstall.isEmpty()) 0L else downloadBytes + FREE_SPACE_MARGIN_BYTES
        if (needed > freeBytes) issues += SetupIssue.NotEnoughSpace(needed, freeBytes)

        return DeviceCheck(
            toInstall = toInstall,
            downloadBytes = downloadBytes,
            neededFreeBytes = needed,
            issues = issues,
            worksNow = capabilities(installedRoles),
            worksAfterInstall = capabilities(runnableRoles)
        )
    }

    private fun capabilities(roles: Set<ModelRole>): Set<Capability> = buildSet {
        add(Capability.RECORD_AND_MEASURE)
        if (ModelRole.ASR.isSatisfiedBy(roles)) add(Capability.TRANSCRIPT)
        if (ModelRole.CHAT.isSatisfiedBy(roles)) add(Capability.AI_FEEDBACK)
        if (ModelRole.EMBEDDING.isSatisfiedBy(roles)) add(Capability.KNOWLEDGE_SEARCH)
    }
}
