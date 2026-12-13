package com.example.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.VolumeDown
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.diagnostic.HardwareKeyBus
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.PassGreen
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

data class ButtonsTestOutcome(
    val volumeUp: PartCheckStatus,
    val volumeDown: PartCheckStatus,
    val powerButton: PartCheckStatus,
)

@Composable
fun ButtonsTestScreen(
    onResult: (ButtonsTestOutcome) -> Unit,
) {
    val context = LocalContext.current

    var currentPhase by remember { mutableStateOf(ManualTestPhase.INTRO) }
    var activeAttemptId by remember { mutableIntStateOf(0) }
    var volumeUpPressed by remember { mutableStateOf(false) }
    var volumeDownPressed by remember { mutableStateOf(false) }
    var sawScreenOff by remember { mutableStateOf(false) }
    var powerCycleCompleted by remember { mutableStateOf(false) }

    // Intercept Volume Up & Volume Down from MainActivity without showing system volume HUD
    DisposableEffect(currentPhase, activeAttemptId) {
        if (currentPhase == ManualTestPhase.RUNNING) {
            HardwareKeyBus.attach(
                onVolumeUp = { volumeUpPressed = true },
                onVolumeDown = { volumeDownPressed = true },
            )
        } else {
            HardwareKeyBus.detach()
        }
        onDispose {
            HardwareKeyBus.detach()
        }
    }

    // Listen for screen off -> screen on cycle for Power button
    DisposableEffect(context, currentPhase, activeAttemptId) {
        if (currentPhase != ManualTestPhase.RUNNING) {
            return@DisposableEffect onDispose {}
        }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    Intent.ACTION_SCREEN_OFF -> {
                        sawScreenOff = true
                    }
                    Intent.ACTION_SCREEN_ON -> {
                        if (sawScreenOff) {
                            powerCycleCompleted = true
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )

        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    val didNotRespond = buildList {
        if (!volumeUpPressed) add(stringResource(R.string.buttons_test_volume_up))
        if (!volumeDownPressed) add(stringResource(R.string.buttons_test_volume_down))
        if (!powerCycleCompleted) add(stringResource(R.string.buttons_test_power))
    }
    val workedButtons = buildList {
        if (volumeUpPressed) add(stringResource(R.string.buttons_test_volume_up))
        if (volumeDownPressed) add(stringResource(R.string.buttons_test_volume_down))
        if (powerCycleCompleted) add(stringResource(R.string.buttons_test_power))
    }
    val timeoutSummary = buildList {
        if (didNotRespond.isNotEmpty()) {
            add("These did not respond: ${didNotRespond.joinToString(", ")}.")
        }
        if (workedButtons.isNotEmpty()) {
            add("These worked: ${workedButtons.joinToString(", ")}.")
        }
    }.takeIf { it.isNotEmpty() }?.joinToString("\n")

    ManualTestRunner(
        testId = ManualTestId.BUTTONS,
        immersiveWhenRunning = false,
        timeoutSummary = timeoutSummary,
        onPhaseChanged = { phase ->
            currentPhase = phase
        },
        onFinished = { action ->
            val outcome = when (action) {
                ManualTestFinishAction.PASSED -> ButtonsTestOutcome(
                    volumeUp = PartCheckStatus.PASSED,
                    volumeDown = PartCheckStatus.PASSED,
                    powerButton = PartCheckStatus.PASSED,
                )
                ManualTestFinishAction.FAILED,
                ManualTestFinishAction.CONTINUE_ANYWAY -> ButtonsTestOutcome(
                    volumeUp = if (volumeUpPressed) PartCheckStatus.PASSED else PartCheckStatus.FAILED,
                    volumeDown = if (volumeDownPressed) PartCheckStatus.PASSED else PartCheckStatus.FAILED,
                    powerButton = if (powerCycleCompleted) PartCheckStatus.PASSED else PartCheckStatus.FAILED,
                )
                ManualTestFinishAction.SKIP -> ButtonsTestOutcome(
                    volumeUp = PartCheckStatus.NOT_CHECKED,
                    volumeDown = PartCheckStatus.NOT_CHECKED,
                    powerButton = PartCheckStatus.NOT_CHECKED,
                )
            }
            onResult(outcome)
        },
    ) { runState ->
        LaunchedEffect(runState.attemptId) {
            if (activeAttemptId != runState.attemptId) {
                activeAttemptId = runState.attemptId
                volumeUpPressed = false
                volumeDownPressed = false
                sawScreenOff = false
                powerCycleCompleted = false
            }
        }

        LaunchedEffect(runState.phase, volumeUpPressed, volumeDownPressed, powerCycleCompleted) {
            if (runState.phase == ManualTestPhase.RUNNING &&
                volumeUpPressed &&
                volumeDownPressed &&
                powerCycleCompleted
            ) {
                runState.onPass()
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("buttons_test_tiles"),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ButtonTestTile(
                title = stringResource(R.string.buttons_test_volume_up),
                statusText = if (volumeUpPressed) {
                    stringResource(R.string.buttons_test_done_status)
                } else {
                    stringResource(R.string.buttons_test_press_volume_up)
                },
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                passed = volumeUpPressed,
                testTag = "button_tile_volume_up",
            )

            ButtonTestTile(
                title = stringResource(R.string.buttons_test_volume_down),
                statusText = if (volumeDownPressed) {
                    stringResource(R.string.buttons_test_done_status)
                } else {
                    stringResource(R.string.buttons_test_press_volume_down)
                },
                icon = Icons.Rounded.VolumeDown,
                passed = volumeDownPressed,
                testTag = "button_tile_volume_down",
            )

            ButtonTestTile(
                title = stringResource(R.string.buttons_test_power),
                statusText = when {
                    powerCycleCompleted -> stringResource(R.string.buttons_test_done_status)
                    sawScreenOff -> stringResource(R.string.buttons_test_power_waking)
                    else -> stringResource(R.string.buttons_test_press_power)
                },
                icon = Icons.Rounded.PowerSettingsNew,
                passed = powerCycleCompleted,
                testTag = "button_tile_power",
            )
        }
    }
}

@Composable
private fun ButtonTestTile(
    title: String,
    statusText: String,
    icon: ImageVector,
    passed: Boolean,
    testTag: String,
) {
    val borderStroke = if (passed) {
        BorderStroke(2.dp, PassGreen)
    } else {
        BorderStroke(1.dp, BorderSlate)
    }
    val containerColor = if (passed) {
        PassGreen.copy(alpha = 0.14f)
    } else {
        CardSurface
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 90.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = borderStroke,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(
                        color = if (passed) PassGreen else CardSurface,
                        shape = CircleShape,
                    )
                    .border(
                        width = 1.dp,
                        color = if (passed) PassGreen else BorderSlate,
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = if (passed) Icons.Rounded.Check else icon,
                    contentDescription = null,
                    tint = if (passed) Color.White else TextPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }

            Spacer(modifier = Modifier.width(16.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontSize = 14.sp,
                        fontWeight = if (passed) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = if (passed) PassGreen else TextMuted,
                )
            }
        }
    }
}
