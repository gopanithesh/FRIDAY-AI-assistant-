package com.personal.assistant.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.personal.assistant.ui.theme.*

@Composable
fun AudioWaveformVisualizer(
    rmsLevel: Float,
    isListening: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "waveform_pulse")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp)
    ) {
        val barCount = 24
        val totalWidth = size.width
        val barWidth = (totalWidth / (barCount * 1.8f)).coerceAtLeast(3f)
        val spacing = (totalWidth - (barWidth * barCount)) / (barCount - 1)
        val midY = size.height / 2f

        for (i in 0 until barCount) {
            val normalizedIndex = i.toFloat() / barCount
            val wave = if (isListening) {
                // Combine RMS amplitude with sine wave animation
                val sine = Math.sin((normalizedIndex * Math.PI * 2) + (phase * Math.PI * 2)).toFloat()
                val heightMultiplier = (rmsLevel * 0.7f + 0.3f) * (0.5f + 0.5f * Math.abs(sine))
                (size.height * heightMultiplier).coerceIn(4f, size.height)
            } else {
                4f
            }

            val x = i * (barWidth + spacing)
            val top = midY - (wave / 2f)

            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(CyanPrimary, CyanBright)
                ),
                topLeft = Offset(x, top),
                size = Size(barWidth, wave),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f)
            )
        }
    }
}
