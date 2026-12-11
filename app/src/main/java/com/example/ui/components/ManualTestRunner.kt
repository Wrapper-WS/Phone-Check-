package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.R
import com.example.model.ManualTestId
import com.example.ui.theme.BgMidnight
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy
import kotlinx.coroutines.delay

val PassGreen = Color(0xFF22C55E)

enum class ManualTestPhase {
    INTRO,
    RUNNING,
    PASSED,
    FAILED_RESULT,
    TIMED_OUT,
}

enum class ManualTestFinishAction {
    PASSED,
    FAILED,
    CONTINUE_ANYWAY,
    SKIP,
}

data class ManualTestRunState(
    val attemptId: Int,
    val phase: ManualTestPhase,
    val totalSeconds: Int,
    val secondsLeft: Int,
    val progressFraction: Float,
    val onPass: () -> Unit,
    val onFail: (String?) -> Unit,
)

@Composable
fun ManualTestRunner(
    testId: ManualTestId,
    immersiveWhenRunning: Boolean = false,
    immersiveOverlayOnTimeout: Boolean = false,
    pauseTimer: Boolean = false,
    timeoutSummary: String? = null,
    onFinished: (ManualTestFinishAction) -> Unit,
    onPhaseChanged: (ManualTestPhase) -> Unit = {},
    runningContent: @Composable (ManualTestRunState) -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }

    var phase by remember(testId) { mutableStateOf(ManualTestPhase.INTRO) }
    var attemptId by remember(testId) { mutableIntStateOf(0) }
    var failDisplayLabel by remember(testId) { mutableStateOf<String?>(null) }
    val totalMs = remember(testId) { testId.durationSeconds * 1000L }
    var remainingMs by remember(testId, attemptId) { mutableLongStateOf(totalMs) }

    LaunchedEffect(phase) {
        onPhaseChanged(phase)
    }

    // Ignore back presses throughout the manual test runner
    BackHandler(enabled = true) {}

    // Keep screen awake during the test (especially Buttons test power-off cycle)
    DisposableEffect(activity) {
        val window = activity?.window
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Immersive system bars for full-screen tests like Screen touch grid
    val shouldBeImmersive = immersiveWhenRunning &&
        (phase == ManualTestPhase.RUNNING || (immersiveOverlayOnTimeout && phase == ManualTestPhase.TIMED_OUT))

    DisposableEffect(activity, view, shouldBeImmersive) {
        val window = activity?.window
        val originalCutoutMode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && window != null) {
            window.attributes.layoutInDisplayCutoutMode
        } else {
            0
        }

        if (window != null && shouldBeImmersive) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val lp = window.attributes
                lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                window.attributes = lp
            }
        }

        onDispose {
            if (window != null && shouldBeImmersive) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    val lp = window.attributes
                    lp.layoutInDisplayCutoutMode = originalCutoutMode
                    window.attributes = lp
                }
            }
        }
    }

    // Countdown timer only starts after Start is tapped; respects pauseTimer during long active sub-windows
    LaunchedEffect(phase, attemptId, pauseTimer) {
        if (phase == ManualTestPhase.RUNNING && !pauseTimer) {
            var lastTick = SystemClock.elapsedRealtime()
            while (phase == ManualTestPhase.RUNNING && !pauseTimer) {
                delay(80L)
                val now = SystemClock.elapsedRealtime()
                val delta = (now - lastTick).coerceAtLeast(0L)
                lastTick = now
                val left = (remainingMs - delta).coerceAtLeast(0L)
                remainingMs = left
                if (left <= 0L) {
                    phase = ManualTestPhase.TIMED_OUT
                    break
                }
            }
        }
    }

    // Green tick or red failure hold for 1 second, then advance
    LaunchedEffect(phase) {
        if (phase == ManualTestPhase.PASSED) {
            delay(1000L)
            onFinished(ManualTestFinishAction.PASSED)
        } else if (phase == ManualTestPhase.FAILED_RESULT) {
            delay(1000L)
            onFinished(ManualTestFinishAction.FAILED)
        }
    }

    val secondsLeft = ((remainingMs + 999L) / 1000L).toInt().coerceIn(0, testId.durationSeconds)
    val progressFraction = (remainingMs.toFloat() / totalMs.toFloat()).coerceIn(0f, 1f)
    val progressStepText = stringResource(
        R.string.manual_test_progress,
        testId.stepNumber,
        ManualTestId.TOTAL_FULL_CHECK_TESTS,
    )

    val runState = ManualTestRunState(
        attemptId = attemptId,
        phase = phase,
        totalSeconds = testId.durationSeconds,
        secondsLeft = secondsLeft,
        progressFraction = progressFraction,
        onPass = {
            if (phase == ManualTestPhase.RUNNING) {
                phase = ManualTestPhase.PASSED
            }
        },
        onFail = { label ->
            if (phase == ManualTestPhase.RUNNING) {
                failDisplayLabel = label
                phase = ManualTestPhase.FAILED_RESULT
            }
        },
    )

    when (phase) {
        ManualTestPhase.INTRO -> {
            PhoneCheckScaffold { innerPadding ->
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
                                Text(
                                    text = progressStepText,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontWeight = FontWeight.Medium,
                                        color = TealPrimary,
                                    ),
                                    modifier = Modifier.testTag("manual_test_progress"),
                                )

                                Spacer(modifier = Modifier.height(24.dp))

                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("manual_test_intro_card"),
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(containerColor = CardSurface),
                                    border = BorderStroke(1.dp, BorderSlate),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(24.dp),
                                    ) {
                                        Text(
                                            text = progressStepText,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = TextMuted,
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        Text(
                                            text = testId.title,
                                            style = MaterialTheme.typography.headlineLarge,
                                            color = TextPrimary,
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Text(
                                            text = testId.introSentence,
                                            style = MaterialTheme.typography.bodyLarge.copy(
                                                lineHeight = 24.sp,
                                            ),
                                            color = TextMuted,
                                        )
                                    }
                                }
                            }

                            PrimaryTealButton(
                                text = stringResource(R.string.manual_test_start_cta),
                                onClick = {
                                    remainingMs = totalMs
                                    attemptId += 1
                                    phase = ManualTestPhase.RUNNING
                                },
                                modifier = Modifier.padding(top = 16.dp),
                                testTag = "manual_test_start_button",
                            )
                        }
                    }
                }
            }
        }

        ManualTestPhase.RUNNING -> {
            if (immersiveWhenRunning) {
                Box(modifier = Modifier.fillMaxSize()) {
                    runningContent(runState)
                }
            } else {
                PhoneCheckScaffold { innerPadding ->
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                    ) {
                        val horizontalPad = if (maxWidth < 340.dp) 16.dp else 24.dp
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
                                    .fillMaxWidth(),
                            ) {
                                ManualTestTopTimerBar(
                                    progressStepText = progressStepText,
                                    testTitle = testId.title,
                                    secondsLeft = secondsLeft,
                                    progressFraction = progressFraction,
                                )

                                Spacer(modifier = Modifier.height(20.dp))

                                runningContent(runState)
                            }
                        }
                    }
                }
            }
        }

        ManualTestPhase.PASSED -> {
            PhoneCheckScaffold { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + scaleIn(
                            initialScale = 0.8f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        ),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.testTag("manual_test_passed_view"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .background(color = PassGreen, shape = CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = stringResource(R.string.manual_test_working_label),
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = testId.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = stringResource(R.string.manual_test_working_label),
                                style = MaterialTheme.typography.titleMedium,
                                color = PassGreen,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        ManualTestPhase.FAILED_RESULT -> {
            PhoneCheckScaffold { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedVisibility(
                        visible = true,
                        enter = fadeIn() + scaleIn(
                            initialScale = 0.8f,
                            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                        ),
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.testTag("manual_test_failed_view"),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(84.dp)
                                    .background(color = GaugeRed, shape = CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = failDisplayLabel ?: "Not working",
                                    tint = Color.White,
                                    modifier = Modifier.size(44.dp),
                                )
                            }
                            Spacer(modifier = Modifier.height(20.dp))
                            Text(
                                text = testId.title,
                                style = MaterialTheme.typography.headlineMedium,
                                color = TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = failDisplayLabel ?: "Not working",
                                style = MaterialTheme.typography.titleMedium,
                                color = GaugeRed,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }
        }

        ManualTestPhase.TIMED_OUT -> {
            if (immersiveWhenRunning && immersiveOverlayOnTimeout) {
                Box(modifier = Modifier.fillMaxSize()) {
                    runningContent(runState)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(BgMidnight.copy(alpha = 0.68f))
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier
                                .widthIn(max = 520.dp)
                                .fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = progressStepText,
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = TextPrimary,
                                ),
                                modifier = Modifier
                                    .background(
                                        color = CardSurface.copy(alpha = 0.92f),
                                        shape = RoundedCornerShape(percent = 50),
                                    )
                                    .border(1.dp, BorderSlate, RoundedCornerShape(percent = 50))
                                    .padding(horizontal = 14.dp, vertical = 6.dp)
                                    .testTag("manual_test_progress"),
                            )
                            Spacer(modifier = Modifier.height(14.dp))
                            TimeoutActionCard(
                                summary = timeoutSummary,
                                onTryAgain = {
                                    remainingMs = totalMs
                                    attemptId += 1
                                    phase = ManualTestPhase.RUNNING
                                },
                                onContinueAnyway = {
                                    onFinished(ManualTestFinishAction.CONTINUE_ANYWAY)
                                },
                                onSkip = {
                                    onFinished(ManualTestFinishAction.SKIP)
                                },
                            )
                        }
                    }
                }
            } else {
                PhoneCheckScaffold { innerPadding ->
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
                                    Text(
                                        text = progressStepText,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = FontWeight.Medium,
                                            color = TealPrimary,
                                        ),
                                        modifier = Modifier.testTag("manual_test_progress"),
                                    )
                                    Spacer(modifier = Modifier.height(24.dp))
                                    TimeoutActionCard(
                                        summary = timeoutSummary,
                                        onTryAgain = {
                                            remainingMs = totalMs
                                            attemptId += 1
                                            phase = ManualTestPhase.RUNNING
                                        },
                                        onContinueAnyway = {
                                            onFinished(ManualTestFinishAction.CONTINUE_ANYWAY)
                                        },
                                        onSkip = {
                                            onFinished(ManualTestFinishAction.SKIP)
                                        },
                                    )
                                }
                                Spacer(modifier = Modifier.height(8.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ManualTestTopTimerBar(
    progressStepText: String,
    testTitle: String,
    secondsLeft: Int,
    progressFraction: Float,
) {
    val barColor = when {
        secondsLeft <= 5 -> GaugeRed
        secondsLeft <= 10 -> GaugeAmber
        else -> TealPrimary
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = progressStepText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.Medium,
                    color = TealPrimary,
                ),
                modifier = Modifier.testTag("manual_test_progress"),
            )
            Text(
                text = stringResource(R.string.manual_test_seconds_left, secondsLeft),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = FontWeight.SemiBold,
                    color = if (secondsLeft <= 5) GaugeRed else TextMuted,
                ),
                modifier = Modifier.testTag("manual_test_timer_label"),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(5.dp)
                .clip(RoundedCornerShape(percent = 50))
                .background(TrackNavy),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction = progressFraction.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(barColor),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = testTitle,
            style = MaterialTheme.typography.headlineLarge,
            color = TextPrimary,
        )
    }
}

@Composable
private fun TimeoutActionCard(
    summary: String?,
    onTryAgain: () -> Unit,
    onContinueAnyway: () -> Unit,
    onSkip: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_test_timeout_card"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(22.dp),
        ) {
            Text(
                text = stringResource(R.string.manual_test_timeout_heading),
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )

            if (!summary.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextMuted,
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            PrimaryTealButton(
                text = stringResource(R.string.manual_test_try_again_cta),
                onClick = onTryAgain,
                testTag = "manual_test_try_again_button",
            )

            Spacer(modifier = Modifier.height(10.dp))

            SecondaryOutlineButton(
                text = stringResource(R.string.manual_test_continue_anyway_cta),
                onClick = onContinueAnyway,
                testTag = "manual_test_continue_anyway_button",
            )

            Spacer(modifier = Modifier.height(6.dp))

            TextButton(
                onClick = onSkip,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("manual_test_skip_button"),
            ) {
                Text(
                    text = stringResource(R.string.manual_test_skip_cta),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Medium,
                        color = TextMuted,
                    ),
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
