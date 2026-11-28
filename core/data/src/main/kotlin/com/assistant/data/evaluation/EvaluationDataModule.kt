package com.assistant.data.evaluation

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import com.assistant.data.db.dao.AssessmentDao
import com.assistant.data.speech.speechPreferencesDataStore
import com.assistant.domain.evaluation.CoachingPackRepository
import com.assistant.domain.evaluation.EvaluationRepository
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import java.io.File
import javax.inject.Named
import javax.inject.Singleton

object CoachingPackRepositoryFactory {
    fun create(context: Context): CoachingPackRepository {
        val packsDir = File(context.filesDir, "packs").apply {
            if (!exists()) mkdirs()
        }
        return CoachingPackRepositoryImpl(
            context = context,
            dataStore = context.speechPreferencesDataStore,
            packsDir = packsDir
        )
    }
}

@Module
@InstallIn(SingletonComponent::class)
object EvaluationDataModule {

    @Provides
    @Named("packsDir")
    @Singleton
    fun providePacksDir(
        @ApplicationContext context: Context
    ): File {
        val dir = File(context.filesDir, "packs")
        if (!dir.exists()) {
            dir.mkdirs()
        }
        return dir
    }

    @Provides
    @Singleton
    fun provideCoachingPackRepository(
        @ApplicationContext context: Context,
        dataStore: DataStore<Preferences>,
        @Named("packsDir") packsDir: File
    ): CoachingPackRepository {
        return CoachingPackRepositoryImpl(
            context = context,
            dataStore = dataStore,
            packsDir = packsDir
        )
    }

    @Provides
    @Singleton
    fun provideEvaluationRepository(
        assessmentDao: AssessmentDao
    ): EvaluationRepository {
        return EvaluationRepositoryImpl(assessmentDao)
    }
}
