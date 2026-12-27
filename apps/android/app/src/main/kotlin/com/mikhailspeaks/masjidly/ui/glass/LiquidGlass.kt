package com.mikhailspeaks.masjidly.ui.glass

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy
import com.kyant.backdrop.shadow.Shadow

/** What glass in this part of the tree refracts. Null where there is nothing to sample. */
private val LocalGlassBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** The bright top and bottom edge iOS draws where it cannot use real glass. */
private val GlassEdge = Brush.verticalGradient(
    0f to Color.White.copy(alpha = 0.55f),
    0.5f to Color.White.copy(alpha = 0.08f),
    1f to Color.White.copy(alpha = 0.35f),
)

private val DropShadow = { Shadow.Default }

/** Glass needs blur. Below Android 12 it draws flat, so nothing should pay to record a backdrop. */
private val canSampleBackdrop = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

/**
 * Draws [background] behind [content] and lets glass inside [content] refract it.
 * Glass must never sit inside [background], or it would sample itself.
 */
@Composable
fun GlassLayer(
    modifier: Modifier = Modifier,
    background: @Composable BoxScope.() -> Unit,
    content: @Composable BoxScope.() -> Unit,
) {
    val backdrop = if (canSampleBackdrop) rememberLayerBackdrop() else null
    Box(modifier) {
        val record = if (backdrop != null) Modifier.layerBackdrop(backdrop) else Modifier
        Box(Modifier.matchParentSize().then(record), content = background)
        CompositionLocalProvider(LocalGlassBackdrop provides backdrop) { content() }
    }
}

/**
 * For the inside of a glass card. Glass there would sample the page and cut a window through
 * the card, so it draws the flat form instead.
 */
@Composable
fun FlatGlass(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalGlassBackdrop provides null, content = content)
}

/**
 * iOS `homeGlass`: glass tinted with [tint], or [fallback] as a flat translucent fill below Android 12.
 */
@Composable
fun Modifier.liquidGlass(shape: Shape, fallback: Color, tint: Color? = null, shadow: Boolean = true): Modifier =
    liquidGlass(
        shape = shape,
        flat = SolidColor(tint ?: fallback),
        surface = SolidColor(tint ?: Color.White.copy(alpha = 0.12f)),
        shadow = shadow,
    )

/**
 * Refracts on Android 13 and later and only blurs on Android 12. Older versions, and windows
 * with no [GlassLayer] such as dialogs, get [flat] with [edge] around it.
 */
@Composable
fun Modifier.liquidGlass(
    shape: Shape,
    flat: Brush,
    surface: Brush,
    blurRadius: Dp = 2.dp,
    edge: Brush? = GlassEdge,
    shadow: Boolean = true,
): Modifier {
    val backdrop = LocalGlassBackdrop.current
    // Read as state in the draw: the library does not redraw when only this lambda changes,
    // which left a selected tab in the previous theme's colour.
    val currentSurface by rememberUpdatedState(surface)
    if (backdrop == null) {
        val base = clip(shape).background(flat)
        // A clear fallback is a control that has no chrome without glass.
        return if (edge == null || flat == SolidColor(Color.Transparent)) base else base.border(1.dp, edge, shape)
    }
    return drawBackdrop(
        backdrop = backdrop,
        shape = { shape },
        shadow = if (shadow) DropShadow else null,
        effects = {
            vibrancy()
            blur(blurRadius.toPx())
            val height = minOf(size.minDimension / 4f, 12.dp.toPx())
            lens(refractionHeight = height, refractionAmount = height * 2f)
        },
        onDrawSurface = { drawRect(currentSurface) },
    ).clip(shape)
}
