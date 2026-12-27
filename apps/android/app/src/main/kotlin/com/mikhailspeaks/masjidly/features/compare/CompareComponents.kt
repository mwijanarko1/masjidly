package com.mikhailspeaks.masjidly.features.compare

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.mikhailspeaks.masjidly.ui.haptic.hapticClickable
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.theme.rememberAppTextStyle
import com.mikhailspeaks.masjidly.ui.glass.liquidGlass

/** Plain text tabs. The chosen option is solid with an underline, the rest are dimmed. */
@Composable
internal fun <T> CompareTextTabs(
    options: List<Pair<T, String>>,
    selection: T,
    theme: ResolvedTheme,
    sizeSp: Float,
    equalWidth: Boolean,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = if (equalWidth) Arrangement.Start else Arrangement.spacedBy(16.dp),
    ) {
        options.forEach { (value, label) ->
            val selected = value == selection
            Column(
                modifier = (if (equalWidth) Modifier.weight(1f) else Modifier.width(IntrinsicSize.Max))
                    .hapticClickable { onSelect(value) }
                    .padding(vertical = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = label,
                    style = rememberAppTextStyle(sizeSp, if (selected) FontWeight.SemiBold else FontWeight.Normal),
                    color = theme.textColor.copy(alpha = if (selected) 1f else 0.55f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Box(
                    Modifier
                        .height(2.dp)
                        .fillMaxWidth()
                        .background(if (selected) theme.textColor else Color.Transparent, RoundedCornerShape(1.dp)),
                )
            }
        }
    }
}

/** Solid capsule button used for primary actions (Done, Add masjid, Next day). */
@Composable
internal fun CompareCapsuleButton(
    text: String,
    theme: ResolvedTheme,
    modifier: Modifier = Modifier,
    sizeSp: Float = 16f,
    horizontal: Int = 22,
    vertical: Int = 12,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .liquidGlass(
                shape = RoundedCornerShape(percent = 50),
                fallback = theme.textColor.copy(alpha = 0.92f),
                tint = theme.textColor.copy(alpha = 0.92f),
            )
            .hapticClickable(onClick = onClick)
            .padding(horizontal = horizontal.dp, vertical = vertical.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = rememberAppTextStyle(sizeSp, FontWeight.SemiBold),
            color = if (theme.usesLightForeground) Color.Black else Color.White,
            maxLines = 1,
        )
    }
}

/**
 * Reads a store revision inside a composable. The Compose compiler ignores a parameter the body never
 * reads when it decides whether to skip, so a revision that only exists to force recomposition must be used.
 */
internal fun readRevision(revision: Int): Int = revision
