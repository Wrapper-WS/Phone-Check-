package com.example.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CheckRoute
import com.example.model.PhoneCheckResult
import com.example.model.PhoneIssue
import com.example.ui.components.HalfCircleGauge
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

private val InstrumentEaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

@Composable
fun ResultScreen(
    result: PhoneCheckResult,
    hasPlayedAnimation: Boolean,
    onAnimationFinished: () -> Unit,
    onSeeWhy: () -> Unit,
    onShareScore: () -> Unit,
    onRunFullCheck: () -> Unit,
    onCheckAgain: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val haptic = LocalHapticFeedback.current
    val shouldAnimate = remember(result) { !hasPlayedAnimation }
    val targetProgress = (result.totalScore.coerceIn(0, 100)) / 100f

    val gaugeProgress = remember(result) {
        Animatable(if (shouldAnimate) 0f else targetProgress)
    }
    var bandVisible by remember(result) { mutableStateOf(!shouldAnimate) }
    var verdictVisible by remember(result) { mutableStateOf(!shouldAnimate) }

    LaunchedEffect(result, shouldAnimate) {
        if (shouldAnimate) {
            gaugeProgress.animateTo(
                targetValue = targetProgress,
                animationSpec = tween(
                    durationMillis = 1800,
                    easing = InstrumentEaseOut,
                ),
            )
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            bandVisible = true
            delay(150L)
            verdictVisible = true
            onAnimationFinished()
        }
    }

    val bandAlpha by animateFloatAsState(
        targetValue = if (bandVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 220),
        label = "band_alpha",
    )
    val bandScale by animateFloatAsState(
        targetValue = if (bandVisible) 1f else 0.90f,
        animationSpec = tween(durationMillis = 220, easing = InstrumentEaseOut),
        label = "band_scale",
    )
    val verdictAlpha by animateFloatAsState(
        targetValue = if (verdictVisible) 1f else 0f,
        animationSpec = tween(durationMillis = 300),
        label = "verdict_alpha",
    )

    val displayedScore = if (!shouldAnimate || bandVisible) {
        result.totalScore
    } else {
        (gaugeProgress.value * 100f).roundToInt().coerceIn(0, result.totalScore)
    }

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
                                text = stringResource(R.string.result_top_title),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .background(
                                            color = CardSurface,
                                            shape = RoundedCornerShape(percent = 50),
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = BorderSlate,
                                            shape = RoundedCornerShape(percent = 50),
                                        )
                                        .padding(horizontal = 12.dp, vertical = 4.dp)
                                        .testTag("result_route_chip"),
                                ) {
                                    Text(
                                        text = result.route.label,
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = TextMuted,
                                        ),
                                    )
                                }
                                Text(
                                    text = stringResource(R.string.result_top_today),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(22.dp))

                        HalfCircleGauge(
                            progress = gaugeProgress.value,
                            modifier = Modifier.testTag("result_gauge"),
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(
                                    text = displayedScore.toString(),
                                    fontFamily = SpaceGroteskFontFamily,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 52.sp,
                                    lineHeight = 54.sp,
                                    color = TextPrimary,
                                    modifier = Modifier.testTag("result_score_number"),
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = stringResource(R.string.result_out_of_100),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Box(
                            modifier = Modifier
                                .alpha(bandAlpha)
                                .scale(bandScale)
                                .background(
                                    color = result.band.color.copy(alpha = 0.14f),
                                    shape = RoundedCornerShape(percent = 50),
                                )
                                .border(
                                    width = 1.dp,
                                    color = result.band.color.copy(alpha = 0.48f),
                                    shape = RoundedCornerShape(percent = 50),
                                )
                                .padding(horizontal = 18.dp, vertical = 8.dp)
                                .testTag("result_band_chip"),
                        ) {
                            Text(
                                text = result.band.label,
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = result.band.color,
                                ),
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .alpha(verdictAlpha),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = result.adviceBand.verdictHeading,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.testTag("result_verdict_heading"),
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            Text(
                                text = result.adviceBand.verdictBody,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextMuted,
                                textAlign = TextAlign.Center,
                            )
                        }

                        Spacer(modifier = Modifier.height(22.dp))

                        ResultIssuesCard(issues = result.issues)

                        Spacer(modifier = Modifier.height(14.dp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("result_summary_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 18.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.result_usage_label),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMuted,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Text(
                                        text = result.userType.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = TextPrimary,
                                        textAlign = TextAlign.End,
                                    )
                                }

                                HorizontalDivider(
                                    modifier = Modifier.padding(vertical = 14.dp),
                                    thickness = 1.dp,
                                    color = BorderSlate.copy(alpha = 0.6f),
                                )

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.Top,
                                ) {
                                    Text(
                                        text = stringResource(R.string.result_next_phone_label),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = TextMuted,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = if (result.keepCurrentPhone) {
                                                stringResource(R.string.result_keep_phone_value)
                                            } else {
                                                result.recommendedTier.label
                                            },
                                            style = MaterialTheme.typography.titleMedium.copy(
                                                color = TealPrimary,
                                            ),
                                            textAlign = TextAlign.End,
                                        )
                                        if (result.keepCurrentPhone && result.keepSummary != null) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = result.keepSummary,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = TextMuted,
                                                textAlign = TextAlign.End,
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    ) {
                        PrimaryTealButton(
                            text = stringResource(R.string.result_see_why_cta),
                            onClick = onSeeWhy,
                            testTag = "result_see_why_button",
                        )

                        Spacer(modifier = Modifier.height(10.dp))

                        SecondaryOutlineButton(
                            text = stringResource(R.string.result_share_cta),
                            onClick = onShareScore,
                            testTag = "result_share_button",
                        )

                        if (result.route == CheckRoute.QUICK) {
                            Spacer(modifier = Modifier.height(10.dp))

                            SecondaryOutlineButton(
                                text = stringResource(R.string.result_run_full_check_cta),
                                onClick = onRunFullCheck,
                                testTag = "result_run_full_check_button",
                            )
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        SecondaryOutlineButton(
                            text = stringResource(R.string.result_check_again_cta),
                            onClick = onCheckAgain,
                            testTag = "result_check_again_button",
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultIssuesCard(
    issues: List<PhoneIssue>,
) {
    val visibleIssues = issues.take(4)
    val hiddenCount = (issues.size - visibleIssues.size).coerceAtLeast(0)

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("result_issues_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(R.string.result_issues_heading),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )

            if (visibleIssues.isEmpty()) {
                Text(
                    text = stringResource(R.string.result_no_issues),
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                    color = TextMuted,
                    modifier = Modifier.testTag("result_no_issues_text"),
                )
            } else {
                visibleIssues.forEach { issue ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.Top,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(8.dp)
                                .background(
                                    color = if (issue.severity >= 75) GaugeRed else GaugeAmber,
                                    shape = CircleShape,
                                ),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = issue.message,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                            ),
                            color = TextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                if (hiddenCount > 0) {
                    Text(
                        text = stringResource(R.string.result_issues_more, hiddenCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextMuted,
                    )
                }
            }
        }
    }
}
