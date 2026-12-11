package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Size
import android.view.Surface
import android.view.TextureView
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
import androidx.compose.runtime.getValue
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
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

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
    FRONT_LIVE,
    FRONT_ASK,
    TORCH_ON,
    TORCH_ASK,
    COMPLETE,
}

private data class DeviceCameraCapabilities(
    val rearCameraId: String?,
    val frontCameraId: String?,
    val torchCameraId: String?,
)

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
    var subCountdownSec by remember(activeAttemptId) { mutableIntStateOf(6) }
    var hasEmittedResult by remember { mutableStateOf(false) }

    val activeTorchIdRef = remember { arrayOfNulls<String>(1) }
    val cameraDeviceRef = remember { arrayOfNulls<CameraDevice>(1) }
    val captureSessionRef = remember { arrayOfNulls<CameraCaptureSession>(1) }
    val imageReaderRef = remember { arrayOfNulls<ImageReader>(1) }
    val handlerThreadRef = remember { arrayOfNulls<HandlerThread>(1) }

    fun releaseCameraHardware() {
        runCatching { captureSessionRef[0]?.close() }
        captureSessionRef[0] = null
        runCatching { cameraDeviceRef[0]?.close() }
        cameraDeviceRef[0] = null
        runCatching { imageReaderRef[0]?.close() }
        imageReaderRef[0] = null
        runCatching { handlerThreadRef[0]?.quitSafely() }
        handlerThreadRef[0] = null
    }

    fun releaseTorchHardware() {
        val id = activeTorchIdRef[0]
        activeTorchIdRef[0] = null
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
        subStep == CameraTorchSubStep.FRONT_LIVE ||
        subStep == CameraTorchSubStep.TORCH_ON

    fun nextAfterRear(): CameraTorchSubStep = when {
        hasCameraPermission && capabilities.frontCameraId != null -> CameraTorchSubStep.FRONT_LIVE
        capabilities.torchCameraId != null -> CameraTorchSubStep.TORCH_ON
        else -> CameraTorchSubStep.COMPLETE
    }

    fun nextAfterFront(): CameraTorchSubStep = when {
        capabilities.torchCameraId != null -> CameraTorchSubStep.TORCH_ON
        else -> CameraTorchSubStep.COMPLETE
    }

    ManualTestRunner(
        testId = ManualTestId.CAMERA_AND_TORCH,
        immersiveWhenRunning = false,
        pauseTimer = isHardwareCaptureBusy || subStep == CameraTorchSubStep.COMPLETE,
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
                    val finalRear = if (subStep == CameraTorchSubStep.REAR_ASK && rearStatus == PartCheckStatus.NOT_CHECKED) {
                        PartCheckStatus.FAILED
                    } else {
                        rearStatus
                    }
                    val finalFront = if (subStep == CameraTorchSubStep.FRONT_ASK && frontStatus == PartCheckStatus.NOT_CHECKED) {
                        PartCheckStatus.FAILED
                    } else {
                        frontStatus
                    }
                    val finalTorch = if (subStep == CameraTorchSubStep.TORCH_ASK && torchStatus == PartCheckStatus.NOT_CHECKED) {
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
            activeAttemptId = runState.attemptId
            rearStatus = PartCheckStatus.NOT_CHECKED
            frontStatus = PartCheckStatus.NOT_CHECKED
            torchStatus = PartCheckStatus.NOT_CHECKED
            subStep = initialSubStep(capabilities, hasCameraPermission)
        }

        // Complete Test 8 once all sub-steps are resolved
        LaunchedEffect(subStep, currentPhase) {
            if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.COMPLETE) {
                releaseAllHardware()
                val outcome = CameraTorchTestOutcome(rearStatus, frontStatus, torchStatus)
                if (outcome.combinedCamera == PartCheckStatus.FAILED || outcome.torch == PartCheckStatus.FAILED) {
                    runState.onFail(null)
                } else if (outcome.combinedCamera == PartCheckStatus.PASSED || outcome.torch == PartCheckStatus.PASSED) {
                    runState.onPass()
                } else if (!hasEmittedResult) {
                    hasEmittedResult = true
                    onResult(outcome)
                }
            }
        }

        // Handle 3-second Torch ON window strictly after all cameras are closed
        LaunchedEffect(subStep, currentPhase, activeAttemptId) {
            if (currentPhase == ManualTestPhase.RUNNING && subStep == CameraTorchSubStep.TORCH_ON) {
                releaseCameraHardware()
                delay(180L)
                val torchId = capabilities.torchCameraId
                if (torchId == null || cameraManager == null) {
                    torchStatus = PartCheckStatus.NOT_CHECKED
                    subStep = CameraTorchSubStep.COMPLETE
                    return@LaunchedEffect
                }

                val turnedOn = runCatching {
                    activeTorchIdRef[0] = torchId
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
                    subCountdownSec = sec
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
                    val targetCameraId = if (isRear) capabilities.rearCameraId else capabilities.frontCameraId
                    val title = if (isRear) {
                        stringResource(R.string.camera_test_rear_title)
                    } else {
                        stringResource(R.string.camera_test_front_title)
                    }

                    androidx.compose.runtime.key(subStep) {
                        CameraLiveStepCard(
                            cameraId = targetCameraId,
                            isFront = !isRear,
                            title = title,
                            cameraManager = cameraManager,
                            secondsLeft = subCountdownSec,
                            onCountdownUpdate = { subCountdownSec = it },
                            onRegisterResources = { device, session, reader, thread ->
                                cameraDeviceRef[0] = device
                                captureSessionRef[0] = session
                                imageReaderRef[0] = reader
                                handlerThreadRef[0] = thread
                            },
                            onReleaseResources = { releaseCameraHardware() },
                            onFinishedCapture = { validFrames ->
                                releaseCameraHardware()
                                if (validFrames) {
                                    subStep = if (isRear) CameraTorchSubStep.REAR_ASK else CameraTorchSubStep.FRONT_ASK
                                } else {
                                    if (isRear) {
                                        rearStatus = PartCheckStatus.FAILED
                                        subStep = nextAfterRear()
                                    } else {
                                        frontStatus = PartCheckStatus.FAILED
                                        subStep = nextAfterFront()
                                    }
                                }
                            },
                        )
                    }
                }

                CameraTorchSubStep.REAR_ASK -> {
                    YesNoQuestionCard(
                        title = stringResource(R.string.camera_test_rear_title),
                        question = stringResource(R.string.camera_test_clear_question),
                        isCameraIcon = true,
                        onYes = {
                            rearStatus = PartCheckStatus.PASSED
                            subStep = nextAfterRear()
                        },
                        onNo = {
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
                            frontStatus = PartCheckStatus.PASSED
                            subStep = nextAfterFront()
                        },
                        onNo = {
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
                                text = stringResource(R.string.camera_test_torch_on_status, subCountdownSec),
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
                            torchStatus = PartCheckStatus.PASSED
                            subStep = CameraTorchSubStep.COMPLETE
                        },
                        onNo = {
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

@SuppressLint("MissingPermission")
@Composable
private fun CameraLiveStepCard(
    cameraId: String?,
    isFront: Boolean,
    title: String,
    cameraManager: CameraManager?,
    secondsLeft: Int,
    onCountdownUpdate: (Int) -> Unit,
    onRegisterResources: (CameraDevice?, CameraCaptureSession?, ImageReader?, HandlerThread?) -> Unit,
    onReleaseResources: () -> Unit,
    onFinishedCapture: (Boolean) -> Unit,
) {
    val sawRealFrame = remember(cameraId) { AtomicBoolean(false) }
    val frameCount = remember(cameraId) { AtomicInteger(0) }
    var hardwareError by remember(cameraId) { mutableStateOf(false) }
    var textureAvailable by remember(cameraId) { mutableStateOf<SurfaceTexture?>(null) }
    var viewSize by remember(cameraId) { mutableStateOf(Size(640, 480)) }

    // Run 6-second countdown timer once live camera step starts
    LaunchedEffect(cameraId, hardwareError) {
        if (cameraId == null || cameraManager == null || hardwareError) {
            onFinishedCapture(false)
            return@LaunchedEffect
        }
        for (sec in 6 downTo 1) {
            onCountdownUpdate(sec)
            delay(1000L)
        }
        onFinishedCapture(sawRealFrame.get() && frameCount.get() >= 2)
    }

    // Open Camera2 device when SurfaceTexture is available
    DisposableEffect(cameraId, textureAvailable) {
        val st = textureAvailable
        if (cameraId == null || cameraManager == null || st == null) {
            return@DisposableEffect onDispose {}
        }

        val thread = HandlerThread("CameraCheckThread").apply { start() }
        val handler = Handler(thread.looper)

        val characteristics = runCatching { cameraManager.getCameraCharacteristics(cameraId) }.getOrNull()
        val previewSize = choosePreviewSize(characteristics)
        st.setDefaultBufferSize(previewSize.width, previewSize.height)

        val reader = ImageReader.newInstance(320, 240, ImageFormat.YUV_420_888, 2)
        reader.setOnImageAvailableListener({ r ->
            val img = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
            try {
                val count = frameCount.incrementAndGet()
                if (count >= 2 && !sawRealFrame.get()) {
                    if (isFrameNonBlack(img)) {
                        sawRealFrame.set(true)
                    }
                }
            } finally {
                img.close()
            }
        }, handler)

        var openedDevice: CameraDevice? = null
        var openedSession: CameraCaptureSession? = null

        onRegisterResources(null, null, reader, thread)

        runCatching {
            cameraManager.openCamera(
                cameraId,
                object : CameraDevice.StateCallback() {
                    override fun onOpened(device: CameraDevice) {
                        openedDevice = device
                        onRegisterResources(device, null, reader, thread)
                        val previewSurface = Surface(st)
                        val readerSurface = reader.surface

                        runCatching {
                            val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(previewSurface)
                                addTarget(readerSurface)
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                            }
                            @Suppress("DEPRECATION")
                            device.createCaptureSession(
                                listOf(previewSurface, readerSurface),
                                object : CameraCaptureSession.StateCallback() {
                                    override fun onConfigured(session: CameraCaptureSession) {
                                        openedSession = session
                                        onRegisterResources(device, session, reader, thread)
                                        runCatching {
                                            session.setRepeatingRequest(requestBuilder.build(), null, handler)
                                        }.onFailure {
                                            hardwareError = true
                                        }
                                    }

                                    override fun onConfigureFailed(session: CameraCaptureSession) {
                                        hardwareError = true
                                    }
                                },
                                handler,
                            )
                        }.onFailure {
                            hardwareError = true
                        }
                    }

                    override fun onDisconnected(device: CameraDevice) {
                        runCatching { device.close() }
                    }

                    override fun onError(device: CameraDevice, error: Int) {
                        runCatching { device.close() }
                        hardwareError = true
                    }
                },
                handler,
            )
        }.onFailure {
            hardwareError = true
        }

        onDispose {
            runCatching { openedSession?.close() }
            runCatching { openedDevice?.close() }
            runCatching { reader.close() }
            runCatching { thread.quitSafely() }
            onReleaseResources()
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

            Text(
                text = stringResource(R.string.camera_test_capturing_status, secondsLeft),
                style = MaterialTheme.typography.bodyMedium,
                color = TealPrimary,
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .clip(RoundedCornerShape(16.dp)),
            ) {
                AndroidView(
                    factory = { ctx ->
                        TextureView(ctx).apply {
                            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                                override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
                                    viewSize = Size(width, height)
                                    configureCenterCropTransform(this@apply, width, height, isFront)
                                    textureAvailable = surface
                                }

                                override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
                                    viewSize = Size(width, height)
                                    configureCenterCropTransform(this@apply, width, height, isFront)
                                }

                                override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
                                    textureAvailable = null
                                    return true
                                }

                                override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .testTag(if (isFront) "front_camera_preview" else "rear_camera_preview"),
                )
            }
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
    hasCameraPermission && capabilities.rearCameraId != null -> CameraTorchSubStep.REAR_LIVE
    hasCameraPermission && capabilities.frontCameraId != null -> CameraTorchSubStep.FRONT_LIVE
    capabilities.torchCameraId != null -> CameraTorchSubStep.TORCH_ON
    else -> CameraTorchSubStep.COMPLETE
}

private fun discoverCameraCapabilities(manager: CameraManager?): DeviceCameraCapabilities {
    if (manager == null) return DeviceCameraCapabilities(null, null, null)
    val ids = runCatching { manager.cameraIdList.toList() }.getOrDefault(emptyList())
    var rearId: String? = null
    var frontId: String? = null
    var torchId: String? = null

    for (id in ids) {
        val chars = runCatching { manager.getCameraCharacteristics(id) }.getOrNull() ?: continue
        val facing = chars.get(CameraCharacteristics.LENS_FACING)
        val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
        if (facing == CameraCharacteristics.LENS_FACING_BACK) {
            if (rearId == null) rearId = id
            if (hasFlash && torchId == null) torchId = id
        } else if (facing == CameraCharacteristics.LENS_FACING_FRONT) {
            if (frontId == null) frontId = id
        }
        if (hasFlash && torchId == null) {
            torchId = id
        }
    }
    return DeviceCameraCapabilities(rearId, frontId, torchId)
}

private fun choosePreviewSize(characteristics: CameraCharacteristics?): Size {
    val map = characteristics?.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        ?: return Size(640, 480)
    val sizes = map.getOutputSizes(SurfaceTexture::class.java) ?: return Size(640, 480)
    return sizes
        .filter { it.width in 320..1280 && it.height in 240..960 }
        .maxByOrNull { it.width * it.height }
        ?: sizes.firstOrNull()
        ?: Size(640, 480)
}

private fun configureCenterCropTransform(
    textureView: TextureView,
    viewWidth: Int,
    viewHeight: Int,
    isFront: Boolean,
) {
    if (viewWidth <= 0 || viewHeight <= 0) return
    val matrix = Matrix()
    val cx = viewWidth / 2f
    val cy = viewHeight / 2f
    if (isFront) {
        matrix.postScale(1f, 1f, cx, cy)
    }
    textureView.setTransform(matrix)
}

private fun isFrameNonBlack(image: android.media.Image): Boolean {
    val yPlane = image.planes.firstOrNull() ?: return false
    val buffer = yPlane.buffer ?: return false
    val remaining = buffer.remaining()
    if (remaining <= 0) return false

    val step = maxOf(1, remaining / 64)
    var minY = 255
    var maxY = 0
    var pos = 0
    while (pos < remaining) {
        val luma = buffer.get(pos).toInt() and 0xFF
        if (luma < minY) minY = luma
        if (luma > maxY) maxY = luma
        pos += step
    }
    return maxY > 20 || (maxY - minY) > 5
}
