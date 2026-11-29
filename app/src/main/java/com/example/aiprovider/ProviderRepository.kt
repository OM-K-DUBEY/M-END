package com.example.aiprovider

import android.content.Context
import com.example.core.ensureFirebaseInitialized
import com.example.core.model.AiModelInfo
import com.example.core.model.AiProviderConfig
import com.example.core.model.AiProviderFormat
import com.example.core.security.CryptoVault
import com.example.data.db.AiProviderEntity
import com.example.data.db.ProviderDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

class ProviderRepository(
    private val providerDao: ProviderDao,
    private val cryptoVault: CryptoVault,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
    private val context: Context? = null
) {

    fun observeProviders(): Flow<List<AiProviderConfig>> =
        providerDao.observeProviders().map { list -> list.map { it.toDomain() } }

    suspend fun getProvider(id: String): AiProviderConfig? =
        providerDao.getProvider(id)?.toDomain()

    suspend fun getAllProviders(): List<AiProviderConfig> =
        providerDao.getAllProviders().map { it.toDomain() }

    suspend fun ensureBuiltInProvider() {
        val existing = providerDao.getProvider("builtin_firebase_gemini")
        if (existing != null) return
        val builtInModels = listOf(
            AiModelInfo(
                id = "gemini-3.8-flash",
                displayName = "Gemini 3.8 Flash (Default)",
                providerId = "builtin_firebase_gemini",
                contextWindow = 1_000_000,
                supportsStreaming = true,
                supportsTools = true,
                supportsVision = true,
                description = "Fast, frontier-class multimodal model via Firebase AI Logic."
            ),
            AiModelInfo(
                id = "gemini-3.5-flash-lite",
                displayName = "Gemini 3.5 Flash-Lite",
                providerId = "builtin_firebase_gemini",
                contextWindow = 1_000_000,
                supportsStreaming = true,
                supportsTools = true,
                supportsVision = true,
                description = "Ultra-low latency model for rapid coding and chat tasks."
            ),
            AiModelInfo(
                id = "gemini-4-argon",
                displayName = "Gemini 4 Argon",
                providerId = "builtin_firebase_gemini",
                contextWindow = 1_000_000,
                supportsStreaming = true,
                supportsTools = true,
                supportsVision = true,
                description = "Deep reasoning model for complex architecture and security audits."
            )
        )
        val builtIn = AiProviderConfig(
            id = "builtin_firebase_gemini",
            name = "M-END Built-in Gemini",
            format = AiProviderFormat.FIREBASE_GEMINI,
            baseUrl = "firebase://ai-logic",
            modelDiscoveryEndpoint = "built-in",
            selectedModelId = "gemini-3.8-flash",
            isBuiltIn = true,
            isDefault = true,
            supportsStreaming = true,
            supportsTools = true,
            supportsMultimodal = true,
            availableModels = builtInModels,
            lastVerifiedAt = System.currentTimeMillis()
        )
        providerDao.upsertProvider(builtIn.toEntity())
    }

    suspend fun saveCustomProvider(
        id: String? = null,
        name: String,
        format: AiProviderFormat,
        baseUrl: String,
        apiKey: String?,
        modelDiscoveryEndpoint: String,
        selectedModelId: String,
        customHeadersJson: String,
        temperature: Float,
        maxTokens: Int,
        supportsStreaming: Boolean,
        supportsTools: Boolean,
        supportsMultimodal: Boolean
    ): Result<AiProviderConfig> = runCatching {
        require(format != AiProviderFormat.FIREBASE_GEMINI) {
            "Use custom API formats for external providers."
        }
        val cleanUrl = baseUrl.trim().trimEnd('/')
        require(cleanUrl.startsWith("https://") || cleanUrl.startsWith("http://")) {
            "Base URL must start with https:// or http://"
        }
        val providerId = id ?: "prov_${UUID.randomUUID().toString().take(10)}"
        val existing = id?.let { providerDao.getProvider(it)?.toDomain() }

        // Validate custom headers JSON
        val normalizedHeaders = if (customHeadersJson.isBlank()) "{}" else {
            JSONObject(customHeadersJson).toString()
        }

        if (apiKey != null && apiKey.isNotBlank()) {
            cryptoVault.saveSecret("provider_key_$providerId", apiKey.trim())
        }

        val config = AiProviderConfig(
            id = providerId,
            name = name.trim().ifBlank { format.displayName },
            format = format,
            baseUrl = cleanUrl,
            modelDiscoveryEndpoint = modelDiscoveryEndpoint.trim().ifBlank { "/models" },
            selectedModelId = selectedModelId.trim().ifBlank { existing?.selectedModelId ?: "" },
            customHeadersJson = normalizedHeaders,
            isBuiltIn = false,
            isDefault = existing?.isDefault ?: false,
            temperature = temperature.coerceIn(0f, 2f),
            maxTokens = maxTokens.coerceIn(128, 32768),
            supportsStreaming = supportsStreaming,
            supportsTools = supportsTools,
            supportsMultimodal = supportsMultimodal,
            availableModels = existing?.availableModels ?: emptyList(),
            lastVerifiedAt = existing?.lastVerifiedAt,
            lastError = null
        )
        providerDao.upsertProvider(config.toEntity())
        config
    }

    suspend fun setDefaultProvider(providerId: String) {
        providerDao.setDefaultProvider(providerId)
    }

    suspend fun selectModel(providerId: String, modelId: String) {
        val existing = providerDao.getProvider(providerId)?.toDomain() ?: return
        providerDao.upsertProvider(existing.copy(selectedModelId = modelId).toEntity())
    }

    suspend fun deleteProvider(providerId: String) {
        val existing = providerDao.getProvider(providerId) ?: return
        if (!existing.isBuiltIn) {
            cryptoVault.deleteSecret("provider_key_$providerId")
            providerDao.deleteCustomProvider(providerId)
            if (existing.isDefault) {
                providerDao.setDefaultProvider("builtin_firebase_gemini")
            }
        }
    }

    fun getMaskedApiKey(providerId: String): String {
        val raw = cryptoVault.readSecret("provider_key_$providerId")
        return cryptoVault.maskSecret(raw)
    }

    fun readApiKey(providerId: String): String =
        cryptoVault.readSecret("provider_key_$providerId")

    suspend fun discoverModels(providerId: String): Result<List<AiModelInfo>> =
        withContext(Dispatchers.IO) {
            val provider = providerDao.getProvider(providerId)?.toDomain()
                ?: return@withContext Result.failure(IllegalArgumentException("Provider not found."))

            if (provider.format == AiProviderFormat.FIREBASE_GEMINI) {
                return@withContext Result.success(provider.availableModels)
            }

            val apiKey = cryptoVault.readSecret("provider_key_$providerId")
            if (apiKey.isBlank()) {
                val err = "API key is required to fetch models for ${provider.name}."
                providerDao.upsertProvider(provider.copy(lastError = err).toEntity())
                return@withContext Result.failure(IllegalStateException(err))
            }

            runCatching {
                val normalizedBase = provider.baseUrl.trimEnd('/')
                    .removeSuffix("/chat/completions")
                    .removeSuffix("/messages")
                val endpointPath = provider.modelDiscoveryEndpoint.let {
                    if (it.startsWith("http")) it else "$normalizedBase/${it.trimStart('/')}"
                }
                val reqBuilder = Request.Builder().url(endpointPath).get()
                applyAuthAndHeaders(reqBuilder, provider, apiKey)

                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = extractErrorMessage(body).ifBlank { resp.message }
                        throw IllegalStateException("HTTP ${resp.code}: $msg")
                    }
                    val models = parseModelsResponse(provider, body)
                    if (models.isEmpty()) {
                        throw IllegalStateException("Endpoint responded HTTP 200 but returned 0 models.")
                    }
                    val chosen = if (provider.selectedModelId.isBlank()) models.first().id else provider.selectedModelId
                    providerDao.upsertProvider(
                        provider.copy(
                            availableModels = models,
                            selectedModelId = chosen,
                            lastVerifiedAt = System.currentTimeMillis(),
                            lastError = null
                        ).toEntity()
                    )
                    models
                }
            }.onFailure { err ->
                providerDao.upsertProvider(provider.copy(lastError = err.message).toEntity())
            }
        }

    suspend fun testConnection(providerId: String): Result<String> = withContext(Dispatchers.IO) {
        val provider = providerDao.getProvider(providerId)?.toDomain()
            ?: return@withContext Result.failure(IllegalArgumentException("Provider not found."))
        if (provider.format == AiProviderFormat.FIREBASE_GEMINI) {
            if (context != null && !ensureFirebaseInitialized(context)) {
                val err = "FirebaseApp is not initialized (missing google-services.json). Add a Custom AI Provider or include google-services.json."
                providerDao.upsertProvider(provider.copy(lastError = err).toEntity())
                return@withContext Result.failure(IllegalStateException(err))
            }
            providerDao.upsertProvider(provider.copy(lastVerifiedAt = System.currentTimeMillis(), lastError = null).toEntity())
            return@withContext Result.success("Firebase AI Logic configured with App Check attestation.")
        }
        val modelsResult = discoverModels(providerId)
        modelsResult.map { models ->
            "Connected to ${provider.name}. Discovered ${models.size} models."
        }
    }

    private fun applyAuthAndHeaders(reqBuilder: Request.Builder, provider: AiProviderConfig, apiKey: String) {
        when (provider.format) {
            AiProviderFormat.OPENAI_COMPATIBLE -> reqBuilder.header("Authorization", "Bearer $apiKey")
            AiProviderFormat.ANTHROPIC_MESSAGES -> {
                reqBuilder.header("x-api-key", apiKey)
                reqBuilder.header("anthropic-version", "2023-06-01")
            }
            AiProviderFormat.GEMINI_REST -> reqBuilder.header("x-goog-api-key", apiKey)
            AiProviderFormat.FIREBASE_GEMINI -> Unit
        }
        runCatching {
            val headers = JSONObject(provider.customHeadersJson)
            headers.keys().forEach { key ->
                val value = headers.optString(key)
                if (key.isNotBlank() && value.isNotBlank()) {
                    reqBuilder.header(key, value)
                }
            }
        }
    }

    private fun parseModelsResponse(provider: AiProviderConfig, body: String): List<AiModelInfo> {
        val trimmed = body.trim()
        val out = mutableListOf<AiModelInfo>()
        if (trimmed.startsWith("[")) {
            val arr = JSONArray(trimmed)
            for (i in 0 until arr.length()) {
                val m = arr.optJSONObject(i) ?: continue
                val id = m.optString("id").ifBlank { m.optString("name") }
                if (id.isNotBlank()) {
                    out += AiModelInfo(
                        id = id,
                        displayName = m.optString("display_name").ifBlank { m.optString("displayName").ifBlank { id } },
                        providerId = provider.id,
                        contextWindow = m.optInt("context_length", 0).takeIf { it > 0 },
                        supportsStreaming = provider.supportsStreaming,
                        supportsTools = provider.supportsTools,
                        supportsVision = provider.supportsMultimodal
                    )
                }
            }
            return out
        }
        val root = JSONObject(trimmed)
        when {
            root.has("data") -> {
                val arr = root.getJSONArray("data")
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val id = m.optString("id")
                    if (id.isNotBlank()) {
                        out += AiModelInfo(
                            id = id,
                            displayName = m.optString("display_name").ifBlank { id },
                            providerId = provider.id,
                            contextWindow = m.optInt("context_length", 0).takeIf { it > 0 },
                            supportsStreaming = provider.supportsStreaming,
                            supportsTools = provider.supportsTools,
                            supportsVision = provider.supportsMultimodal
                        )
                    }
                }
            }
            root.has("models") -> {
                val arr = root.getJSONArray("models")
                for (i in 0 until arr.length()) {
                    val m = arr.getJSONObject(i)
                    val rawName = m.optString("name")
                    val id = rawName.removePrefix("models/")
                    if (id.isNotBlank()) {
                        out += AiModelInfo(
                            id = id,
                            displayName = m.optString("displayName").ifBlank { id },
                            providerId = provider.id,
                            contextWindow = m.optInt("inputTokenLimit", 0).takeIf { it > 0 },
                            supportsStreaming = provider.supportsStreaming,
                            supportsTools = provider.supportsTools,
                            supportsVision = provider.supportsMultimodal,
                            description = m.optString("description")
                        )
                    }
                }
            }
        }
        return out
    }

    private fun extractErrorMessage(body: String): String = runCatching {
        val obj = JSONObject(body)
        obj.optJSONObject("error")?.optString("message")?.ifBlank { null }
            ?: obj.optString("message")
    }.getOrDefault("")

    private fun AiProviderConfig.toEntity() = AiProviderEntity(
        id = id,
        name = name,
        format = format.name,
        baseUrl = baseUrl,
        modelDiscoveryEndpoint = modelDiscoveryEndpoint,
        selectedModelId = selectedModelId,
        customHeadersJson = customHeadersJson,
        isBuiltIn = isBuiltIn,
        isDefault = isDefault,
        temperature = temperature,
        maxTokens = maxTokens,
        supportsStreaming = supportsStreaming,
        supportsTools = supportsTools,
        supportsMultimodal = supportsMultimodal,
        availableModelsJson = JSONArray().apply {
            availableModels.forEach { m ->
                put(JSONObject().apply {
                    put("id", m.id)
                    put("displayName", m.displayName)
                    put("contextWindow", m.contextWindow ?: 0)
                    put("supportsStreaming", m.supportsStreaming)
                    put("supportsTools", m.supportsTools)
                    put("supportsVision", m.supportsVision)
                    put("description", m.description)
                })
            }
        }.toString(),
        lastVerifiedAt = lastVerifiedAt,
        lastError = lastError
    )

    private fun AiProviderEntity.toDomain(): AiProviderConfig {
        val models = runCatching {
            val arr = JSONArray(availableModelsJson)
            (0 until arr.length()).map { i ->
                val obj = arr.getJSONObject(i)
                AiModelInfo(
                    id = obj.optString("id"),
                    displayName = obj.optString("displayName"),
                    providerId = id,
                    contextWindow = obj.optInt("contextWindow", 0).takeIf { it > 0 },
                    supportsStreaming = obj.optBoolean("supportsStreaming", true),
                    supportsTools = obj.optBoolean("supportsTools", true),
                    supportsVision = obj.optBoolean("supportsVision", false),
                    description = obj.optString("description")
                )
            }
        }.getOrDefault(emptyList())

        return AiProviderConfig(
            id = id,
            name = name,
            format = runCatching { AiProviderFormat.valueOf(format) }.getOrDefault(AiProviderFormat.OPENAI_COMPATIBLE),
            baseUrl = baseUrl,
            modelDiscoveryEndpoint = modelDiscoveryEndpoint,
            selectedModelId = selectedModelId,
            customHeadersJson = customHeadersJson,
            isBuiltIn = isBuiltIn,
            isDefault = isDefault,
            temperature = temperature,
            maxTokens = maxTokens,
            supportsStreaming = supportsStreaming,
            supportsTools = supportsTools,
            supportsMultimodal = supportsMultimodal,
            availableModels = models,
            lastVerifiedAt = lastVerifiedAt,
            lastError = lastError
        )
    }
}
