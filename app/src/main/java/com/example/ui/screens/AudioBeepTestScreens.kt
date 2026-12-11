package com.example.ui.screens

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Build
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Hearing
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunState
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun SpeakerTestScreen(
    onResult: (PartCheckStatus) -> Unit,
) {
    AudioBeepTestScreen(
        testId = ManualTestId.SPEAKER,
        useEarpieceRoute = false,
        onResult = onResult,
    )
}

@Composable
fun EarpieceTestScreen(
    onResult: (PartCheckStatus) -> Unit,
) {
    AudioBeepTestScreen(
        testId = ManualTestId.EARPIECE,
        useEarpieceRoute = true,
        onResult = onResult,
    )
}

private class SavedAudioState(
    val streamType: Int,
    val originalVolume: Int,
    val originalMode: Int,
    val originalSpeakerphone: Boolean,
)

@Composable
private fun AudioBeepTestScreen(
    testId: ManualTestId,
    useEarpieceRoute: Boolean,
    onResult: (PartCheckStatus) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var currentPhase by remember { mutableStateOf(ManualTestPhase.INTRO) }
    var activeAttemptId by remember { mutableIntStateOf(0) }
    var targetBeepCount by remember(activeAttemptId) { mutableIntStateOf(Random.nextInt(2, 6)) }
    var isPlaying by remember(activeAttemptId) { mutableStateOf(false) }

    val playbackJobRef = remember { arrayOfNulls<Job>(1) }
    val activeTrackRef = remember { arrayOfNulls<AudioTrack>(1) }
    val savedAudioRef = remember { arrayOfNulls<SavedAudioState>(1) }

    fun stopAndRestoreAudio() {
        playbackJobRef[0]?.cancel()
        playbackJobRef[0] = null
        runCatching {
            activeTrackRef[0]?.stop()
            activeTrackRef[0]?.release()
        }
        activeTrackRef[0] = null
        isPlaying = false

        val saved = savedAudioRef[0]
        if (saved != null) {
            savedAudioRef[0] = null
            restoreAudioRoutingAndVolume(context, saved, useEarpieceRoute)
        }
    }

    fun startBeepPlayback(beepCount: Int) {
        stopAndRestoreAudio()
        val saved = prepareAudioRoutingAndVolume(context, useEarpieceRoute)
        savedAudioRef[0] = saved
        isPlaying = true

        playbackJobRef[0] = scope.launch {
            try {
                playGeneratedBeeps(
                    beepCount = beepCount,
                    useEarpieceRoute = useEarpieceRoute,
                    onTrackCreated = { activeTrackRef[0] = it },
                )
            } catch (_: CancellationException) {
                // Expected on exit or replay
            } finally {
                withContext(NonCancellable) {
                    runCatching {
                        activeTrackRef[0]?.stop()
                        activeTrackRef[0]?.release()
                    }
                    activeTrackRef[0] = null
                    isPlaying = false
                }
            }
        }
    }

    // Stop playback and restore user's audio settings on ON_STOP or dispose
    DisposableEffect(lifecycleOwner, currentPhase) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopAndRestoreAudio()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            if (currentPhase != ManualTestPhase.RUNNING) {
                stopAndRestoreAudio()
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopAndRestoreAudio()
        }
    }

    ManualTestRunner(
        testId = testId,
        immersiveWhenRunning = false,
        onPhaseChanged = { phase ->
            currentPhase = phase
            if (phase != ManualTestPhase.RUNNING) {
                stopAndRestoreAudio()
            }
        },
        onFinished = { action ->
            stopAndRestoreAudio()
            val status = when (action) {
                ManualTestFinishAction.PASSED -> PartCheckStatus.PASSED
                ManualTestFinishAction.FAILED,
                ManualTestFinishAction.CONTINUE_ANYWAY -> PartCheckStatus.FAILED
                ManualTestFinishAction.SKIP -> PartCheckStatus.NOT_CHECKED
            }
            onResult(status)
        },
    ) { runState: ManualTestRunState ->
        LaunchedEffect(runState.attemptId) {
            activeAttemptId = runState.attemptId
            val freshCount = Random.nextInt(2, 6)
            targetBeepCount = freshCount
            startBeepPlayback(freshCount)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(if (useEarpieceRoute) "earpiece_test_content" else "speaker_test_content"),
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (useEarpieceRoute) Icons.Rounded.Hearing else Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = null,
                            tint = TealPrimary,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isPlaying) {
                                stringResource(R.string.audio_test_playing_status)
                            } else {
                                stringResource(R.string.audio_test_choose_status)
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                        )
                    }

                    if (useEarpieceRoute) {
                        Text(
                            text = stringResource(R.string.earpiece_test_note),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                    }

                    OutlinedButton(
                        onClick = { startBeepPlayback(targetBeepCount) },
                        shape = RoundedCornerShape(percent = 50),
                        border = BorderStroke(1.dp, BorderSlate),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = TextPrimary),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("audio_play_again_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Replay,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.audio_test_play_again),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.audio_test_prompt),
                style = MaterialTheme.typography.titleLarge,
                color = TextPrimary,
            )

            NumberAnswerGrid(
                numbers = listOf(1, 2, 3, 4, 5, 6),
                onPickNumber = { chosen ->
                    stopAndRestoreAudio()
                    if (chosen == targetBeepCount) {
                        runState.onPass()
                    } else {
                        runState.onFail(null)
                    }
                },
            )

            if (useEarpieceRoute) {
                SecondaryOutlineButton(
                    text = stringResource(R.string.earpiece_test_heard_nothing),
                    onClick = {
                        stopAndRestoreAudio()
                        runState.onFail(null)
                    },
                    testTag = "earpiece_heard_nothing_button",
                )
            }
        }
    }
}

@Composable
fun NumberAnswerGrid(
    numbers: List<Int>,
    onPickNumber: (Int) -> Unit,
) {
    val rows = numbers.chunked(3)
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        rows.forEach { rowNumbers ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowNumbers.forEach { number ->
                    Card(
                        onClick = { onPickNumber(number) },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                        border = BorderStroke(1.dp, BorderSlate),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 64.dp)
                            .testTag("number_answer_$number"),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 18.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = number.toString(),
                                fontFamily = SpaceGroteskFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                color = TextPrimary,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun prepareAudioRoutingAndVolume(
    context: Context,
    useEarpieceRoute: Boolean,
): SavedAudioState? {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
    val streamType = if (useEarpieceRoute) AudioManager.STREAM_VOICE_CALL else AudioManager.STREAM_MUSIC
    val originalVolume = runCatching { audioManager.getStreamVolume(streamType) }.getOrDefault(-1)
    val originalMode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
    @Suppress("DEPRECATION")
    val originalSpeaker = runCatching { audioManager.isSpeakerphoneOn }.getOrDefault(false)

    runCatching {
        if (useEarpieceRoute) {
            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = false
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val earpiece = audioManager.availableCommunicationDevices.firstOrNull {
                    it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                }
                if (earpiece != null) {
                    audioManager.setCommunicationDevice(earpiece)
                }
            }
            if (!audioManager.isVolumeFixed) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                val targetVol = (maxVol * 0.75f).roundToInt().coerceIn(1, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, targetVol, 0)
            }
        } else {
            if (!audioManager.isVolumeFixed) {
                val maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val targetVol = (maxVol * 0.70f).roundToInt().coerceIn(1, maxVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetVol, 0)
            }
        }
    }

    return SavedAudioState(
        streamType = streamType,
        originalVolume = originalVolume,
        originalMode = originalMode,
        originalSpeakerphone = originalSpeaker,
    )
}

private fun restoreAudioRoutingAndVolume(
    context: Context,
    saved: SavedAudioState,
    useEarpieceRoute: Boolean,
) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    runCatching {
        if (saved.originalVolume >= 0 && !audioManager.isVolumeFixed) {
            audioManager.setStreamVolume(saved.streamType, saved.originalVolume, 0)
        }
        if (useEarpieceRoute) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                audioManager.clearCommunicationDevice()
            }
            @Suppress("DEPRECATION")
            audioManager.isSpeakerphoneOn = saved.originalSpeakerphone
            audioManager.mode = saved.originalMode
        }
    }
}

private suspend fun playGeneratedBeeps(
    beepCount: Int,
    useEarpieceRoute: Boolean,
    onTrackCreated: (AudioTrack?) -> Unit,
) = withContext(Dispatchers.Default) {
    val sampleRate = 22050
    val beepDurationMs = 400
    val silenceDurationMs = 260
    val basePitches = if (useEarpieceRoute) {
        listOf(480.0, 560.0, 650.0, 740.0, 830.0)
    } else {
        listOf(520.0, 640.0, 760.0, 880.0, 1020.0)
    }

    val beepSamples = (sampleRate * beepDurationMs) / 1000
    val silenceSamples = (sampleRate * silenceDurationMs) / 1000
    val totalSamples = beepCount * beepSamples + (beepCount - 1).coerceAtLeast(0) * silenceSamples
    val pcm = ShortArray(totalSamples)

    val fadeSamples = (sampleRate * 18) / 1000
    val amplitude = 0.58 * Short.MAX_VALUE
    var offset = 0

    for (b in 0 until beepCount) {
        currentCoroutineContext().ensureActive()
        val freq = basePitches[b % basePitches.size]
        for (i in 0 until beepSamples) {
            val env = when {
                i < fadeSamples -> i.toDouble() / fadeSamples
                i > beepSamples - fadeSamples -> (beepSamples - i).toDouble() / fadeSamples
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            val sample = sin(2.0 * PI * freq * i / sampleRate) * amplitude * env
            pcm[offset + i] = sample.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
        offset += beepSamples
        if (b < beepCount - 1) {
            offset += silenceSamples
        }
    }

    val attributes = if (useEarpieceRoute) {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    } else {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
    }

    val format = AudioFormat.Builder()
        .setSampleRate(sampleRate)
        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
        .build()

    val track = AudioTrack.Builder()
        .setAudioAttributes(attributes)
        .setAudioFormat(format)
        .setTransferMode(AudioTrack.MODE_STATIC)
        .setBufferSizeInBytes(pcm.size * 2)
        .build()

    onTrackCreated(track)
    try {
        track.write(pcm, 0, pcm.size)
        track.play()
        val totalPlayMs = (beepCount * beepDurationMs) + ((beepCount - 1).coerceAtLeast(0) * silenceDurationMs) + 120L
        delay(totalPlayMs)
    } finally {
        withContext(NonCancellable) {
            runCatching {
                track.stop()
                track.release()
            }
            onTrackCreated(null)
        }
    }
}
