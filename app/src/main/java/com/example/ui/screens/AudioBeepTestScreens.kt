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
import com.example.diagnostic.CountAnswerResolution
import com.example.diagnostic.CountChallenge
import com.example.diagnostic.TestPatternGenerator
import com.example.model.ManualTestAttemptLog
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunState
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

@Composable
fun SpeakerTestScreen(
    onResult: (PartCheckStatus) -> Unit,
    onAttemptRecorded: (ManualTestAttemptLog) -> Unit = {},
) {
    AudioBeepTestScreen(
        testId = ManualTestId.SPEAKER,
        useEarpieceRoute = false,
        onResult = onResult,
        onAttemptRecorded = onAttemptRecorded,
    )
}

@Composable
fun EarpieceTestScreen(
    onResult: (PartCheckStatus) -> Unit,
    onAttemptRecorded: (ManualTestAttemptLog) -> Unit = {},
) {
    AudioBeepTestScreen(
        testId = ManualTestId.EARPIECE,
        useEarpieceRoute = true,
        onResult = onResult,
        onAttemptRecorded = onAttemptRecorded,
    )
}

private data class SavedAudioState(
    val originalMusicVolume: Int,
    val originalVoiceCallVolume: Int,
    val originalMode: Int,
    val originalSpeakerphone: Boolean,
)

@Composable
private fun AudioBeepTestScreen(
    testId: ManualTestId,
    useEarpieceRoute: Boolean,
    onResult: (PartCheckStatus) -> Unit,
    onAttemptRecorded: (ManualTestAttemptLog) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val roundCounter = remember { AtomicInteger(0) }
    var currentChallenge by remember { mutableStateOf<CountChallenge?>(null) }
    var wrongAnswersInAttempt by remember { mutableIntStateOf(0) }
    var showRetryNotice by remember { mutableStateOf(false) }
    var isPlaying by remember { mutableStateOf(false) }
    var hasEmittedResult by remember { mutableStateOf(false) }

    val playbackJobRef = remember { AtomicReference<Job?>(null) }
    val activeTrackRef = remember { AtomicReference<AudioTrack?>(null) }
    val savedAudioRef = remember { AtomicReference<SavedAudioState?>(null) }

    fun stopPlaybackOnly() {
        playbackJobRef.getAndSet(null)?.cancel()
        val track = activeTrackRef.getAndSet(null)
        if (track != null) {
            runCatching {
                track.stop()
                track.release()
            }
        }
        isPlaying = false
    }

    fun stopAndRestoreAudio() {
        stopPlaybackOnly()
        val saved = savedAudioRef.getAndSet(null)
        if (saved != null) {
            restoreAudioRoutingAndVolume(context, saved)
        }
    }

    fun startBeepPlayback(beepCount: Int) {
        stopPlaybackOnly()
        // Save the user's original volumes & mode once before altering them; never overwrite saved snapshot.
        if (savedAudioRef.get() == null) {
            savedAudioRef.set(captureAudioState(context))
        }
        applyTestAudioRoutingAndVolume(context, useEarpieceRoute)
        isPlaying = true

        playbackJobRef.set(
            scope.launch {
                try {
                    playGeneratedBeeps(
                        beepCount = beepCount,
                        useEarpieceRoute = useEarpieceRoute,
                        onTrackCreated = { activeTrackRef.set(it) },
                    )
                } catch (_: CancellationException) {
                    // Cancelled cleanly when user answers, replays, or leaves
                } finally {
                    withContext(NonCancellable) {
                        val track = activeTrackRef.getAndSet(null)
                        if (track != null) {
                            runCatching {
                                track.stop()
                                track.release()
                            }
                        }
                        isPlaying = false
                    }
                }
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                stopAndRestoreAudio()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            stopAndRestoreAudio()
        }
    }

    val noAnswerSummary = if (useEarpieceRoute) {
        stringResource(R.string.earpiece_test_no_answer_summary)
    } else {
        stringResource(R.string.speaker_test_no_answer_summary)
    }
    val mismatchSummary = if (useEarpieceRoute) {
        stringResource(R.string.earpiece_test_mismatch_summary)
    } else {
        stringResource(R.string.speaker_test_mismatch_summary)
    }
    val heardNothingSummary = if (useEarpieceRoute) {
        stringResource(R.string.earpiece_test_nothing_summary)
    } else {
        stringResource(R.string.speaker_test_nothing_summary)
    }

    ManualTestRunner(
        testId = testId,
        immersiveWhenRunning = false,
        timeoutSummary = noAnswerSummary,
        onPhaseChanged = { phase ->
            if (phase != ManualTestPhase.RUNNING) {
                stopAndRestoreAudio()
            }
        },
        onFinished = { action ->
            stopAndRestoreAudio()
            if (hasEmittedResult) return@ManualTestRunner
            hasEmittedResult = true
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
            val freshCount = TestPatternGenerator.pickCount(minInclusive = 2, maxInclusive = 5)
            val newChallenge = CountChallenge(
                roundId = roundCounter.incrementAndGet(),
                targetCount = freshCount,
            )
            currentChallenge = newChallenge
            wrongAnswersInAttempt = 0
            showRetryNotice = false
            startBeepPlayback(newChallenge.targetCount)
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

                    if (showRetryNotice) {
                        Text(
                            text = stringResource(R.string.audio_test_retry_mismatch),
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                            color = GaugeAmber,
                            modifier = Modifier.testTag("audio_retry_notice"),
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
                        onClick = {
                            val active = currentChallenge ?: return@OutlinedButton
                            startBeepPlayback(active.targetCount)
                        },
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
                            testName = testId.title,
                            playedCount = challengeSnapshot.targetCount,
                            chosenCount = chosen,
                        ),
                    )

                    when (resolution) {
                        CountAnswerResolution.PASS -> {
                            stopAndRestoreAudio()
                            runState.onPass()
                        }
                        CountAnswerResolution.RETRY_WITH_NEW_COUNT -> {
                            wrongAnswersInAttempt += 1
                            showRetryNotice = true
                            val nextCount = TestPatternGenerator.pickCount(
                                minInclusive = 2,
                                maxInclusive = 5,
                                exclude = challengeSnapshot.targetCount,
                            )
                            val nextChallenge = CountChallenge(
                                roundId = roundCounter.incrementAndGet(),
                                targetCount = nextCount,
                            )
                            currentChallenge = nextChallenge
                            startBeepPlayback(nextChallenge.targetCount)
                        }
                        CountAnswerResolution.FAIL -> {
                            stopAndRestoreAudio()
                            runState.onFail(mismatchSummary)
                        }
                        CountAnswerResolution.IGNORE_STALE -> Unit
                    }
                },
            )

            SecondaryOutlineButton(
                text = stringResource(
                    if (useEarpieceRoute) R.string.earpiece_test_heard_nothing else R.string.speaker_test_heard_nothing,
                ),
                onClick = {
                    val challengeSnapshot = currentChallenge
                    if (challengeSnapshot != null) {
                        onAttemptRecorded(
                            ManualTestAttemptLog(
                                testName = testId.title,
                                playedCount = challengeSnapshot.targetCount,
                                chosenCount = null,
                            ),
                        )
                    }
                    stopAndRestoreAudio()
                    runState.onFail(heardNothingSummary)
                },
                testTag = if (useEarpieceRoute) "earpiece_heard_nothing_button" else "speaker_heard_nothing_button",
            )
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

private fun captureAudioState(context: Context): SavedAudioState? {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
    val musicVol = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_MUSIC) }.getOrDefault(-1)
    val voiceVol = runCatching { audioManager.getStreamVolume(AudioManager.STREAM_VOICE_CALL) }.getOrDefault(-1)
    val mode = runCatching { audioManager.mode }.getOrDefault(AudioManager.MODE_NORMAL)
    @Suppress("DEPRECATION")
    val speaker = runCatching { audioManager.isSpeakerphoneOn }.getOrDefault(false)
    return SavedAudioState(
        originalMusicVolume = musicVol,
        originalVoiceCallVolume = voiceVol,
        originalMode = mode,
        originalSpeakerphone = speaker,
    )
}

private fun applyTestAudioRoutingAndVolume(
    context: Context,
    useEarpieceRoute: Boolean,
) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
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
                val maxVoiceVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_VOICE_CALL)
                if (maxVoiceVol > 0) {
                    audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, maxVoiceVol, 0)
                }
            }
        } else {
            if (!audioManager.isVolumeFixed) {
                val maxMusicVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                val targetMusicVol = (maxMusicVol * 0.70f).roundToInt().coerceIn(1, maxMusicVol)
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, targetMusicVol, 0)
            }
        }
    }
}

private fun restoreAudioRoutingAndVolume(
    context: Context,
    saved: SavedAudioState,
) {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
    runCatching {
        if (!audioManager.isVolumeFixed) {
            if (saved.originalMusicVolume >= 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, saved.originalMusicVolume, 0)
            }
            if (saved.originalVoiceCallVolume >= 0) {
                audioManager.setStreamVolume(AudioManager.STREAM_VOICE_CALL, saved.originalVoiceCallVolume, 0)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            audioManager.clearCommunicationDevice()
        }
        @Suppress("DEPRECATION")
        audioManager.isSpeakerphoneOn = saved.originalSpeakerphone
        audioManager.mode = saved.originalMode
    }
}

private suspend fun playGeneratedBeeps(
    beepCount: Int,
    useEarpieceRoute: Boolean,
    onTrackCreated: (AudioTrack?) -> Unit,
) = withContext(Dispatchers.Default) {
    val generated = TestPatternGenerator.generateBeepPcm(beepCount)
    val pcm = generated.pcmSamples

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
        .setSampleRate(generated.sampleRateHz)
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
        delay(generated.totalDurationMs + 100L)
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
