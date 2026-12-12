package com.mikhailspeaks.masjidly.features.notifications

import android.content.Context
import com.mikhailspeaks.masjidly.data.cache.PrayerTimesDiskCache
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.AsrIqamahPreference
import com.mikhailspeaks.masjidly.domain.MonthName
import com.mikhailspeaks.masjidly.domain.MonthPrayerData
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.NotificationSettings
import com.mikhailspeaks.masjidly.domain.PrayerRepository
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Android counterpart to iOS `PrayerNotificationScheduler.swift`.
 * Schedules up to 7 days of adhan, iqamah, and pre-reminders via exact alarms.
 */
class PrayerNotificationScheduler(
    private val context: Context,
    private val repository: PrayerRepository,
    private val diskCache: PrayerTimesDiskCache,
) {
    private val appContext = context.applicationContext
    private val alarmStore = PrayerNotificationAlarmStore(appContext)
    private val runLock = Mutex()
    private val runGeneration = AtomicInteger(0)
    private var addBudget = 0

    /** Iqamah change alerts keep their own alarm ids and ticket so regular reminder cancellation never touches them. */
    private val changeAlarmStore = PrayerNotificationAlarmStore(
        appContext,
        PrayerNotificationAlarmStore.CHANGE_ALERTS_PREFS_NAME,
    )
    private val changeTicket = AtomicInteger(0)

    suspend fun requestAuthorizationIfNeeded(): Boolean {
        PrayerNotificationContent.ensureChannel(appContext)
        return PrayerNotificationPermissions.hasPostNotificationsPermission(appContext)
    }

    suspend fun cancelAllPrayerNotifications() {
        runLock.withLock {
            runGeneration.incrementAndGet()
            cancelAllForCurrentRun()
        }
    }

    suspend fun rescheduleUpcomingPrayerNotifications(
        mosque: Mosque,
        days: Int = 7,
        settings: NotificationSettings,
        language: AppLanguage,
        asrIqamahPreference: AsrIqamahPreference,
    ) {
        runLock.withLock {
            rescheduleForCurrentRun(
                mosque = mosque,
                days = days,
                settings = settings,
                language = language,
                asrIqamahPreference = asrIqamahPreference,
            )
        }
    }

    private suspend fun rescheduleForCurrentRun(
        mosque: Mosque,
        days: Int,
        settings: NotificationSettings,
        language: AppLanguage,
        asrIqamahPreference: AsrIqamahPreference,
    ) {
        val generation = runGeneration.incrementAndGet()
        scheduledThisRun.clear()
        cancelAllForCurrentRun()
        if (!settings.masterEnabled) return

        val granted = requestAuthorizationIfNeeded()
        if (!granted || !isCurrentGeneration(generation)) return

        addBudget = MAX_PENDING_NOTIFICATIONS

        val slug = mosque.slug
        val mosqueName = mosque.name
        val nowParts = PrayerTimesEngine.getDateInSheffield(Instant.now())
        val baseDay = LocalDate.of(nowParts.year, nowParts.month, nowParts.day)
            .atStartOfDay(PrayerTimesEngine.sheffieldTimeZone)
            .toInstant()

        val monthlyCache = mutableMapOf<String, MonthPrayerData?>()

        for (offset in 0 until maxOf(1, days)) {
            if (!isCurrentGeneration(generation)) return
            val dayDate = baseDay.plus(offset.toLong(), ChronoUnit.DAYS)
            val comps = PrayerTimesEngine.getDateInSheffield(dayDate)
            val iso = PrayerTimesEngine.isoDateString(comps.year, comps.month, comps.day)
            val monthName = MonthName.from(comps.month) ?: continue

            val monthKey = "${slug}-${comps.year}-${monthName.rawValue}"
            val monthly: MonthPrayerData? = if (monthlyCache.containsKey(monthKey)) {
                monthlyCache[monthKey]
            } else {
                val loaded = diskCache.loadMonthly(slug, monthName.rawValue, comps.year)
                    ?: runCatching {
                        repository.getMonthlyPrayerTimes(slug, monthName, comps.year)
                            ?.also { diskCache.saveMonthly(slug, monthName.rawValue, comps.year, it) }
                    }.getOrNull()
                monthlyCache[monthKey] = loaded
                loaded
            }
            val ramadan = diskCache.loadRamadan(slug, iso)
                ?: runCatching {
                    repository.getRamadanTimetable(slug, iso)
                        ?.also { diskCache.saveRamadan(slug, iso, it) }
                }.getOrNull()

            val displayed = try {
                PrayerTimesEngine.resolvePrayerTimes(
                    on = dayDate,
                    monthly = monthly,
                    ramadan = ramadan,
                    asrTimingPreference = asrIqamahPreference,
                )
            } catch (_: Exception) {
                continue
            }
            val iq = try {
                PrayerTimesEngine.resolveIqamahTimes(
                    on = dayDate,
                    monthly = monthly,
                    ramadan = ramadan,
                )
            } catch (_: Exception) {
                continue
            }

            val isFriday = dayDate.atZone(PrayerTimesEngine.sheffieldTimeZone).dayOfWeek == DayOfWeek.FRIDAY

            scheduleAdhanIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.fajr.adhan",
                "masjidly.prayer.$slug.$iso.fajr.adhan_reminder",
                "fajr", displayed.fajr, isFriday, dayDate, language, generation,
            )
            scheduleIqamahIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.fajr.iqamah",
                "masjidly.prayer.$slug.$iso.fajr.iqamah_reminder",
                "fajr",
                PrayerTimesEngine.getIqamahTime("fajr", displayed.fajr, iq),
                isFriday, dayDate, language, generation,
            )

            val dhuhrTime = displayed.dhuhr
            scheduleAdhanIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.dhuhr.adhan",
                "masjidly.prayer.$slug.$iso.dhuhr.adhan_reminder",
                "dhuhr", dhuhrTime, isFriday, dayDate, language, generation,
            )
            val iqLabel = if (isFriday) iq.jummah else PrayerTimesEngine.getIqamahTime("dhuhr", dhuhrTime, iq)
            val iqPrayerKey = if (isFriday) "jummah" else "dhuhr"
            scheduleIqamahIfEnabled(
                settings, slug, mosqueName, iso,
                "masjidly.prayer.$slug.$iso.$iqPrayerKey.iqamah",
                "masjidly.prayer.$slug.$iso.$iqPrayerKey.iqamah_reminder",
                "dhuhr", iqLabel, isFriday, dayDate, language, generation,
            )

            scheduleAdhanIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.asr.adhan",
                "masjidly.prayer.$slug.$iso.asr.adhan_reminder",
                "asr", displayed.asr, isFriday, dayDate, language, generation,
            )
            scheduleIqamahIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.asr.iqamah",
                "masjidly.prayer.$slug.$iso.asr.iqamah_reminder",
                "asr",
                PrayerTimesEngine.selectAsrIqamahTime(iq.asr, displayed.asr, asrIqamahPreference),
                isFriday, dayDate, language, generation,
            )

            scheduleAdhanIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.maghrib.adhan",
                "masjidly.prayer.$slug.$iso.maghrib.adhan_reminder",
                "maghrib", displayed.maghrib, isFriday, dayDate, language, generation,
            )
            scheduleIqamahIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.maghrib.iqamah",
                "masjidly.prayer.$slug.$iso.maghrib.iqamah_reminder",
                "maghrib",
                PrayerTimesEngine.getIqamahTime("maghrib", displayed.maghrib, iq),
                isFriday, dayDate, language, generation,
            )

            scheduleAdhanIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.isha.adhan",
                "masjidly.prayer.$slug.$iso.isha.adhan_reminder",
                "isha", displayed.isha, isFriday, dayDate, language, generation,
            )
            scheduleIqamahIfEnabled(
                settings, slug, mosqueName, iso, "masjidly.prayer.$slug.$iso.isha.iqamah",
                "masjidly.prayer.$slug.$iso.isha.iqamah_reminder",
                "isha",
                PrayerTimesEngine.resolveIshaIqamahForDisplay(
                    slug = slug,
                    date = dayDate,
                    ishaAdhan = displayed.isha,
                    iqamahTimes = iq,
                    maghribAdhan = displayed.maghrib,
                ),
                isFriday, dayDate, language, generation,
            )
        }

        if (isCurrentGeneration(generation)) {
            finalizeRun()
        }
    }

    private fun isAdhanForPrayerEnabled(prayerKey: String, settings: NotificationSettings): Boolean =
        when (prayerKey) {
            "fajr" -> settings.adhanFajr
            "dhuhr" -> settings.adhanDhuhrJummah
            "asr" -> settings.adhanAsr
            "maghrib" -> settings.adhanMaghrib
            "isha" -> settings.adhanIsha
            else -> true
        }

    private fun isIqamahForPrayerEnabled(prayerKey: String, settings: NotificationSettings): Boolean =
        when (prayerKey) {
            "fajr" -> settings.iqamahFajr
            "dhuhr" -> settings.iqamahDhuhrJummah
            "asr" -> settings.iqamahAsr
            "maghrib" -> settings.iqamahMaghrib
            "isha" -> settings.iqamahIsha
            else -> true
        }

    private fun scheduleAdhanIfEnabled(
        settings: NotificationSettings,
        mosqueSlug: String,
        mosqueName: String,
        iso: String,
        id: String,
        reminderId: String,
        prayerKey: String,
        time: String,
        isFriday: Boolean,
        civilDay: Instant,
        language: AppLanguage,
        generation: Int,
    ) {
        if (!isAdhanForPrayerEnabled(prayerKey, settings)) return
        if (settings.adhanEnabled) {
            val (title, body) = PrayerNotificationContent.adhanCopy(prayerKey, isFriday, mosqueName, language)
            scheduleIfNeeded(
                id = id,
                title = title,
                body = body,
                civilDay = civilDay,
                hhmm = time,
                categoryId = PrayerNotificationContent.CategoryId.ADHAN,
                extras = adhanUserInfo(prayerKey, mosqueSlug, iso),
                generation = generation,
            )
        }
        val minutes = settings.preAdhanReminderMinutes
        if (minutes == null || minutes <= 0) return
        scheduleReminderIfNeeded(
            settings = settings,
            id = reminderId,
            mosqueSlug = mosqueSlug,
            mosqueName = mosqueName,
            iso = iso,
            prayerKey = prayerKey,
            kind = ReminderKind.BEFORE_ADHAN,
            minutesBefore = minutes,
            isFriday = isFriday,
            civilDay = civilDay,
            hhmm = time,
            language = language,
            generation = generation,
        )
    }

    private fun scheduleIqamahIfEnabled(
        settings: NotificationSettings,
        mosqueSlug: String,
        mosqueName: String,
        iso: String,
        id: String,
        reminderId: String,
        prayerKey: String,
        time: String,
        isFriday: Boolean,
        civilDay: Instant,
        language: AppLanguage,
        generation: Int,
    ) {
        if (!isIqamahForPrayerEnabled(prayerKey, settings)) return
        if (settings.iqamahEnabled) {
            val (title, body) = PrayerNotificationContent.iqamahCopy(prayerKey, isFriday, mosqueName, language)
            scheduleIfNeeded(
                id = id,
                title = title,
                body = body,
                civilDay = civilDay,
                hhmm = time,
                categoryId = PrayerNotificationContent.CategoryId.IQAMAH,
                extras = iqamahUserInfo(prayerKey, mosqueSlug, iso),
                generation = generation,
            )
        }
        val minutes = settings.preIqamahReminderMinutes
        if (minutes == null || minutes <= 0) return
        scheduleReminderIfNeeded(
            settings = settings,
            id = reminderId,
            mosqueSlug = mosqueSlug,
            mosqueName = mosqueName,
            iso = iso,
            prayerKey = prayerKey,
            kind = ReminderKind.BEFORE_IQAMAH,
            minutesBefore = minutes,
            isFriday = isFriday,
            civilDay = civilDay,
            hhmm = time,
            language = language,
            generation = generation,
        )
    }

    private enum class ReminderKind {
        BEFORE_ADHAN,
        BEFORE_IQAMAH,
    }

    private fun scheduleReminderIfNeeded(
        settings: NotificationSettings,
        id: String,
        mosqueSlug: String,
        mosqueName: String,
        iso: String,
        prayerKey: String,
        kind: ReminderKind,
        minutesBefore: Int,
        isFriday: Boolean,
        civilDay: Instant,
        hhmm: String,
        language: AppLanguage,
        generation: Int,
    ) {
        val targetDate = triggerDate(civilDay, hhmm) ?: return
        val fire = targetDate.minus(minutesBefore.toLong(), ChronoUnit.MINUTES)
        if (!fire.isAfter(Instant.now())) return

        val (title, body) = when (kind) {
            ReminderKind.BEFORE_ADHAN ->
                PrayerNotificationContent.beforeAdhanReminderCopy(
                    prayerKey, isFriday, minutesBefore, mosqueName, language,
                )
            ReminderKind.BEFORE_IQAMAH ->
                PrayerNotificationContent.beforeIqamahReminderCopy(
                    prayerKey, isFriday, minutesBefore, mosqueName, language,
                )
        }
        val payloadKind = when (kind) {
            ReminderKind.BEFORE_ADHAN -> PrayerNotificationContent.PayloadKind.REMINDER_BEFORE_ADHAN
            ReminderKind.BEFORE_IQAMAH -> PrayerNotificationContent.PayloadKind.REMINDER_BEFORE_IQAMAH
        }

        scheduleAt(
            id = id,
            title = title,
            body = body,
            fireAt = fire,
            categoryId = PrayerNotificationContent.CategoryId.REMINDER,
            extras = reminderUserInfo(payloadKind, prayerKey, mosqueSlug, iso, minutesBefore),
            generation = generation,
        )
    }

    private fun scheduleIfNeeded(
        id: String,
        title: String,
        body: String,
        civilDay: Instant,
        hhmm: String,
        categoryId: String,
        extras: Map<String, String>,
        generation: Int,
    ) {
        val fire = triggerDate(civilDay, hhmm) ?: return
        if (!fire.isAfter(Instant.now())) return
        scheduleAt(id, title, body, fire, categoryId, extras, generation)
    }

    private val scheduledThisRun = mutableListOf<String>()

    private fun scheduleAt(
        id: String,
        title: String,
        body: String,
        fireAt: Instant,
        categoryId: String,
        extras: Map<String, String>,
        generation: Int,
    ) {
        if (addBudget <= 0 || !isCurrentGeneration(generation)) return

        val intent = PrayerNotificationReceiver.buildIntent(
            context = appContext,
            id = id,
            title = title,
            body = body,
            categoryId = categoryId,
            extras = extras,
        )
        val pendingIntent = PrayerNotificationReceiver.pendingIntent(appContext, id, intent)
        PrayerNotificationReceiver.scheduleExact(appContext, fireAt.toEpochMilli(), pendingIntent)
        scheduledThisRun.add(id)
        addBudget -= 1

        if (!isCurrentGeneration(generation)) {
            PrayerNotificationReceiver.cancel(appContext, id)
            scheduledThisRun.remove(id)
        }
    }

    private fun cancelAllForCurrentRun() {
        alarmStore.scheduledIds().forEach { id ->
            PrayerNotificationReceiver.cancel(appContext, id)
        }
        scheduledThisRun.forEach { id ->
            PrayerNotificationReceiver.cancel(appContext, id)
        }
        scheduledThisRun.clear()
        alarmStore.clear()
    }

    private fun finalizeRun() {
        if (scheduledThisRun.isNotEmpty()) {
            alarmStore.replaceScheduledIds(scheduledThisRun)
        }
        scheduledThisRun.clear()
    }

    private fun isCurrentGeneration(generation: Int): Boolean =
        runGeneration.get() == generation

    private fun triggerDate(civilDay: Instant, hhmm: String): Instant? {
        val parts = hhmm.split(":").mapNotNull { it.toIntOrNull() }
        if (parts.size != 2 || parts[0] !in 0..23 || parts[1] !in 0..59) return null
        val day = PrayerTimesEngine.getDateInSheffield(civilDay)
        return LocalDate.of(day.year, day.month, day.day)
            .atTime(parts[0], parts[1])
            .atZone(PrayerTimesEngine.sheffieldTimeZone)
            .toInstant()
    }

    private fun adhanUserInfo(prayerKey: String, mosqueSlug: String, iso: String): Map<String, String> =
        mapOf(
            PrayerNotificationContent.UserInfoKey.KIND to PrayerNotificationContent.PayloadKind.ADHAN.wireValue,
            PrayerNotificationContent.UserInfoKey.PRAYER to prayerKey,
            PrayerNotificationContent.UserInfoKey.MOSQUE_SLUG to mosqueSlug,
            PrayerNotificationContent.UserInfoKey.ISO_DATE to iso,
        )

    private fun iqamahUserInfo(prayerKey: String, mosqueSlug: String, iso: String): Map<String, String> =
        mapOf(
            PrayerNotificationContent.UserInfoKey.KIND to PrayerNotificationContent.PayloadKind.IQAMAH.wireValue,
            PrayerNotificationContent.UserInfoKey.PRAYER to prayerKey,
            PrayerNotificationContent.UserInfoKey.MOSQUE_SLUG to mosqueSlug,
            PrayerNotificationContent.UserInfoKey.ISO_DATE to iso,
        )

    private fun reminderUserInfo(
        kind: PrayerNotificationContent.PayloadKind,
        prayerKey: String,
        mosqueSlug: String,
        iso: String,
        minutes: Int,
    ): Map<String, String> =
        mapOf(
            PrayerNotificationContent.UserInfoKey.KIND to kind.wireValue,
            PrayerNotificationContent.UserInfoKey.PRAYER to prayerKey,
            PrayerNotificationContent.UserInfoKey.MOSQUE_SLUG to mosqueSlug,
            PrayerNotificationContent.UserInfoKey.ISO_DATE to iso,
            PrayerNotificationContent.UserInfoKey.REMINDER_MINUTES to minutes.toString(),
        )

    // region Day-before iqamah change alerts

    /** Removes every pending change alert. Safe to call when none exist. */
    suspend fun cancelIqamahChangeAlerts() {
        changeTicket.incrementAndGet()
        runLock.withLock { cancelChangeAlarms() }
    }

    /**
     * Schedules local alerts 15 minutes after today's iqamah whenever tomorrow's published iqamah differs.
     * Follows [mosque] (the masjid shown on Home); a null mosque removes pending alerts.
     * Independent of the daily reminder master and per-prayer toggles. Throws on fetch failure so existing
     * alerts survive a transient network error.
     */
    suspend fun rescheduleIqamahChangeAlerts(
        mosque: Mosque?,
        language: AppLanguage,
        uses24Hour: Boolean,
        asrIqamahPreference: AsrIqamahPreference,
    ) {
        val ticket = changeTicket.incrementAndGet()
        runLock.withLock {
            if (changeTicket.get() != ticket) return
            rescheduleChangeAlertsForCurrentRun(ticket, mosque, language, uses24Hour, asrIqamahPreference)
        }
    }

    private fun cancelChangeAlarms() {
        changeAlarmStore.scheduledIds().forEach { id -> PrayerNotificationReceiver.cancel(appContext, id) }
        changeAlarmStore.clear()
    }

    private suspend fun rescheduleChangeAlertsForCurrentRun(
        ticket: Int,
        mosque: Mosque?,
        language: AppLanguage,
        uses24Hour: Boolean,
        asrIqamahPreference: AsrIqamahPreference,
    ) {
        if (mosque == null || !PrayerNotificationPermissions.hasPostNotificationsPermission(appContext)) {
            cancelChangeAlarms()
            return
        }

        val slug = mosque.slug
        val zone = mosque.timezone?.let { runCatching { ZoneId.of(it) }.getOrNull() }
            ?: PrayerTimesEngine.sheffieldTimeZone
        val now = Instant.now()
        val today = now.atZone(zone).toLocalDate()
        val monthlyCache = mutableMapOf<String, MonthPrayerData?>()
        val days = mutableListOf<IqamahChangePlanner.Day>()

        for (offset in 0..IqamahChangePlanner.HORIZON_DAYS) {
            if (changeTicket.get() != ticket) return
            val date = today.plusDays(offset.toLong())
            val monthName = MonthName.from(date.monthValue) ?: continue
            val iso = PrayerTimesEngine.isoDateString(date.year, date.monthValue, date.dayOfMonth)

            val monthKey = "${date.year}-${date.monthValue}"
            val monthly: MonthPrayerData? = if (monthlyCache.containsKey(monthKey)) {
                monthlyCache[monthKey]
            } else {
                val loaded = diskCache.loadMonthly(slug, monthName.rawValue, date.year)
                    ?: repository.getMonthlyPrayerTimes(slug, monthName, date.year)
                        ?.also { diskCache.saveMonthly(slug, monthName.rawValue, date.year, it) }
                monthlyCache[monthKey] = loaded
                loaded
            }
            val ramadan = diskCache.loadRamadan(slug, iso)
                ?: repository.getRamadanTimetable(slug, iso)
                    ?.also { diskCache.saveRamadan(slug, iso, it) }

            // Engine dates are Sheffield-noon anchored, so the engine sees the mosque-local calendar day.
            val engineDate = PrayerTimesEngine.sheffieldNoonUTC(date.year, date.monthValue, date.dayOfMonth)
            days += IqamahChangePlanner.Day(
                iso = iso,
                date = date,
                resolved = IqamahChangePlanner.resolveDay(
                    engineDate = engineDate,
                    isFriday = date.dayOfWeek == DayOfWeek.FRIDAY,
                    slug = slug,
                    monthly = monthly,
                    ramadan = ramadan,
                    asrPreference = asrIqamahPreference,
                ),
            )
        }
        if (changeTicket.get() != ticket) return

        val alerts = IqamahChangePlanner.alerts(days, zone, now).take(IqamahChangePlanner.MAX_PENDING_ALERTS)
        cancelChangeAlarms()

        val scheduled = mutableListOf<String>()
        try {
            for (alert in alerts) {
                if (changeTicket.get() != ticket) break
                val id = alert.identifier(slug)
                val (title, body) = PrayerNotificationContent.iqamahChangeCopy(
                    prayerKey = alert.prayerKey,
                    mosqueName = mosque.name,
                    oldTime = alert.oldTime,
                    newTime = alert.newTime,
                    firesOnChangeDay = alert.firesOnChangeDay,
                    uses24Hour = uses24Hour,
                    language = language,
                )
                val intent = PrayerNotificationReceiver.buildIntent(
                    context = appContext,
                    id = id,
                    title = title,
                    body = body,
                    categoryId = PrayerNotificationContent.CategoryId.REMINDER,
                    extras = mapOf(
                        PrayerNotificationContent.UserInfoKey.KIND to
                            PrayerNotificationContent.PayloadKind.IQAMAH_CHANGE.wireValue,
                        PrayerNotificationContent.UserInfoKey.PRAYER to alert.prayerKey,
                        PrayerNotificationContent.UserInfoKey.MOSQUE_SLUG to slug,
                        PrayerNotificationContent.UserInfoKey.ISO_DATE to alert.changeIso,
                    ),
                )
                PrayerNotificationReceiver.scheduleExact(
                    appContext,
                    alert.fireAt.toEpochMilli(),
                    PrayerNotificationReceiver.pendingIntent(appContext, id, intent),
                )
                scheduled += id
            }
        } finally {
            // Persist even when superseded mid-way so the next run can cancel what was already scheduled.
            if (scheduled.isNotEmpty()) changeAlarmStore.replaceScheduledIds(scheduled)
        }
    }

    // endregion

    companion object {
        /** iOS keeps at most 64 pending local notifications. */
        private const val MAX_PENDING_NOTIFICATIONS = 64
    }
}
