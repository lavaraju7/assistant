package com.assistant.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilePreferencesTest {

    @Test
    fun settersKeepKeysTheyDoNotOwn() {
        val withSettings = ProfilePreferences.withGenerationSettings(
            """{"recordingConsent": true, "other": "kept"}""",
            ProfilePreferences.GenerationSettings(temperature = 0.3f, contextLength = 2048)
        )
        assertTrue(ProfilePreferences.hasRecordingConsent(withSettings))
        assertTrue(withSettings.contains("kept"))
        assertEquals(
            ProfilePreferences.GenerationSettings(0.3f, 2048),
            ProfilePreferences.generationSettings(withSettings)
        )

        val withConsent = ProfilePreferences.withRecordingConsent(withSettings, false)
        assertFalse(ProfilePreferences.hasRecordingConsent(withConsent))
        assertEquals(2048, ProfilePreferences.generationSettings(withConsent).contextLength)
    }

    @Test
    fun malformedOrMissingJsonReadsAsDefaults() {
        assertEquals(ProfilePreferences.GenerationSettings(), ProfilePreferences.generationSettings("not json"))
        assertEquals(ProfilePreferences.GenerationSettings(), ProfilePreferences.generationSettings(""))
        assertFalse(ProfilePreferences.hasRecordingConsent("""{"recordingConsent": "yes"}"""))
        assertTrue(ProfilePreferences.hasRecordingConsent(ProfilePreferences.withRecordingConsent("[1,2]", true)))
    }

    @Test
    fun theOnboardingStepIsOneUntilSavedAndKeepsOtherPreferences() {
        assertEquals(1, ProfilePreferences.onboardingStep("{}"))
        assertEquals(1, ProfilePreferences.onboardingStep("not json"))
        val json = ProfilePreferences.withOnboardingStep(ProfilePreferences.withRecordingConsent("{}", true), 4)
        assertEquals(4, ProfilePreferences.onboardingStep(json))
        assertEquals(true, ProfilePreferences.hasRecordingConsent(json))
    }

    @Test
    fun aStepBelowOneReadsAsOne() {
        assertEquals(1, ProfilePreferences.onboardingStep(ProfilePreferences.withOnboardingStep("{}", -3)))
        assertEquals(1, ProfilePreferences.onboardingStep("{\"onboardingStep\":0}"))
    }

    @Test
    fun theThemeFollowsTheSystemUntilChosenAndKeepsOtherPreferences() {
        assertEquals(ThemeChoice.DEFAULT, ProfilePreferences.themeChoice("{}"))
        assertEquals(ThemeChoice.LIGHT, ThemeChoice.DEFAULT) // the approved design is the light theme
        assertEquals(ThemeChoice.DEFAULT, ProfilePreferences.themeChoice("not json"))
        val json = ProfilePreferences.withThemeChoice(ProfilePreferences.withRecordingConsent("{}", true), ThemeChoice.DARK)
        assertEquals(ThemeChoice.DARK, ProfilePreferences.themeChoice(json))
        assertEquals(true, ProfilePreferences.hasRecordingConsent(json))
        assertEquals(ThemeChoice.LIGHT, ProfilePreferences.themeChoice(ProfilePreferences.withThemeChoice(json, ThemeChoice.LIGHT)))
    }

    @Test
    fun anUnknownThemeNameReadsAsTheSystem() {
        assertEquals(ThemeChoice.DEFAULT, ProfilePreferences.themeChoice("{\"theme\":\"SEPIA\"}"))
    }

    @Test
    fun focusModeIsOffUntilTurnedOnAndKeepsOtherPreferences() {
        assertFalse(ProfilePreferences.focusMode("{}"))
        assertFalse(ProfilePreferences.focusMode("not json"))
        assertFalse(ProfilePreferences.focusMode("""{"focusMode": "yes"}"""))
        val on = ProfilePreferences.withFocusMode(ProfilePreferences.withRecordingConsent("{}", true), true)
        assertTrue(ProfilePreferences.focusMode(on))
        assertTrue(ProfilePreferences.hasRecordingConsent(on))
        assertFalse(ProfilePreferences.focusMode(ProfilePreferences.withFocusMode(on, false)))
    }

    @Test
    fun seenMilestonesAccumulateAndTheSummaryWeekIsKept() {
        val once = ProfilePreferences.withSeenMilestones("{}", setOf("FIRST_RECORDING"))
        val twice = ProfilePreferences.withSummaryWeek(
            ProfilePreferences.withSeenMilestones(once, setOf("FIRST_REPEAT")), "2026-12-14"
        )

        assertEquals(setOf("FIRST_RECORDING", "FIRST_REPEAT"), ProfilePreferences.seenMilestones(twice))
        assertEquals("2026-12-14", ProfilePreferences.summaryWeek(twice))
        assertEquals(null, ProfilePreferences.summaryWeek("not json"))
    }
}
