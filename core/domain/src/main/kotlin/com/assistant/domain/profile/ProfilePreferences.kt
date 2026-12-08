package com.assistant.domain.profile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * Typed access to [UserProfile.preferencesJson], the one place its keys and defaults live
 * (PRAGMA_FINDINGS F19). Every reader treats malformed JSON the same way (as empty), and every
 * setter keeps the keys it does not own. Combine with [UserProfileRepository.updateProfile] so a
 * change is one atomic read-modify-write.
 */
object ProfilePreferences {

    const val TEMPERATURE = "temperature"
    const val CONTEXT_LENGTH = "contextLength"
    const val RECORDING_CONSENT = "recordingConsent"

    const val DEFAULT_TEMPERATURE = 0.7f
    const val DEFAULT_CONTEXT_LENGTH = 4096

    data class GenerationSettings(
        val temperature: Float = DEFAULT_TEMPERATURE,
        val contextLength: Int = DEFAULT_CONTEXT_LENGTH
    )

    fun generationSettings(preferencesJson: String): GenerationSettings {
        val prefs = parse(preferencesJson)
        return GenerationSettings(
            temperature = prefs[TEMPERATURE]?.primitiveOrNull()?.doubleOrNull?.toFloat() ?: DEFAULT_TEMPERATURE,
            contextLength = prefs[CONTEXT_LENGTH]?.primitiveOrNull()?.intOrNull ?: DEFAULT_CONTEXT_LENGTH
        )
    }

    fun withGenerationSettings(preferencesJson: String, settings: GenerationSettings): String =
        write(
            parse(preferencesJson) + mapOf(
                TEMPERATURE to JsonPrimitive(settings.temperature.toDouble()),
                CONTEXT_LENGTH to JsonPrimitive(settings.contextLength)
            )
        )

    fun hasRecordingConsent(preferencesJson: String): Boolean =
        parse(preferencesJson)[RECORDING_CONSENT]?.primitiveOrNull()?.booleanOrNull ?: false

    fun withRecordingConsent(preferencesJson: String, granted: Boolean): String =
        write(parse(preferencesJson) + (RECORDING_CONSENT to JsonPrimitive(granted)))

    private fun parse(preferencesJson: String): Map<String, JsonElement> = try {
        Json.parseToJsonElement(preferencesJson) as? JsonObject ?: emptyMap()
    } catch (e: IllegalArgumentException) {
        emptyMap() // malformed JSON reads as no preferences (SerializationException is an IllegalArgumentException)
    }

    private fun write(prefs: Map<String, JsonElement>): String = JsonObject(prefs).toString()

    private fun JsonElement.primitiveOrNull(): JsonPrimitive? = try {
        jsonPrimitive
    } catch (e: IllegalArgumentException) {
        null
    }
}
