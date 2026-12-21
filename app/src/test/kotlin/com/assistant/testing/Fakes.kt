package com.assistant.testing

import com.assistant.domain.common.DomainResult
import com.assistant.domain.llm.EngineState
import com.assistant.domain.llm.GenerationRequest
import com.assistant.domain.llm.LlmConfig
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.llm.LoadResult
import com.assistant.domain.llm.Token
import com.assistant.domain.model.CatalogModel
import com.assistant.domain.model.InstalledModel
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.model.StorageStats
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.session.Session
import com.assistant.domain.session.SessionRepository
import com.assistant.domain.session.Turn
import com.assistant.domain.speech.AsrWord
import com.assistant.domain.speech.AudioRetentionPolicy
import com.assistant.domain.speech.RecordingItem
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.domain.speech.metrics.FillerLexicon
import com.assistant.domain.speech.metrics.SpeechReport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import java.io.File
import java.io.InputStream

/** Shared fakes for app unit tests (PRAGMA_FINDINGS G3). In-memory and observable, no Android. */

fun installedModel(role: ModelRole, id: String = "${role.name.lowercase()}-model", status: ModelStatus = ModelStatus.INSTALLED) =
    InstalledModel(
        id = id, role = role, runtime = "test", displayName = "Model $id", fileName = "$id.bin",
        path = "/models/$id.bin", sizeBytes = 1, sha256 = "", status = status, license = "test"
    )

class FakeModelRepository(models: List<InstalledModel> = emptyList()) : ModelRepository {
    val models = MutableStateFlow(models)
    override fun getInstalledModels(): Flow<List<InstalledModel>> = models
    override suspend fun getInstalledModel(id: String) = models.value.firstOrNull { it.id == id }
    override suspend fun getInstalledModelsByRole(role: ModelRole) = models.value.filter { it.role == role }
    override fun getCatalog(): Flow<List<CatalogModel>> = MutableStateFlow(emptyList())
    override suspend fun deleteModel(id: String): DomainResult<Unit> = DomainResult.Success(Unit)
    override suspend fun smokeTestModel(model: InstalledModel): DomainResult<Unit> = DomainResult.Success(Unit)
    override suspend fun importModel(
        fileName: String, inputStream: InputStream, expectedSha256: String?, onProgress: (Long) -> Unit
    ): DomainResult<InstalledModel> = DomainResult.Failure("not used")
    override suspend fun registerDownloadedModel(catalogModel: CatalogModel, downloadedFile: File): DomainResult<InstalledModel> =
        DomainResult.Failure("not used")
    override suspend fun getStorageStats() = StorageStats(0, 0, 0)
}

class FakeProfileRepository(initial: UserProfile? = null) : UserProfileRepository {
    val profile = MutableStateFlow(initial)
    override fun getProfileFlow(): Flow<UserProfile?> = profile
    override suspend fun getProfile(): UserProfile? = profile.value
    override suspend fun saveProfile(profile: UserProfile) { this.profile.value = profile }
    override suspend fun clearAll() { profile.value = null }
}

/** Sessions and turns in memory; refuses a turn for a session that does not exist, as Room does. */
class InMemorySessionRepository : SessionRepository {
    val sessions = MutableStateFlow<Map<String, Session>>(emptyMap())
    val turns = MutableStateFlow<List<Turn>>(emptyList())
    override fun getAllSessions(): Flow<List<Session>> = sessions.map { it.values.sortedByDescending { s -> s.startedAt } }
    override fun getTurnsForSession(sessionId: String): Flow<List<Turn>> =
        turns.map { all -> all.filter { it.sessionId == sessionId }.sortedBy { it.turnIndex } }
    override suspend fun getSession(id: String) = sessions.value[id]
    override suspend fun getTurn(id: String) = turns.value.firstOrNull { it.id == id }
    override suspend fun saveSession(session: Session) { sessions.value = sessions.value + (session.id to session) }
    override suspend fun saveTurn(turn: Turn) {
        check(turn.sessionId in sessions.value) { "Turn saved before its session" }
        turns.value = turns.value.filterNot { it.id == turn.id } + turn
    }
    override suspend fun deleteTurn(id: String) { turns.value = turns.value.filterNot { it.id == id } }
    override suspend fun deleteSession(id: String) {
        sessions.value = sessions.value - id
        turns.value = turns.value.filterNot { it.sessionId == id }
    }
    override suspend fun clearAll() { sessions.value = emptyMap(); turns.value = emptyList() }
}

/**
 * A chat model that streams [reply] word by word. When [hold] is set, it stops before the last
 * word until the deferred completes, so a test can act mid-stream. [failAfterWords] makes it throw.
 */
class ScriptedLlmEngine : LlmEngine {
    var reply: String = "Hello there friend"
    var hold: CompletableDeferred<Unit>? = null
    var failAfterWords: Int? = null
    val requests = mutableListOf<GenerationRequest>()
    private val _state = MutableStateFlow<EngineState>(EngineState.Unloaded)
    override val state: StateFlow<EngineState> = _state
    override suspend fun load(model: InstalledModel, config: LlmConfig): LoadResult {
        _state.value = EngineState.Ready(model.id)
        return LoadResult.Success(model.id)
    }
    override fun generate(request: GenerationRequest): Flow<Token> = flow {
        requests += request
        val words = reply.split(" ")
        words.forEachIndexed { i, word ->
            if (failAfterWords == i) throw IllegalStateException("engine crashed")
            if (i == words.lastIndex) hold?.await()
            emit(Token(if (i == 0) word else " $word", i))
        }
    }
    override suspend fun unload() { _state.value = EngineState.Unloaded }
}

class FakeSpeechSettingsRepository : SpeechSettingsRepository {
    override val fillerLexicon = MutableStateFlow(FillerLexicon.DEFAULT)
    override val audioRetentionPolicy = MutableStateFlow(AudioRetentionPolicy.KEEP_FOREVER)
    override val pauseThresholdMs = MutableStateFlow(250L)
    override val extendedSilenceThresholdMs = MutableStateFlow(3000L)
    override val liveCoachLevel = MutableStateFlow(LiveCoachLevel.GENTLE)
    override val liveCoachVibration = MutableStateFlow(false)
    val calls = mutableListOf<String>()

    override suspend fun getFillerLexicon() = fillerLexicon.value
    override suspend fun addUnambiguousFiller(word: String) { calls += "addUnambiguous:$word" }
    override suspend fun addContextDependentFiller(phrase: String) { calls += "addContextDependent:$phrase" }
    override suspend fun removeFiller(phrase: String) { calls += "remove:$phrase" }
    override suspend fun resetFillerLexicon() { calls += "reset" }
    override suspend fun getAudioRetentionPolicy() = audioRetentionPolicy.value
    override suspend fun setAudioRetentionPolicy(policy: AudioRetentionPolicy) { audioRetentionPolicy.value = policy }
    override suspend fun getPauseThresholdMs() = pauseThresholdMs.value
    override suspend fun setPauseThresholdMs(ms: Long) { pauseThresholdMs.value = ms }
    override suspend fun getExtendedSilenceThresholdMs() = extendedSilenceThresholdMs.value
    override suspend fun setExtendedSilenceThresholdMs(ms: Long) { extendedSilenceThresholdMs.value = ms }
    override suspend fun getLiveCoachLevel() = liveCoachLevel.value
    override suspend fun setLiveCoachLevel(level: LiveCoachLevel) { liveCoachLevel.value = level }
    override suspend fun getLiveCoachVibration() = liveCoachVibration.value
    override suspend fun setLiveCoachVibration(enabled: Boolean) { liveCoachVibration.value = enabled }
}

class FakeRecordingRepository : RecordingRepository {
    data class Saved(val recording: RecordingItem, val words: List<AsrWord>, val report: SpeechReport, val asrModelId: String, val sessionId: String?)
    val saved = mutableListOf<Saved>()
    var previousReports: List<SpeechReport> = emptyList()
    /** Every id asked to be deleted, whether or not it was saved here. */
    val deletedIds = mutableListOf<String>()

    override suspend fun saveRecording(
        recording: RecordingItem, words: List<AsrWord>, report: SpeechReport, asrModelId: String, sessionId: String?
    ): String {
        saved += Saved(recording, words, report, asrModelId, sessionId)
        return recording.id
    }
    override suspend fun getRecording(id: String) = saved.firstOrNull { it.recording.id == id }?.recording
    override fun observeAllRecordings(): Flow<List<RecordingItem>> = MutableStateFlow(saved.map { it.recording })
    override suspend fun getAllRecordings() = saved.map { it.recording }
    override suspend fun getTranscriptWords(recordingId: String) = saved.firstOrNull { it.recording.id == recordingId }?.words.orEmpty()
    override suspend fun getSpeechReport(recordingId: String) = saved.firstOrNull { it.recording.id == recordingId }?.report
    override suspend fun getAllSpeechReports() = previousReports + saved.map { it.report }
    override fun observeSpeechReport(recordingId: String): Flow<SpeechReport?> =
        MutableStateFlow(saved.firstOrNull { it.recording.id == recordingId }?.report)
    override suspend fun deleteRecording(id: String) {
        deletedIds += id
        saved.removeIf { it.recording.id == id }
    }
    override suspend fun deleteAllRecordings() { saved.clear() }
    override suspend fun enforceRetentionPolicy(currentTimeMs: Long) = 0
}

/** Exercise attempts in memory; every other learning call is a no-op. */
class AttemptsLearningRepository : com.assistant.domain.learning.LearningRepository {
    val attempts = MutableStateFlow<List<com.assistant.domain.learning.ExerciseAttempt>>(emptyList())

    override fun getExerciseAttemptsFlow(): Flow<List<com.assistant.domain.learning.ExerciseAttempt>> = attempts
    override suspend fun recordExerciseAttempt(attempt: com.assistant.domain.learning.ExerciseAttempt) { attempts.value = attempts.value + attempt }
    override suspend fun getExerciseAttempts() = attempts.value

    override fun getSkillsFlow(): Flow<List<com.assistant.domain.learning.Skill>> = MutableStateFlow(emptyList())
    override fun getSkill(id: String): Flow<com.assistant.domain.learning.Skill?> = MutableStateFlow(null)
    override suspend fun saveSkill(skill: com.assistant.domain.learning.Skill) {}
    override suspend fun recordObservations(obs: List<com.assistant.domain.learning.SkillObservation>) {}
    override suspend fun getObservationsForSkill(skillId: String) = emptyList<com.assistant.domain.learning.SkillObservation>()
    override suspend fun getAllObservations() = emptyList<com.assistant.domain.learning.SkillObservation>()
    override fun getMemoryItemsFlow(): Flow<List<com.assistant.domain.learning.MemoryItem>> = MutableStateFlow(emptyList())
    override suspend fun getConfirmedMemoryItems() = emptyList<com.assistant.domain.learning.MemoryItem>()
    override suspend fun saveMemoryItem(item: com.assistant.domain.learning.MemoryItem): String = item.id
    override suspend fun updateMemoryItemStatus(id: String, status: com.assistant.domain.learning.MemoryItemStatus) {}
    override suspend fun deleteMemoryItem(id: String) {}
    override suspend fun addMemoryEvidence(evidence: List<com.assistant.domain.learning.MemoryEvidence>) {}
    override suspend fun getEvidenceForMemoryItem(memoryItemId: String) = emptyList<com.assistant.domain.learning.MemoryEvidence>()
    override fun getReviewCardsFlow(): Flow<List<com.assistant.domain.learning.ReviewCard>> = MutableStateFlow(emptyList())
    override suspend fun getDueReviewCards(nowMs: Long) = emptyList<com.assistant.domain.learning.ReviewCard>()
    override suspend fun saveReviewCard(card: com.assistant.domain.learning.ReviewCard) {}
    override suspend fun deleteReviewCard(id: String) {}
    override suspend fun updateAssessmentFeedback(assessmentId: String, quality: com.assistant.domain.learning.EvidenceQuality) {}
    override suspend fun dismissSkill(skillId: String, nowMs: Long) = Unit
    override suspend fun restoreSkill(skillId: String) = Unit
    override suspend fun clearAll() {}
}

class InMemoryStoryRepository : com.assistant.domain.story.StoryRepository {
    val stories = MutableStateFlow<Map<String, com.assistant.domain.story.Story>>(emptyMap())
    val deleted = mutableListOf<String>()

    override fun observeStories(): Flow<List<com.assistant.domain.story.Story>> =
        stories.map { it.values.sortedByDescending { s -> s.updatedAt } }
    override fun observeStory(id: String): Flow<com.assistant.domain.story.Story?> = stories.map { it[id] }
    override suspend fun getStory(id: String) = stories.value[id]
    override suspend fun saveStory(story: com.assistant.domain.story.Story) { stories.value = stories.value + (story.id to story) }
    override suspend fun deleteStory(id: String) {
        deleted += id
        stories.value = stories.value - id
    }
}

/** A user profile whose "About your English" names [nativeLanguage] (P3.1 preferences). */
fun userProfileWithNativeLanguage(nativeLanguage: String?) = UserProfile(
    name = "Test",
    goals = "",
    preferencesJson = com.assistant.domain.profile.ProfilePreferences.withCommunicationProfile(
        "{}", com.assistant.domain.profile.CommunicationProfile().withNativeLanguage(nativeLanguage)
    )
)

/** A small valid language profile for [code], with one tendency of each check kind. */
fun testLanguageProfile(code: String = "te") = com.assistant.domain.lens.LanguageProfile(
    id = "lens_$code", languageCode = code, version = "1.0.0", about = "Common patterns, not a description of you.",
    tendencies = listOf(
        com.assistant.domain.lens.TendencyCheck.RHYTHM to null,
        com.assistant.domain.lens.TendencyCheck.READ_ALOUD to "read_aloud_th",
        com.assistant.domain.lens.TendencyCheck.AI_LANGUAGE to null,
        com.assistant.domain.lens.TendencyCheck.EXPLAINED_ONLY to null
    ).map { (check, readAloudId) ->
        com.assistant.domain.lens.LanguageTendency(
            id = check.name.lowercase(), title = check.name, description = "What it is.",
            whyItMatters = "May make some words harder to understand.", check = check, drill = "Practise it.",
            readAloudId = readAloudId,
            relatedDimensions = if (check == com.assistant.domain.lens.TendencyCheck.AI_LANGUAGE) listOf("grammar") else emptyList(),
            sources = listOf("Author, A. (2006). A paper.")
        )
    }
)

class FakeLanguageProfileRepository(
    private val profiles: Map<String, com.assistant.domain.lens.LanguageProfile> = mapOf("te" to testLanguageProfile("te"))
) : com.assistant.domain.lens.LanguageProfileRepository {
    override suspend fun profileFor(languageCode: String) = profiles[languageCode]
}

/** In-memory [com.assistant.domain.learning.RecommendationChoiceRepository] for ViewModel tests. */
class InMemoryRecommendationChoices(
    initial: List<com.assistant.domain.learning.RecommendationChoice> = emptyList()
) : com.assistant.domain.learning.RecommendationChoiceRepository {
    val choices = MutableStateFlow(initial)
    override fun observe(): Flow<List<com.assistant.domain.learning.RecommendationChoice>> = choices
    override suspend fun record(choice: com.assistant.domain.learning.RecommendationChoice) { choices.value = choices.value + choice }
    override suspend fun remove(id: String) { choices.value = choices.value.filterNot { it.id == id } }
    override suspend fun clearAll() { choices.value = emptyList() }
}
