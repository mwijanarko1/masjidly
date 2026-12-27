package com.mikhailspeaks.masjidly.features.notifications

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.mikhailspeaks.masjidly.MainActivity
import com.mikhailspeaks.masjidly.R
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import java.util.UUID

object PrayerNotificationPresenter {
    fun show(
        context: Context,
        id: String,
        title: String,
        body: String,
        categoryId: String,
        extras: Map<String, String>,
    ) {
        if (!PrayerNotificationPermissions.hasPostNotificationsPermission(context)) return
        PrayerNotificationContent.ensureChannel(context)

        val launchIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            extras.forEach { (key, value) -> putExtra(key, value) }
        }
        val contentPendingIntent = PendingIntent.getActivity(
            context,
            id.hashCode(),
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val extrasBundle = Bundle().apply {
            extras.forEach { (key, value) -> putString(key, value) }
        }

        val sourceIntent = PrayerNotificationReceiver.buildIntent(context, id, title, body, categoryId, extras)
        val language = SettingsStore(context).appLanguage
        fun actionTitle(key: String) = LocaleStrings.t("notification.action.$key", language)

        /** Opens the app on the screen the action names, like iOS. */
        fun openRoute(route: String): PendingIntent {
            val intent = Intent().apply {
                setClassName(context, PrayerNotificationRoute.ACTIVITY_ALIAS)
                action = "$route:$id"
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(PrayerNotificationRoute.EXTRA_ROUTE, route)
                putExtra(PrayerNotificationRoute.EXTRA_NOTIFICATION_ID, id.hashCode())
            }
            return PendingIntent.getActivity(
                context,
                id.hashCode(),
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        val builder = NotificationCompat.Builder(context, PrayerNotificationContent.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(contentPendingIntent)
            .setCategory(categoryId)
            .setExtras(extrasBundle)

        fun addRoute(key: String, route: String) {
            builder.addAction(R.drawable.ic_notification, actionTitle(key), openRoute(route))
        }

        fun addBroadcast(key: String, action: String) {
            builder.addAction(
                R.drawable.ic_notification,
                actionTitle(key),
                PrayerNotificationActionReceiver.pendingIntent(context, id, action, sourceIntent),
            )
        }

        // Same actions per category as iOS `PrayerNotificationContent.registerCategories`.
        when (categoryId) {
            PrayerNotificationContent.CategoryId.ADHAN -> {
                addRoute("view_times", PrayerNotificationRoute.HOME)
                addBroadcast("snooze_reminder", PrayerNotificationActionReceiver.ACTION_SNOOZE)
            }
            PrayerNotificationContent.CategoryId.IQAMAH -> {
                addRoute("view_mosque", PrayerNotificationRoute.SETTINGS)
                addRoute("open_timetable", PrayerNotificationRoute.TIMETABLE)
            }
            else -> {
                addRoute("open_timetable", PrayerNotificationRoute.TIMETABLE)
                addBroadcast("dismiss", PrayerNotificationActionReceiver.ACTION_DISMISS)
            }
        }

        val notification = builder.build()

        NotificationManagerCompat.from(context).notify(id.hashCode(), notification)
    }

    fun showInstantTest(
        context: Context,
        title: String,
        body: String,
        categoryId: String,
        extras: Map<String, String>,
    ) {
        show(
            context = context,
            id = "masjidly.debug.${UUID.randomUUID()}",
            title = title,
            body = body,
            categoryId = categoryId,
            extras = extras,
        )
    }
}
