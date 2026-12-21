package com.assistant.ui.navigation

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TopLevelTabsTest {

    @Test
    fun theTabsAreHomeLearnPracticeImproveInThatOrder() = assertEquals(
        listOf(Destinations.HOME, Destinations.KNOWLEDGE, Destinations.PRACTICE_HUB, Destinations.PROGRESS),
        TopLevelTabs.ROUTES
    )

    @Test
    fun feedbackRecordingAndConversationBelongToPractice() {
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor(Destinations.EVALUATION))
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor(Destinations.PRACTICE))
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor(Destinations.CHAT))
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor(Destinations.BASELINE))
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor(Destinations.RECOMMENDATIONS))
    }

    @Test
    fun filledRoutesMapLikeTheirPatterns() {
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor("story/abc"))
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor("practice?exerciseId=slow-turn"))
        assertEquals(Destinations.PRACTICE_HUB, TopLevelTabs.tabFor("replay/42"))
        assertEquals(Destinations.PROGRESS, TopLevelTabs.tabFor("area_progress/DELIVERY"))
    }

    @Test
    fun progressInsightsBelongToImprove() {
        assertEquals(Destinations.PROGRESS, TopLevelTabs.tabFor(Destinations.HOW_IT_GOING))
        assertEquals(Destinations.PROGRESS, TopLevelTabs.tabFor(Destinations.LENS))
        assertEquals(Destinations.PROGRESS, TopLevelTabs.tabFor(Destinations.COMMUNICATION_PROFILE))
    }

    @Test
    fun theLibraryAndPacksBelongToLearn() {
        assertEquals(Destinations.KNOWLEDGE, TopLevelTabs.tabFor(Destinations.KNOWLEDGE))
        assertEquals(Destinations.KNOWLEDGE, TopLevelTabs.tabFor(Destinations.PACKS))
    }

    @Test
    fun thePlanBelongsToHome() = assertEquals(Destinations.HOME, TopLevelTabs.tabFor(Destinations.PLAN))

    @Test
    fun profileSettingsAndSetupBelongToNoTab() {
        assertNull(TopLevelTabs.tabFor(Destinations.PROFILE))
        assertNull(TopLevelTabs.tabFor(Destinations.SETTINGS))
        assertNull(TopLevelTabs.tabFor(Destinations.MODELS))
        assertNull(TopLevelTabs.tabFor(Destinations.SETUP))
        assertNull(TopLevelTabs.tabFor(Destinations.ONBOARDING))
        assertNull(TopLevelTabs.tabFor(null))
    }

    @Test
    fun onlyTheFourRootsAreTabRoots() {
        assertTrue(TopLevelTabs.isTabRoot(Destinations.KNOWLEDGE))
        assertFalse(TopLevelTabs.isTabRoot(Destinations.EVALUATION))
    }
}
