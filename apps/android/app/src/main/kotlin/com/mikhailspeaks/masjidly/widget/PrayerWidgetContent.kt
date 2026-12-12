package com.mikhailspeaks.masjidly.widget

import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.LocalContext
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.LocalSize
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mikhailspeaks.masjidly.MainActivity
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun PrayerWidgetContent(
    state: WidgetPrayerState,
    language: AppLanguage,
    family: MasjidlyWidgetFamily,
    now: Instant = Instant.now(),
) {
    val context = LocalContext.current
    val appearance = WidgetThemeResolver.resolvedAppearance(context, state.prayerId)
    val palette = WidgetPalette.from(appearance)
    val locale = language.resolvedLocale()
    val openApp = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
    )

    WidgetSkyBackground(appearance = appearance, family = family, onClick = openApp) {
        when (state.kind) {
            WidgetStateKind.MISSING, WidgetStateKind.STALE -> UnavailableWidget(language, palette)
            WidgetStateKind.CONTENT -> when (family) {
                MasjidlyWidgetFamily.SMALL -> SmallWidget(state, palette, language)
                MasjidlyWidgetFamily.MEDIUM -> MediumWidget(state, palette, appearance, locale, language, now)
                MasjidlyWidgetFamily.LARGE -> LargeWidget(state, palette, appearance, locale, language, now)
            }
        }
    }
}

/** Text size in sp that renders as [sp] at the default font scale, so a large system font cannot overflow fixed-height rows. */
@Composable
private fun fit(sp: Float): TextUnit =
    (sp / LocalContext.current.resources.configuration.fontScale.coerceAtLeast(1f)).sp

private data class WidgetPalette(
    val primary: ColorProvider,
    val secondary: ColorProvider,
    val faint: ColorProvider,
) {
    companion object {
        fun from(appearance: ResolvedTheme): WidgetPalette {
            val text = appearance.textColor
            return WidgetPalette(
                primary = ColorProvider(text),
                secondary = ColorProvider(text.copy(alpha = 0.85f)),
                faint = ColorProvider(text.copy(alpha = 0.55f)),
            )
        }
    }
}

@Composable
private fun UnavailableWidget(language: AppLanguage, palette: WidgetPalette) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = WidgetStrings.unavailable(language),
            style = TextStyle(color = palette.primary, fontSize = 12.sp, fontWeight = FontWeight.Medium),
            maxLines = 2,
        )
        Spacer(modifier = GlanceModifier.height(4.dp))
        Text(
            text = WidgetStrings.openApp(language),
            style = TextStyle(color = palette.faint, fontSize = 10.sp),
            maxLines = 1,
        )
    }
}

/** 2×2 — compact 5-prayer timetable (adhan + iqamah). */
@Composable
private fun SmallWidget(
    state: WidgetPrayerState,
    palette: WidgetPalette,
    language: AppLanguage,
) {
    SmallTimetableSection(
        rows = state.rows.take(5),
        palette = palette,
        language = language,
        modifier = GlanceModifier.fillMaxSize(),
    )
}

@Composable
private fun SmallTimetableSection(
    rows: List<WidgetPrayerRow>,
    palette: WidgetPalette,
    language: AppLanguage,
    modifier: GlanceModifier = GlanceModifier,
) {
    val headerStyle = TextStyle(
        color = palette.faint,
        fontSize = smallTimetableHeaderSize(),
        fontWeight = FontWeight.Bold,
    )
    val rowFontSize = smallTimetableRowSize()
    Column(modifier = modifier) {
        TimetableHeaderRow(language, headerStyle, compact = true, uppercase = true, small = true)
        rows.forEach { row ->
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                TimetableRow(
                    row = row,
                    palette = palette,
                    small = true,
                    smallFontSize = rowFontSize,
                )
            }
        }
    }
}

@Composable
private fun smallTimetableHeaderSize(): TextUnit = when {
    LocalSize.current.height >= 260.dp -> fit(10f)
    LocalSize.current.height >= 160.dp -> fit(7f)
    else -> fit(6f)
}

@Composable
private fun smallTimetableRowSize(): TextUnit = when {
    LocalSize.current.height >= 260.dp -> fit(13f)
    LocalSize.current.height >= 160.dp -> fit(9f)
    else -> fit(8f)
}

/** 4×2 — large-style vertical stack: header, hero, full-width timetable. */
@Composable
private fun MediumWidget(
    state: WidgetPrayerState,
    palette: WidgetPalette,
    appearance: ResolvedTheme,
    locale: Locale,
    language: AppLanguage,
    now: Instant,
) {
    val rows = state.rows.take(5)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(
            title = state.mosqueDisplayName,
            subtitle = shortDateLabel(state.displayDateEpochMillis, locale),
            palette = palette,
            titleSize = mediumHeaderTitleSize(),
            subtitleSize = mediumHeaderSubtitleSize(),
            titleColor = palette.secondary,
            subtitleColor = palette.faint,
            titleDateGap = 6.dp,
        )
        WidgetHero(
            state = state,
            palette = palette,
            appearance = appearance,
            language = language,
            now = now,
            style = mediumHeroStyle(),
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(top = mediumSectionSpacing()),
        )
        MediumTimetableSection(
            rows = rows,
            palette = palette,
            language = language,
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxWidth()
                .padding(top = mediumSectionSpacing()),
        )
    }
}

/** Below this height the medium widget drops to its compact tier. */
private val MEDIUM_COMPACT_HEIGHT = 150.dp

/** Below this height the medium widget also drops the hero headline and the table header. */
private val MEDIUM_ULTRA_HEIGHT = 115.dp

/** From this height the medium widget uses its roomy tier. */
private val MEDIUM_ROOMY_HEIGHT = 185.dp

@Composable
private fun mediumSectionSpacing(): Dp = if (LocalSize.current.height < MEDIUM_COMPACT_HEIGHT) 2.dp else 4.dp

@Composable
private fun isMediumUltra(): Boolean = LocalSize.current.height < MEDIUM_ULTRA_HEIGHT

@Composable
private fun mediumHeaderTitleSize(): TextUnit = when {
    LocalSize.current.height >= MEDIUM_ROOMY_HEIGHT -> fit(13f)
    LocalSize.current.height >= MEDIUM_COMPACT_HEIGHT -> fit(11f)
    LocalSize.current.height >= MEDIUM_ULTRA_HEIGHT -> fit(10f)
    else -> fit(9f)
}

@Composable
private fun mediumHeaderSubtitleSize(): TextUnit = when {
    LocalSize.current.height >= MEDIUM_ROOMY_HEIGHT -> fit(11f)
    LocalSize.current.height >= MEDIUM_COMPACT_HEIGHT -> fit(9f)
    LocalSize.current.height >= MEDIUM_ULTRA_HEIGHT -> fit(9f)
    else -> fit(8f)
}

@Composable
private fun mediumHeroStyle(): WidgetHeroStyle = when {
    LocalSize.current.height >= MEDIUM_ROOMY_HEIGHT -> WidgetHeroStyle(
        headlineSize = fit(11f),
        countdownSize = fit(22f),
        staticTimeSize = fit(20f),
        verticalPadding = 4.dp,
        headlineGap = 3.dp,
    )
    LocalSize.current.height >= MEDIUM_COMPACT_HEIGHT -> WidgetHeroStyle(
        headlineSize = fit(10f),
        countdownSize = fit(18f),
        staticTimeSize = fit(16f),
        verticalPadding = 3.dp,
        headlineGap = 2.dp,
    )
    LocalSize.current.height < MEDIUM_ULTRA_HEIGHT -> WidgetHeroStyle(
        headlineSize = fit(9f),
        countdownSize = fit(14f),
        staticTimeSize = fit(13f),
        verticalPadding = 0.dp,
        headlineGap = 0.dp,
        showHeadline = false,
    )
    else -> WidgetHeroStyle(
        headlineSize = fit(9f),
        countdownSize = fit(15f),
        staticTimeSize = fit(14f),
        verticalPadding = 0.dp,
        headlineGap = 1.dp,
    )
}

@Composable
private fun mediumTimetableHeaderSize(): TextUnit = when {
    LocalSize.current.height >= MEDIUM_ROOMY_HEIGHT -> fit(9f)
    LocalSize.current.height >= MEDIUM_COMPACT_HEIGHT -> fit(8f)
    else -> fit(7f)
}

@Composable
private fun mediumTimetableRowSize(): TextUnit = when {
    LocalSize.current.height >= MEDIUM_ROOMY_HEIGHT -> fit(12f)
    LocalSize.current.height >= MEDIUM_COMPACT_HEIGHT -> fit(10f)
    LocalSize.current.height >= MEDIUM_ULTRA_HEIGHT -> fit(9f)
    else -> fit(8f)
}

/** 4×4 — hero + full timetable; compact spacing to fit 250dp and stay under RemoteViews limits. */
@Composable
private fun LargeWidget(
    state: WidgetPrayerState,
    palette: WidgetPalette,
    appearance: ResolvedTheme,
    locale: Locale,
    language: AppLanguage,
    now: Instant,
) {
    val rows = state.rows.take(5)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        WidgetHeader(
            title = state.mosqueDisplayName,
            subtitle = shortDateLabel(state.displayDateEpochMillis, locale),
            palette = palette,
            titleSize = largeHeaderTitleSize(),
            subtitleSize = largeHeaderSubtitleSize(),
            titleColor = palette.secondary,
            titleDateGap = 8.dp,
        )
        WidgetHero(
            state = state,
            palette = palette,
            appearance = appearance,
            language = language,
            now = now,
            style = largeHeroStyle(),
            modifier = GlanceModifier
                .fillMaxWidth()
                .padding(top = LARGE_WIDGET_SECTION_SPACING),
        )
        LargeTimetableSection(
            rows = rows,
            palette = palette,
            language = language,
            modifier = GlanceModifier
                .defaultWeight()
                .fillMaxWidth()
                .padding(top = LARGE_WIDGET_SECTION_SPACING),
        )
    }
}

/** Below this height the large widget uses tighter sizes; from [LARGE_ROOMY_HEIGHT] it grows. */
private val LARGE_COMPACT_HEIGHT = 250.dp
private val LARGE_ROOMY_HEIGHT = 520.dp

@Composable
private fun largeHeaderTitleSize(): TextUnit = when {
    LocalSize.current.height >= LARGE_ROOMY_HEIGHT -> fit(17f)
    LocalSize.current.height < LARGE_COMPACT_HEIGHT -> fit(12f)
    else -> fit(13f)
}

@Composable
private fun largeHeaderSubtitleSize(): TextUnit = when {
    LocalSize.current.height >= LARGE_ROOMY_HEIGHT -> fit(14f)
    LocalSize.current.height < LARGE_COMPACT_HEIGHT -> fit(10f)
    else -> fit(11f)
}

@Composable
private fun largeHeroStyle(): WidgetHeroStyle = when {
    LocalSize.current.height >= LARGE_ROOMY_HEIGHT -> WidgetHeroStyle(
        headlineSize = fit(17f),
        countdownSize = fit(40f),
        staticTimeSize = fit(38f),
        verticalPadding = 10.dp,
        headlineGap = 6.dp,
    )
    LocalSize.current.height < LARGE_COMPACT_HEIGHT -> WidgetHeroStyle(
        headlineSize = fit(11f),
        countdownSize = fit(24f),
        staticTimeSize = fit(22f),
        verticalPadding = 4.dp,
        headlineGap = 2.dp,
    )
    else -> WidgetHeroStyle(
        headlineSize = fit(13f),
        countdownSize = fit(30f),
        staticTimeSize = fit(28f),
        verticalPadding = 8.dp,
        headlineGap = 4.dp,
    )
}

private val LARGE_WIDGET_SECTION_SPACING = 8.dp

@Composable
private fun MediumTimetableSection(
    rows: List<WidgetPrayerRow>,
    palette: WidgetPalette,
    language: AppLanguage,
    modifier: GlanceModifier = GlanceModifier,
) {
    val headerStyle = TextStyle(
        color = palette.faint,
        fontSize = mediumTimetableHeaderSize(),
        fontWeight = FontWeight.Bold,
    )
    val rowFontSize = mediumTimetableRowSize()
    Column(modifier = modifier) {
        if (!isMediumUltra()) TimetableHeaderRow(language, headerStyle, compact = false, uppercase = true)
        rows.forEach { row ->
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                TimetableRow(
                    row = row,
                    palette = palette,
                    medium = true,
                    mediumFontSize = rowFontSize,
                )
            }
        }
    }
}

@Composable
private fun LargeTimetableSection(
    rows: List<WidgetPrayerRow>,
    palette: WidgetPalette,
    language: AppLanguage,
    modifier: GlanceModifier = GlanceModifier,
) {
    val headerStyle = TextStyle(
        color = palette.faint,
        fontSize = if (LocalSize.current.height >= LARGE_ROOMY_HEIGHT) fit(13f) else fit(10f),
        fontWeight = FontWeight.Bold,
    )
    val rowFontSize = when {
        LocalSize.current.height >= LARGE_ROOMY_HEIGHT -> fit(17f)
        LocalSize.current.height >= 320.dp -> fit(14f)
        LocalSize.current.height < LARGE_COMPACT_HEIGHT -> fit(11f)
        else -> fit(12f)
    }
    Column(modifier = modifier) {
        TimetableHeaderRow(language, headerStyle, compact = false, uppercase = true)
        // Rows share the height left under the hero, so tall cells do not leave a gap at the bottom.
        rows.take(5).forEach { row ->
            Box(
                modifier = GlanceModifier
                    .defaultWeight()
                    .fillMaxWidth(),
                contentAlignment = Alignment.CenterStart,
            ) {
                TimetableRow(row, palette, large = true, largeFontSize = rowFontSize)
            }
        }
    }
}

private data class WidgetHeroStyle(
    val headlineSize: TextUnit,
    val countdownSize: TextUnit,
    val staticTimeSize: TextUnit,
    val verticalPadding: Dp,
    val headlineGap: Dp,
    val headlineMaxLines: Int = 1,
    val showHeadline: Boolean = true,
)

@Composable
private fun WidgetHero(
    state: WidgetPrayerState,
    palette: WidgetPalette,
    appearance: ResolvedTheme,
    language: AppLanguage,
    now: Instant,
    style: WidgetHeroStyle,
    fillWidth: Boolean = true,
    modifier: GlanceModifier = GlanceModifier,
) {
    val countdown = widgetCountdownDisplay(state, now)
    val headline = WidgetStrings.countdownHeadline(language, state.prayerName, state.countdownLabelKind)
    val widthModifier = if (fillWidth) GlanceModifier.fillMaxWidth() else GlanceModifier

    Column(
        modifier = modifier
            .then(widthModifier)
            .padding(vertical = style.verticalPadding),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (style.showHeadline) {
            Text(
                text = headline,
                modifier = widthModifier,
                style = TextStyle(
                    color = palette.secondary,
                    fontSize = style.headlineSize,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                ),
                maxLines = style.headlineMaxLines,
            )
            Spacer(modifier = GlanceModifier.height(style.headlineGap))
        }
        if (countdown.showCountdown && countdown.targetEpochMillis != null) {
            WidgetCountdownChronometer(
                targetEpochMillis = countdown.targetEpochMillis,
                appearance = appearance,
                textSize = style.countdownSize,
                centered = true,
                modifier = widthModifier,
            )
        } else {
            WidgetMeridiemText(
                raw = countdown.primaryTimeText,
                style = TextStyle(
                    color = palette.primary,
                    fontSize = style.staticTimeSize,
                    fontWeight = FontWeight.Normal,
                ),
                meridiemScale = 0.4f,
                modifier = widthModifier,
            )
        }
    }
}

@Composable
private fun WidgetHeader(
    title: String,
    subtitle: String,
    palette: WidgetPalette,
    titleSize: TextUnit,
    subtitleSize: TextUnit,
    titleColor: ColorProvider = palette.faint,
    subtitleColor: ColorProvider = palette.faint,
    titleDateGap: Dp = 4.dp,
) {
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            modifier = GlanceModifier.defaultWeight(),
            style = TextStyle(color = titleColor, fontSize = titleSize, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
        Spacer(modifier = GlanceModifier.width(titleDateGap))
        Text(
            text = subtitle,
            style = TextStyle(color = subtitleColor, fontSize = subtitleSize),
            maxLines = 1,
        )
    }
}


@Composable
private fun TimetableHeaderRow(
    language: AppLanguage,
    style: TextStyle,
    compact: Boolean,
    uppercase: Boolean = false,
    small: Boolean = false,
) {
    fun label(text: String) = if (uppercase) text.uppercase() else text
    val prayerHeader = if (small) "" else WidgetStrings.prayer(language)
    val adhanHeader = if (small) WidgetStrings.adhanShort(language) else WidgetStrings.adhan(language)
    val iqamahHeader = if (small) WidgetStrings.iqamahShort(language) else WidgetStrings.iqamah(language)
    Row(
        modifier = GlanceModifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label(prayerHeader),
            modifier = GlanceModifier.defaultWeight(),
            style = style.copy(textAlign = TextAlign.Start),
            maxLines = 1,
        )
        Text(
            text = label(adhanHeader),
            modifier = GlanceModifier.defaultWeight(),
            style = style.copy(textAlign = TextAlign.Center),
            maxLines = 1,
        )
        Text(
            text = label(iqamahHeader),
            modifier = GlanceModifier.defaultWeight(),
            style = style.copy(textAlign = TextAlign.End),
            maxLines = 1,
        )
    }
}

@Composable
private fun TimetableRow(
    row: WidgetPrayerRow,
    palette: WidgetPalette,
    small: Boolean = false,
    smallFontSize: TextUnit = 8.sp,
    medium: Boolean = false,
    mediumFontSize: TextUnit = 11.sp,
    large: Boolean = false,
    largeFontSize: TextUnit = 12.sp,
    topPadding: Dp = 0.dp,
) {
    val color = when {
        row.isNext -> palette.primary
        row.isPassed -> palette.faint
        else -> palette.secondary
    }
    val weight = if (row.isNext) FontWeight.Bold else FontWeight.Normal
    val adhanWeight = when {
        row.isNext -> FontWeight.Bold
        large || medium -> FontWeight.Medium
        else -> FontWeight.Normal
    }
    val iqamahColor = when {
        row.isNext -> palette.secondary
        row.isPassed -> palette.faint
        else -> palette.secondary
    }
    val iqamah = row.iqamahs.filter { it.isNotBlank() }.joinToString(", ").ifBlank { "—" }
    val fontSize = when {
        small -> smallFontSize
        medium -> mediumFontSize
        large -> largeFontSize
        else -> 12.sp
    }
    val rowPadding = 0.dp
    val rowStyle = TextStyle(color = color, fontSize = fontSize, fontWeight = weight)
    val adhanStyle = TextStyle(color = color, fontSize = fontSize, fontWeight = adhanWeight)
    val iqamahStyle = TextStyle(
        color = iqamahColor,
        fontSize = fontSize,
        fontWeight = if (row.isNext) FontWeight.Bold else FontWeight.Normal,
    )

    Row(
        modifier = GlanceModifier
            .fillMaxWidth()
            .padding(top = topPadding)
            .padding(vertical = rowPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (small) compactPrayerLabel(row.name) else row.name,
            modifier = GlanceModifier.defaultWeight(),
            style = rowStyle.copy(textAlign = TextAlign.Start),
            maxLines = 1,
        )
        WidgetMeridiemText(
            raw = row.adhan,
            style = adhanStyle,
            meridiemScale = if (small) 0.7f else 0.6f,
            modifier = GlanceModifier.defaultWeight(),
        )
        Text(
            text = if (small) compactIqamahLabel(iqamah) else iqamah,
            modifier = GlanceModifier.defaultWeight(),
            style = iqamahStyle.copy(textAlign = TextAlign.End),
            maxLines = 1,
        )
    }
}

/**
 * A centred time with its AM/PM marker set smaller than the clock. Glance text has no spans, so the
 * two parts are separate texts. Several times in one value stay a plain line.
 */
@Composable
private fun WidgetMeridiemText(
    raw: String,
    style: TextStyle,
    meridiemScale: Float,
    modifier: GlanceModifier = GlanceModifier,
) {
    val parts = LockScreenTime.parse(raw)
    if (parts.meridiem.isEmpty() || raw.contains(',')) {
        Text(text = raw, modifier = modifier, style = style.copy(textAlign = TextAlign.Center), maxLines = 1)
        return
    }
    val size = style.fontSize ?: 12.sp
    Row(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalAlignment = Alignment.Bottom,
    ) {
        Text(text = parts.clock, style = style, maxLines = 1)
        Text(
            text = "\u200A" + parts.meridiem,
            style = style.copy(fontSize = size * meridiemScale),
            maxLines = 1,
        )
    }
}

private fun compactPrayerLabel(name: String): String = when (name.lowercase(Locale.ROOT)) {
    "jummah", "jumuah" -> "Jumu"
    "maghrib" -> "Magh"
    "dhuhr", "zuhr" -> "Dhuhr"
    else -> name
}

/** Short iqamah strings for the narrow small-widget column. */
private fun compactIqamahLabel(iqamah: String): String {
    if (iqamah == "—") return iqamah
    val afterPrefix = Regex("^After\\s+", RegexOption.IGNORE_CASE)
    if (afterPrefix.containsMatchIn(iqamah)) {
        val prayer = afterPrefix.replace(iqamah, "").trim()
        val shortPrayer = when (prayer.lowercase(Locale.ROOT)) {
            "maghrib" -> "Magh"
            "isha" -> "Isha"
            "asr" -> "Asr"
            "fajr" -> "Fajr"
            "dhuhr", "zuhr" -> "Dhuhr"
            else -> prayer.take(4)
        }
        return "Aft $shortPrayer"
    }
    return iqamah
}

private fun shortDateLabel(epochMillis: Long, locale: Locale): String {
    val instant = Instant.ofEpochMilli(epochMillis)
    return DateTimeFormatter.ofPattern("EEE d MMM", locale)
        .withZone(PrayerTimesEngine.sheffieldTimeZone)
        .format(instant)
}
