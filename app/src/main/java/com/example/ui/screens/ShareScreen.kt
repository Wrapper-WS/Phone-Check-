package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.diagnostic.SaveGalleryOutcome
import com.example.diagnostic.ShareHelper
import com.example.model.PhoneCheckResult
import com.example.model.ShareCardCopy
import com.example.model.ShareCardStyle
import com.example.ui.components.HalfCircleGauge
import com.example.ui.components.PrimaryTealButton
import com.example.ui.components.SecondaryOutlineButton
import com.example.ui.theme.BgMidnight
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.CardSurface
import com.example.ui.theme.GaugeTeal
import com.example.ui.theme.InterFontFamily
import com.example.ui.theme.SpaceGroteskFontFamily
import com.example.ui.theme.TealOnPrimary
import com.example.ui.theme.TealPrimary
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import kotlinx.coroutines.launch

@Composable
fun ShareScreen(
    result: PhoneCheckResult,
    cardCopy: ShareCardCopy,
    onAnotherLine: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()

    var ownerName by remember { mutableStateOf("") }
    var selectedStyle by remember { mutableStateOf(ShareCardStyle.DARK) }
    var isBusy by remember { mutableStateOf(false) }
    var galleryStatusMessage by remember { mutableStateOf<String?>(null) }
    var gallerySuccess by remember { mutableStateOf(false) }
    var pendingFallbackBitmap by remember { mutableStateOf<Bitmap?>(null) }

    val savedMessage = stringResource(R.string.share_saved_gallery_message)
    val saveErrorMessage = stringResource(R.string.share_save_error_message)

    val createDocumentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("image/png"),
    ) { uri ->
        val bmp = pendingFallbackBitmap
        pendingFallbackBitmap = null
        if (uri != null && bmp != null) {
            scope.launch {
                val ok = ShareHelper.writeBitmapToUri(context, uri, bmp)
                gallerySuccess = ok
                galleryStatusMessage = if (ok) savedMessage else saveErrorMessage
            }
        } else {
            if (bmp != null && !bmp.isRecycled) {
                bmp.recycle()
            }
        }
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = BgMidnight,
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing),
        ) {
            val horizontalPad = if (maxWidth < 340.dp) 16.dp else 24.dp

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = horizontalPad, vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Top bar with round 44dp Back button
                Row(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val backCd = stringResource(R.string.share_back_cd)
                    val interactionSource = remember { MutableInteractionSource() }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(
                                interactionSource = interactionSource,
                                indication = ripple(color = TextPrimary),
                                role = Role.Button,
                                onClick = onBack,
                            )
                            .semantics { contentDescription = backCd }
                            .testTag("share_back_button"),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .background(color = CardSurface, shape = CircleShape)
                                .border(width = 1.dp, color = BorderSlate, shape = CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = null,
                                tint = TextPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Text(
                        text = stringResource(R.string.share_screen_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = TextPrimary,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Optional Name Field above the card (session-only, never saved)
                OutlinedTextField(
                    value = ownerName,
                    onValueChange = { updated ->
                        if (updated.length <= 28) {
                            ownerName = updated
                            galleryStatusMessage = null
                        }
                    },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.share_name_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextMuted,
                        )
                    },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        fontSize = 15.sp,
                        color = TextPrimary,
                    ),
                    trailingIcon = {
                        if (ownerName.isNotEmpty()) {
                            IconButton(
                                onClick = { ownerName = "" },
                                modifier = Modifier.testTag("share_name_clear"),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.share_name_clear_cd),
                                    tint = TextMuted,
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { focusManager.clearFocus() },
                    ),
                    shape = RoundedCornerShape(16.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = CardSurface,
                        unfocusedContainerColor = CardSurface,
                        focusedBorderColor = TealPrimary,
                        unfocusedBorderColor = BorderSlate,
                        cursorColor = TealPrimary,
                        focusedTextColor = TextPrimary,
                        unfocusedTextColor = TextPrimary,
                    ),
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth()
                        .testTag("share_name_input"),
                )

                Spacer(modifier = Modifier.height(18.dp))

                // Large 9:16 Share Card Preview (~80% screen width with soft shadow)
                ShareCardPreview(
                    result = result,
                    copy = cardCopy,
                    style = selectedStyle,
                    ownerName = ownerName,
                    modifier = Modifier
                        .widthIn(max = 420.dp)
                        .fillMaxWidth(0.80f)
                        .testTag("share_card_preview"),
                )

                Spacer(modifier = Modifier.height(10.dp))

                // Small "Another line" text button
                TextButton(
                    onClick = {
                        galleryStatusMessage = null
                        onAnotherLine()
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("share_another_line_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = null,
                        tint = TealPrimary,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(R.string.share_another_line_cta),
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontWeight = FontWeight.Medium,
                            color = TealPrimary,
                        ),
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Style toggle row: Dark / Teal
                Row(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .background(color = CardSurface, shape = RoundedCornerShape(percent = 50))
                        .border(width = 1.dp, color = BorderSlate, shape = RoundedCornerShape(percent = 50))
                        .padding(4.dp)
                        .testTag("share_style_toggle"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    StyleOptionChip(
                        label = stringResource(R.string.share_theme_dark),
                        selected = selectedStyle == ShareCardStyle.DARK,
                        onClick = {
                            selectedStyle = ShareCardStyle.DARK
                            galleryStatusMessage = null
                        },
                        testTag = "share_style_dark",
                    )
                    StyleOptionChip(
                        label = stringResource(R.string.share_theme_teal),
                        selected = selectedStyle == ShareCardStyle.TEAL,
                        onClick = {
                            selectedStyle = ShareCardStyle.TEAL
                            galleryStatusMessage = null
                        },
                        testTag = "share_style_teal",
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Action Buttons
                Column(
                    modifier = Modifier
                        .widthIn(max = 600.dp)
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    PrimaryTealButton(
                        text = stringResource(R.string.share_whatsapp_cta),
                        enabled = !isBusy,
                        onClick = {
                            if (isBusy) return@PrimaryTealButton
                            focusManager.clearFocus()
                            isBusy = true
                            scope.launch {
                                try {
                                    val uri = ShareHelper.createShareUri(
                                        context = context,
                                        result = result,
                                        copy = cardCopy,
                                        style = selectedStyle,
                                        ownerName = ownerName,
                                    )
                                    ShareHelper.launchWhatsAppOrFallback(
                                        context = context,
                                        imageUri = uri,
                                        score = result.totalScore,
                                        ownerName = ownerName,
                                    )
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        testTag = "share_whatsapp_button",
                    )

                    Spacer(modifier = Modifier.height(10.dp))

                    SecondaryOutlineButton(
                        text = stringResource(R.string.share_save_gallery_cta),
                        enabled = !isBusy,
                        onClick = {
                            if (isBusy) return@SecondaryOutlineButton
                            focusManager.clearFocus()
                            isBusy = true
                            scope.launch {
                                try {
                                    when (
                                        val outcome = ShareHelper.saveToGallery(
                                            context = context,
                                            result = result,
                                            copy = cardCopy,
                                            style = selectedStyle,
                                            ownerName = ownerName,
                                        )
                                    ) {
                                        SaveGalleryOutcome.Saved -> {
                                            gallerySuccess = true
                                            galleryStatusMessage = savedMessage
                                        }

                                        is SaveGalleryOutcome.NeedsDocumentFallback -> {
                                            pendingFallbackBitmap = outcome.bitmap
                                            createDocumentLauncher.launch(outcome.fileName)
                                        }

                                        SaveGalleryOutcome.Failed -> {
                                            gallerySuccess = false
                                            galleryStatusMessage = saveErrorMessage
                                        }
                                    }
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        testTag = "share_save_gallery_button",
                    )

                    AnimatedVisibility(
                        visible = galleryStatusMessage != null,
                        enter = fadeIn(),
                    ) {
                        Row(
                            modifier = Modifier
                                .padding(top = 10.dp)
                                .testTag("share_gallery_status"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            if (gallerySuccess) {
                                Icon(
                                    imageVector = Icons.Rounded.Check,
                                    contentDescription = null,
                                    tint = TealPrimary,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                            }
                            Text(
                                text = galleryStatusMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = FontWeight.Medium,
                                    color = if (gallerySuccess) TealPrimary else TextMuted,
                                ),
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    TextButton(
                        onClick = {
                            if (isBusy) return@TextButton
                            focusManager.clearFocus()
                            isBusy = true
                            scope.launch {
                                try {
                                    val uri = ShareHelper.createShareUri(
                                        context = context,
                                        result = result,
                                        copy = cardCopy,
                                        style = selectedStyle,
                                        ownerName = ownerName,
                                    )
                                    ShareHelper.launchSystemShareSheet(
                                        context = context,
                                        imageUri = uri,
                                        score = result.totalScore,
                                        ownerName = ownerName,
                                    )
                                } finally {
                                    isBusy = false
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("share_somewhere_else_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.share_somewhere_else_cta),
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

@Composable
private fun StyleOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (selected) TealPrimary else Color.Transparent)
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = if (selected) TealOnPrimary else TextPrimary),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 22.dp, vertical = 9.dp)
            .testTag(testTag),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = if (selected) TealOnPrimary else TextMuted,
            ),
        )
    }
}

@Composable
private fun ShareCardPreview(
    result: PhoneCheckResult,
    copy: ShareCardCopy,
    style: ShareCardStyle,
    ownerName: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(20.dp)
    val shadowColor = if (style == ShareCardStyle.TEAL) {
        TealPrimary.copy(alpha = 0.40f)
    } else {
        Color.Black.copy(alpha = 0.75f)
    }
    val borderStroke = if (style == ShareCardStyle.TEAL) {
        BorderStroke(1.dp, TealPrimary.copy(alpha = 0.35f))
    } else {
        BorderStroke(1.dp, BorderSlate)
    }

    BoxWithConstraints(
        modifier = modifier
            .shadow(
                elevation = 24.dp,
                shape = shape,
                ambientColor = shadowColor,
                spotColor = shadowColor,
            )
            .aspectRatio(390f / 693f)
            .clip(shape)
            .border(borderStroke, shape)
            .drawBehind {
                when (style) {
                    ShareCardStyle.DARK -> {
                        drawRect(color = BgMidnight)
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0xFF12324A),
                                    0.50f to Color(0xFF0E1D31),
                                    1.0f to BgMidnight,
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.25f),
                                radius = size.height * 0.55f,
                            ),
                        )
                    }

                    ShareCardStyle.TEAL -> {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color(0xFF0F5753),
                                    0.52f to Color(0xFF0E3240),
                                    1.0f to BgMidnight,
                                ),
                            ),
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to GaugeTeal.copy(alpha = 0.28f),
                                    0.55f to GaugeTeal.copy(alpha = 0.08f),
                                    1.0f to Color.Transparent,
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.22f),
                                radius = size.height * 0.48f,
                            ),
                        )
                    }
                }
            },
    ) {
        val scale = maxWidth.value / 390f
        val mutedCardText = if (style == ShareCardStyle.TEAL) Color(0xFFCBD5E1) else TextMuted
        val cleanName = ownerName.trim()

        var headlineBaseSize by remember(copy.headline, scale) {
            mutableFloatStateOf(27f)
        }
        var supportBaseSize by remember(copy.supportingLine, scale) {
            mutableFloatStateOf(15f)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    horizontal = (28f * scale).dp,
                    vertical = (28f * scale).dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.share_card_brand),
                    fontFamily = SpaceGroteskFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = (18f * scale).sp,
                    color = TextPrimary,
                )
                Text(
                    text = stringResource(R.string.share_card_subtitle),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = (13.5f * scale).sp,
                    color = mutedCardText,
                )
            }

            Spacer(modifier = Modifier.weight(0.55f))

            // Gauge at final score
            HalfCircleGauge(
                progress = (result.totalScore.coerceIn(0, 100)) / 100f,
                modifier = Modifier.width((225f * scale).dp),
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = result.totalScore.toString(),
                        fontFamily = SpaceGroteskFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = (50f * scale).sp,
                        lineHeight = (52f * scale).sp,
                        color = TextPrimary,
                    )
                    Text(
                        text = stringResource(R.string.result_out_of_100),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = (13.5f * scale).sp,
                        color = mutedCardText,
                    )
                }
            }

            Spacer(modifier = Modifier.height((14f * scale).dp))

            // Band Chip
            Box(
                modifier = Modifier
                    .background(
                        color = result.band.color.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(percent = 50),
                    )
                    .border(
                        width = 1.dp,
                        color = result.band.color.copy(alpha = 0.52f),
                        shape = RoundedCornerShape(percent = 50),
                    )
                    .padding(
                        horizontal = (18f * scale).dp,
                        vertical = (7f * scale).dp,
                    ),
            ) {
                Text(
                    text = result.band.label,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (14f * scale).sp,
                    color = result.band.color,
                )
            }

            Spacer(modifier = Modifier.weight(0.65f))

            // Optional "[Name]'s phone" above headline
            if (cleanName.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.share_card_owner_label, cleanName),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = (14f * scale).sp,
                    color = mutedCardText,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("share_card_owner_name"),
                )
                Spacer(modifier = Modifier.height((8f * scale).dp))
            }

            // Big Headline (auto-shrinks if needed to stay within 3 lines)
            Text(
                text = copy.headline,
                fontFamily = SpaceGroteskFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (headlineBaseSize * scale).sp,
                lineHeight = ((headlineBaseSize + 4f) * scale).sp,
                color = TextPrimary,
                textAlign = TextAlign.Center,
                maxLines = 3,
                onTextLayout = { layoutResult ->
                    if ((layoutResult.hasVisualOverflow || layoutResult.lineCount > 3) && headlineBaseSize > 18f) {
                        headlineBaseSize = (headlineBaseSize - 1.5f).coerceAtLeast(18f)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("share_card_headline"),
            )

            Spacer(modifier = Modifier.height((12f * scale).dp))

            // Supporting Line
            Text(
                text = copy.supportingLine,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = (supportBaseSize * scale).sp,
                lineHeight = ((supportBaseSize + 5.5f) * scale).sp,
                color = mutedCardText,
                textAlign = TextAlign.Center,
                maxLines = 3,
                onTextLayout = { layoutResult ->
                    if ((layoutResult.hasVisualOverflow || layoutResult.lineCount > 3) && supportBaseSize > 12f) {
                        supportBaseSize = (supportBaseSize - 1f).coerceAtLeast(12f)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("share_card_supporting"),
            )

            Spacer(modifier = Modifier.weight(0.95f))

            // Bottom Divider + Footer CTA
            HorizontalDivider(
                thickness = 1.dp,
                color = if (style == ShareCardStyle.TEAL) {
                    TextPrimary.copy(alpha = 0.20f)
                } else {
                    BorderSlate
                },
            )

            Spacer(modifier = Modifier.height((16f * scale).dp))

            Text(
                text = stringResource(R.string.share_card_footer_title),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = (15.5f * scale).sp,
                color = TextPrimary,
                textAlign = TextAlign.Center,
            )

            Spacer(modifier = Modifier.height((4f * scale).dp))

            Text(
                text = stringResource(R.string.share_card_footer_subtitle),
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = (13.5f * scale).sp,
                color = mutedCardText,
                textAlign = TextAlign.Center,
            )
        }
    }
}
