package com.assistant.data.interview

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import com.assistant.domain.interview.InterviewPreferencesRepository
import com.assistant.domain.interview.InterviewerStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

class InterviewPreferencesRepositoryImpl(
    private val dataStore: DataStore<Preferences>
) : InterviewPreferencesRepository {

    private val safeData: Flow<Preferences> = dataStore.data.catch { exception ->
        if (exception is IOException) emit(emptyPreferences()) else throw exception
    }

    private fun styleKey(sessionMode: String) =
        stringPreferencesKey("$STYLE_KEY_PREFIX${sessionMode.trim().lowercase()}")

    override suspend fun styleFor(sessionMode: String): InterviewerStyle? {
        val stored = safeData.first()[styleKey(sessionMode)] ?: return null
        return InterviewerStyle.entries.firstOrNull { it.name == stored }
    }

    override suspend fun setStyle(sessionMode: String, style: InterviewerStyle?) {
        dataStore.edit { preferences ->
            if (style == null) {
                preferences.remove(styleKey(sessionMode))
            } else {
                preferences[styleKey(sessionMode)] = style.name
            }
        }
    }

    override suspend fun liveCoachInInterviews(): Boolean =
        safeData.first()[LIVE_COACH_KEY] ?: false

    override suspend fun setLiveCoachInInterviews(enabled: Boolean) {
        dataStore.edit { it[LIVE_COACH_KEY] = enabled }
    }

    override suspend fun reset() {
        dataStore.edit { it.clear() }
    }

    private companion object {
        const val STYLE_KEY_PREFIX = "style_"
        val LIVE_COACH_KEY = booleanPreferencesKey("live_coach_in_interviews")
    }
}
