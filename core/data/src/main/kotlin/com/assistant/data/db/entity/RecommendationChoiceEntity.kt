package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * What the user did with a recommendation or a plan item (PLAN.md U6, decision 115): set it aside,
 * moved it, skipped it or started it. No foreign key: the activities are in the catalogue, not the database.
 */
@Entity(tableName = "recommendation_choice", indices = [Index("at")])
data class RecommendationChoiceEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "activity_id") val activityId: String,
    val kind: String,
    val at: Long,
    @ColumnInfo(name = "reason_key") val reasonKey: String
)
