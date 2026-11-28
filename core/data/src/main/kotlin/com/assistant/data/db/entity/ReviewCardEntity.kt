package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Storage entity for spaced repetition Leitner review cards (F10.2).
 */
@Entity(
    tableName = "review_card",
    foreignKeys = [
        ForeignKey(
            entity = SkillEntity::class,
            parentColumns = ["id"],
            childColumns = ["skill_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index("skill_id"),
        Index("next_review_due")
    ]
)
data class ReviewCardEntity(
    @PrimaryKey
    val id: String,
    @ColumnInfo(name = "skill_id")
    val skillId: String,
    val topic: String? = null,
    val box: Int,
    @ColumnInfo(name = "next_review_due")
    val nextReviewDue: Long,
    @ColumnInfo(name = "last_reviewed_at")
    val lastReviewedAt: Long? = null,
    @ColumnInfo(name = "consecutive_successes")
    val consecutiveSuccesses: Int = 0
)
