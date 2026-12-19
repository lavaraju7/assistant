package com.assistant.data.learning

import com.assistant.data.db.dao.LearningPreferenceDao
import com.assistant.data.db.entity.LearningTrackPreferenceEntity
import com.assistant.domain.common.DomainResult
import com.assistant.domain.common.LearningObjective
import com.assistant.domain.common.FocusArea
import com.assistant.domain.learning.LearningPreferences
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
            .withWeight(FocusArea.CLARITY_STRUCTURE, 40)
            .withObjective(LearningObjective.STRUCTURE_ANSWERS, true)
            .withObjective(LearningObjective.SPEAK_CLEARLY, true)
            .withObjective(LearningObjective.TELL_STORIES, true)
            .withPreferredMinutes(FocusArea.LANGUAGE, 15)

        assertTrue(repository.save(prefs) is DomainResult.Success)

        assertEquals(prefs, repository.get())
        assertEquals(prefs, repository.observe().first())
        assertEquals(FocusArea.entries.size, dao.rows.value.size)
    }

    @Test
    fun invalidPreferencesAreRejectedAndNothingIsStored() = runTest {
        val areas = LearningPreferences.DEFAULT.areas
        val invalid = LearningPreferences(listOf(areas[0].copy(weightPercent = 70)) + areas.drop(1))

        assertTrue(repository.save(invalid) is DomainResult.Failure)
        assertTrue(dao.rows.value.isEmpty())
    }

    @Test
    fun savingAgainReplacesTheEarlierValues() = runTest {
        repository.save(LearningPreferences.DEFAULT)
        val updated = LearningPreferences.DEFAULT.withAreaEnabled(FocusArea.DELIVERY, false)

        repository.save(updated)

        assertEquals(updated, repository.get())
        assertEquals(FocusArea.entries.size, dao.rows.value.size)
    }

    @Test
    fun aMissingAreaRowReadsAsNotSaved() = runTest {
        repository.save(LearningPreferences.DEFAULT)
        dao.rows.value = dao.rows.value - FocusArea.LANGUAGE.name

        assertNull(repository.get())
    }

    @Test
    fun unknownObjectiveNamesAreDroppedOnRead() = runTest {
        repository.save(LearningPreferences.DEFAULT.withObjective(LearningObjective.SPEAK_CLEARLY, true))
        val row = dao.rows.value.getValue(FocusArea.DELIVERY.name)
        dao.rows.value = dao.rows.value + (row.track to row.copy(objectives = "SPEAK_CLEARLY,REMOVED_LATER"))

        assertEquals(setOf(LearningObjective.SPEAK_CLEARLY), repository.get()?.forArea(FocusArea.DELIVERY)?.objectives)
    }

    // --- Rows saved before the four focus areas (2026-12-19, SPEC.md CC1) ---

    private fun legacyRow(track: String, enabled: Boolean, weight: Int, objectives: String, minutes: Int) =
        LearningTrackPreferenceEntity(track, enabled, weight, objectives, minutes, updatedAt = 1)

    private fun saveLegacy(vararg rows: LearningTrackPreferenceEntity) {
        dao.rows.value = rows.associateBy { it.track }
    }

    @Test
    fun twoTrackRowsAreMappedToEveryAreaOnAtAnEqualShare() = runTest {
        saveLegacy(
            legacyRow("COMMUNICATION", true, 60, "SPEAK_CLEARLY,STRUCTURE_ANSWERS", 15),
            legacyRow("INTERVIEW", true, 40, "BEHAVIOURAL_STORIES,TECHNICAL_INTERVIEWS", 20)
        )

        val prefs = repository.get()!!

        assertTrue(prefs.problems().toString(), prefs.isValid)
        assertTrue(prefs.areas.all { it.enabled && it.weightPercent == 25 && it.preferredMinutes == 15 })
        assertEquals(setOf(LearningObjective.SPEAK_CLEARLY), prefs.forArea(FocusArea.DELIVERY).objectives)
        assertEquals(setOf(LearningObjective.STRUCTURE_ANSWERS), prefs.forArea(FocusArea.CLARITY_STRUCTURE).objectives)
        assertEquals(setOf(LearningObjective.TELL_STORIES), prefs.forArea(FocusArea.STORYTELLING).objectives)
    }

    @Test
    fun theLengthOfTheFirstEnabledOldTrackIsKept() = runTest {
        saveLegacy(
            legacyRow("COMMUNICATION", false, 0, "", 5),
            legacyRow("INTERVIEW", true, 100, "", 30)
        )
        assertEquals(30, repository.get()!!.forArea(FocusArea.LANGUAGE).preferredMinutes)
    }

    @Test
    fun anUnusableOldLengthFallsBackToTheDefault() = runTest {
        saveLegacy(legacyRow("COMMUNICATION", true, 100, "", 7))
        assertEquals(LearningPreferences.DEFAULT_MINUTES, repository.get()!!.forArea(FocusArea.LANGUAGE).preferredMinutes)
    }

    @Test
    fun savingAfterReadingOldRowsWritesTheFourAreaForm() = runTest {
        saveLegacy(legacyRow("COMMUNICATION", true, 50, "", 10), legacyRow("INTERVIEW", true, 50, "", 10))

        repository.save(repository.get()!!)

        assertEquals(FocusArea.entries.map { it.name }.toSet(), dao.rows.value.keys.filter { it in FocusArea.entries.map { a -> a.name } }.toSet())
        assertEquals(LearningPreferences.DEFAULT, repository.get())
    }

    @Test
    fun rowsOfAnUnknownTrackAreNotMistakenForOldPreferences() = runTest {
        saveLegacy(legacyRow("SOMETHING_ELSE", true, 100, "", 10))
        assertNull(repository.get())
    }
}
