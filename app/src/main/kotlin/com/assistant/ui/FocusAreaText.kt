package com.assistant.ui

import androidx.annotation.StringRes
import com.assistant.R
import com.assistant.domain.common.FocusArea

/** The one place a focus area's name and one-line description map to string resources (SPEC.md CC1). */
@get:StringRes
val FocusArea.titleRes: Int
    get() = when (this) {
        FocusArea.CLARITY_STRUCTURE -> R.string.area_clarity_structure
        FocusArea.STORYTELLING -> R.string.area_storytelling
        FocusArea.DELIVERY -> R.string.area_delivery
        FocusArea.LANGUAGE -> R.string.area_language
    }

@get:StringRes
val FocusArea.descriptionRes: Int
    get() = when (this) {
        FocusArea.CLARITY_STRUCTURE -> R.string.area_clarity_structure_desc
        FocusArea.STORYTELLING -> R.string.area_storytelling_desc
        FocusArea.DELIVERY -> R.string.area_delivery_desc
        FocusArea.LANGUAGE -> R.string.area_language_desc
    }
