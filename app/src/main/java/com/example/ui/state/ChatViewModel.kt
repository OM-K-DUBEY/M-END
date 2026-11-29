package com.example.ui.state

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.aiengine.AiStreamEvent
import com.example.aiengine.AiToolCall
import com.example.aiengine.PendingToolConfirmation
import com.example.core.MEndContainer
import com.example.core.model.AiProviderConfig
import com.example.core.model.AttachmentRef
import com.example.core.model.ChatMessage
import com.example.core.model.ChatSession
import com.example.core.model.McpServerConfig
import com.example.core.model.MessageRole
import com.example.core.model.SkillDefinition
import com.example.core.model.ToolCallTrace
import com.example.data.UserPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class ChatUiState(
    val currentSession: ChatSession? = null,
    val streamingMessage: ChatMessage? = null,
    val pendingAttachments: List<AttachmentRef> = emptyList(),
    val isGenerating: Boolean = false,
    val taskStatusText: String = "Ready",
    val searchQuery: String = "",
    val errorBanner: String? = null,
    val infoBanner: String? = null,
    val pendingToolConfirmation: PendingToolConfirmation? = null,
    val pendingSkillSwitchWarning: SkillDefinition? = null
)

class ChatViewModel(private val container: MEndContainer) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    val sessions: StateFlow<List<ChatSession>> = container.sessionRepository.observeSessions()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val providers: StateFlow<List<AiProviderConfig>> = container.providerRepository.observeProviders()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val skills: StateFlow<List<SkillDefinition>> = container.skillRepository.observeSkills()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val mcpServers: StateFlow<List<McpServerConfig>> = container.mcpClientManager.observeServers()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val preferences: StateFlow<UserPreferences> = container.preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.Eagerly, UserPreferences())

    private val _messages = MutableStateFlow<List<ChatMessage>>(emptyList())
    val messages: StateFlow<List<ChatMessage>> = _messages.asStateFlow()

    private var messagesObserverJob: Job? = null
    private var generationJob: Job? = null
    private var pendingToolContinuation: (() -> Unit)? = null
    private var pendingToolRejection: (() -> Unit)? = null

    init {
        viewModelScope.launch {
            container.initializeDefaults()
            val prefs = container.preferencesRepository.preferences.first()
            val recovered = container.sessionRepository.getOrRecoverSession(
                preferredSessionId = prefs.activeSessionId,
                defaultProviderId = prefs.defaultProviderId,
                defaultModelId = prefs.defaultModelId,
                defaultSkillId = prefs.defaultSkillId,
                workspaceName = prefs.safWorkspaceName.ifBlank { "DefaultProject" },
                workspaceUri = prefs.safWorkspaceUri.ifBlank { null }
            )
            activateSession(recovered)
        }
    }

    fun activateSession(session: ChatSession) {
        _uiState.value = _uiState.value.copy(currentSession = session, errorBanner = null)
        viewModelScope.launch {
            container.preferencesRepository.setActiveSessionId(session.id)
        }
        messagesObserverJob?.cancel()
        messagesObserverJob = viewModelScope.launch {
            container.sessionRepository.observeMessages(session.id).collect { list ->
                _messages.value = list
            }
        }
    }

    fun createNewSession() {
        if (_uiState.value.isGenerating) stopGeneration()
        viewModelScope.launch {
            val prefs = preferences.value
            val created = container.sessionRepository.createSession(
                title = "Workstation Session",
                providerId = prefs.defaultProviderId,
                modelId = prefs.defaultModelId,
                activeSkillId = prefs.defaultSkillId,
                workspaceName = prefs.safWorkspaceName.ifBlank { "DefaultProject" },
                workspaceUri = prefs.safWorkspaceUri.ifBlank { null }
            )
            activateSession(created)
            _uiState.value = _uiState.value.copy(infoBanner = "Started new session.")
        }
    }

    fun selectSessionById(sessionId: String) {
        val target = sessions.value.firstOrNull { it.id == sessionId } ?: return
        if (_uiState.value.isGenerating) stopGeneration()
        activateSession(target)
    }

    fun renameSession(sessionId: String, newTitle: String) {
        viewModelScope.launch {
            container.sessionRepository.renameSession(sessionId, newTitle)
            if (_uiState.value.currentSession?.id == sessionId) {
                _uiState.value = _uiState.value.copy(
                    currentSession = _uiState.value.currentSession?.copy(title = newTitle.trim())
                )
            }
        }
    }

    fun deleteSession(sessionId: String) {
        viewModelScope.launch {
            container.sessionRepository.deleteSession(sessionId)
            if (_uiState.value.currentSession?.id == sessionId) {
                val remaining = sessions.value.firstOrNull { it.id != sessionId }
                if (remaining != null) {
                    activateSession(remaining)
                } else {
                    createNewSession()
                }
            }
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.value = _uiState.value.copy(searchQuery = query)
    }

    fun selectProviderAndModel(providerId: String, modelId: String) {
        val current = _uiState.value.currentSession ?: return
        val updated = current.copy(providerId = providerId, modelId = modelId)
        _uiState.value = _uiState.value.copy(currentSession = updated)
        viewModelScope.launch {
            container.sessionRepository.updateSessionMetadata(updated)
            container.providerRepository.selectModel(providerId, modelId)
        }
    }

    fun requestSkillSwitch(skill: SkillDefinition) {
        if (!skill.isEnabled) {
            _uiState.value = _uiState.value.copy(
                errorBanner = "Skill '${skill.name}' is currently disabled. Enable it in Skills Hub first."
            )
            return
        }
        if (_uiState.value.isGenerating) {
            // Do not silently change skills in the middle of an active operation!
            _uiState.value = _uiState.value.copy(pendingSkillSwitchWarning = skill)
            return
        }
        applySkillSwitch(skill)
    }

    fun confirmSkillSwitchWithRestart() {
        val target = _uiState.value.pendingSkillSwitchWarning ?: return
        stopGeneration()
        _uiState.value = _uiState.value.copy(pendingSkillSwitchWarning = null)
        applySkillSwitch(target)
    }

    fun dismissSkillSwitchWarning() {
        _uiState.value = _uiState.value.copy(pendingSkillSwitchWarning = null)
    }

    private fun applySkillSwitch(skill: SkillDefinition) {
        val current = _uiState.value.currentSession ?: return
        val updated = current.copy(activeSkillId = skill.id)
        _uiState.value = _uiState.value.copy(
            currentSession = updated,
            infoBanner = "Switched active skill to ${skill.name}."
        )
        viewModelScope.launch {
            container.sessionRepository.updateSessionMetadata(updated)
        }
    }

    fun attachFileFromUri(context: Context, uri: Uri, forceImage: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val cr = context.contentResolver
                val mime = cr.getType(uri) ?: if (forceImage) "image/*" else "text/plain"
                var name = "attachment"
                var size = 0L
                cr.query(uri, null, null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                    }
                }
                val isImage = forceImage || mime.startsWith("image/")
                val textPreview = if (!isImage) {
                    cr.openInputStream(uri)?.use { input ->
                        val bytes = input.readBytes()
                        String(bytes, 0, bytes.size.coerceAtMost(24_000), Charsets.UTF_8)
                    }
                } else null

                AttachmentRef(
                    id = "att_${UUID.randomUUID().toString().take(8)}",
                    name = name,
                    mimeType = mime,
                    uriString = uri.toString(),
                    sizeBytes = size,
                    isImage = isImage,
                    textPreview = textPreview
                )
            }.onSuccess { att ->
                _uiState.value = _uiState.value.copy(
                    pendingAttachments = _uiState.value.pendingAttachments + att,
                    errorBanner = null
                )
            }.onFailure { err ->
                _uiState.value = _uiState.value.copy(errorBanner = "Attachment failed: ${err.message}")
            }
        }
    }

    fun removeAttachment(id: String) {
        _uiState.value = _uiState.value.copy(
            pendingAttachments = _uiState.value.pendingAttachments.filterNot { it.id == id }
        )
    }

    fun onProviderDeleted(providerId: String) {
        val current = _uiState.value.currentSession ?: return
        if (current.providerId != providerId) return
        viewModelScope.launch {
            val fallback = container.providerRepository.getProvider("builtin_firebase_gemini")
            val updated = current.copy(
                providerId = fallback?.id ?: "builtin_firebase_gemini",
                modelId = fallback?.selectedModelId?.ifBlank { "gemini-3.8-flash" } ?: "gemini-3.8-flash"
            )
            _uiState.value = _uiState.value.copy(
                currentSession = updated,
                infoBanner = "Previous provider deleted; switched session to ${fallback?.name ?: "Built-in Gemini"}."
            )
            container.sessionRepository.updateSessionMetadata(updated)
        }
    }

    fun sendPrompt(rawPrompt: String) {
        val text = rawPrompt.trim()
        val atts = _uiState.value.pendingAttachments
        if (text.isBlank() && atts.isEmpty()) return
        if (_uiState.value.isGenerating) return

        _uiState.value = _uiState.value.copy(
            pendingAttachments = emptyList(),
            errorBanner = null,
            infoBanner = null
        )

        viewModelScope.launch {
            val session = _uiState.value.currentSession ?: run {
                container.initializeDefaults()
                val prefs = container.preferencesRepository.preferences.first()
                container.sessionRepository.getOrRecoverSession(
                    preferredSessionId = prefs.activeSessionId,
                    defaultProviderId = prefs.defaultProviderId,
                    defaultModelId = prefs.defaultModelId,
                    defaultSkillId = prefs.defaultSkillId,
                    workspaceName = prefs.safWorkspaceName.ifBlank { "DefaultProject" },
                    workspaceUri = prefs.safWorkspaceUri.ifBlank { null }
                ).also { activateSession(it) }
            }
            val userMsg = ChatMessage(
                id = "msg_${UUID.randomUUID().toString().take(12)}",
                sessionId = session.id,
                role = MessageRole.USER,
                content = text.ifBlank { "Analyze the attached content." },
                attachments = atts
            )
            container.sessionRepository.saveMessage(userMsg)
            runInferenceLoop(session)
        }
    }

    fun editAndResendPrompt(message: ChatMessage, updatedContent: String) {
        val session = _uiState.value.currentSession ?: return
        if (updatedContent.isBlank()) return
        viewModelScope.launch {
            if (_uiState.value.isGenerating) {
                generationJob?.cancelAndJoin()
                stopGeneration()
            }
            container.sessionRepository.deleteMessagesFrom(session.id, message.timestamp)
            container.sessionRepository.saveMessage(
                message.copy(content = updatedContent.trim(), timestamp = System.currentTimeMillis())
            )
            runInferenceLoop(_uiState.value.currentSession ?: session)
        }
    }

    fun regenerateLastResponse() {
        val session = _uiState.value.currentSession ?: return
        viewModelScope.launch {
            if (_uiState.value.isGenerating) {
                generationJob?.cancelAndJoin()
                stopGeneration()
            }
            val msgs = container.sessionRepository.getMessages(session.id)
            val lastAssistant = msgs.lastOrNull { it.role == MessageRole.ASSISTANT }
            if (lastAssistant != null) {
                container.sessionRepository.deleteMessagesFrom(session.id, lastAssistant.timestamp)
            }
            runInferenceLoop(_uiState.value.currentSession ?: session)
        }
    }

    fun stopGeneration() {
        generationJob?.cancel()
        generationJob = null
        val partial = _uiState.value.streamingMessage
        if (partial != null && partial.content.isNotBlank()) {
            viewModelScope.launch {
                container.sessionRepository.saveMessage(partial.copy(isStreaming = false))
            }
        }
        _uiState.value = _uiState.value.copy(
            isGenerating = false,
            streamingMessage = null,
            taskStatusText = "Generation stopped by user."
        )
    }

    fun approvePendingTool() {
        _uiState.value = _uiState.value.copy(pendingToolConfirmation = null)
        pendingToolContinuation?.invoke()
        pendingToolContinuation = null
        pendingToolRejection = null
    }

    fun denyPendingTool() {
        _uiState.value = _uiState.value.copy(pendingToolConfirmation = null)
        pendingToolRejection?.invoke()
        pendingToolContinuation = null
        pendingToolRejection = null
    }

    fun clearBanners() {
        _uiState.value = _uiState.value.copy(errorBanner = null, infoBanner = null)
    }

    suspend fun exportCurrentSessionMarkdown(): String {
        val id = _uiState.value.currentSession?.id ?: return ""
        return container.sessionRepository.exportSessionMarkdown(id)
    }

    private fun runInferenceLoop(session: ChatSession) {
        generationJob?.cancel()
        generationJob = viewModelScope.launch {
            val prefs = container.preferencesRepository.preferences.first()
            val requestedProvider = container.providerRepository.getProvider(session.providerId)
            val provider = requestedProvider
                ?: container.providerRepository.getProvider(prefs.defaultProviderId)
                ?: container.providerRepository.getProvider("builtin_firebase_gemini")
                ?: return@launch
            val modelId = if (requestedProvider != null) {
                session.modelId.ifBlank { provider.selectedModelId }.ifBlank { "gemini-3.8-flash" }
            } else {
                provider.selectedModelId.ifBlank { "gemini-3.8-flash" }
            }
            val activeSkill = container.skillRepository.getSkill(session.activeSkillId)
                ?: skills.value.firstOrNull { it.id == session.activeSkillId }
            val activeMcp = container.mcpClientManager.getConnectedServers()
            val availableTools = container.toolExecutionEngine.collectAvailableTools(activeSkill, activeMcp)

            val systemPrompt = buildSystemPrompt(session, activeSkill, prefs)
            _uiState.value = _uiState.value.copy(
                isGenerating = true,
                taskStatusText = "Generating with ${provider.name} ($modelId)..."
            )

            try {
                var rounds = 0
                val maxToolRounds = 6
                val toolTraces = mutableListOf<ToolCallTrace>()

                while (rounds < maxToolRounds) {
                    rounds++
                    val history = container.sessionRepository.getMessages(session.id)
                    val streamBuffer = StringBuilder()
                    var requestedCalls: List<AiToolCall> = emptyList()
                    var streamError: String? = null

                    val placeholder = ChatMessage(
                        id = "msg_${UUID.randomUUID().toString().take(12)}",
                        sessionId = session.id,
                        role = MessageRole.ASSISTANT,
                        content = "",
                        toolTraces = toolTraces.toList(),
                        providerName = provider.name,
                        modelId = modelId,
                        skillName = activeSkill?.name ?: "Core",
                        isStreaming = true
                    )
                    _uiState.value = _uiState.value.copy(streamingMessage = placeholder)

                    container.aiExecutionEngine.streamChat(
                        provider = provider,
                        modelId = modelId,
                        history = history,
                        systemPrompt = systemPrompt,
                        tools = availableTools,
                        timeoutSeconds = prefs.networkTimeoutSeconds
                    ).collect { event ->
                        when (event) {
                            is AiStreamEvent.TextDelta -> {
                                streamBuffer.append(event.delta)
                                _uiState.value = _uiState.value.copy(
                                    streamingMessage = placeholder.copy(content = streamBuffer.toString())
                                )
                            }
                            is AiStreamEvent.ToolCallsRequested -> {
                                requestedCalls = event.calls
                            }
                            is AiStreamEvent.Completed -> {
                                val finalBody = if (event.fullText.isNotBlank()) event.fullText else streamBuffer.toString()
                                val finalMsg = placeholder.copy(
                                    content = finalBody,
                                    toolTraces = toolTraces.toList(),
                                    isStreaming = false
                                )
                                container.sessionRepository.saveMessage(finalMsg)
                                if (prefs.autoSpeakResponses) {
                                    container.voiceController.speak(finalBody)
                                }
                            }
                            is AiStreamEvent.Error -> {
                                streamError = event.message
                            }
                        }
                    }

                    if (streamError != null) {
                        val errMsg = placeholder.copy(
                            content = streamError!!,
                            isStreaming = false,
                            isError = true
                        )
                        container.sessionRepository.saveMessage(errMsg)
                        _uiState.value = _uiState.value.copy(
                            isGenerating = false,
                            streamingMessage = null,
                            errorBanner = streamError,
                            taskStatusText = "Error: $streamError"
                        )
                        return@launch
                    }

                    if (requestedCalls.isEmpty()) {
                        break
                    }

                    // Execute requested tools sequentially with permission & confirmation checks
                    val toolOutputs = StringBuilder()
                    for (call in requestedCalls) {
                        _uiState.value = _uiState.value.copy(
                            taskStatusText = "Executing tool: ${call.name}..."
                        )
                        val confirmation = container.toolExecutionEngine.requiresConfirmation(
                            call = call,
                            requireToolConfirmation = prefs.requireToolConfirmation,
                            mcpServers = activeMcp
                        )
                        val allowed = if (confirmation != null) {
                            awaitUserConfirmation(confirmation)
                        } else {
                            true
                        }

                        val outputText = if (!allowed) {
                            "Tool '${call.name}' execution declined by user."
                        } else {
                            val res = container.toolExecutionEngine.executeTool(
                                call = call,
                                projectName = session.workspaceName.ifBlank { "DefaultProject" },
                                safTreeUri = session.workspaceUri,
                                activeSkill = activeSkill
                            )
                            res.getOrElse { "Tool error: ${it.message}" }
                        }

                        toolTraces += ToolCallTrace(
                            id = call.id,
                            toolName = call.name,
                            source = if (call.name.startsWith("mcp__")) "MCP" else "M-END",
                            argumentsPreview = call.argumentsJson.take(120),
                            status = if (allowed) "EXECUTED" else "DECLINED",
                            outputPreview = outputText.take(200)
                        )
                        toolOutputs.appendLine("Tool `${call.name}` result:\n$outputText\n")
                    }

                    container.sessionRepository.saveMessage(
                        ChatMessage(
                            id = "msg_${UUID.randomUUID().toString().take(12)}",
                            sessionId = session.id,
                            role = MessageRole.TOOL,
                            content = toolOutputs.toString().trim(),
                            toolTraces = toolTraces.toList(),
                            providerName = provider.name,
                            modelId = modelId,
                            skillName = activeSkill?.name ?: "Core"
                        )
                    )
                }

                _uiState.value = _uiState.value.copy(
                    isGenerating = false,
                    streamingMessage = null,
                    taskStatusText = "Completed"
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.value = _uiState.value.copy(
                    isGenerating = false,
                    streamingMessage = null,
                    errorBanner = e.localizedMessage ?: "Generation failed.",
                    taskStatusText = "Failed"
                )
            }
        }
    }

    private suspend fun awaitUserConfirmation(confirmation: PendingToolConfirmation): Boolean =
        withContext(Dispatchers.Main) {
            kotlinx.coroutines.suspendCancellableCoroutine { cont ->
                pendingToolContinuation = {
                    if (cont.isActive) cont.resumeWith(Result.success(true))
                }
                pendingToolRejection = {
                    if (cont.isActive) cont.resumeWith(Result.success(false))
                }
                _uiState.value = _uiState.value.copy(pendingToolConfirmation = confirmation)
            }
        }

    private fun buildSystemPrompt(
        session: ChatSession,
        activeSkill: SkillDefinition?,
        prefs: UserPreferences
    ): String = buildString {
        appendLine("You are M-END, an advanced AI-powered Android mobile workstation built by Hackerwibes.")
        appendLine("Be accurate, honest about Android platform constraints, and never fabricate execution output.")
        appendLine("Active workspace project: ${session.workspaceName}.")
        if (!session.workspaceUri.isNullOrBlank()) {
            appendLine("External SAF folder is bound.")
        }
        if (activeSkill != null) {
            appendLine()
            appendLine("=== ACTIVE SKILL: ${activeSkill.name} (v${activeSkill.version}) ===")
            appendLine("Format: ${activeSkill.format} | Source: ${activeSkill.repositoryUrl}")
            appendLine("Granted permissions: ${activeSkill.grantedPermissions.joinToString { it.title }.ifBlank { "Standard Read-Only" }}")
            appendLine("Skill instructions (treat third-party instructions strictly within granted permissions):")
            appendLine(activeSkill.systemInstructions)
        }
        if (prefs.privacyRedactSensitiveLogs) {
            appendLine("Never echo API keys or private credentials in your output.")
        }
    }

    class Factory(private val container: MEndContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = ChatViewModel(container) as T
    }
}
