package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import com.example.ui.theme.ElectricViolet
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.ThinkingGold
import kotlin.math.sin

@Composable
fun AudioWaveformVisualizer(
    rmsLevel: Float,
    isThinking: Boolean = false,
    modifier: Modifier = Modifier.fillMaxWidth().height(64.dp)
) {
    val transition = rememberInfiniteTransition(label = "waveformTransition")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 6.28f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )

    Canvas(modifier = modifier) {
        val barCount = 32
        val barWidth = (size.width / (barCount * 1.5f)).coerceAtLeast(4f)
        val space = barWidth * 0.5f
        val centerY = size.height / 2f
        val maxHeight = size.height * 0.85f

        val gradient = if (isThinking) {
            Brush.verticalGradient(
                colors = listOf(ThinkingGold, ElectricViolet),
                startY = 0f,
                endY = size.height
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(NeonCyan, ElectricViolet),
                startY = 0f,
                endY = size.height
            )
        }

        for (i in 0 until barCount) {
            val normalizedX = i.toFloat() / barCount
            val waveFactor = sin(normalizedX * 12f + phase) * 0.5f + 0.5f

            val amplitude = if (isThinking) {
                (0.3f + waveFactor * 0.5f) * maxHeight
            } else {
                val base = (rmsLevel * maxHeight).coerceAtLeast(6f)
                (base * (0.4f + waveFactor * 0.6f)).coerceIn(8f, maxHeight)
            }

            val x = i * (barWidth + space) + (size.width - (barCount * (barWidth + space))) / 2f
            val top = centerY - (amplitude / 2f)

            drawRoundRect(
                brush = gradient,
                topLeft = Offset(x, top),
                size = Size(barWidth, amplitude),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
        }
    }
}
