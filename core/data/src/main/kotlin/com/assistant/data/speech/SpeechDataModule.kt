package com.assistant.data.speech

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.assistant.domain.speech.SpeechSettingsRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

internal val Context.speechPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "speech_settings")

object SpeechSettingsRepositoryFactory {
    fun create(context: Context): SpeechSettingsRepository {
        return SpeechSettingsRepositoryImpl(context.speechPreferencesDataStore)
    }
}

@Module
@InstallIn(SingletonComponent::class)
object SpeechDataModule {

    @Provides
    @Singleton
    fun provideSpeechDataStore(
        @ApplicationContext context: Context
    ): DataStore<Preferences> {
        return context.speechPreferencesDataStore
    }

    @Provides
    @Singleton
    fun provideSpeechSettingsRepository(
        dataStore: DataStore<Preferences>
    ): SpeechSettingsRepository {
        return SpeechSettingsRepositoryImpl(dataStore)
    }

    @Provides
    @Singleton
    fun provideRecordingRepository(
        @ApplicationContext context: Context,
        recordingDao: com.assistant.data.db.dao.RecordingDao,
        transcriptWordDao: com.assistant.data.db.dao.TranscriptWordDao,
        speechReportDao: com.assistant.data.db.dao.SpeechReportDao,
        speechObservationDao: com.assistant.data.db.dao.SpeechObservationDao
    ): com.assistant.domain.speech.RecordingRepository {
        return RecordingRepositoryImpl(
            context = context,
            recordingDao = recordingDao,
            transcriptWordDao = transcriptWordDao,
            speechReportDao = speechReportDao,
            speechObservationDao = speechObservationDao
        )
    }
}
