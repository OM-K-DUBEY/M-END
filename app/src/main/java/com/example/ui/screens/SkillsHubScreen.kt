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
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.unit.dp
import com.example.core.model.SkillDefinition
import com.example.core.model.SkillExecutionLog
import com.example.core.model.SkillPermission
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.MarkdownText
import com.example.designsystem.OrbitalPulseLoader
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.ui.state.SkillsHubUiState
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors

@Composable
fun SkillsHubScreen(
    uiState: SkillsHubUiState,
    installedSkills: List<SkillDefinition>,
    logs: List<SkillExecutionLog>,
    onSearchGitHub: (String) -> Unit,
    onImportGitHub: (String) -> Unit,
    onToggleEnabled: (String, Boolean) -> Unit,
    onUpdatePermissions: (String, List<SkillPermission>) -> Unit,
    onUpdateSkill: (String) -> Unit,
    onUninstallSkill: (String) -> Unit
) {
    val tokens = LocalGlassTokens.current
    var tabIndex by remember { mutableIntStateOf(0) }
    var repoUrlInput by remember { mutableStateOf("") }
    var searchQuery by remember { mutableStateOf("") }
    var inspectingSkill by remember { mutableStateOf<SkillDefinition?>(null) }
    var permissionReviewSkill by remember { mutableStateOf<SkillDefinition?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .testTag("skills_hub_screen")
    ) {
        TabRow(
            selectedTabIndex = tabIndex,
            containerColor = tokens.glassSurface
        ) {
            Tab(selected = tabIndex == 0, onClick = { tabIndex = 0 }, text = { Text("Installed (${installedSkills.size})") })
            Tab(selected = tabIndex == 1, onClick = { tabIndex = 1 }, text = { Text("Discover GitHub") })
            Tab(selected = tabIndex == 2, onClick = { tabIndex = 2 }, text = { Text("Logs (${logs.size})") })
        }

        if (uiState.isImporting || uiState.isSearchingGitHub) {
            OrbitalPulseLoader(
                label = if (uiState.isImporting) "Inspecting GitHub repository & validating manifest..." else "Searching GitHub repositories...",
                modifier = Modifier.padding(14.dp)
            )
        }

        uiState.errorMessage?.let { err ->
            StatePlaceholderCard(
                title = "Skill Operation Error",
                message = err,
                isError = true,
                modifier = Modifier.padding(12.dp)
            )
        }
        uiState.statusMessage?.let { msg ->
            GlassCard(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                contentPadding = PaddingValues(12.dp)
            ) {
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
                    if (installedSkills.isEmpty()) {
                        item {
                            StatePlaceholderCard(
                                title = "No Skills Installed",
                                message = "Import a compatible GitHub skill repository containing mend-skill.json, skill.json, or SKILL.md.",
                                icon = Icons.Outlined.Extension
                            )
                        }
                    } else {
                        items(installedSkills, key = { it.id }) { skill ->
                            GlassCard(highlighted = skill.isEnabled) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(skill.name, style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            "v${skill.version} • ${skill.format} • ${skill.repositoryOwner}/${skill.repositoryName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = tokens.accentIce
                                        )
                                    }
                                    Switch(
                                        checked = skill.isEnabled,
                                        onCheckedChange = { onToggleEnabled(skill.id, it) }
                                    )
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    skill.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StatusChip(
                                        label = if (skill.isValidated) "Validated" else "Unverified",
                                        color = if (skill.isValidated) MEndColors.EmeraldOk else MEndColors.AmberWarn
                                    )
                                    StatusChip(
                                        label = "${skill.grantedPermissions.size}/${skill.requiredPermissions.size} Perms",
                                        color = if (skill.grantedPermissions.size == skill.requiredPermissions.size) tokens.accentCyan else MEndColors.AmberWarn
                                    )
                                    StatusChip(
                                        label = "${skill.tools.size} Tools",
                                        color = tokens.metallicAccent
                                    )
                                }
                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    GlassOutlinedButton(
                                        text = "Docs & Spec",
                                        onClick = { inspectingSkill = skill },
                                        modifier = Modifier.weight(1f)
                                    )
                                    GlassOutlinedButton(
                                        text = "Permissions",
                                        icon = Icons.Outlined.Security,
                                        onClick = { permissionReviewSkill = skill },
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (!skill.isBuiltIn) {
                                        IconButton(onClick = { onUpdateSkill(skill.id) }) {
                                            Icon(Icons.Outlined.Refresh, contentDescription = "Update from GitHub")
                                        }
                                        IconButton(onClick = { onUninstallSkill(skill.id) }) {
                                            Icon(Icons.Outlined.Delete, contentDescription = "Uninstall", tint = MEndColors.CoralError)
                                        }
                                    }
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
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    item {
                        GlassCard {
                            Text("Import GitHub Skill Repository", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "M-END validates repositories for mend-skill.json, skill.json, or SKILL.md manifests. Incompatible repos are rejected.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedTextField(
                                value = repoUrlInput,
                                onValueChange = { repoUrlInput = it },
                                label = { Text("GitHub URL or owner/repo") },
                                placeholder = { Text("https://github.com/owner/repo") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth().testTag("skills_import_url_input")
                            )
                            Spacer(Modifier.height(10.dp))
                            GlassActionButton(
                                text = "Inspect & Import Skill",
                                icon = Icons.Outlined.Download,
                                enabled = repoUrlInput.isNotBlank() && !uiState.isImporting,
                                onClick = { onImportGitHub(repoUrlInput) },
                                modifier = Modifier.fillMaxWidth().testTag("skills_import_button")
                            )
                        }
                    }

                    item {
                        GlassCard {
                            Text("Search GitHub Repositories", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    placeholder = { Text("e.g. SKILL.md agent skill") },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f).testTag("skills_search_input")
                                )
                                GlassActionButton(
                                    text = "Search",
                                    icon = Icons.Outlined.Search,
                                    onClick = { onSearchGitHub(searchQuery) },
                                    modifier = Modifier.testTag("skills_search_button")
                                )
                            }
                        }
                    }

                    items(uiState.searchResults, key = { it.fullName }) { repo ->
                        GlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(repo.fullName, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${repo.language} • ★ ${repo.stars}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = tokens.accentCyan
                                    )
                                }
                                GlassOutlinedButton(
                                    text = "Import",
                                    onClick = { onImportGitHub(repo.fullName) }
                                )
                            }
                            Spacer(Modifier.height(6.dp))
                            Text(
                                repo.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            2 -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (logs.isEmpty()) {
                        item {
                            StatePlaceholderCard(
                                title = "No Execution Logs Yet",
                                message = "Skill tool executions, permission approvals, and GitHub imports are logged here."
                            )
                        }
                    } else {
                        items(logs, key = { it.id }) { log ->
                            GlassCard(contentPadding = PaddingValues(12.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text("${log.skillName} • ${log.toolName}", style = MaterialTheme.typography.titleSmall)
                                    StatusChip(
                                        label = log.status,
                                        color = if (log.status.contains("FAIL")) MEndColors.CoralError else tokens.accentCyan
                                    )
                                }
                                Spacer(Modifier.height(4.dp))
                                Text(log.summary, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }
    }

    inspectingSkill?.let { skill ->
        AlertDialog(
            onDismissRequest = { inspectingSkill = null },
            containerColor = tokens.glassElevated,
            title = { Text("${skill.name} v${skill.version}") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text("Repository: ${skill.repositoryUrl}", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                        Text("Validation: ${skill.validationNote}", style = MaterialTheme.typography.labelSmall, color = MEndColors.EmeraldOk)
                        if (skill.dependencies.isNotEmpty()) {
                            Text("Dependencies: ${skill.dependencies.joinToString()}", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        MarkdownText(markdown = skill.documentation.ifBlank { skill.description })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingSkill = null }) { Text("Close") }
            }
        )
    }

    permissionReviewSkill?.let { skill ->
        var selectedPerms by remember(skill.id) { mutableStateOf(skill.grantedPermissions.toSet()) }
        AlertDialog(
            onDismissRequest = { permissionReviewSkill = null },
            containerColor = tokens.glassElevated,
            title = { Text("Skill Permission Review") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Third-party skill instructions are treated as untrusted input. Grant only the permissions you intend '${skill.name}' to exercise.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (skill.requiredPermissions.isEmpty()) {
                        Text("This skill declares no elevated resource permissions.", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        skill.requiredPermissions.forEach { perm ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = perm in selectedPerms,
                                    onCheckedChange = { checked ->
                                        selectedPerms = if (checked) selectedPerms + perm else selectedPerms - perm
                                    }
                                )
                                Spacer(Modifier.width(6.dp))
                                Column {
                                    Text(perm.title, style = MaterialTheme.typography.titleSmall)
                                    Text(perm.riskNote, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdatePermissions(skill.id, selectedPerms.toList())
                        permissionReviewSkill = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = tokens.accentCyan, contentColor = MEndColors.VoidObsidian)
                ) { Text("Save Permissions") }
            },
            dismissButton = {
                TextButton(onClick = { permissionReviewSkill = null }) { Text("Cancel") }
            }
        )
    }
}
