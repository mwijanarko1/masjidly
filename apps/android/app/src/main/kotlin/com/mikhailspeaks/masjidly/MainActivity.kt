package com.mikhailspeaks.masjidly

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import com.mikhailspeaks.masjidly.data.ConvexConfig
import com.mikhailspeaks.masjidly.features.audio.AdhanSoundPreviewPlayer
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationContent
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationRoute
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.data.cache.PrayerTimesDiskCache
import com.mikhailspeaks.masjidly.data.convex.ConvexHttpClient
import com.mikhailspeaks.masjidly.data.convex.ConvexPrayerRepository
import com.mikhailspeaks.masjidly.features.home.HomeViewModel
import com.mikhailspeaks.masjidly.features.home.HomeViewModelFactory
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationScheduler

class MainActivity : ComponentActivity() {
    private var notificationRoute by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        WindowCompat.setDecorFitsSystemWindows(window, false)

        AdhanSoundPreviewPlayer.attach(applicationContext)
        handleAdhanNotificationIntent(intent)
        // A recreated activity still holds its launch intent, which was already handled.
        if (savedInstanceState == null) handleNotificationRoute(intent)

        val settingsStore = SettingsStore(applicationContext)
        val diskCache = PrayerTimesDiskCache(applicationContext)
        val repository = ConvexPrayerRepository(ConvexHttpClient(ConvexConfig.deploymentUrl))
        val notificationScheduler = PrayerNotificationScheduler(applicationContext, repository, diskCache)
        val homeViewModelFactory = HomeViewModelFactory(
            applicationContext,
            repository,
            settingsStore,
            diskCache,
            notificationScheduler,
        )

        setContent {
            val homeViewModel: HomeViewModel = viewModel(factory = homeViewModelFactory)
            MasjidlyApp(
                homeViewModel = homeViewModel,
                settingsStore = settingsStore,
                viewModelFactory = homeViewModelFactory,
                notificationScheduler = notificationScheduler,
                notificationRoute = notificationRoute,
                onNotificationRouteHandled = { notificationRoute = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAdhanNotificationIntent(intent)
        handleNotificationRoute(intent)
    }

    private fun handleNotificationRoute(intent: Intent?) {
        // MainActivity itself is exported, so extras sent straight to it are ignored.
        if (intent?.component?.className != PrayerNotificationRoute.ACTIVITY_ALIAS) return
        val route = intent.getStringExtra(PrayerNotificationRoute.EXTRA_ROUTE) ?: return
        // Action taps do not clear their notification on their own.
        NotificationManagerCompat.from(this)
            .cancel(intent.getIntExtra(PrayerNotificationRoute.EXTRA_NOTIFICATION_ID, 0))
        intent.removeExtra(PrayerNotificationRoute.EXTRA_ROUTE)
        notificationRoute = route
    }

    private fun handleAdhanNotificationIntent(intent: Intent?) {
        if (intent == null) return
        val kind = intent.getStringExtra(PrayerNotificationContent.UserInfoKey.KIND) ?: return
        if (kind != PrayerNotificationContent.PayloadKind.ADHAN.wireValue) return
        AdhanSoundPreviewPlayer.toggle(this)
        intent.removeExtra(PrayerNotificationContent.UserInfoKey.KIND)
    }
}
