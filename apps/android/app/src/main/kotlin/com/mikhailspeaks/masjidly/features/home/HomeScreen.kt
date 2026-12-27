package com.mikhailspeaks.masjidly.features.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Menu
import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.toArgb
import com.mikhailspeaks.masjidly.features.share.PrayerShareCard
import com.mikhailspeaks.masjidly.features.share.PrayerShareCardRenderer
import com.mikhailspeaks.masjidly.features.share.PrayerShareColors
import com.mikhailspeaks.masjidly.features.share.PrayerShareIntent
import com.mikhailspeaks.masjidly.ui.haptic.HapticTextButton
import com.mikhailspeaks.masjidly.ui.haptic.hapticClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.unit.max
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import com.mikhailspeaks.masjidly.ui.home.AtmosphericSkyBackground
import com.mikhailspeaks.masjidly.ui.home.rememberHomeThemeAnimation
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mikhailspeaks.masjidly.BuildConfig
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.domain.HijriCalendar
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.DailyIqamahTimes
import com.mikhailspeaks.masjidly.domain.DailyPrayerTimes
import com.mikhailspeaks.masjidly.domain.ClosestMosquePromptDecision
import com.mikhailspeaks.masjidly.features.updates.WhatsNew
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import com.mikhailspeaks.masjidly.domain.PrayerLocalization
import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import com.mikhailspeaks.masjidly.domain.TimetableChangeNotice
import com.mikhailspeaks.masjidly.features.settings.AppReviewPromptCoordinator
import com.mikhailspeaks.masjidly.features.settings.MasjidlySupportMail
import com.mikhailspeaks.masjidly.features.settings.SettingsClosestMosqueLocationProvider
import com.mikhailspeaks.masjidly.features.onboarding.HomeOnboardingOverlay
import com.mikhailspeaks.masjidly.features.onboarding.CoachMarkVariant
import com.mikhailspeaks.masjidly.features.onboarding.MosqueSelectionOnboardingScreen
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingCoachMarkView
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingFlowViewModel
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingHighlight
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingScrim
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingStep
import com.mikhailspeaks.masjidly.features.qibla.rememberQiblaRotation
import com.mikhailspeaks.masjidly.ui.home.HomeDateFormatting
import com.mikhailspeaks.masjidly.ui.home.QiblaPrayerIcon
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.home.TimeTheme
import com.mikhailspeaks.masjidly.ui.home.heroCountdownLabel
import com.mikhailspeaks.masjidly.ui.theme.ClockBadgeCheckmarkIcon
import com.mikhailspeaks.masjidly.ui.theme.ShareBoldIcon
import com.mikhailspeaks.masjidly.ui.theme.MeridiemText
import com.mikhailspeaks.masjidly.ui.theme.rememberAppTextStyle
import com.mikhailspeaks.masjidly.ui.glass.GlassLayer
import com.mikhailspeaks.masjidly.ui.glass.liquidGlass
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoField
import java.util.Locale
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private fun Context.hasLocationPermission(): Boolean {
    val fine = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION)
    val coarse = ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION)
    return fine == PackageManager.PERMISSION_GRANTED || coarse == PackageManager.PERMISSION_GRANTED
}

private fun defaultAddTabMosqueId(available: List<Mosque>, current: Mosque?): String {
    if (current == null) return available.firstOrNull()?.id.orEmpty()
    val currentCountry = MosqueSelection.countryGroupingKey(current)
    available.firstOrNull {
        MosqueSelection.countryGroupingKey(it) == currentCountry && it.cityGroupingKey == current.cityGroupingKey
    }?.let { return it.id }
    available.firstOrNull {
        MosqueSelection.countryGroupingKey(it) == currentCountry
    }?.let { return it.id }
    return available.firstOrNull()?.id.orEmpty()
}

@Composable
fun HomeScreen(
    viewModel: HomeViewModel,
    settingsStore: SettingsStore,
    onboardingViewModel: OnboardingFlowViewModel,
    closestMosquePromptTestTrigger: Int = 0,
    /** True while an app-level modal (What's New, update or alarm prompt) owns the screen. */
    appModalVisible: Boolean = false,
    onOpenTimetable: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit,
    timetableChangePreview: TimetableChangeNotice? = null,
    onDismissTimetableChangePreview: () -> Unit = {},
) {
    val settingsRevision by settingsStore.revision.collectAsState()
    val state by viewModel.uiState.collectAsState()
    val onboardingState by onboardingViewModel.uiState.collectAsState()
    val locale = settingsStore.resolvedLocale()
    val language = settingsStore.appLanguage
    val uses24Hour = settingsStore.uses24HourTime
    val hideQibla = settingsStore.hideQiblaCompass
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val closestMosqueLocationProvider = remember(context) {
        SettingsClosestMosqueLocationProvider(context)
    }
    var hasLocationPermission by remember { mutableStateOf(context.hasLocationPermission()) }
    var showReviewPrompt by remember { mutableStateOf(false) }
    var showReviewFeedbackPrompt by remember { mutableStateOf(false) }
    var pendingClosestMosque by remember { mutableStateOf<Mosque?>(null) }
    var forceClosestMosquePrompt by remember { mutableStateOf(false) }
    var closestMosqueCheckTrigger by remember { mutableIntStateOf(0) }
    val openMosqueTabIds = settingsStore.openMosqueTabIds.ifEmpty {
        listOfNotNull(settingsStore.selectedMosqueId ?: state.selectedMosque?.id)
    }
    var showAddMosqueTab by remember { mutableStateOf(false) }
    var shareJob by remember { mutableStateOf<Job?>(null) }
    var addTabSelectedMosqueId by remember { mutableStateOf("") }
    var pendingCloseTab by remember { mutableStateOf<Mosque?>(null) }
    LaunchedEffect(state.mosques) {
        onboardingViewModel.startIfNeeded(state.mosques)
    }

    val onboardingStep = onboardingState.currentStep
    LaunchedEffect(settingsStore.hasCompletedOnboarding, onboardingStep, state.loadState, settingsRevision) {
        AppReviewPromptCoordinator.recordLaunchIfNeeded(settingsStore)
        if (AppReviewPromptCoordinator.shouldShowEnjoymentPrompt(settingsStore, onboardingStep != null)) {
            showReviewPrompt = true
        }
    }

    LaunchedEffect(
        settingsStore.hasCompletedOnboarding,
        onboardingStep,
        state.mosques,
        state.selectedMosque?.id,
        openMosqueTabIds,
        closestMosqueCheckTrigger,
    ) {
        if (forceClosestMosquePrompt) return@LaunchedEffect
        if (!settingsStore.hasCompletedOnboarding || onboardingStep != null || state.mosques.size < 2) {
            pendingClosestMosque = null
            return@LaunchedEffect
        }
        val location = closestMosqueLocationProvider.fetchLocation() ?: return@LaunchedEffect
        if (forceClosestMosquePrompt) return@LaunchedEffect
        val closest = ClosestMosquePromptDecision.closestMosque(
            mosques = state.mosques,
            userLat = location.latitude,
            userLng = location.longitude,
        ) ?: return@LaunchedEffect
        pendingClosestMosque = closest.takeIf {
            ClosestMosquePromptDecision.shouldPresent(
                closestMosqueId = it.id,
                selectedMosqueId = state.selectedMosque?.id ?: settingsStore.selectedMosqueId,
                dismissedClosestMosqueId = settingsStore.dismissedClosestMosqueId,
                visibleMosqueCount = MosqueSelection.visibleMosques(state.mosques).size,
                openMosqueTabIds = openMosqueTabIds,
            )
        }
    }

    LaunchedEffect(closestMosquePromptTestTrigger) {
        if (closestMosquePromptTestTrigger == 0) return@LaunchedEffect
        val selectedId = state.selectedMosque?.id ?: settingsStore.selectedMosqueId
        forceClosestMosquePrompt = true
        pendingClosestMosque = MosqueSelection.visibleMosques(state.mosques).firstOrNull { it.id != selectedId }
    }

    val highlightPrayerShortcuts = false
    val highlightQibla = false
    val highlightTimetable = false
    val highlightSettings = false
    var showHomeMenu by remember { mutableStateOf(false) }
    BackHandler(enabled = showHomeMenu) { showHomeMenu = false }

    // Mirrors iOS `handleQiblaAuthorizationStatusChange` — re-enable compass when location is granted.
    DisposableEffect(lifecycleOwner, settingsRevision) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = context.hasLocationPermission()
                hasLocationPermission = granted
                if (granted && settingsStore.hideQiblaCompass) {
                    settingsStore.hideQiblaCompass = false
                }
                closestMosqueCheckTrigger++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            closestMosqueLocationProvider.clear()
        }
    }

    val dynamicTheme = TimeTheme.homeHeroTheme(state.displayedPrayerTimes, state.selectedPrayerIndex)
    val theme = settingsStore.resolvedTheme(dynamicTheme)
    val themeAnimation = rememberHomeThemeAnimation(theme)
    val textColor = themeAnimation.textColor

  @Suppress("UNUSED_VARIABLE")
    val _settingsTick = settingsRevision

    // Overlays refract the whole page. The page itself refracts the sky.
    GlassLayer(
        modifier = Modifier.fillMaxSize(),
        background = {
            GlassLayer(
                modifier = Modifier.fillMaxSize(),
                background = { AtmosphericSkyBackground(animation = themeAnimation) },
            ) {
                when {
                    state.displayedPrayerTimes != null && state.selectedMosque != null -> {
                        HomePrayerContent(
                            mosque = state.selectedMosque!!,
                            prayerTimes = state.displayedPrayerTimes!!,
                            iqamahTimes = state.iqamahTimes,
                            displayedDate = state.displayedDate,
                            monthData = state.monthData,
                            selectedPrayerIndex = state.selectedPrayerIndex,
                            currentPrayerIndex = state.currentPrayerIndex,
                            nextCountdown = state.nextCountdown,
                            uses24HourTime = uses24Hour,
                            asrPreference = settingsStore.asrIqamahPreference,
                            locale = locale,
                            language = language,
                            theme = theme,
                            textColor = textColor,
                            hideQibla = hideQibla,
                            showDuhaTime = settingsStore.showDuhaTime,
                            showIqamahTime = settingsStore.showIqamahTime,
                            locationPermissionGranted = hasLocationPermission,
                            onSelectPrayer = { index ->
                                viewModel.selectPrayerIndex(index)
                            },
                            highlightPrayerShortcuts = highlightPrayerShortcuts,
                            highlightQibla = highlightQibla,
                        )
                    }
                    state.selectedMosque != null &&
                        (state.loadState == HomeViewModel.LoadState.LOADED ||
                            state.loadState == HomeViewModel.LoadState.EMPTY) -> {
                        MissingMonthState(
                            theme = theme,
                            textColor = textColor,
                            language = language,
                            displayedDate = state.displayedDate,
                            locale = locale,
                            mosqueName = state.selectedMosque!!.name,
                            hasFallback = state.hasAvailablePrayerTimesFallback,
                            onGoToAvailable = viewModel::goToLastAvailablePrayerDate,
                        )
                    }
                    state.loadState == HomeViewModel.LoadState.LOADING ||
                        state.loadState == HomeViewModel.LoadState.IDLE -> {
                        CircularProgressIndicator(
                            modifier = Modifier.align(Alignment.Center),
                            color = textColor,
                        )
                    }
                    else -> {
                        HomeErrorState(
                            theme = theme,
                            textColor = textColor,
                            language = language,
                            onRetry = {
                                if (state.selectedMosque != null) viewModel.manualRefresh() else viewModel.load()
                            },
                        )
                    }
                }

                // A tap outside the open menu closes it.
                if (showHomeMenu) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) { detectTapGestures { showHomeMenu = false } },
                    )
                }

                HomeTopChrome(
                    menuOpen = showHomeMenu,
                    onMenuOpenChange = { showHomeMenu = it },
                    theme = theme,
                    textColor = textColor,
                    language = language,
                    displayedDate = state.displayedDate,
                    locale = locale,
                    hijriCalendar = settingsStore.hijriCalendar,
                    highlightTimetable = highlightTimetable,
                    highlightSettings = highlightSettings,
                    onOpenTimetable = onOpenTimetable,
                    onOpenCompare = onOpenCompare,
                    onOpenMap = onOpenMap,
                    onOpenSettings = onOpenSettings,
                    // No button until there are times to share.
                    onShare = if (state.timesMosqueId == null || state.timesMosqueId != state.selectedMosque?.id ||
                        state.displayedPrayerTimes == null
                    ) null else fun() {
                        val mosque = state.selectedMosque
                        val daily = state.displayedPrayerTimes
                        if (mosque != null && daily != null && shareJob?.isActive != true) {
                            val card = PrayerShareCard.create(
                                mosqueName = mosque.name,
                                mosqueSlug = mosque.slug,
                                date = state.displayedDate,
                                daily = daily,
                                iqamah = state.iqamahTimes,
                                jummahFallback = state.monthData?.jummahIqamah.orEmpty(),
                                uses24Hour = uses24Hour,
                                asrPreference = settingsStore.asrIqamahPreference,
                                locale = locale,
                                language = language,
                                hijriCalendar = settingsStore.hijriCalendar,
                            )
                            val colors = PrayerShareColors(theme.top.toArgb(), theme.bottom.toArgb(), theme.textColor.toArgb())
                            shareJob = scope.launch {
                                runCatching {
                                    val send = withContext(Dispatchers.IO) {
                                        val bitmap = PrayerShareCardRenderer.render(context, card, colors, language)
                                        PrayerShareIntent.create(context, bitmap)
                                    }
                                    context.startActivity(Intent.createChooser(send, null))
                                }.onFailure { Log.e("PrayerShare", "Could not share prayer times", it) }
                            }
                        }
                    },
                    onPreviousDay = viewModel::goToPreviousDay,
                    onNextDay = viewModel::goToNextDay,
                    onGoToToday = viewModel::goToToday,
                    onGoToDate = viewModel::goToDate,
                )

                if (onboardingStep == null && state.mosques.isNotEmpty()) {
                    val ids = settingsStore.openMosqueTabIds.ifEmpty {
                        listOfNotNull(settingsStore.selectedMosqueId ?: state.selectedMosque?.id)
                    }
                    val available = state.mosques.filter { it.id !in ids }
                    fun selectTab(mosque: Mosque) {
                        settingsStore.activateMosqueSelection(
                            id = mosque.id,
                            slug = mosque.slug,
                            cityGroupingKey = mosque.cityGroupingKey,
                            countryGroupingKey = MosqueSelection.countryGroupingKey(mosque),
                        )
                        viewModel.applySelectionFromSettings(tabSwitch = true)
                    }
                    MosqueTabsBar(
                        openMosqueIds = ids,
                        mosques = state.mosques,
                        selectedMosqueId = state.selectedMosque?.id,
                        textColor = textColor,
                        usesLightForeground = theme.usesLightForeground,
                        showAdd = available.isNotEmpty(),
                        onSelect = ::selectTab,
                        onClose = { id -> pendingCloseTab = state.mosques.firstOrNull { it.id == id } },
                        onReorder = { reordered -> settingsStore.openMosqueTabIds = reordered },
                        onAdd = {
                            addTabSelectedMosqueId = defaultAddTabMosqueId(
                                available = available,
                                current = state.selectedMosque,
                            )
                            showAddMosqueTab = true
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 20.dp),
                    )
                    pendingCloseTab?.let { mosque ->
                        OnboardingCoachMarkView(
                            title = "Remove tab?",
                            message = "Remove ${mosque.name} from your tabs?",
                            theme = theme,
                            variant = CoachMarkVariant.Center,
                            primaryButtonTitle = "Remove",
                            onPrimaryButton = {
                                val remaining = ids.filter { it != mosque.id }
                                settingsStore.openMosqueTabIds = remaining
                                if (settingsStore.activeMosqueTabId == mosque.id ||
                                    (settingsStore.activeMosqueTabId == null && state.selectedMosque?.id == mosque.id)
                                ) {
                                    state.mosques.firstOrNull { it.id == remaining.firstOrNull() }?.let(::selectTab)
                                }
                                pendingCloseTab = null
                            },
                            secondaryButtonTitle = "Cancel",
                            onSecondaryButton = { pendingCloseTab = null },
                            isDestructiveConfirmation = true,
                        )
                    }
                    if (showAddMosqueTab) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            OnboardingScrim(
                                theme = theme,
                                modifier = Modifier.hapticClickable { showAddMosqueTab = false },
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 18.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                MosqueSelectionOnboardingScreen(
                                    mosques = available,
                                    theme = theme,
                                    language = language,
                                    selectedMosqueId = addTabSelectedMosqueId,
                                    isContinuing = false,
                                    onSelectedMosqueIdChange = { addTabSelectedMosqueId = it },
                                    onContinue = { mosque ->
                                        showAddMosqueTab = false
                                        settingsStore.openMosqueTabIds = ids + mosque.id
                                        selectTab(mosque)
                                    },
                                    showShell = false,
                                )
                            }
                        }
                    }
                }
            }
        },
    ) {
        onboardingStep?.let { step ->
            Box(modifier = Modifier.fillMaxSize()) {
                HomeOnboardingOverlay(
                    step = step,
                    theme = theme,
                    language = language,
                    mosques = state.mosques,
                    onboarding = onboardingViewModel,
                    onboardingState = onboardingState,
                    settingsStore = settingsStore,
                )
            }
        }

        val closestPromptMosque = pendingClosestMosque?.takeIf {
            onboardingStep == null && !showReviewPrompt && !showReviewFeedbackPrompt &&
                (forceClosestMosquePrompt || it.id !in openMosqueTabIds)
        }
        closestPromptMosque?.let { closest ->
            ClosestMosquePromptOverlay(
                theme = theme,
                language = language,
                closestMosqueName = closest.name,
                selectedMosqueName = state.selectedMosque?.name.orEmpty(),
                onUseClosest = {
                    forceClosestMosquePrompt = false
                    settingsStore.dismissedClosestMosqueId = closest.id
                    if (settingsStore.openMosqueTabIds.isEmpty()) {
                        settingsStore.openMosqueTabIds = listOfNotNull(settingsStore.selectedMosqueId ?: state.selectedMosque?.id)
                    }
                    if (closest.id !in settingsStore.openMosqueTabIds) {
                        settingsStore.openMosqueTabIds = settingsStore.openMosqueTabIds + closest.id
                    }
                    settingsStore.activateMosqueSelection(
                        id = closest.id,
                        slug = closest.slug,
                        cityGroupingKey = closest.cityGroupingKey,
                        countryGroupingKey = MosqueSelection.countryGroupingKey(closest),
                    )
                    pendingClosestMosque = null
                    // Same path as tab/settings activation — refreshes home, widget, and notifications.
                    viewModel.applySelectionFromSettings()
                },
                onKeepSelected = {
                    forceClosestMosquePrompt = false
                    settingsStore.dismissedClosestMosqueId = closest.id
                    pendingClosestMosque = null
                },
            )
        }

        // Shows only when nothing else owns the screen; it returns by itself once those finish.
        val previewNotice = timetableChangePreview?.takeIf {
            BuildConfig.DEBUG && it.mosqueSlug == state.selectedMosque?.slug
        }
        (previewNotice ?: state.timetableChangeNotice)?.takeIf {
            it.mosqueSlug == state.selectedMosque?.slug &&
                settingsStore.hasCompletedOnboarding &&
                onboardingStep == null &&
                (previewNotice != null || settingsStore.lastSeenBuildVersion == WhatsNew.fullVersionString) &&
                !appModalVisible &&
                !showReviewPrompt &&
                !showReviewFeedbackPrompt &&
                closestPromptMosque == null &&
                !showAddMosqueTab
        }?.let { notice ->
            TimetableChangeOverlay(
                theme = theme,
                language = language,
                mosqueName = state.selectedMosque?.name.orEmpty() + if (previewNotice != null) " (Test)" else "",
                changes = notice.changes,
                uses24Hour = uses24Hour,
                onDismiss = if (previewNotice != null) onDismissTimetableChangePreview else viewModel::acknowledgeTimetableChange,
            )
        }
    }

    if (showReviewPrompt) {
        val copy = ReviewPromptCopy.forLanguage(language)
        AlertDialog(
            onDismissRequest = { showReviewPrompt = false },
            title = { Text(copy.enjoymentTitle, style = rememberAppTextStyle(18f, FontWeight.SemiBold)) },
            text = { Text(copy.enjoymentMessage, style = rememberAppTextStyle(15f)) },
            confirmButton = {
                TextButton(onClick = {
                    showReviewPrompt = false
                    AppReviewPromptCoordinator.completePositive(context, settingsStore)
                }) { Text(copy.loveIt) }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReviewPrompt = false
                    AppReviewPromptCoordinator.completeNegative(settingsStore)
                    showReviewFeedbackPrompt = true
                }) { Text(copy.notReally) }
            },
        )
    }

    if (showReviewFeedbackPrompt) {
        val copy = ReviewPromptCopy.forLanguage(language)
        AlertDialog(
            onDismissRequest = { showReviewFeedbackPrompt = false },
            title = { Text(copy.feedbackTitle, style = rememberAppTextStyle(18f, FontWeight.SemiBold)) },
            text = { Text(copy.feedbackMessage, style = rememberAppTextStyle(15f)) },
            confirmButton = {
                TextButton(onClick = {
                    showReviewFeedbackPrompt = false
                    MasjidlySupportMail.open(context, MasjidlySupportMail.Category.FEEDBACK, state.selectedMosque?.name)
                }) { Text(copy.feedbackSend) }
            },
            dismissButton = {
                TextButton(onClick = { showReviewFeedbackPrompt = false }) { Text(copy.feedbackLater) }
            },
        )
    }
}

private data class ReviewPromptCopy(
    val enjoymentTitle: String,
    val enjoymentMessage: String,
    val loveIt: String,
    val notReally: String,
    val feedbackTitle: String,
    val feedbackMessage: String,
    val feedbackSend: String,
    val feedbackLater: String,
) {
    companion object {
        fun forLanguage(language: AppLanguage): ReviewPromptCopy = when (language) {
            AppLanguage.ARABIC -> ReviewPromptCopy("هل تستمتع بمسجدلي؟", "إذا كان مسجدلي يساعدك، يسعدنا تقييمك.", "أحبه", "ليس كثيراً", "كيف يمكننا التحسين؟", "أخبرنا بما يمكن تحسينه.", "إرسال ملاحظات", "لاحقاً")
            AppLanguage.URDU -> ReviewPromptCopy("کیا آپ مسجدلی سے لطف اندوز ہو رہے ہیں؟", "اگر مسجدلی مددگار ہے تو ہمیں آپ کی ریٹنگ خوش کرے گی۔", "پسند ہے", "زیادہ نہیں", "ہم کیسے بہتر بنا سکتے ہیں؟", "ہمیں بتائیں کیا بہتر ہو سکتا ہے۔", "فیڈبیک بھیجیں", "بعد میں")
            AppLanguage.INDONESIAN -> ReviewPromptCopy("Menikmati Masjidly?", "Jika Masjidly membantu, kami senang menerima rating Anda.", "Suka", "Belum", "Bagaimana kami bisa lebih baik?", "Beri tahu kami apa yang bisa ditingkatkan.", "Kirim masukan", "Nanti")
            AppLanguage.ENGLISH -> ReviewPromptCopy("Enjoying Masjidly?", "If Masjidly is helping, we’d really appreciate a rating.", "Love it", "Not really", "How can we improve?", "Tell us what could be better.", "Send feedback", "Later")
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeTopChrome(
    menuOpen: Boolean,
    onMenuOpenChange: (Boolean) -> Unit,
    theme: ResolvedTheme,
    textColor: Color,
    language: AppLanguage,
    displayedDate: Instant,
    locale: Locale,
    hijriCalendar: HijriCalendar,
    highlightTimetable: Boolean,
    highlightSettings: Boolean,
    onOpenTimetable: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenMap: () -> Unit,
    onOpenSettings: () -> Unit,
    onShare: (() -> Unit)?,
    onPreviousDay: () -> Unit,
    onNextDay: () -> Unit,
    onGoToToday: () -> Unit,
    onGoToDate: (Instant) -> Unit,
) {
    val gregorian = HomeDateFormatting.gregorianDateString(displayedDate, locale)
    val hijrah = HomeDateFormatting.hijriDateString(displayedDate, locale, hijriCalendar)
    val displayedDay = PrayerTimesEngine.getDateInSheffield(displayedDate)
    val today = PrayerTimesEngine.getDateInSheffield(Instant.now())
    val isToday = displayedDay == today
    var showDatePicker by remember { mutableStateOf(false) }
    // iOS `HomeViewportMetrics.topChromeInset` = max(safeTop, 56) + 12
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val topChromeInset = max(statusBarTop, 56.dp) + 12.dp
    val chromeInset = 20.dp

    if (showDatePicker) {
        HomeDatePickerDialog(
            initialDate = displayedDate,
            language = language,
            onDismiss = { showDatePicker = false },
            onConfirm = { picked ->
                onGoToDate(picked)
                showDatePicker = false
            },
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = topChromeInset),
    ) {
        // iOS chrome HStack(spacing: 8): calendar | dateDisplay | menu
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Box(modifier = Modifier.padding(start = chromeInset)) {
                OnboardingHighlight(
                    highlighted = highlightTimetable,
                    theme = theme,
                    shape = CircleShape,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .liquidGlass(CircleShape, Color.White.copy(alpha = 0.18f))
                            .hapticClickable(onClick = onOpenTimetable),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.CalendarMonth,
                            contentDescription = LocaleStrings.t("accessibility.timetable", language),
                            tint = textColor,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            // iOS `dateDisplay` HStack(spacing: 6)
            Row(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DateChevronButton(
                    onClick = onPreviousDay,
                    contentDescription = LocaleStrings.t("accessibility.previous_day", language),
                ) {
                    Icon(
                        Icons.Default.ChevronLeft,
                        contentDescription = null,
                        tint = textColor.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }

                val dateCapsuleShape = RoundedCornerShape(percent = 50)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .liquidGlass(dateCapsuleShape, Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(
                                start = 10.dp,
                                end = if (isToday) 10.dp else 40.dp,
                                top = 8.dp,
                                bottom = 8.dp,
                            )
                            .hapticClickable(onClick = { showDatePicker = true })
                            .semantics {
                                contentDescription = LocaleStrings.t("accessibility.pick_date", language)
                            },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        AutoSizingText(
                            text = gregorian,
                            color = textColor.copy(alpha = 0.88f),
                            style = rememberAppTextStyle(13f, FontWeight.SemiBold),
                            textAlign = TextAlign.Center,
                            letterSpacing = 1.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        AutoSizingText(
                            text = hijrah,
                            color = textColor.copy(alpha = 0.55f),
                            style = rememberAppTextStyle(10f, FontWeight.Medium),
                            textAlign = TextAlign.Center,
                            letterSpacing = 0.8.sp,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    if (!isToday) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .size(44.dp)
                                .hapticClickable(onClick = onGoToToday)
                                .semantics {
                                    contentDescription = LocaleStrings.t("home.return_to_today", language)
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .liquidGlass(CircleShape, Color.White.copy(alpha = 0.18f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.Refresh,
                                    contentDescription = null,
                                    tint = textColor.copy(alpha = 0.9f),
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }

                DateChevronButton(
                    onClick = onNextDay,
                    contentDescription = LocaleStrings.t("accessibility.next_day", language),
                ) {
                    Icon(
                        Icons.Default.ChevronRight,
                        contentDescription = null,
                        tint = textColor.copy(alpha = 0.72f),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            // iOS `homeMenuColumn`: Share, Compare and Settings split out of the menu button.
            Column(
                modifier = Modifier.padding(end = chromeInset),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                HomeChromeButton(
                    icon = Icons.Default.Menu,
                    contentDescription = LocaleStrings.t("accessibility.menu", language),
                    tint = textColor,
                    onClick = { onMenuOpenChange(!menuOpen) },
                )
                AnimatedVisibility(
                    visible = menuOpen,
                    enter = fadeIn() + expandVertically(spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)),
                    exit = fadeOut() + shrinkVertically(),
                ) {
                    Column(
                        modifier = Modifier.padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (onShare != null) {
                            HomeChromeButton(
                                icon = ShareBoldIcon,
                                contentDescription = LocaleStrings.t("accessibility.share", language),
                                tint = textColor,
                                onClick = {
                                    onMenuOpenChange(false)
                                    onShare()
                                },
                            )
                        }
                        HomeChromeButton(
                            icon = ClockBadgeCheckmarkIcon,
                            contentDescription = LocaleStrings.t("accessibility.compare", language),
                            tint = textColor,
                            onClick = {
                                onMenuOpenChange(false)
                                onOpenCompare()
                            },
                        )
                        HomeChromeButton(
                            icon = Icons.Default.Map,
                            contentDescription = LocaleStrings.t("accessibility.map", language),
                            tint = textColor,
                            onClick = {
                                onMenuOpenChange(false)
                                onOpenMap()
                            },
                        )
                        OnboardingHighlight(
                            highlighted = highlightSettings,
                            theme = theme,
                            shape = CircleShape,
                        ) {
                            HomeChromeButton(
                                icon = Icons.Default.Settings,
                                contentDescription = LocaleStrings.t("accessibility.settings", language),
                                tint = textColor,
                                onClick = {
                                    onMenuOpenChange(false)
                                    onOpenSettings()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A 44dp round button of the home top chrome. */
@Composable
private fun HomeChromeButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .liquidGlass(CircleShape, Color.White.copy(alpha = 0.18f))
            .hapticClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = contentDescription, tint = tint, modifier = Modifier.size(20.dp))
    }
}

@Composable
private fun DateChevronButton(
    onClick: () -> Unit,
    contentDescription: String,
    icon: @Composable () -> Unit,
) {
    // iOS `dateNavStepButton` — 44×44 circle at white 0.18
    Box(
        modifier = Modifier
            .size(44.dp)
            .liquidGlass(CircleShape, Color.White.copy(alpha = 0.18f))
            .semantics { this.contentDescription = contentDescription }
            .hapticClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon()
    }
}

/** Mirrors iOS `datePickerSheet` — graphical calendar with Cancel / Done. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeDatePickerDialog(
    initialDate: Instant,
    language: AppLanguage,
    onDismiss: () -> Unit,
    onConfirm: (Instant) -> Unit,
) {
    val sheffield = PrayerTimesEngine.getDateInSheffield(initialDate)
    val initialMillis = remember(sheffield.year, sheffield.month, sheffield.day) {
        LocalDate.of(sheffield.year, sheffield.month, sheffield.day)
            .atStartOfDay(ZoneOffset.UTC)
            .toInstant()
            .toEpochMilli()
    }
    val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)

    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                onClick = {
                    val millis = datePickerState.selectedDateMillis ?: return@TextButton
                    // Material DatePicker uses UTC midnight for the selected civil day.
                    val picked = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
                    onConfirm(
                        PrayerTimesEngine.sheffieldNoonUTC(
                            picked.year,
                            picked.monthValue,
                            picked.dayOfMonth,
                        ),
                    )
                },
            ) {
                Text(
                    LocaleStrings.t("settings.done", language),
                    style = rememberAppTextStyle(15f, FontWeight.SemiBold),
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    LocaleStrings.t("action.cancel", language),
                    style = rememberAppTextStyle(15f),
                )
            }
        },
    ) {
        DatePicker(
            state = datePickerState,
            title = {
                Text(
                    text = LocaleStrings.t("home.pick_date_title", language),
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
                    style = rememberAppTextStyle(16f, FontWeight.SemiBold),
                )
            },
        )
    }
}

/** Single-line text that shrinks down to [minScale] of the style size when it would overflow. */
@Composable
private fun AutoSizingText(
    text: String,
    color: Color,
    style: TextStyle,
    modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    maxLines: Int = 1,
    minScale: Float = 0.5f,
) {
    val baseSize = style.fontSize
    var fontSize by remember(text, baseSize) { mutableStateOf(baseSize) }
    var readyToDraw by remember(text, baseSize) { mutableStateOf(false) }

    Text(
        text = text,
        color = color,
        style = style.copy(fontSize = fontSize),
        modifier = modifier.drawWithContent {
            if (readyToDraw) drawContent()
        },
        textAlign = textAlign,
        letterSpacing = letterSpacing,
        maxLines = maxLines,
        softWrap = false,
        overflow = TextOverflow.Clip,
        onTextLayout = { result ->
            val minSize = baseSize.value * minScale
            if (result.hasVisualOverflow && fontSize.value > minSize + 0.01f) {
                fontSize = (fontSize.value * 0.9f).coerceAtLeast(minSize).sp
            } else {
                readyToDraw = true
            }
        },
    )
}

@Composable
private fun HomePrayerContent(
    mosque: com.mikhailspeaks.masjidly.domain.Mosque,
    prayerTimes: DailyPrayerTimes,
    iqamahTimes: DailyIqamahTimes?,
    displayedDate: Instant,
    monthData: com.mikhailspeaks.masjidly.domain.MonthPrayerData?,
    selectedPrayerIndex: Int,
    currentPrayerIndex: Int?,
    nextCountdown: com.mikhailspeaks.masjidly.domain.NextPrayerCountdownResult?,
    uses24HourTime: Boolean,
    asrPreference: com.mikhailspeaks.masjidly.domain.AsrIqamahPreference,
    locale: Locale,
    language: AppLanguage,
    theme: ResolvedTheme,
    textColor: Color,
    hideQibla: Boolean,
    showDuhaTime: Boolean,
    showIqamahTime: Boolean,
    locationPermissionGranted: Boolean,
    onSelectPrayer: (Int) -> Unit,
    highlightPrayerShortcuts: Boolean = false,
    highlightQibla: Boolean = false,
) {
    val context = LocalContext.current
    val showQiblaPointer = !hideQibla
    val qiblaRotation = rememberQiblaRotation(
        context,
        mosque = mosque,
        enabled = showQiblaPointer,
        locationPermissionGranted = locationPermissionGranted,
    )
    val mosqueSlug = mosque.slug

    val heroCountdownEnabled = mosqueSlug.isNotEmpty() && iqamahTimes != null
    var heroCountdownVisible by remember { mutableStateOf(false) }
    var heroCountdownLocked by remember { mutableStateOf(false) }
    val showHeroCountdown = heroCountdownVisible || heroCountdownLocked
    var now by remember { mutableStateOf(Instant.now()) }
    LaunchedEffect(heroCountdownEnabled) {
        if (!heroCountdownEnabled) return@LaunchedEffect
        while (true) {
            now = Instant.now()
            delay(1000)
        }
    }
    val heroPresentation = if (heroCountdownEnabled) {
        PrayerTimesEngine.heroCountdownPresentation(
            prayerTimes = prayerTimes,
            iqamahTimes = iqamahTimes!!,
            mosqueSlug = mosqueSlug,
            now = now,
            asrIqamahPreference = asrPreference,
        )
    } else {
        null
    }

    val isFriday = isFridayInSheffield(displayedDate)
    val jummahSlots = PrayerTimesEngine.splitJummahIqamahTimes(iqamahTimes?.jummah)
    val prayerEntries = buildPrayerEntries(prayerTimes, isFriday, jummahSlots, iqamahTimes?.jummah, language)

    val index = selectedPrayerIndex.coerceIn(0, prayerEntries.lastIndex)

    // Mirror iOS `MinimalistPrayerPage`: 140 top → orb → 60 → time → flex → name+picker → 160 bottom.
    // Do NOT add statusBarsPadding here — iOS's 140pt is from the screen top.
    Column(
        modifier = Modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(modifier = Modifier.height(140.dp))

        // Qibla orb always visible; pointer hidden when user deferred location (matches iOS).
        val countdownLabel = heroPresentation?.let { heroCountdownLabel(it.labelKind, language) }.orEmpty()
        val countdownSecs = heroPresentation?.let { PrayerTimesEngine.heroRemainingSeconds(it, now) } ?: 0
        val countdownTime = PrayerTimesEngine.formatHeroCountdownClock(countdownSecs)
        val countdownProgress = heroPresentation?.let { PrayerTimesEngine.heroProgress01(it, now) } ?: 0.0

        OnboardingHighlight(
            highlighted = highlightQibla,
            theme = theme,
            shape = CircleShape,
        ) {
            QiblaPrayerIcon(
                theme = theme,
                textColor = textColor,
                rotationDegrees = if (showQiblaPointer) qiblaRotation else null,
                showCountdown = showHeroCountdown && heroPresentation != null,
                countdownLabel = countdownLabel,
                countdownTime = countdownTime,
                countdownProgress = countdownProgress,
                onTap = if (heroPresentation != null) {
                    {
                        when {
                            heroCountdownLocked -> {
                                heroCountdownLocked = false
                                heroCountdownVisible = false
                            }
                            heroCountdownVisible -> heroCountdownVisible = false
                            else -> heroCountdownVisible = true
                        }
                    }
                } else {
                    null
                },
                onLongPress = if (heroCountdownEnabled) {
                    {
                        heroCountdownLocked = true
                        heroCountdownVisible = true
                    }
                } else {
                    null
                },
            )
        }
        Spacer(modifier = Modifier.height(60.dp))

        AnimatedContent(
            targetState = index,
            transitionSpec = {
                fadeIn(animationSpec = tween(250)) togetherWith fadeOut(animationSpec = tween(250))
            },
            label = "heroPrayerTime",
        ) { animatedIndex ->
            val animatedEntry = prayerEntries[animatedIndex]
            val heroParts = PrayerTimesEngine.formatPrayerTimeHeroParts(
                animatedEntry.adhan,
                uses24HourTime,
                locale,
            )
            val iqamahSubtitle = iqamahSubtitleLine(
                canonical = animatedEntry.canonical,
                adhanRaw = animatedEntry.adhan,
                daily = prayerTimes,
                iq = iqamahTimes,
                mosqueSlug = mosqueSlug,
                displayedDate = displayedDate,
                uses24Hour = uses24HourTime,
                asrPreference = asrPreference,
                locale = locale,
                jummahSlots = jummahSlots,
                language = language,
                showDuhaTime = showDuhaTime,
                showIqamahTime = showIqamahTime,
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MeridiemText(
                    text = heroParts.meridiem?.let { "${heroParts.clock}$it" } ?: heroParts.clock,
                    sizeSp = 88f,
                    color = textColor,
                    weight = FontWeight.Light,
                    meridiemScale = 0.34f,
                    letterSpacing = (-1.76f).sp,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )

                iqamahSubtitle?.let {
                    MeridiemText(
                        text = it,
                        sizeSp = 26f,
                        color = textColor.copy(alpha = 0.78f),
                        meridiemScale = 0.62f,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.weight(1f))

        Column(
            modifier = Modifier.padding(bottom = 160.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(24.dp),
        ) {
            AnimatedContent(
                targetState = index,
                transitionSpec = {
                    fadeIn(animationSpec = tween(250)) togetherWith fadeOut(animationSpec = tween(250))
                },
                label = "heroPrayerName",
            ) { animatedIndex ->
                Text(
                    text = prayerEntries[animatedIndex].displayName,
                    style = rememberAppTextStyle(36f),
                    color = textColor,
                    letterSpacing = (-0.36f).sp,
                )
            }

            PrayerLetterPicker(
                prayerEntries = prayerEntries,
                selectedIndex = index,
                currentPrayerIndex = currentPrayerIndex,
                textColor = textColor,
                theme = theme,
                highlightPrayerShortcuts = highlightPrayerShortcuts,
                onSelectPrayer = onSelectPrayer,
            )
        }
    }
}

@Composable
private fun PrayerLetterPicker(
    prayerEntries: List<PrayerEntry>,
    selectedIndex: Int,
    currentPrayerIndex: Int?,
    textColor: Color,
    theme: ResolvedTheme,
    highlightPrayerShortcuts: Boolean,
    onSelectPrayer: (Int) -> Unit,
) {
    val listState = rememberLazyListState()
    LaunchedEffect(selectedIndex) {
        listState.animateScrollToItem(selectedIndex)
        val info = listState.layoutInfo
        val item = info.visibleItemsInfo.find { it.index == selectedIndex } ?: return@LaunchedEffect
        val viewportWidth = info.viewportEndOffset - info.viewportStartOffset
        val centerOffset = item.offset - (viewportWidth - item.size) / 2
        if (centerOffset != 0) {
            listState.animateScrollBy(centerOffset.toFloat(), animationSpec = tween(250))
        }
    }

    Box(modifier = Modifier.padding(horizontal = 20.dp)) {
        OnboardingHighlight(
            highlighted = highlightPrayerShortcuts,
            theme = theme,
            shape = RoundedCornerShape(percent = 50),
        ) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                itemsIndexed(prayerEntries) { i, item ->
                    val letter = run {
                        val name = item.displayName
                        val stripped = if (name.startsWith("ال")) name.drop(2) else name
                        stripped.first().toString().uppercase()
                    }
                    val isSelected = i == selectedIndex
                    val isCurrent = i == currentPrayerIndex
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .heightIn(min = 36.dp)
                            .widthIn(min = 28.dp)
                            .hapticClickable { onSelectPrayer(i) },
                    ) {
                        Text(
                            text = letter,
                            style = rememberAppTextStyle(
                                20f,
                                if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = if (isSelected) {
                                textColor
                            } else {
                                textColor.copy(alpha = 0.38f)
                            },
                            textAlign = TextAlign.Center,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .size(4.dp)
                                .background(
                                    color = if (isCurrent) textColor.copy(alpha = 0.9f) else Color.Transparent,
                                    shape = CircleShape,
                                ),
                        )
                    }
                }
            }
        }
    }
}

private data class PrayerEntry(
    val canonical: String,
    val displayName: String,
    val adhan: String,
    val iqamahDisplay: String?,
)

private data class QuickInfo(val midnight: String, val lastThird: String)

private fun buildPrayerEntries(
    daily: DailyPrayerTimes,
    isFriday: Boolean,
    jummahSlots: List<String>,
    rawJummah: String?,
    language: AppLanguage,
): List<PrayerEntry> {
    val dhuhrCanonical = if (isFriday) "Jummah" else "Dhuhr"
    val dhuhrAdhan = if (isFriday) jummahSlots.firstOrNull() ?: daily.dhuhr else daily.dhuhr
    return listOf(
        PrayerEntry("Fajr", PrayerLocalization.displayName("Fajr", language), daily.fajr, null),
        PrayerEntry("Sunrise", PrayerLocalization.displayName("Sunrise", language), daily.sunrise, null),
        PrayerEntry(dhuhrCanonical, PrayerLocalization.displayName(dhuhrCanonical, language), dhuhrAdhan, null),
        PrayerEntry("Asr", PrayerLocalization.displayName("Asr", language), daily.asr, null),
        PrayerEntry("Maghrib", PrayerLocalization.displayName("Maghrib", language), daily.maghrib, null),
        PrayerEntry("Isha", PrayerLocalization.displayName("Isha", language), daily.isha, null),
    )
}

private fun computeQuickInfo(
    daily: DailyPrayerTimes,
    monthData: com.mikhailspeaks.masjidly.domain.MonthPrayerData?,
    displayedDate: Instant,
    uses24Hour: Boolean,
    locale: Locale,
): QuickInfo? {
    val day = PrayerTimesEngine.getDateInSheffield(displayedDate).day
    val nextFajr = monthData?.prayerTimes
        ?.sortedBy { it.date }
        ?.firstOrNull { it.date > day }
        ?.fajr
    val periods = PrayerTimesEngine.computeMidnightAndLastThird(daily.maghrib, nextFajr)
    val midnight = periods.midnight ?: return null
    val lastThird = periods.lastThird ?: return null
    return QuickInfo(
        midnight = PrayerTimesEngine.formatPrayerClockForDisplay(midnight, uses24Hour, locale),
        lastThird = PrayerTimesEngine.formatPrayerClockForDisplay(lastThird, uses24Hour, locale),
    )
}

@Composable
private fun PrayerCarouselCard(
    label: String,
    adhan: String,
    iqamah: String?,
    selected: Boolean,
    theme: ResolvedTheme,
    onClick: () -> Unit,
) {
    val bg = if (selected) theme.textColor.copy(alpha = 0.22f) else theme.textColor.copy(alpha = 0.12f)
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .hapticClickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = label, style = MaterialTheme.typography.labelLarge, color = theme.textColor)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = adhan, style = MaterialTheme.typography.bodyMedium, color = theme.textColor, fontWeight = FontWeight.Medium)
        iqamah?.let {
            Text(
                text = "Iq $it",
                style = MaterialTheme.typography.labelSmall,
                color = theme.textColor.copy(alpha = 0.75f),
            )
        }
    }
}

@Composable
private fun MissingMonthState(
    theme: ResolvedTheme,
    textColor: Color,
    language: AppLanguage,
    displayedDate: Instant,
    locale: Locale,
    mosqueName: String,
    hasFallback: Boolean,
    onGoToAvailable: () -> Unit,
) {
    val context = LocalContext.current
    val monthTitle = DateTimeFormatter.ofPattern("LLLL yyyy", locale)
        .withZone(ZoneId.of("Europe/London"))
        .format(displayedDate)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp)
            .statusBarsPadding()
            .padding(top = 96.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = LocaleStrings.t("home.missing_times.title", language),
            style = MaterialTheme.typography.headlineSmall,
            color = textColor,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = monthTitle,
            style = MaterialTheme.typography.bodyLarge,
            color = textColor.copy(alpha = 0.72f),
            textAlign = TextAlign.Center,
        )
        if (hasFallback) {
            Spacer(modifier = Modifier.height(18.dp))
            HapticTextButton(
                onClick = onGoToAvailable,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(textColor.copy(alpha = 0.92f))
                    .padding(horizontal = 28.dp, vertical = 12.dp),
            ) {
                Text(
                    text = LocaleStrings.t("home.go_to_available_times", language),
                    color = if (theme.usesLightForeground) Color.Black else Color.White,
                )
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        HapticTextButton(
            onClick = {
                MasjidlySupportMail.openMissingPrayerTimesEmail(
                    context = context,
                    mosqueName = mosqueName,
                    monthDisplay = monthTitle,
                    language = language,
                )
            },
            modifier = Modifier
                .clip(CircleShape)
                .background(Color.Transparent),
        ) {
            Text(
                text = LocaleStrings.t("home.missing_times.email_button", language),
                color = textColor,
            )
        }
    }
}

@Composable
private fun HomeErrorState(
    theme: ResolvedTheme,
    textColor: Color,
    language: AppLanguage,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = LocaleStrings.t("home.load_error", language),
            color = textColor,
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(modifier = Modifier.height(16.dp))
        HapticTextButton(
            onClick = onRetry,
            modifier = Modifier
                .clip(CircleShape)
                .background(textColor.copy(alpha = 0.92f))
                .padding(horizontal = 28.dp, vertical = 12.dp),
        ) {
            Text(
                text = LocaleStrings.t("action.retry", language),
                color = if (theme.usesLightForeground) Color.Black else Color.White,
            )
        }
    }
}

private fun isFridayInSheffield(date: Instant): Boolean {
    val zdt = date.atZone(PrayerTimesEngine.sheffieldTimeZone)
    return zdt.dayOfWeek.value == 5 // Friday
}

private fun iqamahSubtitleLine(
    canonical: String,
    adhanRaw: String,
    daily: DailyPrayerTimes,
    iq: DailyIqamahTimes?,
    mosqueSlug: String,
    displayedDate: Instant,
    uses24Hour: Boolean,
    asrPreference: com.mikhailspeaks.masjidly.domain.AsrIqamahPreference,
    locale: Locale,
    jummahSlots: List<String>,
    language: AppLanguage,
    showDuhaTime: Boolean,
    showIqamahTime: Boolean,
): String? {
    if (canonical == "Sunrise") {
        if (!showDuhaTime) return null
        val window = PrayerTimesEngine.duhaWindow(daily.sunrise, daily.dhuhr) ?: return null
        val start = PrayerTimesEngine.formatPrayerClockForDisplay(window.start, uses24Hour, locale)
        val end = PrayerTimesEngine.formatPrayerClockForDisplay(window.end, uses24Hour, locale)
        return LocaleStrings.format("home.duha_format", language, start, end)
    }
    if (!showIqamahTime) return null
    if (canonical == "Jummah" && jummahSlots.size >= 2) {
        val second = PrayerTimesEngine.formatPrayerClockForDisplay(jummahSlots[1], uses24Hour, locale)
        return LocaleStrings.format("home.jummah_2_format", language, second)
    }
    val raw = when (canonical) {
        "Fajr" -> iq?.let { PrayerTimesEngine.getIqamahTime("fajr", daily.fajr, it) }
        "Dhuhr" -> if (isFridayInSheffield(displayedDate)) null else PrayerTimesEngine.getDisplayIqamah(
            "dhuhr", daily.dhuhr, iq ?: return null, mosqueSlug, displayedDate, daily.maghrib,
        )
        "Jummah" -> null
        "Asr" -> iq?.let { PrayerTimesEngine.selectAsrIqamahTime(it.asr, daily.asr, asrPreference) }
        "Maghrib" -> iq?.let { PrayerTimesEngine.getDisplayIqamah("maghrib", daily.maghrib, it, mosqueSlug, displayedDate, daily.maghrib) }
        "Isha" -> iq?.let { PrayerTimesEngine.resolveIshaIqamahForDisplay(mosqueSlug, displayedDate, daily.isha, it, daily.maghrib) }
        else -> null
    } ?: return null
    if (raw.isBlank()) return null
    val adhanFormatted = PrayerTimesEngine.formatPrayerClockForDisplay(adhanRaw, uses24Hour, locale)
    val iqFormatted = PrayerTimesEngine.formatPrayerClockForDisplay(raw, uses24Hour, locale)
    val displayTime = if (iqFormatted == adhanFormatted) adhanFormatted else iqFormatted
    return LocaleStrings.format("home.iqamah_format", language, displayTime)
}
