package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CheckRoute
import com.example.model.FullCheckPartRow
import com.example.model.PartCheckStatus
import com.example.model.PartOutcome
import com.example.model.PhoneCheckResult
import com.example.model.PhoneIssue
import com.example.model.PhoneTier
import com.example.model.batteryRatingWord
import com.example.model.buildFullCheckPartRows
import com.example.model.experienceRatingWord
import com.example.model.memoryRatingWord
import com.example.model.smoothnessRatingWord
import com.example.model.spaceRatingWord
import com.example.model.speedRatingWord
import com.example.model.tierExplanationText
import com.example.model.updatesRatingWord
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.RoundBackButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.GaugeTeal
import com.example.ui.theme.TealOnPrimary
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val BarEaseOut = CubicBezierEasing(0.16f, 1f, 0.3f, 1f)

private data class WhyBarItem(
    val title: String,
    val ratingWord: String,
    val progress: Float,
    val barColor: Color,
    val wordColor: Color,
)

@Composable
fun WhyScreen(
    result: PhoneCheckResult,
    isSaved: Boolean,
    onSaveResult: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = remember(result) {
        buildList {
            add(
                buildBarItem(
                    title = "Speed",
                    ratingWord = speedRatingWord(result.speedOutcome),
                    outcome = result.speedOutcome,
                ),
            )
            add(
                buildBarItem(
                    title = "Smoothness",
                    ratingWord = smoothnessRatingWord(result.smoothnessOutcome),
                    outcome = result.smoothnessOutcome,
                ),
            )
            add(
                buildBarItem(
                    title = "Battery",
                    ratingWord = batteryRatingWord(result.batteryOutcome),
                    outcome = result.batteryOutcome,
                ),
            )
            add(
                buildBarItem(
                    title = "Space",
                    ratingWord = spaceRatingWord(result.spaceOutcome),
                    outcome = result.spaceOutcome,
                ),
            )
            add(
                buildBarItem(
                    title = "Memory",
                    ratingWord = memoryRatingWord(result.memoryOutcome),
                    outcome = result.memoryOutcome,
                ),
            )
            add(
                buildBarItem(
                    title = "Updates",
                    ratingWord = updatesRatingWord(result.updatesOutcome),
                    outcome = result.updatesOutcome,
                ),
            )
            add(
                buildBarItem(
                    title = "Your experience",
                    ratingWord = experienceRatingWord(result.experienceOutcome),
                    outcome = result.experienceOutcome,
                ),
            )
        }
    }

    val partRows = remember(result) {
        if (result.route == CheckRoute.FULL) {
            buildFullCheckPartRows(result.rawReadings)
        } else {
            emptyList()
        }
    }
    val workingPartsCount = remember(partRows) {
        partRows.count { it.status == PartCheckStatus.PASSED }
    }
    val hasPartsFailure = remember(partRows) {
        partRows.any { it.status == PartCheckStatus.FAILED }
    }
    val hasAnyCheckedPart = remember(partRows) {
        partRows.any { it.status != PartCheckStatus.NOT_CHECKED }
    }

    val totalAnimatedBars = items.size + if (result.route == CheckRoute.FULL) 1 else 0
    val animatedValues = remember(result, totalAnimatedBars) {
        List(totalAnimatedBars) { Animatable(0f) }
    }

    LaunchedEffect(result) {
        items.forEachIndexed { index, item ->
            launch {
                delay(index * 90L)
                animatedValues[index].animateTo(
                    targetValue = item.progress,
                    animationSpec = tween(
                        durationMillis = 800,
                        easing = BarEaseOut,
                    ),
                )
            }
        }
        if (result.route == CheckRoute.FULL && animatedValues.size > items.size) {
            val partsProgress = if (partRows.isNotEmpty()) {
                workingPartsCount.toFloat() / partRows.size.toFloat()
            } else {
                0f
            }
            launch {
                delay(items.size * 90L)
                animatedValues[items.size].animateTo(
                    targetValue = partsProgress,
                    animationSpec = tween(
                        durationMillis = 800,
                        easing = BarEaseOut,
                    ),
                )
            }
        }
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
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        RoundBackButton(
                            contentDescriptionText = stringResource(R.string.why_back_cd),
                            onClick = onBack,
                            testTag = "why_back_button",
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.why_heading, result.totalScore),
                            style = MaterialTheme.typography.headlineLarge,
                            color = TextPrimary,
                            modifier = Modifier.testTag("why_heading"),
                        )

                        Spacer(modifier = Modifier.height(22.dp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("why_breakdown_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp),
                                verticalArrangement = Arrangement.spacedBy(18.dp),
                            ) {
                                items.forEachIndexed { index, item ->
                                    BreakdownProgressRow(
                                        title = item.title,
                                        ratingWord = item.ratingWord,
                                        progress = animatedValues[index].value,
                                        barColor = item.barColor,
                                        wordColor = item.wordColor,
                                    )
                                }

                                if (result.route == CheckRoute.FULL && partRows.isNotEmpty()) {
                                    val partsColor = when {
                                        !hasAnyCheckedPart -> TextMuted
                                        !hasPartsFailure -> GaugeTeal
                                        workingPartsCount >= 6 -> GaugeAmber
                                        else -> GaugeRed
                                    }
                                    val partsBarColor = if (!hasAnyCheckedPart) TrackNavy else partsColor

                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = BorderSlate.copy(alpha = 0.5f),
                                    )

                                    BreakdownProgressRow(
                                        title = stringResource(R.string.why_parts_heading),
                                        ratingWord = stringResource(
                                            R.string.why_parts_working_summary,
                                            workingPartsCount,
                                            partRows.size,
                                        ),
                                        progress = animatedValues.getOrNull(items.size)?.value ?: 0f,
                                        barColor = partsBarColor,
                                        wordColor = partsColor,
                                    )

                                    PartsBreakdownList(partRows = partRows)
                                }
                            }
                        }

                        if (result.issues.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(18.dp))
                            WhyIssuesCard(issues = result.issues)
                        }

                        Spacer(modifier = Modifier.height(18.dp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("why_next_phone_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.why_next_phone_heading),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                )

                                Spacer(modifier = Modifier.height(16.dp))

                                TierSegmentedControl(
                                    selectedTier = result.recommendedTier,
                                )

                                Spacer(modifier = Modifier.height(14.dp))

                                Text(
                                    text = tierExplanationText(result.userType, result.recommendedTier),
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontSize = 14.sp,
                                        lineHeight = 21.sp,
                                    ),
                                    color = TextMuted,
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PrimaryTealButton(
                            text = stringResource(R.string.why_save_result_cta),
                            onClick = onSaveResult,
                            testTag = "why_save_button",
                        )

                        AnimatedVisibility(
                            visible = isSaved,
                            enter = fadeIn(animationSpec = tween(220)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .padding(top = 10.dp)
                                    .testTag("why_saved_message"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = TealPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.why_saved_confirmation),
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = TealPrimary,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BreakdownProgressRow(
    title: String,
    ratingWord: String,
    progress: Float,
    barColor: Color,
    wordColor: Color,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = ratingWord,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                ),
                color = wordColor,
                textAlign = TextAlign.End,
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(TrackNavy),
        ) {
            if (progress > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction = progress.coerceIn(0f, 1f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(percent = 50))
                        .background(barColor),
                )
            }
        }
    }
}

@Composable
private fun PartsBreakdownList(
    partRows: List<FullCheckPartRow>,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 6.dp)
            .testTag("why_parts_list"),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        partRows.forEach { row ->
            val statusColor = when (row.status) {
                PartCheckStatus.PASSED -> GaugeTeal
                PartCheckStatus.FAILED -> GaugeRed
                PartCheckStatus.NOT_CHECKED -> TextMuted
            }
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = row.name,
                        style = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                        color = TextPrimary,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = row.status.label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        color = statusColor,
                        textAlign = TextAlign.End,
                    )
                }
                if (row.status == PartCheckStatus.FAILED && !row.detail.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = row.detail,
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = GaugeRed.copy(alpha = 0.9f),
                    )
                }
            }
        }
    }
}

@Composable
private fun TierSegmentedControl(
    selectedTier: PhoneTier,
) {
    val tiers = listOf(PhoneTier.BUDGET, PhoneTier.MIDRANGE, PhoneTier.FLAGSHIP)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(color = TrackNavy, shape = RoundedCornerShape(14.dp))
            .border(width = 1.dp, color = BorderSlate, shape = RoundedCornerShape(14.dp))
            .padding(4.dp)
            .testTag("why_tier_segments"),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        tiers.forEach { tier ->
            val selected = tier == selectedTier
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(if (selected) TealPrimary else Color.Transparent)
                    .padding(vertical = 11.dp, horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = tier.label,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) TealOnPrimary else TextMuted,
                    ),
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                )
            }
        }
    }
}

private fun buildBarItem(
    title: String,
    ratingWord: String,
    outcome: PartOutcome,
): WhyBarItem {
    if (!outcome.available || outcome.score == null) {
        return WhyBarItem(
            title = title,
            ratingWord = ratingWord,
            progress = 0f,
            barColor = TrackNavy,
            wordColor = TextMuted,
        )
    }
    val score = outcome.score.coerceIn(0, 100)
    val color = when {
        score >= 70 -> GaugeTeal
        score >= 45 -> GaugeAmber
        else -> GaugeRed
    }
    return WhyBarItem(
        title = title,
        ratingWord = ratingWord,
        progress = score / 100f,
        barColor = color,
        wordColor = color,
    )
}

@Composable
private fun WhyIssuesCard(
    issues: List<PhoneIssue>,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("why_issues_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(R.string.why_issues_heading),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )

            issues.forEach { issue ->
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
        }
    }
}
