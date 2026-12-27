package com.mikhailspeaks.masjidly.ui.navigation

import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.mikhailspeaks.masjidly.BuildConfig
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.domain.TimetableChange
import com.mikhailspeaks.masjidly.domain.TimetableChangeKind
import com.mikhailspeaks.masjidly.domain.TimetableChangeNotice
import com.mikhailspeaks.masjidly.domain.TimetableChangePrayer
import com.mikhailspeaks.masjidly.features.compare.CompareScreen
import com.mikhailspeaks.masjidly.features.home.HomeScreen
import com.mikhailspeaks.masjidly.features.home.HomeViewModel
import com.mikhailspeaks.masjidly.features.map.MosqueMapScreen
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationScheduler
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingFlowViewModel
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationRoute
import com.mikhailspeaks.masjidly.features.settings.SettingsScreen
import kotlinx.coroutines.flow.first
import com.mikhailspeaks.masjidly.features.settings.SettingsViewModel
import com.mikhailspeaks.masjidly.features.timetable.TimetableScreen
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun MasjidlyNavHost(
    homeViewModel: HomeViewModel,
    settingsStore: SettingsStore,
    viewModelFactory: ViewModelProvider.Factory,
    notificationScheduler: PrayerNotificationScheduler,
    onboardingViewModel: OnboardingFlowViewModel,
    notificationRoute: String? = null,
    onNotificationRouteHandled: () -> Unit = {},
    appModalVisible: Boolean = false,
    onTestWhatsNew: () -> Unit = {},
    onTestUpdatePrompt: () -> Unit = {},
) {
    val navController = rememberNavController()
    var closestMosquePromptTestTrigger by remember { mutableIntStateOf(0) }
    var timetableChangePreview by remember { mutableStateOf<TimetableChangeNotice?>(null) }
    val homeState by homeViewModel.uiState.collectAsState()
    val settingsRevision by settingsStore.revision.collectAsState()

    LaunchedEffect(homeState.selectedMosque?.slug) {
        timetableChangePreview = null
    }

    @Suppress("UNUSED_VARIABLE")
    val _tick = settingsRevision

    LaunchedEffect(notificationRoute) {
        val route = notificationRoute ?: return@LaunchedEffect
        // Effects run before NavHost has set its graph on a cold start.
        navController.currentBackStackEntryFlow.first()
        navController.popBackStack(MasjidlyDestination.Home, inclusive = false)
        when (route) {
            PrayerNotificationRoute.TIMETABLE -> navController.navigate(MasjidlyDestination.Timetable)
            PrayerNotificationRoute.SETTINGS -> navController.navigate(MasjidlyDestination.Settings)
        }
        onNotificationRouteHandled()
    }

    // Compare and the map both open a mosque as a home tab.
    fun openMosqueTab(mosque: Mosque) {
        if (mosque.id !in settingsStore.openMosqueTabIds) {
            val current = settingsStore.openMosqueTabIds.ifEmpty {
                listOfNotNull(settingsStore.selectedMosqueId)
            }
            settingsStore.openMosqueTabIds = current + mosque.id
        }
        settingsStore.activateMosqueSelection(
            id = mosque.id,
            slug = mosque.slug,
            cityGroupingKey = mosque.cityGroupingKey,
            countryGroupingKey = MosqueSelection.countryGroupingKey(mosque),
        )
        homeViewModel.applySelectionFromSettings(tabSwitch = true)
        navController.popBackStack()
    }

    NavHost(
        navController = navController,
        startDestination = MasjidlyDestination.Home,
        // iOS `QuickFadeCover`: the top page fades quickly over one that stays opaque, so the
        // window behind never shows through.
        enterTransition = { fadeIn(tween(150)) },
        exitTransition = { fadeOut(tween(150), targetAlpha = 1f) },
        popEnterTransition = { fadeIn(tween(150), initialAlpha = 1f) },
        popExitTransition = { fadeOut(tween(150)) },
    ) {
        composable(MasjidlyDestination.Home) {
            HomeScreen(
                viewModel = homeViewModel,
                settingsStore = settingsStore,
                onboardingViewModel = onboardingViewModel,
                closestMosquePromptTestTrigger = closestMosquePromptTestTrigger,
                appModalVisible = appModalVisible,
                timetableChangePreview = timetableChangePreview,
                onDismissTimetableChangePreview = { timetableChangePreview = null },
                onOpenTimetable = { navController.navigate(MasjidlyDestination.Timetable) },
                onOpenCompare = { navController.navigate(MasjidlyDestination.Compare) },
                onOpenMap = { navController.navigate(MasjidlyDestination.Map) },
                onOpenSettings = { navController.navigate(MasjidlyDestination.Settings) },
            )
        }
        composable(MasjidlyDestination.Timetable) {
            TimetableScreen(
                homeViewModel = homeViewModel,
                settingsStore = settingsStore,
                onboardingViewModel = onboardingViewModel,
                onBack = {
                    navController.popBackStack()
                },
            )
        }
        composable(MasjidlyDestination.Compare) {
            CompareScreen(
                homeViewModel = homeViewModel,
                settingsStore = settingsStore,
                onBack = { navController.popBackStack() },
                onOpenMosque = ::openMosqueTab,
            )
        }
        composable(MasjidlyDestination.Map) {
            MosqueMapScreen(
                homeViewModel = homeViewModel,
                settingsStore = settingsStore,
                onBack = { navController.popBackStack() },
                onOpenMosque = ::openMosqueTab,
            )
        }
        composable(MasjidlyDestination.Settings) {
            val settingsViewModel: SettingsViewModel = viewModel(factory = viewModelFactory)
            LaunchedEffect(homeState.mosques) {
                settingsViewModel.updateMosques(homeState.mosques)
            }
            SettingsScreen(
                homeViewModel = homeViewModel,
                settingsViewModel = settingsViewModel,
                settingsStore = settingsStore,
                onboardingViewModel = onboardingViewModel,
                onBack = {
                    navController.popBackStack()
                },
                onTestWhatsNew = onTestWhatsNew,
                onTestUpdatePrompt = onTestUpdatePrompt,
                onTestTimetableChanges = {
                    if (BuildConfig.DEBUG) {
                        timetableChangePreview = homeState.selectedMosque?.let(::makeTimetableChangePreview)
                        navController.popBackStack()
                    }
                },
                onTestClosestMosquePrompt = {
                    closestMosquePromptTestTrigger++
                    navController.popBackStack()
                },
            )
        }
    }
}

private fun makeTimetableChangePreview(mosque: Mosque): TimetableChangeNotice {
    val zone = runCatching { ZoneId.of(mosque.timezone ?: "Europe/London") }
        .getOrDefault(ZoneId.of("Europe/London"))
    val today = LocalDate.now(zone)
    val changes = (0..6).flatMap { offset ->
        val date = today.plusDays(offset.toLong()).toString()
        listOf(
            TimetableChange(date, TimetableChangePrayer.FAJR, TimetableChangeKind.IQAMAH, "05:45", "06:00"),
            TimetableChange(date, TimetableChangePrayer.ISHA, TimetableChangeKind.ADHAN,
                PrayerTimesEngine.minutesToTime(18 * 60 + offset),
                PrayerTimesEngine.minutesToTime(18 * 60 + 15 + offset)),
        )
    }
    return TimetableChangeNotice(mosque.slug, changes)
}
