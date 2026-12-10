package com.example.diagnostic

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.os.Build
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.res.ResourcesCompat
import com.example.R
import com.example.model.PhoneCheckResult
import com.example.model.ShareCardCopy
import com.example.model.ShareCardStyle
import com.example.ui.theme.BgMidnight
import com.example.ui.theme.BorderSlate
import com.example.ui.theme.GaugeAmber
import com.example.ui.theme.GaugeRed
import com.example.ui.theme.GaugeTeal
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TrackNavy

object ShareCardRenderer {

    private const val WIDTH = 1080
    private const val HEIGHT = 1920

    fun renderBitmap(
        context: Context,
        result: PhoneCheckResult,
        copy: ShareCardCopy,
        style: ShareCardStyle,
        ownerName: String = "",
    ): Bitmap {
        val bitmap = Bitmap.createBitmap(WIDTH, HEIGHT, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        val spaceBase = ResourcesCompat.getFont(context, R.font.space_grotesk) ?: Typeface.DEFAULT
        val interBase = ResourcesCompat.getFont(context, R.font.inter) ?: Typeface.DEFAULT

        val spaceBold = createWeightedTypeface(spaceBase, 700, Typeface.BOLD)
        val interRegular = createWeightedTypeface(interBase, 400, Typeface.NORMAL)
        val interMedium = createWeightedTypeface(interBase, 500, Typeface.NORMAL)
        val interSemiBold = createWeightedTypeface(interBase, 600, Typeface.BOLD)

        drawBackground(canvas, style)

        val primaryTextColor = TextPrimary.toArgb()
        val mutedColor = if (style == ShareCardStyle.TEAL) 0xFFCBD5E1.toInt() else TextMuted.toArgb()
        val horizontalMargin = 84f

        // Top Row
        val brandPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            textSize = 50f
            typeface = spaceBold
            textAlign = Paint.Align.LEFT
        }
        canvas.drawText(
            context.getString(R.string.share_card_brand),
            horizontalMargin,
            138f,
            brandPaint,
        )

        val subtitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 38f
            typeface = interMedium
            textAlign = Paint.Align.RIGHT
        }
        canvas.drawText(
            context.getString(R.string.share_card_subtitle),
            WIDTH - horizontalMargin,
            136f,
            subtitlePaint,
        )

        // Half-circle Gauge at Final Score
        val gaugeCenterX = WIDTH / 2f
        val gaugeCenterY = 640f
        val gaugeRadius = 310f
        val gaugeStroke = 46f
        val arcRect = RectF(
            gaugeCenterX - gaugeRadius,
            gaugeCenterY - gaugeRadius,
            gaugeCenterX + gaugeRadius,
            gaugeCenterY + gaugeRadius,
        )

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = gaugeStroke
            strokeCap = Paint.Cap.ROUND
            color = if (style == ShareCardStyle.TEAL) 0xAA102A3A.toInt() else TrackNavy.toArgb()
        }
        canvas.drawArc(arcRect, 180f, 180f, false, trackPaint)

        val progress = (result.totalScore.coerceIn(0, 100)) / 100f
        if (progress > 0.002f) {
            val sweepShader = SweepGradient(
                gaugeCenterX,
                gaugeCenterY,
                intArrayOf(
                    GaugeTeal.toArgb(),
                    GaugeTeal.toArgb(),
                    GaugeRed.toArgb(),
                    GaugeRed.toArgb(),
                    GaugeAmber.toArgb(),
                    GaugeTeal.toArgb(),
                ),
                floatArrayOf(0.00f, 0.25f, 0.45f, 0.50f, 0.75f, 1.00f),
            )
            val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = gaugeStroke
                strokeCap = Paint.Cap.ROUND
                shader = sweepShader
            }
            canvas.drawArc(arcRect, 180f, 180f * progress, false, fillPaint)
        }

        // Big score number and "out of 100" inside gauge
        val scorePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            textSize = 148f
            typeface = spaceBold
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(result.totalScore.toString(), gaugeCenterX, 578f, scorePaint)

        val outOfPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 38f
            typeface = interMedium
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            context.getString(R.string.result_out_of_100),
            gaugeCenterX,
            636f,
            outOfPaint,
        )

        // Band Label Chip
        val bandColorInt = result.band.color.toArgb()
        val chipTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = bandColorInt
            textSize = 40f
            typeface = interSemiBold
            textAlign = Paint.Align.CENTER
        }
        val chipTextWidth = chipTextPaint.measureText(result.band.label)
        val chipWidth = chipTextWidth + 96f
        val chipHeight = 82f
        val chipTop = 716f
        val chipRect = RectF(
            gaugeCenterX - chipWidth / 2f,
            chipTop,
            gaugeCenterX + chipWidth / 2f,
            chipTop + chipHeight,
        )

        val chipFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(bandColorInt, 0.16f)
            this.style = Paint.Style.FILL
        }
        canvas.drawRoundRect(chipRect, chipHeight / 2f, chipHeight / 2f, chipFillPaint)

        val chipBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(bandColorInt, 0.52f)
            this.style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        canvas.drawRoundRect(chipRect, chipHeight / 2f, chipHeight / 2f, chipBorderPaint)

        val chipBaseline = chipRect.centerY() - (chipTextPaint.descent() + chipTextPaint.ascent()) / 2f
        canvas.drawText(result.band.label, gaugeCenterX, chipBaseline, chipTextPaint)

        // Middle copy block: optional "[Name]'s phone" + Headline (<= 3 lines) + Supporting line
        val cleanName = ownerName.trim()
        val maxCopyWidth = (WIDTH - horizontalMargin * 2).toInt()
        val nameLabel = if (cleanName.isNotEmpty()) {
            context.getString(R.string.share_card_owner_label, cleanName)
        } else {
            null
        }

        val nameLayout = nameLabel?.let { label ->
            val namePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = mutedColor
                textSize = 40f
                typeface = interMedium
            }
            StaticLayout.Builder
                .obtain(label, 0, label.length, namePaint, maxCopyWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setMaxLines(1)
                .build()
        }

        val headlineLayout = buildFittingLayout(
            text = copy.headline,
            width = maxCopyWidth,
            typeface = spaceBold,
            color = primaryTextColor,
            startSizePx = 80f,
            minSizePx = 56f,
            lineMultiplier = 1.12f,
            maxLines = 3,
        )

        val supportLayout = buildFittingLayout(
            text = copy.supportingLine,
            width = maxCopyWidth,
            typeface = interRegular,
            color = mutedColor,
            startSizePx = 44f,
            minSizePx = 36f,
            lineMultiplier = 1.30f,
            maxLines = 3,
        )

        val nameGap = if (nameLayout != null) 24f else 0f
        val supportGap = 38f
        val blockHeight = (nameLayout?.height?.toFloat() ?: 0f) +
            nameGap +
            headlineLayout.height.toFloat() +
            supportGap +
            supportLayout.height.toFloat()

        val middleZoneTop = chipTop + chipHeight + 52f
        val dividerY = 1624f
        val middleZoneBottom = dividerY - 52f
        val blockStartY = middleZoneTop + ((middleZoneBottom - middleZoneTop) - blockHeight).coerceAtLeast(0f) / 2f

        var cursorY = blockStartY
        if (nameLayout != null) {
            canvas.save()
            canvas.translate(horizontalMargin, cursorY)
            nameLayout.draw(canvas)
            canvas.restore()
            cursorY += nameLayout.height + nameGap
        }

        canvas.save()
        canvas.translate(horizontalMargin, cursorY)
        headlineLayout.draw(canvas)
        canvas.restore()
        cursorY += headlineLayout.height + supportGap

        canvas.save()
        canvas.translate(horizontalMargin, cursorY)
        supportLayout.draw(canvas)
        canvas.restore()

        // Bottom Divider + Footer CTA
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (style == ShareCardStyle.TEAL) {
                withAlpha(primaryTextColor, 0.20f)
            } else {
                BorderSlate.toArgb()
            }
            strokeWidth = 3f
        }
        canvas.drawLine(horizontalMargin, dividerY, WIDTH - horizontalMargin, dividerY, dividerPaint)

        val footerTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = primaryTextColor
            textSize = 44f
            typeface = interSemiBold
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            context.getString(R.string.share_card_footer_title),
            gaugeCenterX,
            1718f,
            footerTitlePaint,
        )

        val footerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = mutedColor
            textSize = 38f
            typeface = interRegular
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(
            context.getString(R.string.share_card_footer_subtitle),
            gaugeCenterX,
            1784f,
            footerSubPaint,
        )

        return bitmap
    }

    private fun buildFittingLayout(
        text: String,
        width: Int,
        typeface: Typeface,
        color: Int,
        startSizePx: Float,
        minSizePx: Float,
        lineMultiplier: Float,
        maxLines: Int,
    ): StaticLayout {
        var size = startSizePx
        while (size > minSizePx) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                this.color = color
                textSize = size
                this.typeface = typeface
            }
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0f, lineMultiplier)
                .build()
            if (layout.lineCount <= maxLines) {
                return layout
            }
            size -= 4f
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = minSizePx
            this.typeface = typeface
        }
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, lineMultiplier)
            .setMaxLines(maxLines)
            .build()
    }

    private fun drawBackground(canvas: Canvas, style: ShareCardStyle) {
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        when (style) {
            ShareCardStyle.DARK -> {
                bgPaint.color = BgMidnight.toArgb()
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), bgPaint)

                val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        WIDTH * 0.5f,
                        HEIGHT * 0.25f,
                        HEIGHT * 0.55f,
                        intArrayOf(
                            0xFF12324A.toInt(),
                            0xFF0E1D31.toInt(),
                            BgMidnight.toArgb(),
                        ),
                        floatArrayOf(0.0f, 0.50f, 1.0f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), glowPaint)
            }

            ShareCardStyle.TEAL -> {
                val linearPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f,
                        0f,
                        0f,
                        HEIGHT.toFloat(),
                        intArrayOf(
                            0xFF0F5753.toInt(),
                            0xFF0E3240.toInt(),
                            BgMidnight.toArgb(),
                        ),
                        floatArrayOf(0.0f, 0.52f, 1.0f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), linearPaint)

                val tealGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        WIDTH * 0.5f,
                        HEIGHT * 0.22f,
                        HEIGHT * 0.48f,
                        intArrayOf(
                            withAlpha(GaugeTeal.toArgb(), 0.28f),
                            withAlpha(GaugeTeal.toArgb(), 0.08f),
                            0x000B1220,
                        ),
                        floatArrayOf(0.0f, 0.55f, 1.0f),
                        Shader.TileMode.CLAMP,
                    )
                }
                canvas.drawRect(0f, 0f, WIDTH.toFloat(), HEIGHT.toFloat(), tealGlowPaint)
            }
        }
    }

    private fun createWeightedTypeface(base: Typeface, weight: Int, fallbackStyle: Int): Typeface {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base, weight, false)
        } else {
            Typeface.create(base, fallbackStyle)
        }
    }

    private fun withAlpha(color: Int, alpha: Float): Int {
        val a = (alpha.coerceIn(0f, 1f) * 255).toInt()
        return (color and 0x00FFFFFF) or (a shl 24)
    }
}
