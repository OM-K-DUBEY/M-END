package com.example.aiengine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import com.example.aiprovider.ProviderRepository
import com.example.core.ensureFirebaseInitialized
import com.example.core.model.AiProviderConfig
import com.example.core.model.AiProviderFormat
import com.example.core.model.ChatMessage
import com.example.core.model.MessageRole
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.FunctionDeclaration
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.Tool
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class AiToolDeclaration(
    val name: String,
    val description: String,
    val properties: Map<String, Pair<String, String>>, // key -> (type, description)
    val required: List<String> = emptyList()
)

data class AiToolCall(
    val id: String,
    val name: String,
    val argumentsJson: String
)

sealed interface AiStreamEvent {
    data class TextDelta(val delta: String) : AiStreamEvent
    data class ToolCallsRequested(val calls: List<AiToolCall>) : AiStreamEvent
    data class Completed(val fullText: String) : AiStreamEvent
    data class Error(val message: String) : AiStreamEvent
}

class AiExecutionEngine(
    private val context: Context,
    private val providerRepository: ProviderRepository
) {

    companion object {
        private const val TAG = "AiExecutionEngine"
    }

    private fun buildClient(timeoutSec: Int): OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(timeoutSec.toLong(), TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    fun streamChat(
        provider: AiProviderConfig,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        tools: List<AiToolDeclaration>,
        timeoutSeconds: Int = 60
    ): Flow<AiStreamEvent> = channelFlow {
        val timeoutMs = timeoutSeconds.coerceIn(30, 120) * 1000L
        try {
            when (provider.format) {
                AiProviderFormat.FIREBASE_GEMINI -> {
                    streamFirebaseGemini(
                        modelId = modelId.ifBlank { "gemini-3.8-flash" },
                        history = history,
                        systemPrompt = systemPrompt,
                        tools = tools,
                        temperature = provider.temperature,
                        timeoutMs = timeoutMs,
                        emit = { send(it) }
                    )
                }
                AiProviderFormat.OPENAI_COMPATIBLE -> {
                    streamOpenAiCompatible(
                        provider = provider,
                        modelId = modelId,
                        history = history,
                        systemPrompt = systemPrompt,
                        tools = tools,
                        timeoutSec = timeoutSeconds,
                        emit = { send(it) }
                    )
                }
                AiProviderFormat.ANTHROPIC_MESSAGES -> {
                    streamAnthropic(
                        provider = provider,
                        modelId = modelId,
                        history = history,
                        systemPrompt = systemPrompt,
                        timeoutSec = timeoutSeconds,
                        emit = { send(it) }
                    )
                }
                AiProviderFormat.GEMINI_REST -> {
                    callGeminiRest(
                        provider = provider,
                        modelId = modelId,
                        history = history,
                        systemPrompt = systemPrompt,
                        timeoutSec = timeoutSeconds,
                        emit = { send(it) }
                    )
                }
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "AI request timed out after ${timeoutSeconds}s", e)
            send(AiStreamEvent.Error("AI request timed out after ${timeoutSeconds}s. Please try again."))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "AI execution failed", e)
            send(AiStreamEvent.Error(e.localizedMessage ?: "AI request failed."))
        }
    }

    private suspend fun streamFirebaseGemini(
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        tools: List<AiToolDeclaration>,
        temperature: Float,
        timeoutMs: Long,
        emit: suspend (AiStreamEvent) -> Unit
    ) {
        if (!ensureFirebaseInitialized(context)) {
            emit(
                AiStreamEvent.Error(
                    "Built-in Firebase Gemini is not configured in this build (missing google-services.json). " +
                        "Add or select a Custom AI Provider (OpenAI-Compatible, Anthropic, or Gemini REST) in AI Providers."
                )
            )
            return
        }
        val functionDecls = tools.map { decl ->
            val schemaProps = decl.properties.mapValues { (_, pair) ->
                when (pair.first.lowercase()) {
                    "integer" -> Schema.integer(description = pair.second)
                    "boolean" -> Schema.boolean(description = pair.second)
                    else -> Schema.string(description = pair.second)
                }
            }
            val optional = decl.properties.keys.filter { it !in decl.required }
            FunctionDeclaration(
                name = decl.name,
                description = decl.description,
                parameters = schemaProps,
                optionalParameters = optional
            )
        }

        val generativeModel by lazy {
            Firebase.ai.generativeModel(
                modelName = modelId,
                generationConfig = generationConfig {
                    this.temperature = temperature
                },
                systemInstruction = content { text(systemPrompt) },
                tools = if (functionDecls.isNotEmpty()) listOf(Tool.functionDeclarations(functionDecls)) else null
            )
        }

        val contents = buildGeminiContents(history)
        val buffer = StringBuilder()
        val pendingCalls = mutableListOf<AiToolCall>()

        withTimeout(timeoutMs) {
            generativeModel.generateContentStream(contents).collect { chunk ->
                val chunkText = chunk.text.orEmpty()
                if (chunkText.isNotEmpty()) {
                    buffer.append(chunkText)
                    emit(AiStreamEvent.TextDelta(chunkText))
                }
                chunk.functionCalls.forEachIndexed { index, fn ->
                    val argsObj = JSONObject()
                    fn.args.forEach { (k, v) ->
                        val strVal = v.toString()
                        val unquoted = if (strVal.startsWith("\"") && strVal.endsWith("\"") && strVal.length >= 2) {
                            strVal.substring(1, strVal.length - 1)
                                .replace("\\n", "\n")
                                .replace("\\\"", "\"")
                                .replace("\\\\", "\\")
                        } else {
                            strVal
                        }
                        argsObj.put(k, unquoted)
                    }
                    pendingCalls += AiToolCall(
                        id = "gem_call_${System.currentTimeMillis()}_$index",
                        name = fn.name,
                        argumentsJson = argsObj.toString()
                    )
                }
            }
        }

        if (pendingCalls.isNotEmpty()) {
            emit(AiStreamEvent.ToolCallsRequested(pendingCalls))
        } else if (buffer.isNotEmpty()) {
            emit(AiStreamEvent.Completed(buffer.toString()))
        } else {
            emit(AiStreamEvent.Error("Gemini returned an empty response."))
        }
    }

    private suspend fun buildGeminiContents(history: List<ChatMessage>): List<Content> =
        withContext(Dispatchers.IO) {
            history.filter { !it.isError }.map { msg ->
                val role = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "model"
                    MessageRole.TOOL -> "user"
                    MessageRole.SYSTEM -> "user"
                }
                content(role) {
                    val textBody = buildString {
                        if (msg.role == MessageRole.TOOL) append("[Tool Output]\n")
                        append(msg.content)
                        msg.attachments.filter { !it.isImage && !it.textPreview.isNullOrBlank() }.forEach { att ->
                            append("\n\n[Attached File: ${att.name}]\n${att.textPreview}")
                        }
                    }
                    if (textBody.isNotBlank()) text(textBody)
                    msg.attachments.filter { it.isImage }.forEach { att ->
                        loadScaledBitmap(att.uriString)?.let { bmp ->
                            image(bmp)
                        }
                    }
                }
            }
        }

    private suspend fun streamOpenAiCompatible(
        provider: AiProviderConfig,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        tools: List<AiToolDeclaration>,
        timeoutSec: Int,
        emit: suspend (AiStreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val apiKey = providerRepository.readApiKey(provider.id)
        if (apiKey.isBlank()) {
            throw IllegalStateException("Missing API key for provider '${provider.name}'.")
        }

        val messagesArr = JSONArray().apply {
            put(JSONObject().put("role", "system").put("content", systemPrompt))
            history.filter { !it.isError }.forEach { msg ->
                val roleStr = when (msg.role) {
                    MessageRole.USER -> "user"
                    MessageRole.ASSISTANT -> "assistant"
                    MessageRole.TOOL -> "user"
                    MessageRole.SYSTEM -> "system"
                }
                val textBody = buildString {
                    if (msg.role == MessageRole.TOOL) append("[Tool Output]\n")
                    append(msg.content)
                    msg.attachments.filter { !it.isImage && !it.textPreview.isNullOrBlank() }.forEach { att ->
                        append("\n\n[Attached File: ${att.name}]\n${att.textPreview}")
                    }
                }
                val imageAtts = msg.attachments.filter { it.isImage }
                if (imageAtts.isNotEmpty() && !provider.supportsMultimodal) {
                    throw IllegalStateException("Provider '${provider.name}' is configured without multimodal vision support.")
                }
                if (imageAtts.isNotEmpty() && provider.supportsMultimodal) {
                    val contentParts = JSONArray().apply {
                        put(JSONObject().put("type", "text").put("text", textBody))
                        imageAtts.forEach { att ->
                            loadScaledBitmapBase64(att.uriString)?.let { b64 ->
                                put(JSONObject().apply {
                                    put("type", "image_url")
                                    put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
                                })
                            }
                        }
                    }
                    put(JSONObject().put("role", roleStr).put("content", contentParts))
                } else {
                    put(JSONObject().put("role", roleStr).put("content", textBody))
                }
            }
        }

        val payload = JSONObject().apply {
            put("model", modelId.ifBlank { provider.selectedModelId })
            put("messages", messagesArr)
            put("temperature", provider.temperature.toDouble())
            put("max_tokens", provider.maxTokens)
            put("stream", provider.supportsStreaming)
            if (provider.supportsTools && tools.isNotEmpty()) {
                put("tools", JSONArray().apply {
                    tools.forEach { decl ->
                        put(JSONObject().apply {
                            put("type", "function")
                            put("function", JSONObject().apply {
                                put("name", decl.name)
                                put("description", decl.description)
                                put("parameters", JSONObject().apply {
                                    put("type", "object")
                                    put("properties", JSONObject().apply {
                                        decl.properties.forEach { (k, pair) ->
                                            put(k, JSONObject().put("type", pair.first).put("description", pair.second))
                                        }
                                    })
                                    put("required", JSONArray(decl.required))
                                })
                            })
                        })
                    }
                })
            }
        }

        val openAiUrl = provider.baseUrl.trimEnd('/').let { base ->
            if (base.endsWith("/chat/completions")) base else "$base/chat/completions"
        }
        val reqBuilder = Request.Builder()
            .url(openAiUrl)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("Authorization", "Bearer $apiKey")
            .header("Content-Type", "application/json")
        applyCustomHeaders(reqBuilder, provider.customHeadersJson)

        val client = buildClient(timeoutSec)
        client.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException("${provider.name} HTTP ${resp.code}: ${extractApiError(errBody, resp.message)}")
            }

            val contentType = resp.header("Content-Type").orEmpty()
            if (!provider.supportsStreaming || (contentType.contains("application/json", ignoreCase = true) && !contentType.contains("event-stream", ignoreCase = true))) {
                val raw = resp.body?.string().orEmpty()
                val obj = JSONObject(raw)
                val apiErr = obj.optJSONObject("error")?.optString("message").orEmpty()
                if (apiErr.isNotBlank()) {
                    emit(AiStreamEvent.Error(apiErr))
                    return@use
                }
                val choice = obj.optJSONArray("choices")?.optJSONObject(0)
                    ?: throw IllegalStateException("No completion choices returned.")
                val message = choice.optJSONObject("message")
                val toolCalls = parseOpenAiToolCalls(message?.optJSONArray("tool_calls"))
                if (toolCalls.isNotEmpty()) {
                    emit(AiStreamEvent.ToolCallsRequested(toolCalls))
                } else {
                    val text = if (message != null && !message.isNull("content")) message.optString("content") else ""
                    if (text.isBlank()) {
                        emit(AiStreamEvent.Error("${provider.name} returned an empty response."))
                    } else {
                        emit(AiStreamEvent.Completed(text))
                    }
                }
                return@use
            }

            val source = resp.body?.source() ?: throw IllegalStateException("Empty stream body.")
            val textBuffer = StringBuilder()
            val rawNonSseBuffer = StringBuilder()
            val toolArgBuffers = linkedMapOf<Int, Triple<String, String, StringBuilder>>() // idx -> (id, name, args)

            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) {
                    if (line.trimStart().startsWith("{") || rawNonSseBuffer.isNotEmpty()) {
                        rawNonSseBuffer.append(line)
                    }
                    continue
                }
                val data = line.removePrefix("data:").trim()
                if (data == "[DONE]") break
                val chunkObj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                val delta = chunkObj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("delta") ?: continue
                val deltaText = if (delta.has("content") && !delta.isNull("content")) delta.optString("content") else ""
                if (deltaText.isNotEmpty()) {
                    textBuffer.append(deltaText)
                    emit(AiStreamEvent.TextDelta(deltaText))
                }
                val tcArr = delta.optJSONArray("tool_calls")
                if (tcArr != null) {
                    for (i in 0 until tcArr.length()) {
                        val tc = tcArr.getJSONObject(i)
                        val idx = tc.optInt("index", i)
                        val existing = toolArgBuffers[idx]
                        val id = tc.optString("id").ifBlank { existing?.first ?: "call_$idx" }
                        val fn = tc.optJSONObject("function")
                        val name = if (fn != null && !fn.isNull("name")) fn.optString("name") else ""
                        val resolvedName = name.ifBlank { existing?.second ?: "" }
                        val argsChunk = if (fn != null && !fn.isNull("arguments")) fn.optString("arguments") else ""
                        val sb = existing?.third ?: StringBuilder()
                        sb.append(argsChunk)
                        toolArgBuffers[idx] = Triple(id, resolvedName, sb)
                    }
                }
            }

            if (toolArgBuffers.isNotEmpty()) {
                val calls = toolArgBuffers.values.map { (id, name, sb) ->
                    AiToolCall(id = id, name = name, argumentsJson = sb.toString().ifBlank { "{}" })
                }
                emit(AiStreamEvent.ToolCallsRequested(calls))
            } else if (textBuffer.isNotEmpty()) {
                emit(AiStreamEvent.Completed(textBuffer.toString()))
            } else if (rawNonSseBuffer.isNotEmpty()) {
                val parsed = runCatching { JSONObject(rawNonSseBuffer.toString()) }.getOrNull()
                val msg = parsed?.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                val fallbackText = if (msg != null && !msg.isNull("content")) msg.optString("content") else ""
                if (fallbackText.isNotBlank()) {
                    emit(AiStreamEvent.Completed(fallbackText))
                } else {
                    emit(AiStreamEvent.Error("${provider.name} returned an empty response."))
                }
            } else {
                emit(AiStreamEvent.Error("${provider.name} returned an empty response."))
            }
        }
    }

    private suspend fun streamAnthropic(
        provider: AiProviderConfig,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        timeoutSec: Int,
        emit: suspend (AiStreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val apiKey = providerRepository.readApiKey(provider.id)
        if (apiKey.isBlank()) throw IllegalStateException("Missing API key for ${provider.name}.")

        val mergedMsgs = mutableListOf<Pair<String, String>>()
        history.filter { !it.isError }.forEach { msg ->
            val role = if (msg.role == MessageRole.ASSISTANT) "assistant" else "user"
            val bodyText = buildString {
                if (msg.role == MessageRole.TOOL) append("[Tool Output]\n")
                append(msg.content)
                msg.attachments.filter { !it.isImage && !it.textPreview.isNullOrBlank() }.forEach { att ->
                    append("\n\n[Attached File: ${att.name}]\n${att.textPreview}")
                }
            }.trim()
            if (bodyText.isNotBlank()) {
                if (mergedMsgs.isNotEmpty() && mergedMsgs.last().first == role) {
                    val prev = mergedMsgs.removeAt(mergedMsgs.lastIndex)
                    mergedMsgs += role to "${prev.second}\n\n$bodyText"
                } else if (mergedMsgs.isNotEmpty() || role == "user") {
                    mergedMsgs += role to bodyText
                }
            }
        }
        val msgArr = JSONArray().apply {
            mergedMsgs.forEach { (role, contentText) ->
                put(JSONObject().put("role", role).put("content", contentText))
            }
        }
        val payload = JSONObject().apply {
            put("model", modelId.ifBlank { provider.selectedModelId })
            put("max_tokens", provider.maxTokens)
            put("system", systemPrompt)
            put("messages", msgArr)
            put("stream", provider.supportsStreaming)
        }
        val anthropicUrl = provider.baseUrl.trimEnd('/').let { base ->
            if (base.endsWith("/messages")) base else "$base/messages"
        }
        val reqBuilder = Request.Builder()
            .url(anthropicUrl)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .header("Content-Type", "application/json")
        applyCustomHeaders(reqBuilder, provider.customHeadersJson)

        buildClient(timeoutSec).newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw IllegalStateException("${provider.name} HTTP ${resp.code}: ${extractApiError(errBody, resp.message)}")
            }
            if (!provider.supportsStreaming) {
                val obj = JSONObject(resp.body?.string().orEmpty())
                val arr = obj.optJSONArray("content")
                val text = (0 until (arr?.length() ?: 0)).joinToString("") { idx ->
                    arr?.optJSONObject(idx)?.optString("text").orEmpty()
                }
                emit(AiStreamEvent.Completed(text))
                return@use
            }
            val source = resp.body?.source() ?: throw IllegalStateException("Empty Anthropic stream.")
            val buf = StringBuilder()
            while (!source.exhausted()) {
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val data = line.removePrefix("data:").trim()
                val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                if (obj.optString("type") == "content_block_delta") {
                    val deltaText = obj.optJSONObject("delta")?.optString("text").orEmpty()
                    if (deltaText.isNotEmpty()) {
                        buf.append(deltaText)
                        emit(AiStreamEvent.TextDelta(deltaText))
                    }
                }
            }
            emit(AiStreamEvent.Completed(buf.toString()))
        }
    }

    private suspend fun callGeminiRest(
        provider: AiProviderConfig,
        modelId: String,
        history: List<ChatMessage>,
        systemPrompt: String,
        timeoutSec: Int,
        emit: suspend (AiStreamEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        val apiKey = providerRepository.readApiKey(provider.id)
        if (apiKey.isBlank()) throw IllegalStateException("Missing API key for ${provider.name}.")

        val contents = JSONArray().apply {
            history.filter { !it.isError }.forEach { msg ->
                val role = if (msg.role == MessageRole.ASSISTANT) "model" else "user"
                val textBody = buildString {
                    if (msg.role == MessageRole.TOOL) append("[Tool Output]\n")
                    append(msg.content)
                    msg.attachments.filter { !it.isImage && !it.textPreview.isNullOrBlank() }.forEach { att ->
                        append("\n\n[Attached File: ${att.name}]\n${att.textPreview}")
                    }
                }.trim()
                if (textBody.isNotBlank()) {
                    put(JSONObject().apply {
                        put("role", role)
                        put("parts", JSONArray().put(JSONObject().put("text", textBody)))
                    })
                }
            }
        }
        val payload = JSONObject().apply {
            put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", systemPrompt))))
            put("contents", contents)
            put("generationConfig", JSONObject().put("temperature", provider.temperature.toDouble()))
        }
        val model = modelId.ifBlank { provider.selectedModelId }
        val geminiUrl = provider.baseUrl.trimEnd('/').let { base ->
            if (base.contains(":generateContent")) base else "$base/models/$model:generateContent"
        }
        val reqBuilder = Request.Builder()
            .url(geminiUrl)
            .post(payload.toString().toRequestBody("application/json".toMediaType()))
            .header("x-goog-api-key", apiKey)
            .header("Content-Type", "application/json")
        applyCustomHeaders(reqBuilder, provider.customHeadersJson)

        buildClient(timeoutSec).newCall(reqBuilder.build()).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw IllegalStateException("${provider.name} HTTP ${resp.code}: ${extractApiError(raw, resp.message)}")
            }
            val obj = JSONObject(raw)
            val parts = obj.optJSONArray("candidates")
                ?.optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
            val text = (0 until (parts?.length() ?: 0)).joinToString("") { idx ->
                parts?.optJSONObject(idx)?.optString("text").orEmpty()
            }
            if (text.isBlank()) {
                val blockReason = obj.optJSONObject("promptFeedback")?.optString("blockReason").orEmpty()
                val errMsg = if (blockReason.isNotBlank()) "Gemini blocked prompt: $blockReason" else "${provider.name} returned an empty response."
                emit(AiStreamEvent.Error(errMsg))
            } else {
                emit(AiStreamEvent.Completed(text))
            }
        }
    }

    private fun parseOpenAiToolCalls(arr: JSONArray?): List<AiToolCall> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val obj = arr.optJSONObject(i) ?: return@mapNotNull null
            val fn = obj.optJSONObject("function") ?: return@mapNotNull null
            AiToolCall(
                id = obj.optString("id").ifBlank { "call_$i" },
                name = fn.optString("name"),
                argumentsJson = fn.optString("arguments", "{}")
            )
        }
    }

    private fun applyCustomHeaders(reqBuilder: Request.Builder, headersJson: String) {
        runCatching {
            val headers = JSONObject(headersJson)
            headers.keys().forEach { k ->
                val v = headers.optString(k)
                if (k.isNotBlank() && v.isNotBlank()) reqBuilder.header(k, v)
            }
        }
    }

    private fun extractApiError(body: String, fallback: String): String = runCatching {
        val obj = JSONObject(body)
        obj.optJSONObject("error")?.optString("message")?.ifBlank { null }
            ?: obj.optString("message").ifBlank { null }
            ?: fallback
    }.getOrDefault(fallback)

    private fun loadScaledBitmap(uriString: String): Bitmap? = runCatching {
        val uri = Uri.parse(uriString)
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val original = BitmapFactory.decodeStream(stream) ?: return null
            val maxDim = 1024
            if (original.width <= maxDim && original.height <= maxDim) return original
            val ratio = minOf(maxDim.toFloat() / original.width, maxDim.toFloat() / original.height)
            Bitmap.createScaledBitmap(
                original,
                (original.width * ratio).toInt().coerceAtLeast(1),
                (original.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        }
    }.getOrNull()

    private fun loadScaledBitmapBase64(uriString: String): String? = runCatching {
        val bmp = loadScaledBitmap(uriString) ?: return null
        val out = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 82, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }.getOrNull()
}
