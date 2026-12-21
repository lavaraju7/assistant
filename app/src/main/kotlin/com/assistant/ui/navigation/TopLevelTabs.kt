package com.assistant.ui.navigation

/**
 * The four destinations and which one every screen belongs to (DESIGN-SPEC.md section 3,
 * decision 122): Home, Learn, Practice, Improve. Profile, Settings, Models, setup and onboarding
 * belong to none; they are reached from the profile control.
 */
object TopLevelTabs {

    /** The tab routes in navigation order. */
    val ROUTES: List<String> = listOf(
        Destinations.HOME,
        Destinations.KNOWLEDGE,
        Destinations.PRACTICE_HUB,
        Destinations.PROGRESS
    )

    private val HOME_SCREENS = setOf(Destinations.HOME, Destinations.PLAN)
    private val LEARN_SCREENS = setOf(Destinations.KNOWLEDGE, Destinations.PACKS)
    private val PRACTICE_SCREENS = setOf(
        Destinations.PRACTICE_HUB, Destinations.PRACTICE, Destinations.CHAT, Destinations.BASELINE,
        Destinations.STORIES, Destinations.STORY, Destinations.HISTORY, Destinations.RECORDINGS,
        Destinations.REPLAY, Destinations.ANALYTICS, Destinations.EVALUATION,
        // The drills list (spec 3.1); Home links to it but it belongs to Practice.
        Destinations.RECOMMENDATIONS
    )
    private val IMPROVE_SCREENS = setOf(
        Destinations.PROGRESS, Destinations.AREA_PROGRESS, Destinations.HOW_IT_GOING,
        Destinations.COMMUNICATION_PROFILE, Destinations.LENS, Destinations.LEARNING_PRIORITIES
    )

    private val tabOf: Map<String, String> = buildMap {
        HOME_SCREENS.forEach { put(baseOf(it), Destinations.HOME) }
        LEARN_SCREENS.forEach { put(baseOf(it), Destinations.KNOWLEDGE) }
        PRACTICE_SCREENS.forEach { put(baseOf(it), Destinations.PRACTICE_HUB) }
        IMPROVE_SCREENS.forEach { put(baseOf(it), Destinations.PROGRESS) }
    }

    /**
     * The tab [route] belongs to, or null for a screen outside the four destinations. [route] may be
     * a route pattern ("story/{storyId}") or a filled route ("story/abc", "practice?exerciseId=x").
     */
    fun tabFor(route: String?): String? = route?.let { tabOf[baseOf(it)] }

    /** True when [route] is one of the four tab roots. */
    fun isTabRoot(route: String?): Boolean = route in ROUTES

    /** The part of a route before its arguments: "story/{storyId}" and "story/abc" are both "story". */
    private fun baseOf(route: String): String = route.substringBefore('?').substringBefore('/')
}
