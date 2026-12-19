package com.assistant.feature.profile

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.assistant.R
import com.assistant.domain.profile.CommunicationProfile
import com.assistant.domain.profile.EnglishExperience
import com.assistant.domain.profile.EnglishUse
import com.assistant.domain.profile.SpeakingGoal
import com.assistant.domain.profile.SpokenLanguages

/** The edits the "About your English" questions can make. Shared by onboarding and the profile screen. */
interface CommunicationProfileActions {
    fun onNativeLanguageChanged(code: String?)
    fun onOtherLanguageChanged(code: String, selected: Boolean)
    fun onEnglishExperienceChanged(experience: EnglishExperience?)
    fun onEnglishUseChanged(use: EnglishUse, selected: Boolean)
    fun onSpeakingGoalChanged(goal: SpeakingGoal, selected: Boolean)
}

/**
 * The "About your English" questions (P3.1, SPEC.md CC5). Every question is optional. The native
 * language is told by the user and never guessed from their voice, name or text (CC4).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CommunicationProfileEditor(profile: CommunicationProfile, actions: CommunicationProfileActions) {
    Column {
        Question(R.string.about_native_title, R.string.about_native_hint)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpokenLanguages.ALL.forEach { language ->
                FilterChip(
                    selected = profile.nativeLanguage == language.code,
                    onClick = { actions.onNativeLanguageChanged(language.code.takeUnless { profile.nativeLanguage == it }) },
                    label = { Text(language.name) }
                )
            }
            FilterChip(
                selected = profile.nativeLanguage == SpokenLanguages.OTHER,
                onClick = { actions.onNativeLanguageChanged(SpokenLanguages.OTHER.takeUnless { profile.nativeLanguage == it }) },
                label = { Text(stringResource(R.string.about_language_other)) }
            )
        }

        Spacer(Modifier.height(20.dp))
        Question(R.string.about_other_languages_title, R.string.about_other_languages_hint)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpokenLanguages.ALL.filter { it.code != profile.nativeLanguage }.forEach { language ->
                val selected = language.code in profile.otherLanguages
                FilterChip(
                    selected = selected,
                    onClick = { actions.onOtherLanguageChanged(language.code, !selected) },
                    label = { Text(language.name) }
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Question(R.string.about_experience_title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnglishExperience.entries.forEach { experience ->
                FilterChip(
                    selected = profile.englishExperience == experience,
                    onClick = { actions.onEnglishExperienceChanged(experience.takeUnless { profile.englishExperience == it }) },
                    label = { Text(stringResource(experience.labelRes())) }
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Question(R.string.about_uses_title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EnglishUse.entries.forEach { use ->
                val selected = use in profile.englishUses
                FilterChip(
                    selected = selected,
                    onClick = { actions.onEnglishUseChanged(use, !selected) },
                    label = { Text(stringResource(use.labelRes())) }
                )
            }
        }

        Spacer(Modifier.height(20.dp))
        Question(R.string.about_goals_title)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeakingGoal.entries.forEach { goal ->
                val selected = goal in profile.speakingGoals
                FilterChip(
                    selected = selected,
                    onClick = { actions.onSpeakingGoalChanged(goal, !selected) },
                    label = { Text(stringResource(goal.labelRes())) }
                )
            }
        }
    }
}

@Composable
private fun Question(titleRes: Int, hintRes: Int? = null) {
    Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
    if (hintRes != null) {
        Text(
            stringResource(hintRes),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    Spacer(Modifier.height(8.dp))
}

private fun EnglishExperience.labelRes(): Int = when (this) {
    EnglishExperience.LESS_THAN_TWO_YEARS -> R.string.about_experience_lt2
    EnglishExperience.TWO_TO_FIVE_YEARS -> R.string.about_experience_2_5
    EnglishExperience.FIVE_TO_TEN_YEARS -> R.string.about_experience_5_10
    EnglishExperience.OVER_TEN_YEARS -> R.string.about_experience_gt10
}

private fun EnglishUse.labelRes(): Int = when (this) {
    EnglishUse.WORK -> R.string.about_use_work
    EnglishUse.STUDY -> R.string.about_use_study
    EnglishUse.HOME_AND_FRIENDS -> R.string.about_use_home
    EnglishUse.ONLINE -> R.string.about_use_online
    EnglishUse.TRAVEL -> R.string.about_use_travel
}

private fun SpeakingGoal.labelRes(): Int = when (this) {
    SpeakingGoal.MEETINGS_AND_WORK -> R.string.about_goal_meetings
    SpeakingGoal.PRESENTING -> R.string.about_goal_presenting
    SpeakingGoal.EVERYDAY_CONVERSATION -> R.string.about_goal_everyday
    SpeakingGoal.TELLING_STORIES -> R.string.about_goal_stories
    SpeakingGoal.BEING_UNDERSTOOD -> R.string.about_goal_understood
    SpeakingGoal.SOUNDING_NATURAL -> R.string.about_goal_natural
}
