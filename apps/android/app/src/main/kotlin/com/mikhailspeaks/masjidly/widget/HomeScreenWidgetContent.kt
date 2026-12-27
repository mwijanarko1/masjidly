package com.mikhailspeaks.masjidly.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.ContentScale
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mikhailspeaks.masjidly.MainActivity
import com.mikhailspeaks.masjidly.R
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.HeroCountdownLabelKind
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.home.TimeTheme
import com.mikhailspeaks.masjidly.ui.home.drawPrayerSunPhase
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.max
import kotlin.math.min

/** One prayer line for the home designs. Friday Jummah rows fold back into Dhuhr, like iOS. */
internal data class HomeScreenRow(
    val prayerId: String,
    val name: String,
    val adhan: String,
    val iqamah: String,
    val isNext: Boolean,
)

internal class HomeScreenModel(
    val state: WidgetPrayerState,
    val language: AppLanguage,
    val nowMillis: Long,
) {
    val rows: List<HomeScreenRow> = buildList {
        for (row in state.rows) {
            val isJummah = row.id.startsWith("jummah")
            val iqamah = row.iqamahs.joinToString(", ")
            val last = lastOrNull()
            if (isJummah && last != null && last.prayerId == "dhuhr") {
                set(lastIndex, last.copy(iqamah = last.iqamah + ", " + iqamah, isNext = last.isNext || row.isNext))
                continue
            }
            add(
                HomeScreenRow(
                    prayerId = if (isJummah) "dhuhr" else row.id,
                    name = if (isJummah) row.name.replace(Regex("""\s*\d+$"""), "") else row.name,
                    adhan = row.adhan,
                    iqamah = iqamah,
                    isNext = row.isNext,
                ),
            )
        }
    }

    val isIqamah: Boolean = state.countdownLabelKind == HeroCountdownLabelKind.IQAMAH_IN

    val remainingMillis: Long? = state.targetDateEpochMillis?.let { it - nowMillis }?.takeIf { it > 0 }

    val progress: Float
        get() {
            val start = state.progressStartEpochMillis ?: return 0f
            val end = state.targetDateEpochMillis ?: return 0f
            if (end <= start) return 0f
            return ((nowMillis - start).toFloat() / (end - start).toFloat()).coerceIn(0f, 1f)
        }

    val timeTheme: TimeTheme get() = TimeTheme.fromWire(state.prayerId)

    /** "25m", "1h 05m" or "<1m". */
    val abbreviatedRemaining: String
        get() {
            val minutes = ((remainingMillis ?: 0L) / 60_000L).toInt()
            val minute = WidgetStrings.minuteUnit(language)
            val hour = WidgetStrings.hourUnit(language)
            return when {
                minutes >= 60 -> "${minutes / 60}$hour ${"%02d".format(minutes % 60)}$minute"
                minutes > 0 -> "$minutes$minute"
                else -> "<1$minute"
            }
        }

    /** "adhan in 5m" or "iqamah in 5m". */
    val countdownPhrase: String
        get() {
            val event = (if (isIqamah) WidgetStrings.iqamah(language) else WidgetStrings.adhan(language)).lowercase()
            return "$event " + WidgetStrings.inFormat(language).format(abbreviatedRemaining)
        }

    val dateText: String
        get() = DateTimeFormatter.ofPattern("EEEE · d MMM", language.resolvedLocale())
            .withZone(ZoneId.of("Europe/London"))
            .format(Instant.ofEpochMilli(state.displayDateEpochMillis))
            .uppercase()

    /** Weekday abbreviated, for narrow widgets. */
    val shortDateText: String
        get() = DateTimeFormatter.ofPattern("EEE · d MMM", language.resolvedLocale())
            .withZone(ZoneId.of("Europe/London"))
            .format(Instant.ofEpochMilli(state.displayDateEpochMillis))
            .uppercase()
}

/** Splits "5:40AM" into ("5:40", "AM"). Only the first of several comma separated times is used. */
internal fun homeTimeParts(raw: String): LockScreenTime =
    LockScreenTime.parse(raw.substringBefore(",").trim())

private class HomePalette(appearance: ResolvedTheme) {
    val ink = appearance.textColor
    val primary = ColorProvider(ink)
    val secondary = ColorProvider(ink.copy(alpha = 0.7f))
    val faint = ColorProvider(ink.copy(alpha = 0.55f))
    val highlight = ColorProvider(ink.copy(alpha = 0.16f))
}

private fun style(color: ColorProvider, size: Float, weight: FontWeight = FontWeight.Normal, align: TextAlign? = null) =
    TextStyle(color = color, fontSize = size.sp, fontWeight = weight, textAlign = align)

@Composable
internal fun HomeScreenWidgetContent(model: HomeScreenModel, design: HomeScreenDesign) {
    val context = LocalContext.current
    val appearance = WidgetThemeResolver.resolvedAppearance(context, model.state.prayerId)
    val palette = HomePalette(appearance)
    val size = LocalSize.current
    // Widget text follows the system font scale, so fitted sizes are divided by it to keep times from clipping.
    val fontScale = context.resources.configuration.fontScale.coerceAtLeast(1f)
    val openApp = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
    )
    val padding = when (design) {
        HomeScreenDesign.CARD -> GlanceModifier.padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
        HomeScreenDesign.ROW -> GlanceModifier.padding(
            start = RowMetrics(size, fontScale).sidePadding.dp,
            end = RowMetrics(size, fontScale).sidePadding.dp,
            top = if (size.height < 120.dp) 8.dp else 12.dp,
            bottom = if (size.height < 120.dp) 4.dp else 8.dp,
        )
        HomeScreenDesign.SMALL -> GlanceModifier.padding(
            start = 14.dp,
            end = 14.dp,
            top = if (size.height < 125.dp) 8.dp else 14.dp,
            bottom = if (size.height < 125.dp) 6.dp else 12.dp,
        )
    }
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(if (design == HomeScreenDesign.SMALL) 16.dp else 20.dp)
            .background(skyBackgroundImageProvider(appearance))
            .clickable(openApp)
            .then(padding),
    ) {
        if (model.state.kind != WidgetStateKind.CONTENT) {
            Unavailable(model, palette)
        } else {
            when (design) {
                HomeScreenDesign.CARD -> CardDesign(model, palette, appearance, size, fontScale)
                HomeScreenDesign.ROW -> RowDesign(model, palette, appearance, size, fontScale)
                HomeScreenDesign.SMALL -> SmallDesign(model, palette, appearance, size, fontScale)
            }
        }
    }
}

@Composable
private fun Unavailable(model: HomeScreenModel, palette: HomePalette) {
    Column(
        modifier = GlanceModifier.fillMaxSize(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(WidgetStrings.unavailable(model.language), style = style(palette.primary, 14f, FontWeight.Medium), maxLines = 2)
        Spacer(GlanceModifier.height(4.dp))
        Text(WidgetStrings.openApp(model.language), style = style(palette.faint, 11f), maxLines = 1)
    }
}

// Shared pieces

/** A time with a small AM/PM beside it when the app uses 12 hour time. */
@Composable
private fun HomeTime(
    raw: String,
    clockSize: Float,
    meridiemSize: Float,
    color: ColorProvider,
    weight: FontWeight = FontWeight.Normal,
    modifier: GlanceModifier = GlanceModifier,
    allTimes: Boolean = false,
) {
    if (allTimes && raw.contains(',')) {
        // Several congregations (Friday Jummah): keep every time, in a smaller size so the column fits.
        Text(raw, style = style(color, clockSize * 0.72f, weight, TextAlign.End), maxLines = 2, modifier = modifier)
        return
    }
    val parts = homeTimeParts(raw)
    Row(modifier = modifier, verticalAlignment = Alignment.Bottom) {
        Text(parts.clock, style = style(color, clockSize, weight), maxLines = 1)
        if (parts.meridiem.isNotEmpty()) {
            Text(" " + parts.meridiem, style = style(color, meridiemSize), maxLines = 1)
        }
    }
}

/** Live countdown as a native chronometer so it ticks without widget updates. */
@Composable
private fun HomeCountdown(model: HomeScreenModel, color: Color, sizeSp: Float) {
    val context = LocalContext.current
    val target = model.state.targetDateEpochMillis
    val remaining = model.remainingMillis
    if (target == null || remaining == null) {
        val parts = homeTimeParts(model.state.adhanTime)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(parts.clock, style = style(ColorProvider(color), sizeSp, FontWeight.Normal), maxLines = 1)
            if (parts.meridiem.isNotEmpty()) {
                Text(" " + parts.meridiem, style = style(ColorProvider(color), sizeSp * 0.34f), maxLines = 1)
            }
        }
        return
    }
    val views = RemoteViews(context.packageName, R.layout.widget_home_chronometer).apply {
        setChronometerCountDown(R.id.widget_home_countdown, true)
        setChronometer(R.id.widget_home_countdown, SystemClock.elapsedRealtime() + remaining, null, true)
        setTextColor(R.id.widget_home_countdown, color.toArgb())
        setTextViewTextSize(R.id.widget_home_countdown, TypedValue.COMPLEX_UNIT_SP, sizeSp)
    }
    AndroidRemoteViews(remoteViews = views)
}

@Composable
private fun RingImage(
    model: HomeScreenModel,
    appearance: ResolvedTheme,
    size: Dp,
    lineWidth: Dp,
    prayerTheme: TimeTheme = model.timeTheme,
    showsIcon: Boolean = true,
    showsRing: Boolean = true,
) {
    val context = LocalContext.current
    Image(
        provider = ImageProvider(
            ringBitmap(context, size, lineWidth, model.progress, appearance.textColor, prayerTheme, showsIcon, showsRing),
        ),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = GlanceModifier.size(size),
    )
}

// Large card

/** Reference widget width and height (dp) the card sizes were drawn for. Smaller launcher cells scale everything down. */
private const val CARD_REF_WIDTH = 340f
private const val CARD_REF_HEIGHT = 360f

@Composable
private fun CardDesign(model: HomeScreenModel, palette: HomePalette, appearance: ResolvedTheme, size: DpSize, fontScale: Float) {
    val language = model.language
    val k = min(size.width.value / CARD_REF_WIDTH, size.height.value / CARD_REF_HEIGHT).coerceIn(0.7f, 1.25f)
    val t = k / fontScale
    val ring = 72f * k
    // The native chronometer cannot be measured, so size its text from the room beside the ring.
    val countdownRoom = size.width.value - 32f - ring - 12f
    val countdownSize = min(54f * k.coerceAtLeast(1f), countdownRoom / 4f) / fontScale
    val adhanColumn = ADHAN_COLUMN * k
    val iqamahColumn = IQAMAH_COLUMN * k
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                model.state.mosqueDisplayName,
                style = style(palette.primary, 17f * t, FontWeight.Medium),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
            Text(
                if (size.width < 300.dp) model.shortDateText else model.dateText,
                style = style(palette.faint, 11f * t, FontWeight.Medium),
                maxLines = 1,
            )
        }
        Spacer(GlanceModifier.height((8f * k).dp))
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            RingImage(model, appearance, size = ring.dp, lineWidth = 3.dp)
            Spacer(GlanceModifier.width(12.dp))
            // Fill the rest of the row: the native chronometer reports no width, so a wrap-content column clips its seconds.
            Column(modifier = GlanceModifier.defaultWeight()) {
                Text(
                    WidgetStrings.countdownHeadline(language, model.state.prayerName, model.state.countdownLabelKind),
                    style = style(palette.secondary, 14f * t),
                    maxLines = 1,
                )
                HomeCountdown(model, palette.ink, sizeSp = countdownSize)
            }
        }
        Spacer(GlanceModifier.height((8f * k).dp))
        Box(modifier = GlanceModifier.fillMaxWidth().height(1.dp).background(ColorProvider(palette.ink.copy(alpha = 0.18f)))) {}
        Spacer(GlanceModifier.height((6f * k).dp))
        Row(modifier = GlanceModifier.fillMaxWidth()) {
            Spacer(GlanceModifier.defaultWeight())
            Text(
                WidgetStrings.adhan(language).uppercase(),
                style = style(palette.secondary, 10f * t, FontWeight.Medium, TextAlign.End),
                maxLines = 1,
                modifier = GlanceModifier.width(adhanColumn.dp),
            )
            Text(
                WidgetStrings.iqamah(language).uppercase(),
                style = style(palette.secondary, 10f * t, FontWeight.Medium, TextAlign.End),
                maxLines = 1,
                modifier = GlanceModifier.width(iqamahColumn.dp),
            )
        }
        Column(modifier = GlanceModifier.fillMaxWidth().defaultWeight()) {
            model.rows.forEach { row -> CardPrayerRow(row, model, palette, appearance, k, t, adhanColumn, iqamahColumn) }
        }
    }
}

private const val ADHAN_COLUMN = 88f
private const val IQAMAH_COLUMN = 82f

@Composable
private fun androidx.glance.layout.ColumnScope.CardPrayerRow(
    row: HomeScreenRow,
    model: HomeScreenModel,
    palette: HomePalette,
    appearance: ResolvedTheme,
    k: Float,
    t: Float,
    adhanColumn: Float,
    iqamahColumn: Float,
) {
    // The time being counted down to is the strong one: iqamah once the adhan has passed.
    val iqamahDue = row.isNext && model.isIqamah
    val highlight = if (row.isNext) {
        GlanceModifier.background(palette.highlight).cornerRadius(14.dp)
    } else {
        GlanceModifier
    }
    Row(
        modifier = GlanceModifier.fillMaxWidth().defaultWeight().then(highlight).padding(horizontal = (8f * k).dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RowIcon(row.prayerId, appearance, size = (28f * k).dp)
        Spacer(GlanceModifier.width((10f * k).dp))
        Text(
            row.name,
            style = style(palette.primary, 17f * t, if (row.isNext) FontWeight.Bold else FontWeight.Normal),
            maxLines = 1,
            modifier = GlanceModifier.defaultWeight(),
        )
        Box(modifier = GlanceModifier.width(adhanColumn.dp), contentAlignment = Alignment.CenterEnd) {
            HomeTime(
                row.adhan, 17f * t, 10f * t,
                color = if (iqamahDue) ColorProvider(palette.ink.copy(alpha = 0.85f)) else palette.primary,
                weight = if (row.isNext && !iqamahDue) FontWeight.Bold else FontWeight.Normal,
            )
        }
        Box(modifier = GlanceModifier.width(iqamahColumn.dp), contentAlignment = Alignment.CenterEnd) {
            HomeTime(
                row.iqamah, 15f * t, 9f * t,
                color = if (iqamahDue) palette.primary else ColorProvider(palette.ink.copy(alpha = 0.85f)),
                weight = if (iqamahDue) FontWeight.Bold else FontWeight.Normal,
                allTimes = true,
            )
        }
    }
}

@Composable
private fun RowIcon(prayerId: String, appearance: ResolvedTheme, size: Dp) {
    val context = LocalContext.current
    Image(
        provider = ImageProvider(
            ringBitmap(context, size, 0.dp, 0f, appearance.textColor, TimeTheme.fromWire(prayerId), showsIcon = true, showsRing = false),
        ),
        contentDescription = null,
        contentScale = ContentScale.Fit,
        modifier = GlanceModifier.size(size),
    )
}

// Medium row

/** Sizes for the five prayer columns, fitted to the widget width so narrow launcher cells do not clip times. */
private class RowMetrics(size: DpSize, fontScale: Float) {
    private val narrow = size.width < 300.dp

    /** Cells this short drop the icons and padding so the three text lines still fit. */
    val compact: Boolean = size.height < 120.dp
    val sidePadding: Float = if (narrow) 8f else 14f
    private val columnWidth: Float = (size.width.value - sidePadding * 2f) / 5f
    val nameSize: Float = (columnWidth / 4.0f / fontScale).coerceIn(9f, 16f)
    val adhanSize: Float = (columnWidth / 3.9f / fontScale).coerceIn(9f, 21f)
    val iqamahSize: Float = (columnWidth / 4.2f / fontScale).coerceIn(8f, 16f)
    val titleScale: Float = (size.width.value / 340f).coerceIn(0.78f, 1.2f) / fontScale
    val columnPadding: Float = if (compact) 2f else 6f

    /** Icon height left over once the text lines and padding are placed. Below 18dp the icon is dropped. */
    val icon: Float = (size.height.value - 128f).coerceAtMost(minOf(54f, columnWidth - 4f)).let { if (it < 18f) 0f else it }
}

@Composable
private fun RowDesign(model: HomeScreenModel, palette: HomePalette, appearance: ResolvedTheme, size: DpSize, fontScale: Float) {
    val m = RowMetrics(size, fontScale)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(modifier = GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = GlanceModifier.size(8.dp).cornerRadius(4.dp).background(palette.primary)) {}
            Spacer(GlanceModifier.width(6.dp))
            Text(model.state.prayerName, style = style(palette.primary, 17f * m.titleScale, FontWeight.Bold), maxLines = 1)
            if (model.remainingMillis != null) {
                Spacer(GlanceModifier.width(6.dp))
                Text(model.countdownPhrase, style = style(palette.secondary, 14f * m.titleScale), maxLines = 1)
            }
            Spacer(GlanceModifier.width(6.dp))
            // The mosque name gives way first: it takes what is left and truncates.
            Text(
                model.state.mosqueDisplayName,
                style = style(palette.faint, 12f * m.titleScale, FontWeight.Medium, TextAlign.End),
                maxLines = 1,
                modifier = GlanceModifier.defaultWeight(),
            )
        }
        Spacer(GlanceModifier.height(if (m.compact) 2.dp else 6.dp))
        Row(
            modifier = GlanceModifier.fillMaxWidth().defaultWeight(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            model.rows.take(5).forEach { row ->
                RowColumn(row, model, palette, appearance, m)
            }
        }
    }
}

@Composable
private fun androidx.glance.layout.RowScope.RowColumn(
    row: HomeScreenRow,
    model: HomeScreenModel,
    palette: HomePalette,
    appearance: ResolvedTheme,
    m: RowMetrics,
) {
    val iqamahDue = row.isNext && model.isIqamah
    val highlight = if (row.isNext) GlanceModifier.background(palette.highlight).cornerRadius(14.dp) else GlanceModifier
    val isCurrent = row.prayerId == model.state.prayerId
    Column(
        modifier = GlanceModifier.defaultWeight().then(highlight).padding(vertical = m.columnPadding.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (m.icon > 0f) {
            if (isCurrent) {
                RingImage(model, appearance, size = m.icon.dp, lineWidth = 2.5.dp, prayerTheme = TimeTheme.fromWire(row.prayerId))
            } else {
                RowIcon(row.prayerId, appearance, size = m.icon.dp)
            }
            Spacer(GlanceModifier.height(3.dp))
        }
        Text(
            row.name,
            style = style(palette.primary, m.nameSize, if (row.isNext) FontWeight.Bold else FontWeight.Normal, TextAlign.Center),
            maxLines = 1,
        )
        HomeTime(
            row.adhan, m.adhanSize, m.adhanSize * 0.5f,
            color = if (iqamahDue) ColorProvider(palette.ink.copy(alpha = 0.65f)) else palette.primary,
            weight = if (row.isNext && !iqamahDue) FontWeight.Bold else FontWeight.Normal,
        )
        HomeTime(
            row.iqamah, m.iqamahSize, m.iqamahSize * 0.57f,
            color = if (iqamahDue) palette.primary else ColorProvider(palette.ink.copy(alpha = 0.65f)),
            weight = if (iqamahDue) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

// Small card

@Composable
private fun SmallDesign(model: HomeScreenModel, palette: HomePalette, appearance: ResolvedTheme, size: DpSize, fontScale: Float) {
    val inner = size.width.value - 28f
    val k = (size.width.value / 155f).coerceIn(0.7f, 1.3f)
    val t = k / fontScale
    val shortCell = size.height < 125.dp
    val ring = (if (shortCell) 30f else 38f) * k
    val stacked = inner < 110f
    val hasIqamah = model.state.iqamahTime.isNotEmpty()
    // The pill, the time and the header share the height, so the time gives way first when cells are short.
    val pillHeight = if (!hasIqamah) 0f else if (stacked) 40f else if (shortCell) 20f else 30f
    val nameSize = min(17f, (inner - ring - 8f) / 3.9f / fontScale).coerceAtLeast(10f)
    val remainingSize = min(12f / fontScale, nameSize * 0.75f)
    val headerHeight = max(ring, (nameSize + remainingSize) * 1.3f * fontScale)
    val roomForTime = size.height.value - (if (shortCell) 14f else 26f) - headerHeight - pillHeight - 8f
    val timeSize = min(min(36f * k.coerceAtLeast(1f), inner / 3.5f) / fontScale, roomForTime / 1.3f / fontScale).coerceAtLeast(16f)
    Column(modifier = GlanceModifier.fillMaxSize()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingImage(model, appearance, size = ring.dp, lineWidth = 2.5.dp)
            Spacer(GlanceModifier.width(8.dp))
            Column {
                Text(model.state.prayerName, style = style(palette.primary, nameSize), maxLines = 1)
                if (model.remainingMillis != null) {
                    Text(
                        WidgetStrings.inFormat(model.language).format(model.abbreviatedRemaining),
                        style = style(palette.secondary, remainingSize),
                        maxLines = 1,
                    )
                }
            }
        }
        Spacer(GlanceModifier.defaultWeight())
        Box(modifier = GlanceModifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            HomeTime(model.state.adhanTime, timeSize, timeSize * 0.31f, palette.primary)
        }
        Spacer(GlanceModifier.defaultWeight())
        if (model.state.iqamahTime.isNotEmpty()) {
            val pill = GlanceModifier
                .fillMaxWidth()
                .background(palette.highlight)
                .cornerRadius(12.dp)
            if (stacked) {
                // No room for the label and time side by side: stack them.
                Column(
                    modifier = pill.padding(horizontal = 6.dp, vertical = 5.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(WidgetStrings.iqamah(model.language), style = style(palette.secondary, 11f / fontScale), maxLines = 1)
                    HomeTime(model.state.iqamahTime, 15f / fontScale, 9f / fontScale, palette.primary)
                }
            } else {
                Row(
                    modifier = pill.padding(horizontal = 10.dp, vertical = if (shortCell) 2.dp else 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(WidgetStrings.iqamah(model.language), style = style(palette.secondary, 12f * t), maxLines = 1)
                    Spacer(GlanceModifier.defaultWeight())
                    HomeTime(model.state.iqamahTime, 14f * t, 9f * t, palette.primary)
                }
            }
        }
    }
}

// Bitmaps. Glance has no stroked shapes, so the ring and the sun phase art are drawn.

private fun Context.px(dp: Float): Float = dp * resources.displayMetrics.density

/** Ring plus the sun phase icon centred inside, or either on its own. */
private fun ringBitmap(
    context: Context,
    size: Dp,
    lineWidth: Dp,
    progress: Float,
    ink: Color,
    theme: TimeTheme,
    showsIcon: Boolean,
    showsRing: Boolean,
): Bitmap {
    val side = max(1, context.px(size.value).toInt())
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val stroke = context.px(lineWidth.value)
    if (showsRing) {
        val inset = stroke / 2f
        val oval = RectF(inset, inset, side - inset, side - inset)
        val track = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; color = ink.copy(alpha = 0.18f).toArgb()
        }
        val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = stroke; strokeCap = Paint.Cap.ROUND; color = ink.toArgb()
        }
        canvas.drawArc(oval, 0f, 360f, false, track)
        canvas.drawArc(oval, -90f, 360f * max(0.02f, progress), false, arc)
    }
    if (showsIcon) {
        val icon = sunPhaseBitmap(context, theme, ink)
        val inner = side - stroke * 2f
        val width = inner * 0.92f
        val height = width * 88f / 100f
        val left = (side - width) / 2f
        val top = (side - height) / 2f
        canvas.drawBitmap(icon, null, RectF(left, top, left + width, top + height), Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))
    }
    return bitmap
}

/** The app's sun phase line art rendered on its 100x88 dp reference canvas. */
internal fun sunPhaseBitmap(context: Context, theme: TimeTheme, ink: Color): Bitmap {
    val density = context.resources.displayMetrics.density
    val width = (100f * density).toInt()
    val height = (88f * density).toInt()
    val image = ImageBitmap(width, height)
    CanvasDrawScope().draw(Density(density), LayoutDirection.Ltr, ComposeCanvas(image), Size(width.toFloat(), height.toFloat())) {
        drawPrayerSunPhase(theme, ink)
    }
    return image.asAndroidBitmap()
}
