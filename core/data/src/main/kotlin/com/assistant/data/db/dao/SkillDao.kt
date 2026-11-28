package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.assistant.data.db.entity.SkillEntity
import com.assistant.data.db.entity.SkillObservationEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SkillDao {

    @Upsert
    suspend fun upsertSkill(skill: SkillEntity)

    @Upsert
    suspend fun upsertSkills(skills: List<SkillEntity>)

    @Query("SELECT * FROM skill ORDER BY category ASC, name ASC")
    fun getSkillsFlow(): Flow<List<SkillEntity>>

    @Query("SELECT * FROM skill WHERE id = :id")
    fun getSkillFlow(id: String): Flow<SkillEntity?>

    @Query("SELECT * FROM skill WHERE id = :id")
    suspend fun getSkill(id: String): SkillEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservations(observations: List<SkillObservationEntity>)

    @Query("SELECT * FROM skill_observation WHERE skill_id = :skillId ORDER BY timestamp ASC")
    suspend fun getObservationsForSkill(skillId: String): List<SkillObservationEntity>

    @Query("SELECT * FROM skill_observation ORDER BY timestamp ASC")
    suspend fun getAllObservations(): List<SkillObservationEntity>

    @Query("DELETE FROM skill WHERE id = :id")
    suspend fun deleteSkill(id: String)

    @Query("DELETE FROM skill")
    suspend fun clearAllSkills()

    @Query("DELETE FROM skill_observation")
    suspend fun clearAllObservations()
}
