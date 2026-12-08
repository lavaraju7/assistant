package com.assistant.domain.speech

import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.domain.speech.metrics.FillerLexicon
import kotlinx.coroutines.flow.Flow

/**
 * User retention policy for speech recording audio files (N4, F5.9).
 */
enum class AudioRetentionPolicy {
    /**
     * Keep recordings indefinitely until manually deleted.
     */
    KEEP_FOREVER,

    /**
     * Automatically delete audio recordings older than 30 days upon app launch.
     */
    THIRTY_DAYS,

    /**
     * Delete decrypted audio immediately upon analysis completion, keeping only metrics.
     */
    DELETE_AFTER_ANALYSIS
}

/**
 * Port for speech intelligence and audio recording user preferences.
 * Persisted in DataStore per ARCHITECTURE.md section 13.
 */
interface SpeechSettingsRepository {
    /**
     * Observable stream of the current filler word lexicon (F6.5).
     */
    val fillerLexicon: Flow<FillerLexicon>

    /**
     * Get snapshot of the current filler word lexicon.
     */
    suspend fun getFillerLexicon(): FillerLexicon

    /**
     * Add an unambiguous filler word (e.g. "um", "uh", "hmm").
     */
    suspend fun addUnambiguousFiller(word: String)

    /**
     * Add a context-dependent filler phrase (e.g. "like", "so", "actually").
     */
    suspend fun addContextDependentFiller(phrase: String)

    /**
     * Remove a filler word or phrase from both lists.
     */
    suspend fun removeFiller(phrase: String)

    /**
     * Reset filler lexicon to default built-in lexicon.
     */
    suspend fun resetFillerLexicon()

    /**
     * Observable stream of the audio retention policy.
     */
    val audioRetentionPolicy: Flow<AudioRetentionPolicy>

    /**
     * Get snapshot of current audio retention policy.
     */
    suspend fun getAudioRetentionPolicy(): AudioRetentionPolicy

    /**
     * Update audio retention policy.
     */
    suspend fun setAudioRetentionPolicy(policy: AudioRetentionPolicy)

    /**
     * Observable stream of the minimum silence duration in ms that constitutes a pause (default 250 ms).
     */
    val pauseThresholdMs: Flow<Long>

    suspend fun getPauseThresholdMs(): Long

    suspend fun setPauseThresholdMs(ms: Long)

    /**
     * Observable stream of the extended silence threshold in ms (default 2000 ms).
     */
    val extendedSilenceThresholdMs: Flow<Long>

    suspend fun getExtendedSilenceThresholdMs(): Long

    suspend fun setExtendedSilenceThresholdMs(ms: Long)

    /** How much the live coach may interrupt while recording (P2.3, LC5); gentle by default. */
    val liveCoachLevel: Flow<LiveCoachLevel>

    suspend fun getLiveCoachLevel(): LiveCoachLevel

    suspend fun setLiveCoachLevel(level: LiveCoachLevel)

    /** Whether a live nudge also vibrates (P2.3, decision 51); off by default. */
    val liveCoachVibration: Flow<Boolean>

    suspend fun getLiveCoachVibration(): Boolean

    suspend fun setLiveCoachVibration(enabled: Boolean)
}
