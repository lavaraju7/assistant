package com.assistant.domain.interview

import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/** Reads and writes an interview's saved state (PRAGMA_FINDINGS S2); lenient so older saves load. */
object InterviewStateCodec {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun encode(state: InterviewState): String = json.encodeToString(InterviewState.serializer(), state)

    /** Null when there is no saved state or it cannot be read. */
    fun decode(stateJson: String?): InterviewState? {
        if (stateJson.isNullOrBlank()) return null
        return try {
            json.decodeFromString(InterviewState.serializer(), stateJson)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
