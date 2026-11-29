package com.example.aiengine

import com.example.core.model.McpServerConfig
import com.example.core.model.SkillDefinition
import com.example.core.model.SkillPermission
import com.example.mcp.McpClientManager
import com.example.skills.SkillRepository
import com.example.voice.VoiceController
import com.example.workspace.WorkspaceManager
import org.json.JSONObject

data class PendingToolConfirmation(
    val toolName: String,
    val source: String,
    val description: String,
    val argumentsJson: String
)

class ToolExecutionEngine(
    private val workspaceManager: WorkspaceManager,
    private val skillRepository: SkillRepository,
    private val mcpClientManager: McpClientManager,
    private val voiceController: VoiceController
) {

    fun collectAvailableTools(
        activeSkill: SkillDefinition?,
        mcpServers: List<McpServerConfig>
    ): List<AiToolDeclaration> {
        val list = mutableListOf<AiToolDeclaration>()

        val hasRead = activeSkill == null ||
            activeSkill.isBuiltIn ||
            SkillPermission.WORKSPACE_READ in activeSkill.grantedPermissions
        val hasWrite = activeSkill == null ||
            activeSkill.isBuiltIn ||
            SkillPermission.WORKSPACE_WRITE in activeSkill.grantedPermissions
        val hasAppLaunch = activeSkill == null ||
            activeSkill.isBuiltIn ||
            SkillPermission.APP_LAUNCH in activeSkill.grantedPermissions

        if (hasRead) {
            list += AiToolDeclaration(
                name = "workspace_list_files",
                description = "List files and folders inside the active workspace directory.",
                properties = mapOf("relativeDir" to ("string" to "Subdirectory path relative to workspace root, or empty string for root")),
                required = emptyList()
            )
            list += AiToolDeclaration(
                name = "workspace_read_file",
                description = "Read the text content of a file in the active workspace.",
                properties = mapOf("path" to ("string" to "Relative file path in the workspace")),
                required = listOf("path")
            )
            list += AiToolDeclaration(
                name = "workspace_search_files",
                description = "Search workspace filenames and file contents for a query string.",
                properties = mapOf("query" to ("string" to "Keyword or filename to search")),
                required = listOf("query")
            )
            list += AiToolDeclaration(
                name = "workspace_diagnostics",
                description = "Run syntax, JSON, XML, and delimiter diagnostics across the workspace.",
                properties = emptyMap(),
                required = emptyList()
            )
        }

        if (hasWrite) {
            list += AiToolDeclaration(
                name = "workspace_create_folder",
                description = "Create a new folder in the active workspace.",
                properties = mapOf("path" to ("string" to "Relative folder path to create")),
                required = listOf("path")
            )
            list += AiToolDeclaration(
                name = "workspace_write_file",
                description = "Create or overwrite a file in the active workspace with full code or text content.",
                properties = mapOf(
                    "path" to ("string" to "Relative file path, e.g. app.py or src/Main.kt"),
                    "content" to ("string" to "Complete file contents")
                ),
                required = listOf("path", "content")
            )
            list += AiToolDeclaration(
                name = "workspace_delete_item",
                description = "Delete a file or folder in the active workspace.",
                properties = mapOf("path" to ("string" to "Relative path to delete")),
                required = listOf("path")
            )
        }

        if (hasAppLaunch) {
            list += AiToolDeclaration(
                name = "android_launch_app",
                description = "Open an installed Android application by name using Android PackageManager.",
                properties = mapOf("appName" to ("string" to "Application name such as YouTube, Settings, Chrome")),
                required = listOf("appName")
            )
            list += AiToolDeclaration(
                name = "youtube_search",
                description = "Open YouTube search results for a query.",
                properties = mapOf("query" to ("string" to "Song, video, or channel search query")),
                required = listOf("query")
            )
        }

        // Connected MCP tools (only enabled tools)
        mcpServers.filter { it.isConnected }.forEach { server ->
            server.tools.filter { it.isEnabled }.forEach { tool ->
                list += AiToolDeclaration(
                    name = "mcp__${server.id}__${tool.name}",
                    description = "[MCP: ${server.name}] ${tool.description}",
                    properties = mapOf("argumentsJson" to ("string" to "JSON object matching schema: ${tool.inputSchemaJson.take(240)}")),
                    required = emptyList()
                )
            }
        }

        return list
    }

    fun requiresConfirmation(
        call: AiToolCall,
        requireToolConfirmation: Boolean,
        mcpServers: List<McpServerConfig>
    ): PendingToolConfirmation? {
        if (call.name == "workspace_delete_item") {
            return PendingToolConfirmation(
                toolName = call.name,
                source = "Workspace",
                description = "Delete file or folder in workspace: ${call.argumentsJson}",
                argumentsJson = call.argumentsJson
            )
        }
        if (call.name.startsWith("mcp__")) {
            val parts = call.name.split("__", limit = 3)
            val serverId = parts.getOrNull(1).orEmpty()
            val tName = parts.getOrNull(2).orEmpty()
            val tool = mcpServers.firstOrNull { it.id == serverId }?.tools?.firstOrNull { it.name == tName }
            if (requireToolConfirmation || tool?.isSensitive == true) {
                return PendingToolConfirmation(
                    toolName = tName,
                    source = "MCP Server",
                    description = "Execute MCP tool '$tName' with args: ${call.argumentsJson}",
                    argumentsJson = call.argumentsJson
                )
            }
        }
        return null
    }

    suspend fun executeTool(
        call: AiToolCall,
        projectName: String,
        safTreeUri: String?,
        activeSkill: SkillDefinition?
    ): Result<String> {
        val args = runCatching { JSONObject(call.argumentsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val result: Result<String> = when {
            call.name == "workspace_list_files" -> {
                val rel = args.optString("relativeDir")
                workspaceManager.listNodes(projectName, rel, safTreeUri).map { nodes ->
                    if (nodes.isEmpty()) "(Empty directory)"
                    else nodes.joinToString("\n") { n ->
                        if (n.isDirectory) "[DIR] ${n.relativePath}" else "[FILE] ${n.relativePath} (${n.sizeBytes} B)"
                    }
                }
            }
            call.name == "workspace_read_file" -> {
                val path = args.optString("path")
                workspaceManager.readFile(projectName, path, isSafUri = !safTreeUri.isNullOrBlank() && path.startsWith("content://"))
            }
            call.name == "workspace_search_files" -> {
                val q = args.optString("query")
                val matches = workspaceManager.searchFiles(projectName, q)
                Result.success(
                    if (matches.isEmpty()) "No matches for '$q'."
                    else matches.joinToString("\n") { it.relativePath }
                )
            }
            call.name == "workspace_diagnostics" -> {
                val diag = workspaceManager.runDiagnostics(projectName)
                Result.success(
                    buildString {
                        appendLine("Scanned ${diag.fileCount} files.")
                        diag.gitBranch?.let { appendLine("Git HEAD: $it") }
                        if (diag.issues.isEmpty()) appendLine("No syntax/JSON/XML issues detected.")
                        else diag.issues.forEach { appendLine("Issue: $it") }
                    }
                )
            }
            call.name == "workspace_create_folder" -> {
                val path = args.optString("path")
                workspaceManager.createFolder(projectName, path, safTreeUri)
            }
            call.name == "workspace_write_file" -> {
                val path = args.optString("path")
                val content = args.optString("content")
                workspaceManager.writeFile(projectName, path, content, safTreeUri)
            }
            call.name == "workspace_delete_item" -> {
                val path = args.optString("path")
                workspaceManager.deleteNode(projectName, path, isSafUri = path.startsWith("content://"))
            }
            call.name == "android_launch_app" -> {
                val appName = args.optString("appName")
                voiceController.launchInstalledApp(appName)
            }
            call.name == "youtube_search" -> {
                val query = args.optString("query")
                voiceController.openYouTubeSearch(query)
            }
            call.name.startsWith("mcp__") -> {
                val parts = call.name.split("__", limit = 3)
                val serverId = parts.getOrNull(1).orEmpty()
                val toolName = parts.getOrNull(2).orEmpty()
                val nestedArgs = args.optString("argumentsJson").ifBlank { call.argumentsJson }
                mcpClientManager.callTool(serverId, toolName, nestedArgs)
            }
            else -> Result.failure(IllegalArgumentException("Unknown tool: ${call.name}"))
        }

        if (activeSkill != null) {
            skillRepository.logExecution(
                skillId = activeSkill.id,
                skillName = activeSkill.name,
                toolName = call.name,
                status = if (result.isSuccess) "SUCCESS" else "FAILED",
                summary = result.getOrElse { it.message ?: "Error" }.take(180)
            )
        }
        return result
    }
}
