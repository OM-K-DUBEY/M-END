package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.BugReport
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.DriveFileRenameOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.NoteAdd
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.core.model.WorkspaceNode
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.OrbitalPulseLoader
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.designsystem.SyntaxHighlightedCodeBlock
import com.example.ui.state.WorkspaceUiState
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import kotlinx.coroutines.launch
import java.io.File

@Composable
fun FileWorkspaceScreen(
    uiState: WorkspaceUiState,
    onSwitchProject: (String) -> Unit,
    onBindSafFolder: (Uri, String) -> Unit,
    onClearSafBinding: () -> Unit,
    onNavigateInto: (WorkspaceNode) -> Unit,
    onNavigateUp: () -> Unit,
    onCreateFolder: (String) -> Unit,
    onCreateFile: (String, String) -> Unit,
    onRenameNode: (WorkspaceNode, String) -> Unit,
    onDeleteNode: (WorkspaceNode) -> Unit,
    onUpdateEditor: (String) -> Unit,
    onSaveEditor: () -> Unit,
    onSearch: (String) -> Unit,
    onRunDiagnostics: () -> Unit,
    onRunAiCommand: (String) -> Unit,
    onExportZip: suspend () -> Result<File>
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) }
    var aiInstruction by remember { mutableStateOf("") }
    var showCreateFileDialog by remember { mutableStateOf(false) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var renamingNode by remember { mutableStateOf<WorkspaceNode?>(null) }
    var previewHighlightMode by remember { mutableStateOf(false) }

    val safFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            val label = uri.lastPathSegment?.substringAfterLast(':') ?: "SAF Folder"
            onBindSafFolder(uri, label)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("file_workspace_screen")
    ) {
        TabRow(selectedTabIndex = tabIndex, containerColor = tokens.glassSurface) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Explorer") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Editor") })
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("AI & Diagnostics") })
        }

        if (uiState.isLoading || uiState.isAiWorking) {
            OrbitalPulseLoader(
                label = if (uiState.isAiWorking) uiState.aiStatusText else "Processing workspace files...",
                modifier = Modifier.padding(12.dp)
            )
        }

        uiState.errorMessage?.let { err ->
            StatePlaceholderCard(
                title = "Workspace Error",
                message = err,
                isError = true,
                modifier = Modifier.padding(12.dp)
            )
        }
        uiState.statusMessage?.let { msg ->
            GlassCard(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                contentPadding = PaddingValues(10.dp)
            ) {
                Text(msg, style = MaterialTheme.typography.bodySmall, color = tokens.accentCyan)
            }
        }

        when (tabIndex) {
            0 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        GlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (uiState.safTreeUri != null) "SAF Folder: ${uiState.safFolderName}" else "Project: ${uiState.currentProject}",
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "Path: /${uiState.currentRelativeDir}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.accentIce
                                    )
                                }
                                if (uiState.currentRelativeDir.isNotBlank()) {
                                    IconButton(onClick = onNavigateUp) {
                                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Up directory")
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Android Scoped Storage: App workspaces live in private sandbox storage. Use 'Bind SAF Folder' to grant persistent access to any user-selected external directory; protected /data/data and other apps' private folders remain restricted by Android OS.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassOutlinedButton(
                                    text = if (uiState.safTreeUri != null) "Use Internal" else "Bind SAF Folder",
                                    icon = Icons.Outlined.FolderOpen,
                                    onClick = {
                                        if (uiState.safTreeUri != null) onClearSafBinding()
                                        else safFolderLauncher.launch(null)
                                    },
                                    modifier = Modifier.weight(1f).testTag("workspace_saf_button")
                                )
                                GlassOutlinedButton(
                                    text = "Export ZIP",
                                    icon = Icons.Outlined.Share,
                                    onClick = {
                                        scope.launch {
                                            onExportZip().onSuccess { zip ->
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    zip
                                                )
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = "application/zip"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                context.startActivity(Intent.createChooser(share, "Export Project ZIP"))
                                            }.onFailure { err ->
                                                Toast.makeText(context, err.message, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.weight(1f).testTag("workspace_export_zip_button")
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                GlassActionButton(
                                    text = "New File",
                                    icon = Icons.Outlined.NoteAdd,
                                    onClick = { showCreateFileDialog = true },
                                    modifier = Modifier.weight(1f).testTag("workspace_new_file_button")
                                )
                                GlassOutlinedButton(
                                    text = "New Folder",
                                    icon = Icons.Outlined.CreateNewFolder,
                                    onClick = { showCreateFolderDialog = true },
                                    modifier = Modifier.weight(1f).testTag("workspace_new_folder_button")
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = uiState.searchQuery,
                            onValueChange = onSearch,
                            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                            placeholder = { Text("Search filenames or code in project...") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().testTag("workspace_search_input")
                        )
                    }

                    val listToShow = if (uiState.searchQuery.isNotBlank()) uiState.searchResults else uiState.nodes
                    if (listToShow.isEmpty()) {
                        item {
                            StatePlaceholderCard(
                                title = "Empty Folder",
                                message = "Create a file, create a folder, or ask the AI Architect to scaffold a project here."
                            )
                        }
                    } else {
                        items(listToShow, key = { it.id }) { node ->
                            GlassCard(
                                onClick = {
                                    onNavigateInto(node)
                                    if (!node.isDirectory) tabIndex = 1
                                },
                                contentPadding = PaddingValues(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = if (node.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                            contentDescription = null,
                                            tint = if (node.isDirectory) tokens.accentCyan else tokens.accentIce
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(node.name, style = MaterialTheme.typography.titleSmall)
                                            Text(
                                                if (node.isDirectory) "Folder" else "${node.sizeBytes} bytes • ${node.relativePath}",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                    Row {
                                        IconButton(onClick = { renamingNode = node }) {
                                            Icon(Icons.Outlined.DriveFileRenameOutline, contentDescription = "Rename", modifier = Modifier.size(18.dp))
                                        }
                                        IconButton(onClick = { onDeleteNode(node) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Delete", tint = MEndColors.CoralError, modifier = Modifier.size(18.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            1 -> {
                val activeFile = uiState.selectedFileNode
                if (activeFile == null) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(16.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        StatePlaceholderCard(
                            title = "No File Open",
                            message = "Select a file from Explorer to view, syntax-highlight, or edit it.",
                            actionLabel = "Go to Explorer",
                            onAction = { tabIndex = 0 }
                        )
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GlassCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(activeFile.name, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (uiState.editorDirty) "Unsaved changes" else "Saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (uiState.editorDirty) MEndColors.AmberWarn else MEndColors.EmeraldOk
                                    )
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    GlassOutlinedButton(
                                        text = if (previewHighlightMode) "Edit" else "Highlight",
                                        onClick = { previewHighlightMode = !previewHighlightMode }
                                    )
                                    GlassActionButton(
                                        text = "Save",
                                        icon = Icons.Outlined.Save,
                                        onClick = onSaveEditor,
                                        modifier = Modifier.testTag("workspace_save_file_button")
                                    )
                                }
                            }
                        }

                        if (previewHighlightMode) {
                            LazyColumn(modifier = Modifier.weight(1f)) {
                                item {
                                    SyntaxHighlightedCodeBlock(
                                        code = uiState.editorContent,
                                        language = activeFile.extension
                                    )
                                }
                            }
                        } else {
                            OutlinedTextField(
                                value = uiState.editorContent,
                                onValueChange = onUpdateEditor,
                                textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth()
                                    .testTag("workspace_code_editor")
                            )
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        GlassCard(highlighted = true) {
                            Text("AI Project Architect", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Instruct AI to scaffold multi-file apps, fix project errors, or refactor code directly in '${uiState.currentProject}'.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = aiInstruction,
                                onValueChange = { aiInstruction = it },
                                label = { Text("Natural-language project instruction") },
                                placeholder = { Text("e.g. Inside MyProject, create app.py, requirements.txt, and README.md") },
                                minLines = 2,
                                maxLines = 4,
                                modifier = Modifier.fillMaxWidth().testTag("workspace_ai_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            GlassActionButton(
                                text = "Execute AI Workspace Task",
                                icon = Icons.Outlined.AutoAwesome,
                                enabled = aiInstruction.isNotBlank() && !uiState.isAiWorking,
                                onClick = {
                                    onRunAiCommand(aiInstruction)
                                    aiInstruction = ""
                                },
                                modifier = Modifier.fillMaxWidth().testTag("workspace_ai_run_button")
                            )
                        }
                    }

                    item {
                        GlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Project Diagnostics & Git Status", style = MaterialTheme.typography.titleMedium)
                                GlassOutlinedButton(
                                    text = "Scan",
                                    icon = Icons.Outlined.BugReport,
                                    onClick = onRunDiagnostics,
                                    modifier = Modifier.testTag("workspace_diagnostics_button")
                                )
                            }
                            uiState.diagnostics?.let { diag ->
                                Spacer(Modifier.height(8.dp))
                                StatusChip(
                                    label = "${diag.fileCount} files • ${diag.issues.size} issues",
                                    color = if (diag.issues.isEmpty()) MEndColors.EmeraldOk else MEndColors.AmberWarn
                                )
                                diag.gitBranch?.let { branch ->
                                    Spacer(Modifier.height(6.dp))
                                    Text("Git HEAD: $branch", style = MaterialTheme.typography.labelSmall, color = tokens.accentCyan)
                                }
                                diag.issues.forEach { issue ->
                                    Spacer(Modifier.height(4.dp))
                                    Text("• $issue", style = MaterialTheme.typography.bodySmall, color = MEndColors.CoralError)
                                }
                            }
                            if (uiState.treeSummary.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text("Project Structure", style = MaterialTheme.typography.labelMedium, color = tokens.accentIce)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    uiState.treeSummary,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateFolderDialog) {
        var folderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            containerColor = tokens.glassElevated,
            title = { Text("Create Folder") },
            text = {
                OutlinedTextField(
                    value = folderName,
                    onValueChange = { folderName = it },
                    label = { Text("Folder name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (folderName.isNotBlank()) onCreateFolder(folderName)
                        showCreateFolderDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateFolderDialog = false }) { Text("Cancel") } }
        )
    }

    if (showCreateFileDialog) {
        var fileName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFileDialog = false },
            containerColor = tokens.glassElevated,
            title = { Text("Create File") },
            text = {
                OutlinedTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = { Text("File name (e.g. app.py)") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (fileName.isNotBlank()) onCreateFile(fileName, "")
                        showCreateFileDialog = false
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showCreateFileDialog = false }) { Text("Cancel") } }
        )
    }

    renamingNode?.let { node ->
        var newName by remember(node.id) { mutableStateOf(node.name) }
        AlertDialog(
            onDismissRequest = { renamingNode = null },
            containerColor = tokens.glassElevated,
            title = { Text("Rename ${node.name}") },
            text = {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (newName.isNotBlank()) onRenameNode(node, newName)
                        renamingNode = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Rename") }
            },
            dismissButton = { TextButton(onClick = { renamingNode = null }) { Text("Cancel") } }
        )
    }
}
