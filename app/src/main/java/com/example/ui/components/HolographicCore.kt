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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.core.CoreVisualState
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.ArcCyanBright
import com.example.ui.theme.ArcCyanGlow
import com.example.ui.theme.EmergencyCrimson
import com.example.ui.theme.SignalAmber
import com.example.ui.theme.SignalEmerald
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun HolographicCore(
    state: CoreVisualState,
    amplitude: Float,
    modifier: Modifier = Modifier,
    coreSize: Dp = 248.dp,
    onClick: (() -> Unit)? = null
) {
    val infinite = rememberInfiniteTransition(label = "jarvis_core_motion")
    val outerAngle by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == CoreVisualState.THINKING) 2800 else 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "outer_angle"
    )
    val innerAngle by infinite.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (state == CoreVisualState.THINKING) 1900 else 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "inner_angle"
    )
    val breathe by infinite.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathe"
    )
    val animatedAmplitude by animateFloatAsState(
        targetValue = amplitude.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 420f),
        label = "voice_amp"
    )

    val primaryColor = when (state) {
        CoreVisualState.STOPPED, CoreVisualState.ERROR -> EmergencyCrimson
        CoreVisualState.THINKING -> SignalAmber
        CoreVisualState.LISTENING, CoreVisualState.SPEAKING -> SignalEmerald
        CoreVisualState.WAKE_STANDBY -> ArcCyanBright
        CoreVisualState.IDLE -> ArcCyan
    }
    val secondaryColor = when (state) {
        CoreVisualState.STOPPED, CoreVisualState.ERROR -> EmergencyCrimson.copy(alpha = 0.55f)
        CoreVisualState.THINKING -> ArcCyanBright
        CoreVisualState.LISTENING, CoreVisualState.SPEAKING -> ArcCyan
        CoreVisualState.WAKE_STANDBY -> ArcCyanGlow
        CoreVisualState.IDLE -> ArcCyanGlow
    }

    val clickableMod = if (onClick != null) {
        Modifier
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = primaryColor),
                onClick = onClick
            )
    } else {
        Modifier
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(coreSize)
                .testTag("jarvis_holographic_core")
                .semantics { contentDescription = "Jarvis core status: ${state.statusLabel}. Tap to speak." }
                .then(clickableMod),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width / 2f, size.height / 2f)
                val maxR = size.minDimension / 2f
                val pulse = if (state == CoreVisualState.STOPPED) 0.96f else breathe + animatedAmplitude * 0.14f

                // Outer ambient radial halo
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = 0.30f),
                            secondaryColor.copy(alpha = 0.10f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = maxR * 0.98f * pulse.coerceAtMost(1.02f)
                    ),
                    radius = maxR * 0.98f,
                    center = center
                )

                // Voice-reactive radial ticks
                val tickCount = 48
                val baseTickR = maxR * 0.80f
                for (i in 0 until tickCount) {
                    val angleRad = Math.toRadians((i * (360f / tickCount) + outerAngle * 0.15f).toDouble())
                    val wave = if (state == CoreVisualState.LISTENING || state == CoreVisualState.SPEAKING) {
                        val mod = ((i % 6) / 6f)
                        (animatedAmplitude * 18f + 5f) * (0.5f + mod)
                    } else if (state == CoreVisualState.THINKING) {
                        if (i % 2 == 0) 11f else 5f
                    } else {
                        if (i % 4 == 0) 10f else 4f
                    }
                    val start = Offset(
                        center.x + (baseTickR * cos(angleRad)).toFloat(),
                        center.y + (baseTickR * sin(angleRad)).toFloat()
                    )
                    val end = Offset(
                        center.x + ((baseTickR + wave) * cos(angleRad)).toFloat(),
                        center.y + ((baseTickR + wave) * sin(angleRad)).toFloat()
                    )
                    drawLine(
                        color = primaryColor.copy(alpha = if (i % 4 == 0) 0.85f else 0.40f),
                        start = start,
                        end = end,
                        strokeWidth = if (i % 4 == 0) 3.5f else 2f,
                        cap = StrokeCap.Round
                    )
                }

                // Rotating outer segmented arc ring
                rotate(degrees = outerAngle, pivot = center) {
                    val arcR = maxR * 0.72f
                    val topLeft = Offset(center.x - arcR, center.y - arcR)
                    val arcSize = Size(arcR * 2f, arcR * 2f)
                    for (seg in 0 until 4) {
                        drawArc(
                            color = primaryColor.copy(alpha = 0.85f),
                            startAngle = seg * 90f + 10f,
                            sweepAngle = 56f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = arcSize,
                            style = Stroke(width = 7f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Counter-rotating inner telemetry ring
                rotate(degrees = innerAngle, pivot = center) {
                    val ringR = maxR * 0.56f
                    val topLeft = Offset(center.x - ringR, center.y - ringR)
                    val ringSize = Size(ringR * 2f, ringR * 2f)
                    for (seg in 0 until 6) {
                        drawArc(
                            color = secondaryColor.copy(alpha = 0.75f),
                            startAngle = seg * 60f + 8f,
                            sweepAngle = 36f,
                            useCenter = false,
                            topLeft = topLeft,
                            size = ringSize,
                            style = Stroke(width = 4.5f, cap = StrokeCap.Round)
                        )
                    }
                }

                // Thin guide circle
                drawCircle(
                    color = primaryColor.copy(alpha = 0.35f),
                    radius = maxR * 0.45f,
                    center = center,
                    style = Stroke(width = 2f)
                )

                // Luminous inner reactor sphere
                val coreR = maxR * 0.32f * (0.94f + animatedAmplitude * 0.16f) * if (state == CoreVisualState.STOPPED) 0.88f else breathe * 0.96f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.95f),
                            primaryColor.copy(alpha = 0.88f),
                            secondaryColor.copy(alpha = 0.42f),
                            Color.Transparent
                        ),
                        center = center,
                        radius = coreR * 1.45f
                    ),
                    radius = coreR * 1.45f,
                    center = center
                )

                drawCircle(
                    color = Color.White.copy(alpha = 0.78f),
                    radius = coreR * 0.50f,
                    center = center
                )
            }
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = state.statusLabel,
            style = MaterialTheme.typography.labelMedium,
            color = primaryColor
        )
    }
}
