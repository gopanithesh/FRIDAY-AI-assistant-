package com.personal.assistant.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import com.personal.assistant.ui.theme.*

enum class OrbState {
    IDLE, LISTENING, THINKING, SPEAKING, EXECUTING
}

@Composable
fun HudOrb(
    modifier: Modifier = Modifier,
    size: Dp = 200.dp,
    state: OrbState = OrbState.IDLE
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orbTransition")
    
    val rotationDuration = when (state) {
        OrbState.EXECUTING -> 1500
        OrbState.LISTENING -> 2000
        else -> 4000
    }
    
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(rotationDuration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "rotation"
    )

    val pulseDuration = if (state == OrbState.SPEAKING || state == OrbState.THINKING) 800 else 2000
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.8f,
        targetValue = 1.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(pulseDuration, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val baseAlpha = if (state == OrbState.LISTENING || state == OrbState.EXECUTING) 1.0f else 0.7f
    val outerColor = if (state == OrbState.EXECUTING) StatusAmber else CyanPrimary

    Canvas(modifier = modifier.size(size)) {
        val center = Offset(this.size.width / 2, this.size.height / 2)
        val radius = this.size.width / 2
        
        // a. Outer glow
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(CyanGlow.copy(alpha = 0.5f * baseAlpha * pulse), Color.Transparent),
                center = center,
                radius = radius * 1.5f
            ),
            radius = radius * 1.5f,
            center = center
        )

        // b. Concentric rings
        val rings = listOf(0.9f, 0.75f, 0.55f, 0.35f)
        rings.forEachIndexed { index, factor ->
            val r = radius * factor * if (state == OrbState.THINKING || state == OrbState.SPEAKING) pulse else 1f
            val alpha = (1f - index * 0.2f) * baseAlpha
            drawCircle(
                color = outerColor.copy(alpha = alpha * 0.5f),
                radius = r,
                center = center,
                style = Stroke(width = if (index == 0) 3.dp.toPx() else 1.dp.toPx())
            )
        }

        // c. Rotating scan sweep
        rotate(rotation, center) {
            drawLine(
                brush = Brush.linearGradient(
                    colors = listOf(CyanBright.copy(alpha = 0.8f * baseAlpha), Color.Transparent),
                    start = center,
                    end = Offset(center.x, center.y - radius)
                ),
                start = center,
                end = Offset(center.x, center.y - radius),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round
            )
        }

        // d. Arc segments
        rotate(-rotation * 0.5f, center) {
            drawArc(
                color = CyanPrimary.copy(alpha = 0.6f * baseAlpha),
                startAngle = 45f,
                sweepAngle = 90f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.75f, center.y - radius * 0.75f),
                size = Size(radius * 1.5f, radius * 1.5f),
                style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
            )
        }
        
        rotate(rotation * 1.2f, center) {
            drawArc(
                color = CyanBright.copy(alpha = 0.8f * baseAlpha),
                startAngle = 180f,
                sweepAngle = 60f,
                useCenter = false,
                topLeft = Offset(center.x - radius * 0.55f, center.y - radius * 0.55f),
                size = Size(radius * 1.1f, radius * 1.1f),
                style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round)
            )
        }

        // e. Ring tick marks
        val numTicks = 24
        val tickRadius = radius * 0.9f
        val tickLength = 8.dp.toPx()
        for (i in 0 until numTicks) {
            val angle = i * (360f / numTicks) * (PI / 180f).toFloat()
            val start = Offset(
                x = center.x + cos(angle) * (tickRadius - tickLength / 2),
                y = center.y + sin(angle) * (tickRadius - tickLength / 2)
            )
            val end = Offset(
                x = center.x + cos(angle) * (tickRadius + tickLength / 2),
                y = center.y + sin(angle) * (tickRadius + tickLength / 2)
            )
            drawLine(
                color = outerColor.copy(alpha = 0.5f * baseAlpha),
                start = start,
                end = end,
                strokeWidth = 1.dp.toPx()
            )
        }

        // f. Center point
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(CyanBright, CyanPrimary, Color.Transparent),
                center = center,
                radius = radius * 0.15f * pulse
            ),
            radius = radius * 0.15f * pulse,
            center = center
        )

        // g. Inner ring particles
        val numParticles = 8
        val particleRadius = radius * 0.55f * if (state == OrbState.THINKING || state == OrbState.SPEAKING) pulse else 1f
        rotate(rotation * 0.8f, center) {
            for (i in 0 until numParticles) {
                val angle = i * (360f / numParticles) * (PI / 180f).toFloat()
                val particleCenter = Offset(
                    x = center.x + cos(angle) * particleRadius,
                    y = center.y + sin(angle) * particleRadius
                )
                drawCircle(
                    color = CyanBright,
                    radius = 3.dp.toPx(),
                    center = particleCenter
                )
            }
        }
    }
}
