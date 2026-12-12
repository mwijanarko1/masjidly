package com.mikhailspeaks.masjidly.features.notifications

import android.content.Context

/** Tracks scheduled alarm identifiers so they can be cancelled on reschedule. */
internal class PrayerNotificationAlarmStore(context: Context, prefsName: String = PREFS_NAME) {
    private val prefs = context.applicationContext.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    fun scheduledIds(): Set<String> =
        prefs.getStringSet(KEY_IDS, emptySet()).orEmpty()

    fun replaceScheduledIds(ids: Collection<String>) {
        prefs.edit().putStringSet(KEY_IDS, ids.toSet()).apply()
    }

    fun clear() {
        prefs.edit().remove(KEY_IDS).apply()
    }

    companion object {
        private const val PREFS_NAME = "masjidly_prayer_notification_alarms"
        /** Separate store so regular reminders can be cancelled without touching iqamah change alerts. */
        const val CHANGE_ALERTS_PREFS_NAME = "masjidly_iqamah_change_alarms"
        private const val KEY_IDS = "scheduled_ids"
    }
}
