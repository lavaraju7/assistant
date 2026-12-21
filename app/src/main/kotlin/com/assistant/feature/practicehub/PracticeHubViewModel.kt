package com.assistant.feature.practicehub

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.LearningPreferencesRepository
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.isSatisfiedBy
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.session.SessionRepository
import com.assistant.feature.recommendations.DrillList
import com.assistant.feature.recommendations.DrillRow
import com.assistant.feature.recommendations.DrillRows
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

data class PracticeHubUiState(
    val hasChatModel: Boolean = false,
    /** Speech recognition is installed, so a spoken exercise can be measured (DESIGN-SPEC.md 6.2). */
    val hasSpeechModel: Boolean = false,
    val isLoading: Boolean = true,
    /** The first language's name when it has a lens profile (P3.3); null hides the lens row. */
    val lensLanguage: String? = null,
    /** The first few drills, in the drills list's order, each with its tag. */
    val drills: List<DrillRow> = emptyList(),
    /** How many drills the full list has. */
    val drillCount: Int = 0,
    val nowMs: Long = 0L
)

/**
 * Practice tab (M10 Task 9, decision 28, DESIGN-SPEC.md 6.2): which modes can run, the first drills
 * with why each is offered, and whether the lens is on.
 */
@HiltViewModel
class PracticeHubViewModel @Inject constructor(
    modelRepository: ModelRepository,
    profileRepository: UserProfileRepository? = null,
    learningRepository: LearningRepository? = null,
    sessionRepository: SessionRepository? = null,
    learningPreferencesRepository: LearningPreferencesRepository? = null
) : ViewModel() {

    /** Replaced in tests. */
    internal var clock: () -> Long = System::currentTimeMillis

    private val drills = learningRepository?.let {
        DrillRows.observe(it, sessionRepository, modelRepository, learningPreferencesRepository) { clock() }
    } ?: flowOf(DrillList(emptyList(), 0L))

    val uiState: StateFlow<PracticeHubUiState> = combine(
        modelRepository.getInstalledModels(),
        profileRepository?.getProfileFlow() ?: flowOf(null),
        drills
    ) { models, profile, drillList ->
        val installed = models.filter { it.status == ModelStatus.INSTALLED }.map { it.role }.toSet()
        val communication = ProfilePreferences.communicationProfile(profile?.preferencesJson ?: "{}")
        PracticeHubUiState(
            hasChatModel = ModelRole.CHAT.isSatisfiedBy(installed),
            hasSpeechModel = ModelRole.ASR.isSatisfiedBy(installed),
            isLoading = false,
            lensLanguage = communication.knownNativeLanguage?.name?.takeIf { communication.lensAvailable },
            drills = HubDrills.pick(drillList.rows),
            drillCount = drillList.rows.size,
            nowMs = drillList.nowMs
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), PracticeHubUiState())

}

/** Which drills the Practice tab shows (DESIGN-SPEC.md 6.2). */
object HubDrills {
    /** The tab shows a few; "See all drills" opens the full list. */
    const val MAX = 3

    /**
     * The first [MAX] drills that can be started, in the list's own order, then, only if there are
     * not enough of those, ones that need a model. Offering three things a person cannot start would
     * make the tab look broken.
     */
    fun pick(rows: List<DrillRow>): List<DrillRow> = rows.sortedBy { !it.canStart }.take(MAX)
}
