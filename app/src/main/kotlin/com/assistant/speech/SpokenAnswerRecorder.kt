package com.assistant.speech

import com.assistant.domain.model.ModelRepository
import com.assistant.domain.model.ModelRole
import com.assistant.domain.model.ModelStatus
import com.assistant.domain.profile.UserProfile
import com.assistant.domain.profile.UserProfileRepository
import com.assistant.domain.residency.ModelResidencyManager
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.ForcedAlignmentEngine
import com.assistant.domain.speech.RecordingRepository
import com.assistant.domain.speech.RecordingTarget
import com.assistant.domain.speech.SpeechSettingsRepository
import com.assistant.domain.speech.VadEngine
import com.assistant.domain.speech.live.LiveCoachLevel
import com.assistant.domain.speech.live.LiveCoachSession
import com.assistant.domain.speech.live.LiveNudge
import com.assistant.domain.speech.live.SyllableRateEstimator
import com.assistant.engine.speech.audio.AudioStorageCipher
import com.assistant.feature.practice.PreferenceJsonHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Named

/** A finished spoken answer, before transcription. */
data class SpokenAnswerRecording(val uri: String, val durationMs: Long, val nudges: List<LiveNudge>)

/**
 * Spoken answers in interviews (P2.5 Task 8, IS7): record, optionally coach live, then run the
 * shared [SpeechAnalysisPipeline]. An interface so the interview view model can be tested
 * without audio hardware.
 */
interface SpokenAnswerInput {
    /** Whether a speech recognition model is installed; without one there is no transcript. */
    suspend fun canTranscribe(): Boolean

    /** The recording consent given once for Speaking practice (F5.1), shared here. */
    suspend fun hasConsent(): Boolean

    suspend fun grantConsent()

    /**
     * Records until [stop] is called (the caller then cancels this call). Frames go through the
     * live coach when [liveCoach] is on and a voice-activity model is installed.
     */
    suspend fun record(liveCoach: Boolean, onNudge: (LiveNudge) -> Unit, onElapsedMs: (Long) -> Unit)

    suspend fun stop(): SpokenAnswerRecording

    /** Transcribes and measures [recording], saving it with the interview session. */
    suspend fun transcribe(
        recording: SpokenAnswerRecording,
        sessionId: String,
        onProgress: (String) -> Unit
    ): SpeechAnalysisPipeline.Result
}

class SpokenAnswerRecorder @Inject constructor(
    private val audioRecorder: AudioRecorder,
    @Named("recordingsDir") private val recordingsDir: File,
    private val profileRepository: UserProfileRepository,
    private val vadEngine: VadEngine,
    private val modelRepository: ModelRepository,
    private val recordingRepository: RecordingRepository,
    private val speechSettingsRepository: SpeechSettingsRepository,
    private val residencyManager: ModelResidencyManager,
    audioCipher: AudioStorageCipher,
    asrEngine: AsrEngine,
    alignmentEngine: ForcedAlignmentEngine
) : SpokenAnswerInput {

    private val pipeline = SpeechAnalysisPipeline(
        audioCipher, vadEngine, asrEngine, modelRepository, recordingRepository, speechSettingsRepository, alignmentEngine
    )

    private var liveCoach: LiveCoachSession? = null

    override suspend fun canTranscribe(): Boolean = installed(ModelRole.ASR)

    override suspend fun hasConsent(): Boolean {
        val profile = profileRepository.getProfile() ?: return false
        return PreferenceJsonHelper.getBoolean(profile.preferencesJson, CONSENT_KEY, false)
    }

    override suspend fun grantConsent() {
        val current = profileRepository.getProfile() ?: UserProfile(name = "", goals = "")
        profileRepository.saveProfile(
            current.copy(
                preferencesJson = PreferenceJsonHelper.setBoolean(current.preferencesJson, CONSENT_KEY, true),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    override suspend fun record(liveCoach: Boolean, onNudge: (LiveNudge) -> Unit, onElapsedMs: (Long) -> Unit) {
        if (!recordingsDir.exists()) recordingsDir.mkdirs()
        val file = File(recordingsDir, "rec_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(8)}.encwav")
        val coach = if (liveCoach) prepareLiveCoach() else null
        this.liveCoach = coach
        val frames = audioRecorder.start(RecordingTarget(id = UUID.randomUUID().toString(), outputUri = file.absolutePath))
        if (coach == null) {
            frames.collect { onElapsedMs(it.timestampMs) }
        } else {
            vadEngine.activity(frames)
                .map { act -> act.frame.timestampMs to coach.accept(act.frame.samples, act.frame.timestampMs, act.isSpeech) }
                .flowOn(Dispatchers.Default)
                .collect { (elapsed, nudge) ->
                    onElapsedMs(elapsed)
                    nudge?.let(onNudge)
                }
        }
    }

    override suspend fun stop(): SpokenAnswerRecording {
        val info = audioRecorder.stop()
        val nudges = liveCoach?.nudges.orEmpty()
        liveCoach = null
        return SpokenAnswerRecording(info.uri, info.durationMs, nudges)
    }

    override suspend fun transcribe(
        recording: SpokenAnswerRecording,
        sessionId: String,
        onProgress: (String) -> Unit
    ): SpeechAnalysisPipeline.Result {
        val run: suspend () -> SpeechAnalysisPipeline.Result = {
            pipeline.analyse(recording.uri, recording.durationMs, recording.nudges, onProgress) { _, _, _ -> sessionId }
        }
        // Through the residency manager, so a chat model that cannot share memory with Whisper is
        // unloaded first; the next question reloads it (decision 67).
        return if (canTranscribe()) residencyManager.withModel(ModelRole.ASR, run) else run()
    }

    /** As in Speaking practice (LC4, LC8): needs a voice-activity model; the level comes from settings. */
    private suspend fun prepareLiveCoach(): LiveCoachSession? {
        if (!installed(ModelRole.VAD)) return null
        val level = speechSettingsRepository.getLiveCoachLevel().takeIf { it != LiveCoachLevel.OFF } ?: LiveCoachLevel.GENTLE
        val p90s = recordingRepository.getAllSpeechReports().mapNotNull { it.syllableRateP90 }.reversed()
        return LiveCoachSession(level, SyllableRateEstimator.personalThreshold(p90s))
    }

    private suspend fun installed(role: ModelRole): Boolean =
        modelRepository.getInstalledModelsByRole(role).any { it.status == ModelStatus.INSTALLED }

    private companion object {
        const val CONSENT_KEY = "recordingConsent"
    }
}
