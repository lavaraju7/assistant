package com.assistant.di

import com.assistant.domain.common.AppDispatchers
import com.assistant.domain.learning.SkillIntake
import android.app.ActivityManager
import android.content.Context
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluateCommunicationUseCase
import com.assistant.domain.evaluation.EvaluationRepository
import com.assistant.domain.knowledge.IndexDocumentUseCase
import com.assistant.domain.knowledge.KnowledgeRepository
import com.assistant.domain.retrieval.RetrieveEvidenceUseCase
import com.assistant.domain.learning.LearningRepository
import com.assistant.domain.llm.EmbeddingEngine
import com.assistant.domain.llm.LlmEngine
import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.common.DevicePowerState
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.prompt.PromptBuilder
import com.assistant.domain.residency.DeviceProfile
import com.assistant.domain.residency.ManagedEngine
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.residency.ModelResolver
import com.assistant.domain.retrieval.KeywordSearch
import com.assistant.domain.session.SessionOrchestrator
import com.assistant.domain.session.SessionRepository
import com.assistant.engine.llm.LlamaEmbeddingEngine
import com.assistant.engine.llm.LiteRtLmEngine
import com.assistant.engine.speech.asr.SherpaAsrEngine
import com.assistant.residency.AndroidDevicePowerState
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import java.io.File
import javax.inject.Named
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object AppModule {

    /** Name of the app-wide scope for work that must outlive the screen that started it (F18). */
    const val APPLICATION_SCOPE = "applicationScope"
    const val DICTATION_DIR = "dictationDir"

    /**
     * Work started here keeps running when its screen closes, but not when the process dies. It is
     * never cancelled; each job handles its own errors (SupervisorJob keeps one failure local).
     */
    /** The one place the app's dispatchers are chosen (PRAGMA_FINDINGS G6). */
    @Provides
    @Singleton
    fun provideAppDispatchers(): AppDispatchers = AppDispatchers.platform()

    @Provides
    @Singleton
    fun provideDevicePowerState(impl: AndroidDevicePowerState): DevicePowerState = impl

    @Provides
    @Singleton
    @Named(APPLICATION_SCOPE)
    fun provideApplicationScope(dispatchers: AppDispatchers): CoroutineScope =
        CoroutineScope(SupervisorJob() + dispatchers.default)

    /** Where a dictation's temporary audio lives until it is transcribed; never part of a backup. */
    @Provides
    @Singleton
    @Named(DICTATION_DIR)
    fun provideDictationDirectory(@ApplicationContext context: Context): File = File(context.cacheDir, "dictation")

    @Provides
    @Singleton
    @Named("recordingsDir")
    fun provideRecordingsDirectory(@ApplicationContext context: Context): File {
        val dir = File(context.filesDir, "recordings")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    @Provides
    @Singleton
    fun provideDeviceProfile(@ApplicationContext context: Context): DeviceProfile {
        val actMan = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        actMan?.getMemoryInfo(memInfo)
        return DeviceProfile((memInfo.totalMem / (1024L * 1024L)).toInt())
    }

    @Provides
    @Singleton
    fun provideModelResidencyManager(
        deviceProfile: DeviceProfile,
        modelResolver: ModelResolver,
        liteRtLmEngine: LiteRtLmEngine,
        sherpaAsrEngine: SherpaAsrEngine,
        llamaEmbeddingEngine: LlamaEmbeddingEngine
    ): ModelResidencyManager {
        val engines = mapOf<ModelRole, ManagedEngine>(
            ModelRole.CHAT to liteRtLmEngine,
            ModelRole.CHAT_FALLBACK to liteRtLmEngine,
            ModelRole.ASR to sherpaAsrEngine,
            ModelRole.EMBEDDING to llamaEmbeddingEngine
        )

        return ModelResidencyManager(
            deviceProfile = deviceProfile,
            modelResolver = modelResolver,
            engines = engines
        )
    }

    @Provides
    @Singleton
    fun provideIndexDocumentUseCase(
        knowledgeRepository: KnowledgeRepository,
        embeddingEngine: EmbeddingEngine,
        modelRepository: ModelRepository,
        residencyManager: ModelResidencyManager
    ): IndexDocumentUseCase {
        return IndexDocumentUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = embeddingEngine,
            modelRepository = modelRepository,
            residencyManager = residencyManager
        )
    }

    @Provides
    @Singleton
    fun provideRetrieveEvidenceUseCase(
        knowledgeRepository: KnowledgeRepository,
        embeddingEngine: EmbeddingEngine,
        modelRepository: ModelRepository,
        keywordSearch: KeywordSearch,
        residencyManager: ModelResidencyManager
    ): RetrieveEvidenceUseCase {
        return RetrieveEvidenceUseCase(
            knowledgeRepository = knowledgeRepository,
            embeddingEngine = embeddingEngine,
            modelRepository = modelRepository,
            keywordSearch = keywordSearch,
            residencyManager = residencyManager
        )
    }

    @Provides
    @Singleton
    fun provideSessionOrchestrator(
        sessionRepository: SessionRepository,
        profileRepository: UserProfileRepository,
        residencyManager: ModelResidencyManager,
        llmEngine: LlmEngine,
        retrieveEvidenceUseCase: RetrieveEvidenceUseCase,
        coachingPackRepository: CoachingPackRepository,
        learningRepository: LearningRepository
    ): SessionOrchestrator {
        return SessionOrchestrator(
            sessionRepository = sessionRepository,
            profileRepository = profileRepository,
            residencyManager = residencyManager,
            llmEngine = llmEngine,
            promptBuilder = PromptBuilder(),
            retrieveEvidenceUseCase = retrieveEvidenceUseCase,
            coachingPackRepository = coachingPackRepository,
            profileSource = com.assistant.domain.learning.LearnedProfileSource(learningRepository)
        )
    }

    @Provides
    @Singleton
    fun provideEvaluateCommunicationUseCase(
        llmEngine: LlmEngine,
        coachingPackRepository: CoachingPackRepository,
        evaluationRepository: EvaluationRepository,
        modelRepository: ModelRepository,
        residencyManager: ModelResidencyManager,
        skillIntake: SkillIntake
    ): EvaluateCommunicationUseCase {
        return EvaluateCommunicationUseCase(
            llmEngine = llmEngine,
            coachingPackRepository = coachingPackRepository,
            evaluationRepository = evaluationRepository,
            modelRepository = modelRepository,
            residencyManager = residencyManager,
            skillIntake = skillIntake
        )
    }

    @Provides
    @Singleton
    fun provideSkillIntake(learningRepository: LearningRepository): SkillIntake =
        SkillIntake(learningRepository)

    @Provides
    @Singleton
    fun provideLoadBaselineUseCase(
        recordingRepository: com.assistant.domain.speech.RecordingRepository,
        evaluationRepository: com.assistant.domain.evaluation.EvaluationRepository
    ): com.assistant.domain.baseline.LoadBaselineUseCase =
        com.assistant.domain.baseline.LoadBaselineUseCase(recordingRepository, evaluationRepository)

    @Provides
    @Singleton
    fun provideLoadAttemptComparisonUseCase(
        recordingRepository: com.assistant.domain.speech.RecordingRepository,
        evaluationRepository: com.assistant.domain.evaluation.EvaluationRepository,
        sessionRepository: com.assistant.domain.session.SessionRepository
    ): com.assistant.domain.attempt.LoadAttemptComparisonUseCase =
        com.assistant.domain.attempt.LoadAttemptComparisonUseCase(recordingRepository, evaluationRepository, sessionRepository)

    @Provides
    @Singleton
    fun provideLoadRecentAttemptsUseCase(
        recordingRepository: com.assistant.domain.speech.RecordingRepository,
        evaluationRepository: com.assistant.domain.evaluation.EvaluationRepository,
        sessionRepository: com.assistant.domain.session.SessionRepository
    ): com.assistant.domain.attempt.LoadRecentAttemptsUseCase =
        com.assistant.domain.attempt.LoadRecentAttemptsUseCase(recordingRepository, evaluationRepository, sessionRepository)

    @Provides
    @Singleton
    fun provideLoadStoryTellingsUseCase(
        recordingRepository: com.assistant.domain.speech.RecordingRepository,
        evaluationRepository: com.assistant.domain.evaluation.EvaluationRepository
    ): com.assistant.domain.story.LoadStoryTellingsUseCase =
        com.assistant.domain.story.LoadStoryTellingsUseCase(recordingRepository, evaluationRepository)

    @Provides
    @Singleton
    fun provideLoadWeaknessPlanUseCase(
        loadBaseline: com.assistant.domain.baseline.LoadBaselineUseCase,
        recordingRepository: com.assistant.domain.speech.RecordingRepository,
        learningRepository: LearningRepository,
        profileRepository: com.assistant.domain.profile.UserProfileRepository
    ): com.assistant.domain.plan.LoadWeaknessPlanUseCase =
        com.assistant.domain.plan.LoadWeaknessPlanUseCase(loadBaseline, recordingRepository, learningRepository) {
            com.assistant.domain.profile.ProfilePreferences.speakingTargets(profileRepository.getProfile()?.preferencesJson ?: "{}")
        }

    @Provides
    @Singleton
    fun provideLoadLensUseCase(
        recordingRepository: com.assistant.domain.speech.RecordingRepository,
        profileRepository: com.assistant.domain.lens.LanguageProfileRepository
    ): com.assistant.domain.lens.LoadLensUseCase =
        com.assistant.domain.lens.LoadLensUseCase(recordingRepository, profileRepository)

    @Provides
    @Singleton
    fun provideLearningInsightsUseCase(
        learningRepository: LearningRepository,
        sessionRepository: SessionRepository,
        recordingRepository: com.assistant.domain.speech.RecordingRepository
    ): com.assistant.domain.learning.adaptive.LearningInsightsUseCase =
        com.assistant.domain.learning.adaptive.LearningInsightsUseCase(
            learningRepository, sessionRepository, recordingRepository
        )
}
