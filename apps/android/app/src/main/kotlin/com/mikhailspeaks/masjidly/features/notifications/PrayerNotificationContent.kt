package com.mikhailspeaks.masjidly.features.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.mikhailspeaks.masjidly.R
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.domain.NotificationSettings
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine

/** Screens a notification action can open. */
object PrayerNotificationRoute {
    const val EXTRA_ROUTE = "masjidly.route"
    const val EXTRA_NOTIFICATION_ID = "masjidly.notification_id"
    const val HOME = "home"
    const val TIMETABLE = "timetable"
    const val SETTINGS = "settings"
    /** The non-exported `activity-alias` that action intents go through. */
    const val ACTIVITY_ALIAS = "com.mikhailspeaks.masjidly.NotificationActionAlias"
}

/** Copy and channel wiring for prayer notifications — mirrors iOS `PrayerNotificationContent.swift`. */
object PrayerNotificationContent {
    const val CHANNEL_ID = "prayer-times"
    const val IDENTIFIER_PREFIX = "masjidly.prayer."

    object CategoryId {
        const val ADHAN = "masjidly.category.adhan"
        const val IQAMAH = "masjidly.category.iqamah"
        const val REMINDER = "masjidly.category.reminder"
    }

    object UserInfoKey {
        const val KIND = "masjidly.kind"
        const val PRAYER = "masjidly.prayer"
        const val MOSQUE_SLUG = "masjidly.mosque_slug"
        const val ISO_DATE = "masjidly.iso_date"
        const val REMINDER_MINUTES = "masjidly.reminder_minutes"
    }

    enum class PayloadKind(val wireValue: String) {
        ADHAN("adhan"),
        IQAMAH("iqamah"),
        REMINDER_BEFORE_ADHAN("reminderBeforeAdhan"),
        REMINDER_BEFORE_IQAMAH("reminderBeforeIqamah"),
        IQAMAH_CHANGE("iqamahChange"),
    }

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Prayer Times",
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply {
            description = "Adhan, iqamah, and prayer reminders"
        }
        manager.createNotificationChannel(channel)
    }

    fun prayerDisplayName(prayerKey: String, isFriday: Boolean, language: AppLanguage): String =
        when (prayerKey) {
            "fajr" -> LocaleStrings.t("settings.notification.fajr", language)
            "dhuhr" -> if (isFriday) {
                LocaleStrings.t("prayer.jummah", language)
            } else {
                LocaleStrings.t("settings.notification.dhuhr_jummah", language).substringBefore(" /")
            }
            "asr" -> LocaleStrings.t("settings.notification.asr", language)
            "maghrib" -> LocaleStrings.t("settings.notification.maghrib", language)
            "isha" -> LocaleStrings.t("settings.notification.isha", language)
            else -> prayerKey.replaceFirstChar { if (it.isLowerCase()) it.titlecase() else it.toString() }
        }

    /** Appends the selected mosque so lock-screen copy identifies which timetable fired. */
    fun bodyWithMosque(mosqueName: String, body: String): String {
        val trimmedMosque = mosqueName.trim()
        if (trimmedMosque.isEmpty()) return body
        val trimmedBody = body.trim()
        val core = if (trimmedBody.endsWith(".")) trimmedBody.dropLast(1) else trimmedBody
        return "$core in $trimmedMosque."
    }

    fun adhanCopy(
        prayerKey: String,
        isFriday: Boolean,
        mosqueName: String,
        language: AppLanguage,
    ): Pair<String, String> {
        val name = prayerDisplayName(prayerKey, isFriday, language)
        val trimmedMosque = mosqueName.trim()
        val body = if (trimmedMosque.isEmpty()) {
            LocaleStrings.t("notification.copy.adhan.body_fallback", language)
        } else {
            LocaleStrings.format("notification.copy.adhan.body", language, trimmedMosque)
        }
        return LocaleStrings.format("notification.copy.adhan.title", language, name) to body
    }

    fun iqamahCopy(
        prayerKey: String,
        isFriday: Boolean,
        mosqueName: String,
        language: AppLanguage,
    ): Pair<String, String> {
        val name = prayerDisplayName(prayerKey, isFriday, language)
        return LocaleStrings.format("notification.copy.iqamah.title", language, name) to
            bodyWithMosque(
                mosqueName,
                LocaleStrings.format("notification.copy.iqamah.body", language, name),
            )
    }

    fun beforeAdhanReminderCopy(
        prayerKey: String,
        isFriday: Boolean,
        minutes: Int,
        mosqueName: String,
        language: AppLanguage,
    ): Pair<String, String> {
        val name = prayerDisplayName(prayerKey, isFriday, language)
        return LocaleStrings.format("notification.copy.before_adhan.title", language, name) to
            bodyWithMosque(
                mosqueName,
                LocaleStrings.format("notification.copy.before_adhan.body", language, minutes.toString()),
            )
    }

    fun beforeIqamahReminderCopy(
        prayerKey: String,
        isFriday: Boolean,
        minutes: Int,
        mosqueName: String,
        language: AppLanguage,
    ): Pair<String, String> {
        val name = prayerDisplayName(prayerKey, isFriday, language)
        return LocaleStrings.format("notification.copy.before_iqamah.title", language, name) to
            bodyWithMosque(
                mosqueName,
                LocaleStrings.format("notification.copy.before_iqamah.body", language, minutes.toString()),
            )
    }

    /** Day-before iqamah change alert. [firesOnChangeDay] swaps "tomorrow" for "today" when the alert lands after midnight. */
    fun iqamahChangeCopy(
        prayerKey: String,
        mosqueName: String,
        oldTime: String,
        newTime: String,
        firesOnChangeDay: Boolean,
        uses24Hour: Boolean,
        language: AppLanguage,
        isTest: Boolean = false,
    ): Pair<String, String> {
        val suffix = if (firesOnChangeDay) "today" else "tomorrow"
        val locale = language.resolvedLocale()
        val name = prayerDisplayName(prayerKey, false, language)
        val old = PrayerTimesEngine.formatPrayerTimeForDisplay(oldTime, uses24Hour, locale)
        val new = PrayerTimesEngine.formatPrayerTimeForDisplay(newTime, uses24Hour, locale)
        var title = LocaleStrings.t("notification.copy.iqamah_change.title_$suffix", language)
            .replace("{prayer}", name)
        var body = LocaleStrings.t("notification.copy.iqamah_change.body_$suffix", language)
            .replace("{old}", old)
            .replace("{new}", new)
            .replace("{mosque}", mosqueName.trim())
        if (isTest) {
            title = LocaleStrings.t("notification.copy.iqamah_change.test_prefix", language) + title
            body += " " + LocaleStrings.t("notification.copy.iqamah_change.test_note", language)
        }
        return title to body
    }

    @Suppress("UNUSED_PARAMETER")
    fun usesSound(settings: NotificationSettings, channel: SoundChannel): Boolean = true

    enum class SoundChannel {
        ADHAN,
        IQAMAH,
        REMINDER,
    }

    fun debugUserInfo(
        kind: PayloadKind,
        prayerKey: String,
        mosqueSlug: String,
        isoDate: String = "2099-01-01",
    ): Map<String, String> = mapOf(
        UserInfoKey.KIND to kind.wireValue,
        UserInfoKey.PRAYER to prayerKey,
        UserInfoKey.MOSQUE_SLUG to mosqueSlug,
        UserInfoKey.ISO_DATE to isoDate,
    )

    /** Bundled adhan for in-app playback — mirrors iOS `bundledAdhanPlaybackURL()`. */
    fun bundledAdhanRawResource(): Int? {
        val candidates = listOf(
            R.raw.adhan_1,
            R.raw.adhan_2,
        )
        return candidates.firstOrNull()
    }
}
