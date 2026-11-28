package com.assistant.feature.recommendations

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.ExerciseRecommendation
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.practice.PracticeExercise
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import javax.inject.Inject

data class RecommendationsUiState(
    val recommendations: List<ExerciseRecommendation> = emptyList(),
    val attemptsCountByExercise: Map<String, Int> = emptyMap(),
    val isLoading: Boolean = true
)

@HiltViewModel
class RecommendationsViewModel @Inject constructor(
    private val learningRepository: LearningRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(RecommendationsUiState())
    val uiState: StateFlow<RecommendationsUiState> = _uiState.asStateFlow()

    init {
        loadRecommendations()
    }

    private fun loadRecommendations() {
        viewModelScope.launch {
            combine(
                learningRepository.getSkillsFlow(),
                learningRepository.getReviewCardsFlow(),
                learningRepository.getExerciseAttemptsFlow()
            ) { skills, cards, attempts ->
                val now = System.currentTimeMillis()
                val ranked = LearningEngine.rankExerciseRecommendations(
                    availableExercises = PracticeExercise.BUILT_IN_EXERCISES,
                    skills = skills,
                    reviewCards = cards,
                    attempts = attempts,
                    nowMs = now,
                    limit = 10
                )
                val attemptsCount = attempts.groupingBy { it.exerciseId }.eachCount()

                RecommendationsUiState(
                    recommendations = ranked,
                    attemptsCountByExercise = attemptsCount,
                    isLoading = false
                )
            }.collect { state ->
                _uiState.value = state
            }
        }
    }
}
