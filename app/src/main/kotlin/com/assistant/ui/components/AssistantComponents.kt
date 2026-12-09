package com.assistant.ui.components

import com.assistant.R
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/** A small rounded tag, e.g. a category, difficulty, or duration label on a card. */
@Composable
fun PillChip(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceVariant,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Box(
        modifier = modifier
            .background(containerColor, RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = contentColor,
        )
    }
}

/** A tinted icon container used in place of a bare icon, so each activity/category reads as its own color. */
@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.primary,
    containerColor: Color = tint.copy(alpha = 0.16f),
    size: androidx.compose.ui.unit.Dp = 44.dp,
    shape: Shape = CircleShape,
) {
    Box(
        modifier = modifier
            .size(size)
            .background(containerColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(size / 2),
        )
    }
}

/** Widest a screen's content grows; past this, lines get too long to read on tablets and landscape. */
val ReadableContentMaxWidth = 840.dp

/** Caps a screen's content at [ReadableContentMaxWidth] and centres it. Headers stay full width. */
fun Modifier.readableContentWidth(): Modifier = this
    .fillMaxWidth()
    .wrapContentWidth(Alignment.CenterHorizontally)
    .widthIn(max = ReadableContentMaxWidth)

/**
 * True when the window is short, as on a phone in landscape (under 480 dp, Material's compact
 * height). Navigation moves to a side rail and headers tighten so content keeps its room.
 */
@Composable
fun isCompactHeight(): Boolean = LocalConfiguration.current.screenHeightDp < 480

/**
 * The header gradient fixed behind the status bar, for screens whose header scrolls away (Home).
 * Without it, light content slides under the white status-bar icons in light theme.
 */
@Composable
fun StatusBarScrim(modifier: Modifier = Modifier, brush: Brush = com.assistant.ui.theme.AssistantGradients.brand) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsTopHeight(WindowInsets.statusBars)
            .background(brush)
    )
}

/** A gradient-filled hero surface for the top of a screen, replacing a plain TopAppBar. */
@Composable
fun GradientHeroHeader(
    modifier: Modifier = Modifier,
    brush: Brush,
    shape: Shape = RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp),
    content: @Composable () -> Unit,
) {
    // The app draws edge to edge (targetSdk 35), so the gradient runs behind the status bar
    // while the header's content starts below it.
    Box(
        modifier = modifier
            .background(brush, shape)
            .windowInsetsPadding(WindowInsets.statusBars)
            .padding(horizontal = 20.dp, vertical = if (isCompactHeight()) 4.dp else 16.dp),
    ) {
        content()
    }
}

/**
 * The standard gradient header for a sub-screen with a back button: title, optional subtitle,
 * and trailing actions. Replaces a plain [androidx.compose.material3.TopAppBar] so every screen
 * shares the same hero-header language as Home, instead of each screen inventing its own chrome.
 */
@Composable
fun GradientTopBar(
    title: String,
    modifier: Modifier = Modifier,
    brush: Brush = com.assistant.ui.theme.AssistantGradients.brand,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    GradientHeroHeader(brush = brush, modifier = modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            onBack?.let {
                IconButton(onClick = it) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.components_back), tint = Color.White)
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
            androidx.compose.foundation.layout.Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.8f),
                    )
                }
            }
            actions()
        }
    }
}
