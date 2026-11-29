package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.model.AiProviderConfig
import com.example.core.model.ChatMessage
import com.example.core.model.MessageRole
import com.example.core.model.SkillDefinition
import com.example.designsystem.GlassCard
import com.example.designsystem.MarkdownText
import com.example.designsystem.OrbitalPulseLoader
import com.example.designsystem.PermissionRationaleDialog
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.ui.state.ChatUiState
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import kotlinx.coroutines.launch

@Composable
fun AiChatScreen(
    uiState: ChatUiState,
    messages: List<ChatMessage>,
    providers: List<AiProviderConfig>,
    skills: List<SkillDefinition>,
    isVoiceListening: Boolean,
    partialTranscript: String,
    onSendPrompt: (String) -> Unit,
    onStopGeneration: () -> Unit,
    onRegenerate: () -> Unit,
    onEditPrompt: (ChatMessage, String) -> Unit,
    onNewConversation: () -> Unit,
    onSelectModel: (String, String) -> Unit,
    onSelectSkill: (SkillDefinition) -> Unit,
    onConfirmSkillSwitch: () -> Unit,
    onDismissSkillSwitch: () -> Unit,
    onApproveTool: () -> Unit,
    onDenyTool: () -> Unit,
    onAttachFile: (android.net.Uri, Boolean) -> Unit,
    onRemoveAttachment: (String) -> Unit,
    onUpdateSearch: (String) -> Unit,
    onExportMarkdown: suspend () -> String,
    onSpeakText: (String) -> Unit,
    onStartVoiceInput: ((String) -> Unit) -> Unit,
    onStopVoiceInput: () -> Unit,
    onClearBanners: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    var inputText by remember { mutableStateOf("") }
    var showSearchBar by remember { mutableStateOf(false) }
    var showModelMenu by remember { mutableStateOf(false) }
    var showSkillSheet by remember { mutableStateOf(false) }
    var editingMessage by remember { mutableStateOf<ChatMessage?>(null) }
    var editBuffer by remember { mutableStateOf("") }
    var showMicRationale by remember { mutableStateOf(false) }

    val imagePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let { onAttachFile(it, true) }
    }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onAttachFile(it, false) }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartVoiceInput { transcript -> inputText = transcript }
        else Toast.makeText(context, "Microphone permission denied.", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(partialTranscript, isVoiceListening) {
        if (isVoiceListening && partialTranscript.isNotBlank()) {
            inputText = partialTranscript
        }
    }

    val displayedMessages = remember(messages, uiState.streamingMessage, uiState.searchQuery) {
        val base = if (uiState.streamingMessage != null) messages + uiState.streamingMessage else messages
        val q = uiState.searchQuery.trim()
        if (q.isBlank()) base else base.filter { it.content.contains(q, ignoreCase = true) }
    }

    LaunchedEffect(displayedMessages.size) {
        if (displayedMessages.isNotEmpty()) {
            listState.animateScrollToItem(displayedMessages.lastIndex)
        }
    }

    val activeSession = uiState.currentSession
    val activeProvider = providers.firstOrNull { it.id == activeSession?.providerId } ?: providers.firstOrNull()
    val activeSkill = skills.firstOrNull { it.id == activeSession?.activeSkillId } ?: skills.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("ai_chat_screen")
    ) {
        // Top workstation control bar
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    Surface(
                        onClick = { showModelMenu = true },
                        shape = RoundedCornerShape(10.dp),
                        color = tokens.glassElevated,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, tokens.glassActiveBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_model_selector")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Outlined.SmartToy,
                                contentDescription = "Select Model",
                                tint = tokens.accentCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = activeSession?.modelId?.ifBlank { activeProvider?.selectedModelId } ?: "gemini-3.8-flash",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                        }
                    }

                    DropdownMenu(
                        expanded = showModelMenu,
                        onDismissRequest = { showModelMenu = false }
                    ) {
                        providers.forEach { prov ->
                            val models = prov.availableModels.ifEmpty {
                                if (prov.selectedModelId.isNotBlank()) {
                                    listOf(com.example.core.model.AiModelInfo(prov.selectedModelId, prov.selectedModelId, prov.id))
                                } else emptyList()
                            }
                            models.forEach { model ->
                                DropdownMenuItem(
                                    text = {
                                        Column {
                                            Text(model.displayName, style = MaterialTheme.typography.bodyMedium)
                                            Text(prov.name, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        }
                                    },
                                    onClick = {
                                        onSelectModel(prov.id, model.id)
                                        showModelMenu = false
                                    }
                                )
                            }
                        }
                    }
                }

                Surface(
                    onClick = { showSkillSheet = true },
                    shape = RoundedCornerShape(10.dp),
                    color = tokens.glassElevated,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    border = BorderStroke(1.dp, tokens.glassBorder),
                    modifier = Modifier
                        .weight(0.85f)
                        .testTag("chat_skill_selector")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Outlined.Extension,
                            contentDescription = "Active Skill",
                            tint = tokens.accentIce,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = activeSkill?.name ?: "Core Skill",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                    }
                }

                IconButton(
                    onClick = { showSearchBar = !showSearchBar },
                    modifier = Modifier.size(36.dp).testTag("chat_search_toggle")
                ) {
                    Icon(Icons.Outlined.Search, contentDescription = "Search chat")
                }

                IconButton(
                    onClick = {
                        scope.launch {
                            val md = onExportMarkdown()
                            val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, activeSession?.title ?: "M-END Chat")
                                putExtra(Intent.EXTRA_TEXT, md.take(90_000))
                            }
                            context.startActivity(Intent.createChooser(sendIntent, "Export Conversation"))
                        }
                    },
                    modifier = Modifier.size(36.dp).testTag("chat_export_button")
                ) {
                    Icon(Icons.Outlined.Share, contentDescription = "Export chat")
                }

                IconButton(
                    onClick = onNewConversation,
                    modifier = Modifier.size(36.dp).testTag("chat_new_session_button")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = "New conversation")
                }
            }

            if (showSearchBar) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = uiState.searchQuery,
                    onValueChange = onUpdateSearch,
                    placeholder = { Text("Filter messages in conversation...") },
                    singleLine = true,
                    trailingIcon = {
                        if (uiState.searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onUpdateSearch("") }) {
                                Icon(Icons.Outlined.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("chat_search_input")
                )
            }

            if (uiState.isGenerating) {
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OrbitalPulseLoader(label = uiState.taskStatusText)
                    TextButton(
                        onClick = onStopGeneration,
                        modifier = Modifier.testTag("chat_stop_button")
                    ) {
                        Icon(Icons.Outlined.Stop, contentDescription = null, tint = MEndColors.CoralError)
                        Spacer(Modifier.width(4.dp))
                        Text("Stop", color = MEndColors.CoralError)
                    }
                }
            }
        }

        // Error or info banner
        if (!uiState.errorBanner.isNullOrBlank()) {
            GlassCard(
                highlighted = true,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                contentPadding = PaddingValues(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.errorBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = MEndColors.CoralError,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClearBanners, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss")
                    }
                }
            }
        } else if (!uiState.infoBanner.isNullOrBlank()) {
            GlassCard(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                contentPadding = PaddingValues(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = uiState.infoBanner,
                        style = MaterialTheme.typography.bodySmall,
                        color = tokens.accentCyan,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onClearBanners, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Close, contentDescription = "Dismiss")
                    }
                }
            }
        }

        // Conversation list
        if (displayedMessages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(16.dp),
                contentAlignment = Alignment.Center
            ) {
                StatePlaceholderCard(
                    title = "M-END AI Workstation Ready",
                    message = "Active Skill: ${activeSkill?.name ?: "Core"} • Model: ${activeSession?.modelId ?: "gemini-3.8-flash"}.\n" +
                        "Ask to generate code, manage workspace files, audit APK findings, or invoke connected MCP tools.",
                    icon = Icons.Outlined.AutoAwesome
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(displayedMessages, key = { it.id }) { msg ->
                    ChatMessageBubble(
                        message = msg,
                        isLastAssistant = msg.role == MessageRole.ASSISTANT &&
                            msg.id == displayedMessages.lastOrNull { it.role == MessageRole.ASSISTANT }?.id,
                        onEditPrompt = {
                            editingMessage = msg
                            editBuffer = msg.content
                        },
                        onRegenerate = onRegenerate,
                        onSpeak = { onSpeakText(msg.content) }
                    )
                }
            }
        }

        // Pending attachments bar
        if (uiState.pendingAttachments.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(uiState.pendingAttachments, key = { it.id }) { att ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = tokens.glassElevated,
                        border = BorderStroke(1.dp, tokens.glassActiveBorder)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(att.name, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            Spacer(Modifier.width(6.dp))
                            IconButton(
                                onClick = { onRemoveAttachment(att.id) },
                                modifier = Modifier.size(20.dp)
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = "Remove attachment", modifier = Modifier.size(14.dp))
                            }
                        }
                    }
                }
            }
        }

        // Composer
        GlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            contentPadding = PaddingValues(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                IconButton(
                    onClick = {
                        imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.size(36.dp).testTag("chat_attach_image_button")
                ) {
                    Icon(Icons.Outlined.Image, contentDescription = "Attach image")
                }
                IconButton(
                    onClick = { filePicker.launch(arrayOf("*/*")) },
                    modifier = Modifier.size(36.dp).testTag("chat_attach_file_button")
                ) {
                    Icon(Icons.Outlined.AttachFile, contentDescription = "Attach file")
                }
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    placeholder = { Text("Ask M-END or give a workspace instruction...") },
                    maxLines = 4,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("chat_prompt_input")
                )
                IconButton(
                    onClick = {
                        if (isVoiceListening) {
                            onStopVoiceInput()
                        } else {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) onStartVoiceInput { transcript -> inputText = transcript } else showMicRationale = true
                        }
                    },
                    modifier = Modifier.size(36.dp).testTag("chat_voice_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Mic,
                        contentDescription = "Voice input",
                        tint = if (isVoiceListening) MEndColors.CoralError else tokens.accentIce
                    )
                }
                IconButton(
                    onClick = {
                        if (uiState.isGenerating) {
                            onStopGeneration()
                        } else if (inputText.isNotBlank() || uiState.pendingAttachments.isNotEmpty()) {
                            val prompt = inputText
                            inputText = ""
                            onSendPrompt(prompt)
                        }
                    },
                    modifier = Modifier.size(48.dp).testTag("chat_send_button")
                ) {
                    Icon(
                        imageVector = if (uiState.isGenerating) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.Send,
                        contentDescription = if (uiState.isGenerating) "Stop generation" else "Send prompt",
                        tint = if (uiState.isGenerating) MEndColors.CoralError else tokens.accentCyan
                    )
                }
            }
        }
    }

    // Skill Selector & Inspection Dialog
    if (showSkillSheet) {
        AlertDialog(
            onDismissRequest = { showSkillSheet = false },
            containerColor = tokens.glassElevated,
            title = { Text("Switch Active Skill") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(skills, key = { it.id }) { skill ->
                        val isSelected = skill.id == activeSkill?.id
                        GlassCard(
                            highlighted = isSelected,
                            onClick = {
                                showSkillSheet = false
                                onSelectSkill(skill)
                            },
                            contentPadding = PaddingValues(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(skill.name, style = MaterialTheme.typography.titleMedium)
                                StatusChip(
                                    label = if (!skill.isEnabled) "Disabled" else if (isSelected) "Active" else "Ready",
                                    color = if (!skill.isEnabled) MEndColors.CoralError else if (isSelected) tokens.accentCyan else MEndColors.EmeraldOk
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(
                                skill.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (skill.requiredPermissions.isNotEmpty()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Permissions: ${skill.requiredPermissions.joinToString { it.title }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accentIce
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSkillSheet = false }) { Text("Close") }
            }
        )
    }

    // Mid-task skill switch warning
    uiState.pendingSkillSwitchWarning?.let { targetSkill ->
        AlertDialog(
            onDismissRequest = onDismissSkillSwitch,
            containerColor = tokens.glassElevated,
            title = { Text("Interrupt Current Task?") },
            text = {
                Text(
                    "M-END is currently executing an AI task. Switching to '${targetSkill.name}' mid-operation requires stopping the current generation and starting the next turn with the new skill."
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmSkillSwitch,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) {
                    Text("Stop & Switch Skill")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissSkillSwitch) { Text("Keep Running") }
            }
        )
    }

    // Sensitive Tool Confirmation Dialog
    uiState.pendingToolConfirmation?.let { conf ->
        AlertDialog(
            onDismissRequest = onDenyTool,
            containerColor = tokens.glassElevated,
            title = { Text("Confirm ${conf.source} Tool Execution") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(conf.description, style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "Arguments: ${conf.argumentsJson}",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.accentIce
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = onApproveTool,
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Approve Execution") }
            },
            dismissButton = {
                TextButton(onClick = onDenyTool) { Text("Decline") }
            }
        )
    }

    // Edit Prompt Dialog
    editingMessage?.let { targetMsg ->
        AlertDialog(
            onDismissRequest = { editingMessage = null },
            containerColor = tokens.glassElevated,
            title = { Text("Edit Prompt") },
            text = {
                OutlinedTextField(
                    value = editBuffer,
                    onValueChange = { editBuffer = it },
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 6
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditPrompt(targetMsg, editBuffer)
                        editingMessage = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Save & Resend") }
            },
            dismissButton = {
                TextButton(onClick = { editingMessage = null }) { Text("Cancel") }
            }
        )
    }

    if (showMicRationale) {
        PermissionRationaleDialog(
            title = "Microphone Access for Voice Prompt",
            explanation = "M-END uses Android's SpeechRecognizer to transcribe your spoken prompt directly into the AI Chat input box.",
            onConfirm = {
                showMicRationale = false
                micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = { showMicRationale = false }
        )
    }
}

@Composable
private fun ChatMessageBubble(
    message: ChatMessage,
    isLastAssistant: Boolean,
    onEditPrompt: () -> Unit,
    onRegenerate: () -> Unit,
    onSpeak: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val isUser = message.role == MessageRole.USER
    val isTool = message.role == MessageRole.TOOL

    GlassCard(
        highlighted = isUser,
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusChip(
                label = when (message.role) {
                    MessageRole.USER -> "USER"
                    MessageRole.ASSISTANT -> message.modelId.ifBlank { "M-END AI" }
                    MessageRole.TOOL -> "TOOL OUTPUT"
                    MessageRole.SYSTEM -> "SYSTEM"
                },
                color = when {
                    message.isError -> MEndColors.CoralError
                    isUser -> tokens.accentCyan
                    isTool -> MEndColors.AmberWarn
                    else -> tokens.accentIce
                }
            )
            Row {
                if (isUser) {
                    IconButton(onClick = onEditPrompt, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.Edit, contentDescription = "Edit prompt", modifier = Modifier.size(16.dp))
                    }
                }
                if (message.role == MessageRole.ASSISTANT && !message.isStreaming) {
                    IconButton(onClick = onSpeak, modifier = Modifier.size(32.dp)) {
                        Icon(Icons.Outlined.VolumeUp, contentDescription = "Read aloud", modifier = Modifier.size(16.dp))
                    }
                    if (isLastAssistant) {
                        IconButton(onClick = onRegenerate, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Outlined.Refresh, contentDescription = "Regenerate", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        if (message.attachments.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "Attached: ${message.attachments.joinToString { it.name }}",
                style = MaterialTheme.typography.labelSmall,
                color = tokens.accentIce
            )
        }

        if (message.toolTraces.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            message.toolTraces.forEach { trace ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Outlined.Build, contentDescription = null, modifier = Modifier.size(13.dp), tint = tokens.accentCyan)
                    Text(
                        text = "${trace.source}: ${trace.toolName} [${trace.status}]",
                        style = MaterialTheme.typography.labelSmall,
                        color = tokens.metallicAccent
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (message.isError) {
            Text(
                text = message.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MEndColors.CoralError
            )
        } else {
            MarkdownText(markdown = message.content.ifBlank { "..." })
        }
    }
}
