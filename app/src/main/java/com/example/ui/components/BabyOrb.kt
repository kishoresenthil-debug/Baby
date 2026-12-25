package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.AssistantState
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.NeonViolet
import com.example.ui.theme.StatusError
import com.example.ui.theme.StatusVerified
import com.example.ui.theme.StatusWarning
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun BabyOrb(
    state: AssistantState,
    amplitude: Float,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 216.dp
) {
    val transition = rememberInfiniteTransition(label = "baby_orb")
    val spinAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AssistantState.THINKING -> 2600
                    AssistantState.VERIFYING -> 3200
                    AssistantState.LISTENING -> 4500
                    AssistantState.SPEAKING -> 3800
                    else -> 11000
                },
                easing = LinearEasing
            )
        ),
        label = "orb_spin"
    )
    val breath by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (state) {
                    AssistantState.LISTENING, AssistantState.SPEAKING -> 680
                    AssistantState.THINKING -> 900
                    else -> 2200
                },
                easing = FastOutSlowInEasing
            ),
            repeatMode = RepeatMode.Reverse
        ),
        label = "orb_breath"
    )
    val wavePhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing)
        ),
        label = "orb_wave"
    )

    val smoothAmp by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 300f),
        label = "orb_amp"
    )

    val (coreColor, ringColor, auraColor) = when (state) {
        AssistantState.STANDBY -> Triple(ElectricBlue, NeonViolet, CyanGlow)
        AssistantState.LISTENING -> Triple(CyanGlow, ElectricBlue, NeonViolet)
        AssistantState.VERIFYING -> Triple(StatusWarning, ElectricBlue, NeonViolet)
        AssistantState.THINKING -> Triple(NeonViolet, CyanGlow, ElectricBlue)
        AssistantState.SPEAKING -> Triple(StatusVerified, CyanGlow, ElectricBlue)
        AssistantState.AWAITING_CONFIRM -> Triple(StatusWarning, NeonViolet, StatusWarning)
        AssistantState.ERROR -> Triple(StatusError, NeonViolet, StatusError)
    }

    val surfaceAccent = MaterialTheme.colorScheme.background

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "BABY voice orb, state: ${state.name}" }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = false, radius = size / 2),
                onClick = onClick
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val baseRadius = this.size.minDimension * 0.30f
            val dynamicScale = breath + smoothAmp * 0.16f

            // Outer ambient glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        auraColor.copy(alpha = 0.34f + smoothAmp * 0.22f),
                        ringColor.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = this.size.minDimension * 0.50f * breath
                ),
                center = center,
                radius = this.size.minDimension * 0.50f * breath
            )

            // Orbital rotating ring 1
            rotate(degrees = spinAngle, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            coreColor.copy(alpha = 0.85f),
                            ringColor.copy(alpha = 0.9f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 0f,
                    sweepAngle = 220f,
                    useCenter = false,
                    topLeft = Offset(
                        center.x - baseRadius * 1.48f,
                        center.y - baseRadius * 1.48f
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        baseRadius * 2.96f,
                        baseRadius * 2.96f
                    ),
                    style = Stroke(width = 3.5f)
                )
            }

            // Counter-rotating ring 2
            rotate(degrees = -spinAngle * 0.72f, pivot = center) {
                drawArc(
                    brush = Brush.sweepGradient(
                        colors = listOf(
                            Color.Transparent,
                            auraColor.copy(alpha = 0.75f),
                            ringColor.copy(alpha = 0.45f),
                            Color.Transparent
                        ),
                        center = center
                    ),
                    startAngle = 140f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = Offset(
                        center.x - baseRadius * 1.28f,
                        center.y - baseRadius * 1.28f
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        baseRadius * 2.56f,
                        baseRadius * 2.56f
                    ),
                    style = Stroke(width = 2.5f)
                )
            }

            // Reactive audio wave halo
            val wavePath = Path()
            val wavePoints = 64
            val waveAmp = when (state) {
                AssistantState.LISTENING, AssistantState.SPEAKING -> 6f + smoothAmp * 20f
                AssistantState.THINKING, AssistantState.VERIFYING -> 9f
                else -> 3f
            }
            for (i in 0..wavePoints) {
                val theta = (i.toFloat() / wavePoints) * (2f * PI.toFloat())
                val wobble = sin(theta * 5f + wavePhase) * cos(theta * 3f - wavePhase * 0.8f) * waveAmp
                val r = baseRadius * (1.08f + smoothAmp * 0.08f) + wobble
                val x = center.x + cos(theta) * r
                val y = center.y + sin(theta) * r
                if (i == 0) wavePath.moveTo(x, y) else wavePath.lineTo(x, y)
            }
            wavePath.close()
            drawPath(
                path = wavePath,
                brush = Brush.linearGradient(
                    colors = listOf(coreColor.copy(alpha = 0.7f), ringColor.copy(alpha = 0.6f))
                ),
                style = Stroke(width = 2.2f)
            )

            // Main luminous sphere
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.92f),
                        coreColor.copy(alpha = 0.90f),
                        ringColor.copy(alpha = 0.78f),
                        surfaceAccent.copy(alpha = 0.85f)
                    ),
                    center = Offset(center.x - baseRadius * 0.22f, center.y - baseRadius * 0.24f),
                    radius = baseRadius * 1.15f * dynamicScale
                ),
                center = center,
                radius = baseRadius * dynamicScale
            )

            // Inner specular highlight
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.65f),
                        Color.Transparent
                    ),
                    center = Offset(center.x - baseRadius * 0.28f, center.y - baseRadius * 0.30f),
                    radius = baseRadius * 0.45f * dynamicScale
                ),
                center = Offset(center.x - baseRadius * 0.28f, center.y - baseRadius * 0.30f),
                radius = baseRadius * 0.45f * dynamicScale
            )
        }
    }
}
