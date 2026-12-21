package com.assistant.feature.profile

import com.assistant.R
import com.assistant.ui.UiText
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.assistant.domain.learning.LearningEngine
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.learning.MemoryEvidence
import com.assistant.domain.learning.MemoryItem
import com.assistant.domain.learning.MemoryItemStatus
import com.assistant.domain.learning.MemoryItemType
import com.assistant.domain.learning.Skill
import com.assistant.domain.learning.SkillInsight
import com.assistant.domain.learning.SkillInsights
import com.assistant.domain.practice.PracticeActivityCatalog
import com.assistant.domain.learning.SkillObservation
import com.assistant.domain.profile.ProfilePreferences
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.profile.UsualSpeaking
import com.assistant.domain.profile.usualSpeaking
import com.assistant.domain.speech.RecordingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

data class MemoryItemWithEvidence(
    val item: MemoryItem,
    val evidenceList: List<MemoryEvidence> = emptyList()
)

data class ProfileUiState(
    val userName: String = "",
    val userGoals: String = "",
    val skills: List<Skill> = emptyList(),
    /** The latest quoted evidence behind each skill, newest first (PLAN.md U5c). */
    val evidenceBySkill: Map<String, List<SkillObservation>> = emptyMap(),
    /** How many answers and sessions stand behind each skill, how confident that is, and what to practise. */
    val insightBySkill: Map<String, SkillInsight> = emptyMap(),
    val memoryItems: List<MemoryItemWithEvidence> = emptyList(),
    val isLoading: Boolean = false,
    val selectedItemForEvidence: MemoryItemWithEvidence? = null,
    val editingItem: MemoryItem? = null,
    val showAddDialog: Boolean = false,
    val showClearAllDialog: Boolean = false,
    val errorMessage: UiText? = null,
    /** The first language's name when it has a lens profile (P3.3); null hides the lens card. */
    val lensLanguage: String? = null,
    /** Part B, measured and read-only: null until enough recordings are measured. */
    val usualSpeaking: UsualSpeaking? = null
)

@HiltViewModel
class ProfileViewModel @Inject constructor(
    private val profileRepository: UserProfileRepository,
    private val learningRepository: LearningRepository,
    private val recordingRepository: RecordingRepository? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(ProfileUiState(isLoading = true))
    val uiState: StateFlow<ProfileUiState> = _uiState.asStateFlow()

    init {
        loadData()
        loadUsualSpeaking()
    }

    private fun loadUsualSpeaking() {
        val recordings = recordingRepository ?: return
        viewModelScope.launch {
            val usual = try {
                recordings.usualSpeaking()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            _uiState.update { it.copy(usualSpeaking = usual) }
        }
    }

    private fun loadData() {
        viewModelScope.launch {
            combine(
                profileRepository.getProfileFlow(),
                learningRepository.getSkillsFlow(),
                learningRepository.getMemoryItemsFlow()
            ) { profile, skills, items ->
                val itemsWithEvidence = items.map { item ->
                    val evidence = learningRepository.getEvidenceForMemoryItem(item.id)
                    MemoryItemWithEvidence(item, evidence)
                }

                val allObservations = learningRepository.getAllObservations()
                val observationsBySkill = allObservations.groupBy { it.skillId }
                val insightBySkill = skills.associate { skill ->
                    skill.id to SkillInsights.of(skill, observationsBySkill[skill.id].orEmpty(), PracticeActivityCatalog.ALL)
                }
                val evidenceBySkill = allObservations
                    .filter { it.evidence.isNotBlank() }
                    .groupBy { it.skillId }
                    .mapValues { (_, observations) -> observations.sortedByDescending { it.timestamp }.take(MAX_EVIDENCE_PER_SKILL) }

                _uiState.update { current ->
                    current.copy(
                        userName = profile?.name.orEmpty(),
                        userGoals = profile?.goals.orEmpty(),
                        skills = skills.sortedWith(compareBy({ it.isDismissed }, { it.name })),
                        evidenceBySkill = evidenceBySkill,
                        insightBySkill = insightBySkill,
                        memoryItems = itemsWithEvidence,
                        lensLanguage = ProfilePreferences.communicationProfile(profile?.preferencesJson ?: "{}")
                            .let { c -> c.knownNativeLanguage?.name?.takeIf { c.lensAvailable } },
                        isLoading = false
                    )
                }
            }.collect {}
        }
    }

    /** Marks a skill as not steering recommendations or the plan; its measurements stay (PLAN.md U5c). */
    fun dismissSkill(skillId: String) {
        viewModelScope.launch { learningRepository.dismissSkill(skillId, System.currentTimeMillis()) }
    }

    fun deleteSkill(skillId: String) {
        viewModelScope.launch { learningRepository.deleteSkill(skillId) }
    }

    fun restoreSkill(skillId: String) {
        viewModelScope.launch { learningRepository.restoreSkill(skillId) }
    }

    fun updateGoals(newGoals: String) {
        viewModelScope.launch {
            val profile = profileRepository.getProfile()
            if (profile != null) {
                profileRepository.saveProfile(profile.copy(goals = newGoals, updatedAt = System.currentTimeMillis()))
            }
        }
    }

    fun updateItemStatus(itemId: String, status: MemoryItemStatus) {
        viewModelScope.launch {
            learningRepository.updateMemoryItemStatus(itemId, status)
        }
    }

    fun addMemoryItem(type: MemoryItemType, content: String) {
        if (content.isBlank()) return
        if (LearningEngine.containsForbiddenPsychologicalTerms(content)) {
            _uiState.update { it.copy(errorMessage = UiText.of(R.string.profile_error_psychological)) }
            return
        }

        viewModelScope.launch {
            val now = System.currentTimeMillis()
            val newItem = MemoryItem(
                id = UUID.randomUUID().toString(),
                type = type,
                status = MemoryItemStatus.CONFIRMED,
                content = content.trim(),
                createdAt = now,
                updatedAt = now
            )
            learningRepository.saveMemoryItem(newItem)
            _uiState.update { it.copy(showAddDialog = false, errorMessage = null) }
        }
    }

    fun editMemoryItem(itemId: String, newContent: String) {
        if (newContent.isBlank()) return
        if (LearningEngine.containsForbiddenPsychologicalTerms(newContent)) {
            _uiState.update { it.copy(errorMessage = UiText.of(R.string.profile_error_psychological)) }
            return
        }

        viewModelScope.launch {
            val existing = _uiState.value.memoryItems.find { it.item.id == itemId }?.item
            if (existing != null) {
                val updated = existing.copy(
                    content = newContent.trim(),
                    updatedAt = System.currentTimeMillis()
                )
                learningRepository.saveMemoryItem(updated)
            }
            _uiState.update { it.copy(editingItem = null, errorMessage = null) }
        }
    }

    fun deleteMemoryItem(itemId: String) {
        viewModelScope.launch {
            learningRepository.deleteMemoryItem(itemId)
        }
    }

    fun selectItemForEvidence(itemWithEvidence: MemoryItemWithEvidence?) {
        _uiState.update { it.copy(selectedItemForEvidence = itemWithEvidence) }
    }

    fun setEditingItem(item: MemoryItem?) {
        _uiState.update { it.copy(editingItem = item, errorMessage = null) }
    }

    fun setShowAddDialog(show: Boolean) {
        _uiState.update { it.copy(showAddDialog = show, errorMessage = null) }
    }

    fun setShowClearAllDialog(show: Boolean) {
        _uiState.update { it.copy(showClearAllDialog = show) }
    }

    fun clearErrorMessage() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    fun clearAllPersonalMemory() {
        viewModelScope.launch {
            learningRepository.clearAll()
            _uiState.update { it.copy(showClearAllDialog = false) }
        }
    }

    private companion object {
        const val MAX_EVIDENCE_PER_SKILL = 3
    }
}
