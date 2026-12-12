package com.mikhailspeaks.masjidly.features.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mikhailspeaks.masjidly.data.ConvexConfig
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.data.cache.PrayerTimesDiskCache
import com.mikhailspeaks.masjidly.data.convex.ConvexHttpClient
import com.mikhailspeaks.masjidly.data.convex.ConvexPrayerRepository
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Reschedules prayer notifications and iqamah change alerts after device reboot (alarms do not survive a reboot). */
class PrayerNotificationBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        scope.launch {
            try {
                val appContext = context.applicationContext
                val settings = SettingsStore(appContext)
                val notifications = settings.notifications

                val diskCache = PrayerTimesDiskCache(appContext)
                val mosques = diskCache.loadMosques() ?: return@launch
                val scheduler = PrayerNotificationScheduler(
                    appContext,
                    ConvexPrayerRepository(ConvexHttpClient(ConvexConfig.deploymentUrl)),
                    diskCache,
                )

                // Daily reminders follow the saved default masjid and the master toggle.
                if (notifications.masterEnabled) {
                    MosqueSelection.resolveSelectedMosque(
                        mosques = mosques,
                        selectedId = settings.selectedMosqueId,
                        selectedSlug = settings.selectedMosqueSlug,
                    )?.let { mosque ->
                        runCatching {
                            scheduler.rescheduleUpcomingPrayerNotifications(
                                mosque = mosque,
                                days = 7,
                                settings = notifications,
                                language = settings.appLanguage,
                                asrIqamahPreference = settings.asrIqamahPreference,
                            )
                        }
                    }
                }

                // Iqamah change alerts follow the masjid shown on Home and ignore the master toggle.
                val activeMosque = mosques.firstOrNull {
                    it.id == settings.activeMosqueTabId && it.id in settings.openMosqueTabIds
                } ?: MosqueSelection.resolveSelectedMosque(
                    mosques = mosques,
                    selectedId = settings.selectedMosqueId,
                    selectedSlug = settings.selectedMosqueSlug,
                )
                if (activeMosque != null) {
                    runCatching {
                        scheduler.rescheduleIqamahChangeAlerts(
                            mosque = activeMosque,
                            language = settings.appLanguage,
                            uses24Hour = settings.uses24HourTime,
                            asrIqamahPreference = settings.asrIqamahPreference,
                        )
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
