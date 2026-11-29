package com.example.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SessionEntity::class,
        MessageEntity::class,
        AiProviderEntity::class,
        InstalledSkillEntity::class,
        SkillLogEntity::class,
        McpServerEntity::class,
        McpHistoryEntity::class,
        SecurityReportEntity::class,
        VoiceHistoryEntity::class
    ],
    version = 1,
    exportSchema = false
)
abstract class MEndDatabase : RoomDatabase() {
    abstract fun sessionDao(): SessionDao
    abstract fun providerDao(): ProviderDao
    abstract fun skillDao(): SkillDao
    abstract fun mcpDao(): McpDao
    abstract fun securityReportDao(): SecurityReportDao
    abstract fun voiceHistoryDao(): VoiceHistoryDao

    companion object {
        @Volatile
        private var instance: MEndDatabase? = null

        fun getInstance(context: Context): MEndDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    MEndDatabase::class.java,
                    "m_end_workstation.db"
                ).build().also { instance = it }
            }
        }
    }
}
