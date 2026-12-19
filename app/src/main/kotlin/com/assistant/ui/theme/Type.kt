package com.assistant.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.assistant.R

/**
 * Headings in Plus Jakarta Sans, bundled (two static weights, Latin subset, about 48 KB, SIL OFL 1.1
 * in res/raw). Downloadable fonts are not used: they need the network and Play Services (hard rule 1).
 * Body text uses the system sans so it follows the user's font settings (DESIGN-SPEC.md 2.3).
 */
val HeadingFont = FontFamily(
    Font(R.font.plus_jakarta_sans_semibold, FontWeight.SemiBold),
    Font(R.font.plus_jakarta_sans_bold, FontWeight.Bold),
)

private val BodyFont = FontFamily.Default

private fun heading(size: Int, line: Int, letterSpacing: Double = 0.0) = TextStyle(
    fontFamily = HeadingFont,
    fontWeight = FontWeight.Bold,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = letterSpacing.em,
)

private fun body(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, letterSpacing: Double = 0.0) = TextStyle(
    fontFamily = BodyFont,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = letterSpacing.em,
)

/** The type scale of DESIGN-SPEC.md 2.3, mapped onto the Material slots. */
val VaagmiTypography = Typography(
    displayLarge = heading(40, 48, -0.02),
    displayMedium = heading(36, 44, -0.02),
    displaySmall = heading(34, 42, -0.02),
    // display: the screen title on medium and expanded windows.
    headlineLarge = heading(32, 40, -0.02),
    // displayCompact: the screen title on phones.
    headlineMedium = heading(26, 34, -0.01),
    // takeaway: the one-thing-to-take-away sentence and Home's recommendation title.
    headlineSmall = heading(24, 32),
    // cardTitle.
    titleLarge = heading(20, 28),
    // sectionTitle.
    titleMedium = heading(18, 26),
    // itemTitle.
    titleSmall = body(16, 24, FontWeight.SemiBold),
    bodyLarge = body(15, 22),
    bodyMedium = body(14, 20),
    // caption: axis labels and footnotes; never below 13 sp.
    bodySmall = body(13, 18),
    // label: buttons, chips, metadata.
    labelLarge = body(14, 20, FontWeight.SemiBold),
    labelMedium = body(13, 18, FontWeight.SemiBold),
    // overline: written in capitals by the caller ("YOUR NEXT STEP"), at most three words.
    labelSmall = body(12, 16, FontWeight.SemiBold, 0.08),
)

/** Large measured numbers, with tabular figures so they do not jump between attempts. */
val MetricTextStyle = heading(28, 34).copy(fontFeatureSettings = "tnum")
