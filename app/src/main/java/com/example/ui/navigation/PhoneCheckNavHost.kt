package com.example.ui.navigation

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.diagnostic.UsageStatsHelper
import com.example.model.ShareCardCopyPool
import com.example.ui.screens.CheckingScreen
import com.example.ui.screens.ResultScreen
import com.example.ui.screens.ShareScreen
import com.example.ui.screens.StartScreen
import com.example.ui.screens.WhyScreen

object NavRoutes {
    const val START = "start"
    const val CHECKING = "checking"
    const val RESULT = "result"
    const val WHY = "why"
    const val SHARE = "share"
}

@Composable
fun PhoneCheckNavHost(
    viewModel: PhoneCheckViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    NavHost(
        navController = navController,
        startDestination = NavRoutes.START,
    ) {
        composable(NavRoutes.START) {
            StartScreen(
                onStartCheck = {
                    viewModel.prepareCheckingSession()
                    navController.navigate(NavRoutes.CHECKING) {
                        launchSingleTop = true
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

            BackHandler {
                viewModel.cancelChecking()
                navController.popBackStack(NavRoutes.START, inclusive = false)
            }

            CheckingScreen(
                uiState = uiState,
                onAllowUsageAccess = {
                    viewModel.markOpenedUsageSettings()
                    val intent = UsageStatsHelper.buildUsageAccessSettingsIntent(context).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                },
                onSkipUsageAccess = {
                    viewModel.skipUsagePermissionAndStart()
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
