package com.mikhailspeaks.masjidly.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Mirrors iOS `TimetableChange.swift`. */
@Serializable
enum class TimetableChangeKind {
    @SerialName("adhan") ADHAN,
    @SerialName("iqamah") IQAMAH,
}

@Serializable
enum class TimetableChangePrayer(val canonicalEnglish: String) {
    @SerialName("fajr") FAJR("Fajr"),
    @SerialName("sunrise") SUNRISE("Sunrise"),
    @SerialName("dhuhr") DHUHR("Dhuhr"),
    @SerialName("jummah") JUMMAH("Jummah"),
    @SerialName("asr") ASR("Asr"),
    @SerialName("maghrib") MAGHRIB("Maghrib"),
    @SerialName("isha") ISHA("Isha"),
}

/**
 * One prayer time that differs between what Home last showed and the newly fetched timetable.
 * [oldTime] and [newTime] are the raw values Home resolves (`HH:mm`, or text such as "After Maghrib").
 */
@Serializable
data class TimetableChange(
    /** ISO `yyyy-MM-dd` calendar date. */
    val date: String,
    val prayer: TimetableChangePrayer,
    val kind: TimetableChangeKind,
    val oldTime: String,
    val newTime: String,
) {
    val id: String get() = "$date|${prayer.name}|${kind.name}"
}

data class TimetableChangeNotice(
    val mosqueSlug: String,
    val changes: List<TimetableChange>,
)

/** Consecutive dates that share exactly the same set of changes, shown as one block in the modal. */
data class TimetableChangeGroup(
    val startDate: String,
    val endDate: String,
    val changes: List<TimetableChange>,
) {
    val id: String get() = "$startDate|$endDate"
}

/**
 * What Home last accepted for one mosque, kept apart from the shared prayer cache.
 * Compare and widgets rewrite the shared cache, so it cannot be the only baseline for a diff.
 */
@Serializable
data class TimetableSeenState(
    /** `yyyy-MM` -> ISO date -> field key -> resolved time. */
    val months: Map<String, Map<String, Map<String, String>>> = emptyMap(),
    val pending: List<TimetableChange> = emptyList(),
    /** Asr times depend on this preference, so a change resets the baseline instead of reading as a timetable change. */
    val asrPreference: String? = null,
)

typealias TimetableSnapshot = Map<String, Map<String, String>>

object TimetableChangeDetector {
    private fun fieldKey(kind: TimetableChangeKind, prayer: TimetableChangePrayer) = "${kind.name}.${prayer.name}"

    private fun parseFieldKey(key: String): Pair<TimetableChangeKind, TimetableChangePrayer>? {
        val parts = key.split(".")
        if (parts.size != 2) return null
        val kind = TimetableChangeKind.values().firstOrNull { it.name == parts[0] } ?: return null
        val prayer = TimetableChangePrayer.values().firstOrNull { it.name == parts[1] } ?: return null
        return kind to prayer
    }

    /**
     * Baselines are kept per Ramadan context. Home loads Ramadan data for one date at a time, so the same
     * month can resolve with or without it; comparing across that switch would read as a timetable change.
     */
    fun monthKey(year: Int, month: Int, ramadanStart: String?): String =
        String.format(java.util.Locale.ROOT, "%04d-%02d|%s", year, month, ramadanStart ?: "-")

    /** Today's ISO date in the mosque timezone, falling back to the engine's Sheffield convention. */
    fun todayIso(timeZoneId: String?, now: Instant = Instant.now()): String {
        val zone = runCatching { timeZoneId?.let(ZoneId::of) }.getOrNull() ?: PrayerTimesEngine.sheffieldTimeZone
        val date = now.atZone(zone).toLocalDate()
        return PrayerTimesEngine.isoDateString(date.year, date.monthValue, date.dayOfMonth)
    }

    /** Resolves each day of the month the way Home shows it (Ramadan rows, Friday Jummah, special Isha rules). */
    fun snapshot(
        monthly: MonthPrayerData?,
        ramadan: RamadanPrayerData?,
        year: Int,
        month: Int,
        mosqueSlug: String,
        asrPreference: AsrIqamahPreference,
    ): TimetableSnapshot {
        if (monthly == null && ramadan == null) return emptyMap()
        val dayCount = LocalDate.of(year, month, 1).lengthOfMonth()
        val result = LinkedHashMap<String, Map<String, String>>()
        for (day in 1..dayCount) {
            val date = PrayerTimesEngine.sheffieldNoonUTC(year, month, day)
            val adhan = runCatching {
                PrayerTimesEngine.resolvePrayerTimes(date, monthly, ramadan, asrPreference)
            }.getOrNull() ?: continue
            val values = LinkedHashMap<String, String>()
            fun put(kind: TimetableChangeKind, prayer: TimetableChangePrayer, raw: String) {
                val value = raw.trim()
                if (value.isNotEmpty()) values[fieldKey(kind, prayer)] = value
            }
            put(TimetableChangeKind.ADHAN, TimetableChangePrayer.FAJR, adhan.fajr)
            put(TimetableChangeKind.ADHAN, TimetableChangePrayer.SUNRISE, adhan.sunrise)
            put(TimetableChangeKind.ADHAN, TimetableChangePrayer.DHUHR, adhan.dhuhr)
            put(TimetableChangeKind.ADHAN, TimetableChangePrayer.ASR, adhan.asr)
            put(TimetableChangeKind.ADHAN, TimetableChangePrayer.MAGHRIB, adhan.maghrib)
            put(TimetableChangeKind.ADHAN, TimetableChangePrayer.ISHA, adhan.isha)

            val iq = runCatching { PrayerTimesEngine.resolveIqamahTimes(date, monthly, ramadan) }.getOrNull()
            if (iq != null) {
                put(TimetableChangeKind.IQAMAH, TimetableChangePrayer.FAJR,
                    PrayerTimesEngine.getIqamahTime("fajr", adhan.fajr, iq))
                if (date.atZone(PrayerTimesEngine.sheffieldTimeZone).dayOfWeek == DayOfWeek.FRIDAY) {
                    val slots = PrayerTimesEngine.splitJummahIqamahTimes(iq.jummah)
                    put(TimetableChangeKind.IQAMAH, TimetableChangePrayer.JUMMAH,
                        if (slots.isEmpty()) adhan.dhuhr else slots.joinToString(", "))
                } else {
                    put(TimetableChangeKind.IQAMAH, TimetableChangePrayer.DHUHR,
                        PrayerTimesEngine.getDisplayIqamah("dhuhr", adhan.dhuhr, iq, mosqueSlug, date, adhan.maghrib))
                }
                put(TimetableChangeKind.IQAMAH, TimetableChangePrayer.ASR,
                    PrayerTimesEngine.selectAsrIqamahTime(iq.asr, adhan.asr, asrPreference))
                put(TimetableChangeKind.IQAMAH, TimetableChangePrayer.MAGHRIB,
                    PrayerTimesEngine.getDisplayIqamah("maghrib", adhan.maghrib, iq, mosqueSlug, date, adhan.maghrib))
                put(TimetableChangeKind.IQAMAH, TimetableChangePrayer.ISHA,
                    PrayerTimesEngine.resolveIshaIqamahForDisplay(mosqueSlug, date, adhan.isha, iq, adhan.maghrib))
            }
            result[adhan.date] = values
        }
        return result
    }

    /** Keeps only today and later; past dates never produce a notice. */
    fun upcoming(snapshot: TimetableSnapshot, from: String): TimetableSnapshot =
        snapshot.filterKeys { it >= from }

    private fun sameTime(a: String, b: String): Boolean {
        if (a == b) return true
        if (',' in a || ',' in b) return false
        val x = PrayerTimesEngine.timeToMinutes(a)
        val y = PrayerTimesEngine.timeToMinutes(b)
        return x != null && y != null && x == y
    }

    /** Values that differ on dates both snapshots know, from [today] on. */
    fun changes(old: TimetableSnapshot, new: TimetableSnapshot, today: String): List<TimetableChange> {
        val result = mutableListOf<TimetableChange>()
        for ((date, newDay) in new) {
            if (date < today) continue
            val oldDay = old[date] ?: continue
            for ((key, newValue) in newDay) {
                val oldValue = oldDay[key] ?: continue
                if (sameTime(oldValue, newValue)) continue
                val (kind, prayer) = parseFieldKey(key) ?: continue
                result += TimetableChange(date, prayer, kind, oldValue, newValue)
            }
        }
        return sorted(result)
    }

    /** Folds newly found changes into unacknowledged ones. The oldest seen value stays as `oldTime`; a change that reverts disappears. */
    fun merge(pending: List<TimetableChange>, fresh: List<TimetableChange>, today: String): List<TimetableChange> {
        val byId = LinkedHashMap<String, TimetableChange>()
        pending.filter { it.date >= today }.forEach { byId[it.id] = it }
        for (change in fresh) {
            if (change.date < today) continue
            val existing = byId[change.id]
            if (existing == null) {
                byId[change.id] = change
            } else if (sameTime(existing.oldTime, change.newTime)) {
                byId.remove(change.id)
            } else {
                byId[change.id] = change.copy(oldTime = existing.oldTime)
            }
        }
        return sorted(byId.values.toList())
    }

    fun sorted(changes: List<TimetableChange>): List<TimetableChange> =
        changes.sortedWith(
            compareBy<TimetableChange>({ it.date }, { it.prayer.ordinal }, { it.kind.ordinal }),
        )

    /** Merges runs of consecutive dates that carry identical changes so a monthly iqamah change reads as one block. */
    fun groups(changes: List<TimetableChange>): List<TimetableChangeGroup> {
        fun nextIso(iso: String): String? = runCatching {
            val d = LocalDate.parse(iso).plusDays(1)
            PrayerTimesEngine.isoDateString(d.year, d.monthValue, d.dayOfMonth)
        }.getOrNull()

        fun signature(day: List<TimetableChange>) =
            day.joinToString(";") { "${it.prayer}|${it.kind}|${it.oldTime}|${it.newTime}" }

        val byDate = sorted(changes).groupBy { it.date }
        val groups = mutableListOf<TimetableChangeGroup>()
        var runStart: String? = null
        var runEnd: String? = null
        var runSignature: String? = null
        var runChanges: List<TimetableChange> = emptyList()

        fun flush() {
            val s = runStart
            val e = runEnd
            if (s != null && e != null) groups += TimetableChangeGroup(s, e, runChanges)
        }

        for (date in byDate.keys.sorted()) {
            val day = byDate.getValue(date)
            val sig = signature(day)
            val end = runEnd
            if (end != null && runSignature == sig && nextIso(end) == date) {
                runEnd = date
            } else {
                flush()
                runStart = date
                runEnd = date
                runSignature = sig
                runChanges = day
            }
        }
        flush()
        return groups
    }
}
