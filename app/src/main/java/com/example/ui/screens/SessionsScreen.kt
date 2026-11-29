package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.model.ChatSession
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import kotlinx.coroutines.launch

@Composable
fun SessionsScreen(
    sessions: List<ChatSession>,
    activeSessionId: String?,
    onSelectSession: (String) -> Unit,
    onCreateSession: () -> Unit,
    onRenameSession: (String, String) -> Unit,
    onDeleteSession: (String) -> Unit,
    onExportSanitizedJson: suspend (String) -> String
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    val scope = rememberCoroutineScope()

    var searchQuery by remember { mutableStateOf("") }
    var renamingSession by remember { mutableStateOf<ChatSession?>(null) }

    val filtered = remember(sessions, searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isBlank()) sessions
        else sessions.filter {
            it.title.lowercase().contains(q) ||
                it.modelId.lowercase().contains(q) ||
                it.workspaceName.lowercase().contains(q)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("sessions_screen"),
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
                        Text("Persistent Sessions", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Auto-saved conversations, active models, skills, and workspace bindings. Backups never include API keys.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    GlassActionButton(
                        text = "New",
                        icon = Icons.Outlined.Add,
                        onClick = onCreateSession,
                        modifier = Modifier.testTag("sessions_new_button")
                    )
                }
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                    placeholder = { Text("Search sessions by title, model, or workspace...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("sessions_search_input")
                )
            }
        }

        if (filtered.isEmpty()) {
            item {
                StatePlaceholderCard(
                    title = "No Sessions Found",
                    message = "Start a new conversation to persist prompts, responses, and workspace state.",
                    icon = Icons.Outlined.History
                )
            }
        } else {
            items(filtered, key = { it.id }) { session ->
                val isCurrent = session.id == activeSessionId
                GlassCard(
                    highlighted = isCurrent,
                    onClick = { onSelectSession(session.id) }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(session.title, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${session.modelId} • ${session.workspaceName} • ${session.messageCount} msgs",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentIce
                            )
                        }
                        if (isCurrent) {
                            StatusChip(label = "Active", color = MEndColors.EmeraldOk)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        IconButton(onClick = { renamingSession = session }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = "Rename", modifier = Modifier.size(18.dp))
                        }
                        IconButton(
                            onClick = {
                                scope.launch {
                                    val json = onExportSanitizedJson(session.id)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "${session.title} (Sanitized)")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Export Sanitized Session"))
                                }
                            },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Outlined.Share, contentDescription = "Export sanitized session", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { onDeleteSession(session.id) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete session", tint = MEndColors.CoralError, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }

    renamingSession?.let { target ->
        var titleInput by remember(target.id) { mutableStateOf(target.title) }
        AlertDialog(
            onDismissRequest = { renamingSession = null },
            containerColor = tokens.glassElevated,
            title = { Text("Rename Session") },
            text = {
                OutlinedTextField(
                    value = titleInput,
                    onValueChange = { titleInput = it },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameSession(target.id, titleInput)
                        renamingSession = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renamingSession = null }) { Text("Cancel") } }
        )
    }
}
