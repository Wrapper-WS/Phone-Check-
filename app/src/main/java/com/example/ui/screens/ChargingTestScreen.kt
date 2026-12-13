package com.example.ui.screens

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.SystemClock
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Power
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.diagnostic.ScoringCalculator
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunner
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy
import kotlinx.coroutines.delay

data class ChargingTestOutcome(
    val status: PartCheckStatus,
    val chargerTypeLabel: String? = null,
    val chargingSpeedLabel: String? = null,
    val loosePort: Boolean = false,
)

private const val WIGGLE_WATCH_DURATION_MS = 8000L

@Composable
fun ChargingTestScreen(
    onResult: (ChargingTestOutcome) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var currentPhase by remember { mutableStateOf(ManualTestPhase.INTRO) }
    var activeAttemptId by remember { mutableIntStateOf(0) }

    var isWatchingConnected by remember(activeAttemptId) { mutableStateOf(false) }
    var watchRemainingMs by remember(activeAttemptId) { mutableLongStateOf(WIGGLE_WATCH_DURATION_MS) }
    var chargerTypeLabel by remember(activeAttemptId) { mutableStateOf<String?>(null) }
    var chargingSpeedLabel by remember(activeAttemptId) { mutableStateOf("Could not tell") }
    var loosePortDetected by remember(activeAttemptId) { mutableStateOf(false) }
    var sawDropDuringWatch by remember(activeAttemptId) { mutableStateOf(false) }
    var hasEmittedTerminal by remember { mutableStateOf(false) }

    fun readBatterySnapshot(): Pair<Int, Int?> {
        val intent = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull()
        val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val rawCurrent = runCatching {
            bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW)
        }.getOrNull()
        return plugged to rawCurrent
    }

    var latestPlugged by remember { mutableIntStateOf(0) }
    val currentSamples = remember(activeAttemptId) { mutableListOf<Int>() }

    // Listen to battery broadcasts while screen is running
    DisposableEffect(context, currentPhase, activeAttemptId) {
        if (currentPhase != ManualTestPhase.RUNNING) {
            return@DisposableEffect onDispose {}
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                val plugged = intent?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: return
                latestPlugged = plugged
            }
        }
        val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
        runCatching {
            ContextCompat.registerReceiver(
                context,
                receiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
        }
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                isWatchingConnected = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val noChargerSummary = stringResource(R.string.charging_test_no_charger_summary)
    val loosePortSummary = stringResource(R.string.charging_test_loose_port_summary)
    val connectedCableLabel = stringResource(R.string.charging_test_connected_cable)
    val connectedWirelessLabel = stringResource(R.string.charging_test_connected_wireless)

    ManualTestRunner(
        testId = ManualTestId.CHARGING,
        immersiveWhenRunning = false,
        pauseTimer = isWatchingConnected,
        timeoutSummary = noChargerSummary,
        onPhaseChanged = { phase ->
            currentPhase = phase
            if (phase != ManualTestPhase.RUNNING) {
                isWatchingConnected = false
            }
        },
        onFinished = { action ->
            if (hasEmittedTerminal) return@ManualTestRunner
            hasEmittedTerminal = true
            val status = when (action) {
                ManualTestFinishAction.PASSED -> PartCheckStatus.PASSED
                ManualTestFinishAction.FAILED -> PartCheckStatus.FAILED
                ManualTestFinishAction.CONTINUE_ANYWAY -> PartCheckStatus.FAILED
                ManualTestFinishAction.SKIP -> PartCheckStatus.NOT_CHECKED
            }
            onResult(
                ChargingTestOutcome(
                    status = status,
                    chargerTypeLabel = chargerTypeLabel,
                    chargingSpeedLabel = if (chargerTypeLabel != null) chargingSpeedLabel else null,
                    loosePort = loosePortDetected,
                ),
            )
        },
    ) { runState ->

        LaunchedEffect(runState.attemptId) {
            activeAttemptId = runState.attemptId
            isWatchingConnected = false
            watchRemainingMs = WIGGLE_WATCH_DURATION_MS
            chargerTypeLabel = null
            chargingSpeedLabel = "Could not tell"
            loosePortDetected = false
            sawDropDuringWatch = false
            currentSamples.clear()
        }

        // Poll battery state every 120ms while RUNNING so brief port drops and current updates are caught cleanly
        LaunchedEffect(runState.attemptId, currentPhase) {
            if (currentPhase != ManualTestPhase.RUNNING) return@LaunchedEffect

            var watchLastTick = SystemClock.elapsedRealtime()
            while (currentPhase == ManualTestPhase.RUNNING && !loosePortDetected) {
                val (polledPlugged, rawCurrent) = readBatterySnapshot()
                val plugged = if (latestPlugged != 0) latestPlugged else polledPlugged
                latestPlugged = polledPlugged

                if (!isWatchingConnected) {
                    if (plugged != 0) {
                        chargerTypeLabel = mapConnectionLabel(
                            plugged = plugged,
                            cableLabel = connectedCableLabel,
                            wirelessLabel = connectedWirelessLabel,
                        )
                        ScoringCalculator.normalizeChargingMilliamps(rawCurrent)?.let { ma ->
                            currentSamples.add(ma)
                            chargingSpeedLabel = ScoringCalculator.classifyChargingSpeed(medianInt(currentSamples))
                        }
                        isWatchingConnected = true
                        sawDropDuringWatch = false
                        watchRemainingMs = WIGGLE_WATCH_DURATION_MS
                        watchLastTick = SystemClock.elapsedRealtime()
                    }
                } else {
                    val now = SystemClock.elapsedRealtime()
                    val delta = (now - watchLastTick).coerceAtLeast(0L)
                    watchLastTick = now

                    if (plugged == 0) {
                        sawDropDuringWatch = true
                    } else {
                        chargerTypeLabel = mapConnectionLabel(
                            plugged = plugged,
                            cableLabel = connectedCableLabel,
                            wirelessLabel = connectedWirelessLabel,
                        )
                        if (sawDropDuringWatch) {
                            loosePortDetected = true
                            runState.onFail(loosePortSummary)
                            break
                        }
                        ScoringCalculator.normalizeChargingMilliamps(rawCurrent)?.let { ma ->
                            currentSamples.add(ma)
                            chargingSpeedLabel = ScoringCalculator.classifyChargingSpeed(medianInt(currentSamples))
                        }
                    }

                    val nextRemaining = (watchRemainingMs - delta).coerceAtLeast(0L)
                    watchRemainingMs = nextRemaining
                    if (nextRemaining <= 0L) {
                        if (sawDropDuringWatch) {
                            // Unplugged completely and stayed unplugged; go back to waiting state
                            isWatchingConnected = false
                            sawDropDuringWatch = false
                            watchRemainingMs = WIGGLE_WATCH_DURATION_MS
                        } else {
                            runState.onPass()
                            break
                        }
                    }
                }

                delay(120L)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("charging_test_content"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            if (!isWatchingConnected) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardSurface),
                    border = BorderStroke(1.dp, BorderSlate),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Power,
                                contentDescription = null,
                                tint = TealPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = stringResource(R.string.charging_test_waiting),
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                        }
                        Text(
                            text = stringResource(R.string.charging_test_waiting_hint),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextMuted,
                        )
                    }
                }
            } else {
                val watchSecondsLeft = ((watchRemainingMs + 999L) / 1000L).toInt().coerceIn(0, 8)
                val watchFraction = (1f - (watchRemainingMs.toFloat() / WIGGLE_WATCH_DURATION_MS.toFloat())).coerceIn(0f, 1f)

                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = CardSurface),
                    border = BorderStroke(1.dp, if (sawDropDuringWatch) GaugeAmber else TealPrimary.copy(alpha = 0.6f)),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.BatteryChargingFull,
                                    contentDescription = null,
                                    tint = if (sawDropDuringWatch) GaugeAmber else TealPrimary,
                                    modifier = Modifier.size(26.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text(
                                    text = stringResource(R.string.charging_test_watching_seconds, watchSecondsLeft),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (sawDropDuringWatch) GaugeAmber else TealPrimary,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(percent = 50))
                                .clip(RoundedCornerShape(percent = 50)),
                        ) {
                            androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
                                drawRect(color = TrackNavy)
                                drawRect(
                                    color = if (sawDropDuringWatch) GaugeAmber else TealPrimary,
                                    size = size.copy(width = size.width * watchFraction),
                                )
                            }
                        }

                        Text(
                            text = chargerTypeLabel ?: connectedCableLabel,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            color = TextPrimary,
                            modifier = Modifier.testTag("charging_connection_value"),
                        )

                        ChargingInfoRow(
                            label = stringResource(R.string.charging_test_speed_label),
                            value = chargingSpeedLabel,
                            testTag = "charging_speed_value",
                        )

                        Text(
                            text = stringResource(R.string.charging_test_speed_note),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextMuted,
                        )

                        Text(
                            text = stringResource(R.string.charging_test_wiggle_message),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChargingInfoRow(
    label: String,
    value: String,
    testTag: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = TextMuted,
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = TextPrimary,
            modifier = Modifier.testTag(testTag),
        )
    }
}

private fun mapConnectionLabel(
    plugged: Int,
    cableLabel: String,
    wirelessLabel: String,
): String = if ((plugged and BatteryManager.BATTERY_PLUGGED_WIRELESS) != 0) {
    wirelessLabel
} else {
    cableLabel
}

private fun medianInt(values: List<Int>): Int? {
    if (values.isEmpty()) return null
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) {
        sorted[mid]
    } else {
        (sorted[mid - 1] + sorted[mid]) / 2
    }
}
