package com.assistant.feature.plan

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.assistant.R
import com.assistant.domain.evaluation.BuiltInPacks
import com.assistant.domain.evaluation.StoryRubric
import com.assistant.domain.plan.ItemKind
import com.assistant.domain.plan.TargetRange
import com.assistant.domain.plan.WeaknessItem
import java.util.Locale
import kotlin.math.roundToInt

/*
 * Wording for weakness plan items (P3.4), shared by the plan screen and the recommendation
 * reasons. Measured items name their unit; AI-judged ones are always labelled as an AI opinion.
 */

/** The item's title from its key: "fillers", "pace" or "ai:<dimension>". */
@Composable
fun planItemTitle(key: String): String = when {
    key == "fillers" -> stringResource(R.string.wp_title_fillers)
    key == "pace" -> stringResource(R.string.wp_title_pace)
    key.startsWith("ai:") -> dimensionName(key.removePrefix("ai:"))
    else -> key
}

@Composable
fun valueText(kind: ItemKind, value: Double): String = when (kind) {
    ItemKind.FILLERS -> stringResource(R.string.wp_value_fillers, String.format(Locale.US, "%.1f", value))
    ItemKind.PACE -> stringResource(R.string.wp_value_pace, value.roundToInt())
    ItemKind.AI_SKILL -> stringResource(R.string.wp_value_ai, String.format(Locale.US, "%.1f", value))
}

@Composable
fun targetText(item: WeaknessItem): String {
    val target: TargetRange = item.target
    return when (item.kind) {
        ItemKind.FILLERS -> stringResource(R.string.wp_target_under, stringResource(R.string.wp_value_fillers, String.format(Locale.US, "%.0f", target.max)))
        ItemKind.PACE -> stringResource(R.string.wp_target_between, target.min.roundToInt(), target.max.roundToInt())
        ItemKind.AI_SKILL -> stringResource(R.string.wp_target_atleast, stringResource(R.string.wp_value_ai, String.format(Locale.US, "%.1f", target.min)))
    }
}

/** The rubric's own name for a dimension, so the screen never shows a raw key. */
private fun dimensionName(key: String): String =
    (BuiltInPacks.COMMUNICATION_MASTERY_PACK.rubrics + StoryRubric.RUBRIC).flatMap { it.dimensions }
        .firstOrNull { it.key == key }?.name ?: key.replace('_', ' ').replaceFirstChar { it.uppercase() }
