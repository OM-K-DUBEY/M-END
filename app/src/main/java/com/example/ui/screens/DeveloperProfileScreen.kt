package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Launch
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.designsystem.GlassActionButton
import com.example.designsystem.GlassCard
import com.example.designsystem.GlassOutlinedButton
import com.example.designsystem.StatusChip
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DeveloperProfileScreen() {
    val context = LocalContext.current
    val tokens = LocalGlassTokens.current
    var showLicensesDialog by remember { mutableStateOf(false) }

    val infinite = rememberInfiniteTransition(label = "devIdentity")
    val scanX by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2800, easing = LinearEasing), RepeatMode.Restart),
        label = "scanX"
    )

    fun openTelegramUrl(url: String) {
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("developer_profile_screen"),
        contentPadding = PaddingValues(14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Distinctive Anodized Metallic Identity Header
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF0A0F16),
                                Color(0xFF131D29),
                                Color(0xFF090D12)
                            )
                        )
                    )
                    .border(BorderStroke(1.2.dp, MEndColors.SubtleCyan.copy(alpha = 0.55f)), RoundedCornerShape(20.dp))
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    val beamX = size.width * scanX
                    drawLine(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.Transparent,
                                MEndColors.SubtleCyan.copy(alpha = 0.28f),
                                Color.Transparent
                            )
                        ),
                        start = Offset(beamX, 0f),
                        end = Offset(beamX, size.height),
                        strokeWidth = 36f
                    )
                }

                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(62.dp)
                                .clip(CircleShape)
                                .background(
                                    Brush.radialGradient(
                                        colors = listOf(Color(0xFF1F2D3D), Color(0xFF0A0D12))
                                    )
                                )
                                .border(1.5.dp, MEndColors.SubtleCyan, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "HW",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MEndColors.SubtleCyan,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Column {
                            Text(
                                text = "Hackerwibes",
                                style = MaterialTheme.typography.headlineLarge,
                                color = MEndColors.CrispWhite
                            )
                            Text(
                                text = "Creator & Lead Architect • M-END",
                                style = MaterialTheme.typography.labelMedium,
                                color = MEndColors.IceBlue
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusChip(label = "Telegram: @Hackerwibes", color = MEndColors.SubtleCyan, icon = Icons.Outlined.Verified)
                        StatusChip(label = "Full-Stack & Android", color = MEndColors.MetallicSilver, icon = Icons.Outlined.Code)
                    }
                }
            }
        }

        // About Section
        item {
            GlassCard(highlighted = true) {
                Text("About the Developer", style = MaterialTheme.typography.titleLarge, color = tokens.accentCyan)
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "I am an Android application developer, web application developer, Telegram bot developer, and full-stack developer.\n" +
                        "I build digital products, powerful automation systems, and advanced software solutions. My goal is to turn ambitious ideas into functional technology.",
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Skills & Expertise
        item {
            GlassCard {
                Text("Engineering Expertise", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "Android (Kotlin & Compose)",
                        "AI Systems & MCP",
                        "Web Applications",
                        "Telegram Bot Automation",
                        "Full-Stack Architecture",
                        "Security Tooling"
                    ).forEach { skill ->
                        StatusChip(label = skill, color = tokens.accentIce)
                    }
                }
            }
        }

        // Verified Telegram Contact & Channels
        item {
            GlassCard {
                Text("Official Channels & Contact", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Connect directly via verified Telegram destinations:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                GlassActionButton(
                    text = "Contact @Hackerwibes on Telegram",
                    icon = Icons.AutoMirrored.Outlined.Send,
                    onClick = { openTelegramUrl("https://t.me/Hackerwibes") },
                    modifier = Modifier.fillMaxWidth().testTag("dev_contact_telegram_button")
                )
                Spacer(Modifier.height(8.dp))
                GlassOutlinedButton(
                    text = "Channel: t.me/HackerWibesTools",
                    icon = Icons.AutoMirrored.Outlined.Launch,
                    onClick = { openTelegramUrl("https://t.me/HackerWibesTools") },
                    modifier = Modifier.fillMaxWidth().testTag("dev_channel_tools_button")
                )
                Spacer(Modifier.height(8.dp))
                GlassOutlinedButton(
                    text = "Channel: t.me/geniushackertools",
                    icon = Icons.AutoMirrored.Outlined.Launch,
                    onClick = { openTelegramUrl("https://t.me/geniushackertools") },
                    modifier = Modifier.fillMaxWidth().testTag("dev_channel_genius_button")
                )
            }
        }

        // Application Info & Licenses
        item {
            GlassCard {
                Text("Application & Credits", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("Application: M-END", style = MaterialTheme.typography.bodyMedium)
                Text("Version: ${BuildConfig.VERSION_NAME} (Build ${BuildConfig.VERSION_CODE})", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("Package: ${BuildConfig.APPLICATION_ID}", style = MaterialTheme.typography.labelSmall, color = tokens.accentIce)
                Spacer(Modifier.height(10.dp))
                GlassOutlinedButton(
                    text = "View Open-Source Licenses",
                    onClick = { showLicensesDialog = true },
                    modifier = Modifier.fillMaxWidth().testTag("dev_licenses_button")
                )
            }
        }
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            containerColor = tokens.glassElevated,
            title = { Text("Open-Source Licenses") },
            text = {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        Text(
                            "• AndroidX Jetpack (Compose, Room, DataStore, Navigation, Lifecycle) — Apache License 2.0\n" +
                                "• Kotlin Standard Library & Coroutines — Apache License 2.0\n" +
                                "• OkHttp & Retrofit & Moshi — Apache License 2.0\n" +
                                "• Coil Image Loading — Apache License 2.0\n" +
                                "• Firebase Android SDK (AI Logic & App Check) — Apache License 2.0\n" +
                                "• Google Fonts (Space Grotesk, Inter, JetBrains Mono) — SIL Open Font License 1.1",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Close") }
            }
        )
    }
}
