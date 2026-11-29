package com.example.mcp

import com.example.core.model.McpExecutionRecord
import com.example.core.model.McpPromptInfo
import com.example.core.model.McpResourceInfo
import com.example.core.model.McpServerConfig
import com.example.core.model.McpToolInfo
import com.example.core.model.McpTransport
import com.example.core.security.CryptoVault
import com.example.data.db.McpDao
import com.example.data.db.McpHistoryEntity
import com.example.data.db.McpServerEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

class McpClientManager(
    private val mcpDao: McpDao,
    private val cryptoVault: CryptoVault,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val sessionHeaders = ConcurrentHashMap<String, String>()

    fun observeServers(): Flow<List<McpServerConfig>> =
        mcpDao.observeServers().map { list -> list.map { it.toDomain() } }

    suspend fun getConnectedServers(): List<McpServerConfig> =
        mcpDao.getAllServers().map { it.toDomain() }.filter { it.isConnected }

    fun observeHistory(): Flow<List<McpExecutionRecord>> =
        mcpDao.observeHistory().map { list ->
            list.map {
                McpExecutionRecord(
                    id = it.id,
                    serverId = it.serverId,
                    serverName = it.serverName,
                    toolName = it.toolName,
                    argumentsJson = it.argumentsJson,
                    resultText = it.resultText,
                    succeeded = it.succeeded,
                    timestamp = it.timestamp
                )
            }
        }

    suspend fun saveServer(
        id: String? = null,
        name: String,
        url: String,
        transport: McpTransport,
        authHeaderName: String,
        authToken: String?
    ): Result<McpServerConfig> = runCatching {
        val cleanUrl = url.trim()
        require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            "MCP server URL must start with https:// or http://"
        }
        val serverId = id ?: "mcp_${UUID.randomUUID().toString().take(10)}"
        val existing = id?.let { mcpDao.getServer(it) }
        val config = McpServerConfig(
            id = serverId,
            name = name.trim().ifBlank { "MCP Server" },
            url = cleanUrl,
            transport = transport,
            authHeaderName = authHeaderName.trim().ifBlank { "Authorization" },
            isConnected = existing?.isConnected ?: false,
            serverInfoText = existing?.serverInfoText.orEmpty(),
            capabilitiesSummary = existing?.capabilitiesSummary.orEmpty(),
            tools = existing?.toDomain()?.tools ?: emptyList(),
            resources = existing?.toDomain()?.resources ?: emptyList(),
            prompts = existing?.toDomain()?.prompts ?: emptyList(),
            lastError = null,
            lastConnectedAt = existing?.lastConnectedAt
        )
        if (authToken != null) {
            cryptoVault.saveSecret("mcp_token_$serverId", authToken.trim())
        }
        mcpDao.upsertServer(config.toEntity())
        config
    }

    suspend fun connectAndDiscover(serverId: String): Result<McpServerConfig> = withContext(Dispatchers.IO) {
        val existingEntity = mcpDao.getServer(serverId)
            ?: return@withContext Result.failure(IllegalArgumentException("MCP server not found."))
        val server = existingEntity.toDomain()
        val authToken = cryptoVault.readSecret("mcp_token_$serverId")

        runCatching {
            val initParams = JSONObject().apply {
                put("protocolVersion", "2024-11-05")
                put("capabilities", JSONObject())
                put("clientInfo", JSONObject().apply {
                    put("name", "M-END")
                    put("version", "1.0.0")
                })
            }
            val initResult = sendJsonRpc(server, authToken, "initialize", initParams, id = 1)
            val serverInfo = initResult.optJSONObject("serverInfo")?.let {
                "${it.optString("name", "MCP")} v${it.optString("version", "?")}"
            } ?: "Connected MCP Server"
            val capsObj = initResult.optJSONObject("capabilities") ?: JSONObject()
            val capsSummary = buildList {
                if (capsObj.has("tools")) add("tools")
                if (capsObj.has("resources")) add("resources")
                if (capsObj.has("prompts")) add("prompts")
            }.joinToString(", ").ifBlank { "standard" }

            // Best-effort initialized notification
            runCatching {
                sendNotification(server, authToken, "notifications/initialized")
            }

            // Discover tools
            val tools = runCatching {
                val toolsRes = sendJsonRpc(server, authToken, "tools/list", JSONObject(), id = 2)
                val arr = toolsRes.optJSONArray("tools") ?: JSONArray()
                val existingToggleMap = server.tools.associate { it.name to it.isEnabled }
                (0 until arr.length()).mapNotNull { i ->
                    val t = arr.optJSONObject(i) ?: return@mapNotNull null
                    val tName = t.optString("name")
                    if (tName.isBlank()) return@mapNotNull null
                    val schema = t.optJSONObject("inputSchema")?.toString(2) ?: "{}"
                    val desc = t.optString("description")
                    val sensitive = tName.contains("delete", true) ||
                        tName.contains("write", true) ||
                        tName.contains("exec", true) ||
                        tName.contains("shell", true) ||
                        desc.contains("destructive", true)
                    McpToolInfo(
                        name = tName,
                        description = desc.ifBlank { "MCP tool $tName" },
                        inputSchemaJson = schema,
                        isEnabled = existingToggleMap[tName] ?: true,
                        isSensitive = sensitive
                    )
                }
            }.getOrDefault(emptyList())

            // Discover resources
            val resources = runCatching {
                val resObj = sendJsonRpc(server, authToken, "resources/list", JSONObject(), id = 3)
                val arr = resObj.optJSONArray("resources") ?: JSONArray()
                (0 until arr.length()).mapNotNull { i ->
                    val r = arr.optJSONObject(i) ?: return@mapNotNull null
                    McpResourceInfo(
                        uri = r.optString("uri"),
                        name = r.optString("name"),
                        mimeType = r.optString("mimeType").ifBlank { null },
                        description = r.optString("description").ifBlank { null }
                    )
                }
            }.getOrDefault(emptyList())

            // Discover prompts
            val prompts = runCatching {
                val pObj = sendJsonRpc(server, authToken, "prompts/list", JSONObject(), id = 4)
                val arr = pObj.optJSONArray("prompts") ?: JSONArray()
                (0 until arr.length()).mapNotNull { i ->
                    val p = arr.optJSONObject(i) ?: return@mapNotNull null
                    McpPromptInfo(
                        name = p.optString("name"),
                        description = p.optString("description").ifBlank { null }
                    )
                }
            }.getOrDefault(emptyList())

            val connected = server.copy(
                isConnected = true,
                serverInfoText = serverInfo,
                capabilitiesSummary = capsSummary,
                tools = tools,
                resources = resources,
                prompts = prompts,
                lastError = null,
                lastConnectedAt = System.currentTimeMillis()
            )
            mcpDao.upsertServer(connected.toEntity())
            connected
        }.onFailure { err ->
            mcpDao.upsertServer(
                server.copy(
                    isConnected = false,
                    lastError = err.message ?: "MCP connection failed"
                ).toEntity()
            )
        }
    }

    suspend fun disconnect(serverId: String) {
        sessionHeaders.remove(serverId)
        val existing = mcpDao.getServer(serverId)?.toDomain() ?: return
        mcpDao.upsertServer(existing.copy(isConnected = false).toEntity())
    }

    suspend fun setToolEnabled(serverId: String, toolName: String, enabled: Boolean) {
        val existing = mcpDao.getServer(serverId)?.toDomain() ?: return
        val updatedTools = existing.tools.map { if (it.name == toolName) it.copy(isEnabled = enabled) else it }
        mcpDao.upsertServer(existing.copy(tools = updatedTools).toEntity())
    }

    suspend fun removeServer(serverId: String) {
        sessionHeaders.remove(serverId)
        cryptoVault.deleteSecret("mcp_token_$serverId")
        mcpDao.deleteServer(serverId)
    }

    suspend fun callTool(
        serverId: String,
        toolName: String,
        argumentsJson: String
    ): Result<String> = withContext(Dispatchers.IO) {
        val entity = mcpDao.getServer(serverId)
            ?: return@withContext Result.failure(IllegalArgumentException("MCP server not found."))
        val server = entity.toDomain()
        if (!server.isConnected) {
            return@withContext Result.failure(IllegalStateException("MCP server '${server.name}' is disconnected."))
        }
        val tool = server.tools.firstOrNull { it.name == toolName }
            ?: return@withContext Result.failure(IllegalArgumentException("Tool '$toolName' not found on '${server.name}'."))
        if (!tool.isEnabled) {
            return@withContext Result.failure(IllegalStateException("Tool '$toolName' is disabled in MCP Connections."))
        }

        val argsObj = runCatching { JSONObject(argumentsJson.ifBlank { "{}" }) }.getOrElse {
            return@withContext Result.failure(IllegalArgumentException("Invalid JSON arguments: ${it.message}"))
        }

        // Validate required parameters against inputSchema
        runCatching {
            val schemaObj = JSONObject(tool.inputSchemaJson)
            val required = schemaObj.optJSONArray("required")
            if (required != null) {
                for (i in 0 until required.length()) {
                    val reqKey = required.optString(i)
                    if (reqKey.isNotBlank() && !argsObj.has(reqKey)) {
                        return@withContext Result.failure(
                            IllegalArgumentException("Missing required MCP argument '$reqKey' for tool '$toolName'.")
                        )
                    }
                }
            }
        }

        val authToken = cryptoVault.readSecret("mcp_token_$serverId")
        val result = runCatching {
            val params = JSONObject().apply {
                put("name", toolName)
                put("arguments", argsObj)
            }
            val rpcResult = sendJsonRpc(server, authToken, "tools/call", params, id = 100)
            val contentArr = rpcResult.optJSONArray("content")
            if (contentArr != null && contentArr.length() > 0) {
                (0 until contentArr.length()).mapNotNull { i ->
                    val item = contentArr.optJSONObject(i)
                    item?.optString("text")?.ifBlank { item.toString() }
                }.joinToString("\n")
            } else {
                rpcResult.toString(2)
            }
        }

        mcpDao.insertHistory(
            McpHistoryEntity(
                id = "mcph_${UUID.randomUUID().toString().take(10)}",
                serverId = server.id,
                serverName = server.name,
                toolName = toolName,
                argumentsJson = argsObj.toString(),
                resultText = result.getOrElse { it.message ?: "Error" }.take(2000),
                succeeded = result.isSuccess,
                timestamp = System.currentTimeMillis()
            )
        )
        result
    }

    private fun sendJsonRpc(
        server: McpServerConfig,
        authToken: String,
        method: String,
        params: JSONObject,
        id: Int
    ): JSONObject {
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }
        val reqBuilder = Request.Builder()
            .url(server.url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Accept", "application/json, text/event-stream")
            .header("Content-Type", "application/json")
        sessionHeaders[server.id]?.let { reqBuilder.header("Mcp-Session-Id", it) }
        if (authToken.isNotBlank()) {
            val headerVal = if (server.authHeaderName.equals("Authorization", true) && !authToken.startsWith("Bearer ", true)) {
                "Bearer $authToken"
            } else {
                authToken
            }
            reqBuilder.header(server.authHeaderName, headerVal)
        }

        client.newCall(reqBuilder.build()).execute().use { resp ->
            resp.header("Mcp-Session-Id")?.let { sessionHeaders[server.id] = it }
            val rawBody = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("MCP HTTP ${resp.code}: ${rawBody.take(240).ifBlank { resp.message }}")
            }
            val jsonPayload = extractJsonFromRpcOrSse(rawBody)
            val root = JSONObject(jsonPayload)
            if (root.has("error") && !root.isNull("error")) {
                val errObj = root.getJSONObject("error")
                throw IllegalStateException("MCP Error ${errObj.optInt("code")}: ${errObj.optString("message")}")
            }
            return root.optJSONObject("result") ?: JSONObject()
        }
    }

    private fun sendNotification(server: McpServerConfig, authToken: String, method: String) {
        val payload = JSONObject().apply {
            put("jsonrpc", "2.0")
            put("method", method)
        }
        val reqBuilder = Request.Builder()
            .url(server.url)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Content-Type", "application/json")
        sessionHeaders[server.id]?.let { reqBuilder.header("Mcp-Session-Id", it) }
        if (authToken.isNotBlank()) {
            val headerVal = if (server.authHeaderName.equals("Authorization", true) && !authToken.startsWith("Bearer ", true)) {
                "Bearer $authToken"
            } else {
                authToken
            }
            reqBuilder.header(server.authHeaderName, headerVal)
        }
        client.newCall(reqBuilder.build()).execute().close()
    }

    private fun extractJsonFromRpcOrSse(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{")) return trimmed
        // Parse SSE event stream lines ("data: {...}")
        val dataLines = trimmed.lines()
            .filter { it.startsWith("data:") }
            .map { it.removePrefix("data:").trim() }
            .filter { it.startsWith("{") }
        return dataLines.lastOrNull()
            ?: throw IllegalStateException("Unexpected MCP response format: ${trimmed.take(140)}")
    }

    private fun McpServerConfig.toEntity() = McpServerEntity(
        id = id,
        name = name,
        url = url,
        transport = transport.name,
        authHeaderName = authHeaderName,
        isConnected = isConnected,
        serverInfoText = serverInfoText,
        capabilitiesSummary = capabilitiesSummary,
        toolsJson = JSONArray().apply {
            tools.forEach { t ->
                put(JSONObject().apply {
                    put("name", t.name)
                    put("description", t.description)
                    put("inputSchemaJson", t.inputSchemaJson)
                    put("isEnabled", t.isEnabled)
                    put("isSensitive", t.isSensitive)
                })
            }
        }.toString(),
        resourcesJson = JSONArray().apply {
            resources.forEach { r ->
                put(JSONObject().apply {
                    put("uri", r.uri)
                    put("name", r.name)
                    put("mimeType", r.mimeType ?: "")
                    put("description", r.description ?: "")
                })
            }
        }.toString(),
        promptsJson = JSONArray().apply {
            prompts.forEach { p ->
                put(JSONObject().apply {
                    put("name", p.name)
                    put("description", p.description ?: "")
                })
            }
        }.toString(),
        lastError = lastError,
        lastConnectedAt = lastConnectedAt
    )

    private fun McpServerEntity.toDomain(): McpServerConfig {
        val toolsList = runCatching {
            val arr = JSONArray(toolsJson)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                McpToolInfo(
                    name = obj.optString("name"),
                    description = obj.optString("description"),
                    inputSchemaJson = obj.optString("inputSchemaJson", "{}"),
                    isEnabled = obj.optBoolean("isEnabled", true),
                    isSensitive = obj.optBoolean("isSensitive", false)
                )
            }
        }.getOrDefault(emptyList())
        val resList = runCatching {
            val arr = JSONArray(resourcesJson)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                McpResourceInfo(
                    uri = obj.optString("uri"),
                    name = obj.optString("name"),
                    mimeType = obj.optString("mimeType").ifBlank { null },
                    description = obj.optString("description").ifBlank { null }
                )
            }
        }.getOrDefault(emptyList())
        val promptList = runCatching {
            val arr = JSONArray(promptsJson)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                McpPromptInfo(
                    name = obj.optString("name"),
                    description = obj.optString("description").ifBlank { null }
                )
            }
        }.getOrDefault(emptyList())

        return McpServerConfig(
            id = id,
            name = name,
            url = url,
            transport = runCatching { McpTransport.valueOf(transport) }.getOrDefault(McpTransport.STREAMABLE_HTTP),
            authHeaderName = authHeaderName,
            isConnected = isConnected,
            serverInfoText = serverInfoText,
            capabilitiesSummary = capabilitiesSummary,
            tools = toolsList,
            resources = resList,
            prompts = promptList,
            lastError = lastError,
            lastConnectedAt = lastConnectedAt
        )
    }
}
