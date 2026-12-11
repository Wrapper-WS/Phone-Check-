package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CheckStage
import com.example.model.StageStatus
import com.example.ui.components.HalfCircleGauge
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.navigation.CheckingPhase
import com.example.ui.navigation.PhoneCheckUiState
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TealOnPrimary
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

import androidx.compose.animation.core.LinearEasing
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.GaugeTeal
import com.example.ui.theme.TrackNavy

@Composable
fun CheckingScreen(
    uiState: PhoneCheckUiState,
    modifier: Modifier = Modifier,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "checking_gauge_sweep")
    val sweepingProgress by infiniteTransition.animateFloat(
        initialValue = 0.04f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "gauge_sweep_progress",
    )
    val orbitalRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "orbital_rotation",
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.85f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "glow_pulse",
    )

    val isHoldingComplete = uiState.checkingPhase is CheckingPhase.HoldingComplete ||
        uiState.checkingPhase is CheckingPhase.Finished

    val settledProgress by animateFloatAsState(
        targetValue = if (isHoldingComplete) 1.0f else sweepingProgress,
        animationSpec = tween(durationMillis = 250),
        label = "settled_gauge_progress",
    )

    val displayedProgress = if (isHoldingComplete) settledProgress else sweepingProgress
    val isHeavySpeedStage = !isHoldingComplete &&
        (uiState.stages[CheckStage.SPEED] == StageStatus.IN_PROGRESS)

    PhoneCheckScaffold(modifier = modifier) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val horizontalPad = if (maxWidth < 340.dp) 16.dp else 24.dp
            val minContentHeight = (maxHeight - 32.dp).coerceAtLeast(0.dp)

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .heightIn(min = minContentHeight),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.checking_top_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.checking_top_status),
                                style = MaterialTheme.typography.bodyMedium,
                                color = TextMuted,
                            )
                        }

                        Spacer(modifier = Modifier.height(32.dp))

                        Box(
                            contentAlignment = Alignment.Center,
                        ) {
                            if (isHeavySpeedStage || !isHoldingComplete) {
                                Canvas(
                                    modifier = Modifier.size(216.dp),
                                ) {
                                    val center = Offset(size.width / 2f, size.height * 0.62f)
                                    val maxR = size.minDimension * 0.44f

                                    drawCircle(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                GaugeTeal.copy(alpha = 0.16f * glowPulse),
                                                GaugeAmber.copy(alpha = 0.05f * glowPulse),
                                                Color.Transparent,
                                            ),
                                            center = center,
                                            radius = maxR * 1.15f,
                                        ),
                                        radius = maxR * 1.15f,
                                        center = center,
                                    )

                                    rotate(degrees = orbitalRotation, pivot = center) {
                                        drawArc(
                                            brush = Brush.sweepGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    GaugeTeal.copy(alpha = 0.55f),
                                                    GaugeAmber.copy(alpha = 0.35f),
                                                    Color.Transparent,
                                                ),
                                                center = center,
                                            ),
                                            startAngle = 0f,
                                            sweepAngle = 220f,
                                            useCenter = false,
                                            topLeft = Offset(center.x - maxR * 0.62f, center.y - maxR * 0.62f),
                                            size = androidx.compose.ui.geometry.Size(maxR * 1.24f, maxR * 1.24f),
                                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round),
                                        )
                                    }

                                    rotate(degrees = -orbitalRotation * 1.35f, pivot = center) {
                                        drawArc(
                                            color = TrackNavy.copy(alpha = 0.85f),
                                            startAngle = 20f,
                                            sweepAngle = 140f,
                                            useCenter = false,
                                            topLeft = Offset(center.x - maxR * 0.46f, center.y - maxR * 0.46f),
                                            size = androidx.compose.ui.geometry.Size(maxR * 0.92f, maxR * 0.92f),
                                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                                        )
                                        drawArc(
                                            color = GaugeRed.copy(alpha = 0.35f * glowPulse),
                                            startAngle = 200f,
                                            sweepAngle = 90f,
                                            useCenter = false,
                                            topLeft = Offset(center.x - maxR * 0.46f, center.y - maxR * 0.46f),
                                            size = androidx.compose.ui.geometry.Size(maxR * 0.92f, maxR * 0.92f),
                                            style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round),
                                        )
                                    }
                                }
                            }

                            HalfCircleGauge(
                                progress = displayedProgress,
                                modifier = Modifier.testTag("checking_gauge"),
                            ) {
                                Text(
                                    text = stringResource(R.string.checking_gauge_label),
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 24.sp,
                                    color = TextPrimary,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))

                        Text(
                            text = stringResource(R.string.checking_heading),
                            style = MaterialTheme.typography.headlineMedium,
                            color = TextPrimary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("checking_steps_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                            ) {
                                val rows = listOf(
                                    CheckStage.SPEED to stringResource(R.string.checking_step_speed),
                                    CheckStage.BATTERY to stringResource(R.string.checking_step_battery),
                                    CheckStage.SPACE to stringResource(R.string.checking_step_space),
                                    CheckStage.UPDATES to stringResource(R.string.checking_step_updates),
                                )

                                rows.forEachIndexed { index, (stage, label) ->
                                    val status = uiState.stages[stage] ?: StageStatus.WAITING
                                    CheckingStageRow(
                                        label = label,
                                        status = status,
                                    )
                                    if (index < rows.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 13.dp),
                                            thickness = 1.dp,
                                            color = BorderSlate.copy(alpha = 0.6f),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    Text(
                        text = stringResource(R.string.checking_bottom_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 8.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckingStageRow(
    label: String,
    status: StageStatus,
) {
    val textColor = when (status) {
        StageStatus.DONE, StageStatus.IN_PROGRESS -> TextPrimary
        StageStatus.WAITING -> TextMuted
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StageStatusIndicator(status = status)

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                fontWeight = if (status == StageStatus.IN_PROGRESS) FontWeight.SemiBold else FontWeight.Normal,
                color = textColor,
            ),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun StageStatusIndicator(status: StageStatus) {
    val pulseTransition = rememberInfiniteTransition(label = "ring_pulse")
    val ringAlpha by pulseTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 0.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ring_alpha",
    )

    when (status) {
        StageStatus.DONE -> {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .background(color = TealPrimary, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.checking_step_done_cd),
                    tint = TealOnPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        StageStatus.IN_PROGRESS -> {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .alpha(ringAlpha)
                    .border(width = 2.5.dp, color = TealPrimary, shape = CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(color = TealPrimary, shape = CircleShape),
                )
            }
        }

        StageStatus.WAITING -> {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .border(width = 2.dp, color = BorderSlate, shape = CircleShape),
            )
        }
    }
}
