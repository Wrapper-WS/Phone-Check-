package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.diagnostic.ScoringCalculator
import com.example.model.PhoneCheckResult
import com.example.model.RawCheckReadings
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.RoundBackButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import java.util.Locale

@Composable
fun HiddenTestNotesScreen(
    readings: RawCheckReadings,
    result: PhoneCheckResult?,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var copied by remember { mutableStateOf(false) }

    val reportText = remember(readings, result) {
        formatRawReadingsReport(readings = readings, result = result)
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RoundBackButton(
                                contentDescriptionText = "Back",
                                onClick = onBack,
                                testTag = "hidden_notes_back_button",
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = "Raw readings",
                                style = MaterialTheme.typography.titleLarge,
                                color = TextPrimary,
                            )
                        }

                        Spacer(modifier = Modifier.height(16.dp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("hidden_notes_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            SelectionContainer {
                                Text(
                                    text = reportText,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = TextPrimary,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp)
                                        .testTag("hidden_notes_body"),
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(20.dp))
                    }

                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PrimaryTealButton(
                            text = if (copied) "Copied" else "Copy",
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Raw readings", reportText))
                                copied = true
                            },
                            testTag = "hidden_notes_copy_button",
                        )
                        if (copied) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Copied to clipboard",
                                style = MaterialTheme.typography.bodySmall,
                                color = TealPrimary,
                            )
                        } else {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Current session diagnostics",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatRawReadingsReport(
    readings: RawCheckReadings,
    result: PhoneCheckResult?,
): String {
    val updatesEval = ScoringCalculator.evaluateUpdates(
        sdkInt = readings.sdkInt,
        securityPatchIso = readings.securityPatchIso,
        currentDate = readings.checkDate,
    )
    val totalMemMb = readings.totalMemoryBytes?.let { it / (1024L * 1024L) }
    val availMemMb = readings.availableMemoryBytes?.let { it / (1024L * 1024L) }
    val freeMemPct = if (readings.totalMemoryBytes != null && readings.totalMemoryBytes > 0L && readings.availableMemoryBytes != null) {
        String.format(Locale.US, "%.1f%%", (readings.availableMemoryBytes * 100.0) / readings.totalMemoryBytes)
    } else {
        "n/a"
    }

    val totalSpaceGb = readings.totalStorageBytes?.let { String.format(Locale.US, "%.2f GB", it / (1024.0 * 1024.0 * 1024.0)) } ?: "n/a"
    val availSpaceGb = readings.availableStorageBytes?.let { String.format(Locale.US, "%.2f GB", it / (1024.0 * 1024.0 * 1024.0)) } ?: "n/a"
    val freeSpacePct = if (readings.totalStorageBytes != null && readings.totalStorageBytes > 0L && readings.availableStorageBytes != null) {
        String.format(Locale.US, "%.1f%%", (readings.availableStorageBytes * 100.0) / readings.totalStorageBytes)
    } else {
        "n/a"
    }

    val slowShareStr = if (readings.totalFrames > 0) {
        val pct = (readings.slowFramesOver24Ms * 100.0) / readings.totalFrames
        String.format(Locale.US, "%d / %d (%.1f%%)", readings.slowFramesOver24Ms, readings.totalFrames, pct)
    } else {
        "not measured"
    }
    val slowest1PctStr = readings.slowest1PctAvgMs?.let { String.format(Locale.US, "%.2f ms", it) } ?: "not measured"

    return buildString {
        appendLine("DATE & ROUTE")
        appendLine("Date: ${readings.checkDate}")
        appendLine("Route: ${readings.route.label}")
        appendLine("Final score: ${result?.totalScore?.toString() ?: "not run"}")
        appendLine("Band: ${result?.band?.label ?: "not run"}")
        appendLine("Advice band: ${result?.adviceBand?.label ?: "not run"}")
        appendLine("Keep phone: ${result?.keepCurrentPhone?.toString() ?: "n/a"}")
        if (result != null && result.appliedHardRules.isNotEmpty()) {
            appendLine("Caps applied: ${result.appliedHardRules.joinToString("; ")}")
        }
        appendLine()

        appendLine("TIMINGS")
        appendLine("Maths median: ${readings.mathsMedianMs?.let { "${it} ms" } ?: "not run"}")
        appendLine("Sort median: ${readings.sortMedianMs?.let { "${it} ms" } ?: "not run"}")
        appendLine("Memory alloc median: ${readings.memoryAllocMedianMs?.let { "${it} ms" } ?: "not run"}")
        appendLine("Storage random 4K (${readings.storageBlockCount} blocks): ${readings.storageBlocksMs?.let { "${it} ms" } ?: "not run"}")
        appendLine("Speed score: ${result?.speedOutcome?.score ?: "n/a"}")
        appendLine("Storage speed score: ${result?.storageSpeedOutcome?.score ?: "n/a"}")
        appendLine()

        appendLine("FRAME FIGURES")
        appendLine("Measured window: ${readings.smoothnessDurationMs} ms")
        appendLine("Frames > 24 ms: $slowShareStr")
        appendLine("Slowest 1% avg: $slowest1PctStr")
        appendLine("Smoothness score: ${result?.smoothnessOutcome?.score ?: "n/a"}")
        appendLine()

        appendLine("MEMORY")
        appendLine("Total: ${totalMemMb?.let { "$it MB" } ?: "n/a"}")
        appendLine("Free: ${availMemMb?.let { "$it MB" } ?: "n/a"} ($freeMemPct)")
        appendLine("Low memory flag: ${readings.lowMemoryFlag}")
        appendLine("Memory score: ${result?.memoryOutcome?.score ?: "n/a"}")
        appendLine()

        appendLine("STORAGE")
        appendLine("Total: $totalSpaceGb")
        appendLine("Free: $availSpaceGb ($freeSpacePct)")
        appendLine("Space score: ${result?.spaceOutcome?.score ?: "n/a"}")
        appendLine()

        appendLine("ANDROID & PATCH")
        appendLine("Version: Android ${readings.androidVersionName} (SDK ${readings.sdkInt})")
        appendLine("Release year: ${updatesEval.releaseYear}")
        appendLine("Android age: ${updatesEval.androidAgeYears} years")
        appendLine("Patch date: ${readings.securityPatchIso ?: "n/a"}")
        appendLine("Patch age: ${updatesEval.patchAgeMonths?.let { "$it months" } ?: "n/a"}")
        appendLine("Updates score: ${result?.updatesOutcome?.score ?: "n/a"}")
        appendLine()

        appendLine("BATTERY")
        appendLine("Level: ${readings.batteryLevelPct?.let { "$it%" } ?: "n/a"}")
        appendLine("Temp: ${readings.batteryTempC?.let { String.format(Locale.US, "%.1f C", it) } ?: "n/a"}")
        appendLine("Health code: ${readings.batteryHealthCode?.toString() ?: "n/a"}")
        appendLine("Cycle count: ${readings.batteryCycleCount?.toString() ?: "n/a"}")
        appendLine("Q1 answer: ${readings.questionAnswers?.batteryLifeAnswer ?: "not answered"}")
        appendLine("Battery score: ${result?.batteryOutcome?.score ?: "n/a"}")
        appendLine()

        appendLine("QUESTIONS & USAGE")
        appendLine("Q1 battery: ${readings.questionAnswers?.batteryLifeAnswer ?: "not answered"}")
        appendLine("Q2 lag: ${readings.questionAnswers?.hangFrequencyAnswer ?: "not answered"}")
        appendLine("Q3 shutdowns: ${readings.questionAnswers?.unexpectedShutdownAnswer ?: "not answered"}")
        appendLine("Q4 heat: ${readings.questionAnswers?.heatAnswer ?: "not answered"}")
        appendLine("Experience score: ${result?.experienceOutcome?.score ?: "n/a"}")
        appendLine("User type: ${readings.userType.label} (usage data=${readings.usedUsageData})")
        appendLine()

        appendLine("PARTS")
        val p = readings.partsReport
        appendLine("Touch screen: ${p.touchScreen.label}")
        appendLine("Power button: ${p.powerButton.label}")
        appendLine("Charging: ${p.charging.label}")
        readings.chargerTypeLabel?.let { appendLine("Connection: $it") }
        readings.chargingSpeedLabel?.let { appendLine("Charging speed: $it") }
        appendLine("Loose port detected: ${readings.loosePortDetected}")
        appendLine("Microphone: ${p.microphone.label}")
        appendLine("Speaker: ${p.speaker.label}")
        appendLine("Earpiece: ${p.earpiece.label}")
        appendLine("Camera (overall): ${p.camera.label}")
        appendLine("Rear camera: ${readings.rearCameraStatus.label}")
        appendLine("Front camera: ${readings.frontCameraStatus.label}")
        appendLine("Volume up: ${p.volumeUpButton.label}")
        appendLine("Volume down: ${p.volumeDownButton.label}")
        appendLine("Torch: ${p.torch.label}")
        appendLine("Vibration: ${p.vibration.label}")
        appendLine("Parts score: ${result?.partsOutcome?.score ?: "Not checked"}")
        appendLine()

        appendLine("SOUND & VIBRATION ATTEMPTS")
        if (readings.manualAttemptLogs.isEmpty()) {
            appendLine("None recorded")
        } else {
            readings.manualAttemptLogs.forEachIndexed { idx, log ->
                val chosenStr = log.chosenCount?.toString() ?: "nothing"
                val outcomeStr = if (log.chosenCount == log.playedCount) "Matched" else "Did not match"
                appendLine("${idx + 1}. ${log.testName}: played ${log.playedCount}, chose $chosenStr ($outcomeStr)")
            }
        }
    }
}
