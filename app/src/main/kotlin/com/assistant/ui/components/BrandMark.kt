package com.assistant.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import com.assistant.R

/** Launchers show the middle 72 of an adaptive icon's 108 units. */
private const val ICON_BLEED = 108f / 72f

/**
 * The Vaagmi mark on its paper tile, drawn from the launcher icon's own layers so the two cannot differ.
 * The tile keeps the charcoal V readable in the dark theme. Decorative: the name is always beside it in text.
 */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).clip(MaterialTheme.shapes.large), contentAlignment = Alignment.Center) {
        val layer = Modifier.requiredSize(size * ICON_BLEED)
        Image(painterResource(R.drawable.ic_launcher_background), contentDescription = null, modifier = layer)
        Image(painterResource(R.drawable.ic_launcher_foreground), contentDescription = null, modifier = layer)
    }
}
