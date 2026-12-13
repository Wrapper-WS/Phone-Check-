package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Replay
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.PassGreen
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.sqrt

@Composable
fun MicrophoneTestScreen(
    onResult: (PartCheckStatus) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val hasMicPermission = remember(context) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
    }

    var currentPhase by remember { mutableStateOf(ManualTestPhase.INTRO) }
    var listenCycleKey by remember { mutableIntStateOf(0) }
    var isListening by remember { mutableStateOf(false) }
    var levelFraction by remember { mutableFloatStateOf(0f) }
    var heardClearVoice by remember { mutableStateOf(false) }
    var noSoundYet by remember { mutableStateOf(false) }
    var skippedNoPermission by remember { mutableStateOf(false) }

    val listenJobRef = remember { arrayOfNulls<Job>(1) }
    val audioRecordRef = remember { arrayOfNulls<AudioRecord>(1) }

    fun stopMicrophone() {
        listenJobRef[0]?.cancel()
        listenJobRef[0] = null
        runCatching {
            val rec = audioRecordRef[0]
            if (rec != null) {
                if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    rec.stop()
                }
                rec.release()
            }
        }
        audioRecordRef[0] = null
        isListening = false
        levelFraction = 0f
    }

    fun startThreeSecondListen(onDetectedVoice: () -> Unit) {
        stopMicrophone()
        if (!hasMicPermission) return
        heardClearVoice = false
        noSoundYet = false
        isListening = true

        listenJobRef[0] = scope.launch {
            val detected = try {
                listenForVoiceInMemory(
                    onRecordCreated = { audioRecordRef[0] = it },
                    onLevelChanged = { level ->
                        levelFraction = level
                    },
                )
            } catch (_: CancellationException) {
                false
            } finally {
                withContext(NonCancellable) {
                    runCatching {
                        val rec = audioRecordRef[0]
                        if (rec != null) {
                            if (rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                                rec.stop()
                            }
                            rec.release()
                        }
                    }
                    audioRecordRef[0] = null
                    isListening = false
                }
            }

            if (detected) {
                heardClearVoice = true
                onDetectedVoice()
            } else if (currentPhase == ManualTestPhase.RUNNING) {
                noSoundYet = true
                levelFraction = 0f
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopMicrophone()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopMicrophone()
        }
    }

    ManualTestRunner(
        testId = ManualTestId.MICROPHONE,
        immersiveWhenRunning = false,
        pauseTimer = !hasMicPermission,
        timeoutSummary = stringResource(R.string.mic_test_failed_summary),
        onPhaseChanged = { phase ->
            currentPhase = phase
            if (phase != ManualTestPhase.RUNNING) {
                stopMicrophone()
            }
        },
        onFinished = { action ->
            stopMicrophone()
            val status = if (skippedNoPermission || !hasMicPermission) {
                when (action) {
                    ManualTestFinishAction.CONTINUE_ANYWAY -> PartCheckStatus.FAILED
                    else -> PartCheckStatus.NOT_CHECKED
                }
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
        if (!hasMicPermission) {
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
                        text = stringResource(R.string.mic_test_permission_skipped),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextMuted,
                    )
                    SecondaryOutlineButton(
                        text = stringResource(R.string.manual_test_skip_cta),
                        onClick = {
                            skippedNoPermission = true
                            onResult(PartCheckStatus.NOT_CHECKED)
                        },
                        testTag = "mic_permission_skip_button",
                    )
                }
            }
        } else {
            LaunchedEffect(runState.attemptId, listenCycleKey) {
                startThreeSecondListen {
                    runState.onPass()
                }
            }

            val animatedLevel by animateFloatAsState(
                targetValue = levelFraction.coerceIn(0f, 1f),
                animationSpec = tween(durationMillis = 80),
                label = "micLevelBar",
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("microphone_test_content"),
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
                            .padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = null,
                                tint = if (heardClearVoice) PassGreen else TealPrimary,
                                modifier = Modifier.size(26.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = when {
                                    isListening -> stringResource(R.string.mic_test_listening)
                                    noSoundYet -> stringResource(R.string.mic_test_retry_prompt)
                                    else -> stringResource(R.string.mic_test_prompt)
                                },
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                            )
                        }

                        Text(
                            text = stringResource(R.string.mic_test_prompt),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextMuted,
                        )

                        LiveSoundBar(
                            level = animatedLevel,
                            highlighted = heardClearVoice || animatedLevel > 0.35f,
                        )

                        if (noSoundYet && !isListening) {
                            OutlinedButton(
                                onClick = { listenCycleKey += 1 },
                                shape = RoundedCornerShape(percent = 50),
                                border = BorderStroke(1.dp, BorderSlate),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("mic_listen_again_button"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Replay,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = stringResource(R.string.mic_test_listen_again),
                                    style = MaterialTheme.typography.labelLarge,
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
private fun LiveSoundBar(
    level: Float,
    highlighted: Boolean,
) {
    val activeColor = if (highlighted) PassGreen else TealPrimary
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .testTag("mic_sound_bar"),
    ) {
        val barCount = 18
        val gap = 8.dp.toPx()
        val totalGaps = gap * (barCount - 1)
        val barWidth = ((size.width - totalGaps) / barCount).coerceAtLeast(4f)
        val maxHeight = size.height
        val minHeight = 8.dp.toPx()

        for (i in 0 until barCount) {
            val threshold = (i + 0.5f) / barCount.toFloat()
            val isLit = level >= threshold * 0.9f
            val shapeBoost = 0.55f + 0.45f * kotlin.math.sin((i.toFloat() / (barCount - 1)) * kotlin.math.PI).toFloat()
            val targetH = if (isLit) {
                (minHeight + (maxHeight - minHeight) * (0.35f + 0.65f * level) * shapeBoost).coerceIn(minHeight, maxHeight)
            } else {
                minHeight + (maxHeight - minHeight) * 0.12f * shapeBoost
            }
            val x = i * (barWidth + gap)
            val y = (maxHeight - targetH) / 2f
            drawRoundRect(
                color = if (isLit) activeColor else TrackNavy,
                topLeft = Offset(x, y),
                size = Size(barWidth, targetH),
                cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
            )
        }
    }
}

@SuppressLint("MissingPermission")
private suspend fun listenForVoiceInMemory(
    onRecordCreated: (AudioRecord?) -> Unit,
    onLevelChanged: (Float) -> Unit,
): Boolean = withContext(Dispatchers.IO) {
    val sampleRate = 16000
    val minBufBytes = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
    )
    if (minBufBytes <= 0) return@withContext false

    val bufferBytes = maxOf(minBufBytes, sampleRate / 5 * 2)
    val recorder = runCatching {
        AudioRecord(
            MediaRecorder.AudioSource.MIC,
            sampleRate,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
            bufferBytes,
        )
    }.getOrNull() ?: return@withContext false

    if (recorder.state != AudioRecord.STATE_INITIALIZED) {
        runCatching { recorder.release() }
        return@withContext false
    }

    onRecordCreated(recorder)
    val samples = ShortArray(bufferBytes / 2)

    try {
        recorder.startRecording()
        val startMs = SystemClock.elapsedRealtime()
        var baselineSum = 0.0
        var baselineCount = 0
        var peakRms = 0.0
        var peakNorm = 0f
        var clearChunks = 0

        while (SystemClock.elapsedRealtime() - startMs < 3000L) {
            currentCoroutineContext().ensureActive()
            val read = recorder.read(samples, 0, samples.size)
            if (read <= 0) continue

            var sumSq = 0.0
            var maxAbs = 0
            for (i in 0 until read) {
                val s = samples[i].toInt()
                val absS = abs(s)
                if (absS > maxAbs) maxAbs = absS
                sumSq += s.toDouble() * s.toDouble()
            }
            // Overwrite in-memory samples immediately so nothing lingers in memory
            samples.fill(0, 0, read)

            val rms = sqrt(sumSq / read.toDouble())
            val norm = ((maxAbs / 12000.0).toFloat()).coerceIn(0f, 1f)
            withContext(Dispatchers.Main) {
                onLevelChanged(norm)
            }

            val elapsed = SystemClock.elapsedRealtime() - startMs
            if (elapsed < 450L) {
                baselineSum += rms
                baselineCount += 1
            } else {
                if (rms > peakRms) peakRms = rms
                if (norm > peakNorm) peakNorm = norm
                val baselineRms = if (baselineCount > 0) baselineSum / baselineCount else 180.0
                val thresholdRms = maxOf(baselineRms * 2.3, 520.0)
                if (rms >= thresholdRms && maxAbs >= 1100) {
                    clearChunks += 1
                    if (clearChunks >= 2) {
                        return@withContext true
                    }
                }
            }
        }

        val finalBaseline = if (baselineCount > 0) baselineSum / baselineCount else 180.0
        peakNorm >= 0.09f && peakRms >= maxOf(finalBaseline * 2.3, 520.0)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Throwable) {
        false
    } finally {
        samples.fill(0)
        withContext(NonCancellable) {
            runCatching {
                if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
                    recorder.stop()
                }
                recorder.release()
            }
            onRecordCreated(null)
        }
    }
}
