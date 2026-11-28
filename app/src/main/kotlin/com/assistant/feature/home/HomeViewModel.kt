package com.assistant.feature.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.evaluation.CoachingPack
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.knowledge.KnowledgeDocument
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.learning.ExerciseAttempt
import com.assistant.domain.learning.ExerciseRecommendation
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.ReviewCard
import com.assistant.domain.learning.Skill
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.practice.PracticeExercise
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import javax.inject.Inject

data class HomeUiState(
    val userName: String = "",
    val hasChatModel: Boolean = false,
    val chatModelName: String? = null,
    val installedModelsCount: Int = 0,
    val sessionsCount: Int = 0,
    val knowledgeDocumentsCount: Int = 0,
    val coachingPacksCount: Int = 0,
    val activePackName: String? = null,
    val todayPracticeRecommendation: ExerciseRecommendation? = null,
    val isLoading: Boolean = true
)

private data class BaseHomeData(
    val profile: UserProfile?,
    val models: List<InstalledModel>,
    val sessions: List<Session>,
    val documents: List<KnowledgeDocument>
)

private data class LearningHomeData(
    val skills: List<Skill>,
    val reviewCards: List<ReviewCard>,
    val attempts: List<ExerciseAttempt>
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val modelRepository: ModelRepository,
    private val sessionRepository: SessionRepository,
    private val knowledgeRepository: KnowledgeRepository,
    private val coachingPackRepository: CoachingPackRepository,
    private val learningRepository: LearningRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val baseFlow = combine(
                profileRepository.getProfileFlow(),
                modelRepository.getInstalledModels(),
                sessionRepository.getAllSessions(),
                knowledgeRepository.observeDocuments()
            ) { profile, models, sessions, documents ->
                BaseHomeData(profile, models, sessions, documents)
            }

            val learningFlow = if (learningRepository != null) {
                combine(
                    learningRepository.getSkillsFlow(),
                    learningRepository.getReviewCardsFlow(),
                    learningRepository.getExerciseAttemptsFlow()
                ) { skills, cards, attempts ->
                    LearningHomeData(skills, cards, attempts)
                }
            } else {
                flowOf(LearningHomeData(emptyList(), emptyList(), emptyList()))
            }

            combine(
                baseFlow,
                coachingPackRepository.getInstalledPacks(),
                coachingPackRepository.getActivePack(),
                learningFlow
            ) { base, packs, activePack, learning ->
                val chatModel = base.models.firstOrNull {
                    (it.role == ModelRole.CHAT || it.role == ModelRole.CHAT_FALLBACK) &&
                            it.status == ModelStatus.INSTALLED
                }
                val now = System.currentTimeMillis()
                val recommendations = LearningEngine.rankExerciseRecommendations(
                    availableExercises = PracticeExercise.BUILT_IN_EXERCISES,
                    skills = learning.skills,
                    reviewCards = learning.reviewCards,
                    attempts = learning.attempts,
                    nowMs = now,
                    limit = 1
                )

                HomeUiState(
                    userName = base.profile?.name.orEmpty(),
                    hasChatModel = chatModel != null,
                    chatModelName = chatModel?.displayName,
                    installedModelsCount = base.models.count { it.status == ModelStatus.INSTALLED },
                    sessionsCount = base.sessions.size,
                    knowledgeDocumentsCount = base.documents.size,
                    coachingPacksCount = packs.map { it.id }.distinct().size,
                    activePackName = activePack?.name,
                    todayPracticeRecommendation = recommendations.firstOrNull(),
                    isLoading = false
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }
}
