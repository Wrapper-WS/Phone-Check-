package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.diagnostic.UsageStatsHelper
import com.example.model.CheckRoute
import com.example.model.PermissionGrants
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.RoundBackButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TealOnPrimary
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

private enum class PendingPermissionStep {
    NONE,
    MICROPHONE,
    CAMERA,
    USAGE_ACCESS,
}

private data class PermissionRowItem(
    val title: String,
    val reason: String,
    val granted: Boolean,
)

@Composable
fun PermissionsScreen(
    route: CheckRoute,
    onContinue: (PermissionGrants) -> Unit,
    onSkip: (PermissionGrants) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    skipAlreadyDone: Boolean = false,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var grants by remember(route) { mutableStateOf(readCurrentGrants(context)) }
    var currentStep by remember(route) { mutableStateOf(PendingPermissionStep.NONE) }
    var awaitingUsageSettings by remember(route) { mutableStateOf(false) }

    fun finishWithCurrentGrants(skippedRemaining: Boolean) {
        currentStep = PendingPermissionStep.NONE
        awaitingUsageSettings = false
        val latest = readCurrentGrants(context)
        val resolved = if (skippedRemaining) {
            latest.copy(
                usageAccessSkipped = !latest.usageAccessGranted,
                microphoneSkipped = route == CheckRoute.FULL && !latest.microphoneGranted,
                cameraSkipped = route == CheckRoute.FULL && !latest.cameraGranted,
            )
        } else {
            latest
        }
        grants = resolved
        if (skippedRemaining) {
            onSkip(resolved)
        } else {
            onContinue(resolved)
        }
    }

    lateinit var advanceSequence: (PendingPermissionStep) -> Unit

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        grants = readCurrentGrants(context)
        advanceSequence(PendingPermissionStep.USAGE_ACCESS)
    }

    val microphoneLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) {
        grants = readCurrentGrants(context)
        advanceSequence(PendingPermissionStep.CAMERA)
    }

    advanceSequence = { startingFrom ->
        val latest = readCurrentGrants(context)
        grants = latest

        when (startingFrom) {
            PendingPermissionStep.MICROPHONE -> {
                if (route == CheckRoute.FULL && !latest.microphoneGranted) {
                    currentStep = PendingPermissionStep.MICROPHONE
                    microphoneLauncher.launch(Manifest.permission.RECORD_AUDIO)
                } else {
                    advanceSequence(PendingPermissionStep.CAMERA)
                }
            }

            PendingPermissionStep.CAMERA -> {
                if (route == CheckRoute.FULL && !latest.cameraGranted) {
                    currentStep = PendingPermissionStep.CAMERA
                    cameraLauncher.launch(Manifest.permission.CAMERA)
                } else {
                    advanceSequence(PendingPermissionStep.USAGE_ACCESS)
                }
            }

            PendingPermissionStep.USAGE_ACCESS -> {
                if (!skipAlreadyDone && !latest.usageAccessGranted) {
                    currentStep = PendingPermissionStep.USAGE_ACCESS
                    awaitingUsageSettings = true
                    val intent = UsageStatsHelper.buildUsageAccessSettingsIntent(context).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    runCatching {
                        context.startActivity(intent)
                    }.onFailure {
                        awaitingUsageSettings = false
                        finishWithCurrentGrants(skippedRemaining = false)
                    }
                } else {
                    finishWithCurrentGrants(skippedRemaining = false)
                }
            }

            PendingPermissionStep.NONE -> {
                finishWithCurrentGrants(skippedRemaining = false)
            }
        }
    }

    DisposableEffect(lifecycleOwner, awaitingUsageSettings) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val updated = readCurrentGrants(context)
                grants = updated
                if (awaitingUsageSettings) {
                    awaitingUsageSettings = false
                    currentStep = PendingPermissionStep.NONE
                    onContinue(updated)
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val rows = remember(route, grants, skipAlreadyDone) {
        buildList {
            if (!skipAlreadyDone) {
                add(
                    PermissionRowItem(
                        title = context.getString(R.string.permissions_usage_title),
                        reason = context.getString(R.string.permissions_usage_reason),
                        granted = grants.usageAccessGranted,
                    ),
                )
            }
            if (route == CheckRoute.FULL && (!skipAlreadyDone || !grants.microphoneGranted)) {
                add(
                    PermissionRowItem(
                        title = context.getString(R.string.permissions_mic_title),
                        reason = context.getString(R.string.permissions_mic_reason),
                        granted = grants.microphoneGranted,
                    ),
                )
            }
            if (route == CheckRoute.FULL && (!skipAlreadyDone || !grants.cameraGranted)) {
                add(
                    PermissionRowItem(
                        title = context.getString(R.string.permissions_camera_title),
                        reason = context.getString(R.string.permissions_camera_reason),
                        granted = grants.cameraGranted,
                    ),
                )
            }
        }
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
                        RoundBackButton(
                            contentDescriptionText = stringResource(R.string.permissions_back_cd),
                            onClick = onBack,
                            testTag = "permissions_back_button",
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.permissions_heading),
                            style = MaterialTheme.typography.headlineLarge,
                            color = TextPrimary,
                            modifier = Modifier.testTag("permissions_heading"),
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("permissions_list_card"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = CardSurface),
                            border = BorderStroke(1.dp, BorderSlate),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 20.dp),
                            ) {
                                rows.forEachIndexed { index, item ->
                                    PermissionRow(item = item)
                                    if (index < rows.lastIndex) {
                                        HorizontalDivider(
                                            modifier = Modifier.padding(vertical = 16.dp),
                                            thickness = 1.dp,
                                            color = BorderSlate.copy(alpha = 0.6f),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        PrimaryTealButton(
                            text = stringResource(R.string.permissions_allow_continue_cta),
                            enabled = currentStep == PendingPermissionStep.NONE,
                            onClick = {
                                val firstStep = if (route == CheckRoute.FULL) {
                                    PendingPermissionStep.MICROPHONE
                                } else {
                                    PendingPermissionStep.USAGE_ACCESS
                                }
                                advanceSequence(firstStep)
                            },
                            testTag = "permissions_allow_continue_button",
                        )

                        Spacer(modifier = Modifier.height(8.dp))

                        TextButton(
                            onClick = { finishWithCurrentGrants(skippedRemaining = true) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("permissions_skip_button"),
                        ) {
                            Text(
                                text = stringResource(R.string.permissions_skip_cta),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = TextMuted,
                                ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    item: PermissionRowItem,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 2.dp)
                .size(24.dp)
                .background(
                    color = if (item.granted) TealPrimary else CardSurface,
                    shape = CircleShape,
                )
                .border(
                    width = 1.5.dp,
                    color = if (item.granted) TealPrimary else BorderSlate,
                    shape = CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (item.granted) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = stringResource(R.string.permissions_granted_cd),
                    tint = TealOnPrimary,
                    modifier = Modifier.size(16.dp),
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = item.reason,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                ),
                color = TextMuted,
            )
        }
    }
}

private fun readCurrentGrants(context: Context): PermissionGrants {
    val usageGranted = UsageStatsHelper.hasUsageAccess(context)
    val micGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.RECORD_AUDIO,
    ) == PackageManager.PERMISSION_GRANTED
    val cameraGranted = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.CAMERA,
    ) == PackageManager.PERMISSION_GRANTED
    return PermissionGrants(
        usageAccessGranted = usageGranted,
        microphoneGranted = micGranted,
        cameraGranted = cameraGranted,
    )
}
