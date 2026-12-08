package com.assistant.data.speech

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.domain.speech.metrics.FillerLexicon
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SpeechSettingsRepositoryImpl @Inject constructor(
    private val dataStore: DataStore<Preferences>
) : SpeechSettingsRepository {

    private object PreferencesKeys {
        val UNAMBIGUOUS_FILLERS = stringSetPreferencesKey("unambiguous_fillers")
        val CONTEXT_DEPENDENT_FILLERS = stringSetPreferencesKey("context_dependent_fillers")
        val AUDIO_RETENTION_POLICY = stringPreferencesKey("audio_retention_policy")
        val PAUSE_THRESHOLD_MS = longPreferencesKey("pause_threshold_ms")
        val EXTENDED_SILENCE_THRESHOLD_MS = longPreferencesKey("extended_silence_threshold_ms")
        val LIVE_COACH_LEVEL = stringPreferencesKey("live_coach_level")
        val LIVE_COACH_VIBRATION = booleanPreferencesKey("live_coach_vibration")
    }

    override val fillerLexicon: Flow<FillerLexicon> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val unambiguous = preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS]
                ?: FillerLexicon.DEFAULT_UNAMBIGUOUS
            val contextDependent = preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS]
                ?: FillerLexicon.DEFAULT_CONTEXT_DEPENDENT
            FillerLexicon(unambiguous = unambiguous, contextDependent = contextDependent)
        }

    override suspend fun getFillerLexicon(): FillerLexicon {
        return fillerLexicon.first()
    }

    override suspend fun addUnambiguousFiller(word: String) {
        val clean = word.trim().lowercase()
        if (clean.isBlank()) return
        dataStore.edit { preferences ->
            val currentUnambiguous = preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS]
                ?: FillerLexicon.DEFAULT_UNAMBIGUOUS
            val currentContextDependent = preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS]
                ?: FillerLexicon.DEFAULT_CONTEXT_DEPENDENT

            preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS] = currentUnambiguous + clean
            preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS] = currentContextDependent - clean
        }
    }

    override suspend fun addContextDependentFiller(phrase: String) {
        val clean = phrase.trim().lowercase()
        if (clean.isBlank()) return
        dataStore.edit { preferences ->
            val currentUnambiguous = preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS]
                ?: FillerLexicon.DEFAULT_UNAMBIGUOUS
            val currentContextDependent = preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS]
                ?: FillerLexicon.DEFAULT_CONTEXT_DEPENDENT

            preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS] = currentContextDependent + clean
            preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS] = currentUnambiguous - clean
        }
    }

    override suspend fun removeFiller(phrase: String) {
        val clean = phrase.trim().lowercase()
        if (clean.isBlank()) return
        dataStore.edit { preferences ->
            val currentUnambiguous = preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS]
                ?: FillerLexicon.DEFAULT_UNAMBIGUOUS
            val currentContextDependent = preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS]
                ?: FillerLexicon.DEFAULT_CONTEXT_DEPENDENT

            preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS] = currentUnambiguous - clean
            preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS] = currentContextDependent - clean
        }
    }

    override suspend fun resetFillerLexicon() {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.UNAMBIGUOUS_FILLERS] = FillerLexicon.DEFAULT_UNAMBIGUOUS
            preferences[PreferencesKeys.CONTEXT_DEPENDENT_FILLERS] = FillerLexicon.DEFAULT_CONTEXT_DEPENDENT
        }
    }

    override val audioRetentionPolicy: Flow<AudioRetentionPolicy> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            val policyName = preferences[PreferencesKeys.AUDIO_RETENTION_POLICY]
            if (policyName != null) {
                try {
                    AudioRetentionPolicy.valueOf(policyName)
                } catch (_: IllegalArgumentException) {
                    AudioRetentionPolicy.KEEP_FOREVER
                }
            } else {
                AudioRetentionPolicy.KEEP_FOREVER
            }
        }

    override suspend fun getAudioRetentionPolicy(): AudioRetentionPolicy {
        return audioRetentionPolicy.first()
    }

    override suspend fun setAudioRetentionPolicy(policy: AudioRetentionPolicy) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.AUDIO_RETENTION_POLICY] = policy.name
        }
    }

    override val pauseThresholdMs: Flow<Long> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[PreferencesKeys.PAUSE_THRESHOLD_MS] ?: 250L
        }

    override suspend fun getPauseThresholdMs(): Long {
        return pauseThresholdMs.first()
    }

    override suspend fun setPauseThresholdMs(ms: Long) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.PAUSE_THRESHOLD_MS] = ms
        }
    }

    override val extendedSilenceThresholdMs: Flow<Long> = dataStore.data
        .catch { exception ->
            if (exception is IOException) {
                emit(emptyPreferences())
            } else {
                throw exception
            }
        }
        .map { preferences ->
            preferences[PreferencesKeys.EXTENDED_SILENCE_THRESHOLD_MS] ?: 2000L
        }

    override suspend fun getExtendedSilenceThresholdMs(): Long {
        return extendedSilenceThresholdMs.first()
    }

    override suspend fun setExtendedSilenceThresholdMs(ms: Long) {
        dataStore.edit { preferences ->
            preferences[PreferencesKeys.EXTENDED_SILENCE_THRESHOLD_MS] = ms
        }
    }

    private val safeData: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) emit(emptyPreferences()) else throw exception
    }

    override val liveCoachLevel: Flow<LiveCoachLevel> = safeData.map { preferences ->
        preferences[PreferencesKeys.LIVE_COACH_LEVEL]
            ?.let { stored -> LiveCoachLevel.entries.firstOrNull { it.name == stored } }
            ?: LiveCoachLevel.GENTLE
    }

    override suspend fun getLiveCoachLevel(): LiveCoachLevel = liveCoachLevel.first()

    override suspend fun setLiveCoachLevel(level: LiveCoachLevel) {
        dataStore.edit { it[PreferencesKeys.LIVE_COACH_LEVEL] = level.name }
    }

    override val liveCoachVibration: Flow<Boolean> = safeData.map { preferences ->
        preferences[PreferencesKeys.LIVE_COACH_VIBRATION] ?: false
    }

    override suspend fun getLiveCoachVibration(): Boolean = liveCoachVibration.first()

    override suspend fun setLiveCoachVibration(enabled: Boolean) {
        dataStore.edit { it[PreferencesKeys.LIVE_COACH_VIBRATION] = enabled }
    }
}
