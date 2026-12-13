package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.SystemClock
import android.util.Size
import android.view.ViewGroup
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.model.ManualTestId
import com.example.model.PartCheckStatus
import com.example.ui.components.ManualTestFinishAction
import com.example.ui.components.ManualTestPhase
import com.example.ui.components.ManualTestRunner
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.delay
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference

data class CameraTorchTestOutcome(
    val rearCamera: PartCheckStatus,
    val frontCamera: PartCheckStatus,
    val torch: PartCheckStatus,
) {
    val combinedCamera: PartCheckStatus
        get() = when {
            rearCamera == PartCheckStatus.FAILED || frontCamera == PartCheckStatus.FAILED -> PartCheckStatus.FAILED
            rearCamera == PartCheckStatus.PASSED || frontCamera == PartCheckStatus.PASSED -> PartCheckStatus.PASSED
            else -> PartCheckStatus.NOT_CHECKED
        }
}

private enum class CameraTorchSubStep {
    REAR_LIVE,
    REAR_ASK,
    SWITCHING_TO_FRONT,
    FRONT_LIVE,
    FRONT_ASK,
    PREPARING_TORCH,
    TORCH_ON,
    TORCH_ASK,
    COMPLETE,
}

private data class DeviceCameraCapabilities(
    val hasRearCamera: Boolean,
    val hasFrontCamera: Boolean,
    val torchCameraId: String?,
)

private const val LIVE_PREVIEW_SECONDS = 6
private const val STARTUP_FRAME_TIMEOUT_MS = 4000L
private const val STREAM_STALL_TIMEOUT_MS = 3000L
private const val CAMERA_CLOSE_COOLDOWN_MS = 500L

@Composable
fun CameraTorchTestScreen(
    onResult: (CameraTorchTestOutcome) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val cameraManager = remember(context) {
        runCatching { context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager }.getOrNull()
    }
    val capabilities = remember(cameraManager) { discoverCameraCapabilities(cameraManager) }
    val hasCameraPermission = remember(context) {
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED
    }

    // Create PreviewView once for the whole screen using lightweight COMPATIBLE (TextureView) mode.
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    var currentPhase by remember { mutableStateOf(ManualTestPhase.INTRO) }
    var activeAttemptId by remember { mutableIntStateOf(0) }
    var subStep by remember(activeAttemptId) {
        mutableStateOf(
            initialSubStep(
                capabilities = capabilities,
                hasCameraPermission = hasCameraPermission,
            ),
        )
    }
    var rearStatus by remember(activeAttemptId) { mutableStateOf(PartCheckStatus.NOT_CHECKED) }
    var frontStatus by remember(activeAttemptId) { mutableStateOf(PartCheckStatus.NOT_CHECKED) }
    var torchStatus by remember(activeAttemptId) { mutableStateOf(PartCheckStatus.NOT_CHECKED) }
    var torchCountdownSec by remember(activeAttemptId) { mutableIntStateOf(3) }
    var hasEmittedResult by remember { mutableStateOf(false) }

    val activeTorchIdRef = remember { AtomicReference<String?>(null) }
    val cameraProviderRef = remember { AtomicReference<ProcessCameraProvider?>(null) }
    val analysisExecutorRef = remember { AtomicReference<ExecutorService?>(null) }
    val backgroundInterruptedRef = remember(activeAttemptId) { AtomicBoolean(false) }

    fun releaseCameraHardware() {
        runCatching { cameraProviderRef.get()?.unbindAll() }
        runCatching { analysisExecutorRef.getAndSet(null)?.shutdownNow() }
    }

    fun releaseTorchHardware() {
        val id = activeTorchIdRef.getAndSet(null)
        if (id != null && cameraManager != null) {
            runCatching { cameraManager.setTorchMode(id, false) }
        }
    }

    fun releaseAllHardware() {
        releaseCameraHardware()
        releaseTorchHardware()
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                backgroundInterruptedRef.set(true)
                releaseAllHardware()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releaseAllHardware()
        }
    }

    val isHardwareCaptureBusy = subStep == CameraTorchSubStep.REAR_LIVE ||
        subStep == CameraTorchSubStep.SWITCHING_TO_FRONT ||
        subStep == CameraTorchSubStep.FRONT_LIVE ||
        subStep == CameraTorchSubStep.PREPARING_TORCH ||
        subStep == CameraTorchSubStep.TORCH_ON

    fun nextAfterRear(): CameraTorchSubStep = when {
        hasCameraPermission && capabilities.hasFrontCamera -> CameraTorchSubStep.SWITCHING_TO_FRONT
        capabilities.torchCameraId != null -> CameraTorchSubStep.PREPARING_TORCH
        else -> CameraTorchSubStep.COMPLETE
    }

    fun nextAfterFront(): CameraTorchSubStep = when {
        capabilities.torchCameraId != null -> CameraTorchSubStep.PREPARING_TORCH
        else -> CameraTorchSubStep.COMPLETE
    }

    val rearFailedSummary = stringResource(R.string.camera_test_rear_failed_summary)
    val frontFailedSummary = stringResource(R.string.camera_test_front_failed_summary)
    val torchFailedSummary = stringResource(R.string.camera_test_torch_failed_summary)
    val cameraStoppedSummary = stringResource(R.string.camera_test_stopped_summary)

    fun buildFailureSummary(includeActiveSubStep: Boolean): String? {
        val lines = buildList {
            if (rearStatus == PartCheckStatus.FAILED ||
                (includeActiveSubStep && (subStep == CameraTorchSubStep.REAR_LIVE || subStep == CameraTorchSubStep.REAR_ASK))
            ) {
                add(rearFailedSummary)
            }
            if (frontStatus == PartCheckStatus.FAILED ||
                (includeActiveSubStep && (subStep == CameraTorchSubStep.FRONT_LIVE || subStep == CameraTorchSubStep.FRONT_ASK))
            ) {
                add(frontFailedSummary)
            }
            if (torchStatus == PartCheckStatus.FAILED ||
                (includeActiveSubStep && (subStep == CameraTorchSubStep.TORCH_ON || subStep == CameraTorchSubStep.TORCH_ASK))
            ) {
                add(torchFailedSummary)
            }
        }
        return lines.takeIf { it.isNotEmpty() }?.joinToString("\n")
    }

    ManualTestRunner(
        testId = ManualTestId.CAMERA_AND_TORCH,
        immersiveWhenRunning = false,
        pauseTimer = isHardwareCaptureBusy || subStep == CameraTorchSubStep.COMPLETE,
        timeoutSummary = buildFailureSummary(includeActiveSubStep = true),
        onPhaseChanged = { phase ->
            currentPhase = phase
            if (phase != ManualTestPhase.RUNNING) {
                releaseAllHardware()
            }
        },
        onFinished = { action ->
            releaseAllHardware()
            if (hasEmittedResult) return@ManualTestRunner
            hasEmittedResult = true

            val outcome = when (action) {
                ManualTestFinishAction.PASSED,
                ManualTestFinishAction.FAILED -> CameraTorchTestOutcome(
                    rearCamera = rearStatus,
                    frontCamera = frontStatus,
                    torch = torchStatus,
                )
                ManualTestFinishAction.CONTINUE_ANYWAY -> {
                    val finalRear = if (
                        (subStep == CameraTorchSubStep.REAR_LIVE || subStep == CameraTorchSubStep.REAR_ASK) &&
                        rearStatus == PartCheckStatus.NOT_CHECKED
                    ) {
                        PartCheckStatus.FAILED
                    } else {
                        rearStatus
                    }
                    val finalFront = if (
                        (subStep == CameraTorchSubStep.FRONT_LIVE || subStep == CameraTorchSubStep.FRONT_ASK) &&
                        frontStatus == PartCheckStatus.NOT_CHECKED
                    ) {
                        PartCheckStatus.FAILED
                    } else {
                        frontStatus
                    }
                    val finalTorch = if (
                        (subStep == CameraTorchSubStep.TORCH_ON || subStep == CameraTorchSubStep.TORCH_ASK) &&
                        torchStatus == PartCheckStatus.NOT_CHECKED
                    ) {
                        PartCheckStatus.FAILED
                    } else {
                        torchStatus
                    }
                    CameraTorchTestOutcome(finalRear, finalFront, finalTorch)
                }
                ManualTestFinishAction.SKIP -> CameraTorchTestOutcome(
                    rearCamera = PartCheckStatus.NOT_CHECKED,
                    frontCamera = PartCheckStatus.NOT_CHECKED,
                    torch = PartCheckStatus.NOT_CHECKED,
                )
            }
            onResult(outcome)
        },
    ) { runState ->
        LaunchedEffect(runState.attemptId) {
            releaseAllHardware()
            activeAttemptId = runState.attemptId
            backgroundInterruptedRef.set(false)
            rearStatus = PartCheckStatus.NOT_CHECKED
            frontStatus = PartCheckStatus.NOT_CHECKED
            torchStatus = PartCheckStatus.NOT_CHECKED
            torchCountdownSec = 3
            subStep = initialSubStep(capabilities, hasCameraPermission)
        }

        // Complete Test 8 once all sub-steps are resolved
        LaunchedEffect(subStep, currentPhase, activeAttemptId) {
            if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.COMPLETE) {
                releaseAllHardware()
                val outcome = CameraTorchTestOutcome(rearStatus, frontStatus, torchStatus)
                if (outcome.combinedCamera == PartCheckStatus.FAILED || outcome.torch == PartCheckStatus.FAILED) {
                    runState.onFail(buildFailureSummary(includeActiveSubStep = false))
                } else if (outcome.combinedCamera == PartCheckStatus.PASSED || outcome.torch == PartCheckStatus.PASSED) {
                    runState.onPass()
                } else if (!hasEmittedResult) {
                    hasEmittedResult = true
                    onResult(outcome)
                }
            }
        }

        // Wait cleanly after unbinding rear camera before binding front camera
        LaunchedEffect(subStep, currentPhase, activeAttemptId) {
            if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.SWITCHING_TO_FRONT) {
                releaseAllHardware()
                delay(CAMERA_CLOSE_COOLDOWN_MS)
                if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.SWITCHING_TO_FRONT) {
                    subStep = CameraTorchSubStep.FRONT_LIVE
                }
            }
        }

        // Wait cleanly after unbinding cameras before turning on the torch
        LaunchedEffect(subStep, currentPhase, activeAttemptId) {
            if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.PREPARING_TORCH) {
                releaseAllHardware()
                delay(CAMERA_CLOSE_COOLDOWN_MS)
                if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.PREPARING_TORCH) {
                    subStep = CameraTorchSubStep.TORCH_ON
                }
            }
        }

        // Handle 3-second Torch ON window strictly after all cameras are closed
        LaunchedEffect(subStep, currentPhase, activeAttemptId) {
            if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.TORCH_ON) {
                releaseCameraHardware()
                val torchId = capabilities.torchCameraId
                if (torchId == null || cameraManager == null) {
                    torchStatus = PartCheckStatus.NOT_CHECKED
                    subStep = CameraTorchSubStep.COMPLETE
                    return@LaunchedEffect
                }

                val turnedOn = runCatching {
                    activeTorchIdRef.set(torchId)
                    cameraManager.setTorchMode(torchId, true)
                    true
                }.getOrDefault(false)

                if (!turnedOn) {
                    releaseTorchHardware()
                    torchStatus = PartCheckStatus.FAILED
                    subStep = CameraTorchSubStep.COMPLETE
                    return@LaunchedEffect
                }

                for (sec in 3 downTo 1) {
                    if (backgroundInterruptedRef.get()) {
                        releaseTorchHardware()
                        torchStatus = PartCheckStatus.FAILED
                        runState.onFail(torchFailedSummary)
                        return@LaunchedEffect
                    }
                    torchCountdownSec = sec
                    delay(1000L)
                }

                releaseTorchHardware()
                subStep = CameraTorchSubStep.TORCH_ASK
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .testTag("camera_torch_test_content"),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (subStep) {
                CameraTorchSubStep.REAR_LIVE,
                CameraTorchSubStep.FRONT_LIVE -> {
                    val isRear = subStep == CameraTorchSubStep.REAR_LIVE
                    val lensFacing = if (isRear) {
                        CameraSelector.LENS_FACING_BACK
                    } else {
                        CameraSelector.LENS_FACING_FRONT
                    }
                    val title = if (isRear) {
                        stringResource(R.string.camera_test_rear_title)
                    } else {
                        stringResource(R.string.camera_test_front_title)
                    }

                    key(lensFacing, activeAttemptId) {
                        CameraLiveStepCard(
                            lensFacing = lensFacing,
                            attemptId = activeAttemptId,
                            previewView = previewView,
                            title = title,
                            cameraProviderRef = cameraProviderRef,
                            analysisExecutorRef = analysisExecutorRef,
                            backgroundInterruptedRef = backgroundInterruptedRef,
                            onStalled = {
                                releaseAllHardware()
                                if (isRear) {
                                    rearStatus = PartCheckStatus.FAILED
                                } else {
                                    frontStatus = PartCheckStatus.FAILED
                                }
                                runState.onFail(cameraStoppedSummary)
                            },
                            onCompleted = {
                                releaseCameraHardware()
                                subStep = if (isRear) {
                                    CameraTorchSubStep.REAR_ASK
                                } else {
                                    CameraTorchSubStep.FRONT_ASK
                                }
                            },
                        )
                    }
                }

                CameraTorchSubStep.SWITCHING_TO_FRONT -> {
                    SwitchingPartCard(
                        title = stringResource(R.string.camera_test_front_title),
                        isCameraIcon = true,
                    )
                }

                CameraTorchSubStep.PREPARING_TORCH -> {
                    SwitchingPartCard(
                        title = stringResource(R.string.camera_test_torch_title),
                        isCameraIcon = false,
                    )
                }

                CameraTorchSubStep.REAR_ASK -> {
                    YesNoQuestionCard(
                        title = stringResource(R.string.camera_test_rear_title),
                        question = stringResource(R.string.camera_test_clear_question),
                        isCameraIcon = true,
                        onYes = {
                            releaseAllHardware()
                            rearStatus = PartCheckStatus.PASSED
                            subStep = nextAfterRear()
                        },
                        onNo = {
                            releaseAllHardware()
                            rearStatus = PartCheckStatus.FAILED
                            subStep = nextAfterRear()
                        },
                    )
                }

                CameraTorchSubStep.FRONT_ASK -> {
                    YesNoQuestionCard(
                        title = stringResource(R.string.camera_test_front_title),
                        question = stringResource(R.string.camera_test_clear_question),
                        isCameraIcon = true,
                        onYes = {
                            releaseAllHardware()
                            frontStatus = PartCheckStatus.PASSED
                            subStep = nextAfterFront()
                        },
                        onNo = {
                            releaseAllHardware()
                            frontStatus = PartCheckStatus.FAILED
                            subStep = nextAfterFront()
                        },
                    )
                }

                CameraTorchSubStep.TORCH_ON -> {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = CardSurface),
                        border = BorderStroke(1.dp, TealPrimary.copy(alpha = 0.6f)),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Rounded.FlashlightOn,
                                    contentDescription = null,
                                    tint = GaugeAmber,
                                    modifier = Modifier.size(26.dp),
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = stringResource(R.string.camera_test_torch_title),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = TextPrimary,
                                )
                            }
                            if (!hasCameraPermission) {
                                Text(
                                    text = stringResource(R.string.camera_test_permission_skipped),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = TextMuted,
                                )
                            }
                            Text(
                                text = stringResource(R.string.camera_test_torch_on_status, torchCountdownSec),
                                style = MaterialTheme.typography.bodyLarge,
                                color = TealPrimary,
                            )
                        }
                    }
                }

                CameraTorchSubStep.TORCH_ASK -> {
                    YesNoQuestionCard(
                        title = stringResource(R.string.camera_test_torch_title),
                        question = stringResource(R.string.camera_test_torch_question),
                        isCameraIcon = false,
                        onYes = {
                            releaseAllHardware()
                            torchStatus = PartCheckStatus.PASSED
                            subStep = CameraTorchSubStep.COMPLETE
                        },
                        onNo = {
                            releaseAllHardware()
                            torchStatus = PartCheckStatus.FAILED
                            subStep = CameraTorchSubStep.COMPLETE
                        },
                    )
                }

                CameraTorchSubStep.COMPLETE -> Unit
            }
        }
    }
}

@Composable
private fun CameraLiveStepCard(
    lensFacing: Int,
    attemptId: Int,
    previewView: PreviewView,
    title: String,
    cameraProviderRef: AtomicReference<ProcessCameraProvider?>,
    analysisExecutorRef: AtomicReference<ExecutorService?>,
    backgroundInterruptedRef: AtomicBoolean,
    onStalled: () -> Unit,
    onCompleted: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isFront = lensFacing == CameraSelector.LENS_FACING_FRONT

    // Countdown state is read ONLY by CameraLiveCountdownLabel so ticks never recompose the PreviewView.
    val secondsLeftState = remember(lensFacing, attemptId) { mutableIntStateOf(LIVE_PREVIEW_SECONDS) }

    val frameCount = remember(lensFacing, attemptId) { AtomicLong(0L) }
    val lastFrameAtMs = remember(lensFacing, attemptId) { AtomicLong(0L) }
    val isStreaming = remember(lensFacing, attemptId) { AtomicBoolean(false) }
    val hasImageAnalysisBound = remember(lensFacing, attemptId) { AtomicBoolean(true) }
    val hardwareError = remember(lensFacing, attemptId) { AtomicBoolean(false) }
    val bindFailed = remember(lensFacing, attemptId) { AtomicBoolean(false) }
    val hasFinishedStep = remember(lensFacing, attemptId) { AtomicBoolean(false) }

    // Bind CameraX once per active lens and attempt; unbind and shut down executor in onDispose.
    DisposableEffect(lensFacing, attemptId) {
        var disposed = false
        var localAnalysis: ImageAnalysis? = null
        var localProvider: ProcessCameraProvider? = null
        var localCamera: Camera? = null

        val executor = Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "PhoneCheckCamWatch").apply { isDaemon = true }
        }
        analysisExecutorRef.getAndSet(executor)?.shutdownNow()

        val streamObserver = Observer<PreviewView.StreamState> { state ->
            if (!disposed && state == PreviewView.StreamState.STREAMING) {
                isStreaming.set(true)
                lastFrameAtMs.compareAndSet(0L, SystemClock.elapsedRealtime())
            }
        }
        val cameraStateObserver = Observer<CameraState> { state ->
            if (!disposed && state.error != null) {
                hardwareError.set(true)
            }
        }
        previewView.previewStreamState.observe(lifecycleOwner, streamObserver)

        val providerFuture = ProcessCameraProvider.getInstance(context)
        providerFuture.addListener(
            {
                if (disposed || lifecycleOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) {
                    runCatching { providerFuture.get().unbindAll() }
                    runCatching { executor.shutdownNow() }
                    return@addListener
                }

                val provider = runCatching { providerFuture.get() }.getOrNull()
                if (provider == null) {
                    bindFailed.set(true)
                    return@addListener
                }
                localProvider = provider
                cameraProviderRef.set(provider)

                val selector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                val hasCamera = runCatching { provider.hasCamera(selector) }.getOrDefault(false)
                if (!hasCamera) {
                    bindFailed.set(true)
                    return@addListener
                }

                val previewResolution = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(640, 480),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        ),
                    )
                    .build()

                val preview = Preview.Builder()
                    .setResolutionSelector(previewResolution)
                    .build()
                    .also { it.surfaceProvider = previewView.surfaceProvider }

                val analysisResolution = ResolutionSelector.Builder()
                    .setResolutionStrategy(
                        ResolutionStrategy(
                            Size(320, 240),
                            ResolutionStrategy.FALLBACK_RULE_CLOSEST_LOWER_THEN_HIGHER,
                        ),
                    )
                    .build()

                val imageAnalysis = ImageAnalysis.Builder()
                    .setResolutionSelector(analysisResolution)
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                // Track frame arrival timestamps on a background thread without pixel or bitmap work.
                imageAnalysis.setAnalyzer(executor) { imageProxy ->
                    try {
                        if (!disposed) {
                            val now = SystemClock.elapsedRealtime()
                            lastFrameAtMs.set(now)
                            frameCount.incrementAndGet()
                        }
                    } finally {
                        imageProxy.close()
                    }
                }
                localAnalysis = imageAnalysis

                runCatching {
                    provider.unbindAll()
                    val cam = try {
                        hasImageAnalysisBound.set(true)
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, imageAnalysis)
                    } catch (_: IllegalArgumentException) {
                        hasImageAnalysisBound.set(false)
                        runCatching { imageAnalysis.clearAnalyzer() }
                        provider.bindToLifecycle(lifecycleOwner, selector, preview)
                    }
                    localCamera = cam
                    cam.cameraInfo.cameraState.observe(lifecycleOwner, cameraStateObserver)
                }.onFailure {
                    bindFailed.set(true)
                }
            },
            ContextCompat.getMainExecutor(context),
        )

        onDispose {
            disposed = true
            runCatching { previewView.previewStreamState.removeObserver(streamObserver) }
            runCatching { localCamera?.cameraInfo?.cameraState?.removeObserver(cameraStateObserver) }
            runCatching { localAnalysis?.clearAnalyzer() }
            runCatching { localProvider?.unbindAll() }
            runCatching { cameraProviderRef.get()?.unbindAll() }
            runCatching { executor.shutdownNow() }
            if (analysisExecutorRef.get() === executor) {
                analysisExecutorRef.set(null)
            }
        }
    }

    // Coroutine countdown + stall safety net (4s initial frame timeout, 3s mid-stream stall timeout)
    LaunchedEffect(lensFacing, attemptId) {
        val stepStartMs = SystemClock.elapsedRealtime()
        while (true) {
            delay(100L)
            if (hasFinishedStep.get()) break

            val now = SystemClock.elapsedRealtime()
            val elapsedMs = now - stepStartMs
            val secLeft = (LIVE_PREVIEW_SECONDS - (elapsedMs / 1000L).toInt()).coerceIn(1, LIVE_PREVIEW_SECONDS)
            if (secondsLeftState.intValue != secLeft) {
                secondsLeftState.intValue = secLeft
            }

            if (bindFailed.get() || hardwareError.get() || backgroundInterruptedRef.get()) {
                if (hasFinishedStep.compareAndSet(false, true)) {
                    onStalled()
                }
                break
            }

            val frames = frameCount.get()
            val lastFrame = lastFrameAtMs.get()
            val streamReady = isStreaming.get()
            val usingAnalysis = hasImageAnalysisBound.get()
            val hasInitialSignal = if (usingAnalysis) frames > 0L else streamReady

            if (!hasInitialSignal && elapsedMs >= STARTUP_FRAME_TIMEOUT_MS) {
                if (hasFinishedStep.compareAndSet(false, true)) {
                    onStalled()
                }
                break
            }

            if (usingAnalysis && frames > 0L && lastFrame > 0L && (now - lastFrame) >= STREAM_STALL_TIMEOUT_MS) {
                if (hasFinishedStep.compareAndSet(false, true)) {
                    onStalled()
                }
                break
            }

            if (elapsedMs >= LIVE_PREVIEW_SECONDS * 1000L && hasInitialSignal) {
                if (hasFinishedStep.compareAndSet(false, true)) {
                    onCompleted()
                }
                break
            }
        }
    }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = BorderStroke(1.dp, BorderSlate),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.CameraAlt,
                    contentDescription = null,
                    tint = TealPrimary,
                    modifier = Modifier.size(22.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            }

            CameraLiveCountdownLabel(secondsLeftState = secondsLeftState)

            CameraPreviewSurface(
                previewView = previewView,
                isFront = isFront,
            )
        }
    }
}

@Composable
private fun CameraLiveCountdownLabel(
    secondsLeftState: State<Int>,
) {
    Text(
        text = stringResource(R.string.camera_test_capturing_status, secondsLeftState.value),
        style = MaterialTheme.typography.bodyMedium,
        color = TealPrimary,
        modifier = Modifier.testTag("camera_live_countdown_text"),
    )
}

@Composable
private fun CameraPreviewSurface(
    previewView: PreviewView,
    isFront: Boolean,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .clip(RoundedCornerShape(16.dp)),
    ) {
        AndroidView(
            factory = {
                (previewView.parent as? ViewGroup)?.removeView(previewView)
                previewView
            },
            modifier = Modifier
                .fillMaxSize()
                .testTag(if (isFront) "front_camera_preview" else "rear_camera_preview"),
        )
    }
}

@Composable
private fun SwitchingPartCard(
    title: String,
    isCameraIcon: Boolean,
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
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isCameraIcon) Icons.Rounded.CameraAlt else Icons.Rounded.FlashlightOn,
                    contentDescription = null,
                    tint = if (isCameraIcon) TealPrimary else GaugeAmber,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    color = TextPrimary,
                )
            }
            Text(
                text = stringResource(R.string.camera_test_preparing_next),
                style = MaterialTheme.typography.bodyMedium,
                color = TealPrimary,
            )
        }
    }
}

@Composable
private fun YesNoQuestionCard(
    title: String,
    question: String,
    isCameraIcon: Boolean,
    onYes: () -> Unit,
    onNo: () -> Unit,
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
                    imageVector = if (isCameraIcon) Icons.Rounded.CameraAlt else Icons.Rounded.FlashlightOn,
                    contentDescription = null,
                    tint = if (isCameraIcon) TealPrimary else GaugeAmber,
                    modifier = Modifier.size(24.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = TextMuted,
                )
            }

            Text(
                text = question,
                style = MaterialTheme.typography.headlineMedium,
                color = TextPrimary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                PrimaryTealButton(
                    text = stringResource(R.string.camera_test_yes),
                    onClick = onYes,
                    modifier = Modifier.weight(1f),
                    testTag = "camera_yes_button",
                )
                SecondaryOutlineButton(
                    text = stringResource(R.string.camera_test_no),
                    onClick = onNo,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 56.dp),
                    testTag = "camera_no_button",
                )
            }
        }
    }
}

private fun initialSubStep(
    capabilities: DeviceCameraCapabilities,
    hasCameraPermission: Boolean,
): CameraTorchSubStep = when {
    hasCameraPermission && capabilities.hasRearCamera -> CameraTorchSubStep.REAR_LIVE
    hasCameraPermission && capabilities.hasFrontCamera -> CameraTorchSubStep.FRONT_LIVE
    capabilities.torchCameraId != null -> CameraTorchSubStep.TORCH_ON
    else -> CameraTorchSubStep.COMPLETE
}

private fun discoverCameraCapabilities(manager: CameraManager?): DeviceCameraCapabilities {
    if (manager == null) return DeviceCameraCapabilities(false, false, null)
    val ids = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
    var hasRear = false
    var hasFront = false
    var torchId: String? = null

    for (id in ids) {
        val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
        val facing = chars.get(CameraCharacteristics.LENS_FACING)
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        if (facing == CameraCharacteristics.LENS_FACING_BACK) {
            hasRear = true
            if (hasFlash && torchId == null) torchId = id
        } else if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
            hasFront = true
        }
        if (hasFlash && torchId == null) {
            torchId = id
        }
    }
    return DeviceCameraCapabilities(hasRear, hasFront, torchId)
}
