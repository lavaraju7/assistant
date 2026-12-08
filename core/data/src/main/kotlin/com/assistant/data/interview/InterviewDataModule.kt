package com.assistant.data.interview

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.assistant.domain.interview.InterviewPreferencesRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

private val Context.interviewPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(name = "interview_settings")

@Module
@InstallIn(SingletonComponent::class)
object InterviewDataModule {

    // The DataStore is not bound on its own: SpeechDataModule already binds the unqualified
    // DataStore<Preferences>, so this one stays private to the repository.
    @Provides
    @Singleton
    fun provideInterviewPreferencesRepository(
        @ApplicationContext context: Context
    ): InterviewPreferencesRepository {
        return InterviewPreferencesRepositoryImpl(context.interviewPreferencesDataStore)
    }
}
