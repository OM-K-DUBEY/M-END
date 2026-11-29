package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.widget.Toast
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CleaningServices
import androidx.compose.material.icons.outlined.DeleteForever
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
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
import androidx.core.content.ContextCompat
import com.example.BuildConfig
import com.example.core.model.AiProviderConfig
import com.example.core.model.GlassThemeMode
import com.example.core.model.SkillDefinition
import com.example.data.UserPreferences
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.StatusChip
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    preferences: UserPreferences,
    providers: List<AiProviderConfig>,
    skills: List<SkillDefinition>,
    storedKeyCount: Int,
    hardwareKeystoreReady: Boolean,
    activeSessionId: String?,
    onSetThemeMode: (GlassThemeMode) -> Unit,
    onSetAnimationsEnabled: (Boolean) -> Unit,
    onSetDefaultModel: (String, String) -> Unit,
    onSetDefaultSkill: (String) -> Unit,
    onSetVoiceSettings: (String, Float, Float, Boolean) -> Unit,
    onSetSecurityAndNetwork: (Boolean, Int, Boolean, Boolean) -> Unit,
    onClearSafWorkspace: () -> Unit,
    onClearCache: () -> String,
    onClearCredentials: () -> Unit,
    onExportSanitizedBackup: suspend (String) -> String
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    val scope = rememberCoroutineScope()
    var statusNote by remember { mutableStateOf<String?>(null) }

    val micGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("settings_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        statusNote?.let { note ->
            item {
                GlassCard(contentPadding = PaddingValues(12.dp)) {
                    Text(note, style = MaterialTheme.typography.bodySmall, color = tokens.accentCyan)
                }
            }
        }

        // Theme & Animations
        item {
            GlassCard(highlighted = true) {
                Text("Appearance & Glass Theme", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GlassThemeMode.entries.forEach { mode ->
                        val active = preferences.themeMode == mode
                        AssistChip(
                            onClick = { onSetThemeMode(mode) },
                            label = {
                                Text(
                                    text = if (active) "✓ ${mode.label}" else mode.label,
                                    color = if (active) tokens.accentCyan else MaterialTheme.colorScheme.onSurface
                                )
                            },
                            modifier = Modifier.testTag("settings_theme_${mode.name.lowercase()}")
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Particle & Orbital Animations", style = MaterialTheme.typography.bodyMedium)
                        Text("Disable for low-power mode", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = preferences.animationsEnabled,
                        onCheckedChange = onSetAnimationsEnabled,
                        modifier = Modifier.testTag("settings_animations_switch")
                    )
                }
            }
        }

        // Voice & Language
        item {
            GlassCard {
                Text("Voice & Speech Settings", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text("Language (${preferences.voiceLanguageTag})", style = MaterialTheme.typography.labelMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("en-US", "en-GB", "hi-IN", "es-ES", "de-DE", "ja-JP").forEach { tag ->
                        AssistChip(
                            onClick = {
                                onSetVoiceSettings(tag, preferences.ttsRate, preferences.ttsPitch, preferences.autoSpeakResponses)
                            },
                            label = { Text(if (preferences.voiceLanguageTag == tag) "✓ $tag" else tag) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text("Speech Rate: ${"%.1f".format(preferences.ttsRate)}x", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = preferences.ttsRate,
                    onValueChange = {
                        onSetVoiceSettings(preferences.voiceLanguageTag, it, preferences.ttsPitch, preferences.autoSpeakResponses)
                    },
                    valueRange = 0.5f..2.0f
                )
                Text("Pitch: ${"%.1f".format(preferences.ttsPitch)}x", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = preferences.ttsPitch,
                    onValueChange = {
                        onSetVoiceSettings(preferences.voiceLanguageTag, preferences.ttsRate, it, preferences.autoSpeakResponses)
                    },
                    valueRange = 0.5f..2.0f
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Auto-speak AI responses", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.autoSpeakResponses,
                        onCheckedChange = {
                            onSetVoiceSettings(preferences.voiceLanguageTag, preferences.ttsRate, preferences.ttsPitch, it)
                        }
                    )
                }
            }
        }

        // Defaults
        item {
            GlassCard {
                Text("Defaults (Provider, Model & Skill)", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Default Provider / Model", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    providers.forEach { p ->
                        val active = preferences.defaultProviderId == p.id
                        AssistChip(
                            onClick = { onSetDefaultModel(p.id, p.selectedModelId.ifBlank { "gemini-3.8-flash" }) },
                            label = { Text(if (active) "✓ ${p.name}" else p.name) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text("Default Skill", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    skills.filter { it.isEnabled }.forEach { sk ->
                        val active = preferences.defaultSkillId == sk.id
                        AssistChip(
                            onClick = { onSetDefaultSkill(sk.id) },
                            label = { Text(if (active) "✓ ${sk.name}" else sk.name) }
                        )
                    }
                }
            }
        }

        // Security, Keystore & Permissions
        item {
            GlassCard {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = tokens.accentCyan)
                    Text("Security, Keystore & Permissions", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    StatusChip(
                        label = if (hardwareKeystoreReady) "AndroidKeyStore Active" else "Software AES Fallback",
                        color = if (hardwareKeystoreReady) MEndColors.EmeraldOk else MEndColors.AmberWarn,
                        icon = Icons.Outlined.Key
                    )
                    StatusChip(
                        label = "$storedKeyCount Encrypted Keys",
                        color = tokens.accentCyan
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Microphone Permission: ${if (micGranted) "Granted" else "Not granted (requested on demand)"}",
                    style = MaterialTheme.typography.bodySmall
                )
                Text(
                    "SAF Workspace: ${preferences.safWorkspaceName.ifBlank { "Internal App Sandbox" }}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (preferences.safWorkspaceUri.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    GlassOutlinedButton(
                        text = "Release SAF Folder Binding",
                        onClick = {
                            onClearSafWorkspace()
                            statusNote = "Released external SAF folder binding."
                        }
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Confirm Sensitive MCP / File Tools", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.requireToolConfirmation,
                        onCheckedChange = {
                            onSetSecurityAndNetwork(
                                it,
                                preferences.networkTimeoutSeconds,
                                preferences.privacyRedactSensitiveLogs,
                                preferences.notificationsEnabled
                            )
                        }
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Redact Secrets in AI Context", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = preferences.privacyRedactSensitiveLogs,
                        onCheckedChange = {
                            onSetSecurityAndNetwork(
                                preferences.requireToolConfirmation,
                                preferences.networkTimeoutSeconds,
                                it,
                                preferences.notificationsEnabled
                            )
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text("Network Timeout: ${preferences.networkTimeoutSeconds}s", style = MaterialTheme.typography.labelSmall)
                Slider(
                    value = preferences.networkTimeoutSeconds.toFloat(),
                    onValueChange = {
                        onSetSecurityAndNetwork(
                            preferences.requireToolConfirmation,
                            it.toInt(),
                            preferences.privacyRedactSensitiveLogs,
                            preferences.notificationsEnabled
                        )
                    },
                    valueRange = 30f..120f
                )
            }
        }

        // Export, Cache & App Info
        item {
            GlassCard {
                Text("Storage, Backup & App Info", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassActionButton(
                        text = "Export Backup",
                        icon = Icons.Outlined.Download,
                        onClick = {
                            val id = activeSessionId
                            if (id.isNullOrBlank()) {
                                Toast.makeText(context, "No active session to export.", Toast.LENGTH_SHORT).show()
                            } else {
                                scope.launch {
                                    val json = onExportSanitizedBackup(id)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "M-END Sanitized Backup")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Export Sanitized Backup"))
                                }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    )
                    GlassOutlinedButton(
                        text = "Clear Cache",
                        icon = Icons.Outlined.CleaningServices,
                        onClick = { statusNote = onClearCache() },
                        modifier = Modifier.weight(1f).testTag("settings_clear_cache_button")
                    )
                }
                Spacer(Modifier.height(8.dp))
                GlassOutlinedButton(
                    text = "Wipe Encrypted API Keys",
                    icon = Icons.Outlined.DeleteForever,
                    borderColor = MEndColors.CoralError.copy(alpha = 0.55f),
                    onClick = {
                        onClearCredentials()
                        statusNote = "Wiped all stored encrypted credentials from Android Keystore vault."
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "M-END v${BuildConfig.VERSION_NAME} (Code ${BuildConfig.VERSION_CODE}) • ${BuildConfig.APPLICATION_ID}",
                    style = MaterialTheme.typography.labelSmall,
                    color = tokens.metallicAccent
                )
            }
        }
    }
}
