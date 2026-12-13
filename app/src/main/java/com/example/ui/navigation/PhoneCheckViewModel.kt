package com.example.ui.navigation

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.diagnostic.PhoneCheckEngine
import com.example.diagnostic.ResultStorage
import com.example.diagnostic.ScoringCalculator
import com.example.diagnostic.ShareLineHistoryStorage
import com.example.diagnostic.UsageStatsHelper
import com.example.model.CheckRoute
import com.example.model.CheckStage
import com.example.model.HardwarePartsReport
import com.example.model.ManualTestAttemptLog
import com.example.model.PartCheckStatus
import com.example.model.PermissionGrants
import com.example.model.PhoneCheckResult
import com.example.model.QuestionAnswers
import com.example.model.RawCheckReadings
import com.example.model.ShareCardCopy
import com.example.model.StageStatus
import com.example.ui.screens.ButtonsTestOutcome
import com.example.ui.screens.CameraTorchTestOutcome
import com.example.ui.screens.ChargingTestOutcome
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CheckingPhase {
    data object Running : CheckingPhase
    data object HoldingComplete : CheckingPhase
    data object Finished : CheckingPhase
}

data class PhoneCheckUiState(
    val selectedRoute: CheckRoute? = null,
    val permissionGrants: PermissionGrants = PermissionGrants(),
    val questionAnswers: QuestionAnswers = QuestionAnswers(),
    val partsReport: HardwarePartsReport = HardwarePartsReport(),
    val rearCameraStatus: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val frontCameraStatus: PartCheckStatus = PartCheckStatus.NOT_CHECKED,
    val chargerTypeLabel: String? = null,
    val chargingSpeedLabel: String? = null,
    val loosePortDetected: Boolean = false,
    val manualAttemptLogs: List<ManualTestAttemptLog> = emptyList(),
    val currentQuestionIndex: Int = 0,
    val checkingPhase: CheckingPhase = CheckingPhase.Running,
    val stages: Map<CheckStage, StageStatus> = initialStages(),
    val interruptedByBackground: Boolean = false,
    val result: PhoneCheckResult? = null,
    val lastCompletedResult: PhoneCheckResult? = null,
    val snapshotReadings: RawCheckReadings? = null,
    val hasPlayedResultAnimation: Boolean = false,
    val isResultSaved: Boolean = false,
    val shareCardCopy: ShareCardCopy? = null,
)

private fun initialStages(): Map<CheckStage, StageStatus> = linkedMapOf(
    CheckStage.SPEED to StageStatus.WAITING,
    CheckStage.BATTERY to StageStatus.WAITING,
    CheckStage.SPACE to StageStatus.WAITING,
    CheckStage.UPDATES to StageStatus.WAITING,
)

class PhoneCheckViewModel(application: Application) : AndroidViewModel(application) {

    private val engine = PhoneCheckEngine(application.applicationContext)
    private val storage = ResultStorage(application.applicationContext)
    private val shareLineHistory = ShareLineHistoryStorage(application.applicationContext)

    private val _uiState = MutableStateFlow(PhoneCheckUiState())
    val uiState: StateFlow<PhoneCheckUiState> = _uiState.asStateFlow()

    private var checkJob: Job? = null

    fun beginNewSession() {
        checkJob?.cancel()
        checkJob = null
        val previousResult = _uiState.value.lastCompletedResult ?: _uiState.value.result
        val previousSnapshot = _uiState.value.snapshotReadings
        _uiState.value = PhoneCheckUiState(
            lastCompletedResult = previousResult,
            snapshotReadings = previousSnapshot,
        )
    }

    fun selectRoute(route: CheckRoute) {
        _uiState.update { it.copy(selectedRoute = route) }
    }

    fun recordPermissions(grants: PermissionGrants) {
        _uiState.update {
            it.copy(
                permissionGrants = grants,
                currentQuestionIndex = 0,
            )
        }
    }

    fun startFullCheckFromQuickResult(): Boolean {
        val ctx = getApplication<Application>()
        val micGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        val cameraGranted = ContextCompat.checkSelfPermission(
            ctx,
            Manifest.permission.CAMERA,
        ) == PackageManager.PERMISSION_GRANTED

        _uiState.update { state ->
            state.copy(
                selectedRoute = CheckRoute.FULL,
                partsReport = HardwarePartsReport(),
                rearCameraStatus = PartCheckStatus.NOT_CHECKED,
                frontCameraStatus = PartCheckStatus.NOT_CHECKED,
                chargerTypeLabel = null,
                chargingSpeedLabel = null,
                loosePortDetected = false,
                manualAttemptLogs = emptyList(),
                permissionGrants = state.permissionGrants.copy(
                    microphoneGranted = micGranted,
                    cameraGranted = cameraGranted,
                ),
            )
        }
        return !(micGranted && cameraGranted)
    }

    fun recordUpgradePermissions(grants: PermissionGrants) {
        _uiState.update { state ->
            val merged = state.permissionGrants.copy(
                usageAccessGranted = state.permissionGrants.usageAccessGranted || grants.usageAccessGranted,
                usageAccessSkipped = state.permissionGrants.usageAccessSkipped && !grants.usageAccessGranted,
                microphoneGranted = grants.microphoneGranted,
                cameraGranted = grants.cameraGranted,
                microphoneSkipped = grants.microphoneSkipped,
                cameraSkipped = grants.cameraSkipped,
            )
            state.copy(permissionGrants = merged)
        }
    }

    fun answerQuestion(index: Int, answer: String): Boolean {
        val current = _uiState.value
        if (index != current.currentQuestionIndex) return false

        val updatedAnswers = current.questionAnswers.withAnswer(index, answer)
        val completedAll = index >= TOTAL_QUESTIONS - 1
        _uiState.update {
            it.copy(
                questionAnswers = updatedAnswers,
                currentQuestionIndex = if (completedAll) index else index + 1,
            )
        }
        return completedAll
    }

    fun stepBackQuestion(): Boolean {
        val currentIdx = _uiState.value.currentQuestionIndex
        return if (currentIdx > 0) {
            _uiState.update { it.copy(currentQuestionIndex = currentIdx - 1) }
            true
        } else {
            false
        }
    }

    fun startChecking() {
        checkJob?.cancel()
        val hasUsageAccess = UsageStatsHelper.hasUsageAccess(getApplication())
        _uiState.update { state ->
            val updatedGrants = state.permissionGrants.copy(
                usageAccessGranted = hasUsageAccess || state.permissionGrants.usageAccessGranted,
            )
            state.copy(
                permissionGrants = updatedGrants,
                checkingPhase = CheckingPhase.Running,
                stages = initialStages(),
                interruptedByBackground = false,
                result = null,
                hasPlayedResultAnimation = false,
                isResultSaved = false,
                shareCardCopy = null,
            )
        }
        launchDiagnosticCheck(allowUsageStats = hasUsageAccess)
    }

    fun onCheckingStop() {
        val state = _uiState.value
        if (state.checkingPhase is CheckingPhase.Running) {
            checkJob?.cancel()
            checkJob = null
            _uiState.update {
                it.copy(
                    interruptedByBackground = true,
                    stages = initialStages(),
                )
            }
        }
    }

    fun onCheckingResume() {
        val state = _uiState.value
        if (state.interruptedByBackground) {
            val hasUsageAccess = UsageStatsHelper.hasUsageAccess(getApplication())
            _uiState.update {
                it.copy(
                    interruptedByBackground = false,
                    checkingPhase = CheckingPhase.Running,
                    stages = initialStages(),
                )
            }
            launchDiagnosticCheck(allowUsageStats = hasUsageAccess)
        }
    }

    fun refreshSnapshotReadings() {
        val state = _uiState.value
        val snapshot = engine.collectDeviceSnapshot(
            route = state.selectedRoute ?: CheckRoute.QUICK,
            permissionGrants = state.permissionGrants,
            questionAnswers = state.questionAnswers,
        )
        _uiState.update { it.copy(snapshotReadings = snapshot) }
    }

    fun recordScreenTestResult(status: PartCheckStatus) {
        _uiState.update { state ->
            state.copy(partsReport = state.partsReport.copy(touchScreen = status))
        }
    }

    fun recordButtonsTestResult(outcome: ButtonsTestOutcome) {
        _uiState.update { state ->
            state.copy(
                partsReport = state.partsReport.copy(
                    volumeUpButton = outcome.volumeUp,
                    volumeDownButton = outcome.volumeDown,
                    powerButton = outcome.powerButton,
                ),
            )
        }
    }

    fun recordManualAttempt(log: ManualTestAttemptLog) {
        _uiState.update { state ->
            state.copy(manualAttemptLogs = state.manualAttemptLogs + log)
        }
    }

    fun recordSpeakerResult(status: PartCheckStatus) {
        _uiState.update { state ->
            state.copy(partsReport = state.partsReport.copy(speaker = status))
        }
    }

    fun recordEarpieceResult(status: PartCheckStatus) {
        _uiState.update { state ->
            state.copy(partsReport = state.partsReport.copy(earpiece = status))
        }
    }

    fun recordVibrationResult(status: PartCheckStatus) {
        _uiState.update { state ->
            state.copy(partsReport = state.partsReport.copy(vibration = status))
        }
    }

    fun recordMicrophoneResult(status: PartCheckStatus) {
        _uiState.update { state ->
            state.copy(partsReport = state.partsReport.copy(microphone = status))
        }
    }

    fun recordChargingResult(outcome: ChargingTestOutcome) {
        _uiState.update { state ->
            state.copy(
                partsReport = state.partsReport.copy(charging = outcome.status),
                chargerTypeLabel = outcome.chargerTypeLabel,
                chargingSpeedLabel = outcome.chargingSpeedLabel,
                loosePortDetected = outcome.loosePort,
            )
        }
    }

    fun recordCameraTorchResult(outcome: CameraTorchTestOutcome) {
        _uiState.update { state ->
            state.copy(
                partsReport = state.partsReport.copy(
                    camera = outcome.combinedCamera,
                    torch = outcome.torch,
                ),
                rearCameraStatus = outcome.rearCamera,
                frontCameraStatus = outcome.frontCamera,
            )
        }
    }

    fun finalizeManualTestsAndComputeResult() {
        val state = _uiState.value
        val baseReadings = state.result?.rawReadings ?: state.snapshotReadings ?: return
        val updatedReadings = baseReadings.copy(
            route = state.selectedRoute ?: CheckRoute.FULL,
            partsReport = state.partsReport,
            rearCameraStatus = state.rearCameraStatus,
            frontCameraStatus = state.frontCameraStatus,
            chargerTypeLabel = state.chargerTypeLabel,
            chargingSpeedLabel = state.chargingSpeedLabel,
            loosePortDetected = state.loosePortDetected,
        )
        val recomputed = ScoringCalculator.computeResult(updatedReadings)
        _uiState.update {
            it.copy(
                result = recomputed,
                lastCompletedResult = recomputed,
                snapshotReadings = recomputed.rawReadings,
                hasPlayedResultAnimation = false,
                isResultSaved = false,
                shareCardCopy = null,
            )
        }
    }

    fun markResultAnimationPlayed() {
        _uiState.update { it.copy(hasPlayedResultAnimation = true) }
    }

    fun prepareShareCard() {
        val result = _uiState.value.result ?: return
        val picked = shareLineHistory.pickAndRecord(result.band)
        _uiState.update { it.copy(shareCardCopy = picked) }
    }

    fun pickAnotherShareLine() {
        val result = _uiState.value.result ?: return
        val current = _uiState.value.shareCardCopy
        val picked = shareLineHistory.pickAndRecord(result.band, currentCopy = current)
        _uiState.update { it.copy(shareCardCopy = picked) }
    }

    fun saveCurrentResult() {
        val result = _uiState.value.result ?: return
        storage.saveResult(result)
        _uiState.update { it.copy(isResultSaved = true) }
    }

    fun cancelChecking() {
        checkJob?.cancel()
        checkJob = null
        _uiState.update { it.copy(interruptedByBackground = false) }
    }

    private fun launchDiagnosticCheck(allowUsageStats: Boolean) {
        checkJob?.cancel()
        checkJob = viewModelScope.launch {
            val snapshot = _uiState.value
            val result = engine.runFullCheck(
                route = snapshot.selectedRoute ?: CheckRoute.QUICK,
                allowUsageStats = allowUsageStats,
                permissionGrants = snapshot.permissionGrants,
                questionAnswers = snapshot.questionAnswers,
                partsReport = snapshot.partsReport,
                rearCameraStatus = snapshot.rearCameraStatus,
                frontCameraStatus = snapshot.frontCameraStatus,
                chargerTypeLabel = snapshot.chargerTypeLabel,
                chargingSpeedLabel = snapshot.chargingSpeedLabel,
                loosePortDetected = snapshot.loosePortDetected,
                manualAttemptLogs = snapshot.manualAttemptLogs,
                onStageUpdate = { update ->
                    _uiState.update { current ->
                        current.copy(stages = update.stages)
                    }
                },
            )

            // Hold completed gauge for half a second before navigating to Result
            _uiState.update {
                it.copy(
                    checkingPhase = CheckingPhase.HoldingComplete,
                    result = result,
                    lastCompletedResult = result,
                    snapshotReadings = result.rawReadings,
                    hasPlayedResultAnimation = false,
                    isResultSaved = false,
                    shareCardCopy = null,
                )
            }
            delay(500L)
            _uiState.update {
                it.copy(checkingPhase = CheckingPhase.Finished)
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        checkJob?.cancel()
    }

    private companion object {
        const val TOTAL_QUESTIONS = 4
    }
}
