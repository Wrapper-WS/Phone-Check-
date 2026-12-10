package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.GaugeTeal
import com.example.ui.theme.TrackNavy

/**
 * Half-circle gauge matching the 300x175 coordinate frame:
 * arc from (30, 150) to (270, 150), radius 120, stroke 18, round caps.
 * Uses an angle-aligned sweep gradient so partial arcs preserve the exact
 * scale color at the tip without squashing the gradient.
 */
@Composable
fun HalfCircleGauge(
    progress: Float,
    modifier: Modifier = Modifier,
    centerContent: @Composable BoxScope.() -> Unit,
) {
    val clampedProgress = progress.coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .widthIn(max = 300.dp)
            .aspectRatio(300f / 175f),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val unit = minOf(size.width / 300f, size.height / 175f)
            val centerX = 150f * unit
            val centerY = 150f * unit
            val radius = 120f * unit
            val strokePx = 18f * unit

            val topLeft = Offset(centerX - radius, centerY - radius)
            val arcSize = Size(radius * 2f, radius * 2f)

            // Dark track arc
            drawArc(
                color = TrackNavy,
                startAngle = 180f,
                sweepAngle = 180f,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )

            if (clampedProgress > 0.002f) {
                val gradientBrush = Brush.sweepGradient(
                    colorStops = arrayOf(
                        0.00f to GaugeTeal,
                        0.25f to GaugeTeal,
                        0.45f to GaugeRed,
                        0.50f to GaugeRed,
                        0.75f to GaugeAmber,
                        1.00f to GaugeTeal,
                    ),
                    center = Offset(centerX, centerY),
                )

                drawArc(
                    brush = gradientBrush,
                    startAngle = 180f,
                    sweepAngle = 180f * clampedProgress,
                    useCenter = false,
                    topLeft = topLeft,
                    size = arcSize,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 52.dp, bottom = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            centerContent()
        }
    }
}
