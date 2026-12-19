package com.assistant.domain.speech

/**
 * What the recording store holds under the user's retention choice, in figures (PLAN.md U5d).
 * [expiringCount] is how many recordings have a deletion date, and [nextDeletionAtMs] is the
 * earliest of those dates; both are zero or null when nothing is scheduled to go.
 */
data class RetentionSummary(
    val policy: AudioRetentionPolicy,
    val recordingCount: Int,
    val totalBytes: Long,
    val expiringCount: Int,
    val nextDeletionAtMs: Long?
) {
    companion object {
        fun of(policy: AudioRetentionPolicy, recordings: List<RecordingItem>): RetentionSummary {
            val deadlines = recordings.mapNotNull { it.retentionDeadline }
            return RetentionSummary(
                policy = policy,
                recordingCount = recordings.size,
                totalBytes = recordings.sumOf { it.fileSizeBytes },
                expiringCount = deadlines.size,
                nextDeletionAtMs = deadlines.minOrNull()
            )
        }
    }
}
