package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material.icons.outlined.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.core.model.InstalledAppInfo
import com.example.core.model.VoiceCommandRecord
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.PermissionRationaleDialog
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import com.example.voice.ParsedVoiceIntent

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VoiceAssistantScreen(
    isListening: Boolean,
    isSpeaking: Boolean,
    partialTranscript: String,
    rmsDb: Float,
    voiceError: String?,
    actionMessage: String?,
    installedApps: List<InstalledAppInfo>,
    history: List<VoiceCommandRecord>,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onRunTextCommand: (String) -> Unit,
    onLaunchApp: (String) -> Unit,
    onSearchYouTube: (String) -> Unit,
    onSpeakSample: (String) -> Unit,
    onStopSpeaking: () -> Unit,
    onClearHistory: () -> Unit
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    var commandInput by remember { mutableStateOf("") }
    var appFilter by remember { mutableStateOf("") }
    var youtubeQuery by remember { mutableStateOf("") }
    var showMicRationale by remember { mutableStateOf(false) }
    var pendingConfirmCommand by remember { mutableStateOf<String?>(null) }

    val micLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) onStartListening()
        else Toast.makeText(context, "Microphone permission is required for speech recognition.", Toast.LENGTH_SHORT).show()
    }

    val animatedRms by animateFloatAsState(
        targetValue = if (isListening) (rmsDb / 10f).coerceIn(0.15f, 1.0f) else 0.1f,
        label = "voiceRms"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("voice_assistant_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(highlighted = isListening) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier.size(116.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            drawCircle(
                                color = tokens.accentCyan.copy(alpha = if (isListening) 0.22f else 0.08f),
                                radius = size.minDimension * 0.35f + (size.minDimension * 0.15f * animatedRms)
                            )
                            drawCircle(
                                color = if (isListening) MEndColors.CoralError else tokens.accentCyan,
                                radius = size.minDimension * 0.32f,
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                        IconButton(
                            onClick = {
                                if (isListening) {
                                    onStopListening()
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) onStartListening() else showMicRationale = true
                                }
                            },
                            modifier = Modifier.size(64.dp).testTag("voice_mic_button")
                        ) {
                            Icon(
                                imageVector = if (isListening) Icons.Outlined.Stop else Icons.Outlined.Mic,
                                contentDescription = if (isListening) "Stop listening" else "Start listening",
                                tint = if (isListening) MEndColors.CoralError else tokens.accentCyan,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                    }

                    Text(
                        text = if (isListening) "Listening... Speak a command" else "Tap microphone or type a voice command",
                        style = MaterialTheme.typography.titleMedium
                    )
                    if (partialTranscript.isNotBlank()) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = "\"$partialTranscript\"",
                            style = MaterialTheme.typography.bodyMedium,
                            color = tokens.accentIce
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GlassOutlinedButton(
                            text = if (isSpeaking) "Stop TTS" else "Test TTS",
                            icon = if (isSpeaking) Icons.Outlined.Stop else Icons.Outlined.VolumeUp,
                            onClick = {
                                if (isSpeaking) onStopSpeaking()
                                else onSpeakSample("M-END voice workstation online and ready.")
                            },
                            modifier = Modifier.testTag("voice_tts_test_button")
                        )
                    }
                }
            }
        }

        voiceError?.let { err ->
            item {
                StatePlaceholderCard(title = "Voice Recognition Status", message = err, isError = true)
            }
        }

        actionMessage?.let { msg ->
            item {
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Text(msg, style = MaterialTheme.typography.bodySmall, color = tokens.accentCyan)
                }
            }
        }

        item {
            GlassCard {
                Text("Command Router", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    label = { Text("Voice / Automation Command") },
                    placeholder = { Text("e.g. Open YouTube, Create a folder named Projects") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("voice_command_input")
                )
                Spacer(Modifier.height(8.dp))
                GlassActionButton(
                    text = "Execute Command",
                    icon = Icons.Outlined.PlayArrow,
                    enabled = commandInput.isNotBlank(),
                    onClick = {
                        val cmd = commandInput
                        commandInput = ""
                        if (cmd.contains("create", true) || cmd.contains("open", true)) {
                            pendingConfirmCommand = cmd
                        } else {
                            onRunTextCommand(cmd)
                        }
                    },
                    modifier = Modifier.fillMaxWidth().testTag("voice_execute_button")
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf(
                        "Open YouTube",
                        "Search Honey Singh songs on YouTube",
                        "Create a folder named Projects",
                        "Open my last project",
                        "Switch to the coding skill"
                    ).forEach { example ->
                        AssistChip(
                            onClick = { commandInput = example },
                            label = { Text(example, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }

        item {
            GlassCard {
                Text("YouTube Intent Search", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Opens YouTube search results in the YouTube app or browser (does not claim hidden background playback).",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = youtubeQuery,
                        onValueChange = { youtubeQuery = it },
                        placeholder = { Text("Search songs, videos, channels...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f).testTag("voice_youtube_input")
                    )
                    GlassActionButton(
                        text = "Open",
                        onClick = { if (youtubeQuery.isNotBlank()) onSearchYouTube(youtubeQuery) },
                        modifier = Modifier.testTag("voice_youtube_button")
                    )
                }
            }
        }

        item {
            GlassCard {
                Text("Installed App Launcher (${installedApps.size})", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = appFilter,
                    onValueChange = { appFilter = it },
                    placeholder = { Text("Filter installed launchable apps...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                val filteredApps = remember(installedApps, appFilter) {
                    val q = appFilter.trim().lowercase()
                    if (q.isBlank()) installedApps.take(12)
                    else installedApps.filter { it.appName.lowercase().contains(q) }.take(12)
                }
                if (filteredApps.isEmpty()) {
                    Text("No matching launchable apps resolved.", style = MaterialTheme.typography.bodySmall)
                } else {
                    filteredApps.forEach { app ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(app.appName, style = MaterialTheme.typography.bodyMedium)
                                Text(app.packageName, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton(onClick = { onLaunchApp(app.appName) }) {
                                Icon(Icons.AutoMirrored.Outlined.Launch, contentDescription = "Launch ${app.appName}", tint = tokens.accentCyan)
                            }
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Voice Command History", style = MaterialTheme.typography.titleMedium)
                if (history.isNotEmpty()) {
                    IconButton(onClick = onClearHistory) {
                        Icon(Icons.Outlined.Delete, contentDescription = "Clear voice history")
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                StatePlaceholderCard(
                    title = "No Voice Commands Yet",
                    message = "Spoken and routed commands appear here with execution outcomes."
                )
            }
        } else {
            items(history, key = { it.id }) { rec ->
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(rec.transcript, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                        StatusChip(
                            label = if (rec.succeeded) "OK" else "FAILED",
                            color = if (rec.succeeded) MEndColors.EmeraldOk else MEndColors.CoralError
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(rec.actionTaken, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }

    if (showMicRationale) {
        PermissionRationaleDialog(
            title = "Microphone Permission",
            explanation = "M-END requires RECORD_AUDIO permission to capture voice commands with Android's SpeechRecognizer. Audio is never recorded silently in the background.",
            onConfirm = {
                showMicRationale = false
                micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
            onDismiss = { showMicRationale = false }
        )
    }

    pendingConfirmCommand?.let { cmd ->
        AlertDialog(
            onDismissRequest = { pendingConfirmCommand = null },
            containerColor = tokens.glassElevated,
            title = { Text("Confirm Voice Automation") },
            text = { Text("Execute command: \"$cmd\"?") },
            confirmButton = {
                Button(
                    onClick = {
                        pendingConfirmCommand = null
                        onRunTextCommand(cmd)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Execute") }
            },
            dismissButton = {
                TextButton(onClick = { pendingConfirmCommand = null }) { Text("Cancel") }
            }
        )
    }
}
