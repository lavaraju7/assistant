package com.assistant.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelAvailabilityRuleTest {

    private val chat = setOf(ModelRole.CHAT)

    @Test
    fun aLoadedRequiredModelIsLoaded() {
        val result = ModelAvailabilityRule.availability(chat, installedRoles = chat, loadedRoles = chat)
        assertEquals(ModelReadiness.LOADED, result.readiness)
        assertTrue(result.missingRoles.isEmpty())
    }

    @Test
    fun anInstalledModelNotInMemoryIsInstalledNotLoaded() {
        val result = ModelAvailabilityRule.availability(chat, installedRoles = chat, loadedRoles = emptySet())
        assertEquals(ModelReadiness.INSTALLED_NOT_LOADED, result.readiness)
    }

    @Test
    fun aMissingRequiredModelIsMissingAndNamed() {
        val result = ModelAvailabilityRule.availability(chat, installedRoles = setOf(ModelRole.ASR), loadedRoles = setOf(ModelRole.ASR))
        assertEquals(ModelReadiness.MISSING, result.readiness)
        assertEquals(chat, result.missingRoles)
    }

    @Test
    fun theStateFollowsTheActivitysOwnRolesNotOnlyChat() {
        // An activity needing speech recognition, with chat present but no ASR model.
        val result = ModelAvailabilityRule.availability(
            requiredRoles = setOf(ModelRole.ASR),
            installedRoles = chat,
            loadedRoles = chat
        )
        assertEquals(ModelReadiness.MISSING, result.readiness)
        assertEquals(setOf(ModelRole.ASR), result.missingRoles)
    }

    @Test
    fun aSpokenDrillChecksSpeechRecognitionAndTheChatModel() {
        val result = ModelAvailabilityRule.availability(emptySet(), installedRoles = emptySet(), loadedRoles = emptySet())
        assertEquals(setOf(ModelRole.ASR, ModelRole.CHAT), result.checkedRoles)
        assertEquals(ModelReadiness.MISSING, result.readiness)
    }

    @Test
    fun aDrillWithOnlyTheChatModelStillMissesSpeechRecognition() {
        val result = ModelAvailabilityRule.availability(emptySet(), installedRoles = chat, loadedRoles = chat)
        assertEquals(ModelReadiness.MISSING, result.readiness)
        assertEquals(setOf(ModelRole.ASR), result.missingRoles)
    }

    @Test
    fun theFallbackChatModelSatisfiesChat() {
        val fallback = setOf(ModelRole.CHAT_FALLBACK)
        assertEquals(
            ModelReadiness.LOADED,
            ModelAvailabilityRule.availability(chat, installedRoles = fallback, loadedRoles = fallback).readiness
        )
        assertEquals(
            ModelReadiness.INSTALLED_NOT_LOADED,
            ModelAvailabilityRule.availability(chat, installedRoles = fallback, loadedRoles = emptySet()).readiness
        )
    }

    @Test
    fun loadedOnlyWhenEveryCheckedRoleIsLoaded() {
        val both = setOf(ModelRole.CHAT, ModelRole.ASR)
        val result = ModelAvailabilityRule.availability(both, installedRoles = both, loadedRoles = chat)
        assertEquals(ModelReadiness.INSTALLED_NOT_LOADED, result.readiness)
    }

    private fun model(role: ModelRole, id: String, status: ModelStatus = ModelStatus.INSTALLED) =
        InstalledModel(id, role, "test", id, "$id.bin", "/$id", 1, "", status, "test")

    @Test
    fun theMainChatModelIsActiveWhateverTheListOrder() {
        val models = listOf(model(ModelRole.CHAT_FALLBACK, "small"), model(ModelRole.CHAT, "main"))
        assertEquals("main", activeModelFor(ModelRole.CHAT, models)?.id)
    }

    @Test
    fun theFallbackIsUsedOnlyWithoutAnInstalledMainChatModel() {
        val models = listOf(model(ModelRole.CHAT, "main", ModelStatus.DOWNLOADING), model(ModelRole.CHAT_FALLBACK, "small"))
        assertEquals("small", activeModelFor(ModelRole.CHAT, models)?.id)
        assertNull(activeModelFor(ModelRole.CHAT, listOf(model(ModelRole.CHAT, "main", ModelStatus.INCOMPATIBLE))))
    }

    @Test
    fun otherRolesHaveNoFallback() {
        val models = listOf(model(ModelRole.CHAT, "main"), model(ModelRole.ASR, "asr"))
        assertEquals("asr", activeModelFor(ModelRole.ASR, models)?.id)
        assertNull(activeModelFor(ModelRole.EMBEDDING, models))
        assertNull("the fallback never stands in for a role other than chat", activeModelFor(ModelRole.CHAT_FALLBACK, listOf(model(ModelRole.CHAT, "main"))))
    }
}
