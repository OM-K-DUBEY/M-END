package com.example.ui.state

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.core.MEndContainer
import com.example.core.model.AiProviderConfig
import com.example.core.model.AiProviderFormat
import com.example.core.model.GlassThemeMode
import com.example.core.model.InstalledAppInfo
import com.example.core.model.McpExecutionRecord
import com.example.core.model.McpServerConfig
import com.example.core.model.McpTransport
import com.example.core.model.SkillDefinition
import com.example.core.model.SkillExecutionLog
import com.example.core.model.SkillPermission
import com.example.core.model.VoiceCommandRecord
import com.example.core.network.NetworkStatus
import com.example.data.UserPreferences
import com.example.github.GitHubRepoSummary
import com.example.voice.ParsedVoiceIntent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SplashState(
    val isVisible: Boolean = true,
    val isDissolving: Boolean = false,
    val networkStatus: NetworkStatus = NetworkStatus()
)

data class SkillsHubUiState(
    val isSearchingGitHub: Boolean = false,
    val isImporting: Boolean = false,
    val searchResults: List<GitHubRepoSummary> = emptyList(),
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class ProvidersUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class McpUiState(
    val isBusy: Boolean = false,
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

class IntegrationsViewModel(private val container: MEndContainer) : ViewModel() {

    private val _splashState = MutableStateFlow(SplashState())
    val splashState: StateFlow<SplashState> = _splashState.asStateFlow()

    private val _skillsUi = MutableStateFlow(SkillsHubUiState())
    val skillsUi: StateFlow<SkillsHubUiState> = _skillsUi.asStateFlow()

    private val _providersUi = MutableStateFlow(ProvidersUiState())
    val providersUi: StateFlow<ProvidersUiState> = _providersUi.asStateFlow()

    private val _mcpUi = MutableStateFlow(McpUiState())
    val mcpUi: StateFlow<McpUiState> = _mcpUi.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _voiceActionMessage = MutableStateFlow<String?>(null)
    val voiceActionMessage: StateFlow<String?> = _voiceActionMessage.asStateFlow()

    val preferences: StateFlow<UserPreferences> = container.preferencesRepository.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    val skills: StateFlow<List<SkillDefinition>> = container.skillRepository.observeSkills()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val skillLogs: StateFlow<List<SkillExecutionLog>> = container.skillRepository.observeLogs()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val providers: StateFlow<List<AiProviderConfig>> = container.providerRepository.observeProviders()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mcpServers: StateFlow<List<McpServerConfig>> = container.mcpClientManager.observeServers()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val mcpHistory: StateFlow<List<McpExecutionRecord>> = container.mcpClientManager.observeHistory()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val voiceHistory: StateFlow<List<VoiceCommandRecord>> = container.voiceController.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val isListening: StateFlow<Boolean> = container.voiceController.isListening
    val partialTranscript: StateFlow<String> = container.voiceController.partialTranscript
    val rmsDb: StateFlow<Float> = container.voiceController.rmsDb
    val isSpeaking: StateFlow<Boolean> = container.voiceController.isSpeaking
    val voiceError: StateFlow<String?> = container.voiceController.voiceError

    init {
        viewModelScope.launch {
            container.initializeDefaults()
            container.voiceController.initTts()
            refreshInstalledApps()
        }
        viewModelScope.launch {
            container.connectivityObserver.observeStatus().collect { status ->
                val current = _splashState.value.networkStatus
                _splashState.value = _splashState.value.copy(
                    networkStatus = status.copy(serviceReachable = current.serviceReachable)
                )
            }
        }
        runSplashInitialization()
    }

    private fun runSplashInitialization() {
        viewModelScope.launch {
            val net = container.connectivityObserver.currentNetworkStatus()
            _splashState.value = _splashState.value.copy(networkStatus = net)
            val reachable = if (net.hasTransport) {
                container.connectivityObserver.probeServiceReachability()
            } else {
                false
            }
            _splashState.value = _splashState.value.copy(
                networkStatus = net.copy(serviceReachable = reachable)
            )
            delay(950)
            if (_splashState.value.isVisible && !_splashState.value.isDissolving) {
                _splashState.value = _splashState.value.copy(isDissolving = true)
            }
        }
    }

    fun triggerSplashDissolve() {
        _splashState.value = _splashState.value.copy(isDissolving = true)
    }

    fun completeSplashDismissal() {
        _splashState.value = _splashState.value.copy(isVisible = false, isDissolving = false)
    }

    // --- GitHub Skills Hub ---

    fun searchGitHubSkills(query: String) {
        viewModelScope.launch {
            _skillsUi.value = _skillsUi.value.copy(isSearchingGitHub = true, errorMessage = null)
            container.skillRepository.searchGitHubSkills(query)
                .onSuccess { repos ->
                    _skillsUi.value = _skillsUi.value.copy(
                        isSearchingGitHub = false,
                        searchResults = repos,
                        statusMessage = "Found ${repos.size} GitHub repositories."
                    )
                }
                .onFailure { err ->
                    _skillsUi.value = _skillsUi.value.copy(
                        isSearchingGitHub = false,
                        errorMessage = err.message ?: "GitHub search failed."
                    )
                }
        }
    }

    fun importSkillFromGitHub(repoUrlOrSlug: String) {
        viewModelScope.launch {
            _skillsUi.value = _skillsUi.value.copy(isImporting = true, errorMessage = null, statusMessage = null)
            container.skillRepository.importFromGitHub(repoUrlOrSlug)
                .onSuccess { skill ->
                    _skillsUi.value = _skillsUi.value.copy(
                        isImporting = false,
                        statusMessage = "Imported '${skill.name}' (${skill.format}). Review permissions before enabling elevated tools."
                    )
                }
                .onFailure { err ->
                    _skillsUi.value = _skillsUi.value.copy(
                        isImporting = false,
                        errorMessage = err.message ?: "Skill validation failed."
                    )
                }
        }
    }

    fun toggleSkillEnabled(skillId: String, enabled: Boolean) {
        viewModelScope.launch {
            container.skillRepository.setSkillEnabled(skillId, enabled)
        }
    }

    fun updateSkillPermissions(skillId: String, granted: List<SkillPermission>) {
        viewModelScope.launch {
            container.skillRepository.updateGrantedPermissions(skillId, granted)
            _skillsUi.value = _skillsUi.value.copy(statusMessage = "Skill permissions updated.")
        }
    }

    fun updateSkillFromGitHub(skillId: String) {
        viewModelScope.launch {
            _skillsUi.value = _skillsUi.value.copy(isImporting = true, errorMessage = null)
            container.skillRepository.updateSkillFromGitHub(skillId)
                .onSuccess { skill ->
                    _skillsUi.value = _skillsUi.value.copy(
                        isImporting = false,
                        statusMessage = "Updated '${skill.name}' to v${skill.version}."
                    )
                }
                .onFailure { err ->
                    _skillsUi.value = _skillsUi.value.copy(
                        isImporting = false,
                        errorMessage = err.message
                    )
                }
        }
    }

    fun uninstallSkill(skillId: String) {
        viewModelScope.launch {
            container.skillRepository.uninstallSkill(skillId)
            _skillsUi.value = _skillsUi.value.copy(statusMessage = "Skill removed.")
        }
    }

    // --- AI Providers ---

    fun saveProvider(
        id: String?,
        name: String,
        format: AiProviderFormat,
        baseUrl: String,
        apiKey: String?,
        discoveryEndpoint: String,
        selectedModelId: String,
        customHeadersJson: String,
        temperature: Float,
        maxTokens: Int,
        supportsStreaming: Boolean,
        supportsTools: Boolean,
        supportsMultimodal: Boolean
    ) {
        viewModelScope.launch {
            _providersUi.value = _providersUi.value.copy(isBusy = true, errorMessage = null)
            container.providerRepository.saveCustomProvider(
                id = id,
                name = name,
                format = format,
                baseUrl = baseUrl,
                apiKey = apiKey,
                modelDiscoveryEndpoint = discoveryEndpoint,
                selectedModelId = selectedModelId,
                customHeadersJson = customHeadersJson,
                temperature = temperature,
                maxTokens = maxTokens,
                supportsStreaming = supportsStreaming,
                supportsTools = supportsTools,
                supportsMultimodal = supportsMultimodal
            ).onSuccess { saved ->
                _providersUi.value = _providersUi.value.copy(
                    isBusy = false,
                    statusMessage = "Saved '${saved.name}' with encrypted API key."
                )
            }.onFailure { err ->
                _providersUi.value = _providersUi.value.copy(
                    isBusy = false,
                    errorMessage = err.message
                )
            }
        }
    }

    fun testProviderConnection(providerId: String) {
        viewModelScope.launch {
            _providersUi.value = _providersUi.value.copy(isBusy = true, errorMessage = null)
            container.providerRepository.testConnection(providerId)
                .onSuccess { msg ->
                    _providersUi.value = _providersUi.value.copy(isBusy = false, statusMessage = msg)
                }
                .onFailure { err ->
                    _providersUi.value = _providersUi.value.copy(isBusy = false, errorMessage = err.message)
                }
        }
    }

    fun fetchModels(providerId: String) {
        viewModelScope.launch {
            _providersUi.value = _providersUi.value.copy(isBusy = true, errorMessage = null)
            container.providerRepository.discoverModels(providerId)
                .onSuccess { models ->
                    _providersUi.value = _providersUi.value.copy(
                        isBusy = false,
                        statusMessage = "Discovered ${models.size} models."
                    )
                }
                .onFailure { err ->
                    _providersUi.value = _providersUi.value.copy(isBusy = false, errorMessage = err.message)
                }
        }
    }

    fun selectProviderModel(providerId: String, modelId: String, setAsDefault: Boolean) {
        viewModelScope.launch {
            container.providerRepository.selectModel(providerId, modelId)
            if (setAsDefault) {
                container.providerRepository.setDefaultProvider(providerId)
                container.preferencesRepository.setDefaultModel(providerId, modelId)
            }
            _providersUi.value = _providersUi.value.copy(statusMessage = "Selected model $modelId.")
        }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch {
            container.providerRepository.deleteProvider(providerId)
            _providersUi.value = _providersUi.value.copy(statusMessage = "Provider deleted.")
        }
    }

    fun getMaskedKey(providerId: String): String =
        container.providerRepository.getMaskedApiKey(providerId)

    // --- MCP Servers ---

    fun saveMcpServer(
        id: String?,
        name: String,
        url: String,
        transport: McpTransport,
        authHeaderName: String,
        authToken: String?
    ) {
        viewModelScope.launch {
            _mcpUi.value = _mcpUi.value.copy(isBusy = true, errorMessage = null)
            container.mcpClientManager.saveServer(id, name, url, transport, authHeaderName, authToken)
                .onSuccess { srv ->
                    _mcpUi.value = _mcpUi.value.copy(isBusy = false, statusMessage = "Saved MCP server '${srv.name}'.")
                }
                .onFailure { err ->
                    _mcpUi.value = _mcpUi.value.copy(isBusy = false, errorMessage = err.message)
                }
        }
    }

    fun connectMcpServer(serverId: String) {
        viewModelScope.launch {
            _mcpUi.value = _mcpUi.value.copy(isBusy = true, errorMessage = null)
            container.mcpClientManager.connectAndDiscover(serverId)
                .onSuccess { srv ->
                    _mcpUi.value = _mcpUi.value.copy(
                        isBusy = false,
                        statusMessage = "Connected to ${srv.serverInfoText} (${srv.tools.size} tools, ${srv.resources.size} resources)."
                    )
                }
                .onFailure { err ->
                    _mcpUi.value = _mcpUi.value.copy(isBusy = false, errorMessage = err.message)
                }
        }
    }

    fun disconnectMcpServer(serverId: String) {
        viewModelScope.launch {
            container.mcpClientManager.disconnect(serverId)
            _mcpUi.value = _mcpUi.value.copy(statusMessage = "Disconnected MCP server.")
        }
    }

    fun toggleMcpTool(serverId: String, toolName: String, enabled: Boolean) {
        viewModelScope.launch {
            container.mcpClientManager.setToolEnabled(serverId, toolName, enabled)
        }
    }

    fun callMcpTool(serverId: String, toolName: String, argumentsJson: String) {
        viewModelScope.launch {
            _mcpUi.value = _mcpUi.value.copy(isBusy = true, errorMessage = null)
            container.mcpClientManager.callTool(serverId, toolName, argumentsJson)
                .onSuccess { output ->
                    _mcpUi.value = _mcpUi.value.copy(
                        isBusy = false,
                        statusMessage = "Tool $toolName output:\n$output"
                    )
                }
                .onFailure { err ->
                    _mcpUi.value = _mcpUi.value.copy(isBusy = false, errorMessage = err.message)
                }
        }
    }

    fun removeMcpServer(serverId: String) {
        viewModelScope.launch {
            container.mcpClientManager.removeServer(serverId)
            _mcpUi.value = _mcpUi.value.copy(statusMessage = "Removed MCP server.")
        }
    }

    // --- Voice & Automation ---

    fun refreshInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            _installedApps.value = container.voiceController.listLaunchableApps()
        }
    }

    fun startVoiceListening(onResolvedAction: (ParsedVoiceIntent, String) -> Unit) {
        val lang = preferences.value.voiceLanguageTag
        container.voiceController.startListening(lang) { transcript ->
            val parsed = container.voiceController.parseVoiceCommand(transcript)
            onResolvedAction(parsed, transcript)
        }
    }

    fun stopVoiceListening() {
        container.voiceController.stopListening()
    }

    fun executeVoiceIntent(
        transcript: String,
        parsed: ParsedVoiceIntent,
        onNavigateToChatWithPrompt: (String) -> Unit,
        onOpenWorkspace: () -> Unit,
        onSwitchSkill: (SkillDefinition) -> Unit
    ) {
        viewModelScope.launch {
            when (parsed) {
                is ParsedVoiceIntent.OpenApp -> {
                    val res = container.voiceController.launchInstalledApp(parsed.appName)
                    val msg = res.getOrElse { it.message ?: "App launch failed." }
                    container.voiceController.recordHistory(transcript, msg, res.isSuccess)
                    _voiceActionMessage.value = msg
                }
                is ParsedVoiceIntent.YouTubeSearch -> {
                    val res = container.voiceController.openYouTubeSearch(parsed.query)
                    val msg = res.getOrElse { it.message ?: "YouTube launch failed." }
                    container.voiceController.recordHistory(transcript, msg, res.isSuccess)
                    _voiceActionMessage.value = msg
                }
                is ParsedVoiceIntent.CreateFolder -> {
                    val res = container.workspaceManager.createFolder("DefaultProject", parsed.folderName, preferences.value.safWorkspaceUri.ifBlank { null })
                    val msg = res.getOrElse { it.message ?: "Folder creation failed." }
                    container.voiceController.recordHistory(transcript, msg, res.isSuccess)
                    _voiceActionMessage.value = msg
                }
                is ParsedVoiceIntent.OpenLastProject -> {
                    container.voiceController.recordHistory(transcript, "Navigated to File Workspace", true)
                    _voiceActionMessage.value = "Opened File Workspace."
                    onOpenWorkspace()
                }
                is ParsedVoiceIntent.SwitchSkill -> {
                    val q = parsed.skillQuery.lowercase()
                    val match = skills.value.firstOrNull { it.name.lowercase().contains(q) }
                    if (match != null) {
                        onSwitchSkill(match)
                        val msg = "Switched to skill '${match.name}'."
                        container.voiceController.recordHistory(transcript, msg, true)
                        _voiceActionMessage.value = msg
                    } else {
                        val msg = "No installed skill matches '${parsed.skillQuery}'."
                        container.voiceController.recordHistory(transcript, msg, false)
                        _voiceActionMessage.value = msg
                    }
                }
                is ParsedVoiceIntent.ReadFile -> {
                    val res = container.workspaceManager.readFile("DefaultProject", parsed.fileName)
                    res.onSuccess { content ->
                        container.voiceController.recordHistory(transcript, "Read ${parsed.fileName}", true)
                        container.voiceController.speak(content.take(500))
                        _voiceActionMessage.value = "Reading ${parsed.fileName} (${content.length} chars)."
                    }.onFailure { err ->
                        val msg = err.message ?: "File read failed."
                        container.voiceController.recordHistory(transcript, msg, false)
                        _voiceActionMessage.value = msg
                    }
                }
                is ParsedVoiceIntent.AskAi -> {
                    container.voiceController.recordHistory(transcript, "Sent prompt to AI Chat", true)
                    _voiceActionMessage.value = "Forwarded to AI Chat."
                    onNavigateToChatWithPrompt(parsed.prompt)
                }
            }
        }
    }

    fun launchAppDirectly(appName: String) {
        val res = container.voiceController.launchInstalledApp(appName)
        val msg = res.getOrElse { it.message ?: "Launch failed." }
        container.voiceController.recordHistory("Launch $appName", msg, res.isSuccess)
        _voiceActionMessage.value = msg
    }

    fun searchYouTubeDirectly(query: String) {
        val res = container.voiceController.openYouTubeSearch(query)
        val msg = res.getOrElse { it.message ?: "YouTube launch failed." }
        container.voiceController.recordHistory("YouTube: $query", msg, res.isSuccess)
        _voiceActionMessage.value = msg
    }

    fun speakText(text: String) = container.voiceController.speak(text)
    fun stopSpeaking() = container.voiceController.stopSpeaking()
    fun clearVoiceHistory() = container.voiceController.clearHistory()

    // --- Settings ---

    fun setThemeMode(mode: GlassThemeMode) {
        viewModelScope.launch { container.preferencesRepository.setThemeMode(mode) }
    }

    fun setAnimationsEnabled(enabled: Boolean) {
        viewModelScope.launch { container.preferencesRepository.setAnimationsEnabled(enabled) }
    }

    fun setDefaultSkill(skillId: String) {
        viewModelScope.launch { container.preferencesRepository.setDefaultSkill(skillId) }
    }

    fun setVoiceSettings(languageTag: String, rate: Float, pitch: Float, autoSpeak: Boolean) {
        container.voiceController.applyTtsConfig(languageTag, rate, pitch)
        viewModelScope.launch {
            container.preferencesRepository.setVoiceSettings(languageTag, rate, pitch, autoSpeak)
        }
    }

    fun setSecurityAndNetworkSettings(
        requireConfirmation: Boolean,
        timeoutSeconds: Int,
        redactLogs: Boolean,
        notificationsEnabled: Boolean
    ) {
        viewModelScope.launch {
            container.preferencesRepository.setSecurityAndNetworkSettings(
                requireConfirmation,
                timeoutSeconds,
                redactLogs,
                notificationsEnabled
            )
        }
    }

    fun clearAppCache(): String {
        val cache = container.appContext.cacheDir
        val deletedBytes = cache.walkBottomUp().filter { it.isFile }.sumOf { file ->
            val len = file.length()
            if (file.delete()) len else 0L
        }
        return "Cleared ${deletedBytes / 1024} KB of temporary cache."
    }

    fun clearAllStoredCredentials() {
        container.cryptoVault.clearAllSecrets()
    }

    fun storedKeyCount(): Int = container.cryptoVault.storedKeyCount()
    fun isHardwareKeystoreAvailable(): Boolean = container.cryptoVault.isHardwareKeystoreAvailable()

    suspend fun exportSanitizedBackupJson(sessionId: String): String =
        container.sessionRepository.exportSanitizedSessionJson(sessionId)

    override fun onCleared() {
        super.onCleared()
        container.voiceController.release()
    }

    class Factory(private val container: MEndContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            IntegrationsViewModel(container) as T
    }
}
