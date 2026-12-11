package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.CheckRoute
import com.example.ui.components.PhoneCheckScaffold
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.RoundBackButton
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.TealOnPrimary
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary

@Composable
fun ChooseCheckScreen(
    selectedRoute: CheckRoute?,
    onSelectRoute: (CheckRoute) -> Unit,
    onContinue: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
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
                            contentDescriptionText = stringResource(R.string.choose_back_cd),
                            onClick = onBack,
                            testTag = "choose_back_button",
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        Text(
                            text = stringResource(R.string.choose_heading),
                            style = MaterialTheme.typography.headlineLarge,
                            color = TextPrimary,
                            modifier = Modifier.testTag("choose_heading"),
                        )

                        Spacer(modifier = Modifier.height(24.dp))

                        RouteOptionCard(
                            title = stringResource(R.string.choose_quick_title),
                            description = stringResource(R.string.choose_quick_desc),
                            badgeText = null,
                            selected = selectedRoute == CheckRoute.QUICK,
                            onClick = { onSelectRoute(CheckRoute.QUICK) },
                            testTag = "choose_quick_card",
                        )

                        Spacer(modifier = Modifier.height(16.dp))

                        RouteOptionCard(
                            title = stringResource(R.string.choose_full_title),
                            description = stringResource(R.string.choose_full_desc),
                            badgeText = stringResource(R.string.choose_full_badge),
                            selected = selectedRoute == CheckRoute.FULL,
                            onClick = { onSelectRoute(CheckRoute.FULL) },
                            testTag = "choose_full_card",
                        )

                        Spacer(modifier = Modifier.height(24.dp))
                    }

                    PrimaryTealButton(
                        text = stringResource(R.string.choose_continue_cta),
                        enabled = selectedRoute != null,
                        onClick = onContinue,
                        modifier = Modifier.padding(top = 8.dp),
                        testTag = "choose_continue_button",
                    )
                }
            }
        }
    }
}

@Composable
private fun RouteOptionCard(
    title: String,
    description: String,
    badgeText: String?,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val shape = RoundedCornerShape(20.dp)
    val interactionSource = remember { MutableInteractionSource() }
    val borderStroke = if (selected) {
        BorderStroke(2.dp, TealPrimary)
    } else {
        BorderStroke(1.dp, BorderSlate)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = TealPrimary),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .testTag(testTag),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = CardSurface),
        border = borderStroke,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )

                    if (badgeText != null) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Box(
                            modifier = Modifier
                                .background(
                                    color = TealPrimary.copy(alpha = 0.16f),
                                    shape = RoundedCornerShape(percent = 50),
                                )
                                .border(
                                    width = 1.dp,
                                    color = TealPrimary.copy(alpha = 0.45f),
                                    shape = RoundedCornerShape(percent = 50),
                                )
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                        ) {
                            Text(
                                text = badgeText,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = TealPrimary,
                                ),
                                maxLines = 1,
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Box(
                    modifier = Modifier
                        .size(24.dp)
                        .background(
                            color = if (selected) TealPrimary else CardSurface,
                            shape = CircleShape,
                        )
                        .border(
                            width = 1.5.dp,
                            color = if (selected) TealPrimary else BorderSlate,
                            shape = CircleShape,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = TealOnPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Text(
                text = description,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 15.sp,
                    lineHeight = 22.sp,
                ),
                color = TextMuted,
            )
        }
    }
}
