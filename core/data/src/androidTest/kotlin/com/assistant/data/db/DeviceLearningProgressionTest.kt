package com.assistant.data.db

import com.assistant.domain.common.AppDispatchers
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.assistant.data.db.entity.SessionEntity
import com.assistant.data.db.security.DatabaseKeyManager
import com.assistant.data.learning.LearningRepositoryImpl
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillCategory
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.learning.SkillTrend
import com.assistant.domain.practice.PracticeExercise
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * M8 acceptance device check (PLAN.md M8): "after one session, skills show as 'not enough data';
 * after sessions on three days (use a debug clock), a weakness appears with its evidence and a
 * matching exercise is recommended." [LearningEngine.computeSkillStatus] and
 * [com.assistant.domain.learning.ActivityRanker] are pure functions already covered by
 * `LearningEngineTest` at the JVM level with fabricated timestamps (the "debug clock"); this test
 * is the missing piece - proving the same staggered-timestamp observations round-trip correctly
 * through the real encrypted Room/SQLCipher database on a physical device, which is what the
 * acceptance check is actually asking to be verified on-device rather than with fakes.
 */
@RunWith(AndroidJUnit4::class)
class DeviceLearningProgressionTest {

    private lateinit var context: Context
    private lateinit var keyManager: DatabaseKeyManager
    private lateinit var database: AppDatabase
    private val dbName = "device_learning_progression.db"

    private val day0 = 1_700_000_000_000L
    private val oneDayMs = 24 * 60 * 60 * 1000L

    @Before
    fun setUp() {
        System.loadLibrary("sqlcipher")
        context = ApplicationProvider.getApplicationContext()
        context.deleteDatabase(dbName)

        keyManager = DatabaseKeyManager(context)
        val passphrase = keyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)

        database = Room.databaseBuilder(context, AppDatabase::class.java, dbName)
            .openHelperFactory(factory)
            .allowMainThreadQueries()
            .build()
    }

    @After
    fun tearDown() {
        if (::database.isInitialized && database.isOpen) {
            database.close()
        }
        context.deleteDatabase(dbName)
    }

    @Test
    fun testSkillProgressionAcrossThreeDaysOnRealDevice() = runBlocking {
        val repo = LearningRepositoryImpl(
            skillDao = database.skillDao(),
            memoryDao = database.memoryDao(),
            reviewCardDao = database.reviewCardDao(),
            exerciseAttemptDao = database.exerciseAttemptDao(),
            dispatchers = AppDispatchers.platform()
        )

        val skillId = "conciseness"
        repo.saveSkill(
            Skill(
                id = skillId,
                category = SkillCategory.COMMUNICATION,
                name = "Conciseness",
                level = null,
                isProvisional = true,
                observationCount = 0,
                sessionCount = 0,
                spread = 0.0,
                trend = SkillTrend.INSUFFICIENT_DATA,
                lastAssessedAt = 0L
            )
        )

        // --- Day 1: one session, one observation ---
        database.sessionDao().insertSession(
            SessionEntity(id = "session_day1", type = "SPEAKING_PRACTICE", mode = "PRACTICE", status = "COMPLETED", startedAt = day0, endedAt = day0)
        )
        repo.recordObservations(
            listOf(
                SkillObservation(
                    id = "obs_day1",
                    skillId = skillId,
                    sessionId = "session_day1",
                    score = 1.5,
                    timestamp = day0,
                    evidence = "Rambled for two minutes before reaching the actual answer."
                )
            )
        )

        val afterOneSession = LearningEngine.computeSkillStatus(
            skillId = skillId,
            category = SkillCategory.COMMUNICATION,
            name = "Conciseness",
            observations = repo.getObservationsForSkill(skillId)
        )
        assertTrue(
            "After a single session the skill must show as not-enough-data (provisional), per Hard Rule 6",
            afterOneSession.isProvisional
        )
        assertEquals(null, afterOneSession.level)

        // --- Days 2 and 3: two more sessions, two more low-scoring observations ---
        database.sessionDao().insertSession(
            SessionEntity(id = "session_day2", type = "SPEAKING_PRACTICE", mode = "PRACTICE", status = "COMPLETED", startedAt = day0 + oneDayMs, endedAt = day0 + oneDayMs)
        )
        database.sessionDao().insertSession(
            SessionEntity(id = "session_day3", type = "SPEAKING_PRACTICE", mode = "PRACTICE", status = "COMPLETED", startedAt = day0 + 2 * oneDayMs, endedAt = day0 + 2 * oneDayMs)
        )
        repo.recordObservations(
            listOf(
                SkillObservation(
                    id = "obs_day2",
                    skillId = skillId,
                    sessionId = "session_day2",
                    score = 1.0,
                    timestamp = day0 + oneDayMs,
                    evidence = "Took four separate attempts to state the main point."
                ),
                SkillObservation(
                    id = "obs_day3",
                    skillId = skillId,
                    sessionId = "session_day3",
                    score = 1.5,
                    timestamp = day0 + 2 * oneDayMs,
                    evidence = "Repeated the same point three times without adding new information."
                )
            )
        )

        val allObservations = repo.getObservationsForSkill(skillId)
        assertEquals(3, allObservations.size)
        assertTrue(
            "Every persisted observation must retain its evidence text through the encrypted database round-trip",
            allObservations.all { it.evidence.isNotBlank() }
        )

        val afterThreeDays = LearningEngine.computeSkillStatus(
            skillId = skillId,
            category = SkillCategory.COMMUNICATION,
            name = "Conciseness",
            observations = allObservations
        )
        assertFalse(
            "After 3 observations across 3 distinct sessions the skill must no longer be provisional",
            afterThreeDays.isProvisional
        )
        assertNotNull("A non-provisional skill must have a computed level", afterThreeDays.level)
        assertTrue(
            "The computed level must reflect the consistently low scores (weakness), got ${afterThreeDays.level}",
            afterThreeDays.level!! <= 2.0
        )
        assertEquals(3, afterThreeDays.sessionCount)
        repo.saveSkill(afterThreeDays)

        // --- A matching exercise must be recommended for the now-established weakness ---
        // ActivityRanker replaced LearningEngine.rankExerciseRecommendations in M11 Task 6 (decision 22).
        val ranked = com.assistant.domain.learning.ActivityRanker.rank(
            com.assistant.domain.learning.RankingInput(
                preferences = com.assistant.domain.learning.LearningPreferences.DEFAULT,
                activities = com.assistant.domain.practice.PracticeActivityCatalog.ALL,
                skills = listOf(afterThreeDays),
                reviewCards = emptyList(),
                exerciseAttempts = emptyList(),
                sessions = emptyList(),
                installedRoles = emptySet(),
                nowMs = day0 + 3 * oneDayMs
            )
        )
        val topRecommendation = ranked.firstOrNull()
        assertNotNull("A weak, established skill must produce at least one recommendation", topRecommendation)
        assertEquals(
            "The top recommendation must target the weak skill established over the three days",
            skillId,
            topRecommendation?.targetSkillId
        )
        assertTrue(
            "The recommended activity must be one whose targetSkills actually include '$skillId'",
            topRecommendation!!.activity.targetSkills.contains(skillId)
        )
    }
}
