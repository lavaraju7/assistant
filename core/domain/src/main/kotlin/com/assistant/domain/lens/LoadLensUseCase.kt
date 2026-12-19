package com.assistant.domain.lens

import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.Skill
import com.assistant.domain.practice.PracticeSessions
import com.assistant.domain.profile.CommunicationProfile
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.metrics.Measured
import com.assistant.domain.speech.metrics.RhythmMetrics

/**
 * Reads stored recordings, attempts and skills and builds the lens (PLAN.md P3.3). Reads only.
 * Read-aloud results are worked out from the stored transcript each time, so nothing new is
 * stored (NL6). Null when the lens is off: no answer, "not listed", or no valid profile (CC8).
 */
class LoadLensUseCase(
    private val recordingRepository: RecordingRepository,
    private val profileRepository: LanguageProfileRepository
) {
    suspend fun load(profile: CommunicationProfile, attempts: List<ExerciseAttempt>, skills: List<Skill>): LensReport? {
        if (!profile.lensAvailable) return null
        val languageProfile = profileRepository.profileFor(profile.nativeLanguage ?: return null) ?: return null
        val evidence = LensEvidence(rhythm = recentRhythm(), readAloud = readAloud(attempts), skills = skills)
        return LensReportBuilder.build(languageProfile, evidence)
    }

    /** Rhythm of the newest recordings that have it, oldest first. */
    private suspend fun recentRhythm(): List<Measured<RhythmMetrics>> {
        val found = mutableListOf<Measured<RhythmMetrics>>()
        for (recording in recordingRepository.getAllRecordings().sortedByDescending { it.createdAt }.take(MAX_LOOKUPS)) {
            recordingRepository.getSpeechReport(recording.id)?.rhythm?.let { found += it }
            if (found.size == LensReportBuilder.MAX_RHYTHM_RECORDINGS) break
        }
        return found.reversed()
    }

    private suspend fun readAloud(attempts: List<ExerciseAttempt>): Map<String, List<ReadAloudResult>> =
        attempts.filter { ReadAloudExercises.isReadAloudId(it.exerciseId) }
            .sortedBy { it.completedAt }
            .mapNotNull { attempt ->
                val exercise = ReadAloudExercises.byId(attempt.exerciseId) ?: return@mapNotNull null
                val recordingId = attempt.sessionId?.let(PracticeSessions::recordingIdFor) ?: return@mapNotNull null
                val words = recordingRepository.getTranscriptWords(recordingId).map { it.word }
                ReadAloudCheck.check(exercise, words)?.let { exercise.id to it }
            }
            .groupBy({ it.first }, { it.second })

    private companion object {
        /** Recordings looked at for rhythm; older ones without it are not searched further. */
        const val MAX_LOOKUPS = 40
    }
}
