package com.assistant.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A skill the user dismissed from "what the app has noticed" (PLAN.md U5c, decision 114). Kept apart
 * from `skill` because skills are rewritten whenever they are recomputed, and a rewrite must not
 * undo the user's choice. No foreign key: the choice outlives a skill row that is deleted and recreated.
 */
@Entity(tableName = "dismissed_skill")
data class DismissedSkillEntity(
    @PrimaryKey
    @ColumnInfo(name = "skill_id")
    val skillId: String,
    @ColumnInfo(name = "dismissed_at")
    val dismissedAt: Long
)
