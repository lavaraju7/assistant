package com.assistant.domain.lens

import com.assistant.domain.profile.SpokenLanguages
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

sealed interface LanguageProfileValidation {
    data class Valid(val profile: LanguageProfile) : LanguageProfileValidation
    data class Invalid(val errors: List<String>) : LanguageProfileValidation
}

/**
 * Checks a language profile before the app uses it (PLAN.md P3.3, NL2; SPEC.md CC8):
 * closed schema, a listed language that is marked as having a profile, a semver version, unique
 * tendency ids, length caps, at least one source per tendency, no links, a known read-aloud
 * exercise for read-aloud tendencies, related skills for AI tendencies, and the wording rule:
 * nothing the user reads calls a pattern wrong, an error, a mistake, a defect or an accent.
 */
object LanguageProfileValidator {
    const val MAX_TENDENCIES = 12
    const val MAX_TITLE = 60
    const val MAX_TEXT = 420
    const val MAX_SOURCE = 300

    private val json = Json { ignoreUnknownKeys = false; isLenient = false }
    private val idRegex = Regex("^[a-z0-9_]+$")
    private val semverRegex = Regex("^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$")
    private val linkRegex = Regex("(?i)(https?://|www\\.)")
    private val forbiddenWording = Regex("(?i)\\b(wrong\\w*|accent\\w*|defect\\w*|incorrect\\w*|errors?|mistakes?|mispronounc\\w*)\\b")

    fun parseAndValidate(text: String): LanguageProfileValidation {
        val profile = try {
            json.decodeFromString(LanguageProfile.serializer(), text)
        } catch (e: SerializationException) {
            return LanguageProfileValidation.Invalid(listOf("json: ${e.message}"))
        } catch (e: IllegalArgumentException) {
            return LanguageProfileValidation.Invalid(listOf("json: ${e.message}"))
        }
        return validate(profile)
    }

    fun validate(profile: LanguageProfile): LanguageProfileValidation {
        val errors = mutableListOf<String>()
        if (!idRegex.matches(profile.id)) errors += "id: lower case letters, digits and underscores only"
        if (SpokenLanguages.byCode(profile.languageCode)?.hasProfile != true) {
            errors += "languageCode: ${profile.languageCode} is not a listed language with a profile"
        }
        if (!semverRegex.matches(profile.version)) errors += "version: must be MAJOR.MINOR.PATCH"
        checkText("about", profile.about, MAX_TEXT, errors)
        if (profile.tendencies.isEmpty()) errors += "tendencies: at least one is needed"
        if (profile.tendencies.size > MAX_TENDENCIES) errors += "tendencies: at most $MAX_TENDENCIES"
        val duplicate = profile.tendencies.groupBy { it.id }.filterValues { it.size > 1 }.keys
        if (duplicate.isNotEmpty()) errors += "tendencies: duplicate ids $duplicate"

        profile.tendencies.forEach { t ->
            val at = "tendency ${t.id}"
            if (!idRegex.matches(t.id)) errors += "$at: bad id"
            checkText("$at title", t.title, MAX_TITLE, errors)
            checkText("$at description", t.description, MAX_TEXT, errors)
            checkText("$at whyItMatters", t.whyItMatters, MAX_TEXT, errors)
            checkText("$at drill", t.drill, MAX_TEXT, errors)
            if (t.sources.isEmpty()) errors += "$at: needs at least one checked source"
            t.sources.forEach { source ->
                if (source.isBlank() || source.length > MAX_SOURCE) errors += "$at: source must be 1 to $MAX_SOURCE characters"
                if (linkRegex.containsMatchIn(source)) errors += "$at: sources are citations, not links"
            }
            when (t.check) {
                TendencyCheck.READ_ALOUD ->
                    if (ReadAloudExercises.byId(t.readAloudId) == null) errors += "$at: unknown read-aloud exercise ${t.readAloudId}"
                TendencyCheck.AI_LANGUAGE ->
                    if (t.relatedDimensions.isEmpty()) errors += "$at: AI tendencies name the skills they relate to"
                TendencyCheck.RHYTHM, TendencyCheck.EXPLAINED_ONLY -> Unit
            }
            if (t.check != TendencyCheck.READ_ALOUD && t.readAloudId != null) errors += "$at: readAloudId only for read-aloud checks"
        }
        return if (errors.isEmpty()) LanguageProfileValidation.Valid(profile) else LanguageProfileValidation.Invalid(errors)
    }

    private fun checkText(field: String, value: String, max: Int, errors: MutableList<String>) {
        if (value.isBlank() || value.length > max) errors += "$field: must be 1 to $max characters"
        if (linkRegex.containsMatchIn(value)) errors += "$field: no links"
        if (forbiddenWording.containsMatchIn(value)) errors += "$field: wording rule (no \"wrong\", no \"accent\")"
    }
}
