package com.reefx.quell.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "background_policies")
data class BackgroundPolicyEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val restrictBackground: Boolean = true,
    val blockBootAutoStart: Boolean = true,
    val deepSleepBucket: Boolean = true,
    val executionMethod: String = "STANDARD",
    val updatedAt: Long = System.currentTimeMillis(),
    val sweepCount: Int = 0
)

@Entity(tableName = "action_logs")
data class ActionLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val timestamp: Long = System.currentTimeMillis(),
    val packageName: String,
    val actionType: String,
    val summary: String,
    val success: Boolean
)
