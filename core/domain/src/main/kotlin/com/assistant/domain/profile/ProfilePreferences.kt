package com.assistant.domain.profile

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.contentOrNull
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
    const val COMMUNICATION_PROFILE = "communicationProfile"
    const val ONBOARDING_STEP = "onboardingStep"
    const val THEME = "theme"
    const val SPEAKING_TARGETS = "speakingTargets"
    const val FOCUS_MODE = "focusMode"
    const val SEEN_MILESTONES = "seenMilestones"
    const val SUMMARY_WEEK = "summaryWeek"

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

    /** What the user said about their English (P3.1). Unknown or removed values are dropped on read. */
    fun communicationProfile(preferencesJson: String): CommunicationProfile {
        val obj = parse(preferencesJson)[COMMUNICATION_PROFILE] as? JsonObject ?: return CommunicationProfile()
        return CommunicationProfile(
            nativeLanguage = obj["nativeLanguage"]?.primitiveOrNull()?.contentOrNull,
            otherLanguages = obj.strings("otherLanguages"),
            englishExperience = obj["englishExperience"]?.primitiveOrNull()?.contentOrNull?.let { enumOrNull<EnglishExperience>(it) },
            englishUses = obj.strings("englishUses").mapNotNull { enumOrNull<EnglishUse>(it) }.toSet(),
            speakingGoals = obj.strings("speakingGoals").mapNotNull { enumOrNull<SpeakingGoal>(it) }.toSet()
        ).normalised()
    }

    fun withCommunicationProfile(preferencesJson: String, profile: CommunicationProfile): String {
        val p = profile.normalised()
        val fields = buildMap<String, JsonElement> {
            p.nativeLanguage?.let { put("nativeLanguage", JsonPrimitive(it)) }
            put("otherLanguages", JsonArray(p.otherLanguages.sorted().map(::JsonPrimitive)))
            p.englishExperience?.let { put("englishExperience", JsonPrimitive(it.name)) }
            put("englishUses", JsonArray(p.englishUses.map { it.name }.sorted().map(::JsonPrimitive)))
            put("speakingGoals", JsonArray(p.speakingGoals.map { it.name }.sorted().map(::JsonPrimitive)))
        }
        return write(parse(preferencesJson) + (COMMUNICATION_PROFILE to JsonObject(fields)))
    }

    /**
     * The onboarding step the user had reached (PLAN.md U1a), 1 when none was saved or the value is
     * not a positive number. The caller keeps it within the steps that exist.
     */
    /** The light or dark choice (PLAN.md U5b). Missing or unknown reads as [ThemeChoice.DEFAULT]. */
    fun themeChoice(preferencesJson: String): ThemeChoice {
        val name = parse(preferencesJson)[THEME]?.primitiveOrNull()?.contentOrNull
        return ThemeChoice.entries.firstOrNull { it.name == name } ?: ThemeChoice.DEFAULT
    }

    fun withThemeChoice(preferencesJson: String, choice: ThemeChoice): String =
        write(parse(preferencesJson) + (THEME to JsonPrimitive(choice.name)))

    /** The stored targets, or the defaults when none are stored or the stored ones are out of range. */
    fun speakingTargets(preferencesJson: String): SpeakingTargets {
        val obj = parse(preferencesJson)[SPEAKING_TARGETS] as? JsonObject ?: return SpeakingTargets.DEFAULT
        val targets = SpeakingTargets(
            paceMinWpm = obj["paceMin"]?.primitiveOrNull()?.doubleOrNull ?: return SpeakingTargets.DEFAULT,
            paceMaxWpm = obj["paceMax"]?.primitiveOrNull()?.doubleOrNull ?: return SpeakingTargets.DEFAULT,
            fillersMaxPer100Words = obj["fillersMax"]?.primitiveOrNull()?.doubleOrNull ?: return SpeakingTargets.DEFAULT
        )
        return if (targets.isValid) targets else SpeakingTargets.DEFAULT
    }

    /** Stores [targets]; the defaults are stored as no entry, so a later change of default reaches the user. */
    fun withSpeakingTargets(preferencesJson: String, targets: SpeakingTargets): String {
        val rest = parse(preferencesJson) - SPEAKING_TARGETS
        if (targets.isDefault || !targets.isValid) return write(rest)
        return write(
            rest + (SPEAKING_TARGETS to JsonObject(
                mapOf(
                    "paceMin" to JsonPrimitive(targets.paceMinWpm),
                    "paceMax" to JsonPrimitive(targets.paceMaxWpm),
                    "fillersMax" to JsonPrimitive(targets.fillersMaxPer100Words)
                )
            ))
        )
    }

    /** Recording focus mode (DESIGN-SPEC.md 6.3): hides the side panel and nudges. Off unless stored as true. */
    fun focusMode(preferencesJson: String): Boolean =
        parse(preferencesJson)[FOCUS_MODE]?.primitiveOrNull()?.booleanOrNull ?: false

    fun withFocusMode(preferencesJson: String, on: Boolean): String =
        write(parse(preferencesJson) + (FOCUS_MODE to JsonPrimitive(on)))

    /** Names of the milestones the user has been told about; each is shown once (PLAN.md X6). */
    fun seenMilestones(preferencesJson: String): Set<String> = JsonObject(parse(preferencesJson)).strings(SEEN_MILESTONES)

    fun withSeenMilestones(preferencesJson: String, names: Set<String>): String = write(
        parse(preferencesJson) +
            (SEEN_MILESTONES to JsonArray((seenMilestones(preferencesJson) + names).sorted().map(::JsonPrimitive)))
    )

    /** The week whose summary the user closed, or null. */
    fun summaryWeek(preferencesJson: String): String? = parse(preferencesJson)[SUMMARY_WEEK]?.primitiveOrNull()?.contentOrNull

    fun withSummaryWeek(preferencesJson: String, week: String): String =
        write(parse(preferencesJson) + (SUMMARY_WEEK to JsonPrimitive(week)))

    fun onboardingStep(preferencesJson: String): Int =
        (parse(preferencesJson)[ONBOARDING_STEP]?.primitiveOrNull()?.intOrNull ?: 1).coerceAtLeast(1)

    fun withOnboardingStep(preferencesJson: String, step: Int): String =
        write(parse(preferencesJson) + (ONBOARDING_STEP to JsonPrimitive(step.coerceAtLeast(1))))

    private fun JsonObject.strings(key: String): Set<String> =
        (this[key] as? JsonArray)?.mapNotNull { it.primitiveOrNull()?.contentOrNull }?.toSet() ?: emptySet()

    private inline fun <reified E : Enum<E>> enumOrNull(name: String): E? = enumValues<E>().firstOrNull { it.name == name }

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
