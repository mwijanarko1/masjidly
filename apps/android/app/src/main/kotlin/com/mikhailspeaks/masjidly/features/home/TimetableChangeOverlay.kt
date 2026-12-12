package com.mikhailspeaks.masjidly.features.home

import android.text.format.DateFormat
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.PrayerLocalization
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.domain.TimetableChange
import com.mikhailspeaks.masjidly.domain.TimetableChangeDetector
import com.mikhailspeaks.masjidly.domain.TimetableChangeGroup
import com.mikhailspeaks.masjidly.domain.TimetableChangeKind
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingPrimaryButton
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingScrim
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingTutorialCard
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingTutorialCardStyle
import com.mikhailspeaks.masjidly.features.onboarding.onboardingCardMutedColor
import com.mikhailspeaks.masjidly.features.onboarding.onboardingCardTextColor
import com.mikhailspeaks.masjidly.ui.haptic.hapticClickable
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.theme.rememberAppTextStyle
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Compact modal listing dated old to new prayer time differences after a mosque updates its timetable. */
@Composable
fun TimetableChangeOverlay(
    theme: ResolvedTheme,
    language: AppLanguage,
    mosqueName: String,
    changes: List<TimetableChange>,
    uses24Hour: Boolean,
    onDismiss: () -> Unit,
) {
    BackHandler(onBack = onDismiss)
    val locale = language.resolvedLocale()
    val copy = remember(language) { TimetableChangeCopy.forLanguage(language) }
    val groups = remember(changes) { TimetableChangeDetector.groups(changes) }
    val cardStyle = OnboardingTutorialCardStyle.Light
    val cardTextColor = onboardingCardTextColor(theme, cardStyle)
    val cardMutedColor = onboardingCardMutedColor(theme, cardStyle)

    Box(modifier = Modifier.fillMaxSize()) {
        OnboardingScrim(
            theme = theme,
            modifier = Modifier.hapticClickable(onClick = onDismiss),
        )

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            val maxCardHeight = minOf(560.dp, maxHeight - 80.dp)

            OnboardingTutorialCard(
                theme = theme,
                style = cardStyle,
                modifier = Modifier
                    .widthIn(max = 380.dp)
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = copy.title,
                            style = rememberAppTextStyle(22f, FontWeight.Bold),
                            color = cardTextColor,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = mosqueName,
                            style = rememberAppTextStyle(14f, FontWeight.Medium),
                            color = cardMutedColor,
                            textAlign = TextAlign.Center,
                        )
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        groups.forEachIndexed { index, group ->
                            if (index > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(cardTextColor.copy(alpha = 0.12f)),
                                )
                            }
                            TimetableChangeGroupBlock(
                                group = group,
                                copy = copy,
                                language = language,
                                locale = locale,
                                uses24Hour = uses24Hour,
                                cardTextColor = cardTextColor,
                                cardMutedColor = cardMutedColor,
                            )
                        }
                    }

                    OnboardingPrimaryButton(
                        text = copy.gotIt,
                        theme = theme,
                        onClick = onDismiss,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimetableChangeGroupBlock(
    group: TimetableChangeGroup,
    copy: TimetableChangeCopy,
    language: AppLanguage,
    locale: Locale,
    uses24Hour: Boolean,
    cardTextColor: Color,
    cardMutedColor: Color,
) {
    val title = if (group.startDate == group.endDate) {
        formatDate(group.startDate, locale)
    } else {
        copy.range(formatDate(group.startDate, locale), formatDate(group.endDate, locale))
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = rememberAppTextStyle(15f, FontWeight.SemiBold),
            color = cardTextColor,
        )
        group.changes.forEach { change ->
            val prayer = PrayerLocalization.displayName(change.prayer.canonicalEnglish, language)
            val kind = if (change.kind == TimetableChangeKind.ADHAN) copy.adhan else copy.iqamah
            val label = "$prayer ($kind)"
            val oldText = displayTime(change.oldTime, uses24Hour, locale)
            val newText = displayTime(change.newTime, uses24Hour, locale)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics {
                        contentDescription = "$label, ${copy.range(oldText, newText)}"
                    },
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = label,
                    style = rememberAppTextStyle(14f),
                    color = cardTextColor.copy(alpha = 0.78f),
                    modifier = Modifier.weight(1f),
                )
                Text(
                    text = oldText,
                    style = rememberAppTextStyle(14f).copy(textDecoration = TextDecoration.LineThrough),
                    color = cardMutedColor,
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                    contentDescription = null,
                    tint = cardMutedColor,
                    modifier = Modifier.size(14.dp),
                )
                Text(
                    text = newText,
                    style = rememberAppTextStyle(15f, FontWeight.Bold),
                    color = cardTextColor,
                )
            }
        }
    }
}

private fun displayTime(raw: String, uses24Hour: Boolean, locale: Locale): String =
    raw.split(", ").joinToString(", ") { PrayerTimesEngine.formatPrayerTimeForDisplay(it, uses24Hour, locale) }

private fun formatDate(iso: String, locale: Locale): String = runCatching {
    val pattern = DateFormat.getBestDateTimePattern(locale, "EEEdMMM")
    DateTimeFormatter.ofPattern(pattern, locale).format(LocalDate.parse(iso))
}.getOrDefault(iso)

private class TimetableChangeCopy(
    val title: String,
    val adhan: String,
    val iqamah: String,
    val gotIt: String,
    private val rangeFormat: String,
) {
    fun range(from: String, to: String): String = String.format(Locale.ROOT, rangeFormat, from, to)

    companion object {
        fun forLanguage(language: AppLanguage): TimetableChangeCopy = when (language) {
            AppLanguage.ARABIC -> TimetableChangeCopy("تم تحديث الجدول", "الأذان", "الإقامة", "حسنًا", "%1\$s إلى %2\$s")
            AppLanguage.URDU -> TimetableChangeCopy("ٹائم ٹیبل اپ ڈیٹ ہو گیا", "اذان", "اقامت", "ٹھیک ہے", "%1\$s سے %2\$s تک")
            AppLanguage.INDONESIAN -> TimetableChangeCopy("Jadwal diperbarui", "Azan", "Iqamah", "Mengerti", "%1\$s sampai %2\$s")
            AppLanguage.ENGLISH -> TimetableChangeCopy("Timetable updated", "Adhan", "Iqamah", "Got it", "%1\$s to %2\$s")
        }
    }
}
