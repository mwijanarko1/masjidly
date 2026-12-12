package com.mikhailspeaks.masjidly.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * A light clock with a checkmark badge at the bottom right.
 * Mirrors the iOS SF Symbol `clock.badge.checkmark` used for the Compare button.
 */
val ClockBadgeCheckmarkIcon: ImageVector by lazy {
    ImageVector.Builder(
        name = "ClockBadgeCheckmark",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
    ).apply {
        // Clock face: a ring with a gap where the badge sits.
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(19.45f, 11.91f)
            arcTo(8.5f, 8.5f, 0f, true, false, 11.91f, 19.45f)
        }
        // Clock hands.
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 1.4f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
        ) {
            moveTo(11f, 6.5f)
            verticalLineTo(11f)
            lineTo(14f, 12.8f)
        }
        // Filled badge with the checkmark knocked out (even-odd).
        path(
            fill = SolidColor(Color.Black),
            pathFillType = PathFillType.EvenOdd,
        ) {
            moveTo(13.4f, 18f)
            arcToRelative(4.6f, 4.6f, 0f, true, false, 9.2f, 0f)
            arcToRelative(4.6f, 4.6f, 0f, true, false, -9.2f, 0f)
            close()
            moveTo(15.48f, 18.52f)
            lineTo(17.4f, 20.45f)
            lineTo(20.75f, 16.8f)
            lineTo(19.86f, 16f)
            lineTo(17.4f, 18.75f)
            lineTo(16.32f, 17.68f)
            close()
        }
    }.build()
}
