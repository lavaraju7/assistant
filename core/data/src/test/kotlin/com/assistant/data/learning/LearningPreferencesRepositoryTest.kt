package com.assistant.data.learning

import com.assistant.data.db.dao.LearningPreferenceDao
import com.assistant.data.db.entity.LearningTrackPreferenceEntity
import com.assistant.domain.common.DomainResult
import com.assistant.domain.learning.LearningObjective
import com.assistant.domain.learning.LearningPreferences
import com.assistant.domain.learning.LearningTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LearningPreferencesRepositoryTest {

    private class FakeLearningPreferenceDao : LearningPreferenceDao {
        val rows = MutableStateFlow<Map<String, LearningTrackPreferenceEntity>>(emptyMap())
        override fun observeAll(): Flow<List<LearningTrackPreferenceEntity>> =
            rows.map { it.values.toList() }
        override suspend fun getAll() = rows.value.values.toList()
        override suspend fun upsertAll(rows: List<LearningTrackPreferenceEntity>) {
            this.rows.value = this.rows.value + rows.associateBy { it.track }
        }
    }

    private val dao = FakeLearningPreferenceDao()
    private val repository = LearningPreferencesRepositoryImpl(dao)

    @Test
    fun nothingSavedReadsAsNullSoTheAppKnowsItIsAFirstTimeUser() = runTest {
        assertNull(repository.get())
        assertNull(repository.observe().first())
    }

    @Test
    fun savedPreferencesReadBackUnchanged() = runTest {
        val prefs = LearningPreferences.DEFAULT
            .withWeight(LearningTrack.COMMUNICATION, 60)
            .withObjective(LearningObjective.STRUCTURE_ANSWERS, true)
            .withObjective(LearningObjective.SPEAK_CLEARLY, true)
            .withObjective(LearningObjective.TECHNICAL_INTERVIEWS, true)
            .withPreferredMinutes(LearningTrack.INTERVIEW, 15)

        assertTrue(repository.save(prefs) is DomainResult.Success)

        assertEquals(prefs, repository.get())
        assertEquals(prefs, repository.observe().first())
        assertEquals(2, dao.rows.value.size)
    }

    @Test
    fun invalidPreferencesAreRejectedAndNothingIsStored() = runTest {
        val invalid = LearningPreferences.DEFAULT.copy(
            interview = LearningPreferences.DEFAULT.interview.copy(weightPercent = 70)
        )

        assertTrue(repository.save(invalid) is DomainResult.Failure)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun savingAgainReplacesTheEarlierValues() = runTest {
        repository.save(LearningPreferences.DEFAULT)
        val updated = LearningPreferences.DEFAULT.withTrackEnabled(LearningTrack.INTERVIEW, false)

        repository.save(updated)

        assertEquals(updated, repository.get())
        assertEquals(2, dao.rows.value.size)
    }

    @Test
    fun aMissingTrackRowReadsAsNotSaved() = runTest {
        repository.save(LearningPreferences.DEFAULT)
        dao.rows.value = dao.rows.value - LearningTrack.INTERVIEW.name

        assertNull(repository.get())
    }

    @Test
    fun unknownObjectiveNamesAreDroppedOnRead() = runTest {
        repository.save(LearningPreferences.DEFAULT.withObjective(LearningObjective.SPEAK_CLEARLY, true))
        val row = dao.rows.value.getValue(LearningTrack.COMMUNICATION.name)
        dao.rows.value = dao.rows.value + (row.track to row.copy(objectives = "SPEAK_CLEARLY,REMOVED_LATER"))

        assertEquals(setOf(LearningObjective.SPEAK_CLEARLY), repository.get()?.communication?.objectives)
    }
}
