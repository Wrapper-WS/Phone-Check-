package com.example.ui.navigation

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.diagnostic.PhoneCheckEngine
import com.example.diagnostic.ResultStorage
import com.example.diagnostic.ShareLineHistoryStorage
import com.example.diagnostic.UsageStatsHelper
import com.example.model.CheckStage
import com.example.model.PhoneCheckResult
import com.example.model.ShareCardCopy
import com.example.model.StageStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface CheckingPhase {
    data object NeedsUsagePermission : CheckingPhase
    data object Running : CheckingPhase
    data object HoldingComplete : CheckingPhase
    data object Finished : CheckingPhase
}

data class PhoneCheckUiState(
    val checkingPhase: CheckingPhase = CheckingPhase.NeedsUsagePermission,
    val stages: Map<CheckStage, StageStatus> = initialStages(),
    val awaitingSettingsReturn: Boolean = false,
    val interruptedByBackground: Boolean = false,
    val result: PhoneCheckResult? = null,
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
    private var lastAllowUsageStats: Boolean = false

    fun prepareCheckingSession() {
        checkJob?.cancel()
        val hasAccess = UsageStatsHelper.hasUsageAccess(getApplication())
        lastAllowUsageStats = hasAccess
        _uiState.update {
            PhoneCheckUiState(
                checkingPhase = if (hasAccess) CheckingPhase.Running else CheckingPhase.NeedsUsagePermission,
                stages = initialStages(),
                awaitingSettingsReturn = false,
                interruptedByBackground = false,
                result = null,
                hasPlayedResultAnimation = false,
                isResultSaved = false,
                shareCardCopy = null,
            )
        }
        if (hasAccess) {
            launchDiagnosticCheck(allowUsageStats = true)
        }
    }

    fun markOpenedUsageSettings() {
        _uiState.update { it.copy(awaitingSettingsReturn = true) }
    }

    fun onCheckingStop() {
        val state = _uiState.value
        if (!state.awaitingSettingsReturn && state.checkingPhase is CheckingPhase.Running) {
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
        if (state.awaitingSettingsReturn) {
            val hasAccess = UsageStatsHelper.hasUsageAccess(getApplication())
            lastAllowUsageStats = hasAccess
            _uiState.update {
                it.copy(
                    awaitingSettingsReturn = false,
                    interruptedByBackground = false,
                    checkingPhase = CheckingPhase.Running,
                )
            }
            launchDiagnosticCheck(allowUsageStats = hasAccess)
            return
        }

        if (state.interruptedByBackground) {
            val hasAccess = UsageStatsHelper.hasUsageAccess(getApplication())
            val useStats = hasAccess && lastAllowUsageStats
            _uiState.update {
                it.copy(
                    interruptedByBackground = false,
                    checkingPhase = CheckingPhase.Running,
                    stages = initialStages(),
                )
            }
            launchDiagnosticCheck(allowUsageStats = useStats)
        }
    }

    fun skipUsagePermissionAndStart() {
        lastAllowUsageStats = false
        _uiState.update {
            it.copy(
                awaitingSettingsReturn = false,
                interruptedByBackground = false,
                checkingPhase = CheckingPhase.Running,
            )
        }
        launchDiagnosticCheck(allowUsageStats = false)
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
            val result = engine.runFullCheck(
                allowUsageStats = allowUsageStats,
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
}
