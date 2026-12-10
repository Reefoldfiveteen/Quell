package com.reefx.quell.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [BackgroundPolicyEntity::class, ActionLogEntity::class],
    version = 1,
    exportSchema = false
)
abstract class SysPulseDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        @Volatile
        private var INSTANCE: SysPulseDatabase? = null

        fun getInstance(context: Context): SysPulseDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    SysPulseDatabase::class.java,
                    "syspulse_manager.db"
                ).fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
