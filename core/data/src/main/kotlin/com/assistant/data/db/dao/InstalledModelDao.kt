package com.assistant.data.db.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.assistant.data.db.entity.InstalledModelEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface InstalledModelDao {
    @Query("SELECT * FROM installed_model ORDER BY display_name ASC")
    fun getAllModelsFlow(): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_model WHERE id = :id LIMIT 1")
    fun getModelFlow(id: String): Flow<InstalledModelEntity?>

    @Query("SELECT * FROM installed_model WHERE id = :id LIMIT 1")
    suspend fun getModel(id: String): InstalledModelEntity?

    @Query("SELECT * FROM installed_model WHERE role = :role")
    fun getModelsByRoleFlow(role: String): Flow<List<InstalledModelEntity>>

    @Query("SELECT * FROM installed_model WHERE role = :role")
    suspend fun getModelsByRole(role: String): List<InstalledModelEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertModel(model: InstalledModelEntity)

    @Query("DELETE FROM installed_model WHERE id = :id")
    suspend fun deleteModel(id: String): Int

    @Query("DELETE FROM installed_model")
    suspend fun deleteAll(): Int
}
