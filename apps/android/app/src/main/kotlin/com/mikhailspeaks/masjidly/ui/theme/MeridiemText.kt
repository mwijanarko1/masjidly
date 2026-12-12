package com.mikhailspeaks.masjidly.ui.theme

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import java.text.DateFormatSymbols
import java.util.Locale

/**
 * Text that sets any AM/PM marker smaller than the surrounding digits, for example `6:25` with a small `PM`.
 * Works on whole strings, so composed lines such as `Iqamah: 4:31PM` and `5:00PM · 5:15PM` are styled too.
 * Mirrors iOS `MeridiemText`.
 */
@Composable
fun MeridiemText(
    text: String,
    sizeSp: Float,
    color: Color,
    modifier: Modifier = Modifier,
    weight: FontWeight = FontWeight.Normal,
    /** Size of the AM/PM marker relative to [sizeSp]. */
    meridiemScale: Float = 0.6f,
    maxLines: Int = 1,
    textAlign: TextAlign? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    softWrap: Boolean = true,
    overflow: TextOverflow = TextOverflow.Ellipsis,
) {
    val locale = LocalMasjidlyLocale.current
    val base = rememberAppTextStyle(sizeSp, weight, tabularDigits = true)
    val regex = remember(locale) { meridiemRegex(locale) }
    val annotated = remember(text, sizeSp, meridiemScale, locale) {
        meridiemAnnotated(text, regex, appFontSize(sizeSp * meridiemScale, locale))
    }
    Text(
        text = annotated,
        style = base,
        color = color,
        modifier = modifier,
        maxLines = maxLines,
        textAlign = textAlign,
        letterSpacing = letterSpacing,
        softWrap = softWrap,
        overflow = overflow,
    )
}

private fun meridiemAnnotated(text: String, regex: Regex, markerSize: TextUnit) = buildAnnotatedString {
    var cursor = 0
    for (match in regex.findAll(text)) {
        append(text.substring(cursor, match.range.first))
        // A hair space keeps the marker off the digits without a full word gap.
        withStyle(SpanStyle(fontSize = markerSize)) { append(" " + match.groupValues[1]) }
        cursor = match.range.last + 1
    }
    append(text.substring(cursor))
}

/** Matches an AM/PM marker that directly follows a digit, with optional space in between. */
private fun meridiemRegex(locale: Locale): Regex {
    val symbols = (DateFormatSymbols.getInstance(locale).amPmStrings.toList() + listOf("AM", "PM", "am", "pm"))
        .filter { it.isNotEmpty() }
        .distinct()
        .sortedByDescending { it.length }
        .joinToString("|") { Regex.escape(it) }
    return Regex("""(?<=\p{Nd})[\s    ]*($symbols)(?!\p{L})""")
}
