package com.mikhailspeaks.masjidly.features.share

import android.content.Context
import android.graphics.Bitmap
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
    private const val PANEL_PADDING = 42f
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

        fun block(text: String, paint: TextPaint): StaticLayout =
            StaticLayout.Builder.obtain(text, 0, text.length, paint, (WIDTH - 2 * PADDING).toInt())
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

        val headerHeight = header.sumOf { it.height } + 24
        val panelHeight = columnHeight + rowHeight * card.rows.size + 2 * PANEL_PADDING
        val height = (PADDING + headerHeight + 54 + panelHeight + 54 + footer.height + PADDING).roundToInt()

        val bitmap = Bitmap.createBitmap(WIDTH, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawPaint(
            Paint().apply {
                shader = LinearGradient(0f, 0f, 0f, height.toFloat(), colors.top, colors.bottom, Shader.TileMode.CLAMP)
            },
        )

        var y = PADDING
        header.forEach { layout ->
            canvas.withTranslation(PADDING, y) { layout.draw(this) }
            y += layout.height + 12
        }
        y += 54

        canvas.drawRoundRect(
            RectF(PADDING, y, WIDTH - PADDING, y + panelHeight),
            48f,
            48f,
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = ColorUtils.setAlphaComponent(Color.WHITE, 46) },
        )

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

        canvas.withTranslation(PADDING, y + panelHeight + 54) { footer.draw(this) }
        return bitmap
    }
}
