package com.example.ui.screens

import android.content.Context
import android.os.Build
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

@Composable
fun VibrationTestScreen(
    onResult: (PartCheckStatus) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val vibrator = remember(context) { getDeviceVibrator(context) }
    val hasVibrator = remember(vibrator) { vibrator?.hasVibrator() == true }

    var currentPhase by remember { mutableStateOf(ManualTestPhase.INTRO) }
    var activeAttemptId by remember { mutableIntStateOf(0) }
    var targetBuzzCount by remember(activeAttemptId) { mutableIntStateOf(Random.nextInt(2, 5)) }
    var isBuzzing by remember(activeAttemptId) { mutableStateOf(false) }

    val buzzJobRef = remember { arrayOfNulls<Job>(1) }

    fun stopVibration() {
        buzzJobRef[0]?.cancel()
        buzzJobRef[0] = null
        runCatching { vibrator?.cancel() }
        isBuzzing = false
    }

    fun startBuzzSequence(count: Int) {
        stopVibration()
        if (!hasVibrator || vibrator == null) return
        isBuzzing = true
        buzzJobRef[0] = scope.launch {
            try {
                for (i in 0 until count) {
                    runCatching {
                        vibrator.vibrate(
                            VibrationEffect.createOneShot(220L, VibrationEffect.DEFAULT_AMPLITUDE),
                        )
                    }
                    delay(500L)
                }
            } catch (_: CancellationException) {
                // Cancelled cleanly
            } finally {
                withContext(NonCancellable) {
                    runCatching { vibrator.cancel() }
                    isBuzzing = false
                }
            }
        }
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

    ManualTestRunner(
        testId = ManualTestId.VIBRATION,
        immersiveWhenRunning = false,
        onPhaseChanged = { phase ->
            currentPhase = phase
            if (phase != ManualTestPhase.RUNNING) {
                stopVibration()
            }
        },
        onFinished = { action ->
            stopVibration()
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
            activeAttemptId = runState.attemptId
            val freshCount = Random.nextInt(2, 5)
            targetBuzzCount = freshCount
            if (hasVibrator) {
                startBuzzSequence(freshCount)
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
                            skippedNoHardware = true
                            onResult(PartCheckStatus.NOT_CHECKED)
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

                        OutlinedButton(
                            onClick = { startBuzzSequence(targetBuzzCount) },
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
                                text = stringResource(R.string.vibration_test_buzz_again),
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
                        stopVibration()
                        if (chosen == targetBuzzCount) {
                            runState.onPass()
                        } else {
                            runState.onFail(null)
                        }
                    },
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
