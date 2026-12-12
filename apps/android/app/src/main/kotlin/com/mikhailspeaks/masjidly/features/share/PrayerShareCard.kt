package com.mikhailspeaks.masjidly.features.share

import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.AsrIqamahPreference
import com.mikhailspeaks.masjidly.domain.DailyIqamahTimes
import com.mikhailspeaks.masjidly.domain.DailyPrayerTimes
import com.mikhailspeaks.masjidly.domain.HijriCalendar
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.domain.PrayerLocalization
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.ui.home.HomeDateFormatting
import java.time.DayOfWeek
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

data class PrayerShareRow(val id: String, val name: String, val adhan: String, val iqamah: String?)

/** Text content of the shared image: one day at one masjid, formatted like the timetable. */
data class PrayerShareCard(
    val mosqueName: String,
    val gregorianDate: String,
    val hijriDate: String,
    val rows: List<PrayerShareRow>,
) {
    companion object {
        private val sheffield: ZoneId = ZoneId.of("Europe/London")

        fun create(
            mosqueName: String,
            mosqueSlug: String,
            date: Instant,
            daily: DailyPrayerTimes,
            iqamah: DailyIqamahTimes?,
            jummahFallback: String,
            uses24Hour: Boolean,
            asrPreference: AsrIqamahPreference,
            locale: Locale,
            language: AppLanguage,
            hijriCalendar: HijriCalendar = HijriCalendar.CIVIL,
        ): PrayerShareCard {
            fun clock(raw: String) = PrayerTimesEngine.formatPrayerTimeForDisplay(raw, uses24Hour, locale)
            fun name(canonical: String) = PrayerLocalization.displayName(canonical, language)
            fun iqamahClock(id: String, adhan: String): String? {
                if (iqamah == null) return null
                val resolved = if (id == "asr") {
                    PrayerTimesEngine.selectAsrIqamahTime(iqamah.asr, adhan, asrPreference)
                } else {
                    PrayerTimesEngine.getDisplayIqamah(id, adhan, iqamah, mosqueSlug, date, daily.maghrib)
                }.trim()
                if (resolved.isEmpty() || resolved == "-" || resolved.equals("no iqamah", ignoreCase = true)) return null
                return clock(resolved)
            }
            fun row(id: String, canonical: String, adhan: String) =
                PrayerShareRow(id, name(canonical), clock(adhan), iqamahClock(id, adhan))

            val dhuhrRows = if (date.atZone(sheffield).dayOfWeek == DayOfWeek.FRIDAY) {
                val raw = iqamah?.jummah?.trim().orEmpty().ifEmpty { jummahFallback.trim() }
                val slots = PrayerTimesEngine.splitJummahIqamahTimes(raw)
                val label = LocaleStrings.t("prayer.jummah", language)
                // A Friday without published slots still shows one Jummah row.
                slots.ifEmpty { listOf("") }.mapIndexed { index, slot ->
                    val times = slot.split(Regex("\\s+")).filter { it.isNotEmpty() }.take(2).map(::clock)
                    PrayerShareRow(
                        id = "jummah_$index",
                        name = if (slots.size > 1) "$label ${index + 1}" else label,
                        adhan = clock(daily.dhuhr),
                        iqamah = times.joinToString(" · ").ifEmpty { null },
                    )
                }
            } else {
                listOf(row("dhuhr", "Dhuhr", daily.dhuhr))
            }

            // The Hijri formatter reads the device zone, so hand it noon of the Sheffield day there.
            val sheffieldDayAtNoon = date.atZone(sheffield).toLocalDate()
                .atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()

            return PrayerShareCard(
                mosqueName = mosqueName,
                gregorianDate = DateTimeFormatter.ofPattern("EEEE, d MMMM", locale).withZone(sheffield).format(date),
                hijriDate = HomeDateFormatting.hijriDateString(sheffieldDayAtNoon, locale, hijriCalendar),
                rows = listOf(
                    row("fajr", "Fajr", daily.fajr),
                    PrayerShareRow("sunrise", name("Sunrise"), clock(daily.sunrise), null),
                ) + dhuhrRows + listOf(
                    row("asr", "Asr", daily.asr),
                    row("maghrib", "Maghrib", daily.maghrib),
                    row("isha", "Isha", daily.isha),
                ),
            )
        }
    }
}
