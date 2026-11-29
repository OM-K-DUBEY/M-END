package com.example.core.model

enum class GlassThemeMode(val label: String) {
    DARK("Obsidian Dark Glass"),
    LIGHT("Frosted Ice Glass")
}

enum class AiProviderFormat(val displayName: String, val defaultEndpointNote: String) {
    FIREBASE_GEMINI("Built-in Gemini (Firebase AI Logic)", "App Check attested • No API key needed"),
    OPENAI_COMPATIBLE("OpenAI-Compatible API", "POST /v1/chat/completions • GET /v1/models"),
    ANTHROPIC_MESSAGES("Anthropic Messages API", "POST /v1/messages"),
    GEMINI_REST("Google Gemini REST (Custom Key)", "POST /v1beta/models/{model}:streamGenerateContent")
}

data class AiModelInfo(
    val id: String,
    val displayName: String,
    val providerId: String,
    val contextWindow: Int? = null,
    val supportsStreaming: Boolean = true,
    val supportsTools: Boolean = true,
    val supportsVision: Boolean = false,
    val description: String = ""
)

data class AiProviderConfig(
    val id: String,
    val name: String,
    val format: AiProviderFormat,
    val baseUrl: String,
    val modelDiscoveryEndpoint: String = "/models",
    val selectedModelId: String,
    val customHeadersJson: String = "{}",
    val isBuiltIn: Boolean = false,
    val isDefault: Boolean = false,
    val temperature: Float = 0.4f,
    val maxTokens: Int = 4096,
    val supportsStreaming: Boolean = true,
    val supportsTools: Boolean = true,
    val supportsMultimodal: Boolean = false,
    val availableModels: List<AiModelInfo> = emptyList(),
    val lastVerifiedAt: Long? = null,
    val lastError: String? = null
)

enum class SkillPermission(val title: String, val riskNote: String) {
    WORKSPACE_READ("Workspace Read", "Allows reading files in the active project workspace."),
    WORKSPACE_WRITE("Workspace Write", "Allows creating, modifying, or deleting workspace files."),
    NETWORK_FETCH("External Network", "Allows making outbound HTTP requests defined by the skill."),
    APP_LAUNCH("Android App Intents", "Allows resolving and opening installed Android apps or YouTube URLs."),
    SECURITY_ANALYZE("Security Lab Access", "Allows inspecting selected APKs and generating audit findings.")
}

data class SkillToolDefinition(
    val name: String,
    val description: String,
    val parametersSummary: String,
    val requiresConfirmation: Boolean = false
)

data class SkillDefinition(
    val id: String,
    val name: String,
    val description: String,
    val version: String,
    val repositoryUrl: String,
    val repositoryOwner: String,
    val repositoryName: String,
    val stars: Int = 0,
    val format: String = "mend-skill.json",
    val dependencies: List<String> = emptyList(),
    val requiredPermissions: List<SkillPermission> = emptyList(),
    val grantedPermissions: List<SkillPermission> = emptyList(),
    val tools: List<SkillToolDefinition> = emptyList(),
    val systemInstructions: String,
    val documentation: String,
    val isEnabled: Boolean = true,
    val isBuiltIn: Boolean = false,
    val isValidated: Boolean = true,
    val validationNote: String = "Verified manifest",
    val installedAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class SkillExecutionLog(
    val id: String,
    val skillId: String,
    val skillName: String,
    val toolName: String,
    val status: String,
    val summary: String,
    val timestamp: Long = System.currentTimeMillis()
)

enum class MessageRole {
    USER, ASSISTANT, TOOL, SYSTEM
}

data class AttachmentRef(
    val id: String,
    val name: String,
    val mimeType: String,
    val uriString: String,
    val sizeBytes: Long = 0L,
    val isImage: Boolean = false,
    val textPreview: String? = null
)

data class ToolCallTrace(
    val id: String,
    val toolName: String,
    val source: String,
    val argumentsPreview: String,
    val status: String,
    val outputPreview: String,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatMessage(
    val id: String,
    val sessionId: String,
    val role: MessageRole,
    val content: String,
    val attachments: List<AttachmentRef> = emptyList(),
    val toolTraces: List<ToolCallTrace> = emptyList(),
    val providerName: String = "",
    val modelId: String = "",
    val skillName: String = "",
    val isStreaming: Boolean = false,
    val isError: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class ChatSession(
    val id: String,
    val title: String,
    val providerId: String,
    val modelId: String,
    val activeSkillId: String,
    val workspaceName: String,
    val workspaceUri: String? = null,
    val taskProgressNote: String = "Ready",
    val messageCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

data class WorkspaceNode(
    val id: String,
    val name: String,
    val relativePath: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModified: Long = 0L,
    val uriString: String,
    val isSafUri: Boolean = false,
    val extension: String = ""
)

enum class McpTransport(val label: String) {
    STREAMABLE_HTTP("Streamable HTTP (JSON-RPC 2.0)"),
    SSE_HTTP("HTTP + SSE Endpoint")
}

data class McpToolInfo(
    val name: String,
    val description: String,
    val inputSchemaJson: String,
    val isEnabled: Boolean = true,
    val isSensitive: Boolean = false
)

data class McpResourceInfo(
    val uri: String,
    val name: String,
    val mimeType: String? = null,
    val description: String? = null
)

data class McpPromptInfo(
    val name: String,
    val description: String? = null
)

data class McpServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val transport: McpTransport = McpTransport.STREAMABLE_HTTP,
    val authHeaderName: String = "Authorization",
    val isConnected: Boolean = false,
    val serverInfoText: String = "",
    val capabilitiesSummary: String = "",
    val tools: List<McpToolInfo> = emptyList(),
    val resources: List<McpResourceInfo> = emptyList(),
    val prompts: List<McpPromptInfo> = emptyList(),
    val lastError: String? = null,
    val lastConnectedAt: Long? = null
)

data class McpExecutionRecord(
    val id: String,
    val serverId: String,
    val serverName: String,
    val toolName: String,
    val argumentsJson: String,
    val resultText: String,
    val succeeded: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

enum class SeverityLevel(val label: String) {
    CRITICAL("CRITICAL"),
    HIGH("HIGH"),
    MEDIUM("MEDIUM"),
    LOW("LOW"),
    INFO("INFO")
}

data class ApkPermissionFinding(
    val name: String,
    val protectionHint: String,
    val riskLevel: SeverityLevel,
    val explanation: String
)

data class ApkVulnerabilityFinding(
    val title: String,
    val category: String,
    val severity: SeverityLevel,
    val evidence: String,
    val recommendation: String
)

data class ApkAnalysisReport(
    val id: String,
    val fileName: String,
    val fileSizeBytes: Long,
    val sha256: String,
    val packageName: String,
    val versionName: String,
    val versionCode: String,
    val minSdk: String,
    val targetSdk: String,
    val debuggable: Boolean,
    val allowBackup: Boolean,
    val usesCleartextTraffic: Boolean,
    val dexCount: Int,
    val dexTotalMethodsEstimate: Int,
    val nativeAbis: List<String>,
    val certificateSummary: String,
    val permissions: List<ApkPermissionFinding>,
    val exportedComponents: List<String>,
    val detectedEndpoints: List<String>,
    val findings: List<ApkVulnerabilityFinding>,
    val fileTreeSummary: List<String>,
    val analyzedAt: Long = System.currentTimeMillis(),
    val aiSummary: String? = null
)

data class InstalledAppInfo(
    val appName: String,
    val packageName: String
)

data class VoiceCommandRecord(
    val id: String,
    val transcript: String,
    val actionTaken: String,
    val succeeded: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)
