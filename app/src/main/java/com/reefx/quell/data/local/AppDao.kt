package com.reefx.quell.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM background_policies ORDER BY updatedAt DESC")
    fun observePolicies(): Flow<List<BackgroundPolicyEntity>>

    @Query("SELECT * FROM background_policies WHERE restrictBackground = 1")
    suspend fun getRestrictedPolicies(): List<BackgroundPolicyEntity>

    @Query("SELECT * FROM background_policies WHERE packageName = :packageName LIMIT 1")
    suspend fun getPolicy(packageName: String): BackgroundPolicyEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPolicy(policy: BackgroundPolicyEntity)

    @Query("DELETE FROM background_policies WHERE packageName = :packageName")
    suspend fun deletePolicy(packageName: String)

    @Query("UPDATE background_policies SET sweepCount = sweepCount + 1, updatedAt = :timestamp WHERE packageName = :packageName")
    suspend fun incrementSweepCount(packageName: String, timestamp: Long)

    @Query("SELECT * FROM action_logs ORDER BY timestamp DESC LIMIT 50")
    fun observeRecentLogs(): Flow<List<ActionLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: ActionLogEntity)

    @Query("DELETE FROM action_logs")
    suspend fun clearLogs()
}
