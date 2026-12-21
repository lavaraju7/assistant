package com.assistant.domain.profile

/**
 * How the app picks its colours: always light, always dark, or follow the device.
 *
 * The warm light theme is the approved design (DESIGN-SPEC.md 2.1), so it is what a person sees until
 * they choose otherwise. [DEFAULT] is the one place that says so.
 */
enum class ThemeChoice {
    SYSTEM, LIGHT, DARK;

    companion object {
        val DEFAULT: ThemeChoice = LIGHT
    }
}
