package com.example.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.model.CheckRoute
import com.example.model.RawCheckReadings
import com.example.model.ShareCardCopyPool
import com.example.ui.screens.AlmostDoneScreen
import com.example.ui.screens.ButtonsTestScreen
import com.example.ui.screens.CameraTorchTestScreen
import com.example.ui.screens.ChargingTestScreen
import com.example.ui.screens.CheckingScreen
import com.example.ui.screens.ChooseCheckScreen
import com.example.ui.screens.EarpieceTestScreen
import com.example.ui.screens.HiddenTestNotesScreen
import com.example.ui.screens.MicrophoneTestScreen
import com.example.ui.screens.PermissionsScreen
import com.example.ui.screens.QuestionsScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.ScreenTouchTestScreen
import com.example.ui.screens.ShareScreen
import com.example.ui.screens.SpeakerTestScreen
import com.example.ui.screens.StartScreen
import com.example.ui.screens.VibrationTestScreen
import com.example.ui.screens.WhyScreen

object NavRoutes {
    const val START = "start"
    const val CHOOSE_CHECK = "choose_check"
    const val PERMISSIONS = "permissions"
    const val PERMISSIONS_UPGRADE = "permissions_upgrade"
    const val QUESTIONS = "questions"
    const val CHECKING = "checking"
    const val MANUAL_SCREEN_TEST = "manual_screen_test"
    const val MANUAL_BUTTONS_TEST = "manual_buttons_test"
    const val MANUAL_SPEAKER_TEST = "manual_speaker_test"
    const val MANUAL_EARPIECE_TEST = "manual_earpiece_test"
    const val MANUAL_VIBRATION_TEST = "manual_vibration_test"
    const val MANUAL_MICROPHONE_TEST = "manual_microphone_test"
    const val MANUAL_CHARGING_TEST = "manual_charging_test"
    const val MANUAL_CAMERA_TORCH_TEST = "manual_camera_torch_test"
    const val ALMOST_DONE = "almost_done"
    const val RESULT = "result"
    const val WHY = "why"
    const val SHARE = "share"
    const val HIDDEN_TEST_NOTES = "hidden_test_notes"
}

@Composable
fun PhoneCheckNavHost(
    viewModel: PhoneCheckViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current

    NavHost(
        navController = navController,
        startDestination = NavRoutes.START,
    ) {
        composable(NavRoutes.START) {
            StartScreen(
                onStartCheck = {
                    viewModel.beginNewSession()
                    navController.navigate(NavRoutes.CHOOSE_CHECK) {
                        launchSingleTop = true
                    }
                },
                onOpenHiddenTestNotes = {
                    if (uiState.lastCompletedResult == null) {
                        viewModel.refreshSnapshotReadings()
                    }
                    navController.navigate(NavRoutes.HIDDEN_TEST_NOTES) {
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.HIDDEN_TEST_NOTES) {
            val latestResult = uiState.lastCompletedResult ?: uiState.result
            val baseReadings = latestResult?.rawReadings ?: uiState.snapshotReadings ?: RawCheckReadings()
            val readings = if (uiState.manualAttemptLogs.isNotEmpty()) {
                baseReadings.copy(manualAttemptLogs = uiState.manualAttemptLogs)
            } else {
                baseReadings
            }
            HiddenTestNotesScreen(
                readings = readings,
                result = latestResult,
                onBack = {
                    navController.popBackStack()
                },
            )
        }

        composable(NavRoutes.CHOOSE_CHECK) {
            ChooseCheckScreen(
                selectedRoute = uiState.selectedRoute,
                onSelectRoute = viewModel::selectRoute,
                onContinue = {
                    navController.navigate(NavRoutes.PERMISSIONS) {
                        launchSingleTop = true
                    }
                },
                onBack = {
                    navController.popBackStack()
                },
            )
        }

        composable(NavRoutes.PERMISSIONS) {
            val route = uiState.selectedRoute
            if (route == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack(NavRoutes.CHOOSE_CHECK, inclusive = false)
                }
            } else {
                PermissionsScreen(
                    route = route,
                    onContinue = { grants ->
                        viewModel.recordPermissions(grants)
                        navController.navigate(NavRoutes.QUESTIONS) {
                            launchSingleTop = true
                        }
                    },
                    onSkip = { grants ->
                        viewModel.recordPermissions(grants)
                        navController.navigate(NavRoutes.QUESTIONS) {
                            launchSingleTop = true
                        }
                    },
                    onBack = {
                        navController.popBackStack()
                    },
                )
            }
        }

        composable(NavRoutes.PERMISSIONS_UPGRADE) {
            PermissionsScreen(
                route = CheckRoute.FULL,
                skipAlreadyDone = true,
                onContinue = { grants ->
                    viewModel.recordUpgradePermissions(grants)
                    navController.navigate(NavRoutes.MANUAL_SCREEN_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
                onSkip = { grants ->
                    viewModel.recordUpgradePermissions(grants)
                    navController.navigate(NavRoutes.MANUAL_SCREEN_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
                onBack = {
                    navController.popBackStack()
                },
            )
        }

        composable(NavRoutes.QUESTIONS) {
            BackHandler {
                if (!viewModel.stepBackQuestion()) {
                    navController.popBackStack()
                }
            }

            QuestionsScreen(
                questionIndex = uiState.currentQuestionIndex,
                answers = uiState.questionAnswers,
                onSelectAnswer = { index, answer ->
                    val completedAll = viewModel.answerQuestion(index, answer)
                    if (completedAll) {
                        if (uiState.selectedRoute == CheckRoute.FULL) {
                            navController.navigate(NavRoutes.MANUAL_SCREEN_TEST) {
                                launchSingleTop = true
                            }
                        } else {
                            viewModel.startChecking()
                            navController.navigate(NavRoutes.CHECKING) {
                                launchSingleTop = true
                            }
                        }
                    }
                },
                onBack = {
                    if (!viewModel.stepBackQuestion()) {
                        navController.popBackStack()
                    }
                },
            )
        }

        composable(NavRoutes.CHECKING) {
            DisposableEffect(lifecycleOwner) {
                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_STOP -> viewModel.onCheckingStop()
                        Lifecycle.Event.ON_RESUME -> viewModel.onCheckingResume()
                        else -> Unit
                    }
                }
                lifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    lifecycleOwner.lifecycle.removeObserver(observer)
                }
            }

            LaunchedEffect(uiState.checkingPhase) {
                if (uiState.checkingPhase is CheckingPhase.Finished) {
                    navController.navigate(NavRoutes.RESULT) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                }
            }

            BackHandler(enabled = true) {}

            CheckingScreen(uiState = uiState)
        }

        composable(NavRoutes.MANUAL_SCREEN_TEST) {
            ScreenTouchTestScreen(
                onResult = { status ->
                    viewModel.recordScreenTestResult(status)
                    navController.navigate(NavRoutes.MANUAL_BUTTONS_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_BUTTONS_TEST) {
            ButtonsTestScreen(
                onResult = { outcome ->
                    viewModel.recordButtonsTestResult(outcome)
                    navController.navigate(NavRoutes.MANUAL_SPEAKER_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_SPEAKER_TEST) {
            SpeakerTestScreen(
                onAttemptRecorded = viewModel::recordManualAttempt,
                onResult = { status ->
                    viewModel.recordSpeakerResult(status)
                    navController.navigate(NavRoutes.MANUAL_EARPIECE_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_EARPIECE_TEST) {
            EarpieceTestScreen(
                onAttemptRecorded = viewModel::recordManualAttempt,
                onResult = { status ->
                    viewModel.recordEarpieceResult(status)
                    navController.navigate(NavRoutes.MANUAL_VIBRATION_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_VIBRATION_TEST) {
            VibrationTestScreen(
                onAttemptRecorded = viewModel::recordManualAttempt,
                onResult = { status ->
                    viewModel.recordVibrationResult(status)
                    navController.navigate(NavRoutes.MANUAL_MICROPHONE_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_MICROPHONE_TEST) {
            MicrophoneTestScreen(
                onResult = { status ->
                    viewModel.recordMicrophoneResult(status)
                    navController.navigate(NavRoutes.MANUAL_CHARGING_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_CHARGING_TEST) {
            ChargingTestScreen(
                onResult = { outcome ->
                    viewModel.recordChargingResult(outcome)
                    navController.navigate(NavRoutes.MANUAL_CAMERA_TORCH_TEST) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.MANUAL_CAMERA_TORCH_TEST) {
            CameraTorchTestScreen(
                onResult = { outcome ->
                    viewModel.recordCameraTorchResult(outcome)
                    navController.navigate(NavRoutes.ALMOST_DONE) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.ALMOST_DONE) {
            AlmostDoneScreen(
                onFinished = {
                    viewModel.startChecking()
                    navController.navigate(NavRoutes.CHECKING) {
                        popUpTo(NavRoutes.START) {
                            inclusive = false
                        }
                        launchSingleTop = true
                    }
                },
            )
        }

        composable(NavRoutes.RESULT) {
            BackHandler {
                navController.popBackStack(NavRoutes.START, inclusive = false)
            }

            val result = uiState.result
            if (result == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack(NavRoutes.START, inclusive = false)
                }
            } else {
                ResultScreen(
                    result = result,
                    hasPlayedAnimation = uiState.hasPlayedResultAnimation,
                    onAnimationFinished = viewModel::markResultAnimationPlayed,
                    onSeeWhy = {
                        navController.navigate(NavRoutes.WHY) {
                            launchSingleTop = true
                        }
                    },
                    onShareScore = {
                        viewModel.prepareShareCard()
                        navController.navigate(NavRoutes.SHARE) {
                            launchSingleTop = true
                        }
                    },
                    onRunFullCheck = {
                        val needsPermissions = viewModel.startFullCheckFromQuickResult()
                        val target = if (needsPermissions) {
                            NavRoutes.PERMISSIONS_UPGRADE
                        } else {
                            NavRoutes.MANUAL_SCREEN_TEST
                        }
                        navController.navigate(target) {
                            launchSingleTop = true
                        }
                    },
                    onCheckAgain = {
                        navController.popBackStack(NavRoutes.START, inclusive = false)
                    },
                )
            }
        }

        composable(NavRoutes.WHY) {
            val result = uiState.result
            if (result == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack(NavRoutes.START, inclusive = false)
                }
            } else {
                WhyScreen(
                    result = result,
                    isSaved = uiState.isResultSaved,
                    onSaveResult = viewModel::saveCurrentResult,
                    onBack = {
                        navController.popBackStack()
                    },
                )
            }
        }

        composable(NavRoutes.SHARE) {
            val result = uiState.result
            if (result == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack(NavRoutes.START, inclusive = false)
                }
            } else {
                val copy = uiState.shareCardCopy ?: ShareCardCopyPool.optionsFor(result.band).first()
                ShareScreen(
                    result = result,
                    cardCopy = copy,
                    onAnotherLine = viewModel::pickAnotherShareLine,
                    onBack = {
                        navController.popBackStack()
                    },
                )
            }
        }
    }
}
