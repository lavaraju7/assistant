package com.assistant.data.interview

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.assistant.domain.interview.InterviewerStyle
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

@OptIn(ExperimentalCoroutinesApi::class)
class InterviewPreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testScope = TestScope(UnconfinedTestDispatcher())
    private lateinit var repository: InterviewPreferencesRepositoryImpl

    @Before
    fun setup() {
        val file = tempFolder.newFile("test_interview_settings.preferences_pb")
        repository = InterviewPreferencesRepositoryImpl(
            PreferenceDataStoreFactory.create(scope = testScope, produceFile = { file })
        )
    }

    @Test
    fun stylesAreRememberedPerMode() = testScope.runTest {
        assertNull(repository.styleFor("technical"))
        repository.setStyle("technical", InterviewerStyle.STRICT_INTERVIEWER)
        repository.setStyle("behavioral", InterviewerStyle.PATIENT_MENTOR)

        assertEquals(InterviewerStyle.STRICT_INTERVIEWER, repository.styleFor("technical"))
        assertEquals(InterviewerStyle.PATIENT_MENTOR, repository.styleFor("Behavioral"))

        repository.setStyle("technical", null)
        assertNull(repository.styleFor("technical"))
    }

    @Test
    fun liveCoachIsOffByDefault() = testScope.runTest {
        assertFalse(repository.liveCoachInInterviews())
        repository.setLiveCoachInInterviews(true)
        assertTrue(repository.liveCoachInInterviews())
    }

    @Test
    fun resetForgetsEverything() = testScope.runTest {
        repository.setStyle("technical", InterviewerStyle.STRICT_INTERVIEWER)
        repository.setLiveCoachInInterviews(true)

        repository.reset()

        assertNull(repository.styleFor("technical"))
        assertFalse(repository.liveCoachInInterviews())
    }
}
