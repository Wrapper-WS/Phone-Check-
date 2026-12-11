package com.example.ui.screens

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material.icons.outlined.BatteryChargingFull
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TealGlow
import com.example.ui.theme.TealOnPrimary
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun StartScreen(
    onStartCheck: () -> Unit,
    onOpenHiddenTestNotes: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    PhoneCheckScaffold(modifier = modifier) { innerPadding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            val horizontalPad = if (maxWidth < 340.dp) 16.dp else 24.dp
            val isVeryShort = maxHeight < 560.dp

            if (isVeryShort) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = horizontalPad, vertical = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    StartScreenHeader(
                        onOpenHiddenTestNotes = onOpenHiddenTestNotes,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    PulsingStartCircle(
                        areaSize = 160.dp,
                        label = stringResource(R.string.start_circle_button),
                        contentDescriptionText = stringResource(R.string.start_circle_cd),
                        onClick = onStartCheck,
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    StartChecklistCard(compact = true)
                    Spacer(modifier = Modifier.height(14.dp))
                    StartPrivacyNote()
                }
            } else {
                val compactSpacing = maxHeight < 700.dp
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = horizontalPad, vertical = if (compactSpacing) 12.dp else 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        StartScreenHeader(
                            compact = compactSpacing,
                            onOpenHiddenTestNotes = onOpenHiddenTestNotes,
                        )

                        // Flexible middle slot lets the round Start area shrink gracefully down to 160dp
                        BoxWithConstraints(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center,
                        ) {
                            val circleAreaSize = maxHeight.coerceIn(160.dp, 208.dp)
                            PulsingStartCircle(
                                areaSize = circleAreaSize,
                                label = stringResource(R.string.start_circle_button),
                                contentDescriptionText = stringResource(R.string.start_circle_cd),
                                onClick = onStartCheck,
                            )
                        }

                        StartChecklistCard(compact = compactSpacing)

                        Spacer(modifier = Modifier.height(if (compactSpacing) 14.dp else 18.dp))

                        StartPrivacyNote()
                    }
                }
            }
        }
    }
}

@Composable
private fun StartScreenHeader(
    compact: Boolean = false,
    onOpenHiddenTestNotes: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    Column(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onPress = {
                                val holdJob = scope.launch {
                                    delay(3000L)
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    onOpenHiddenTestNotes()
                                }
                                tryAwaitRelease()
                                holdJob.cancel()
                            },
                        )
                    },
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = stringResource(R.string.start_top_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            }
            Text(
                text = stringResource(R.string.start_top_badge),
                style = MaterialTheme.typography.bodyMedium,
                color = TextMuted,
            )
        }

        Spacer(modifier = Modifier.height(if (compact) 14.dp else 20.dp))

        Text(
            text = stringResource(R.string.start_heading),
            style = MaterialTheme.typography.headlineLarge,
            color = TextPrimary,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(R.string.start_subtitle),
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = if (compact) 15.sp else 16.sp,
                lineHeight = if (compact) 21.sp else 23.sp,
            ),
            color = TextMuted,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun StartChecklistCard(
    compact: Boolean,
) {
    val verticalPad = if (compact) 13.dp else 16.dp
    val dividerPad = if (compact) 10.dp else 12.dp

    Card(
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .testTag("start_checklist_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = verticalPad),
        ) {
            CheckOverviewRow(
                number = 1,
                title = stringResource(R.string.start_item_1_title),
                icon = Icons.Outlined.Speed,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = dividerPad),
                thickness = 1.dp,
                color = BorderSlate.copy(alpha = 0.6f),
            )
            CheckOverviewRow(
                number = 2,
                title = stringResource(R.string.start_item_2_title),
                icon = Icons.Outlined.BatteryChargingFull,
            )
            HorizontalDivider(
                modifier = Modifier.padding(vertical = dividerPad),
                thickness = 1.dp,
                color = BorderSlate.copy(alpha = 0.6f),
            )
            CheckOverviewRow(
                number = 3,
                title = stringResource(R.string.start_item_3_title),
                icon = Icons.Outlined.Schedule,
            )
        }
    }
}

@Composable
private fun StartPrivacyNote() {
    Text(
        text = stringResource(R.string.start_privacy_note),
        style = MaterialTheme.typography.bodySmall,
        color = TextMuted,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .padding(bottom = 4.dp),
    )
}

@Composable
private fun PulsingStartCircle(
    areaSize: Dp,
    label: String,
    contentDescriptionText: String,
    onClick: () -> Unit,
) {
    val infiniteTransition = rememberInfiniteTransition(label = "start_ring_pulse")

    val innerRingScale by infiniteTransition.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "inner_ring_scale",
    )
    val innerRingAlpha by infiniteTransition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0.22f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "inner_ring_alpha",
    )

    val outerRingScale by infiniteTransition.animateFloat(
        initialValue = 1.04f,
        targetValue = 1.20f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, delayMillis = 400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "outer_ring_scale",
    )
    val outerRingAlpha by infiniteTransition.animateFloat(
        initialValue = 0.42f,
        targetValue = 0.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3000, delayMillis = 400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "outer_ring_alpha",
    )

    val interactionSource = remember { MutableInteractionSource() }
    val scaleRatio = areaSize / 204.dp
    val glowSize = 184.dp * scaleRatio
    val outerRingBase = 164.dp * scaleRatio
    val innerRingBase = 152.dp * scaleRatio
    val buttonDiameter = 136.dp * scaleRatio

    Box(
        modifier = Modifier.size(areaSize),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(glowSize)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            TealPrimary.copy(alpha = 0.22f),
                            TealPrimary.copy(alpha = 0.06f),
                            Color.Transparent,
                        ),
                    ),
                    shape = CircleShape,
                ),
        )

        Box(
            modifier = Modifier
                .size(outerRingBase)
                .scale(outerRingScale)
                .alpha(outerRingAlpha)
                .border(width = 1.25.dp, color = TealPrimary, shape = CircleShape),
        )

        Box(
            modifier = Modifier
                .size(innerRingBase)
                .scale(innerRingScale)
                .alpha(innerRingAlpha)
                .border(width = 1.5.dp, color = TealPrimary, shape = CircleShape),
        )

        Box(
            modifier = Modifier
                .size(buttonDiameter)
                .clip(CircleShape)
                .background(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color(0xFF5EEAD4),
                            TealPrimary,
                            TealGlow,
                        ),
                    ),
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = TealOnPrimary),
                    role = Role.Button,
                    onClick = onClick,
                )
                .semantics { contentDescription = contentDescriptionText }
                .testTag("start_circle_button"),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (24f * scaleRatio).coerceAtLeast(20f).sp,
                color = TealOnPrimary,
            )
        }
    }
}

@Composable
private fun CheckOverviewRow(
    number: Int,
    title: String,
    icon: ImageVector,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .background(color = TrackNavy, shape = CircleShape)
                .border(width = 1.dp, color = BorderSlate, shape = CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = TealPrimary,
                ),
            )
        }

        Spacer(modifier = Modifier.width(14.dp))

        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontSize = 15.sp,
                color = TextPrimary,
            ),
            modifier = Modifier.weight(1f),
        )

        Spacer(modifier = Modifier.width(12.dp))

        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = TextMuted,
            modifier = Modifier.size(20.dp),
        )
    }
}
