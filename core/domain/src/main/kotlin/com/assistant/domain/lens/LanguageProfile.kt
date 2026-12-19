package com.assistant.domain.lens

import kotlinx.serialization.Serializable

/** How the app looks at one tendency (PLAN.md P3.3, NL1 and NL3; SPEC.md CC9). */
@Serializable
enum class TendencyCheck {
    /** Measured: vowel-duration rhythm from the speech-timing model. */
    RHYTHM,

    /** Measured: which target words of a fixed sentence the speech recogniser heard as written. */
    READ_ALOUD,

    /** AI opinion: a hint attached to weak AI-judged language skills; no extra model call. */
    AI_LANGUAGE,

    /** Not checked by the app: explained, with something to practise. */
    EXPLAINED_ONLY
}

/**
 * One well-documented way a first language can shape spoken English (SPEC.md CC8).
 * Text is written for the user: it says what may make some words harder to understand, never
 * that anything is wrong. [sources] are citations the owner checked before release.
 */
@Serializable
data class LanguageTendency(
    val id: String,
    val title: String,
    val description: String,
    val whyItMatters: String,
    val check: TendencyCheck,
    val drill: String,
    /** Required for [TendencyCheck.READ_ALOUD]: a [ReadAloudExercises] id. */
    val readAloudId: String? = null,
    /** Required for [TendencyCheck.AI_LANGUAGE]: the communication skill ids it may relate to. */
    val relatedDimensions: List<String> = emptyList(),
    val sources: List<String>
)

/**
 * The curated, versioned profile for one native language (PLAN.md P3.3, NL2). Shipped as a
 * validated asset; never imported by the user, and never sent to a model (NL3).
 */
@Serializable
data class LanguageProfile(
    val id: String,
    val languageCode: String,
    val version: String,
    /** A short, honest note on what the evidence covers. */
    val about: String,
    val tendencies: List<LanguageTendency>
) {
    /**
     * The skill keys this profile's AI-judged tendencies relate to. An AI weakness in one of them
     * may carry the "possible native-language influence" tag (SPEC.md CC8e, CC11).
     */
    fun aiDimensionKeys(): Set<String> =
        tendencies.filter { it.check == TendencyCheck.AI_LANGUAGE }.flatMap { it.relatedDimensions }.toSet()
}

/** Source of the shipped language profiles (ARCHITECTURE.md section 3 style port). */
interface LanguageProfileRepository {
    /** The profile for [languageCode], or null when none ships or it failed validation. */
    suspend fun profileFor(languageCode: String): LanguageProfile?
}
