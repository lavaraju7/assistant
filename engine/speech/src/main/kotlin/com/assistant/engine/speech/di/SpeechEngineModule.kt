package com.assistant.engine.speech.di

import com.assistant.domain.profile.EncryptedAudioHelper
import com.assistant.domain.speech.AsrEngine
import com.assistant.domain.speech.AudioPlayer
import com.assistant.domain.speech.AudioRecorder
import com.assistant.domain.speech.TtsEngine
import com.assistant.domain.speech.VadEngine
import com.assistant.engine.speech.asr.SherpaAsrEngine
import com.assistant.engine.speech.audio.AudioPlayerImpl
import com.assistant.engine.speech.audio.AudioRecorderImpl
import com.assistant.engine.speech.audio.EncryptedAudioHelperImpl
import com.assistant.engine.speech.tts.PlatformTtsEngine
import com.assistant.engine.speech.vad.SherpaVadEngine
import dagger.Binds
import dagger.Module
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
abstract class SpeechEngineModule {

    @Binds
    @Singleton
    abstract fun bindAudioRecorder(impl: AudioRecorderImpl): AudioRecorder

    @Binds
    @Singleton
    abstract fun bindVadEngine(impl: SherpaVadEngine): VadEngine

    @Binds
    @Singleton
    abstract fun bindAsrEngine(impl: SherpaAsrEngine): AsrEngine

    @Binds
    @Singleton
    abstract fun bindForcedAlignmentEngine(
        impl: com.assistant.engine.speech.align.SherpaForcedAligner
    ): com.assistant.domain.speech.ForcedAlignmentEngine

    @Binds
    @Singleton
    abstract fun bindAudioPlayer(impl: AudioPlayerImpl): AudioPlayer

    @Binds
    @Singleton
    abstract fun bindTtsEngine(impl: PlatformTtsEngine): TtsEngine

    @Binds
    @Singleton
    abstract fun bindEncryptedAudioHelper(impl: EncryptedAudioHelperImpl): EncryptedAudioHelper
}
