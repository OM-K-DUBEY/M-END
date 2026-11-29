package com.example.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey val id: String,
    val title: String,
    val providerId: String,
    val modelId: String,
    val activeSkillId: String,
    val workspaceName: String,
    val workspaceUri: String?,
    val taskProgressNote: String,
    val createdAt: Long,
    val updatedAt: Long
)

@Entity(
    tableName = "messages",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("sessionId")]
)
data class MessageEntity(
    @PrimaryKey val id: String,
    val sessionId: String,
    val role: String,
    val content: String,
    val attachmentsJson: String,
    val toolTracesJson: String,
    val providerName: String,
    val modelId: String,
    val skillName: String,
    val isError: Boolean,
    val timestamp: Long
)

@Entity(tableName = "ai_providers")
data class AiProviderEntity(
    @PrimaryKey val id: String,
    val name: String,
    val format: String,
    val baseUrl: String,
    val modelDiscoveryEndpoint: String,
    val selectedModelId: String,
    val customHeadersJson: String,
    val isBuiltIn: Boolean,
    val isDefault: Boolean,
    val temperature: Float,
    val maxTokens: Int,
    val supportsStreaming: Boolean,
    val supportsTools: Boolean,
    val supportsMultimodal: Boolean,
    val availableModelsJson: String,
    val lastVerifiedAt: Long?,
    val lastError: String?
)

@Entity(tableName = "installed_skills")
data class InstalledSkillEntity(
    @PrimaryKey val id: String,
    val name: String,
    val description: String,
    val version: String,
    val repositoryUrl: String,
    val repositoryOwner: String,
    val repositoryName: String,
    val stars: Int,
    val format: String,
    val dependenciesJson: String,
    val requiredPermissionsJson: String,
    val grantedPermissionsJson: String,
    val toolsJson: String,
    val systemInstructions: String,
    val documentation: String,
    val isEnabled: Boolean,
    val isBuiltIn: Boolean,
    val isValidated: Boolean,
    val validationNote: String,
    val installedAt: Long,
    val updatedAt: Long
)

@Entity(tableName = "skill_logs")
data class SkillLogEntity(
    @PrimaryKey val id: String,
    val skillId: String,
    val skillName: String,
    val toolName: String,
    val status: String,
    val summary: String,
    val timestamp: Long
)

@Entity(tableName = "mcp_servers")
data class McpServerEntity(
    @PrimaryKey val id: String,
    val name: String,
    val url: String,
    val transport: String,
    val authHeaderName: String,
    val isConnected: Boolean,
    val serverInfoText: String,
    val capabilitiesSummary: String,
    val toolsJson: String,
    val resourcesJson: String,
    val promptsJson: String,
    val lastError: String?,
    val lastConnectedAt: Long?
)

@Entity(tableName = "mcp_history")
data class McpHistoryEntity(
    @PrimaryKey val id: String,
    val serverId: String,
    val serverName: String,
    val toolName: String,
    val argumentsJson: String,
    val resultText: String,
    val succeeded: Boolean,
    val timestamp: Long
)

@Entity(tableName = "security_reports")
data class SecurityReportEntity(
    @PrimaryKey val id: String,
    val fileName: String,
    val packageName: String,
    val versionName: String,
    val sha256: String,
    val reportJson: String,
    val analyzedAt: Long
)

@Entity(tableName = "voice_history")
data class VoiceHistoryEntity(
    @PrimaryKey val id: String,
    val transcript: String,
    val actionTaken: String,
    val succeeded: Boolean,
    val timestamp: Long
)
