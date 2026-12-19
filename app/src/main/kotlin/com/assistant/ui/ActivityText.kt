package com.assistant.ui

import androidx.annotation.StringRes
import com.assistant.R
import com.assistant.domain.learning.ActivityStatus
import com.assistant.domain.practice.Difficulty
import com.assistant.domain.practice.Situation

/** The one place an activity's situation, difficulty and status map to string resources (PLAN.md U4a, U4b). */
@get:StringRes
val Situation.labelRes: Int
    get() = when (this) {
        Situation.PRESENTATION -> R.string.situation_presentation
        Situation.WORKPLACE_DISCUSSION -> R.string.situation_workplace
        Situation.CASUAL_CONVERSATION -> R.string.situation_casual
        Situation.STORYTELLING -> R.string.situation_storytelling
    }

@get:StringRes
val Difficulty.labelRes: Int
    get() = when (this) {
        Difficulty.STARTER -> R.string.difficulty_starter
        Difficulty.STANDARD -> R.string.difficulty_standard
        Difficulty.STRETCH -> R.string.difficulty_stretch
    }

@get:StringRes
val ActivityStatus.labelRes: Int
    get() = when (this) {
        ActivityStatus.NEW -> R.string.activity_status_new
        ActivityStatus.DUE_FOR_REVISION -> R.string.activity_status_due
        ActivityStatus.DONE -> R.string.activity_status_done
    }
