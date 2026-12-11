package com.example.ui.screens

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunState
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.PassGreen
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private data class DiagonalSegment(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
)

private class TouchGridTracker(
    val cols: Int,
    val rows: Int,
    val widthPx: Float,
    val heightPx: Float,
    val segments: List<DiagonalSegment>,
) {
    val totalBoxes: Int = cols * rows
    val totalSegments: Int = segments.size
    val totalTargets: Int = totalBoxes + totalSegments

    val touchedBoxes = BooleanArray(totalBoxes)
    val touchedSegments = BooleanArray(totalSegments)

    var boxesDone: Int = 0
        private set
    var segmentsDone: Int = 0
        private set

    val doneCount: Int
        get() = boxesDone + segmentsDone

    val allComplete: Boolean
        get() = boxesDone == totalBoxes && segmentsDone == totalSegments

    private val cellW: Float = widthPx / cols.toFloat()
    private val cellH: Float = heightPx / rows.toFloat()

    fun markPoint(x: Float, y: Float, segmentHitRadiusPx: Float): Boolean {
        var changed = false
        val clampedX = x.coerceIn(0f, max(0f, widthPx - 0.5f))
        val clampedY = y.coerceIn(0f, max(0f, heightPx - 0.5f))

        val col = (clampedX / cellW).toInt().coerceIn(0, cols - 1)
        val row = (clampedY / cellH).toInt().coerceIn(0, rows - 1)
        val boxIdx = row * cols + col
        if (!touchedBoxes[boxIdx]) {
            touchedBoxes[boxIdx] = true
            boxesDone += 1
            changed = true
        }

        val radiusSq = segmentHitRadiusPx * segmentHitRadiusPx
        for (i in segments.indices) {
            if (!touchedSegments[i]) {
                val seg = segments[i]
                if (distanceSquaredToSegment(clampedX, clampedY, seg.x1, seg.y1, seg.x2, seg.y2) <= radiusSq) {
                    touchedSegments[i] = true
                    segmentsDone += 1
                    changed = true
                }
            }
        }
        return changed
    }

    fun markStroke(
        x0: Float,
        y0: Float,
        x1: Float,
        y1: Float,
        segmentHitRadiusPx: Float,
    ): Boolean {
        val dx = x1 - x0
        val dy = y1 - y0
        val dist = kotlin.math.hypot(dx, dy)
        val step = (minOf(cellW, cellH) * 0.25f).coerceAtLeast(6f)
        val steps = max(1, ceil((dist / step).toDouble()).toInt())

        var changed = false
        for (s in 0..steps) {
            val t = s.toFloat() / steps.toFloat()
            if (markPoint(x0 + dx * t, y0 + dy * t, segmentHitRadiusPx)) {
                changed = true
            }
        }
        return changed
    }
}

@Composable
fun ScreenTouchTestScreen(
    onResult: (PartCheckStatus) -> Unit,
) {
    ManualTestRunner(
        testId = ManualTestId.SCREEN,
        immersiveWhenRunning = true,
        immersiveOverlayOnTimeout = true,
        onFinished = { action ->
            val status = when (action) {
                ManualTestFinishAction.PASSED -> PartCheckStatus.PASSED
                ManualTestFinishAction.FAILED,
                ManualTestFinishAction.CONTINUE_ANYWAY -> PartCheckStatus.FAILED
                ManualTestFinishAction.SKIP -> PartCheckStatus.NOT_CHECKED
            }
            onResult(status)
        },
    ) { runState ->
        ScreenTouchTestBoard(runState = runState)
    }
}

@Composable
private fun ScreenTouchTestBoard(
    runState: ManualTestRunState,
) {
    val density = LocalDensity.current
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var revision by remember(runState.attemptId) { mutableIntStateOf(0) }

    val segmentHitRadiusPx = with(density) { 22.dp.toPx() }
    val boxInsetPx = with(density) { 2.5.dp.toPx() }
    val boxCornerPx = with(density) { 7.dp.toPx() }
    val outlineStrokePx = with(density) { 1.3.dp.toPx() }
    val redStrokePx = with(density) { 2.4.dp.toPx() }
    val segmentStrokePx = with(density) { 7.dp.toPx() }

    val tracker = remember(runState.attemptId, canvasSize) {
        if (canvasSize.width <= 0 || canvasSize.height <= 0) {
            null
        } else {
            val w = canvasSize.width.toFloat()
            val h = canvasSize.height.toFloat()
            val widthDp = w / density.density
            val cols = ((widthDp / 60f).roundToInt()).coerceIn(6, 10)
            val approxCellPx = w / cols.toFloat()
            val rows = (h / approxCellPx).roundToInt().coerceIn(10, 18)

            val segmentsPerDiagonal = 24
            val segments = buildList(segmentsPerDiagonal * 2) {
                for (i in 0 until segmentsPerDiagonal) {
                    val t0 = i.toFloat() / segmentsPerDiagonal.toFloat()
                    val t1 = (i + 1).toFloat() / segmentsPerDiagonal.toFloat()
                    // Top-left to bottom-right
                    add(DiagonalSegment(w * t0, h * t0, w * t1, h * t1))
                    // Top-right to bottom-left
                    add(DiagonalSegment(w * (1f - t0), h * t0, w * (1f - t1), h * t1))
                }
            }
            TouchGridTracker(
                cols = cols,
                rows = rows,
                widthPx = w,
                heightPx = h,
                segments = segments,
            )
        }
    }

    LaunchedEffect(revision, tracker, runState.phase) {
        if (runState.phase == ManualTestPhase.RUNNING && tracker != null && tracker.allComplete) {
            runState.onPass()
        }
    }

    val isTimedOut = runState.phase == ManualTestPhase.TIMED_OUT
    val gestureExclusionModifier = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        Modifier.systemGestureExclusion()
    } else {
        Modifier
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.White)
            .then(gestureExclusionModifier)
            .onSizeChanged { canvasSize = it }
            .pointerInput(runState.attemptId, tracker, runState.phase) {
                if (runState.phase != ManualTestPhase.RUNNING || tracker == null) return@pointerInput
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent()
                        var changed = false
                        for (change in event.changes) {
                            if (change.pressed) {
                                val prev = change.previousPosition
                                val curr = change.position
                                if (change.previousPressed) {
                                    if (tracker.markStroke(prev.x, prev.y, curr.x, curr.y, segmentHitRadiusPx)) {
                                        changed = true
                                    }
                                } else {
                                    if (tracker.markPoint(curr.x, curr.y, segmentHitRadiusPx)) {
                                        changed = true
                                    }
                                }
                                change.consume()
                            } else if (change.previousPressed) {
                                if (tracker.markStroke(
                                        change.previousPosition.x,
                                        change.previousPosition.y,
                                        change.position.x,
                                        change.position.y,
                                        segmentHitRadiusPx,
                                    )
                                ) {
                                    changed = true
                                }
                            }
                        }
                        if (changed) {
                            revision += 1
                            if (tracker.allComplete) {
                                runState.onPass()
                            }
                        }
                    }
                }
            }
            .testTag("screen_touch_canvas"),
    ) {
        if (tracker != null) {
            // Read revision so Canvas redraws as touches occur
            val currentRevision = revision
            Canvas(modifier = Modifier.fillMaxSize()) {
                @Suppress("UNUSED_EXPRESSION")
                currentRevision

                val cellW = size.width / tracker.cols.toFloat()
                val cellH = size.height / tracker.rows.toFloat()
                val darkOutline = Color(0xFF1E293B)
                val untouchedBg = Color(0xFFF8FAFC)
                val greenOutline = Color(0xFF15803D)
                val deadRed = Color(0xFFDC2626)
                val deadRedFill = Color(0x1EDC2626)

                for (r in 0 until tracker.rows) {
                    for (c in 0 until tracker.cols) {
                        val idx = r * tracker.cols + c
                        val touched = tracker.touchedBoxes[idx]
                        val left = c * cellW + boxInsetPx
                        val top = r * cellH + boxInsetPx
                        val boxW = (cellW - boxInsetPx * 2f).coerceAtLeast(4f)
                        val boxH = (cellH - boxInsetPx * 2f).coerceAtLeast(4f)
                        val topLeft = Offset(left, top)
                        val rectSize = Size(boxW, boxH)
                        val corner = CornerRadius(boxCornerPx, boxCornerPx)

                        when {
                            touched -> {
                                drawRoundRect(
                                    color = PassGreen,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                )
                                drawRoundRect(
                                    color = greenOutline,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = outlineStrokePx),
                                )
                            }

                            isTimedOut -> {
                                drawRoundRect(
                                    color = deadRedFill,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                )
                                drawRoundRect(
                                    color = deadRed,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = redStrokePx),
                                )
                            }

                            else -> {
                                drawRoundRect(
                                    color = untouchedBg,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                )
                                drawRoundRect(
                                    color = darkOutline,
                                    topLeft = topLeft,
                                    size = rectSize,
                                    cornerRadius = corner,
                                    style = Stroke(width = outlineStrokePx),
                                )
                            }
                        }
                    }
                }

                // Two X diagonal lines made of small segments
                val segColorUntouched = Color(0xFF334155)
                for (i in tracker.segments.indices) {
                    val seg = tracker.segments[i]
                    val touched = tracker.touchedSegments[i]
                    val color = when {
                        touched -> PassGreen
                        isTimedOut -> deadRed
                        else -> segColorUntouched
                    }
                    // Subtle white halo under each segment so X stands out cleanly over boxes
                    drawLine(
                        color = Color.White.copy(alpha = 0.85f),
                        start = Offset(seg.x1, seg.y1),
                        end = Offset(seg.x2, seg.y2),
                        strokeWidth = segmentStrokePx + 3f,
                        cap = StrokeCap.Round,
                    )
                    drawLine(
                        color = color,
                        start = Offset(seg.x1, seg.y1),
                        end = Offset(seg.x2, seg.y2),
                        strokeWidth = segmentStrokePx,
                        cap = StrokeCap.Round,
                    )
                }
            }
        }

        // Top thin countdown bar + centered prompt & count (passes touches straight through)
        if (!isTimedOut) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                val barColor = when {
                    runState.secondsLeft <= 5 -> Color(0xFFDC2626)
                    runState.secondsLeft <= 10 -> Color(0xFFD97706)
                    else -> PassGreen
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .background(Color(0xFFE2E8F0)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(fraction = runState.progressFraction.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .background(barColor),
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(percent = 50))
                        .background(Color.White.copy(alpha = 0.90f))
                        .border(1.dp, Color(0xFFCBD5E1), RoundedCornerShape(percent = 50))
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                ) {
                    Text(
                        text = stringResource(R.string.screen_test_top_prompt),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                            color = Color(0xFF0F172A),
                        ),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(
                            R.string.screen_test_count_label,
                            tracker?.doneCount ?: 0,
                            tracker?.totalTargets ?: 0,
                        ),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF15803D),
                        ),
                        modifier = Modifier.testTag("screen_test_progress_count"),
                    )
                }
            }
        }
    }
}

private fun distanceSquaredToSegment(
    px: Float,
    py: Float,
    ax: Float,
    ay: Float,
    bx: Float,
    by: Float,
): Float {
    val vx = bx - ax
    val vy = by - ay
    val wx = px - ax
    val wy = py - ay
    val c1 = vx * wx + vy * wy
    if (c1 <= 0f) {
        return wx * wx + wy * wy
    }
    val c2 = vx * vx + vy * vy
    if (c2 <= c1) {
        val dx = px - bx
        val dy = py - by
        return dx * dx + dy * dy
    }
    val t = c1 / c2
    val projX = ax + t * vx
    val projY = ay + t * vy
    val dx = px - projX
    val dy = py - projY
    return dx * dx + dy * dy
}
