package com.assistant.ui.navigation

/**
 * Where the top-level navigation sits (PLAN.md U4d). It follows the window's width, not its
 * height: a phone in landscape and a tablet both have room beside the content, while a phone in
 * portrait has none. Material's medium width class starts at 600 dp.
 */
object NavigationLayout {
    const val RAIL_MIN_WIDTH_DP = 600

    fun useRail(widthDp: Int): Boolean = widthDp >= RAIL_MIN_WIDTH_DP
}
