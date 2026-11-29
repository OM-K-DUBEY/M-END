package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.core.model.McpExecutionRecord
import com.example.core.model.McpServerConfig
import com.example.core.model.McpToolInfo
import com.example.core.model.McpTransport
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.OrbitalPulseLoader
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.designsystem.SyntaxHighlightedCodeBlock
import com.example.ui.state.McpUiState
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors

@Composable
fun McpConnectionsScreen(
    uiState: McpUiState,
    servers: List<McpServerConfig>,
    history: List<McpExecutionRecord>,
    onSaveServer: (String?, String, String, McpTransport, String, String?) -> Unit,
    onConnect: (String) -> Unit,
    onDisconnect: (String) -> Unit,
    onToggleTool: (String, String, Boolean) -> Unit,
    onCallTool: (String, String, String) -> Unit,
    onRemoveServer: (String) -> Unit
) {
    val tokens = LocalGlassTokens.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var showAddDialog by remember { mutableStateOf(false) }
    var testingTool by remember { mutableStateOf<Pair<McpServerConfig, McpToolInfo>?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("mcp_connections_screen")
    ) {
        TabRow(selectedTabIndex = tabIndex, containerColor = tokens.glassSurface) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Servers (${servers.size})") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Execution History (${history.size})") })
        }

        if (uiState.isBusy) {
            OrbitalPulseLoader(label = "Communicating with MCP server...", modifier = Modifier.padding(12.dp))
        }
        uiState.errorMessage?.let { err ->
            StatePlaceholderCard(title = "MCP Error", message = err, isError = true, modifier = Modifier.padding(12.dp))
        }
        uiState.statusMessage?.let { msg ->
            GlassCard(modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp), contentPadding = PaddingValues(12.dp)) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = tokens.accentCyan)
            }
        }

        when (tabIndex) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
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
                                    Text("Model Context Protocol (MCP)", style = MaterialTheme.typography.titleLarge)
                                    Text(
                                        "Connect HTTP / SSE MCP servers, inspect schemas, toggle tools, and validate arguments before execution.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                GlassActionButton(
                                    text = "Add",
                                    icon = Icons.Outlined.Add,
                                    onClick = { showAddDialog = true },
                                    modifier = Modifier.testTag("mcp_add_server_button")
                                )
                            }
                        }
                    }

                    if (servers.isEmpty()) {
                        item {
                            StatePlaceholderCard(
                                title = "No MCP Servers Configured",
                                message = "Tap Add to register an HTTP/SSE MCP endpoint. Auth credentials are stored encrypted via Android Keystore.",
                                icon = Icons.Outlined.Hub
                            )
                        }
                    } else {
                        items(servers, key = { it.id }) { srv ->
                            GlassCard(highlighted = srv.isConnected) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(srv.name, style = MaterialTheme.typography.titleMedium)
                                        Text(srv.url, style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                                    }
                                    StatusChip(
                                        label = if (srv.isConnected) "Connected" else "Disconnected",
                                        color = if (srv.isConnected) MEndColors.EmeraldOk else tokens.metallicAccent
                                    )
                                }

                                if (srv.serverInfoText.isNotBlank()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "${srv.serverInfoText} • Capabilities: ${srv.capabilitiesSummary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                srv.lastError?.let { err ->
                                    Spacer(Modifier.height(4.dp))
                                    Text(err, style = MaterialTheme.typography.labelSmall, color = MEndColors.CoralError)
                                }

                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    GlassActionButton(
                                        text = if (srv.isConnected) "Refresh" else "Connect",
                                        icon = Icons.Outlined.Link,
                                        onClick = { onConnect(srv.id) },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (srv.isConnected) {
                                        GlassOutlinedButton(
                                            text = "Disconnect",
                                            icon = Icons.Outlined.LinkOff,
                                            onClick = { onDisconnect(srv.id) },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    IconButton(onClick = { onRemoveServer(srv.id) }) {
                                        Icon(Icons.Outlined.Delete, contentDescription = "Remove MCP server", tint = MEndColors.CoralError)
                                    }
                                }

                                if (srv.tools.isNotEmpty()) {
                                    Spacer(Modifier.height(10.dp))
                                    Text("Discovered Tools (${srv.tools.size})", style = MaterialTheme.typography.labelMedium, color = tokens.accentCyan)
                                    Spacer(Modifier.height(6.dp))
                                    srv.tools.forEach { tool ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(tool.name, style = MaterialTheme.typography.titleSmall)
                                                Text(tool.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                            IconButton(onClick = { testingTool = srv to tool }) {
                                                Icon(Icons.Outlined.PlayArrow, contentDescription = "Inspect & test tool", tint = tokens.accentCyan)
                                            }
                                            Switch(
                                                checked = tool.isEnabled,
                                                onCheckedChange = { onToggleTool(srv.id, tool.name, it) }
                                            )
                                        }
                                    }
                                }
                                if (srv.resources.isNotEmpty()) {
                                    Spacer(Modifier.height(6.dp))
                                    Text(
                                        "Resources: ${srv.resources.joinToString { it.name }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.accentIce
                                    )
                                }
                                if (srv.prompts.isNotEmpty()) {
                                    Spacer(Modifier.height(4.dp))
                                    Text(
                                        "Prompts: ${srv.prompts.joinToString { it.name }}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.metallicAccent
                                    )
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (history.isEmpty()) {
                        item {
                            StatePlaceholderCard(
                                title = "No MCP Calls Executed",
                                message = "MCP tool invocations from AI Chat or manual testing appear here."
                            )
                        }
                    } else {
                        items(history, key = { it.id }) { rec ->
                            GlassCard(contentPadding = PaddingValues(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${rec.serverName} • ${rec.toolName}", style = MaterialTheme.typography.titleSmall)
                                    StatusChip(
                                        label = if (rec.succeeded) "OK" else "ERR",
                                        color = if (rec.succeeded) MEndColors.EmeraldOk else MEndColors.CoralError
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text("Args: ${rec.argumentsJson}", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                                Spacer(Modifier.height(4.dp))
                                Text(rec.resultText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var name by remember { mutableStateOf("") }
        var url by remember { mutableStateOf("https://") }
        var transport by remember { mutableStateOf(McpTransport.STREAMABLE_HTTP) }
        var headerName by remember { mutableStateOf("Authorization") }
        var token by remember { mutableStateOf("") }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = tokens.glassElevated,
            title = { Text("Add MCP Server") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Server Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("mcp_name_input")
                    )
                    OutlinedTextField(
                        value = url,
                        onValueChange = { url = it },
                        label = { Text("Server Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("mcp_url_input")
                    )
                    McpTransport.entries.forEach { t ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = transport == t, onClick = { transport = t })
                            Text(t.label, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    OutlinedTextField(
                        value = headerName,
                        onValueChange = { headerName = it },
                        label = { Text("Auth Header Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = token,
                        onValueChange = { token = it },
                        label = { Text("Auth Token (optional, encrypted)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSaveServer(null, name, url, transport, headerName, token.ifBlank { null })
                        showAddDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian),
                    modifier = Modifier.testTag("mcp_save_button")
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAddDialog = false }) { Text("Cancel") } }
        )
    }

    testingTool?.let { (srv, tool) ->
        var argsJson by remember(tool.name) { mutableStateOf("{}") }
        AlertDialog(
            onDismissRequest = { testingTool = null },
            containerColor = tokens.glassElevated,
            title = { Text("MCP Tool: ${tool.name}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(tool.description, style = MaterialTheme.typography.bodySmall)
                        Spacer(Modifier.height(6.dp))
                        SyntaxHighlightedCodeBlock(code = tool.inputSchemaJson, language = "json", showLineNumbers = false)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = argsJson,
                            onValueChange = { argsJson = it },
                            label = { Text("Arguments JSON") },
                            minLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCallTool(srv.id, tool.name, argsJson)
                        testingTool = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Execute Tool") }
            },
            dismissButton = { TextButton(onClick = { testingTool = null }) { Text("Close") } }
        )
    }
}
