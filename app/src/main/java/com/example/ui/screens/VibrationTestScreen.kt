package com.example.ui.screens

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.diagnostic.CountAnswerResolution
import com.example.diagnostic.CountChallenge
import com.example.diagnostic.TestPatternGenerator
import com.example.model.ManualTestAttemptLog
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

@Composable
fun VibrationTestScreen(
    onResult: (PartCheckStatus) -> Unit,
    onAttemptRecorded: (ManualTestAttemptLog) -> Unit = {},
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val vibrator = remember(context) { getDeviceVibrator(context) }
    val hasVibrator = remember(vibrator) { vibrator?.hasVibrator() == true }

    val roundCounter = remember { AtomicInteger(0) }
    var currentChallenge by remember { mutableStateOf<CountChallenge?>(null) }
    var wrongAnswersInAttempt by remember { mutableIntStateOf(0) }
    var showRetryNotice by remember { mutableStateOf(false) }
    var isBuzzing by remember { mutableStateOf(false) }
    var hasEmittedResult by remember { mutableStateOf(false) }

    val buzzJobRef = remember { AtomicReference<Job?>(null) }

    fun stopVibration() {
        buzzJobRef.getAndSet(null)?.cancel()
        runCatching { vibrator?.cancel() }
        isBuzzing = false
    }

    fun startBuzzSequence(count: Int) {
        stopVibration()
        if (!hasVibrator || vibrator == null) return
        val pattern = TestPatternGenerator.generateVibrationWaveform(count)
        isBuzzing = true

        buzzJobRef.set(
            scope.launch {
                try {
                    val effect = if (vibrator.hasAmplitudeControl()) {
                        VibrationEffect.createWaveform(pattern.timingsMs, pattern.amplitudes, -1)
                    } else {
                        VibrationEffect.createWaveform(pattern.timingsMs, -1)
                    }
                    runCatching {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val attrs = VibrationAttributes.Builder()
                                .setUsage(VibrationAttributes.USAGE_ALARM)
                                .build()
                            vibrator.vibrate(effect, attrs)
                        } else {
                            @Suppress("DEPRECATION")
                            val attrs = AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ALARM)
                                .build()
                            @Suppress("DEPRECATION")
                            vibrator.vibrate(effect, attrs)
                        }
                    }
                    delay(pattern.totalDurationMs + 150L)
                } catch (_: CancellationException) {
                    // Cancelled cleanly when user answers, replays, or leaves
                } finally {
                    withContext(NonCancellable) {
                        runCatching { vibrator.cancel() }
                        isBuzzing = false
                    }
                }
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopVibration()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopVibration()
        }
    }

    var skippedNoHardware by remember { mutableStateOf(false) }

    val vibrationMismatchSummary = stringResource(R.string.vibration_test_mismatch_summary)
    val vibrationNothingSummary = stringResource(R.string.vibration_test_nothing_summary)
    val vibrationNoAnswerSummary = stringResource(R.string.vibration_test_no_answer_summary)

    ManualTestRunner(
        testId = ManualTestId.VIBRATION,
        immersiveWhenRunning = false,
        timeoutSummary = vibrationNoAnswerSummary,
        onPhaseChanged = { phase ->
            if (phase != ManualTestPhase.RUNNING) {
                stopVibration()
            }
        },
        onFinished = { action ->
            stopVibration()
            if (hasEmittedResult) return@ManualTestRunner
            hasEmittedResult = true
            val status = if (skippedNoHardware) {
                PartCheckStatus.NOT_CHECKED
            } else {
                when (action) {
                    ManualTestFinishAction.PASSED -> PartCheckStatus.PASSED
                    ManualTestFinishAction.FAILED,
                    ManualTestFinishAction.CONTINUE_ANYWAY -> PartCheckStatus.FAILED
                    ManualTestFinishAction.SKIP -> PartCheckStatus.NOT_CHECKED
                }
            }
            onResult(status)
        },
    ) { runState ->
        LaunchedEffect(runState.attemptId) {
            val freshCount = TestPatternGenerator.pickCount(minInclusive = 2, maxInclusive = 4)
            val newChallenge = CountChallenge(
                roundId = roundCounter.incrementAndGet(),
                targetCount = freshCount,
            )
            currentChallenge = newChallenge
            wrongAnswersInAttempt = 0
            showRetryNotice = false
            if (hasVibrator) {
                startBuzzSequence(newChallenge.targetCount)
            }
        }

        if (!hasVibrator) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = CardSurface),
                border = BorderStroke(1.dp, BorderSlate),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = stringResource(R.string.vibration_test_no_hardware),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMuted,
                    )
                    SecondaryOutlineButton(
                        text = stringResource(R.string.manual_test_skip_cta),
                        onClick = {
                            if (!hasEmittedResult) {
                                hasEmittedResult = true
                                skippedNoHardware = true
                                onResult(PartCheckStatus.NOT_CHECKED)
                            }
                        },
                        testTag = "vibration_no_hardware_skip",
                    )
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("vibration_test_content"),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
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
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Vibration,
                                contentDescription = null,
                                tint = TealPrimary,
                                modifier = Modifier.size(24.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = if (isBuzzing) {
                                    stringResource(R.string.vibration_test_buzzing_status)
                                } else {
                                    stringResource(R.string.vibration_test_choose_status)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }

                        if (showRetryNotice) {
                            Text(
                                text = stringResource(R.string.vibration_test_retry_mismatch),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = GaugeAmber,
                                modifier = Modifier.testTag("vibration_retry_notice"),
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                val active = currentChallenge ?: return@OutlinedButton
                                startBuzzSequence(active.targetCount)
                            },
                            shape = RoundedCornerShape(percent = 50),
                            border = BorderStroke(1.dp, BorderSlate),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("vibration_buzz_again_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Replay,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.vibration_test_play_again),
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                }

                Text(
                    text = stringResource(R.string.vibration_test_prompt),
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )

                NumberAnswerGrid(
                    numbers = listOf(1, 2, 3, 4, 5, 6),
                    onPickNumber = { chosen ->
                        val challengeSnapshot = currentChallenge ?: return@NumberAnswerGrid
                        val resolution = TestPatternGenerator.evaluateAnswer(
                            submittedRoundId = challengeSnapshot.roundId,
                            activeRoundId = currentChallenge?.roundId ?: -1,
                            chosenNumber = chosen,
                            targetCount = challengeSnapshot.targetCount,
                            wrongAnswersSoFar = wrongAnswersInAttempt,
                        )
                        if (resolution == CountAnswerResolution.IGNORE_STALE) return@NumberAnswerGrid

                        onAttemptRecorded(
                            ManualTestAttemptLog(
                                testName = ManualTestId.VIBRATION.title,
                                playedCount = challengeSnapshot.targetCount,
                                chosenCount = chosen,
                            ),
                        )

                        when (resolution) {
                            CountAnswerResolution.PASS -> {
                                stopVibration()
                                runState.onPass()
                            }
                            CountAnswerResolution.RETRY_WITH_NEW_COUNT -> {
                                wrongAnswersInAttempt += 1
                                showRetryNotice = true
                                val nextCount = TestPatternGenerator.pickCount(
                                    minInclusive = 2,
                                    maxInclusive = 4,
                                    exclude = challengeSnapshot.targetCount,
                                )
                                val nextChallenge = CountChallenge(
                                    roundId = roundCounter.incrementAndGet(),
                                    targetCount = nextCount,
                                )
                                currentChallenge = nextChallenge
                                startBuzzSequence(nextChallenge.targetCount)
                            }
                            CountAnswerResolution.FAIL -> {
                                stopVibration()
                                runState.onFail(vibrationMismatchSummary)
                            }
                            CountAnswerResolution.IGNORE_STALE -> Unit
                        }
                    },
                )

                SecondaryOutlineButton(
                    text = stringResource(R.string.vibration_test_felt_nothing),
                    onClick = {
                        val challengeSnapshot = currentChallenge
                        if (challengeSnapshot != null) {
                            onAttemptRecorded(
                                ManualTestAttemptLog(
                                    testName = ManualTestId.VIBRATION.title,
                                    playedCount = challengeSnapshot.targetCount,
                                    chosenCount = null,
                                ),
                            )
                        }
                        stopVibration()
                        runState.onFail(vibrationNothingSummary)
                    },
                    testTag = "vibration_felt_nothing_button",
                )
            }
        }
    }
}

private fun getDeviceVibrator(context: Context): Vibrator? {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
        manager?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
}
