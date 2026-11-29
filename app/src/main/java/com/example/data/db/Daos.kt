package com.example.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {
    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC")
    fun observeSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE id = :id LIMIT 1")
    suspend fun getSessionById(id: String): SessionEntity?

    @Query("SELECT * FROM sessions ORDER BY updatedAt DESC LIMIT 1")
    suspend fun getLatestSession(): SessionEntity?

    @Upsert
    suspend fun upsertSession(session: SessionEntity)

    @Query("UPDATE sessions SET title = :title, updatedAt = :updatedAt WHERE id = :id")
    suspend fun renameSession(id: String, title: String, updatedAt: Long)

    @Query("DELETE FROM sessions WHERE id = :id")
    suspend fun deleteSession(id: String)

    @Query("DELETE FROM sessions")
    suspend fun clearAllSessions()

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    fun observeMessages(sessionId: String): Flow<List<MessageEntity>>

    @Query("SELECT * FROM messages WHERE sessionId = :sessionId ORDER BY timestamp ASC")
    suspend fun getMessages(sessionId: String): List<MessageEntity>

    @Query("SELECT COUNT(*) FROM messages WHERE sessionId = :sessionId")
    suspend fun countMessages(sessionId: String): Int

    @Upsert
    suspend fun upsertMessage(message: MessageEntity)

    @Query("DELETE FROM messages WHERE sessionId = :sessionId AND timestamp >= :fromTimestamp")
    suspend fun deleteMessagesFrom(sessionId: String, fromTimestamp: Long)
}

@Dao
interface ProviderDao {
    @Query("SELECT * FROM ai_providers ORDER BY isBuiltIn DESC, isDefault DESC, name ASC")
    fun observeProviders(): Flow<List<AiProviderEntity>>

    @Query("SELECT * FROM ai_providers")
    suspend fun getAllProviders(): List<AiProviderEntity>

    @Query("SELECT * FROM ai_providers WHERE id = :id LIMIT 1")
    suspend fun getProvider(id: String): AiProviderEntity?

    @Upsert
    suspend fun upsertProvider(provider: AiProviderEntity)

    @Query("UPDATE ai_providers SET isDefault = (id = :defaultId)")
    suspend fun setDefaultProvider(defaultId: String)

    @Query("DELETE FROM ai_providers WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomProvider(id: String)
}

@Dao
interface SkillDao {
    @Query("SELECT * FROM installed_skills ORDER BY isBuiltIn DESC, updatedAt DESC")
    fun observeSkills(): Flow<List<InstalledSkillEntity>>

    @Query("SELECT * FROM installed_skills")
    suspend fun getAllSkills(): List<InstalledSkillEntity>

    @Query("SELECT * FROM installed_skills WHERE id = :id LIMIT 1")
    suspend fun getSkill(id: String): InstalledSkillEntity?

    @Upsert
    suspend fun upsertSkill(skill: InstalledSkillEntity)

    @Query("DELETE FROM installed_skills WHERE id = :id AND isBuiltIn = 0")
    suspend fun deleteCustomSkill(id: String)

    @Query("SELECT * FROM skill_logs ORDER BY timestamp DESC LIMIT 100")
    fun observeLogs(): Flow<List<SkillLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: SkillLogEntity)
}

@Dao
interface McpDao {
    @Query("SELECT * FROM mcp_servers ORDER BY name ASC")
    fun observeServers(): Flow<List<McpServerEntity>>

    @Query("SELECT * FROM mcp_servers")
    suspend fun getAllServers(): List<McpServerEntity>

    @Query("SELECT * FROM mcp_servers WHERE id = :id LIMIT 1")
    suspend fun getServer(id: String): McpServerEntity?

    @Upsert
    suspend fun upsertServer(server: McpServerEntity)

    @Query("DELETE FROM mcp_servers WHERE id = :id")
    suspend fun deleteServer(id: String)

    @Query("SELECT * FROM mcp_history ORDER BY timestamp DESC LIMIT 100")
    fun observeHistory(): Flow<List<McpHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(record: McpHistoryEntity)
}

@Dao
interface SecurityReportDao {
    @Query("SELECT * FROM security_reports ORDER BY analyzedAt DESC")
    fun observeReports(): Flow<List<SecurityReportEntity>>

    @Upsert
    suspend fun upsertReport(report: SecurityReportEntity)

    @Query("DELETE FROM security_reports WHERE id = :id")
    suspend fun deleteReport(id: String)
}

@Dao
interface VoiceHistoryDao {
    @Query("SELECT * FROM voice_history ORDER BY timestamp DESC LIMIT 50")
    fun observeHistory(): Flow<List<VoiceHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecord(record: VoiceHistoryEntity)

    @Query("DELETE FROM voice_history")
    suspend fun clearHistory()
}
