package com.assistant.domain.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommunicationProfileTest {

    @Test
    fun aNewProfileHasNothingAnsweredAndNoLens() {
        val profile = CommunicationProfile()
        assertFalse(profile.nativeLanguageAnswered)
        assertFalse(profile.lensAvailable)
        assertNull(profile.knownNativeLanguage)
    }

    @Test
    fun theFirstCuratedLanguagesAreTeluguHindiAndTamil() {
        assertEquals(setOf("te", "hi", "ta"), SpokenLanguages.ALL.filter { it.hasProfile }.map { it.code }.toSet())
        assertEquals(SpokenLanguages.ALL.size, SpokenLanguages.ALL.map { it.code }.toSet().size)
        assertFalse(SpokenLanguages.ALL.any { it.code == SpokenLanguages.OTHER })
    }

    @Test
    fun theLensIsOnlyAvailableForACuratedNativeLanguage() {
        assertTrue(CommunicationProfile().withNativeLanguage("te").lensAvailable)
        assertFalse(CommunicationProfile().withNativeLanguage("kn").lensAvailable)
        val notListed = CommunicationProfile().withNativeLanguage(SpokenLanguages.OTHER)
        assertTrue("answered, even when not listed", notListed.nativeLanguageAnswered)
        assertFalse(notListed.lensAvailable)
    }

    @Test
    fun anUnknownNativeLanguageCodeIsDropped() {
        assertNull(CommunicationProfile().withNativeLanguage("xx").nativeLanguage)
    }

    @Test
    fun otherLanguagesNeverContainTheNativeOneOrUnlistedCodes() {
        val profile = CommunicationProfile()
            .withOtherLanguage("hi", true).withOtherLanguage("en", true).withOtherLanguage("xx", true)
            .withNativeLanguage("hi")
        assertEquals(setOf("en"), profile.otherLanguages)
        assertEquals(setOf("en"), profile.withOtherLanguage("hi", true).otherLanguages)
        assertTrue(profile.withOtherLanguage("en", false).otherLanguages.isEmpty())
    }

    @Test
    fun usesAndGoalsAreAddedAndRemoved() {
        val profile = CommunicationProfile()
            .withEnglishUse(EnglishUse.WORK, true).withEnglishUse(EnglishUse.STUDY, true).withEnglishUse(EnglishUse.WORK, false)
            .withSpeakingGoal(SpeakingGoal.PRESENTING, true)
        assertEquals(setOf(EnglishUse.STUDY), profile.englishUses)
        assertEquals(setOf(SpeakingGoal.PRESENTING), profile.speakingGoals)
    }

    // --- Stored inside the profile's preferences JSON ---

    @Test
    fun aProfileReadsBackUnchangedAndKeepsOtherPreferences() {
        val profile = CommunicationProfile()
            .withNativeLanguage("ta").withOtherLanguage("hi", true).withOtherLanguage("en", true)
            .copy(englishExperience = EnglishExperience.FIVE_TO_TEN_YEARS)
            .withEnglishUse(EnglishUse.WORK, true).withEnglishUse(EnglishUse.ONLINE, true)
            .withSpeakingGoal(SpeakingGoal.MEETINGS_AND_WORK, true).withSpeakingGoal(SpeakingGoal.TELLING_STORIES, true)

        val json = ProfilePreferences.withCommunicationProfile("""{"recordingConsent": true}""", profile)

        assertEquals(profile, ProfilePreferences.communicationProfile(json))
        assertTrue(ProfilePreferences.hasRecordingConsent(json))
        // Writing other settings afterwards keeps the profile.
        val later = ProfilePreferences.withRecordingConsent(json, false)
        assertEquals(profile, ProfilePreferences.communicationProfile(later))
    }

    @Test
    fun missingOrMalformedJsonReadsAsAnEmptyProfile() {
        assertEquals(CommunicationProfile(), ProfilePreferences.communicationProfile("{}"))
        assertEquals(CommunicationProfile(), ProfilePreferences.communicationProfile("not json"))
        assertEquals(CommunicationProfile(), ProfilePreferences.communicationProfile("""{"communicationProfile": 3}"""))
    }

    @Test
    fun unknownStoredValuesAreDroppedOnRead() {
        val json = """{"communicationProfile": {"nativeLanguage": "xx", "otherLanguages": ["hi", "zz"],
            "englishExperience": "FOREVER", "englishUses": ["WORK", "REMOVED_LATER"], "speakingGoals": ["PRESENTING", 5]}}"""
        val profile = ProfilePreferences.communicationProfile(json)
        assertNull(profile.nativeLanguage)
        assertEquals(setOf("hi"), profile.otherLanguages)
        assertNull(profile.englishExperience)
        assertEquals(setOf(EnglishUse.WORK), profile.englishUses)
        assertEquals(setOf(SpeakingGoal.PRESENTING), profile.speakingGoals)
    }
}
