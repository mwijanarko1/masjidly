package com.mikhailspeaks.masjidly.features.notifications

import com.mikhailspeaks.masjidly.domain.AsrIqamahPreference
import com.mikhailspeaks.masjidly.domain.MonthPrayerData
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.domain.RamadanPrayerData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** A local alert sent 15 minutes after today's iqamah when tomorrow's published iqamah for the same prayer differs. */
data class IqamahChangeAlert(
    val prayerKey: String,
    /** Mosque-local ISO date the alert is anchored to (the day whose iqamah has just passed). */
    val baseIso: String,
    /** Mosque-local ISO date on which the new iqamah applies. */
    val changeIso: String,
    /** `HH:mm` */
    val oldTime: String,
    /** `HH:mm` */
    val newTime: String,
    val fireAt: Instant,
    /** True when the alert fires after midnight, i.e. already on the changed day. */
    val firesOnChangeDay: Boolean,
) {
    fun identifier(mosqueSlug: String): String =
        "${IqamahChangePlanner.ID_PREFIX}$mosqueSlug.$changeIso.$prayerKey"
}

/**
 * Decides which iqamah changes deserve a day-before alert.
 * Mirrors iOS `IqamahChangePlanner.swift` so both platforms agree on what counts as a change.
 */
object IqamahChangePlanner {
    /** Own namespace so cancelling regular prayer notifications (`masjidly.prayer.`) never touches change alerts. */
    const val ID_PREFIX = "masjidly.iqamahchange."
    const val DELAY_AFTER_IQAMAH_MINUTES = 15L

    /** Days of "today vs tomorrow" comparisons scheduled ahead. */
    const val HORIZON_DAYS = 14
    const val MAX_PENDING_ALERTS = 10
    val prayerKeys = listOf("fajr", "dhuhr", "asr", "maghrib", "isha")

    private val clockRegex = Regex("""^\d{1,2}:\d{2}$""")

    data class ResolvedIqamah(
        val minutes: Int,
        /** Adhan minutes the iqamah is derived from, used to tell routine drift from a real change. */
        val anchorMinutes: Int?,
    ) {
        val time: String get() = PrayerTimesEngine.minutesToTime(minutes)
    }

    data class Day(
        val iso: String,
        val date: LocalDate,
        val resolved: Map<String, ResolvedIqamah>?,
    )

    /** Strict `H:mm` / `HH:mm` clock. Text such as "After Maghrib" or "Various" is not a numeric time. */
    fun clockMinutes(value: String): Int? {
        val trimmed = value.trim()
        if (!clockRegex.matches(trimmed)) return null
        val parts = trimmed.split(":")
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        if (h !in 0..23 || m !in 0..59) return null
        return h * 60 + m
    }

    /** Resolves each prayer's iqamah the way Home shows it. Friday has no Dhuhr entry (Jummah is a different prayer). */
    fun resolveDay(
        engineDate: Instant,
        isFriday: Boolean,
        slug: String,
        monthly: MonthPrayerData?,
        ramadan: RamadanPrayerData?,
        asrPreference: AsrIqamahPreference,
    ): Map<String, ResolvedIqamah>? {
        val displayed = try {
            PrayerTimesEngine.resolvePrayerTimes(engineDate, monthly, ramadan, asrPreference)
        } catch (_: Exception) {
            return null
        }
        val iq = try {
            PrayerTimesEngine.resolveIqamahTimes(engineDate, monthly, ramadan)
        } catch (_: Exception) {
            return null
        }

        val out = mutableMapOf<String, ResolvedIqamah>()
        fun put(key: String, resolved: String, anchor: String) {
            val minutes = clockMinutes(resolved) ?: return
            out[key] = ResolvedIqamah(
                minutes = minutes,
                anchorMinutes = clockMinutes(anchor),
            )
        }

        put("fajr", PrayerTimesEngine.getIqamahTime("fajr", displayed.fajr, iq), displayed.fajr)

        if (!isFriday) {
            put("dhuhr", PrayerTimesEngine.getIqamahTime("dhuhr", displayed.dhuhr, iq), displayed.dhuhr)
        }

        put("asr", PrayerTimesEngine.selectAsrIqamahTime(iq.asr, displayed.asr, asrPreference), displayed.asr)

        put(
            "maghrib",
            PrayerTimesEngine.getDisplayIqamah("maghrib", displayed.maghrib, iq, slug, engineDate, displayed.maghrib),
            displayed.maghrib,
        )

        put(
            "isha",
            PrayerTimesEngine.resolveIshaIqamahForDisplay(slug, engineDate, displayed.isha, iq, displayed.maghrib),
            displayed.isha,
        )
        return out
    }

    /** Sunset-driven movement is not a change: the iqamah delay relative to its adhan anchor stayed the same. */
    private fun isRoutineDrift(key: String, today: ResolvedIqamah, tomorrow: ResolvedIqamah): Boolean {
        if (key != "maghrib") return false
        val todayAnchor = today.anchorMinutes ?: return false
        val tomorrowAnchor = tomorrow.anchorMinutes ?: return false
        return today.minutes - todayAnchor == tomorrow.minutes - tomorrowAnchor
    }

    /** [days] must be consecutive mosque-local calendar days starting today. Alerts are sorted by fire time. */
    fun alerts(days: List<Day>, zone: ZoneId, now: Instant): List<IqamahChangeAlert> {
        if (days.size < 2) return emptyList()
        val result = mutableListOf<IqamahChangeAlert>()
        for (index in 0 until days.size - 1) {
            val today = days[index]
            val tomorrow = days[index + 1]
            val todayTimes = today.resolved ?: continue
            val tomorrowTimes = tomorrow.resolved ?: continue
            for (key in prayerKeys) {
                val old = todayTimes[key] ?: continue
                val new = tomorrowTimes[key] ?: continue
                if (old.minutes == new.minutes) continue
                if (isRoutineDrift(key, old, new)) continue
                val iqamahInstant = today.date
                    .atTime(old.minutes / 60, old.minutes % 60)
                    .atZone(zone)
                    .toInstant()
                val fire = iqamahInstant.plus(DELAY_AFTER_IQAMAH_MINUTES, ChronoUnit.MINUTES)
                if (!fire.isAfter(now)) continue
                result += IqamahChangeAlert(
                    prayerKey = key,
                    baseIso = today.iso,
                    changeIso = tomorrow.iso,
                    oldTime = old.time,
                    newTime = new.time,
                    fireAt = fire,
                    firesOnChangeDay = fire.atZone(zone).toLocalDate() == tomorrow.date,
                )
            }
        }
        return result.sortedWith(compareBy({ it.fireAt }, { it.prayerKey }))
    }
}
