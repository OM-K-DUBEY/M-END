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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.MenuBook
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.model.AiProviderConfig
import com.example.core.model.ChatSession
import com.example.core.model.McpServerConfig
import com.example.core.model.SkillDefinition
import com.example.core.network.NetworkStatus
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.OfflineBanner
import com.example.designsystem.SectionHeader
import com.example.designsystem.StatusChip
import com.example.ui.navigation.MEndDestination
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    currentSession: ChatSession?,
    networkStatus: NetworkStatus,
    providers: List<AiProviderConfig>,
    skills: List<SkillDefinition>,
    mcpServers: List<McpServerConfig>,
    projectCount: Int,
    reportCount: Int,
    onNavigate: (MEndDestination) -> Unit,
    onQuickPrompt: (String) -> Unit
) {
    val tokens = LocalGlassTokens.current
    var quickPrompt by remember { mutableStateOf("") }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("home_screen"),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(highlighted = true) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "M-END WORKSTATION",
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.accentCyan
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Your Phone. Your Intelligence. Your Control.",
                            style = MaterialTheme.typography.headlineMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    StatusChip(
                        label = if (networkStatus.hasTransport) networkStatus.transportLabel else "Offline",
                        color = if (networkStatus.hasTransport) MEndColors.EmeraldOk else MEndColors.AmberWarn,
                        icon = if (networkStatus.hasTransport) Icons.Outlined.CloudDone else Icons.Outlined.CloudOff
                    )
                }

                Spacer(Modifier.height(14.dp))

                OutlinedTextField(
                    value = quickPrompt,
                    onValueChange = { quickPrompt = it },
                    label = { Text("Quick AI / Workstation Command") },
                    placeholder = { Text("Ask AI, scaffold a project, or analyze code...") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_quick_prompt_input")
                )

                Spacer(Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GlassActionButton(
                        text = "Launch AI Chat",
                        icon = Icons.Outlined.AutoAwesome,
                        onClick = {
                            if (quickPrompt.isNotBlank()) {
                                onQuickPrompt(quickPrompt)
                                quickPrompt = ""
                            } else {
                                onNavigate(MEndDestination.AI_CHAT)
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("home_launch_chat_button")
                    )
                    GlassOutlinedButton(
                        text = "Voice",
                        icon = Icons.Outlined.Mic,
                        onClick = { onNavigate(MEndDestination.VOICE_ASSISTANT) },
                        modifier = Modifier.testTag("home_voice_button")
                    )
                }
            }
        }

        if (!networkStatus.hasTransport || networkStatus.serviceReachable == false) {
            item {
                OfflineBanner(detail = networkStatus.statusDetail)
            }
        }

        if (currentSession != null) {
            item {
                GlassCard(
                    onClick = { onNavigate(MEndDestination.AI_CHAT) },
                    modifier = Modifier.testTag("home_resume_session_card")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "ACTIVE SESSION",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentIce
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = currentSession.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Model: ${currentSession.modelId} • Workspace: ${currentSession.workspaceName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "Continue session",
                            tint = tokens.accentCyan
                        )
                    }
                }
            }
        }

        item {
            SectionHeader(
                title = "Workstation Modules",
                subtitle = "All subsystems operational on-device"
            )
        }

        item {
            val activeSkillsCount = skills.count { it.isEnabled }
            val connectedMcpCount = mcpServers.count { it.isConnected }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 2
            ) {
                ModuleTile(
                    title = "AI Chat",
                    metric = "${providers.size} providers",
                    icon = Icons.Outlined.AutoAwesome,
                    onClick = { onNavigate(MEndDestination.AI_CHAT) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "Skills Hub",
                    metric = "$activeSkillsCount active skills",
                    icon = Icons.Outlined.Extension,
                    onClick = { onNavigate(MEndDestination.SKILLS_HUB) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "File Workspace",
                    metric = "$projectCount projects",
                    icon = Icons.Outlined.FolderOpen,
                    onClick = { onNavigate(MEndDestination.FILE_WORKSPACE) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "Security Lab",
                    metric = "$reportCount APK audits",
                    icon = Icons.Outlined.Security,
                    onClick = { onNavigate(MEndDestination.SECURITY_LAB) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "Voice Control",
                    metric = "STT • TTS • Apps",
                    icon = Icons.Outlined.Mic,
                    onClick = { onNavigate(MEndDestination.VOICE_ASSISTANT) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "AI Providers",
                    metric = "BYOK & Built-in",
                    icon = Icons.Outlined.Code,
                    onClick = { onNavigate(MEndDestination.AI_PROVIDERS) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "MCP Servers",
                    metric = "$connectedMcpCount connected",
                    icon = Icons.Outlined.Hub,
                    onClick = { onNavigate(MEndDestination.MCP_CONNECTIONS) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "Sessions",
                    metric = "Auto-saved state",
                    icon = Icons.Outlined.History,
                    onClick = { onNavigate(MEndDestination.SESSIONS) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "User Guide",
                    metric = "16 chapters",
                    icon = Icons.Outlined.MenuBook,
                    onClick = { onNavigate(MEndDestination.USER_GUIDE) },
                    modifier = Modifier.weight(1f)
                )
                ModuleTile(
                    title = "Settings",
                    metric = "Keystore & Theme",
                    icon = Icons.Outlined.Settings,
                    onClick = { onNavigate(MEndDestination.SETTINGS) },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            GlassCard(
                onClick = { onNavigate(MEndDestination.DEVELOPER_PROFILE) },
                modifier = Modifier.testTag("home_developer_card")
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Outlined.Person,
                            contentDescription = "Hackerwibes",
                            tint = tokens.accentCyan,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(
                                text = "Built by Hackerwibes",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(
                                text = "Telegram channels, developer profile & licenses",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                        contentDescription = null,
                        tint = tokens.metallicAccent
                    )
                }
            }
        }
    }
}

@Composable
private fun ModuleTile(
    title: String,
    metric: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    GlassCard(
        modifier = modifier.testTag("module_tile_${title.lowercase().replace(' ', '_')}"),
        contentPadding = PaddingValues(14.dp),
        onClick = onClick
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = tokens.accentCyan,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = metric,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
