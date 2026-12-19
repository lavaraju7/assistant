package com.assistant.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeakingTargetsTest {

    @Test
    fun theDefaultsAreTheFirstGuessesOfDecision102() {
        assertEquals(SpeakingTargets(120.0, 160.0, 3.0), SpeakingTargets.DEFAULT)
        assertTrue(SpeakingTargets.DEFAULT.isValid)
    }

    @Test
    fun targetsOutsideTheLimitsOrWithANarrowPaceRangeAreNotValid() {
        assertFalse(SpeakingTargets(60.0, 160.0, 3.0).isValid)
        assertFalse(SpeakingTargets(140.0, 145.0, 3.0).isValid)
        assertFalse(SpeakingTargets(120.0, 160.0, 0.0).isValid)
        assertFalse(SpeakingTargets(120.0, 260.0, 3.0).isValid)
    }

    @Test
    fun coercedTargetsAreAlwaysValid() {
        assertTrue(SpeakingTargets.coerced(215.0, 150.0, 40.0).isValid)
        assertEquals(SpeakingTargets(100.0, 110.0, 0.5), SpeakingTargets.coerced(100.0, 102.0, 0.1))
    }

    @Test
    fun targetsAreStoredAndReadBackAndOtherPreferencesAreKept() {
        val start = ProfilePreferences.withThemeChoice("{}", ThemeChoice.DARK)
        val stored = ProfilePreferences.withSpeakingTargets(start, SpeakingTargets(130.0, 175.0, 4.5))
        assertEquals(SpeakingTargets(130.0, 175.0, 4.5), ProfilePreferences.speakingTargets(stored))
        assertEquals(ThemeChoice.DARK, ProfilePreferences.themeChoice(stored))
    }

    @Test
    fun theDefaultsAreStoredAsNoEntry() {
        val stored = ProfilePreferences.withSpeakingTargets("{}", SpeakingTargets(130.0, 175.0, 4.5))
        val reset = ProfilePreferences.withSpeakingTargets(stored, SpeakingTargets.DEFAULT)
        assertFalse(reset.contains(ProfilePreferences.SPEAKING_TARGETS))
        assertEquals(SpeakingTargets.DEFAULT, ProfilePreferences.speakingTargets(reset))
    }

    @Test
    fun missingBrokenOrOutOfRangeStoredTargetsFallBackToTheDefaults() {
        assertEquals(SpeakingTargets.DEFAULT, ProfilePreferences.speakingTargets("{}"))
        assertEquals(SpeakingTargets.DEFAULT, ProfilePreferences.speakingTargets("not json"))
        assertEquals(SpeakingTargets.DEFAULT, ProfilePreferences.speakingTargets("""{"speakingTargets":{"paceMin":120}}"""))
        assertEquals(
            SpeakingTargets.DEFAULT,
            ProfilePreferences.speakingTargets("""{"speakingTargets":{"paceMin":10,"paceMax":400,"fillersMax":3}}""")
        )
    }

    @Test
    fun theUsualPaceNeedsFiveRecordingsAndUsesTheLatestTen() {
        assertNull(UsualSpeakingRule.of(List(4) { 140.0 to 2.0 }))
        val old = List(5) { 200.0 to 9.0 }
        val recent = List(10) { i -> (130.0 + i) to 2.0 }
        val usual = UsualSpeakingRule.of(old + recent)!!
        assertEquals(10, usual.recordings)
        assertEquals(134.5, usual.medianWpm, 1e-9)
        assertEquals(2.0, usual.medianFillersPer100Words, 1e-9)
    }

    @Test
    fun recordingsWithNoMeasuredPaceAreLeftOut() {
        assertNull(UsualSpeakingRule.of(List(4) { 140.0 to 2.0 } + (0.0 to 0.0)))
    }
}
