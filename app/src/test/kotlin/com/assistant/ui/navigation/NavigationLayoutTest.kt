package com.assistant.ui.navigation

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NavigationLayoutTest {
    @Test
    fun aPhoneInPortraitUsesTheBottomBar() = assertFalse(NavigationLayout.useRail(360))

    @Test
    fun aLargePhoneInPortraitStillUsesTheBottomBar() = assertFalse(NavigationLayout.useRail(412))

    @Test
    fun aPhoneInLandscapeUsesTheRail() = assertTrue(NavigationLayout.useRail(800))

    @Test
    fun aTabletUsesTheRailInBothOrientations() {
        assertTrue(NavigationLayout.useRail(800))
        assertTrue(NavigationLayout.useRail(1280))
    }

    @Test
    fun theBoundaryIsMaterialsMediumWidth() {
        assertFalse(NavigationLayout.useRail(599))
        assertTrue(NavigationLayout.useRail(600))
    }
}
