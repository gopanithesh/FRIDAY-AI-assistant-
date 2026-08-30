package com.personal.assistant.ui.theme

import android.graphics.BlurMaskFilter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

fun Modifier.hudGlow(color: Color = CyanGlow, radius: Dp = 8.dp) = this.drawBehind {
    drawIntoCanvas { canvas ->
        val paint = Paint().apply {
            this.color = color
            asFrameworkPaint().maskFilter = BlurMaskFilter(
                if (radius.toPx() > 0) radius.toPx() else 1f,
                BlurMaskFilter.Blur.NORMAL
            )
        }
        canvas.drawRoundRect(
            left = 0f,
            top = 0f,
            right = size.width,
            bottom = size.height,
            radiusX = 4.dp.toPx(),
            radiusY = 4.dp.toPx(),
            paint = paint
        )
    }
}

fun Modifier.scanLineOverlay() = this.drawWithContent {
    drawContent()
    val lineSpacing = 4.dp.toPx()
    val numLines = (size.height / lineSpacing).toInt()
    for (i in 0..numLines) {
        val y = i * lineSpacing
        drawLine(
            color = Color.White.copy(alpha = 0.03f),
            start = Offset(0f, y),
            end = Offset(size.width, y),
            strokeWidth = 1f
        )
    }
}

@Composable
fun HudBorderOverlay(
    modifier: Modifier = Modifier,
    cornerLength: Dp = 16.dp,
    borderWidth: Dp = 1.dp,
    color: Color = CyanDim
) {
    Box(
        modifier = modifier.drawBehind {
            val length = cornerLength.toPx()
            val width = borderWidth.toPx()
            
            // Top Left
            drawLine(color, Offset(0f, 0f), Offset(length, 0f), width, StrokeCap.Square)
            drawLine(color, Offset(0f, 0f), Offset(0f, length), width, StrokeCap.Square)
            
            // Top Right
            drawLine(color, Offset(size.width, 0f), Offset(size.width - length, 0f), width, StrokeCap.Square)
            drawLine(color, Offset(size.width, 0f), Offset(size.width, length), width, StrokeCap.Square)
            
            // Bottom Left
            drawLine(color, Offset(0f, size.height), Offset(length, size.height), width, StrokeCap.Square)
            drawLine(color, Offset(0f, size.height), Offset(0f, size.height - length), width, StrokeCap.Square)
            
            // Bottom Right
            drawLine(color, Offset(size.width, size.height), Offset(size.width - length, size.height), width, StrokeCap.Square)
            drawLine(color, Offset(size.width, size.height), Offset(size.width, size.height - length), width, StrokeCap.Square)
        }
    )
}

@Composable
fun HudCard(
    modifier: Modifier = Modifier,
    cornerLength: Dp = 16.dp,
    borderWidth: Dp = 1.dp,
    glowRadius: Dp = 4.dp,
    borderColor: Color = CyanDim,
    fillColor: Color = HudCardFill,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .hudGlow(color = borderColor.copy(alpha = 0.3f), radius = glowRadius)
            .background(color = fillColor, shape = RoundedCornerShape(4.dp))
            .drawBehind {
                val length = cornerLength.toPx()
                val width = borderWidth.toPx()
                
                // Top Left
                drawLine(borderColor, Offset(0f, 0f), Offset(length, 0f), width, StrokeCap.Square)
                drawLine(borderColor, Offset(0f, 0f), Offset(0f, length), width, StrokeCap.Square)
                
                // Top Right
                drawLine(borderColor, Offset(size.width, 0f), Offset(size.width - length, 0f), width, StrokeCap.Square)
                drawLine(borderColor, Offset(size.width, 0f), Offset(size.width, length), width, StrokeCap.Square)
                
                // Bottom Left
                drawLine(borderColor, Offset(0f, size.height), Offset(length, size.height), width, StrokeCap.Square)
                drawLine(borderColor, Offset(0f, size.height), Offset(0f, size.height - length), width, StrokeCap.Square)
                
                // Bottom Right
                drawLine(borderColor, Offset(size.width, size.height), Offset(size.width - length, size.height), width, StrokeCap.Square)
                drawLine(borderColor, Offset(size.width, size.height), Offset(size.width, size.height - length), width, StrokeCap.Square)
            }
            .padding(16.dp)
    ) {
        content()
    }
}
