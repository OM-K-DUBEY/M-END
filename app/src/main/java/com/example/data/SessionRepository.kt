package com.example.data

import com.example.core.model.AttachmentRef
import com.example.core.model.ChatMessage
import com.example.core.model.ChatSession
import com.example.core.model.MessageRole
import com.example.core.model.ToolCallTrace
import com.example.data.db.MessageEntity
import com.example.data.db.SessionDao
import com.example.data.db.SessionEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class SessionRepository(private val sessionDao: SessionDao) {

    fun observeSessions(): Flow<List<ChatSession>> =
        sessionDao.observeSessions().map { list ->
            list.map { entity ->
                ChatSession(
                    id = entity.id,
                    title = entity.title,
                    providerId = entity.providerId,
                    modelId = entity.modelId,
                    activeSkillId = entity.activeSkillId,
                    workspaceName = entity.workspaceName,
                    workspaceUri = entity.workspaceUri,
                    taskProgressNote = entity.taskProgressNote,
                    messageCount = sessionDao.countMessages(entity.id),
                    createdAt = entity.createdAt,
                    updatedAt = entity.updatedAt
                )
            }
        }

    fun observeMessages(sessionId: String): Flow<List<ChatMessage>> =
        sessionDao.observeMessages(sessionId).map { entities ->
            entities.map { it.toDomain() }
        }

    suspend fun getOrRecoverSession(
        preferredSessionId: String,
        defaultProviderId: String,
        defaultModelId: String,
        defaultSkillId: String,
        workspaceName: String,
        workspaceUri: String?
    ): ChatSession {
        val existing = if (preferredSessionId.isNotBlank()) {
            sessionDao.getSessionById(preferredSessionId)
        } else {
            sessionDao.getLatestSession()
        }
        if (existing != null) {
            return existing.toDomain(sessionDao.countMessages(existing.id))
        }
        return createSession(
            title = "Workstation Session",
            providerId = defaultProviderId,
            modelId = defaultModelId,
            activeSkillId = defaultSkillId,
            workspaceName = workspaceName,
            workspaceUri = workspaceUri
        )
    }

    suspend fun createSession(
        title: String,
        providerId: String,
        modelId: String,
        activeSkillId: String,
        workspaceName: String,
        workspaceUri: String?
    ): ChatSession {
        val now = System.currentTimeMillis()
        val id = "sess_${UUID.randomUUID().toString().take(12)}"
        val entity = SessionEntity(
            id = id,
            title = title,
            providerId = providerId,
            modelId = modelId,
            activeSkillId = activeSkillId,
            workspaceName = workspaceName,
            workspaceUri = workspaceUri,
            taskProgressNote = "Ready",
            createdAt = now,
            updatedAt = now
        )
        sessionDao.upsertSession(entity)
        return entity.toDomain(0)
    }

    suspend fun updateSessionMetadata(session: ChatSession) {
        sessionDao.upsertSession(
            SessionEntity(
                id = session.id,
                title = session.title,
                providerId = session.providerId,
                modelId = session.modelId,
                activeSkillId = session.activeSkillId,
                workspaceName = session.workspaceName,
                workspaceUri = session.workspaceUri,
                taskProgressNote = session.taskProgressNote,
                createdAt = session.createdAt,
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun renameSession(sessionId: String, newTitle: String) {
        sessionDao.renameSession(sessionId, newTitle.trim().ifBlank { "Untitled Session" }, System.currentTimeMillis())
    }

    suspend fun deleteSession(sessionId: String) {
        sessionDao.deleteSession(sessionId)
    }

    suspend fun saveMessage(message: ChatMessage) {
        sessionDao.upsertMessage(message.toEntity())
        sessionDao.getSessionById(message.sessionId)?.let { session ->
            val autoTitle = if (session.title == "Workstation Session" && message.role == MessageRole.USER) {
                message.content.trim().lineSequence().firstOrNull().orEmpty().take(42).ifBlank { session.title }
            } else {
                session.title
            }
            sessionDao.upsertSession(
                session.copy(
                    title = autoTitle,
                    updatedAt = System.currentTimeMillis()
                )
            )
        }
    }

    suspend fun getMessages(sessionId: String): List<ChatMessage> =
        sessionDao.getMessages(sessionId).map { it.toDomain() }

    suspend fun deleteMessagesFrom(sessionId: String, fromTimestamp: Long) {
        sessionDao.deleteMessagesFrom(sessionId, fromTimestamp)
    }

    /**
     * Exports a sanitized session backup (JSON) guaranteed never to contain API keys or auth tokens.
     */
    suspend fun exportSanitizedSessionJson(sessionId: String): String {
        val session = sessionDao.getSessionById(sessionId) ?: return "{}"
        val messages = sessionDao.getMessages(sessionId)
        val root = JSONObject().apply {
            put("app", "M-END")
            put("export_note", "Sanitized session export; API keys and credentials are never included.")
            put("session", JSONObject().apply {
                put("id", session.id)
                put("title", session.title)
                put("providerId", session.providerId)
                put("modelId", session.modelId)
                put("activeSkillId", session.activeSkillId)
                put("workspaceName", session.workspaceName)
                put("createdAt", session.createdAt)
                put("updatedAt", session.updatedAt)
            })
            val msgArray = JSONArray()
            messages.forEach { msg ->
                msgArray.put(JSONObject().apply {
                    put("role", msg.role)
                    put("content", msg.content)
                    put("providerName", msg.providerName)
                    put("modelId", msg.modelId)
                    put("skillName", msg.skillName)
                    put("timestamp", msg.timestamp)
                })
            }
            put("messages", msgArray)
        }
        return root.toString(2)
    }

    suspend fun exportSessionMarkdown(sessionId: String): String {
        val session = sessionDao.getSessionById(sessionId) ?: return ""
        val messages = sessionDao.getMessages(sessionId)
        return buildString {
            appendLine("# ${session.title}")
            appendLine("- **Model**: `${session.modelId}`")
            appendLine("- **Workspace**: `${session.workspaceName}`")
            appendLine()
            messages.forEach { msg ->
                appendLine("## ${msg.role}")
                appendLine(msg.content)
                appendLine()
            }
        }
    }

    private fun SessionEntity.toDomain(count: Int) = ChatSession(
        id = id,
        title = title,
        providerId = providerId,
        modelId = modelId,
        activeSkillId = activeSkillId,
        workspaceName = workspaceName,
        workspaceUri = workspaceUri,
        taskProgressNote = taskProgressNote,
        messageCount = count,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun ChatMessage.toEntity(): MessageEntity {
        val attArr = JSONArray()
        attachments.forEach { att ->
            attArr.put(JSONObject().apply {
                put("id", att.id)
                put("name", att.name)
                put("mimeType", att.mimeType)
                put("uriString", att.uriString)
                put("sizeBytes", att.sizeBytes)
                put("isImage", att.isImage)
                put("textPreview", att.textPreview ?: "")
            })
        }
        val toolArr = JSONArray()
        toolTraces.forEach { t ->
            toolArr.put(JSONObject().apply {
                put("id", t.id)
                put("toolName", t.toolName)
                put("source", t.source)
                put("argumentsPreview", t.argumentsPreview)
                put("status", t.status)
                put("outputPreview", t.outputPreview)
                put("timestamp", t.timestamp)
            })
        }
        return MessageEntity(
            id = id,
            sessionId = sessionId,
            role = role.name,
            content = content,
            attachmentsJson = attArr.toString(),
            toolTracesJson = toolArr.toString(),
            providerName = providerName,
            modelId = modelId,
            skillName = skillName,
            isError = isError,
            timestamp = timestamp
        )
    }

    private fun MessageEntity.toDomain(): ChatMessage {
        val attachments = mutableListOf<AttachmentRef>()
        runCatching {
            val arr = JSONArray(attachmentsJson)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                attachments += AttachmentRef(
                    id = obj.optString("id"),
                    name = obj.optString("name"),
                    mimeType = obj.optString("mimeType"),
                    uriString = obj.optString("uriString"),
                    sizeBytes = obj.optLong("sizeBytes"),
                    isImage = obj.optBoolean("isImage"),
                    textPreview = obj.optString("textPreview").ifBlank { null }
                )
            }
        }
        val traces = mutableListOf<ToolCallTrace>()
        runCatching {
            val arr = JSONArray(toolTracesJson)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                traces += ToolCallTrace(
                    id = obj.optString("id"),
                    toolName = obj.optString("toolName"),
                    source = obj.optString("source"),
                    argumentsPreview = obj.optString("argumentsPreview"),
                    status = obj.optString("status"),
                    outputPreview = obj.optString("outputPreview"),
                    timestamp = obj.optLong("timestamp")
                )
            }
        }
        return ChatMessage(
            id = id,
            sessionId = sessionId,
            role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.USER),
            content = content,
            attachments = attachments,
            toolTraces = traces,
            providerName = providerName,
            modelId = modelId,
            skillName = skillName,
            isStreaming = false,
            isError = isError,
            timestamp = timestamp
        )
    }
}
