package com.assistant.domain.profile

/** A language the user can name as their own (SPEC.md CC5). [hasProfile] is true once a curated language profile exists for it (P3.3). */
data class SpokenLanguage(val code: String, val name: String, val hasProfile: Boolean = false)

/**
 * The languages offered at onboarding. The list is data, not logic: adding a language is one line
 * here. [OTHER] means "not listed" and, like not answering, switches the native-language lens off.
 */
object SpokenLanguages {
    const val OTHER = "other"

    val ALL: List<SpokenLanguage> = listOf(
        SpokenLanguage("te", "Telugu", hasProfile = true),
        SpokenLanguage("hi", "Hindi", hasProfile = true),
        SpokenLanguage("ta", "Tamil", hasProfile = true),
        SpokenLanguage("kn", "Kannada"),
        SpokenLanguage("ml", "Malayalam"),
        SpokenLanguage("mr", "Marathi"),
        SpokenLanguage("bn", "Bengali"),
        SpokenLanguage("gu", "Gujarati"),
        SpokenLanguage("pa", "Punjabi"),
        SpokenLanguage("ur", "Urdu"),
        SpokenLanguage("or", "Odia"),
        SpokenLanguage("as", "Assamese"),
        SpokenLanguage("ne", "Nepali"),
        SpokenLanguage("en", "English"),
        SpokenLanguage("es", "Spanish"),
        SpokenLanguage("fr", "French"),
        SpokenLanguage("ar", "Arabic"),
        SpokenLanguage("zh", "Chinese"),
        SpokenLanguage("pt", "Portuguese"),
        SpokenLanguage("ru", "Russian")
    )

    fun byCode(code: String?): SpokenLanguage? = ALL.firstOrNull { it.code == code }
}

enum class EnglishExperience { LESS_THAN_TWO_YEARS, TWO_TO_FIVE_YEARS, FIVE_TO_TEN_YEARS, OVER_TEN_YEARS }

enum class EnglishUse { WORK, STUDY, HOME_AND_FRIENDS, ONLINE, TRAVEL }

/** What the user wants to speak better for. A choice the user makes; never inferred. */
enum class SpeakingGoal { MEETINGS_AND_WORK, PRESENTING, EVERYDAY_CONVERSATION, TELLING_STORIES, BEING_UNDERSTOOD, SOUNDING_NATURAL }

/**
 * What the user tells the app about their English (P3.1, SPEC.md CC5). Every field is the user's
 * own answer. The app never infers the native language, origin or background from the voice, the
 * name or the text (CC4, Hard Rule 7).
 *
 * @property nativeLanguage a [SpokenLanguage.code], [SpokenLanguages.OTHER], or null when not answered.
 */
data class CommunicationProfile(
    val nativeLanguage: String? = null,
    val otherLanguages: Set<String> = emptySet(),
    val englishExperience: EnglishExperience? = null,
    val englishUses: Set<EnglishUse> = emptySet(),
    val speakingGoals: Set<SpeakingGoal> = emptySet()
) {
    /** True once the native-language question has been answered, including "not listed". */
    val nativeLanguageAnswered: Boolean get() = nativeLanguage != null

    /** The native language when it is one the app lists; null for "not listed" or not answered. */
    val knownNativeLanguage: SpokenLanguage? get() = SpokenLanguages.byCode(nativeLanguage)

    /** True when a curated language profile will exist for the native language (the lens, P3.3). */
    val lensAvailable: Boolean get() = knownNativeLanguage?.hasProfile == true

    /** Other languages exclude the native one and anything unlisted, so stored data cannot contradict itself. */
    fun normalised(): CommunicationProfile {
        val native = nativeLanguage?.takeIf { it == SpokenLanguages.OTHER || SpokenLanguages.byCode(it) != null }
        return copy(
            nativeLanguage = native,
            otherLanguages = otherLanguages.filter { SpokenLanguages.byCode(it) != null && it != native }.toSet()
        )
    }

    fun withNativeLanguage(code: String?): CommunicationProfile = copy(nativeLanguage = code).normalised()

    fun withOtherLanguage(code: String, selected: Boolean): CommunicationProfile =
        copy(otherLanguages = if (selected) otherLanguages + code else otherLanguages - code).normalised()

    fun withEnglishUse(use: EnglishUse, selected: Boolean): CommunicationProfile =
        copy(englishUses = if (selected) englishUses + use else englishUses - use)

    fun withSpeakingGoal(goal: SpeakingGoal, selected: Boolean): CommunicationProfile =
        copy(speakingGoals = if (selected) speakingGoals + goal else speakingGoals - goal)
}
