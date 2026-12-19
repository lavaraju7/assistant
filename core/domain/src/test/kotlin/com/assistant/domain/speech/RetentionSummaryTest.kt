package com.assistant.domain.speech

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RetentionSummaryTest {

    private fun rec(id: String, bytes: Long, deadline: Long? = null) =
        RecordingItem(id, "/$id", 1000L, fileSizeBytes = bytes, retentionDeadline = deadline)

    @Test
    fun noRecordingsMeansNothingKeptAndNothingScheduled() {
        val summary = RetentionSummary.of(AudioRetentionPolicy.KEEP_FOREVER, emptyList())
        assertEquals(0, summary.recordingCount)
        assertEquals(0L, summary.totalBytes)
        assertEquals(0, summary.expiringCount)
        assertNull(summary.nextDeletionAtMs)
    }

    @Test
    fun theFiguresAddUpAndTheNextDeletionIsTheEarliestDate() {
        val summary = RetentionSummary.of(
            AudioRetentionPolicy.THIRTY_DAYS,
            listOf(rec("a", 2_000, deadline = 900), rec("b", 3_000, deadline = 500), rec("c", 1_000, deadline = null))
        )
        assertEquals(AudioRetentionPolicy.THIRTY_DAYS, summary.policy)
        assertEquals(3, summary.recordingCount)
        assertEquals(6_000L, summary.totalBytes)
        assertEquals(2, summary.expiringCount)
        assertEquals(500L, summary.nextDeletionAtMs)
    }

    @Test
    fun recordingsKeptForeverHaveNoDeletionDate() {
        val summary = RetentionSummary.of(AudioRetentionPolicy.KEEP_FOREVER, listOf(rec("a", 10), rec("b", 20)))
        assertEquals(0, summary.expiringCount)
        assertNull(summary.nextDeletionAtMs)
    }
}
