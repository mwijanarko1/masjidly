package com.mikhailspeaks.masjidly.features.share

import android.content.Context
import android.graphics.Bitmap
import androidx.core.graphics.withClip
import android.graphics.Path
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import com.mikhailspeaks.masjidly.R
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.ui.theme.localeFontScale
import kotlin.math.roundToInt

data class PrayerShareColors(val top: Int, val bottom: Int, val text: Int)

/** Draws the shared card. Layout mirrors the iOS card at 3x (360 pt wide). */
object PrayerShareCardRenderer {
    private const val WIDTH = 1080
    private const val PADDING = 60f
    private const val PANEL_PADDING = 54f
    private const val HEADER_PADDING = 42f
    private const val SECTION_GAP = 36f
    private const val FOOTER_PADDING_X = 48f
    private const val FOOTER_PADDING_Y = 21f
    private const val ADHAN_WIDTH = 228f
    private const val IQAMAH_WIDTH = 336f
    private const val COLUMN_GAP = 18f

    fun render(context: Context, card: PrayerShareCard, colors: PrayerShareColors, language: AppLanguage): Bitmap {
        val locale = language.resolvedLocale()
        val rightToLeft = language == AppLanguage.ARABIC || language == AppLanguage.URDU
        val scale = 3f * localeFontScale(locale)

        fun paint(size: Float, font: Int, opacity: Float = 1f) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = ResourcesCompat.getFont(context, font)
            textSize = size * scale
            color = ColorUtils.setAlphaComponent(colors.text, (opacity * 255).roundToInt())
            fontFeatureSettings = "tnum"
        }

        val headerWidth = (WIDTH - 2 * PADDING - 2 * HEADER_PADDING).toInt()

        fun block(text: String, paint: TextPaint): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, headerWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .build()

        val header = listOf(
            block(card.mosqueName, paint(22f, R.font.gill_sans_semibold)),
            block(card.gregorianDate, paint(15f, R.font.gill_sans_regular)),
            block(card.hijriDate, paint(13f, R.font.gill_sans_regular, 0.65f)),
        )
        val footer = block("masjidly.com", paint(12f, R.font.gill_sans_regular, 0.7f))
        val columnPaint = paint(12f, R.font.gill_sans_regular, 0.65f)
        val rowPaint = paint(17f, R.font.gill_sans_regular)
        val columnHeight = 24f * scale
        val rowHeight = 30f * scale

        val headerHeight = header.sumOf { it.height } + 24 + 2 * HEADER_PADDING
        val panelHeight = columnHeight + rowHeight * card.rows.size + 2 * PANEL_PADDING
        val footerHeight = footer.height + 2 * FOOTER_PADDING_Y
        val height =
            (PADDING + headerHeight + SECTION_GAP + panelHeight + SECTION_GAP + footerHeight + PADDING).roundToInt()

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawPaint(
            Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, height.toFloat(), colors.top, colors.bottom, Shader.TileMode.CLAMP)
            },
        )

        canvas.drawGlass(RectF(PADDING, PADDING, WIDTH - PADDING, PADDING + headerHeight), 84f)
        var headerTop = PADDING + HEADER_PADDING
        header.forEach { layout ->
            canvas.withTranslation(PADDING + HEADER_PADDING, headerTop) { layout.draw(this) }
            headerTop += layout.height + 12
        }

        val y = PADDING + headerHeight + SECTION_GAP
        canvas.drawGlass(RectF(PADDING, y, WIDTH - PADDING, y + panelHeight), 96f)

        val start = PADDING + PANEL_PADDING
        val end = WIDTH - PADDING - PANEL_PADDING
        val iqamahStart = end - IQAMAH_WIDTH
        val adhanStart = iqamahStart - COLUMN_GAP - ADHAN_WIDTH
        val nameWidth = adhanStart - COLUMN_GAP - start

        /** Draws one cell. `from` is measured from the reading edge, so RTL mirrors the columns. */
        fun cell(text: String, paint: TextPaint, from: Float, width: Float, baseline: Float, centered: Boolean) {
            val fitted = TextPaint(paint)
            val measured = fitted.measureText(text)
            if (measured > width) fitted.textSize *= width / measured
            val left = if (rightToLeft) WIDTH - from - width else from
            fitted.textAlign = when {
                centered -> Paint.Align.CENTER
                rightToLeft -> Paint.Align.RIGHT
                else -> Paint.Align.LEFT
            }
            val x = when (fitted.textAlign) {
                Paint.Align.CENTER -> left + width / 2
                Paint.Align.RIGHT -> left + width
                else -> left
            }
            canvas.drawText(text, x, baseline, fitted)
        }

        fun line(name: String, adhan: String, iqamah: String, paint: TextPaint, top: Float, lineHeight: Float) {
            val baseline = top + lineHeight / 2 - (paint.ascent() + paint.descent()) / 2
            cell(name, paint, start, nameWidth, baseline, centered = false)
            cell(adhan, paint, adhanStart, ADHAN_WIDTH, baseline, centered = true)
            cell(iqamah, paint, iqamahStart, IQAMAH_WIDTH, baseline, centered = true)
        }

        var rowTop = y + PANEL_PADDING
        line(
            LocaleStrings.t("timetable.header.prayer", language),
            LocaleStrings.t("timetable.header.adhan", language),
            LocaleStrings.t("timetable.header.iqamah", language),
            columnPaint,
            rowTop,
            columnHeight,
        )
        rowTop += columnHeight
        card.rows.forEach { row ->
            line(row.name, row.adhan, row.iqamah ?: "-", rowPaint, rowTop, rowHeight)
            rowTop += rowHeight
        }

        val footerTop = y + panelHeight + SECTION_GAP
        val capsuleWidth = footer.getLineWidth(0) + 2 * FOOTER_PADDING_X
        canvas.drawGlass(
            RectF((WIDTH - capsuleWidth) / 2, footerTop, (WIDTH + capsuleWidth) / 2, footerTop + footerHeight),
            footerHeight / 2,
        )
        canvas.withTranslation(PADDING + HEADER_PADDING, footerTop + FOOTER_PADDING_Y) { footer.draw(this) }
        return bitmap
    }

    /** iOS `shareGlass`: tinted fill, soft inner and outer shadows, and a bright top and bottom edge. */
    private fun Canvas.drawGlass(rect: RectF, radius: Float) {
        val shape = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        fun white(alpha: Float) = ColorUtils.setAlphaComponent(Color.WHITE, (alpha * 255).roundToInt())

        // Outer shadow, kept out of the translucent fill.
        withClip(rect.left - 60f, rect.top - 60f, rect.right + 60f, rect.bottom + 60f) {
            clipOutPath(shape)
            drawPath(
                shape,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    setShadowLayer(30f, 0f, 18f, ColorUtils.setAlphaComponent(Color.BLACK, 64))
                },
            )
        }
        drawPath(shape, Paint(Paint.ANTI_ALIAS_FLAG).apply { color = white(0.12f) })
        // Inner shadow: a blurred white stroke of which only the inside shows.
        withClip(shape) {
            translate(0f, 6f)
            drawPath(
                shape,
                Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    style = Paint.Style.STROKE
                    strokeWidth = 18f
                    color = white(0.22f)
                    maskFilter = BlurMaskFilter(24f, BlurMaskFilter.Blur.NORMAL)
                },
            )
        }
        drawPath(
            shape,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 3f
                shader = LinearGradient(
                    0f, rect.top, 0f, rect.bottom,
                    intArrayOf(white(0.55f), white(0.08f), white(0.35f)),
                    null,
                    Shader.TileMode.CLAMP,
                )
            },
        )
    }
}
