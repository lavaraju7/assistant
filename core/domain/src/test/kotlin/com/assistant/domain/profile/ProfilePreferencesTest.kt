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
}
