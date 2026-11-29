package com.example.ui.state

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.aiengine.AiStreamEvent
import com.example.core.MEndContainer
import com.example.core.model.ApkAnalysisReport
import com.example.core.model.ChatMessage
import com.example.core.model.MessageRole
import com.example.core.model.WorkspaceNode
import com.example.data.db.SecurityReportEntity
import com.example.workspace.WorkspaceDiagnostics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class WorkspaceUiState(
    val projects: List<String> = listOf("DefaultProject"),
    val currentProject: String = "DefaultProject",
    val currentRelativeDir: String = "",
    val safTreeUri: String? = null,
    val safFolderName: String? = null,
    val safDirStack: List<String> = emptyList(),
    val nodes: List<WorkspaceNode> = emptyList(),
    val searchResults: List<WorkspaceNode> = emptyList(),
    val searchQuery: String = "",
    val selectedFileNode: WorkspaceNode? = null,
    val editorContent: String = "",
    val editorDirty: Boolean = false,
    val isLoading: Boolean = false,
    val isAiWorking: Boolean = false,
    val aiStatusText: String = "",
    val diagnostics: WorkspaceDiagnostics? = null,
    val treeSummary: String = "",
    val statusMessage: String? = null,
    val errorMessage: String? = null
)

data class SecurityLabUiState(
    val isAnalyzing: Boolean = false,
    val progressLabel: String = "",
    val activeReport: ApkAnalysisReport? = null,
    val aiExplanation: String = "",
    val isExplainingWithAi: Boolean = false,
    val authorizationConfirmed: Boolean = false,
    val errorMessage: String? = null,
    val statusMessage: String? = null
)

class WorkspaceSecurityViewModel(private val container: MEndContainer) : ViewModel() {

    private val _workspaceState = MutableStateFlow(WorkspaceUiState())
    val workspaceState: StateFlow<WorkspaceUiState> = _workspaceState.asStateFlow()

    private val _securityState = MutableStateFlow(SecurityLabUiState())
    val securityState: StateFlow<SecurityLabUiState> = _securityState.asStateFlow()

    val savedReports: StateFlow<List<ApkAnalysisReport>> =
        container.database.securityReportDao().observeReports()
            .map { entities ->
                entities.mapNotNull { container.apkAnalyzer.reportFromJson(it.reportJson) }
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    init {
        viewModelScope.launch {
            container.initializeDefaults()
            val prefs = container.preferencesRepository.preferences.first()
            val projects = container.workspaceManager.listProjects()
            _workspaceState.value = _workspaceState.value.copy(
                projects = projects,
                currentProject = projects.firstOrNull() ?: "DefaultProject",
                safTreeUri = prefs.safWorkspaceUri.ifBlank { null },
                safFolderName = prefs.safWorkspaceName.ifBlank { null }
            )
            refreshWorkspace()
        }
    }

    fun refreshWorkspace() {
        val state = _workspaceState.value
        viewModelScope.launch {
            _workspaceState.value = state.copy(isLoading = true, errorMessage = null)
            val res = container.workspaceManager.listNodes(
                projectName = state.currentProject,
                relativeDir = state.currentRelativeDir,
                safTreeUri = state.safTreeUri
            )
            val projects = container.workspaceManager.listProjects()
            val tree = if (state.safTreeUri == null) {
                container.workspaceManager.buildTreeSummary(state.currentProject)
            } else {
                "SAF Folder: ${state.safFolderName ?: "External"}"
            }
            res.onSuccess { list ->
                _workspaceState.value = _workspaceState.value.copy(
                    projects = projects,
                    nodes = list,
                    treeSummary = tree,
                    isLoading = false
                )
            }.onFailure { err ->
                _workspaceState.value = _workspaceState.value.copy(
                    projects = projects,
                    isLoading = false,
                    errorMessage = err.message ?: "Failed to load workspace."
                )
            }
        }
    }

    fun switchProject(projectName: String) {
        _workspaceState.value = _workspaceState.value.copy(
            currentProject = projectName,
            currentRelativeDir = "",
            safTreeUri = null,
            safFolderName = null,
            selectedFileNode = null,
            editorContent = "",
            editorDirty = false
        )
        viewModelScope.launch {
            container.preferencesRepository.setSafWorkspace("", "")
            refreshWorkspace()
        }
    }

    fun bindSafFolder(uri: Uri, displayName: String) {
        container.workspaceManager.persistSafPermission(uri)
        _workspaceState.value = _workspaceState.value.copy(
            safTreeUri = uri.toString(),
            safFolderName = displayName,
            safDirStack = emptyList(),
            currentRelativeDir = "",
            selectedFileNode = null,
            editorContent = "",
            statusMessage = "Bound SAF folder '$displayName' with persistent access."
        )
        viewModelScope.launch {
            container.preferencesRepository.setSafWorkspace(uri.toString(), displayName)
            refreshWorkspace()
        }
    }

    fun clearSafBinding() {
        _workspaceState.value = _workspaceState.value.copy(
            safTreeUri = null,
            safFolderName = null,
            safDirStack = emptyList(),
            currentRelativeDir = "",
            statusMessage = "Switched back to internal app workspace."
        )
        viewModelScope.launch {
            container.preferencesRepository.setSafWorkspace("", "")
            refreshWorkspace()
        }
    }

    fun navigateInto(node: WorkspaceNode) {
        if (node.isDirectory) {
            val state = _workspaceState.value
            val updatedStack = if (state.safTreeUri != null && state.currentRelativeDir.isNotBlank()) {
                state.safDirStack + state.currentRelativeDir
            } else {
                state.safDirStack
            }
            _workspaceState.value = state.copy(
                currentRelativeDir = node.relativePath,
                safDirStack = updatedStack,
                errorMessage = null
            )
            refreshWorkspace()
        } else {
            openFile(node)
        }
    }

    fun navigateUp() {
        val state = _workspaceState.value
        val cur = state.currentRelativeDir
        if (cur.isBlank()) return
        if (state.safTreeUri != null) {
            val stack = state.safDirStack
            val parent = stack.lastOrNull() ?: ""
            val nextStack = if (stack.isNotEmpty()) stack.dropLast(1) else emptyList()
            _workspaceState.value = state.copy(currentRelativeDir = parent, safDirStack = nextStack)
        } else {
            val parent = cur.substringBeforeLast('/', "")
            _workspaceState.value = state.copy(currentRelativeDir = parent)
        }
        refreshWorkspace()
    }

    fun openFile(node: WorkspaceNode) {
        val state = _workspaceState.value
        viewModelScope.launch {
            _workspaceState.value = _workspaceState.value.copy(isLoading = true, errorMessage = null)
            val pathOrUri = if (node.isSafUri) node.uriString else node.relativePath
            container.workspaceManager.readFile(state.currentProject, pathOrUri, node.isSafUri)
                .onSuccess { text ->
                    _workspaceState.value = _workspaceState.value.copy(
                        selectedFileNode = node,
                        editorContent = text,
                        editorDirty = false,
                        isLoading = false
                    )
                }
                .onFailure { err ->
                    _workspaceState.value = _workspaceState.value.copy(
                        isLoading = false,
                        errorMessage = err.message ?: "Unable to open file."
                    )
                }
        }
    }

    fun updateEditorContent(text: String) {
        _workspaceState.value = _workspaceState.value.copy(editorContent = text, editorDirty = true)
    }

    fun saveCurrentFile() {
        val state = _workspaceState.value
        val node = state.selectedFileNode ?: return
        viewModelScope.launch {
            val res = if (node.isSafUri) {
                container.workspaceManager.writeSafDocumentUri(node.uriString, state.editorContent)
            } else {
                container.workspaceManager.writeFile(
                    projectName = state.currentProject,
                    relativePath = node.relativePath,
                    content = state.editorContent,
                    safTreeUri = null
                )
            }
            res.onSuccess { msg ->
                _workspaceState.value = _workspaceState.value.copy(
                    editorDirty = false,
                    statusMessage = msg
                )
                refreshWorkspace()
            }.onFailure { err ->
                _workspaceState.value = _workspaceState.value.copy(errorMessage = err.message)
            }
        }
    }

    fun createFolder(name: String) {
        val state = _workspaceState.value
        val path = if (state.currentRelativeDir.isBlank() || state.safTreeUri != null) {
            name.trim()
        } else {
            "${state.currentRelativeDir}/${name.trim()}"
        }
        viewModelScope.launch {
            container.workspaceManager.createFolder(
                projectName = state.currentProject,
                relativePath = path,
                safTreeUri = state.safTreeUri,
                safParentDocId = if (state.safTreeUri != null) state.currentRelativeDir else null
            )
                .onSuccess { msg ->
                    _workspaceState.value = _workspaceState.value.copy(statusMessage = msg)
                    refreshWorkspace()
                }
                .onFailure { err ->
                    _workspaceState.value = _workspaceState.value.copy(errorMessage = err.message)
                }
        }
    }

    fun createFile(name: String, initialContent: String = "") {
        val state = _workspaceState.value
        val path = if (state.currentRelativeDir.isBlank() || state.safTreeUri != null) {
            name.trim()
        } else {
            "${state.currentRelativeDir}/${name.trim()}"
        }
        viewModelScope.launch {
            container.workspaceManager.writeFile(
                projectName = state.currentProject,
                relativePath = path,
                content = initialContent,
                safTreeUri = state.safTreeUri,
                safParentDocId = if (state.safTreeUri != null) state.currentRelativeDir else null
            )
                .onSuccess { msg ->
                    _workspaceState.value = _workspaceState.value.copy(statusMessage = msg)
                    refreshWorkspace()
                }
                .onFailure { err ->
                    _workspaceState.value = _workspaceState.value.copy(errorMessage = err.message)
                }
        }
    }

    fun renameNode(node: WorkspaceNode, newName: String) {
        val state = _workspaceState.value
        viewModelScope.launch {
            val target = if (node.isSafUri) node.uriString else node.relativePath
            container.workspaceManager.renameNode(state.currentProject, target, newName, node.isSafUri)
                .onSuccess { msg ->
                    _workspaceState.value = _workspaceState.value.copy(statusMessage = msg)
                    refreshWorkspace()
                }
                .onFailure { err ->
                    _workspaceState.value = _workspaceState.value.copy(errorMessage = err.message)
                }
        }
    }

    fun deleteNode(node: WorkspaceNode) {
        val state = _workspaceState.value
        viewModelScope.launch {
            val target = if (node.isSafUri) node.uriString else node.relativePath
            container.workspaceManager.deleteNode(state.currentProject, target, node.isSafUri)
                .onSuccess { msg ->
                    val clearedSelection = if (state.selectedFileNode?.id == node.id) null else state.selectedFileNode
                    _workspaceState.value = _workspaceState.value.copy(
                        selectedFileNode = clearedSelection,
                        editorContent = if (clearedSelection == null) "" else state.editorContent,
                        statusMessage = msg
                    )
                    refreshWorkspace()
                }
                .onFailure { err ->
                    _workspaceState.value = _workspaceState.value.copy(errorMessage = err.message)
                }
        }
    }

    fun searchWorkspace(query: String) {
        _workspaceState.value = _workspaceState.value.copy(searchQuery = query)
        if (query.isBlank()) {
            _workspaceState.value = _workspaceState.value.copy(searchResults = emptyList())
            return
        }
        viewModelScope.launch {
            val results = container.workspaceManager.searchFiles(_workspaceState.value.currentProject, query)
            _workspaceState.value = _workspaceState.value.copy(searchResults = results)
        }
    }

    fun runDiagnostics() {
        val state = _workspaceState.value
        viewModelScope.launch {
            val diag = container.workspaceManager.runDiagnostics(state.currentProject)
            _workspaceState.value = _workspaceState.value.copy(
                diagnostics = diag,
                statusMessage = "Diagnostics scanned ${diag.fileCount} files (${diag.issues.size} issues)."
            )
        }
    }

    suspend fun exportCurrentProjectZip(): Result<File> =
        container.workspaceManager.exportProjectZip(_workspaceState.value.currentProject)

    /**
     * AI-powered multi-file workspace command: reads existing structure, calls active AI model
     * to produce structured JSON file actions, and applies them to the real workspace!
     */
    fun runAiWorkspaceCommand(instruction: String) {
        if (instruction.isBlank()) return
        val state = _workspaceState.value
        viewModelScope.launch {
            _workspaceState.value = state.copy(
                isAiWorking = true,
                aiStatusText = "Inspecting workspace & invoking AI architect...",
                errorMessage = null
            )
            val prefs = container.preferencesRepository.preferences.first()
            val provider = container.providerRepository.getProvider(prefs.defaultProviderId)
                ?: container.providerRepository.getProvider("builtin_firebase_gemini")
            if (provider == null) {
                _workspaceState.value = _workspaceState.value.copy(
                    isAiWorking = false,
                    errorMessage = "No AI provider available."
                )
                return@launch
            }
            val tree = container.workspaceManager.buildTreeSummary(state.currentProject)
            val selectedContext = state.selectedFileNode?.let {
                "\nCurrently open file `${it.relativePath}`:\n```\n${state.editorContent.take(6000)}\n```"
            }.orEmpty()

            val prompt = """
                Active project: ${state.currentProject}
                Current folder: ${state.currentRelativeDir.ifBlank { "/" }}
                Existing files:
                $tree
                $selectedContext

                User instruction: $instruction

                Respond ONLY with a valid JSON object containing:
                {
                  "summary": "Brief explanation of changes or analysis",
                  "folders": ["optional/folder/paths"],
                  "files": [
                    {"path": "relative/file.ext", "content": "complete file contents"}
                  ]
                }
                Do not use markdown fences. Return pure JSON.
            """.trimIndent()

            val msg = ChatMessage(
                id = "ws_ai_${UUID.randomUUID().toString().take(8)}",
                sessionId = "workspace",
                role = MessageRole.USER,
                content = prompt
            )

            val buffer = StringBuilder()
            var errorMsg: String? = null
            container.aiExecutionEngine.streamChat(
                provider = provider,
                modelId = prefs.defaultModelId.ifBlank { provider.selectedModelId },
                history = listOf(msg),
                systemPrompt = "You are M-END File Workspace AI Engineer. Output strict JSON only with complete, runnable, non-placeholder code.",
                tools = emptyList(),
                timeoutSeconds = prefs.networkTimeoutSeconds
            ).collect { ev ->
                when (ev) {
                    is AiStreamEvent.TextDelta -> buffer.append(ev.delta)
                    is AiStreamEvent.Completed -> if (ev.fullText.isNotBlank()) {
                        buffer.clear()
                        buffer.append(ev.fullText)
                    }
                    is AiStreamEvent.Error -> errorMsg = ev.message
                    is AiStreamEvent.ToolCallsRequested -> Unit
                }
            }

            if (errorMsg != null) {
                _workspaceState.value = _workspaceState.value.copy(
                    isAiWorking = false,
                    errorMessage = errorMsg
                )
                return@launch
            }

            val raw = buffer.toString().trim()
                .removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
            runCatching {
                val obj = JSONObject(raw)
                val folders = obj.optJSONArray("folders") ?: JSONArray()
                for (i in 0 until folders.length()) {
                    val f = folders.optString(i)
                    if (f.isNotBlank()) {
                        container.workspaceManager.createFolder(state.currentProject, f, state.safTreeUri)
                    }
                }
                val files = obj.optJSONArray("files") ?: JSONArray()
                var written = 0
                for (i in 0 until files.length()) {
                    val fObj = files.optJSONObject(i) ?: continue
                    val path = fObj.optString("path")
                    val content = fObj.optString("content")
                    if (path.isNotBlank()) {
                        container.workspaceManager.writeFile(state.currentProject, path, content, state.safTreeUri)
                        written++
                    }
                }
                val summary = obj.optString("summary").ifBlank { "Applied $written file update(s)." }
                _workspaceState.value = _workspaceState.value.copy(
                    isAiWorking = false,
                    statusMessage = "$summary ($written files written)"
                )
                refreshWorkspace()
            }.onFailure { err ->
                _workspaceState.value = _workspaceState.value.copy(
                    isAiWorking = false,
                    errorMessage = "AI response could not be parsed as file changes: ${err.message}"
                )
            }
        }
    }

    // --- Security Lab ---

    fun setAuthorizationConfirmed(confirmed: Boolean) {
        _securityState.value = _securityState.value.copy(authorizationConfirmed = confirmed, errorMessage = null)
    }

    fun analyzeSelectedApk(context: Context, uri: Uri) {
        if (!_securityState.value.authorizationConfirmed) {
            _securityState.value = _securityState.value.copy(
                errorMessage = "Confirm that you own or have explicit authorization to analyze this APK first."
            )
            return
        }
        viewModelScope.launch {
            var fileName = "selected.apk"
            withContext(Dispatchers.IO) {
                context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                    if (c.moveToFirst()) {
                        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) fileName = c.getString(idx) ?: fileName
                    }
                }
            }
            _securityState.value = _securityState.value.copy(
                isAnalyzing = true,
                progressLabel = "Starting APK inspection...",
                errorMessage = null,
                aiExplanation = ""
            )
            container.apkAnalyzer.analyzeFromUri(uri, fileName) { step ->
                _securityState.value = _securityState.value.copy(progressLabel = step)
            }.onSuccess { report ->
                saveSecurityReport(report)
                _securityState.value = _securityState.value.copy(
                    isAnalyzing = false,
                    activeReport = report,
                    statusMessage = "Completed static audit of ${report.packageName}."
                )
            }.onFailure { err ->
                _securityState.value = _securityState.value.copy(
                    isAnalyzing = false,
                    errorMessage = "APK analysis failed: ${err.message}"
                )
            }
        }
    }

    fun analyzeSelfAppApk(context: Context) {
        if (!_securityState.value.authorizationConfirmed) {
            _securityState.value = _securityState.value.copy(
                errorMessage = "Confirm authorization checkbox above to audit M-END's own installed APK."
            )
            return
        }
        viewModelScope.launch {
            val sourceDir = context.applicationInfo.sourceDir
            _securityState.value = _securityState.value.copy(
                isAnalyzing = true,
                progressLabel = "Auditing M-END APK...",
                errorMessage = null,
                aiExplanation = ""
            )
            container.apkAnalyzer.analyzeApkFile(File(sourceDir), "M-END-self.apk") { step ->
                _securityState.value = _securityState.value.copy(progressLabel = step)
            }.onSuccess { report ->
                saveSecurityReport(report)
                _securityState.value = _securityState.value.copy(
                    isAnalyzing = false,
                    activeReport = report,
                    statusMessage = "Self-audit complete (${report.findings.size} findings)."
                )
            }.onFailure { err ->
                _securityState.value = _securityState.value.copy(
                    isAnalyzing = false,
                    errorMessage = err.message
                )
            }
        }
    }

    fun selectSavedReport(report: ApkAnalysisReport) {
        _securityState.value = _securityState.value.copy(
            activeReport = report,
            aiExplanation = report.aiSummary.orEmpty(),
            errorMessage = null
        )
    }

    fun deleteSavedReport(reportId: String) {
        viewModelScope.launch {
            container.database.securityReportDao().deleteReport(reportId)
            if (_securityState.value.activeReport?.id == reportId) {
                _securityState.value = _securityState.value.copy(activeReport = null)
            }
        }
    }

    fun explainReportWithAi() {
        val report = _securityState.value.activeReport ?: return
        viewModelScope.launch {
            _securityState.value = _securityState.value.copy(
                isExplainingWithAi = true,
                errorMessage = null
            )
            val prefs = container.preferencesRepository.preferences.first()
            val provider = container.providerRepository.getProvider(prefs.defaultProviderId)
                ?: container.providerRepository.getProvider("builtin_firebase_gemini")
            if (provider == null) {
                _securityState.value = _securityState.value.copy(
                    isExplainingWithAi = false,
                    errorMessage = "No AI provider configured."
                )
                return@launch
            }
            val markdown = container.apkAnalyzer.exportReportMarkdown(report).take(9000)
            val prompt = ChatMessage(
                id = "sec_ai_${UUID.randomUUID().toString().take(8)}",
                sessionId = "security_lab",
                role = MessageRole.USER,
                content = "Provide a concise defensive security assessment and remediation plan for this authorized APK analysis:\n\n$markdown"
            )
            val out = StringBuilder()
            var errText: String? = null
            container.aiExecutionEngine.streamChat(
                provider = provider,
                modelId = prefs.defaultModelId.ifBlank { provider.selectedModelId },
                history = listOf(prompt),
                systemPrompt = "You are M-END Security Lab AI Analyst. Provide strictly defensive, actionable remediation guidance.",
                tools = emptyList(),
                timeoutSeconds = prefs.networkTimeoutSeconds
            ).collect { ev ->
                when (ev) {
                    is AiStreamEvent.TextDelta -> {
                        out.append(ev.delta)
                        _securityState.value = _securityState.value.copy(aiExplanation = out.toString())
                    }
                    is AiStreamEvent.Completed -> {
                        val full = if (ev.fullText.isNotBlank()) ev.fullText else out.toString()
                        _securityState.value = _securityState.value.copy(aiExplanation = full)
                        val updated = report.copy(aiSummary = full)
                        saveSecurityReport(updated)
                    }
                    is AiStreamEvent.Error -> errText = ev.message
                    is AiStreamEvent.ToolCallsRequested -> Unit
                }
            }
            _securityState.value = _securityState.value.copy(
                isExplainingWithAi = false,
                errorMessage = errText
            )
        }
    }

    fun buildReportMarkdown(report: ApkAnalysisReport): String =
        container.apkAnalyzer.exportReportMarkdown(report)

    fun clearWorkspaceMessages() {
        _workspaceState.value = _workspaceState.value.copy(statusMessage = null, errorMessage = null)
    }

    private suspend fun saveSecurityReport(report: ApkAnalysisReport) {
        container.database.securityReportDao().upsertReport(
            SecurityReportEntity(
                id = report.id,
                fileName = report.fileName,
                packageName = report.packageName,
                versionName = report.versionName,
                sha256 = report.sha256,
                reportJson = container.apkAnalyzer.reportToJson(report),
                analyzedAt = report.analyzedAt
            )
        )
    }

    class Factory(private val container: MEndContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            WorkspaceSecurityViewModel(container) as T
    }
}
