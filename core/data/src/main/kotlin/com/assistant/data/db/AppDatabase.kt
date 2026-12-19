package com.assistant.data.db

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.assistant.data.db.dao.AssessmentDao
import com.assistant.data.db.dao.ChunkDao
import com.assistant.data.db.dao.DocumentDao
import com.assistant.data.db.dao.ExerciseAttemptDao
import com.assistant.data.db.dao.InstalledModelDao
import com.assistant.data.db.dao.LearningPreferenceDao
import com.assistant.data.db.dao.MemoryDao
import com.assistant.data.db.dao.RecordingDao
import com.assistant.data.db.dao.ReviewCardDao
import com.assistant.data.db.dao.SessionDao
import com.assistant.data.db.dao.SkillDao
import com.assistant.data.db.dao.SpeechObservationDao
import com.assistant.data.db.dao.SpeechReportDao
import com.assistant.data.db.dao.RecommendationChoiceDao
import com.assistant.data.db.dao.StoryDao
import com.assistant.data.db.dao.TranscriptWordDao
import com.assistant.data.db.dao.TurnDao
import com.assistant.data.db.dao.UserProfileDao
import com.assistant.data.db.entity.AssessmentEntity
import com.assistant.data.db.entity.ChunkEntity
import com.assistant.data.db.entity.ChunkFtsEntity
import com.assistant.data.db.entity.DismissedSkillEntity
import com.assistant.data.db.entity.RecommendationChoiceEntity
import com.assistant.data.db.entity.DocumentEntity
import com.assistant.data.db.entity.ExerciseAttemptEntity
import com.assistant.data.db.entity.InstalledModelEntity
import com.assistant.data.db.entity.LearningTrackPreferenceEntity
import com.assistant.data.db.entity.MemoryEvidenceEntity
import com.assistant.data.db.entity.MemoryItemEntity
import com.assistant.data.db.entity.RecordingEntity
import com.assistant.data.db.entity.ReviewCardEntity
import com.assistant.data.db.entity.SessionEntity
import com.assistant.data.db.entity.SkillEntity
import com.assistant.data.db.entity.SkillObservationEntity
import com.assistant.data.db.entity.SpeechObservationEntity
import com.assistant.data.db.entity.SpeechReportEntity
import com.assistant.data.db.entity.StoryEntity
import com.assistant.data.db.entity.TranscriptWordEntity
import com.assistant.data.db.entity.TurnEntity
import com.assistant.data.db.entity.UserProfileEntity

@Database(
    entities = [
        UserProfileEntity::class,
        InstalledModelEntity::class,
        SessionEntity::class,
        TurnEntity::class,
        RecordingEntity::class,
        TranscriptWordEntity::class,
        SpeechReportEntity::class,
        SpeechObservationEntity::class,
        AssessmentEntity::class,
        DocumentEntity::class,
        ChunkEntity::class,
        ChunkFtsEntity::class,
        SkillEntity::class,
        SkillObservationEntity::class,
        MemoryItemEntity::class,
        MemoryEvidenceEntity::class,
        ReviewCardEntity::class,
        ExerciseAttemptEntity::class,
        LearningTrackPreferenceEntity::class,
        StoryEntity::class,
        DismissedSkillEntity::class,
        RecommendationChoiceEntity::class
    ],
    version = AppDatabase.SCHEMA_VERSION,
    exportSchema = true
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun userProfileDao(): UserProfileDao
    abstract fun installedModelDao(): InstalledModelDao
    abstract fun sessionDao(): SessionDao
    abstract fun turnDao(): TurnDao
    abstract fun recordingDao(): RecordingDao
    abstract fun transcriptWordDao(): TranscriptWordDao
    abstract fun speechReportDao(): SpeechReportDao
    abstract fun speechObservationDao(): SpeechObservationDao
    abstract fun assessmentDao(): AssessmentDao
    abstract fun documentDao(): DocumentDao
    abstract fun chunkDao(): ChunkDao
    abstract fun skillDao(): SkillDao
    abstract fun memoryDao(): MemoryDao
    abstract fun reviewCardDao(): ReviewCardDao
    abstract fun exerciseAttemptDao(): ExerciseAttemptDao
    abstract fun learningPreferenceDao(): LearningPreferenceDao
    abstract fun storyDao(): StoryDao
    abstract fun recommendationChoiceDao(): RecommendationChoiceDao

    companion object {
        const val DATABASE_NAME = "assistant.db"

        /** The one place the schema version lives; exports record it too (F23). */
        const val SCHEMA_VERSION = 10

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `recording` (
                        `id` TEXT NOT NULL,
                        `path` TEXT NOT NULL,
                        `duration_ms` INTEGER NOT NULL,
                        `sample_rate` INTEGER NOT NULL,
                        `file_size_bytes` INTEGER NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `retention_deadline` INTEGER,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `transcript_word` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `recording_id` TEXT NOT NULL,
                        `word_index` INTEGER NOT NULL,
                        `text` TEXT NOT NULL,
                        `start_ms` INTEGER NOT NULL,
                        `end_ms` INTEGER NOT NULL,
                        `confidence` REAL,
                        FOREIGN KEY(`recording_id`) REFERENCES `recording`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_transcript_word_recording_id` ON `transcript_word` (`recording_id`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `speech_report` (
                        `id` TEXT NOT NULL,
                        `recording_id` TEXT NOT NULL,
                        `session_id` TEXT,
                        `metrics_json` TEXT NOT NULL,
                        `metrics_version` INTEGER NOT NULL,
                        `asr_model_id` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`recording_id`) REFERENCES `recording`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`session_id`) REFERENCES `session`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_speech_report_recording_id` ON `speech_report` (`recording_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_speech_report_session_id` ON `speech_report` (`session_id`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `speech_observation` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `report_id` TEXT NOT NULL,
                        `start_ms` INTEGER NOT NULL,
                        `end_ms` INTEGER NOT NULL,
                        `kind` TEXT NOT NULL,
                        `metric_key` TEXT NOT NULL,
                        `text` TEXT NOT NULL,
                        FOREIGN KEY(`report_id`) REFERENCES `speech_report`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_speech_observation_report_id` ON `speech_observation` (`report_id`)")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `assessment` (
                        `id` TEXT NOT NULL,
                        `turn_id` TEXT,
                        `recording_id` TEXT,
                        `session_id` TEXT,
                        `kind` TEXT NOT NULL,
                        `rubric_id` TEXT NOT NULL,
                        `rubric_version` TEXT NOT NULL,
                        `pack_id` TEXT NOT NULL,
                        `pack_version` TEXT NOT NULL,
                        `prompt_version` TEXT NOT NULL,
                        `model_id` TEXT NOT NULL,
                        `sampling_parameters` TEXT NOT NULL,
                        `evidence_json` TEXT NOT NULL,
                        `confidence` TEXT NOT NULL,
                        `report_json` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`turn_id`) REFERENCES `turn`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`recording_id`) REFERENCES `recording`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`session_id`) REFERENCES `session`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assessment_turn_id` ON `assessment` (`turn_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assessment_recording_id` ON `assessment` (`recording_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assessment_session_id` ON `assessment` (`session_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assessment_kind` ON `assessment` (`kind`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_assessment_created_at` ON `assessment` (`created_at`)")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `document` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `format` TEXT NOT NULL,
                        `path` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `failure_reason` TEXT,
                        `created_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `chunk` (
                        `row_id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `document_id` TEXT NOT NULL,
                        `chunk_index` INTEGER NOT NULL,
                        `section_title` TEXT,
                        `page` INTEGER,
                        `text` TEXT NOT NULL,
                        `embedding` BLOB NOT NULL,
                        `embedding_model_id` TEXT NOT NULL,
                        FOREIGN KEY(`document_id`) REFERENCES `document`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_chunk_document_id` ON `chunk` (`document_id`)")

                db.execSQL("""
                    CREATE VIRTUAL TABLE IF NOT EXISTS `chunk_fts` USING FTS4(`text` TEXT NOT NULL, content=`chunk`)
                """.trimIndent())
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `skill` (
                        `id` TEXT NOT NULL,
                        `category` TEXT NOT NULL,
                        `name` TEXT NOT NULL,
                        `level` REAL,
                        `is_provisional` INTEGER NOT NULL,
                        `observation_count` INTEGER NOT NULL,
                        `session_count` INTEGER NOT NULL,
                        `spread` REAL NOT NULL,
                        `trend` TEXT NOT NULL,
                        `last_assessed_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `skill_observation` (
                        `id` TEXT NOT NULL,
                        `skill_id` TEXT NOT NULL,
                        `session_id` TEXT NOT NULL,
                        `turn_id` TEXT,
                        `recording_id` TEXT,
                        `score` REAL NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `evidence` TEXT NOT NULL,
                        `is_positive` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`skill_id`) REFERENCES `skill`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`session_id`) REFERENCES `session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`turn_id`) REFERENCES `turn`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`recording_id`) REFERENCES `recording`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_skill_observation_skill_id` ON `skill_observation` (`skill_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_skill_observation_session_id` ON `skill_observation` (`session_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_skill_observation_turn_id` ON `skill_observation` (`turn_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_skill_observation_recording_id` ON `skill_observation` (`recording_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_skill_observation_timestamp` ON `skill_observation` (`timestamp`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `memory_item` (
                        `id` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `skill_id` TEXT,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_item_type` ON `memory_item` (`type`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_item_status` ON `memory_item` (`status`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_item_updated_at` ON `memory_item` (`updated_at`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `memory_evidence` (
                        `id` TEXT NOT NULL,
                        `memory_item_id` TEXT NOT NULL,
                        `session_id` TEXT NOT NULL,
                        `turn_id` TEXT,
                        `recording_id` TEXT,
                        `assessment_id` TEXT,
                        `excerpt` TEXT NOT NULL,
                        `timestamp` INTEGER NOT NULL,
                        `quality` TEXT NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`memory_item_id`) REFERENCES `memory_item`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`session_id`) REFERENCES `session`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE,
                        FOREIGN KEY(`turn_id`) REFERENCES `turn`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`recording_id`) REFERENCES `recording`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL,
                        FOREIGN KEY(`assessment_id`) REFERENCES `assessment`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_evidence_memory_item_id` ON `memory_evidence` (`memory_item_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_evidence_session_id` ON `memory_evidence` (`session_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_evidence_turn_id` ON `memory_evidence` (`turn_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_evidence_recording_id` ON `memory_evidence` (`recording_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_memory_evidence_assessment_id` ON `memory_evidence` (`assessment_id`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `review_card` (
                        `id` TEXT NOT NULL,
                        `skill_id` TEXT NOT NULL,
                        `topic` TEXT,
                        `box` INTEGER NOT NULL,
                        `next_review_due` INTEGER NOT NULL,
                        `last_reviewed_at` INTEGER,
                        `consecutive_successes` INTEGER NOT NULL,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`skill_id`) REFERENCES `skill`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_review_card_skill_id` ON `review_card` (`skill_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_review_card_next_review_due` ON `review_card` (`next_review_due`)")

                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `exercise_attempt` (
                        `id` TEXT NOT NULL,
                        `exercise_id` TEXT NOT NULL,
                        `session_id` TEXT,
                        `completed_at` INTEGER NOT NULL,
                        `score` REAL,
                        `notes` TEXT,
                        PRIMARY KEY(`id`),
                        FOREIGN KEY(`session_id`) REFERENCES `session`(`id`) ON UPDATE NO ACTION ON DELETE SET NULL
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_attempt_exercise_id` ON `exercise_attempt` (`exercise_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_attempt_session_id` ON `exercise_attempt` (`session_id`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_attempt_completed_at` ON `exercise_attempt` (`completed_at`)")
            }
        }

        /** M10 Task 2: learning track preferences. Adds a table only; no existing data changes. */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `learning_track_preference` (
                        `track` TEXT NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `weight_percent` INTEGER NOT NULL,
                        `objectives` TEXT NOT NULL,
                        `preferred_minutes` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        PRIMARY KEY(`track`)
                    )
                """.trimIndent())
            }
        }

        /** P2.6 Task 3: document metadata and measured quality, both nullable JSON (decision 75). */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `document` ADD COLUMN `metadata_json` TEXT")
                db.execSQL("ALTER TABLE `document` ADD COLUMN `quality_json` TEXT")
            }
        }

        /** P3.2: the story bank, and each telling's link to its story (SPEC.md CC6). */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `story` (
                        `id` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `type` TEXT NOT NULL,
                        `notes` TEXT NOT NULL,
                        `created_at` INTEGER NOT NULL,
                        `updated_at` INTEGER NOT NULL,
                        `archived` INTEGER NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_story_updated_at` ON `story` (`updated_at`)")
                db.execSQL("ALTER TABLE `exercise_attempt` ADD COLUMN `story_id` TEXT")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_exercise_attempt_story_id` ON `exercise_attempt` (`story_id`)")
            }
        }

        /** U5c: skills the user dismissed from "what the app has noticed" (decision 114). */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `dismissed_skill` (
                        `skill_id` TEXT NOT NULL,
                        `dismissed_at` INTEGER NOT NULL,
                        PRIMARY KEY(`skill_id`)
                    )
                """.trimIndent())
            }
        }

        /** U6: what the user did with a recommendation or a plan item (decision 115). */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("""
                    CREATE TABLE IF NOT EXISTS `recommendation_choice` (
                        `id` TEXT NOT NULL,
                        `activity_id` TEXT NOT NULL,
                        `kind` TEXT NOT NULL,
                        `at` INTEGER NOT NULL,
                        `reason_key` TEXT NOT NULL,
                        PRIMARY KEY(`id`)
                    )
                """.trimIndent())
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_recommendation_choice_at` ON `recommendation_choice` (`at`)")
            }
        }
    }
}
