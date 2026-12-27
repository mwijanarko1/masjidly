package com.mikhailspeaks.masjidly.widget

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetManager
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.state.updateAppWidgetState
import androidx.glance.background
import androidx.glance.currentState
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
import androidx.glance.semantics.contentDescription
import androidx.glance.semantics.semantics
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextAlign
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import com.mikhailspeaks.masjidly.MainActivity
import com.mikhailspeaks.masjidly.R
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.ui.home.TimeTheme
import java.time.Instant
import kotlin.math.max
import kotlin.math.min

private val selectedPrayerKey = stringPreferencesKey("homePage.prayerId")
private val selectedFocusKey = stringPreferencesKey("homePage.focus")
private val showsCountdownKey = booleanPreferencesKey("homePage.showsCountdown")

private val revisionKey = longPreferencesKey("homePage.revision")

private val prayerParameter = ActionParameters.Key<String>("prayerId")

private fun resolveHomePageState(snapshot: WidgetPrayerSnapshot?): WidgetPrayerState =
    snapshot?.let { WidgetResolver.resolve(snapshot = it, now = Instant.now(), includeTomorrowFajr = false) }
        ?: WidgetPrayerState.missing

/**
 * A small copy of the app's home page: orb, time, prayer name and the letter picker.
 * Mirrors iOS `MasjidlyHomePageWidget`.
 */
class MasjidlyHomePageWidget : GlanceAppWidget() {
    override val sizeMode: SizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        provideContent {
            // Reading the widget state is what makes a tap, and each refresh, redraw the page.
            val prefs = currentState<Preferences>()
            val snapshot = WidgetSnapshotStore(context).readSnapshot()
            val language = snapshot?.let { AppLanguage.fromWire(it.appLanguageRawValue) } ?: AppLanguage.ENGLISH
            HomePageContent(resolveHomePageState(snapshot), language, prefs)
        }
        val state = resolveHomePageState(WidgetSnapshotStore(context).readSnapshot())
        if (state.kind == WidgetStateKind.CONTENT) WidgetCountdownRefresher.scheduleIfNeeded(context, state)
    }
}

/**
 * A running Glance session only redraws when the widget's own state changes, so a plain update
 * would keep old prayer times or language on screen. Bumping a counter forces the redraw.
 */
suspend fun refreshHomePageWidgets(context: Context) {
    val widget = MasjidlyHomePageWidget()
    GlanceAppWidgetManager(context).getGlanceIds(MasjidlyHomePageWidget::class.java).forEach { id ->
        updateAppWidgetState(context, id) { prefs -> prefs[revisionKey] = (prefs[revisionKey] ?: 0L) + 1L }
        widget.update(context, id)
    }
}

class MasjidlyHomePageWidgetReceiver : MasjidlyPrayerWidgetReceiver(MasjidlyHomePageWidget())

class SelectHomePagePrayerAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val prayerId = parameters[prayerParameter] ?: return
        val state = resolveHomePageState(WidgetSnapshotStore(context).readSnapshot())
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[selectedPrayerKey] = prayerId
            prefs[selectedFocusKey] = HomePageModel.focusKey(state)
        }
        MasjidlyHomePageWidget().update(context, glanceId)
    }
}

class ToggleHomePageCountdownAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        updateAppWidgetState(context, glanceId) { prefs ->
            prefs[showsCountdownKey] = prefs[showsCountdownKey] != true
        }
        MasjidlyHomePageWidget().update(context, glanceId)
    }
}

/** Reference size (dp) the layout was drawn for. Smaller launcher cells scale everything down. */
private const val REF_WIDTH = 340f
private const val REF_HEIGHT = 340f

private fun style(color: Color, size: Float, weight: FontWeight = FontWeight.Normal) =
    TextStyle(color = ColorProvider(color), fontSize = size.sp, fontWeight = weight, textAlign = TextAlign.Center)

@Composable
private fun HomePageContent(state: WidgetPrayerState, language: AppLanguage, prefs: Preferences) {
    val context = LocalContext.current
    val size = LocalSize.current
    val openApp = actionStartActivity(
        Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
    )
    val isContent = state.kind == WidgetStateKind.CONTENT
    val model = HomePageModel(state, prefs[selectedPrayerKey], prefs[selectedFocusKey])
    val slot = model.slots[model.selectedIndex]
    // Like the app, the sky follows the prayer on screen, not only the current one.
    val appearance = WidgetThemeResolver.resolvedAppearance(context, if (isContent) slot.id else state.prayerId)
    val ink = appearance.textColor

    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(20.dp)
            .background(skyBackgroundImageProvider(appearance))
            .clickable(openApp)
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp),
    ) {
        if (!isContent) {
            Column(
                modifier = GlanceModifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(WidgetStrings.unavailable(language), style = style(ink, 14f, FontWeight.Medium), maxLines = 2)
                Spacer(GlanceModifier.height(4.dp))
                Text(WidgetStrings.openApp(language), style = style(ink.copy(alpha = 0.6f), 11f), maxLines = 1)
            }
            return@Box
        }

        val k = min(size.width.value / REF_WIDTH, size.height.value / REF_HEIGHT).coerceIn(0.65f, 1.2f)
        // Widget text follows the system font scale, so fitted sizes are divided by it.
        val t = k / context.resources.configuration.fontScale.coerceAtLeast(1f)

        Column(modifier = GlanceModifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Orb(state, slot, language, ink, prefs[showsCountdownKey] == true, (108f * k).dp, t)
            Spacer(GlanceModifier.defaultWeight())
            val time = homeTimeParts(slot.time)
            Row(verticalAlignment = Alignment.Bottom) {
                Text(time.clock, style = style(ink, 58f * t), maxLines = 1)
                if (time.meridiem.isNotEmpty()) {
                    Text(" " + time.meridiem, style = style(ink, 20f * t), maxLines = 1)
                }
            }
            // A blank line for Sunrise keeps the layout still when switching letters.
            Text(subtitle(slot, language), style = style(ink.copy(alpha = 0.78f), 17f * t), maxLines = 1)
            Spacer(GlanceModifier.defaultWeight())
            Text(slot.name, style = style(ink, 24f * t), maxLines = 1)
            LetterPicker(model, language, ink, k, t)
        }
    }
}

private fun subtitle(slot: HomePageSlot, language: AppLanguage): String {
    val first = slot.iqamahs.firstOrNull() ?: return " "
    if (slot.isJummah) return "${slot.name} 2: $first"
    return WidgetStrings.iqamahFormat(language, slot.iqamahs.joinToString(", "))
}

@Composable
private fun Orb(
    state: WidgetPrayerState,
    slot: HomePageSlot,
    language: AppLanguage,
    ink: Color,
    showsCountdown: Boolean,
    diameter: Dp,
    textScale: Float,
) {
    val context = LocalContext.current
    val now = System.currentTimeMillis()
    val target = state.targetDateEpochMillis?.takeIf { showsCountdown && it > now }
    val start = state.progressStartEpochMillis
    val progress = if (target != null && start != null && target > start) {
        ((now - start).toFloat() / (target - start)).coerceIn(0f, 1f)
    } else {
        null
    }
    Box(
        modifier = GlanceModifier
            .size(diameter)
            .cornerRadius(diameter / 2)
            .clickable(actionRunCallback<ToggleHomePageCountdownAction>())
            .semantics { contentDescription = slot.name },
        contentAlignment = Alignment.Center,
    ) {
        Image(
            provider = ImageProvider(
                orbBitmap(context, diameter, ink, TimeTheme.fromWire(slot.id), progress),
            ),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = GlanceModifier.size(diameter),
        )
        if (target != null) {
            // Same rule as iOS: the Jummah service is an iqamah even though the hero labels it as the next prayer.
            val isIqamah = target == state.iqamahEpochMillis
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    WidgetStrings.countdownCaption(language, isIqamah),
                    style = style(ink.copy(alpha = 0.6f), 9f * textScale, FontWeight.Medium),
                    maxLines = 1,
                )
                val views = RemoteViews(context.packageName, R.layout.widget_home_chronometer_centered).apply {
                    setChronometerCountDown(R.id.widget_home_countdown, true)
                    setChronometer(R.id.widget_home_countdown, SystemClock.elapsedRealtime() + (target - now), null, true)
                    setTextColor(R.id.widget_home_countdown, ink.toArgb())
                    setTextViewTextSize(R.id.widget_home_countdown, TypedValue.COMPLEX_UNIT_SP, 20f * textScale)
                }
                AndroidRemoteViews(remoteViews = views, modifier = GlanceModifier.fillMaxWidth())
            }
        }
    }
}

@Composable
private fun LetterPicker(model: HomePageModel, language: AppLanguage, ink: Color, scale: Float, textScale: Float) {
    val context = LocalContext.current
    // Glance rows follow the system direction, but the letters must follow the app language.
    val appRtl = language == AppLanguage.ARABIC || language == AppLanguage.URDU
    val systemRtl = context.resources.configuration.layoutDirection == View.LAYOUT_DIRECTION_RTL
    val indices = model.slots.indices.toList().let { if (appRtl != systemRtl) it.reversed() else it }
    Row(modifier = GlanceModifier.fillMaxWidth()) {
        for (index in indices) {
            val slot = model.slots[index]
            val isSelected = index == model.selectedIndex
            Column(
                modifier = GlanceModifier
                    .defaultWeight()
                    .height((44f * max(scale, 0.8f)).dp)
                    .clickable(actionRunCallback<SelectHomePagePrayerAction>(actionParametersOf(prayerParameter to slot.id)))
                    .semantics { contentDescription = slot.name },
                verticalAlignment = Alignment.CenterVertically,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    slot.letter,
                    style = style(
                        ink.copy(alpha = if (isSelected) 1f else 0.38f),
                        19f * textScale,
                        if (isSelected) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                )
                Text(
                    "•",
                    style = style(ink.copy(alpha = if (index == model.currentIndex) 0.9f else 0f), 10f * textScale),
                    maxLines = 1,
                )
            }
        }
    }
}

/** The orb's rings, with the sun phase art at rest or the progress arc behind a countdown. */
private fun orbBitmap(context: Context, size: Dp, ink: Color, theme: TimeTheme, progress: Float?): Bitmap {
    val density = context.resources.displayMetrics.density
    val side = max(1, (size.value * density).toInt())
    val bitmap = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    fun stroke(width: Float, alpha: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = width * density
        strokeCap = Paint.Cap.ROUND
        color = ink.copy(alpha = alpha).toArgb()
    }
    val edge = 1.5f * density
    val outer = RectF(edge, edge, side - edge, side - edge)
    canvas.drawOval(outer, stroke(1f, if (progress == null) 0.24f else 0.42f))
    val inner = 4f * density
    canvas.drawOval(RectF(inner, inner, side - inner, side - inner), stroke(0.8f, 0.08f))
    if (progress != null) {
        canvas.drawArc(outer, -90f, 360f * progress, false, stroke(2.5f, 0.6f))
    } else {
        val width = side * 0.76f
        val height = width * 88f / 100f
        val left = (side - width) / 2f
        val top = (side - height) / 2f
        canvas.drawBitmap(
            sunPhaseBitmap(context, theme, ink),
            null,
            RectF(left, top, left + width, top + height),
            Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG),
        )
    }
    return bitmap
}
