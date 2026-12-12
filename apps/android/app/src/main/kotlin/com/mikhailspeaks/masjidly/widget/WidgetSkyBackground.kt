package com.mikhailspeaks.masjidly.widget

import androidx.compose.ui.unit.dp
import androidx.glance.GlanceModifier
import androidx.glance.LocalSize
import androidx.glance.action.Action
import androidx.glance.action.clickable
import androidx.glance.appwidget.cornerRadius
import androidx.glance.background
import androidx.glance.layout.Box
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme

@androidx.compose.runtime.Composable
fun WidgetSkyBackground(
    appearance: ResolvedTheme,
    family: MasjidlyWidgetFamily,
    onClick: Action,
    content: @androidx.compose.runtime.Composable () -> Unit,
) {
    val height = LocalSize.current.height
    // Short cells give up some padding so the content still fits.
    val contentPadding = when {
        family == MasjidlyWidgetFamily.LARGE && height < 250.dp -> 12.dp
        family == MasjidlyWidgetFamily.MEDIUM && height < 115.dp -> 10.dp
        else -> widgetContentPadding(family)
    }
    val cornerRadius = if (family == MasjidlyWidgetFamily.SMALL) 16.dp else 20.dp
    Box(
        modifier = GlanceModifier
            .fillMaxSize()
            .cornerRadius(cornerRadius)
            .background(skyBackgroundImageProvider(appearance))
            .clickable(onClick)
            .padding(contentPadding),
    ) {
        content()
    }
}

internal fun widgetContentPadding(family: MasjidlyWidgetFamily) = when (family) {
    MasjidlyWidgetFamily.SMALL -> 8.dp
    MasjidlyWidgetFamily.MEDIUM -> 8.dp
    MasjidlyWidgetFamily.LARGE -> 20.dp
}
