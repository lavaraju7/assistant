package com.assistant.domain.model

import org.junit.Assert.assertEquals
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
    fun anActivityNeedingNoModelChecksTheChatModel() {
        val result = ModelAvailabilityRule.availability(emptySet(), installedRoles = emptySet(), loadedRoles = emptySet())
        assertEquals(chat, result.checkedRoles)
        assertEquals(ModelReadiness.MISSING, result.readiness)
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
}
