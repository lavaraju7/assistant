package com.assistant.data.speech

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.live.LiveCoachLevel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class SpeechSettingsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = UnconfinedTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    private lateinit var repository: SpeechSettingsRepositoryImpl

    @Before
    fun setup() {
        val testDataStoreFile = tempFolder.newFile("test_speech_settings.preferences_pb")
        val dataStore = PreferenceDataStoreFactory.create(
            scope = testScope,
            produceFile = { testDataStoreFile }
        )
        repository = SpeechSettingsRepositoryImpl(dataStore)
    }

    @Test
    fun testDefaultFillerLexiconMatchesBuiltIns() = testScope.runTest {
        val lexicon = repository.getFillerLexicon()
        assertTrue(lexicon.isUnambiguous("um"))
        assertTrue(lexicon.isUnambiguous("uh"))
        assertTrue(lexicon.isContextDependent("like"))
        assertTrue(lexicon.isContextDependent("you know"))
        assertFalse(lexicon.isUnambiguous("banana"))
    }

    @Test
    fun testAddUnambiguousFiller() = testScope.runTest {
        repository.addUnambiguousFiller("erm")
        val lexicon = repository.getFillerLexicon()
        assertTrue(lexicon.isUnambiguous("erm"))

        // Promoting context-dependent to unambiguous
        repository.addUnambiguousFiller("like")
        val updated = repository.getFillerLexicon()
        assertTrue(updated.isUnambiguous("like"))
        assertFalse(updated.isContextDependent("like"))
    }

    @Test
    fun testAddContextDependentFiller() = testScope.runTest {
        repository.addContextDependentFiller("right")
        val lexicon = repository.getFillerLexicon()
        assertTrue(lexicon.isContextDependent("right"))

        // Demoting unambiguous to context-dependent
        repository.addContextDependentFiller("hmm")
        val updated = repository.getFillerLexicon()
        assertTrue(updated.isContextDependent("hmm"))
        assertFalse(updated.isUnambiguous("hmm"))
    }

    @Test
    fun testRemoveFiller() = testScope.runTest {
        repository.removeFiller("um")
        repository.removeFiller("like")
        val lexicon = repository.getFillerLexicon()
        assertFalse(lexicon.isUnambiguous("um"))
        assertFalse(lexicon.isContextDependent("like"))
    }

    @Test
    fun testResetFillerLexicon() = testScope.runTest {
        repository.addUnambiguousFiller("custom_filler")
        repository.removeFiller("um")
        var lexicon = repository.getFillerLexicon()
        assertTrue(lexicon.isUnambiguous("custom_filler"))
        assertFalse(lexicon.isUnambiguous("um"))

        repository.resetFillerLexicon()
        lexicon = repository.getFillerLexicon()
        assertFalse(lexicon.isUnambiguous("custom_filler"))
        assertTrue(lexicon.isUnambiguous("um"))
        assertTrue(lexicon.isContextDependent("like"))
    }

    @Test
    fun testAudioRetentionPolicyPersistence() = testScope.runTest {
        assertEquals(AudioRetentionPolicy.KEEP_FOREVER, repository.getAudioRetentionPolicy())

        repository.setAudioRetentionPolicy(AudioRetentionPolicy.THIRTY_DAYS)
        assertEquals(AudioRetentionPolicy.THIRTY_DAYS, repository.audioRetentionPolicy.first())

        repository.setAudioRetentionPolicy(AudioRetentionPolicy.DELETE_AFTER_ANALYSIS)
        assertEquals(AudioRetentionPolicy.DELETE_AFTER_ANALYSIS, repository.getAudioRetentionPolicy())
    }

    @Test
    fun testPauseThresholdsPersistence() = testScope.runTest {
        assertEquals(250L, repository.getPauseThresholdMs())
        assertEquals(2000L, repository.getExtendedSilenceThresholdMs())

        repository.setPauseThresholdMs(300L)
        repository.setExtendedSilenceThresholdMs(2500L)

        assertEquals(300L, repository.getPauseThresholdMs())
        assertEquals(2500L, repository.getExtendedSilenceThresholdMs())
    }

    @Test
    fun testLiveCoachDefaultsToGentleWithoutVibrationAndPersists() = testScope.runTest {
        assertEquals(LiveCoachLevel.GENTLE, repository.getLiveCoachLevel())
        assertFalse(repository.getLiveCoachVibration())

        repository.setLiveCoachLevel(LiveCoachLevel.OFF)
        repository.setLiveCoachVibration(true)
        assertEquals(LiveCoachLevel.OFF, repository.liveCoachLevel.first())
        assertTrue(repository.liveCoachVibration.first())

        repository.setLiveCoachLevel(LiveCoachLevel.ACTIVE)
        assertEquals(LiveCoachLevel.ACTIVE, repository.getLiveCoachLevel())
    }
}
