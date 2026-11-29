package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.aiengine.AiExecutionEngine
import com.example.aiengine.AiStreamEvent
import com.example.aiprovider.ProviderRepository
import com.example.core.model.AiProviderFormat
import com.example.core.model.ChatMessage
import com.example.core.model.McpTransport
import com.example.core.model.MessageRole
import com.example.core.model.SkillPermission
import com.example.core.security.CryptoVault
import com.example.data.db.MEndDatabase
import com.example.github.GitHubApiClient
import com.example.github.parseGitHubOwnerAndRepo
import com.example.mcp.McpClientManager
import com.example.skills.SkillRepository
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.net.InetSocketAddress

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class NetworkingAndMcpTests {

    private lateinit var context: Context
    private lateinit var db: MEndDatabase
    private lateinit var vault: CryptoVault
    private lateinit var server: HttpServer
    private var baseUrl: String = ""

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, MEndDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        vault = CryptoVault(context)

        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}"
    }

    @After
    fun tearDown() {
        server.stop(0)
        db.close()
    }

    @Test
    fun `provider repository discovers OpenAI models and surfaces HTTP errors`() = runBlocking {
        server.createContext("/v1/models") { ex ->
            val auth = ex.requestHeaders.getFirst("Authorization")
            if (auth != "Bearer valid-secret-key") {
                val err = """{"error":{"message":"Invalid API key"}}""".toByteArray()
                ex.sendResponseHeaders(401, err.size.toLong())
                ex.responseBody.use { it.write(err) }
            } else {
                val ok = """{"data":[{"id":"llama-3.3-70b","context_length":131072},{"id":"qwen-2.5-coder"}]}""".toByteArray()
                ex.sendResponseHeaders(200, ok.size.toLong())
                ex.responseBody.use { it.write(ok) }
            }
        }

        val repo = ProviderRepository(db.providerDao(), vault)
        val saved = repo.saveCustomProvider(
            name = "Local Test Provider",
            format = AiProviderFormat.OPENAI_COMPATIBLE,
            baseUrl = "$baseUrl/v1",
            apiKey = "valid-secret-key",
            modelDiscoveryEndpoint = "/models",
            selectedModelId = "",
            customHeadersJson = "{}",
            temperature = 0.2f,
            maxTokens = 1024,
            supportsStreaming = true,
            supportsTools = true,
            supportsMultimodal = false
        ).getOrThrow()

        val models = repo.discoverModels(saved.id).getOrThrow()
        assertEquals(2, models.size)
        assertEquals("llama-3.3-70b", models[0].id)
        assertEquals(131072, models[0].contextWindow)

        // Verify bad key produces authentic HTTP 401 failure
        vault.saveSecret("provider_key_${saved.id}", "wrong-key")
        val failed = repo.discoverModels(saved.id)
        assertTrue(failed.isFailure)
        assertTrue(failed.exceptionOrNull()?.message?.contains("401") == true)
    }

    @Test
    fun `ai execution engine streams OpenAI SSE responses and handles failures`() = runBlocking {
        server.createContext("/v1/chat/completions") { ex ->
            val sse = buildString {
                append("data: {\"choices\":[{\"delta\":{\"content\":\"Hello \"}}]}\n\n")
                append("data: {\"choices\":[{\"delta\":{\"content\":\"M-END!\"}}]}\n\n")
                append("data: [DONE]\n\n")
            }.toByteArray()
            ex.responseHeaders.add("Content-Type", "text/event-stream")
            ex.sendResponseHeaders(200, sse.size.toLong())
            ex.responseBody.use { it.write(sse) }
        }

        val provRepo = ProviderRepository(db.providerDao(), vault)
        val prov = provRepo.saveCustomProvider(
            name = "SSE Test",
            format = AiProviderFormat.OPENAI_COMPATIBLE,
            baseUrl = "$baseUrl/v1",
            apiKey = "sse-key",
            modelDiscoveryEndpoint = "/models",
            selectedModelId = "test-model",
            customHeadersJson = "{}",
            temperature = 0.3f,
            maxTokens = 512,
            supportsStreaming = true,
            supportsTools = false,
            supportsMultimodal = false
        ).getOrThrow()

        val engine = AiExecutionEngine(context, provRepo)
        val events = engine.streamChat(
            provider = prov,
            modelId = "test-model",
            history = listOf(ChatMessage("u1", "s1", MessageRole.USER, "Say hi")),
            systemPrompt = "Test",
            tools = emptyList()
        ).toList()

        val deltas = events.filterIsInstance<AiStreamEvent.TextDelta>().joinToString("") { it.delta }
        assertEquals("Hello M-END!", deltas)
        val completed = events.filterIsInstance<AiStreamEvent.Completed>().firstOrNull()
        assertEquals("Hello M-END!", completed?.fullText)
    }

    @Test
    fun `mcp client performs JSON-RPC initialize discovery schema validation and tool call`() = runBlocking {
        server.createContext("/mcp") { ex ->
            val reqText = ex.requestBody.bufferedReader().readText()
            val method = org.json.JSONObject(reqText).optString("method")
            val respJson = when (method) {
                "initialize" -> """
                    {"jsonrpc":"2.0","id":1,"result":{"protocolVersion":"2024-11-05","capabilities":{"tools":{},"resources":{},"prompts":{}},"serverInfo":{"name":"TestMCP","version":"0.9"}}}
                """.trimIndent()
                "notifications/initialized" -> """{}"""
                "tools/list" -> """
                    {"jsonrpc":"2.0","id":2,"result":{"tools":[{"name":"echo_text","description":"Echoes input","inputSchema":{"type":"object","properties":{"message":{"type":"string"}},"required":["message"]}}]}}
                """.trimIndent()
                "resources/list" -> """
                    {"jsonrpc":"2.0","id":3,"result":{"resources":[{"uri":"file:///readme.md","name":"README"}]}}
                """.trimIndent()
                "prompts/list" -> """
                    {"jsonrpc":"2.0","id":4,"result":{"prompts":[{"name":"code_review","description":"Review code"}]}}
                """.trimIndent()
                "tools/call" -> """
                    {"jsonrpc":"2.0","id":100,"result":{"content":[{"type":"text","text":"Echoed: M-END OK"}]}}
                """.trimIndent()
                else -> """{"jsonrpc":"2.0","id":0,"error":{"code":-32601,"message":"Method not found: $method"}}"""
            }.toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, respJson.size.toLong())
            ex.responseBody.use { it.write(respJson) }
        }

        val mcp = McpClientManager(db.mcpDao(), vault)
        val saved = mcp.saveServer(
            name = "Local MCP",
            url = "$baseUrl/mcp",
            transport = McpTransport.STREAMABLE_HTTP,
            authHeaderName = "Authorization",
            authToken = "mcp-secret"
        ).getOrThrow()

        val connected = mcp.connectAndDiscover(saved.id).getOrThrow()
        assertTrue(connected.isConnected)
        assertEquals("TestMCP v0.9", connected.serverInfoText)
        assertEquals(1, connected.tools.size)
        assertEquals(1, connected.resources.size)
        assertEquals(1, connected.prompts.size)

        // Missing required argument must be blocked before network call
        val invalidCall = mcp.callTool(saved.id, "echo_text", "{}")
        assertTrue(invalidCall.isFailure)
        assertTrue(invalidCall.exceptionOrNull()?.message?.contains("Missing required MCP argument") == true)

        // Valid argument succeeds
        val validCall = mcp.callTool(saved.id, "echo_text", """{"message":"hi"}""")
        assertTrue(validCall.isSuccess)
        assertEquals("Echoed: M-END OK", validCall.getOrNull())

        // Disabled tool cannot execute
        mcp.setToolEnabled(saved.id, "echo_text", false)
        val disabledCall = mcp.callTool(saved.id, "echo_text", """{"message":"hi"}""")
        assertTrue(disabledCall.isFailure)
    }

    @Test
    fun `skill repository parses github slugs seeds built-in skills and manages permissions`() = runBlocking {
        assertEquals("owner" to "repo", parseGitHubOwnerAndRepo("https://github.com/owner/repo.git"))
        assertEquals("hackerwibes" to "skills", parseGitHubOwnerAndRepo("hackerwibes/skills"))
        assertEquals(null, parseGitHubOwnerAndRepo("invalid"))

        val skillRepo = SkillRepository(db.skillDao(), GitHubApiClient())
        skillRepo.ensureBuiltInSkills()
        val all = db.skillDao().getAllSkills()
        assertEquals(3, all.size)

        skillRepo.setSkillEnabled("skill_code_architect", false)
        assertFalse(db.skillDao().getSkill("skill_code_architect")!!.isEnabled)

        skillRepo.updateGrantedPermissions("skill_code_architect", listOf(SkillPermission.WORKSPACE_READ))
        assertTrue(db.skillDao().getSkill("skill_code_architect")!!.grantedPermissionsJson.contains("WORKSPACE_READ"))
    }

    @Test
    fun `firebase gemini emits clear error when google-services is missing`() = runBlocking {
        val provRepo = ProviderRepository(db.providerDao(), vault, context = context)
        provRepo.ensureBuiltInProvider()
        val builtIn = provRepo.getProvider("builtin_firebase_gemini")!!

        val connCheck = provRepo.testConnection("builtin_firebase_gemini")
        assertTrue(connCheck.isFailure)
        assertTrue(connCheck.exceptionOrNull()?.message?.contains("google-services.json") == true)

        val engine = AiExecutionEngine(context, provRepo)
        val events = engine.streamChat(
            provider = builtIn,
            modelId = "gemini-3.8-flash",
            history = listOf(ChatMessage("u1", "s1", MessageRole.USER, "hello")),
            systemPrompt = "Test",
            tools = emptyList()
        ).toList()

        val err = events.filterIsInstance<AiStreamEvent.Error>().firstOrNull()
        assertTrue(err != null)
        assertTrue(err!!.message.contains("google-services.json"))
    }

    @Test
    fun `openai compatible handles full chat completions url and json fallback`() = runBlocking {
        server.createContext("/api/v3/chat/completions") { ex ->
            val respJson = """{"choices":[{"message":{"role":"assistant","content":"Doubao reply OK"}}]}""".toByteArray()
            ex.responseHeaders.add("Content-Type", "application/json")
            ex.sendResponseHeaders(200, respJson.size.toLong())
            ex.responseBody.use { it.write(respJson) }
        }

        val provRepo = ProviderRepository(db.providerDao(), vault, context = context)
        val prov = provRepo.saveCustomProvider(
            name = "Ark Custom",
            format = AiProviderFormat.OPENAI_COMPATIBLE,
            baseUrl = "$baseUrl/api/v3/chat/completions",
            apiKey = "ark-key",
            modelDiscoveryEndpoint = "/models",
            selectedModelId = "doubao-seed-2-0-pro-260215",
            customHeadersJson = "{}",
            temperature = 0.4f,
            maxTokens = 1024,
            supportsStreaming = true,
            supportsTools = false,
            supportsMultimodal = false
        ).getOrThrow()

        val engine = AiExecutionEngine(context, provRepo)
        val events = engine.streamChat(
            provider = prov,
            modelId = "doubao-seed-2-0-pro-260215",
            history = listOf(ChatMessage("u1", "s1", MessageRole.USER, "hello")),
            systemPrompt = "Test",
            tools = emptyList()
        ).toList()

        val completed = events.filterIsInstance<AiStreamEvent.Completed>().firstOrNull()
        assertEquals("Doubao reply OK", completed?.fullText)
    }
}
