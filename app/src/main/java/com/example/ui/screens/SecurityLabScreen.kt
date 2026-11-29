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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.VerifiedUser
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.core.model.ApkAnalysisReport
import com.example.core.model.SeverityLevel
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.MarkdownText
import com.example.designsystem.OrbitalPulseLoader
import com.example.designsystem.StatePlaceholderCard
import com.example.designsystem.StatusChip
import com.example.ui.state.SecurityLabUiState
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import java.io.File

@Composable
fun SecurityLabScreen(
    uiState: SecurityLabUiState,
    savedReports: List<ApkAnalysisReport>,
    onSetAuthorization: (Boolean) -> Unit,
    onAnalyzeApkUri: (Uri) -> Unit,
    onAnalyzeSelfApk: () -> Unit,
    onSelectReport: (ApkAnalysisReport) -> Unit,
    onDeleteReport: (String) -> Unit,
    onExplainWithAi: () -> Unit,
    buildReportMarkdown: (ApkAnalysisReport) -> String
) {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    var reportTab by remember { mutableIntStateOf(0) }

    val apkPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        uri?.let { onAnalyzeApkUri(it) }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("security_lab_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(highlighted = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Security, contentDescription = null, tint = tokens.accentCyan)
                    Spacer(Modifier.width(8.dp))
                    Text("Authorized APK Security Lab", style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Inspect AndroidManifest.xml (binary AXML), DEX headers, permissions, exported components, X.509 certificates, and static security patterns on applications you own or are authorized to test.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Checkbox(
                        checked = uiState.authorizationConfirmed,
                        onCheckedChange = onSetAuthorization,
                        modifier = Modifier.testTag("security_auth_checkbox")
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "I confirm I own or have explicit authorization to analyze the selected APK.",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassActionButton(
                        text = "Select APK",
                        icon = Icons.Outlined.FolderOpen,
                        enabled = !uiState.isAnalyzing,
                        onClick = {
                            apkPicker.launch(arrayOf("application/vnd.android.package-archive", "application/octet-stream", "*/*"))
                        },
                        modifier = Modifier.weight(1f).testTag("security_select_apk_button")
                    )
                    GlassOutlinedButton(
                        text = "Audit Self APK",
                        icon = Icons.Outlined.VerifiedUser,
                        enabled = !uiState.isAnalyzing,
                        onClick = onAnalyzeSelfApk,
                        modifier = Modifier.weight(1f).testTag("security_self_audit_button")
                    )
                }
            }
        }

        if (uiState.isAnalyzing) {
            item {
                GlassCard {
                    OrbitalPulseLoader(label = uiState.progressLabel.ifBlank { "Analyzing APK..." })
                }
            }
        }

        uiState.errorMessage?.let { err ->
            item {
                StatePlaceholderCard(title = "Analysis Blocked / Error", message = err, isError = true)
            }
        }

        val report = uiState.activeReport
        if (report == null) {
            item {
                StatePlaceholderCard(
                    title = "No Active Inspection",
                    message = "Confirm authorization above and select an APK file or audit M-END's own APK to inspect manifest flags, permissions, DEX metadata, and vulnerabilities."
                )
            }
        } else {
            item {
                GlassCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(report.packageName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${report.fileName} • v${report.versionName} (${report.versionCode}) • minSdk ${report.minSdk} / targetSdk ${report.targetSdk}",
                                style = MaterialTheme.typography.labelSmall,
                                color = tokens.accentIce
                            )
                        }
                        GlassOutlinedButton(
                            text = "Export",
                            icon = Icons.Outlined.Download,
                            onClick = {
                                runCatching {
                                    val exportDir = File(context.cacheDir, "exports").apply { if (!exists()) mkdirs() }
                                    val safePkg = report.packageName.replace(Regex("[^A-Za-z0-9._-]"), "_")
                                    val outFile = File(exportDir, "${safePkg}_audit.md")
                                    outFile.writeText(buildReportMarkdown(report))
                                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
                                    val share = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/markdown"
                                        putExtra(Intent.EXTRA_STREAM, uri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    context.startActivity(Intent.createChooser(share, "Export Security Report"))
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message, Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.testTag("security_export_report_button")
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    TabRow(selectedTabIndex = reportTab, containerColor = tokens.glassSurface) {
                        Tab(selected = reportTab == 0, onClick = { reportTab = 0 }, text = { Text("Findings (${report.findings.size})") })
                        Tab(selected = reportTab == 1, onClick = { reportTab = 1 }, text = { Text("Perms (${report.permissions.size})") })
                        Tab(selected = reportTab == 2, onClick = { reportTab = 2 }, text = { Text("Info & Tree") })
                    }
                }
            }

            when (reportTab) {
                0 -> {
                    item {
                        GlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("AI-Assisted Security Review", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                Spacer(Modifier.width(8.dp))
                                GlassActionButton(
                                    text = if (uiState.isExplainingWithAi) "Analyzing..." else "Explain with AI",
                                    icon = Icons.Outlined.AutoAwesome,
                                    enabled = !uiState.isExplainingWithAi,
                                    onClick = onExplainWithAi,
                                    modifier = Modifier.testTag("security_ai_explain_button")
                                )
                            }
                            if (uiState.isExplainingWithAi) {
                                Spacer(Modifier.height(8.dp))
                                OrbitalPulseLoader(label = "Generating defensive audit summary...")
                            }
                            if (uiState.aiExplanation.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                MarkdownText(markdown = uiState.aiExplanation)
                            }
                        }
                    }
                    items(report.findings) { finding ->
                        val color = when (finding.severity) {
                            SeverityLevel.CRITICAL, SeverityLevel.HIGH -> MEndColors.CoralError
                            SeverityLevel.MEDIUM -> MEndColors.AmberWarn
                            SeverityLevel.LOW -> tokens.accentIce
                            SeverityLevel.INFO -> tokens.accentCyan
                        }
                        GlassCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(finding.title, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                StatusChip(label = finding.severity.label, color = color)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("Evidence: ${finding.evidence}", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                            Spacer(Modifier.height(4.dp))
                            Text(finding.recommendation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                1 -> {
                    items(report.permissions) { perm ->
                        val color = when (perm.riskLevel) {
                            SeverityLevel.CRITICAL, SeverityLevel.HIGH -> MEndColors.CoralError
                            SeverityLevel.MEDIUM -> MEndColors.AmberWarn
                            else -> tokens.accentCyan
                        }
                        GlassCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(perm.name.substringAfterLast('.'), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                                StatusChip(label = perm.protectionHint, color = color)
                            }
                            Spacer(Modifier.height(4.dp))
                            Text(perm.explanation, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                2 -> {
                    item {
                        GlassCard {
                            Text("SHA-256: ${report.sha256}", style = MaterialTheme.typography.labelSmall, color = tokens.accentCyan)
                            Spacer(Modifier.height(6.dp))
                            Text("DEX Count: ${report.dexCount} (est. ${report.dexTotalMethodsEstimate} methods)", style = MaterialTheme.typography.bodySmall)
                            Text("Native ABIs: ${report.nativeAbis.ifEmpty { listOf("None") }.joinToString()}", style = MaterialTheme.typography.bodySmall)
                            Text("Debuggable: ${report.debuggable} | AllowBackup: ${report.allowBackup} | Cleartext: ${report.usesCleartextTraffic}", style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(6.dp))
                            Text("Certificate: ${report.certificateSummary}", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                            if (report.exportedComponents.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text("Exported Components (${report.exportedComponents.size})", style = MaterialTheme.typography.titleSmall)
                                report.exportedComponents.forEach { comp ->
                                    Text("• $comp", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (report.detectedEndpoints.isNotEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text("Detected URLs (${report.detectedEndpoints.size})", style = MaterialTheme.typography.titleSmall)
                                report.detectedEndpoints.take(15).forEach { url ->
                                    Text("• $url", style = MaterialTheme.typography.labelSmall, color = tokens.metallicAccent)
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text("Archive Sample (${report.fileTreeSummary.size} entries)", style = MaterialTheme.typography.titleSmall)
                            report.fileTreeSummary.take(25).forEach { entry ->
                                Text("• $entry", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }
        }

        if (savedReports.isNotEmpty()) {
            item {
                Text("Saved Audit Reports", style = MaterialTheme.typography.titleMedium)
            }
            items(savedReports, key = { it.id }) { itemReport ->
                GlassCard(
                    onClick = { onSelectReport(itemReport) },
                    contentPadding = PaddingValues(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(itemReport.packageName, style = MaterialTheme.typography.titleSmall)
                            Text("${itemReport.fileName} • ${itemReport.findings.size} findings", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                        }
                        IconButton(onClick = { onDeleteReport(itemReport.id) }) {
                            Icon(Icons.Outlined.Delete, contentDescription = "Delete report", tint = MEndColors.CoralError)
                        }
                    }
                }
            }
        }
    }
}
