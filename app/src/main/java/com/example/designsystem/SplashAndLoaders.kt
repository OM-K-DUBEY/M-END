package com.example.designsystem

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.CloudOff
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.network.NetworkStatus
import com.example.ui.theme.LocalGlassTokens
import com.example.ui.theme.MEndColors
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private data class DustParticle(
    val xNorm: Float,
    val yNorm: Float,
    val vx: Float,
    val vy: Float,
    val radius: Float,
    val isSmoke: Boolean
)

@Composable
fun OrbitalPulseLoader(
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 28.dp,
    accentColor: Color = LocalGlassTokens.current.accentCyan
) {
    val transition = rememberInfiniteTransition(label = "orbitalLoader")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "angle"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val stroke = 2.5.dp.toPx()
            drawArc(
                color = accentColor.copy(alpha = 0.2f),
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke)
            )
            drawArc(
                color = accentColor,
                startAngle = angle,
                sweepAngle = 110f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawCircle(
                color = accentColor.copy(alpha = pulse),
                radius = this.size.minDimension * 0.16f
            )
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = accentColor
        )
    }
}

@Composable
fun SplashSmokeOverlay(
    networkStatus: NetworkStatus,
    isDissolving: Boolean,
    animationsEnabled: Boolean,
    onContinueOffline: () -> Unit,
    onDissolveComplete: () -> Unit
) {
    val tokens = LocalGlassTokens.current
    val dissolveProgress = remember { Animatable(0f) }

    val particles = remember {
        val rng = Random(2026)
        List(58) { idx ->
            val angle = rng.nextFloat() * 6.283f
            val speed = 0.18f + rng.nextFloat() * 0.65f
            DustParticle(
                xNorm = 0.35f + rng.nextFloat() * 0.30f,
                yNorm = 0.35f + rng.nextFloat() * 0.25f,
                vx = cos(angle) * speed * 0.45f,
                vy = -0.15f - kotlin.math.abs(sin(angle)) * speed * 0.55f,
                radius = if (idx % 5 == 0) 26f + rng.nextFloat() * 34f else 2f + rng.nextFloat() * 4.5f,
                isSmoke = idx % 5 == 0
            )
        }
    }

    LaunchedEffect(isDissolving, animationsEnabled) {
        if (isDissolving) {
            if (animationsEnabled) {
                dissolveProgress.animateTo(
                    targetValue = 1f,
                    animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing)
                )
            }
            onDissolveComplete()
        }
    }

    val p = dissolveProgress.value
    val contentAlpha = (1f - p * 1.25f).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color(0xFF0E141C).copy(alpha = (1f - p).coerceIn(0f, 1f)),
                        MEndColors.VoidObsidian.copy(alpha = (1f - p * 0.92f).coerceIn(0f, 1f))
                    )
                )
            )
            .testTag("splash_screen")
    ) {
        // Particle & smoke dispersion canvas
        if (p > 0.01f && animationsEnabled) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                particles.forEach { particle ->
                    val px = (particle.xNorm + particle.vx * p) * w
                    val py = (particle.yNorm + particle.vy * p) * h
                    val alpha = ((1f - p) * if (particle.isSmoke) 0.18f else 0.72f).coerceIn(0f, 1f)
                    val color = if (particle.isSmoke) {
                        MEndColors.MetallicSilver.copy(alpha = alpha)
                    } else {
                        MEndColors.IceBlue.copy(alpha = alpha)
                    }
                    drawCircle(
                        color = color,
                        radius = particle.radius * (1f + p * if (particle.isSmoke) 1.6f else 0.4f),
                        center = Offset(px, py)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .alpha(contentAlpha)
                .padding(horizontal = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(Color(0xFF0A0B0E))
                    .border(1.5.dp, tokens.glassActiveBorder, RoundedCornerShape(26.dp))
                    .padding(14.dp),
                contentAlignment = Alignment.Center
            ) {
                Image(
                    painter = painterResource(id = R.drawable.m_end_icon_fg_1795936238927),
                    contentDescription = "M-END Logo",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }

            Spacer(Modifier.height(22.dp))

            Text(
                text = "M-END",
                style = MaterialTheme.typography.displayLarge,
                color = MEndColors.CrispWhite,
                fontWeight = FontWeight.Bold
            )

            Spacer(Modifier.height(6.dp))

            Text(
                text = "Your Phone. Your Intelligence. Your Control.",
                style = MaterialTheme.typography.bodyMedium,
                color = MEndColors.MetallicSilver,
                textAlign = TextAlign.Center
            )

            Spacer(Modifier.height(28.dp))

            OrbitalPulseLoader(
                label = if (isDissolving) "Entering workstation..." else "Initializing subsystems...",
                accentColor = tokens.accentCyan
            )

            Spacer(Modifier.height(20.dp))

            val (statusIcon, statusColor, statusTitle) = when {
                networkStatus.serviceReachable == true -> Triple(
                    Icons.Outlined.CloudDone,
                    MEndColors.EmeraldOk,
                    "${networkStatus.transportLabel} • Services reachable"
                )
                networkStatus.hasTransport && networkStatus.serviceReachable == false -> Triple(
                    Icons.Outlined.CloudOff,
                    MEndColors.AmberWarn,
                    "${networkStatus.transportLabel} connected • External AI/GitHub unreachable"
                )
                networkStatus.hasTransport -> Triple(
                    Icons.Outlined.Sync,
                    tokens.accentCyan,
                    "${networkStatus.transportLabel} • Checking service reachability..."
                )
                else -> Triple(
                    Icons.Outlined.CloudOff,
                    MEndColors.AmberWarn,
                    "Offline mode • Local workspace & Security Lab ready"
                )
            }

            StatusChip(
                label = statusTitle,
                color = statusColor,
                icon = statusIcon,
                modifier = Modifier.testTag("splash_network_status")
            )

            if (!networkStatus.hasTransport || networkStatus.serviceReachable == false) {
                Spacer(Modifier.height(14.dp))
                GlassOutlinedButton(
                    text = "Continue Offline",
                    onClick = onContinueOffline,
                    borderColor = MEndColors.AmberWarn.copy(alpha = 0.5f),
                    modifier = Modifier.testTag("splash_continue_offline")
                )
            }

            Spacer(Modifier.height(40.dp))

            Text(
                text = "HACKERWIBES WORKSTATION ARCHITECTURE",
                style = MaterialTheme.typography.labelSmall,
                color = MEndColors.SteelGrey
            )
        }
    }
}
