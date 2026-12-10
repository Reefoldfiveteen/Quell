package com.reefx.quell.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.reefx.quell.ui.theme.MonoFontFamily

@Composable
fun TelemetrySparklineChart(
    values: List<Float>,
    lineColor: Color,
    modifier: Modifier = Modifier,
    maxValue: Float = 100f,
    gridColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
) {
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(76.dp)
    ) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Subtle horizontal oscilloscope gridlines
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        for (i in 1..2) {
            val y = h * (i / 3f)
            drawLine(
                color = gridColor,
                start = Offset(0f, y),
                end = Offset(w, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash
            )
        }

        val data = if (values.size >= 2) values else listOf(0f, values.firstOrNull() ?: 0f)
        val safeMax = maxValue.coerceAtLeast(1f)
        val stepX = w / (data.size - 1).coerceAtLeast(1)

        val strokePath = Path()
        val fillPath = Path()

        data.forEachIndexed { idx, raw ->
            val clamped = (raw / safeMax).coerceIn(0f, 1f)
            val x = idx * stepX
            val y = h - (clamped * (h - 8.dp.toPx())) - 4.dp.toPx()
            if (idx == 0) {
                strokePath.moveTo(x, y)
                fillPath.moveTo(x, h)
                fillPath.lineTo(x, y)
            } else {
                strokePath.lineTo(x, y)
                fillPath.lineTo(x, y)
            }
        }
        fillPath.lineTo(w, h)
        fillPath.close()

        drawPath(
            path = fillPath,
            brush = Brush.verticalGradient(
                colors = listOf(lineColor.copy(alpha = 0.32f), lineColor.copy(alpha = 0.02f))
            )
        )
        drawPath(
            path = strokePath,
            color = lineColor,
            style = Stroke(
                width = 2.2.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round
            )
        )

        // Glowing tip dot for the latest sample
        val lastVal = (data.last() / safeMax).coerceIn(0f, 1f)
        val lastY = h - (lastVal * (h - 8.dp.toPx())) - 4.dp.toPx()
        drawCircle(
            color = lineColor.copy(alpha = 0.25f),
            radius = 6.dp.toPx(),
            center = Offset(w - 2.dp.toPx(), lastY)
        )
        drawCircle(
            color = lineColor,
            radius = 3.dp.toPx(),
            center = Offset(w - 2.dp.toPx(), lastY)
        )
    }
}

@Composable
fun RadialMetricGauge(
    progress: Float,
    accentColor: Color,
    centerValue: String,
    centerLabel: String,
    modifier: Modifier = Modifier,
    gaugeSize: Dp = 92.dp
) {
    val trackColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    Box(
        modifier = modifier.size(gaugeSize),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 7.dp.toPx()
            val inset = strokePx / 2f
            val arcSize = Size(size.width - strokePx, size.height - strokePx)
            drawArc(
                color = trackColor,
                startAngle = 135f,
                sweepAngle = 270f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
            drawArc(
                color = accentColor,
                startAngle = 135f,
                sweepAngle = 270f * progress.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = centerValue,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
