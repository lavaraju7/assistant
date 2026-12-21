package com.assistant.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.speech.metrics.MetricConfidence
import com.assistant.ui.UiText
import com.assistant.ui.asString
import com.assistant.ui.theme.AssistantTheme
import com.assistant.ui.theme.MetricTextStyle
import com.assistant.ui.theme.VaagmiTokens
import kotlinx.coroutines.delay

/** Light, dark and 200% font scale, for every design-system component (DESIGN-SPEC.md section 4). */
@Preview(name = "Light", widthDp = 400)
@Preview(name = "Dark", widthDp = 400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Preview(name = "Font 200%", widthDp = 400, fontScale = 2f)
annotation class VaagmiPreviews

/** The tints a card can have. Plain cards carry a border; tinted ones do not. */
enum class CardTint { PLAIN, CORAL, TEAL, CHARCOAL }

/** A flat card: 20 dp corners, a 1 dp border when plain, no elevation. */
@Composable
fun VCard(
    modifier: Modifier = Modifier,
    tint: CardTint = CardTint.PLAIN,
    compact: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val (container, onContainer) = when (tint) {
        CardTint.PLAIN -> scheme.surface to scheme.onSurface
        CardTint.CORAL -> scheme.primaryContainer to scheme.onPrimaryContainer
        CardTint.TEAL -> scheme.secondaryContainer to scheme.onSecondaryContainer
        CardTint.CHARCOAL -> scheme.inverseSurface to scheme.inverseOnSurface
    }
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.medium,
        color = container,
        contentColor = onContainer,
        border = if (tint == CardTint.PLAIN) BorderStroke(VaagmiTokens.BorderWidth, scheme.outlineVariant) else null
    ) {
        Column(
            modifier = Modifier.padding(VaagmiTokens.cardPadding(compact)),
            verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3),
            content = content
        )
    }
}

/** Test tag on every [PrimaryButton], so a test can count them (spec 6.1: one primary per screen). */
const val PRIMARY_BUTTON_TAG = "primary_button"

/** The one filled coral action of a screen. While [busy] it shows a spinner and keeps its width. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    busy: Boolean = false
) {
    Button(
        onClick = onClick,
        enabled = enabled && !busy,
        modifier = modifier.heightIn(min = VaagmiTokens.ButtonHeight).testTag(PRIMARY_BUTTON_TAG),
        shape = RoundedCornerShape(VaagmiTokens.ControlRadius),
        colors = ButtonDefaults.buttonColors(
            disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            disabledContentColor = VaagmiTokens.colors.disabledText
        )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2),
                modifier = if (busy) Modifier.clearAndSetSemantics { } else Modifier
            ) {
                // While busy the label stays laid out (the button keeps its width) but is not drawn.
                val hidden = Modifier.alpha(if (busy) 0f else 1f)
                if (icon != null) Icon(icon, contentDescription = null, modifier = hidden.size(VaagmiTokens.IconInline))
                Text(text, style = MaterialTheme.typography.labelLarge, modifier = hidden)
            }
            if (busy) CircularProgressIndicator(modifier = Modifier.size(VaagmiTokens.IconInline), strokeWidth = VaagmiTokens.FocusBorderWidth)
        }
    }
}

/** An outlined action on the card background, with an ink label. */
@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true
) {
    OutlinedButton(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.heightIn(min = VaagmiTokens.ButtonHeight),
        shape = RoundedCornerShape(VaagmiTokens.ControlRadius),
        border = BorderStroke(VaagmiTokens.BorderWidth, VaagmiTokens.colors.buttonOutline),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface,
            disabledContentColor = VaagmiTokens.colors.disabledText
        )
    ) {
        if (icon != null) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(VaagmiTokens.IconInline))
            Spacer(Modifier.width(VaagmiTokens.Space2))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

/** A section heading with an optional quiet note on the right. */
@Composable
fun SectionHeader(title: String, modifier: Modifier = Modifier, trailing: String? = null) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).semantics { heading() })
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A short overline, written in capitals: "YOUR NEXT STEP", "MEASURED". */
@Composable
fun Overline(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    Text(text.uppercase(), style = MaterialTheme.typography.labelSmall, color = color, modifier = modifier)
}

/** The pill above every value: measured from the audio, AI opinion, or not enough yet (hard rule 5). */
@Composable
fun EvidenceLabel(evidence: Evidence, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    when (evidence) {
        is Evidence.Measured -> Pill(
            text = stringResource(
                when (evidence.confidence) {
                    MetricConfidence.HIGH -> R.string.ds_evidence_measured_high
                    MetricConfidence.MEDIUM -> R.string.ds_evidence_measured_medium
                    MetricConfidence.LOW -> R.string.ds_evidence_measured_low
                }
            ),
            container = scheme.secondaryContainer,
            content = scheme.onSecondaryContainer,
            modifier = modifier
        )
        is Evidence.AiOpinion -> Pill(
            text = stringResource(if (evidence.partial) R.string.ds_evidence_ai_partial else R.string.ds_evidence_ai),
            container = Color.Transparent,
            content = scheme.onPrimaryContainer,
            border = scheme.primary,
            modifier = modifier
        )
        is Evidence.NotEnough -> Pill(evidence.reason.asString(), scheme.surfaceContainer, scheme.onSurfaceVariant, modifier = modifier)
    }
}

/**
 * A short "Measured" or "AI opinion" label for a value whose measurement confidence is not at hand
 * (a plan item, a summary row). Same look as [EvidenceLabel], so the two sources never look alike.
 */
@Composable
fun SourceLabel(measured: Boolean, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    if (measured) {
        Pill(stringResource(R.string.wp_kind_measured), scheme.secondaryContainer, scheme.onSecondaryContainer, modifier)
    } else {
        Pill(stringResource(R.string.wp_kind_ai), Color.Transparent, scheme.onPrimaryContainer, modifier, border = scheme.primary)
    }
}

@Composable
private fun Pill(text: String, container: Color, content: Color, modifier: Modifier = Modifier, border: Color? = null) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = content,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(CircleShape)
            .background(container)
            .then(if (border != null) Modifier.border(VaagmiTokens.BorderWidth, border, CircleShape) else Modifier)
            .padding(horizontal = 10.dp, vertical = VaagmiTokens.Space1)
    )
}

/** How a value moved since last time: an arrow and words, never colour alone. */
@Composable
fun ChangeIndicator(change: Change, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (icon, color, text) = when (change) {
        is Change.Better -> Triple(arrow(change.up), scheme.onSecondaryContainer, change.text.asString())
        is Change.Worse -> Triple(arrow(change.up), scheme.onSurfaceVariant, change.text.asString())
        is Change.Moved -> Triple(arrow(change.up), scheme.onSurfaceVariant, change.text.asString())
        is Change.Same -> Triple(Icons.Outlined.Remove, scheme.onSurfaceVariant, change.text.asString())
        is Change.NotComparable -> Triple(Icons.Outlined.Info, scheme.onSurfaceVariant, stringResource(R.string.ds_change_not_comparable, change.reason.asString()))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space1)) {
        // The arrow's direction is the number's direction; the words say whether that is better.
        if (change !is Change.NotComparable) Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(VaagmiTokens.IconSmall))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color)
    }
}

private fun arrow(up: Boolean) = if (up) Icons.Outlined.ArrowUpward else Icons.Outlined.ArrowDownward

/** The tag that says why an exercise is offered. */
@Composable
fun KindTag(kind: PracticeKind, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val text = when (kind) {
        PracticeKind.Recommended -> stringResource(R.string.ds_kind_recommended)
        is PracticeKind.RevisionDue -> kind.daysOverdue?.let { pluralStringResource(R.plurals.ds_kind_revision_due_days, it, it) }
            ?: stringResource(R.string.ds_kind_revision_due)
        PracticeKind.Optional -> stringResource(R.string.ds_kind_optional)
        PracticeKind.Baseline -> stringResource(R.string.ds_kind_baseline)
    }
    val (color, background) = when (kind) {
        PracticeKind.Recommended -> scheme.primary to Color.Transparent
        is PracticeKind.RevisionDue -> scheme.onSecondaryContainer to scheme.secondaryContainer
        PracticeKind.Optional -> scheme.onSurfaceVariant to Color.Transparent
        PracticeKind.Baseline -> scheme.onPrimaryContainer to scheme.primaryContainer
    }
    val padded = background != Color.Transparent
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = color,
        modifier = modifier
            .testTag(KIND_TAG)
            .clip(RoundedCornerShape(6.dp))
            .background(background)
            .padding(horizontal = if (padded) VaagmiTokens.Space2 else 0.dp, vertical = if (padded) 2.dp else 0.dp)
    )
}

/** Test tag on every [KindTag], so a test can check each exercise has exactly one. */
const val KIND_TAG = "kind_tag"

/** The compact model status pill for a header: dots, a few words and "Set up" when something is missing. */
@Composable
fun ModelStatusChip(speech: ModelState, ai: ModelState, onSetUp: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val missing = speech != ModelState.READY || ai != ModelState.READY
    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(scheme.surface)
            .border(VaagmiTokens.BorderWidth, scheme.outlineVariant, CircleShape)
            .then(if (missing) Modifier.clickable(role = Role.Button, onClick = onSetUp) else Modifier)
            .heightIn(min = VaagmiTokens.MinTouchTarget - VaagmiTokens.Space3)
            .padding(horizontal = VaagmiTokens.Space3 + 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)
    ) {
        if (!missing) {
            Dot(scheme.secondary)
            Text(stringResource(R.string.ds_models_all_ready), style = MaterialTheme.typography.labelMedium)
        } else {
            Dot(if (speech == ModelState.READY) scheme.secondary else VaagmiTokens.colors.buttonOutline)
            Text(stringResource(if (speech == ModelState.READY) R.string.ds_models_speech_ready else R.string.ds_models_speech_missing), style = MaterialTheme.typography.labelMedium)
            Dot(if (ai == ModelState.READY) scheme.secondary else VaagmiTokens.colors.buttonOutline)
            Text(
                stringResource(if (ai == ModelState.LOADING) R.string.ds_models_ai_loading else R.string.ds_models_ai_missing),
                style = MaterialTheme.typography.labelMedium
            )
            Text(stringResource(R.string.ds_models_set_up), style = MaterialTheme.typography.labelMedium, color = scheme.primary)
        }
    }
}

@Composable
private fun Dot(color: Color) = Box(Modifier.size(VaagmiTokens.StatusDot).clip(CircleShape).background(color))

/** Segmented bars for a multi-part task: done in teal, current in coral, to do in neutral. */
@Composable
fun TaskSteps(steps: List<Step>, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val current = steps.indexOfFirst { it.status == StepStatus.CURRENT }
    val summary = if (current >= 0) stringResource(R.string.ds_steps_progress, current + 1, steps.size, steps[current].label) else ""
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = summary }, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        steps.forEach { step ->
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
                val color = when (step.status) {
                    StepStatus.DONE -> scheme.secondary
                    StepStatus.CURRENT -> scheme.primary
                    StepStatus.TO_DO -> scheme.surfaceContainerHigh
                }
                Box(Modifier.fillMaxWidth().height(VaagmiTokens.StepTrack).clip(CircleShape).background(color))
                Text(
                    step.label,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (step.status == StepStatus.CURRENT) scheme.onSurface else scheme.onSurfaceVariant,
                    maxLines = 2
                )
            }
        }
    }
}

/**
 * A measured or rated value with its target band and how it moved. [value] null means unavailable:
 * [unavailableReason] is shown in its place, so absence is explained.
 */
@Composable
fun MetricRow(
    name: String,
    value: String?,
    modifier: Modifier = Modifier,
    position: Double? = null,
    target: ClosedFloatingPointRange<Double>? = null,
    scale: TargetScale? = null,
    targetText: String? = null,
    change: Change? = null,
    unavailableReason: UiText? = null
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
            if (value != null) Text(value, style = MetricTextStyle.copy(fontSize = MaterialTheme.typography.titleMedium.fontSize))
            else EvidenceLabel(Evidence.NotEnough(unavailableReason ?: UiText.Plain("")))
        }
        if (value != null && scale != null && position != null) TargetTrack(scale, position, target)
        if (targetText != null || change != null) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(targetText.orEmpty(), style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                if (change != null) ChangeIndicator(change)
            }
        }
    }
}

/** The 8 dp track with the target band in teal soft and the value as a 4 × 16 dp teal marker. */
@Composable
fun TargetTrack(scale: TargetScale, position: Double, target: ClosedFloatingPointRange<Double>?, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    BoxWithConstraints(modifier.fillMaxWidth().height(VaagmiTokens.MarkerHeight), contentAlignment = Alignment.CenterStart) {
        val width = maxWidth
        Box(Modifier.fillMaxWidth().height(VaagmiTokens.TargetTrack).clip(CircleShape).background(scheme.surfaceContainer))
        if (target != null) {
            val start = scale.fraction(target.start)
            val end = scale.fraction(target.endInclusive)
            Box(
                Modifier.offset(x = width * start).width(width * (end - start)).height(VaagmiTokens.TargetTrack)
                    .clip(CircleShape).background(scheme.secondaryContainer)
            )
        }
        val at = scale.fraction(position)
        Box(
            Modifier.offset(x = (width - VaagmiTokens.MarkerWidth) * at).size(VaagmiTokens.MarkerWidth, VaagmiTokens.MarkerHeight)
                .clip(RoundedCornerShape(2.dp)).background(scheme.secondary)
        )
    }
}

/** A measured insight (teal soft) or an AI insight (coral soft), always with its evidence label. */
@Composable
fun InsightCard(
    evidence: Evidence,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    VCard(modifier, tint = if (evidence is Evidence.AiOpinion) CardTint.CORAL else CardTint.TEAL) {
        EvidenceLabel(evidence)
        Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Text(body, style = MaterialTheme.typography.bodyMedium)
        if (actionLabel != null && onAction != null) SecondaryButton(actionLabel, onAction)
    }
}

/** 7 days, 30 days, all time: a segmented control announced as radio buttons. */
@Composable
fun PeriodSelector(selected: Period, onSelect: (Period) -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.ds_period_label)
    Row(
        modifier
            .clip(RoundedCornerShape(VaagmiTokens.ControlRadius))
            .background(scheme.surfaceContainer)
            .padding(3.dp)
            .selectableGroup()
            .semantics { contentDescription = label }
    ) {
        Period.entries.forEach { period ->
            val on = period == selected
            Box(
                Modifier
                    .heightIn(min = VaagmiTokens.CompactButtonHeight)
                    .clip(RoundedCornerShape(VaagmiTokens.ControlRadius - 3.dp))
                    .background(if (on) scheme.surface else Color.Transparent)
                    .selectable(selected = on, role = Role.RadioButton, onClick = { onSelect(period) })
                    .padding(horizontal = VaagmiTokens.Space4),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    stringResource(
                        when (period) {
                            Period.WEEK -> R.string.ds_period_week
                            Period.MONTH -> R.string.ds_period_month
                            Period.ALL -> R.string.ds_period_all
                        }
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (on) scheme.onSurface else scheme.onSurfaceVariant
                )
            }
        }
    }
}

/** A highlighted quote that opens the transcript at its place. */
@Composable
fun TranscriptQuote(text: String, measured: Boolean, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val label = stringResource(R.string.ds_show_in_transcript)
    Text(
        "“$text”",
        style = MaterialTheme.typography.bodyLarge.copy(textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline),
        color = if (measured) scheme.onSecondaryContainer else scheme.onPrimaryContainer,
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(if (measured) scheme.secondaryContainer else scheme.primaryContainer)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onOpen)
            .padding(horizontal = 3.dp)
    )
}

/** The 8 dp teal dot beside the timer while the microphone is open. */
@Composable
fun MicActivityDot(active: Boolean, modifier: Modifier = Modifier) {
    val label = stringResource(R.string.ds_mic_listening)
    if (active) {
        Box(
            modifier
                .size(VaagmiTokens.StatusDot + VaagmiTokens.Space2)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .semantics { contentDescription = label },
            contentAlignment = Alignment.Center
        ) { Dot(MaterialTheme.colorScheme.secondary) }
    }
}

/** One quiet coaching line while recording; it hides itself after [visibleMs] and never covers the controls. */
@Composable
fun CoachNudge(text: String, onDismiss: () -> Unit, modifier: Modifier = Modifier, visibleMs: Long = 6_000L) {
    LaunchedEffect(text) {
        delay(visibleMs)
        onDismiss()
    }
    Row(
        modifier
            .clip(RoundedCornerShape(VaagmiTokens.ControlRadius))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .padding(start = VaagmiTokens.Space3),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.AutoMirrored.Outlined.ShowChart, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(VaagmiTokens.IconSmall))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = VaagmiTokens.Space2).weight(1f, fill = false)
        )
        IconButton(onClick = onDismiss) {
            Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.ds_dismiss), tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(VaagmiTokens.IconSmall))
        }
    }
}

/** A quiet text action, for the third choice beside a primary and a secondary button. */
@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    TextButton(onClick = onClick, modifier = modifier.heightIn(min = VaagmiTokens.ButtonHeight)) {
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// Previews: light, dark and 200% font for each component.

@VaagmiPreviews
@Composable
private fun CardsAndButtonsPreview() = AssistantTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(VaagmiTokens.Space4), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
            SectionHeader("Upcoming practice", trailing = "See the week")
            VCard {
                Overline("Today, towards this week’s goal", color = MaterialTheme.colorScheme.primary)
                Text("Slow down the turn", style = MaterialTheme.typography.headlineSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
                    PrimaryButton("Start · 6 min", {})
                    SecondaryButton("Something else", {})
                }
                QuietButton("Not today", {})
                PrimaryButton("Saving", {}, busy = true)
            }
            VCard(tint = CardTint.CHARCOAL) { Text("Keep the pause before the turn.", style = MaterialTheme.typography.titleMedium) }
        }
    }
}

@VaagmiPreviews
@Composable
private fun EvidenceAndTagsPreview() = AssistantTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(VaagmiTokens.Space4), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space3)) {
            EvidenceLabel(Evidence.Measured(MetricConfidence.HIGH))
            EvidenceLabel(Evidence.AiOpinion(partial = true))
            EvidenceLabel(Evidence.NotEnough(UiText.Plain("2 of 3 reviews needed")))
            KindTag(PracticeKind.Recommended)
            KindTag(PracticeKind.RevisionDue(2))
            KindTag(PracticeKind.Optional)
            KindTag(PracticeKind.Baseline)
            ChangeIndicator(Change.Better(UiText.Plain("21 slower than last time · better")))
            ChangeIndicator(Change.NotComparable(UiText.Plain("under 20 s of speech")))
            ModelStatusChip(ModelState.READY, ModelState.MISSING, onSetUp = {})
        }
    }
}

@VaagmiPreviews
@Composable
private fun MetricsPreview() = AssistantTheme {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(VaagmiTokens.Space4), verticalArrangement = Arrangement.spacedBy(VaagmiTokens.Space4)) {
            TaskSteps(
                listOf(
                    Step("Introduce yourself", StepStatus.DONE), Step("Explain", StepStatus.DONE),
                    Step("Tell a story", StepStatus.CURRENT), Step("Steps", StepStatus.TO_DO), Step("Opinion", StepStatus.TO_DO)
                )
            )
            MetricRow(
                name = "Pace", value = "151 wpm", position = 151.0, target = 120.0..160.0, scale = TargetScale(80.0, 220.0),
                targetText = "Target 120–160 · inside", change = Change.Better(UiText.Plain("21 slower · better"))
            )
            MetricRow(name = "Pitch variation", value = null, unavailableReason = UiText.Plain("Not measured · too little voiced speech"))
            PeriodSelector(Period.MONTH, {})
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(VaagmiTokens.Space2)) {
                MicActivityDot(true)
                TranscriptQuote("so yeah, that was it", measured = false, onOpen = {})
            }
            CoachNudge("A little faster than usual. Take a breath.", onDismiss = {}, visibleMs = Long.MAX_VALUE)
            InsightCard(Evidence.AiOpinion(), "Story endings", "Resolution rated lowest in 4 of 5 stories.", actionLabel = "Practise", onAction = {})
        }
    }
}
