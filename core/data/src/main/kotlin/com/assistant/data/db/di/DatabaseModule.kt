package com.assistant.data.db.di

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import com.assistant.data.db.AppDatabase
import com.assistant.data.db.dao.AssessmentDao
import com.assistant.data.db.dao.ChunkDao
import com.assistant.data.db.dao.DocumentDao
import com.assistant.data.db.dao.ExerciseAttemptDao
import com.assistant.data.db.dao.InstalledModelDao
import com.assistant.data.db.dao.LearningPreferenceDao
import com.assistant.data.db.dao.RecommendationChoiceDao
import com.assistant.data.db.dao.MemoryDao
import com.assistant.data.db.dao.RecordingDao
import com.assistant.data.db.dao.ReviewCardDao
import com.assistant.data.db.dao.SessionDao
import com.assistant.data.db.dao.SkillDao
import com.assistant.data.db.dao.SpeechObservationDao
import com.assistant.data.db.dao.SpeechReportDao
import com.assistant.data.db.dao.StoryDao
import com.assistant.data.db.dao.TranscriptWordDao
import com.assistant.data.db.dao.TurnDao
import com.assistant.data.db.dao.UserProfileDao
import com.assistant.data.db.security.DatabaseKeyManager
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideAppDatabase(
        @ApplicationContext context: Context,
        databaseKeyManager: DatabaseKeyManager
    ): AppDatabase {
        System.loadLibrary("sqlcipher")
        val passphrase = databaseKeyManager.getOrCreatePassphrase()
        val factory = SupportOpenHelperFactory(passphrase)

        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            AppDatabase.DATABASE_NAME
        )
            .openHelperFactory(factory)
            .addMigrations(
                AppDatabase.MIGRATION_1_2,
                AppDatabase.MIGRATION_2_3,
                AppDatabase.MIGRATION_3_4,
                AppDatabase.MIGRATION_4_5,
                AppDatabase.MIGRATION_5_6,
                AppDatabase.MIGRATION_6_7,
                AppDatabase.MIGRATION_7_8,
                AppDatabase.MIGRATION_8_9,
                AppDatabase.MIGRATION_9_10
            )
            .setJournalMode(RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
    }

    @Provides
    fun provideRecommendationChoiceDao(database: AppDatabase): RecommendationChoiceDao = database.recommendationChoiceDao()

    @Provides
    fun provideUserProfileDao(database: AppDatabase): UserProfileDao = database.userProfileDao()

    @Provides
    fun provideInstalledModelDao(database: AppDatabase): InstalledModelDao = database.installedModelDao()

    @Provides
    fun provideSessionDao(database: AppDatabase): SessionDao = database.sessionDao()

    @Provides
    fun provideTurnDao(database: AppDatabase): TurnDao = database.turnDao()

    @Provides
    fun provideRecordingDao(database: AppDatabase): RecordingDao = database.recordingDao()

    @Provides
    fun provideTranscriptWordDao(database: AppDatabase): TranscriptWordDao = database.transcriptWordDao()

    @Provides
    fun provideSpeechReportDao(database: AppDatabase): SpeechReportDao = database.speechReportDao()

    @Provides
    fun provideSpeechObservationDao(database: AppDatabase): SpeechObservationDao = database.speechObservationDao()

    @Provides
    fun provideAssessmentDao(database: AppDatabase): AssessmentDao = database.assessmentDao()

    @Provides
    fun provideDocumentDao(database: AppDatabase): DocumentDao = database.documentDao()

    @Provides
    fun provideChunkDao(database: AppDatabase): ChunkDao = database.chunkDao()

    @Provides
    fun provideSkillDao(database: AppDatabase): SkillDao = database.skillDao()

    @Provides
    fun provideMemoryDao(database: AppDatabase): MemoryDao = database.memoryDao()

    @Provides
    fun provideReviewCardDao(database: AppDatabase): ReviewCardDao = database.reviewCardDao()

    @Provides
    fun provideExerciseAttemptDao(database: AppDatabase): ExerciseAttemptDao = database.exerciseAttemptDao()

    @Provides
    fun provideStoryDao(database: AppDatabase): StoryDao = database.storyDao()

    @Provides
    fun provideLearningPreferenceDao(database: AppDatabase): LearningPreferenceDao = database.learningPreferenceDao()
}
