package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.model.AiProviderConfig
import com.example.core.model.AiProviderFormat
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.OrbitalPulseLoader
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.ui.state.ProvidersUiState
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AiProvidersScreen(
    uiState: ProvidersUiState,
    providers: List<AiProviderConfig>,
    getMaskedKey: (String) -> String,
    onSaveProvider: (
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
    ) -> Unit,
    onTestConnection: (String) -> Unit,
    onFetchModels: (String) -> Unit,
    onSelectModel: (String, String, Boolean) -> Unit,
    onDeleteProvider: (String) -> Unit
) {
    val tokens = LocalGlassTokens.current
    var showEditorDialog by remember { mutableStateOf(false) }
    var editingProvider by remember { mutableStateOf<AiProviderConfig?>(null) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_providers_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(highlighted = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("AI Providers & BYOK", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Use M-END Built-in Gemini or connect external OpenAI-compatible, Anthropic, or Gemini REST endpoints. API keys are encrypted via Android Keystore.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(8.dp))
                    GlassActionButton(
                        text = "Add",
                        icon = Icons.Outlined.Add,
                        onClick = {
                            editingProvider = null
                            showEditorDialog = true
                        },
                        modifier = Modifier.testTag("providers_add_button")
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Note: Usage of external third-party API keys may incur provider billing charges on your account.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MEndColors.AmberWarn
                )
            }
        }

        if (uiState.isBusy) {
            item { OrbitalPulseLoader(label = "Validating endpoint & discovering models...") }
        }
        uiState.errorMessage?.let { err ->
            item { StatePlaceholderCard(title = "Provider Error", message = err, isError = true) }
        }
        uiState.statusMessage?.let { msg ->
            item {
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = tokens.accentCyan)
                }
            }
        }

        items(providers, key = { it.id }) { prov ->
            GlassCard(highlighted = prov.isDefault) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(prov.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "${prov.format.displayName} • ${prov.baseUrl}",
                            style = MaterialTheme.typography.labelSmall,
                            color = tokens.accentIce
                        )
                    }
                    if (prov.isDefault) {
                        StatusChip(label = "Default", color = MEndColors.EmeraldOk, icon = Icons.Outlined.CheckCircle)
                    }
                }

                Spacer(Modifier.height(6.dp))
                if (!prov.isBuiltIn) {
                    Text(
                        "API Key: ${getMaskedKey(prov.id)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.metallicAccent
                    )
                }
                Text(
                    "Active Model: ${prov.selectedModelId.ifBlank { "None selected" }} • Streaming: ${prov.supportsStreaming} • Tools: ${prov.supportsTools}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                prov.lastError?.let { err ->
                    Spacer(Modifier.height(4.dp))
                    Text("Last Error: $err", style = MaterialTheme.typography.labelSmall, color = MEndColors.CoralError)
                }

                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassOutlinedButton(
                        text = "Test",
                        icon = Icons.Outlined.Verified,
                        onClick = { onTestConnection(prov.id) },
                        modifier = Modifier.weight(1f)
                    )
                    GlassOutlinedButton(
                        text = "Models",
                        icon = Icons.Outlined.Refresh,
                        onClick = { onFetchModels(prov.id) },
                        modifier = Modifier.weight(1f)
                    )
                    if (!prov.isBuiltIn) {
                        IconButton(onClick = {
                            editingProvider = prov
                            showEditorDialog = true
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Edit provider")
                        }
                        IconButton(onClick = { onDeleteProvider(prov.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete provider", tint = MEndColors.CoralError)
                        }
                    }
                }

                if (!prov.isDefault && prov.selectedModelId.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    GlassOutlinedButton(
                        text = "Use '${prov.selectedModelId}' as Default",
                        icon = Icons.Outlined.CheckCircle,
                        onClick = { onSelectModel(prov.id, prov.selectedModelId, true) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (prov.availableModels.isNotEmpty()) {
                    var showAllModels by remember(prov.id) { mutableStateOf(false) }
                    Spacer(Modifier.height(10.dp))
                    Text("Available Models (tap to select & set default):", style = MaterialTheme.typography.labelSmall)
                    Spacer(Modifier.height(6.dp))
                    val visibleModels = if (showAllModels) prov.availableModels else prov.availableModels.take(16)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        visibleModels.forEach { model ->
                            val isSel = model.id == prov.selectedModelId
                            AssistChip(
                                onClick = { onSelectModel(prov.id, model.id, true) },
                                label = {
                                    Text(
                                        text = if (isSel) "✓ ${model.id}" else model.id,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isSel) tokens.accentCyan else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            )
                        }
                    }
                    if (prov.availableModels.size > 16) {
                        TextButton(onClick = { showAllModels = !showAllModels }) {
                            Text(
                                if (showAllModels) "Show fewer models" else "Show all ${prov.availableModels.size} models",
                                color = tokens.accentCyan
                            )
                        }
                    }
                }
            }
        }
    }

    if (showEditorDialog) {
        ProviderEditorDialog(
            initial = editingProvider,
            onDismiss = { showEditorDialog = false },
            onSave = { name, format, baseUrl, key, disc, modelId, headers, temp, maxTok, stream, tools, multi ->
                onSaveProvider(
                    editingProvider?.id,
                    name,
                    format,
                    baseUrl,
                    key.ifBlank { null },
                    disc,
                    modelId,
                    headers,
                    temp,
                    maxTok,
                    stream,
                    tools,
                    multi
                )
                showEditorDialog = false
            }
        )
    }
}

@Composable
private fun ProviderEditorDialog(
    initial: AiProviderConfig?,
    onDismiss: () -> Unit,
    onSave: (String, AiProviderFormat, String, String, String, String, String, Float, Int, Boolean, Boolean, Boolean) -> Unit
) {
    val tokens = LocalGlassTokens.current
    var name by remember(initial?.id) { mutableStateOf(initial?.name ?: "") }
    var format by remember(initial?.id) {
        mutableStateOf(
            if (initial == null || initial.format == AiProviderFormat.FIREBASE_GEMINI) AiProviderFormat.OPENAI_COMPATIBLE else initial.format
        )
    }
    var baseUrl by remember(initial?.id) { mutableStateOf(initial?.baseUrl ?: "https://api.openai.com/v1") }
    var apiKey by remember(initial?.id) { mutableStateOf("") }
    var discovery by remember(initial?.id) { mutableStateOf(initial?.modelDiscoveryEndpoint ?: "/models") }
    var modelId by remember(initial?.id) { mutableStateOf(initial?.selectedModelId ?: "gpt-4o-mini") }
    var customHeaders by remember(initial?.id) { mutableStateOf(initial?.customHeadersJson ?: "{}") }
    var streaming by remember(initial?.id) { mutableStateOf(initial?.supportsStreaming ?: true) }
    var tools by remember(initial?.id) { mutableStateOf(initial?.supportsTools ?: true) }
    var multimodal by remember(initial?.id) { mutableStateOf(initial?.supportsMultimodal ?: false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = tokens.glassElevated,
        title = { Text(if (initial == null) "Add AI Provider" else "Edit ${initial.name}") },
        text = {
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Provider Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_name_input")
                    )
                    Spacer(Modifier.height(6.dp))
                    Text("API Format", style = MaterialTheme.typography.labelMedium)
                    listOf(
                        AiProviderFormat.OPENAI_COMPATIBLE,
                        AiProviderFormat.ANTHROPIC_MESSAGES,
                        AiProviderFormat.GEMINI_REST
                    ).forEach { fmt ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = format == fmt, onClick = {
                                format = fmt
                                if (initial == null) {
                                    when (fmt) {
                                        AiProviderFormat.OPENAI_COMPATIBLE -> {
                                            if (baseUrl.contains("anthropic") || baseUrl.contains("generativelanguage")) baseUrl = "https://api.openai.com/v1"
                                            if (modelId.startsWith("claude") || modelId.startsWith("gemini")) modelId = "gpt-4o-mini"
                                        }
                                        AiProviderFormat.ANTHROPIC_MESSAGES -> {
                                            if (baseUrl.contains("openai") || baseUrl.contains("generativelanguage")) baseUrl = "https://api.anthropic.com/v1"
                                            if (modelId.startsWith("gpt") || modelId.startsWith("gemini")) modelId = "claude-3-5-sonnet-latest"
                                        }
                                        AiProviderFormat.GEMINI_REST -> {
                                            if (baseUrl.contains("openai") || baseUrl.contains("anthropic")) baseUrl = "https://generativelanguage.googleapis.com/v1beta"
                                            if (modelId.startsWith("gpt") || modelId.startsWith("claude")) modelId = "gemini-2.5-flash"
                                        }
                                        AiProviderFormat.FIREBASE_GEMINI -> Unit
                                    }
                                }
                            })
                            Text(fmt.displayName, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text("API Base URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_url_input")
                    )
                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(if (initial == null) "API Key" else "New API Key (leave blank to keep)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("provider_key_input")
                    )
                    OutlinedTextField(
                        value = discovery,
                        onValueChange = { discovery = it },
                        label = { Text("Model Discovery Endpoint") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = modelId,
                        onValueChange = { modelId = it },
                        label = { Text("Model Identifier") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = customHeaders,
                        onValueChange = { customHeaders = it },
                        label = { Text("Custom Headers JSON") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = streaming, onCheckedChange = { streaming = it })
                        Text("Streaming", style = MaterialTheme.typography.bodySmall)
                        Checkbox(checked = tools, onCheckedChange = { tools = it })
                        Text("Tools", style = MaterialTheme.typography.bodySmall)
                        Checkbox(checked = multimodal, onCheckedChange = { multimodal = it })
                        Text("Vision", style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(name, format, baseUrl, apiKey, discovery, modelId, customHeaders, 0.4f, 4096, streaming, tools, multimodal)
                },
                colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian),
                modifier = Modifier.testTag("provider_save_button")
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
