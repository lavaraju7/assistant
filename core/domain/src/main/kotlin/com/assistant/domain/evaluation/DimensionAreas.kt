package com.assistant.domain.evaluation

import com.assistant.domain.common.FocusArea

/**
 * Which area of the report a rubric dimension belongs to (PLAN.md U3c). The areas are the focus
 * areas Progress already uses, so Evaluation and Progress group a dimension the same way
 * (SPEC.md CC2): this adds the delivery keys the pack rubrics do not carry and the behavioural
 * framework keys, and nothing else.
 */
object DimensionAreas {

    private val FRAMEWORK_PREFIXES = listOf("star_", "car_", "soar_")

    /** The area of [key], or null for a key no built-in rubric defines (a pack may add its own). */
    fun areaOf(key: String): FocusArea? {
        val k = key.lowercase()
        FocusArea.entries.firstOrNull { k in it.dimensions }?.let { return it }
        if (DeliveryDimensions.isDelivery(k)) return FocusArea.DELIVERY
        if (FRAMEWORK_PREFIXES.any { k.startsWith(it) }) return FocusArea.CLARITY_STRUCTURE
        return null
    }

    /**
     * [dimensions] grouped by area in [FocusArea] order, with the areas that have none left out.
     * A dimension with no known area goes in [DimensionGroups.other], so nothing the model scored is hidden.
     */
    fun group(dimensions: List<DimensionScore>): DimensionGroups {
        val byArea = linkedMapOf<FocusArea, MutableList<DimensionScore>>()
        val other = mutableListOf<DimensionScore>()
        dimensions.forEach { d ->
            val area = areaOf(d.key)
            if (area == null) other += d else byArea.getOrPut(area) { mutableListOf() } += d
        }
        return DimensionGroups(
            byArea = FocusArea.entries.mapNotNull { a -> byArea[a]?.let { a to it.toList() } },
            other = other
        )
    }
}

data class DimensionGroups(
    val byArea: List<Pair<FocusArea, List<DimensionScore>>>,
    val other: List<DimensionScore>
)
