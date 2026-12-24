package com.mikhailspeaks.masjidly.features.settings

import android.Manifest
import android.content.Context
import android.content.Intent
import android.location.Location
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import com.mikhailspeaks.masjidly.ui.haptic.hapticClickable
import com.mikhailspeaks.masjidly.ui.haptic.rememberHapticOnClick
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Map
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.ColumnScope
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.mikhailspeaks.masjidly.BuildConfig
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.domain.AdhanPrayerToggle
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.AsrIqamahPreference
import com.mikhailspeaks.masjidly.domain.HijriCalendar
import com.mikhailspeaks.masjidly.domain.IqamahPrayerToggle
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import com.mikhailspeaks.masjidly.domain.NotificationSettings
import com.mikhailspeaks.masjidly.domain.PrayerLocalization
import com.mikhailspeaks.masjidly.domain.adhanEnabled
import com.mikhailspeaks.masjidly.domain.iqamahEnabled
import com.mikhailspeaks.masjidly.domain.localizedLabel
import com.mikhailspeaks.masjidly.domain.setAdhanEnabled
import com.mikhailspeaks.masjidly.domain.setIqamahEnabled
import com.mikhailspeaks.masjidly.domain.syncMasterFlag
import com.mikhailspeaks.masjidly.features.onboarding.SearchableDropdownPanel
import com.mikhailspeaks.masjidly.features.home.HomeViewModel
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingFlowViewModel
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingHighlight
import com.mikhailspeaks.masjidly.features.onboarding.OnboardingStep
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationPermissions
import com.mikhailspeaks.masjidly.features.notifications.PrayerNotificationContent
import com.mikhailspeaks.masjidly.features.prayerfocus.PrayerFocusController
import com.mikhailspeaks.masjidly.features.prayerfocus.PrayerFocusPermissions
import com.mikhailspeaks.masjidly.features.prayerfocus.PrayerFocusPrayer
import com.mikhailspeaks.masjidly.features.prayerfocus.PrayerFocusSettings
import com.mikhailspeaks.masjidly.features.prayerfocus.PrayerFocusStart
import com.mikhailspeaks.masjidly.features.prayerfocus.PrayerFocusWindow
import com.mikhailspeaks.masjidly.features.prayerfocus.formatPrayerFocusClock
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.home.SkyGradientSet
import com.mikhailspeaks.masjidly.ui.home.ThemeMode
import com.mikhailspeaks.masjidly.ui.home.TimeTheme
import com.mikhailspeaks.masjidly.widget.updateAllMasjidlyWidgets
import com.mikhailspeaks.masjidly.ui.theme.rememberAppTextStyle
import kotlinx.coroutines.launch
import android.content.pm.PackageManager

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel,
    settingsStore: SettingsStore,
    onboardingViewModel: OnboardingFlowViewModel,
    onBack: () -> Unit,
    onTestWhatsNew: () -> Unit = {},
    onTestUpdatePrompt: () -> Unit = {},
    onTestClosestMosquePrompt: () -> Unit = {},
    onTestTimetableChanges: () -> Unit = {},
) {
    val homeState by homeViewModel.uiState.collectAsState()
    val onboardingState by onboardingViewModel.uiState.collectAsState()
    val settingsRevision by settingsStore.revision.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mosques = homeState.mosques

    @Suppress("UNUSED_VARIABLE")
    val _settingsTick = settingsRevision

    val dynamicTheme = TimeTheme.homeHeroTheme(homeState.displayedPrayerTimes, homeState.selectedPrayerIndex)
    val theme = settingsStore.resolvedTheme(dynamicTheme)
    val language = settingsStore.appLanguage
    val directionsApps = remember(context) { availableDirectionsApps(context) }
    val selectedDirectionsAppPackage = directionsApps
        .firstOrNull { it.packageName == settingsStore.directionsAppPackage }
        ?.packageName
        ?: directionsApps.firstOrNull()?.packageName
        .orEmpty()

    val countries = remember(mosques) { MosqueSelection.countryOptions(mosques) }
    val effectiveCountryKey = remember(
        mosques,
        settingsRevision,
        settingsStore.selectedCountryGroupingKey,
        settingsStore.selectedMosqueId,
    ) {
        MosqueSelection.effectiveCountryGroupingKey(
            mosques = mosques,
            storedKey = settingsStore.selectedCountryGroupingKey,
            selectedMosqueId = settingsStore.selectedMosqueId,
        )
    }

    val cities = remember(mosques, effectiveCountryKey) {
        MosqueSelection.cityOptions(mosques, effectiveCountryKey)
    }
    val effectiveCityKey = remember(
        mosques,
        effectiveCountryKey,
        settingsRevision,
        settingsStore.selectedCityGroupingKey,
        settingsStore.selectedMosqueId,
    ) {
        MosqueSelection.effectiveCityGroupingKey(
            mosques = mosques,
            countryKey = effectiveCountryKey,
            storedKey = settingsStore.selectedCityGroupingKey,
            selectedMosqueId = settingsStore.selectedMosqueId,
        )
    }

    val mosquesInCity = remember(mosques, effectiveCountryKey, effectiveCityKey) {
        MosqueSelection.mosquesInSelectedCity(mosques, effectiveCountryKey, effectiveCityKey)
    }
    val effectiveMosqueId = remember(mosquesInCity, settingsRevision, settingsStore.selectedMosqueId) {
        MosqueSelection.effectiveSelectedMosqueId(mosquesInCity, settingsStore.selectedMosqueId)
    }

    val locationProvider = remember { SettingsClosestMosqueLocationProvider(context) }
    var userLocation by remember { mutableStateOf<Location?>(null) }
    var hasLocationPermission by remember {
        mutableStateOf(locationProvider.hasLocationPermission())
    }
    var selectedAppIcon by remember { mutableStateOf(AppIconOption.current(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        hasLocationPermission = locationProvider.hasLocationPermission()
        if (hasLocationPermission && settingsStore.hideQiblaCompass) {
            settingsStore.hideQiblaCompass = false
        }
    }

    LaunchedEffect(hasLocationPermission) {
        if (hasLocationPermission && settingsStore.hideQiblaCompass) {
            settingsStore.hideQiblaCompass = false
        }
    }

    LaunchedEffect(settingsStore.hideQiblaCompass, hasLocationPermission, settingsRevision) {
        if (settingsStore.hideQiblaCompass) {
            userLocation = null
            locationProvider.clear()
            return@LaunchedEffect
        }

        if (!hasLocationPermission) {
            userLocation = null
            locationProvider.clear()
            return@LaunchedEffect
        }

        locationProvider.start()
        userLocation = locationProvider.fetchLocation()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, settingsStore.hideQiblaCompass) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasLocationPermission = locationProvider.hasLocationPermission()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val closestMosque = remember(mosques, userLocation, settingsStore.hideQiblaCompass, hasLocationPermission) {
        if (settingsStore.hideQiblaCompass || !hasLocationPermission) return@remember null
        val location = userLocation ?: return@remember null
        MosqueSelection.closestMosque(mosques, location.latitude, location.longitude)
    }

    val supportsMultipleAsrAdhan = settingsViewModel.supportsMultipleAsrAdhan
    val selectedMosqueName = remember(mosques, settingsStore.selectedMosqueId) {
        settingsStore.selectedMosqueId?.let { id -> mosques.firstOrNull { it.id == id }?.name }
    }

    LaunchedEffect(settingsStore.selectedMosqueId, settingsStore.selectedMosqueSlug) {
        settingsViewModel.refreshAsrAdhanSupport()
    }

    val shouldShowLocationRecovery = settingsStore.hideQiblaCompass || !hasLocationPermission

    Box(modifier = Modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Brush.verticalGradient(theme.sky.baseColors)),
        )
        theme.sky.glowColor?.let { glow ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.79f, size.height * -0.06f)
                val radius = size.width * 0.58f
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            glow.copy(alpha = 0.12f * theme.sky.glowBaseAlpha),
                            Color.Transparent,
                        ),
                        center = center,
                        radius = radius,
                    ),
                    radius = radius,
                    center = center,
                    blendMode = BlendMode.Screen,
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .verticalScroll(rememberScrollState()),
        ) {
            // Title header matching iOS: large title + X close
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = LocaleStrings.t("settings.navigation.title", language),
                    style = rememberAppTextStyle(34f, FontWeight.Bold),
                    color = theme.textColor,
                    modifier = Modifier.weight(1f),
                )
                OnboardingHighlight(
                    highlighted = false,
                    theme = theme,
                    shape = CircleShape,
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(theme.textColor.copy(alpha = 0.1f))
                            .hapticClickable(onClick = onBack),
                        contentAlignment = Alignment.Center,
                    ) {
                    Icon(
                        Icons.Default.Close,
                        contentDescription = LocaleStrings.t("accessibility.close", language),
                        tint = theme.textColor,
                        modifier = Modifier.size(18.dp),
                    )
                    }
                }
            }

            Column(
                modifier = Modifier
                    .padding(horizontal = 22.dp, vertical = 8.dp),
            ) {
                // Mosque section
                SettingsPlainSection(LocaleStrings.t("settings.section.mosque.title", language), theme) {
                    PickerRow(LocaleStrings.t("settings.country.picker", language), countries, effectiveCountryKey, language, theme) { key ->
                        settingsStore.selectedCountryGroupingKey = key
                        val inCountry = MosqueSelection.mosquesInCountry(key, mosques)
                        val cityKey = MosqueSelection.effectiveCityGroupingKey(
                            mosques = mosques,
                            countryKey = key,
                            storedKey = settingsStore.selectedCityGroupingKey,
                            selectedMosqueId = settingsStore.selectedMosqueId,
                        )
                        val inCity = MosqueSelection.mosquesInCity(cityKey, inCountry)
                        if (inCity.any { it.id == settingsStore.selectedMosqueId }) return@PickerRow
                        inCountry.firstOrNull()?.let { mosque ->
                            selectMosque(mosque, settingsStore, homeViewModel, settingsViewModel)
                        }
                    }
                    SettingsDivider(theme)
                    PickerRow(LocaleStrings.t("settings.city.picker", language), cities, effectiveCityKey, language, theme) { key ->
                        settingsStore.selectedCityGroupingKey = key
                        val inCountry = MosqueSelection.mosquesInCountry(effectiveCountryKey, mosques)
                        val inCity = MosqueSelection.mosquesInCity(key, inCountry)
                        if (inCity.any { it.id == settingsStore.selectedMosqueId }) return@PickerRow
                        inCity.firstOrNull()?.let { mosque ->
                            selectMosque(mosque, settingsStore, homeViewModel, settingsViewModel)
                        }
                    }
                    SettingsDivider(theme)
                    MosquePickerRow(LocaleStrings.t("settings.mosque.picker", language), mosquesInCity, effectiveMosqueId, language, theme) { mosque ->
                        selectMosque(mosque, settingsStore, homeViewModel, settingsViewModel)
                    }
                    val selectedMosque = mosquesInCity.firstOrNull { it.id == effectiveMosqueId }
                        ?: mosquesInCity.firstOrNull()
                    if (selectedMosque != null) {
                        SelectedMosqueQuickLinks(
                            mosque = selectedMosque,
                            language = language,
                            theme = theme,
                            onWebsite = { url ->
                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                            },
                            onDirections = { mosque ->
                                openDirections(context, mosque, selectedDirectionsAppPackage)
                            },
                        )
                    }
                    if (closestMosque != null) {
                        SettingsDivider(theme)
                        ClosestMosqueRow(
                            mosque = closestMosque!!,
                            language = language,
                            theme = theme,
                            onSelect = { mosque ->
                                selectMosque(mosque, settingsStore, homeViewModel, settingsViewModel)
                            },
                            onDirections = { mosque ->
                                openDirections(context, mosque, selectedDirectionsAppPackage)
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Display section
                SettingsPlainSection(LocaleStrings.t("settings.section.display.title", language), theme) {
                    SettingsToggleRow(LocaleStrings.t("settings.time.24h.title", language), settingsStore.uses24HourTime, theme) {
                        settingsStore.uses24HourTime = it
                    }
                    SettingsDivider(theme)
                    SettingsToggleRow(LocaleStrings.t("settings.iqamah_time.title", language), settingsStore.showIqamahTime, theme) {
                        settingsStore.showIqamahTime = it
                    }
                    SettingsDivider(theme)
                    SettingsToggleRow(LocaleStrings.t("settings.duha_time.title", language), settingsStore.showDuhaTime, theme) {
                        settingsStore.showDuhaTime = it
                    }
                    SettingsDivider(theme)
                    PickerRow(
                        label = LocaleStrings.t("settings.hijri_calendar", language),
                        options = listOf(
                            HijriCalendar.CIVIL.wireValue to LocaleStrings.t("settings.hijri_civil", language),
                            HijriCalendar.UMM_AL_QURA.wireValue to LocaleStrings.t("settings.hijri_umm_al_qura", language),
                        ),
                        selectedKey = settingsStore.hijriCalendar.wireValue,
                        language = language,
                        theme = theme,
                    ) { key ->
                        settingsStore.hijriCalendar = HijriCalendar.fromWire(key)
                    }
                    if (supportsMultipleAsrAdhan) {
                        SettingsDivider(theme)
                        PickerRow(
                            label = LocaleStrings.t("settings.asr_adhan_time", language),
                            options = listOf(
                                AsrIqamahPreference.FIRST.wireValue to LocaleStrings.t("settings.asr_first", language),
                                AsrIqamahPreference.SECOND.wireValue to LocaleStrings.t("settings.asr_second", language),
                            ),
                            selectedKey = settingsStore.asrIqamahPreference.wireValue,
                            language = language,
                            theme = theme,
                        ) { key ->
                            settingsStore.asrIqamahPreference = AsrIqamahPreference.fromWire(key)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Language section
                SettingsPlainSection(LocaleStrings.t("settings.section.language.title", language), theme) {
                    PickerRow(
                        label = LocaleStrings.t("settings.language.app", language),
                        options = AppLanguage.entries.map { it.wireValue to it.displayName },
                        selectedKey = settingsStore.appLanguage.wireValue,
                        language = language,
                        theme = theme,
                    ) { key ->
                        settingsStore.appLanguage = AppLanguage.fromWire(key)
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Theme section
                SettingsPlainSection(LocaleStrings.t("settings.section.theme.title", language), theme) {
                    PickerRow(
                        label = LocaleStrings.t("settings.theme.mode", language),
                        options = listOf(
                            ThemeMode.DYNAMIC.wireValue to LocaleStrings.t("settings.theme.mode.dynamic", language),
                            ThemeMode.FIXED.wireValue to LocaleStrings.t("settings.theme.mode.fixed", language),
                        ),
                        selectedKey = settingsStore.themeMode.wireValue,
                        language = language,
                        theme = theme,
                    ) { key ->
                        settingsStore.themeMode = ThemeMode.fromWire(key)
                    }
                    if (settingsStore.themeMode == ThemeMode.FIXED) {
                        SettingsDivider(theme)
                        PickerRow(
                            label = LocaleStrings.t("settings.theme.fixed_theme", language),
                            options = TimeTheme.selectablePrayerThemes.map {
                                it.wireValue to prayerThemeLabel(it, language)
                            },
                            selectedKey = settingsStore.fixedTheme.wireValue,
                            language = language,
                            theme = theme,
                        ) { key ->
                            settingsStore.fixedTheme = TimeTheme.fromWire(key)
                        }
                    }
                    SettingsDivider(theme)
                    SkyGradientSettingsSection(
                        language = language,
                        theme = theme,
                        settingsStore = settingsStore,
                        onGradientChanged = {
                            scope.launch { updateAllMasjidlyWidgets(context) }
                        },
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                SettingsPlainSection(LocaleStrings.t("settings.section.app_icon.title", language), theme) {
                    AppIconPickerRow(
                        selected = selectedAppIcon,
                        language = language,
                        theme = theme,
                        onSelect = { option ->
                            selectedAppIcon = option
                            AppIconOption.apply(context, option)
                        },
                    )
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Qibla section
                SettingsPlainSection(LocaleStrings.t("settings.section.qibla.title", language), theme) {
                    SettingsToggleRow(LocaleStrings.t("settings.qibla.enabled.title", language), !settingsStore.hideQiblaCompass, theme) { enabled ->
                        settingsStore.hideQiblaCompass = !enabled
                        if (enabled && !hasLocationPermission) {
                            permissionLauncher.launch(
                                arrayOf(
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ),
                            )
                        }
                    }
                }

                if (directionsApps.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(24.dp))
                    SettingsPlainSection(LocaleStrings.t("settings.closest_mosque.directions", language), theme) {
                        PickerRow(
                            label = LocaleStrings.t("settings.directions.app", language),
                            options = directionsApps.map { it.packageName to it.displayName },
                            selectedKey = selectedDirectionsAppPackage,
                            language = language,
                            theme = theme,
                        ) { packageName ->
                            settingsStore.directionsAppPackage = packageName
                        }
                    }
                }

                if (shouldShowLocationRecovery) {
                    Spacer(modifier = Modifier.height(24.dp))
                    SettingsPlainSection(LocaleStrings.t("settings.section.location.title", language), theme) {
                        Text(
                            text = LocaleStrings.t("settings.location.recovery.message", language),
                            style = rememberAppTextStyle(15f),
                            color = theme.textColor.copy(alpha = 0.8f),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LocationRecoveryButton(
                            label = if (hasLocationPermission) {
                                LocaleStrings.t("settings.location.open_settings", language)
                            } else {
                                LocaleStrings.t("settings.location.allow", language)
                            },
                            theme = theme,
                            onClick = {
                                val fineGranted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_FINE_LOCATION,
                                ) == PackageManager.PERMISSION_GRANTED
                                val coarseGranted = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.ACCESS_COARSE_LOCATION,
                                ) == PackageManager.PERMISSION_GRANTED
                                if (!fineGranted && !coarseGranted) {
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ),
                                    )
                                } else {
                                    context.startActivity(
                                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                            data = Uri.fromParts("package", context.packageName, null)
                                        },
                                    )
                                }
                            },
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // Notifications section
                SettingsPlainSection(LocaleStrings.t("settings.notifications.title", language), theme) {
                    NotificationSettingsSection(settingsStore, settingsViewModel, language, theme)
                }

                Spacer(modifier = Modifier.height(24.dp))

                SettingsPlainSection(LocaleStrings.t("settings.prayer_focus.title", language), theme) {
                    PrayerFocusSettingsSection(settingsStore, language, theme)
                }

                Spacer(modifier = Modifier.height(24.dp))

                SettingsSectionTitle(LocaleStrings.t("settings.section.contact.title", language), theme)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    InsetActionButton(LocaleStrings.t("settings.contact.feedback.title", language), theme) {
                        MasjidlySupportMail.open(context, MasjidlySupportMail.Category.FEEDBACK, selectedMosqueName)
                    }
                    InsetActionButton(LocaleStrings.t("settings.contact.prayer_times.title", language), theme) {
                        MasjidlySupportMail.open(context, MasjidlySupportMail.Category.PRAYER_TIMES, selectedMosqueName)
                    }
                    InsetActionButton(LocaleStrings.t("settings.contact.request_masjid.title", language), theme) {
                        MasjidlySupportMail.open(context, MasjidlySupportMail.Category.REQUEST_MASJID, selectedMosqueName)
                    }
                    InsetActionButton(LocaleStrings.t("settings.legal.privacy", language), theme) {
                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://masjidly.com/masjidly/privacy")))
                    }
                }

                if (BuildConfig.DEBUG) {
                    Spacer(modifier = Modifier.height(24.dp))
                    SettingsSectionTitle(LocaleStrings.t("settings.section.development.title", language), theme)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        InsetActionButton(LocaleStrings.t("settings.development.test_tutorial", language), theme) {
                            onboardingViewModel.restartTutorialFromDeveloperTools()
                            onBack()
                        }
                        DevNotificationButton(
                            LocaleStrings.format(
                                "settings.development.test_notification_format",
                                language,
                                LocaleStrings.t("settings.development.notification_type.adhan", language),
                            ),
                            LocaleStrings.t("settings.development.instant", language),
                            theme,
                        ) {
                            settingsViewModel.fireTestNotification(context, SettingsViewModel.TestNotificationType.ADHAN)
                        }
                        DevNotificationButton(
                            LocaleStrings.format(
                                "settings.development.test_notification_format",
                                language,
                                LocaleStrings.t("settings.development.notification_type.iqamah", language),
                            ),
                            LocaleStrings.t("settings.development.instant", language),
                            theme,
                        ) {
                            settingsViewModel.fireTestNotification(context, SettingsViewModel.TestNotificationType.IQAMAH)
                        }
                        DevNotificationButton(
                            LocaleStrings.format(
                                "settings.development.test_notification_format",
                                language,
                                LocaleStrings.t("settings.development.notification_type.reminder", language),
                            ),
                            LocaleStrings.t("settings.development.instant", language),
                            theme,
                        ) {
                            settingsViewModel.fireTestNotification(context, SettingsViewModel.TestNotificationType.REMINDER)
                        }
                        DevNotificationButton(
                            LocaleStrings.format(
                                "settings.development.test_notification_format",
                                language,
                                LocaleStrings.t("settings.development.notification_type.all", language),
                            ),
                            LocaleStrings.t("settings.development.three_instant", language),
                            theme,
                        ) {
                            settingsViewModel.fireTestNotification(context, SettingsViewModel.TestNotificationType.ALL)
                        }
                        InsetActionButton(LocaleStrings.t("settings.development.test_whats_new", language), theme) {
                            onTestWhatsNew()
                        }
                        InsetActionButton(LocaleStrings.t("settings.development.test_update_prompt", language), theme) {
                            onTestUpdatePrompt()
                        }
                        InsetActionButton("Test Timetable Changes", theme) {
                            onTestTimetableChanges()
                        }
                        DevNotificationButton(
                            "Test Iqamah Change Notification",
                            "In 5 seconds",
                            theme,
                        ) {
                            settingsViewModel.fireTestIqamahChangeNotification(context)
                        }
                        InsetActionButton(LocaleStrings.t("settings.development.test_closest_mosque_prompt", language), theme) {
                            onTestClosestMosquePrompt()
                        }
                        InsetActionButton(LocaleStrings.t("settings.development.test_review_prompt", language), theme) {
                            AppReviewPromptCoordinator.resetForTesting(settingsStore)
                            onBack()
                        }
                    }
                }

                Spacer(modifier = Modifier.height(32.dp))
            }
        }
    }
}

private data class ExactAlarmCopy(val message: String, val button: String) {
    companion object {
        fun forLanguage(language: AppLanguage): ExactAlarmCopy = when (language) {
            AppLanguage.ARABIC -> ExactAlarmCopy("يحتاج أندرويد إذن المنبّهات الدقيقة لتصل تنبيهات الصلاة في وقتها.", "السماح بالمنبّهات الدقيقة")
            AppLanguage.URDU -> ExactAlarmCopy("نماز کی اطلاعات وقت پر بھیجنے کے لیے Android کو exact alarms کی اجازت چاہیے۔", "Exact alarms کی اجازت دیں")
            AppLanguage.INDONESIAN -> ExactAlarmCopy("Android memerlukan izin alarm tepat agar notifikasi salat tiba tepat waktu.", "Izinkan alarm tepat")
            AppLanguage.ENGLISH -> ExactAlarmCopy("Android needs exact alarm access for prayer notifications to arrive on time.", "Allow exact alarms")
        }
    }
}

@Composable
private fun NotificationSettingsSection(
    settingsStore: SettingsStore,
    settingsViewModel: SettingsViewModel,
    language: AppLanguage,
    theme: ResolvedTheme,
) {
    val context = LocalContext.current
    var notifications by remember(settingsStore.revision.collectAsState().value) {
        mutableStateOf(settingsStore.notifications)
    }
    var adhanExpanded by remember { mutableStateOf(false) }
    var iqamahExpanded by remember { mutableStateOf(false) }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { _ ->
        if (!PrayerNotificationPermissions.canScheduleExactAlarms(context)) {
            PrayerNotificationPermissions.openExactAlarmSettings(context)
        }
        settingsViewModel.onNotificationsChanged()
    }

    fun requestNotificationPermissionsIfNeeded() {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                return
            }
        }
        if (!PrayerNotificationPermissions.canScheduleExactAlarms(context)) {
            PrayerNotificationPermissions.openExactAlarmSettings(context)
        }
    }

    fun persistMaster(enabled: Boolean) {
        notifications = notifications.copy(masterEnabled = enabled)
        settingsStore.notifications = notifications
        if (enabled) requestNotificationPermissionsIfNeeded()
        settingsViewModel.onNotificationsChanged()
    }

    fun persistWithMasterSync(updated: NotificationSettings) {
        updated.syncMasterFlag()
        notifications = updated
        settingsStore.notifications = updated
        if (updated.masterEnabled) requestNotificationPermissionsIfNeeded()
        settingsViewModel.onNotificationsChanged()
    }

    SettingsToggleRow(LocaleStrings.t("settings.notifications.master.title", language), notifications.masterEnabled, theme) { enabled ->
        persistMaster(enabled)
    }

    if (notifications.masterEnabled) {
        if (!PrayerNotificationPermissions.canScheduleExactAlarms(context)) {
            val copy = ExactAlarmCopy.forLanguage(language)
            SettingsDivider(theme)
            Text(
                text = copy.message,
                style = rememberAppTextStyle(15f),
                color = theme.textColor.copy(alpha = 0.8f),
            )
            Spacer(modifier = Modifier.height(8.dp))
            LocationRecoveryButton(copy.button, theme) {
                PrayerNotificationPermissions.openExactAlarmSettings(context)
            }
        }
        SettingsDivider(theme)
        NotificationGroupRow(
            title = LocaleStrings.t("onboarding.notifications.prayers_adhan", language),
            expanded = adhanExpanded,
            enabled = notifications.adhanEnabled,
            language = language,
            theme = theme,
            onExpand = { adhanExpanded = !adhanExpanded },
            onToggle = { enabled ->
                val n = notifications.copy(adhanEnabled = enabled)
                if (enabled) AdhanPrayerToggle.entries.forEach { n.setAdhanEnabled(it, true) }
                persistWithMasterSync(n)
            },
        ) {
            AdhanPrayerToggle.entries.forEachIndexed { index, prayer ->
                if (index > 0) SettingsDivider(theme)
                SettingsToggleRow(prayer.localizedLabel(language), notifications.adhanEnabled(prayer), theme) { on ->
                    val n = notifications.copy().also { it.setAdhanEnabled(prayer, on) }
                    persistWithMasterSync(n)
                }
            }
        }

        SettingsDivider(theme)
        NotificationGroupRow(
            title = LocaleStrings.t("onboarding.notifications.prayers_iqamah", language),
            expanded = iqamahExpanded,
            enabled = notifications.iqamahEnabled,
            language = language,
            theme = theme,
            onExpand = { iqamahExpanded = !iqamahExpanded },
            onToggle = { enabled ->
                val n = notifications.copy(iqamahEnabled = enabled)
                if (enabled) IqamahPrayerToggle.entries.forEach { n.setIqamahEnabled(it, true) }
                persistWithMasterSync(n)
            },
        ) {
            IqamahPrayerToggle.entries.forEachIndexed { index, prayer ->
                if (index > 0) SettingsDivider(theme)
                SettingsToggleRow(prayer.localizedLabel(language), notifications.iqamahEnabled(prayer), theme) { on ->
                    val n = notifications.copy().also { it.setIqamahEnabled(prayer, on) }
                    persistWithMasterSync(n)
                }
            }
        }

        SettingsDivider(theme)
        ReminderPickerRow(LocaleStrings.t("settings.reminder.before_adhan", language), notifications.preAdhanReminderMinutes, language, theme) { minutes ->
            persistWithMasterSync(notifications.copy(preAdhanReminderMinutes = minutes))
        }
        SettingsDivider(theme)
        ReminderPickerRow(LocaleStrings.t("settings.reminder.before_iqamah", language), notifications.preIqamahReminderMinutes, language, theme) { minutes ->
            persistWithMasterSync(notifications.copy(preIqamahReminderMinutes = minutes))
        }
    }
}

@Composable
private fun PrayerFocusSettingsSection(
    settingsStore: SettingsStore,
    language: AppLanguage,
    theme: ResolvedTheme,
) {
    val context = LocalContext.current
    val revision by settingsStore.revision.collectAsState()
    val settings = remember(revision) { settingsStore.prayerFocus }
    var pickerOpen by remember { mutableStateOf(false) }
    var prayersExpanded by remember { mutableStateOf(false) }
    // Grants change in system Settings and windows change with time; neither is observable here.
    var refreshTick by remember { mutableStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick += 1
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(settings.isEnabled) {
        while (settings.isEnabled) {
            kotlinx.coroutines.delay(30_000)
            refreshTick += 1
        }
    }

    val status = remember(revision, refreshTick) {
        PrayerFocusController.status(context, settings)
    }

    fun update(updated: PrayerFocusSettings) {
        settingsStore.prayerFocus = updated
        PrayerFocusController.reconcile(context)
        refreshTick += 1
    }

    SettingsToggleRow(LocaleStrings.t("settings.prayer_focus.enabled.title", language), settings.isEnabled, theme) { enabled ->
        update(settings.copy(isEnabled = enabled))
        if (enabled && settings.selectedPackages.isEmpty()) pickerOpen = true
    }

    if (settings.isEnabled) {
        PrayerFocusStatusRow(status, settingsStore, language, theme) {
            PrayerFocusController.stopCurrentWindow(context)
            refreshTick += 1
        }

        SettingsDivider(theme)
        SettingsReminderMenuPickerRow(
            label = LocaleStrings.t("settings.prayer_focus.choose_apps", language),
            displayValue = LocaleStrings.format(
                "settings.prayer_focus.count.apps",
                language,
                settings.selectedPackages.size,
            ),
            theme = theme,
            onClick = { pickerOpen = true },
        )

        SettingsDivider(theme)
        PickerRow(
            label = LocaleStrings.t("settings.prayer_focus.start.title", language),
            options = listOf(
                PrayerFocusStart.ADHAN.name to LocaleStrings.t("notification.channel.adhan", language),
                PrayerFocusStart.IQAMAH.name to LocaleStrings.t("notification.channel.iqamah", language),
            ),
            selectedKey = settings.start.name,
            language = language,
            theme = theme,
        ) { key ->
            update(settings.copy(start = PrayerFocusStart.valueOf(key)))
        }

        SettingsDivider(theme)
        PickerRow(
            label = LocaleStrings.t("settings.prayer_focus.duration.title", language),
            options = PrayerFocusSettings.durationOptions.map { minutes ->
                minutes.toString() to LocaleStrings.format("settings.reminder.minutes_format", language, minutes)
            },
            selectedKey = settings.durationMinutes.toString(),
            language = language,
            theme = theme,
        ) { key ->
            key.toIntOrNull()?.let { update(settings.copy(durationMinutes = it)) }
        }

        SettingsDivider(theme)
        CollapsibleSettingsSubsection(
            title = LocaleStrings.t("settings.prayer_focus.prayers.title", language),
            expanded = prayersExpanded,
            theme = theme,
            language = language,
            onToggle = { prayersExpanded = !prayersExpanded },
        ) {
            PrayerFocusPrayer.entries.forEachIndexed { index, prayer ->
                if (index > 0) SettingsDivider(theme)
                SettingsToggleRow(LocaleStrings.t(prayer.labelKey, language), prayer in settings.prayers, theme) { on ->
                    update(settings.copy(prayers = if (on) settings.prayers + prayer else settings.prayers - prayer))
                }
            }
        }
    }

    PrayerFocusAppPickerSheet(
        visible = pickerOpen,
        selectedPackages = settings.selectedPackages,
        theme = theme,
        language = language,
        onDismiss = { pickerOpen = false },
        onToggle = { packageName, selected ->
            val current = settingsStore.prayerFocus
            val packages = if (selected) current.selectedPackages + packageName else current.selectedPackages - packageName
            update(current.copy(selectedPackages = packages))
        },
    )
}

@Composable
private fun PrayerFocusStatusRow(
    status: PrayerFocusController.Status,
    settingsStore: SettingsStore,
    language: AppLanguage,
    theme: ResolvedTheme,
    onStop: () -> Unit,
) {
    val context = LocalContext.current
    fun clock(millis: Long) = formatPrayerFocusClock(millis, settingsStore.uses24HourTime, settingsStore.resolvedLocale())
    fun prayerName(window: PrayerFocusWindow) =
        PrayerNotificationContent.prayerDisplayName(window.prayer.wireValue, window.isFriday, language)

    when (status) {
        PrayerFocusController.Status.Off -> Unit
        PrayerFocusController.Status.NeedsUsageAccess -> {
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.needs_usage_access", language), theme)
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.howto.usage", language), theme)
            LocationRecoveryButton(LocaleStrings.t("settings.prayer_focus.allow_usage_access", language), theme) {
                PrayerFocusPermissions.openUsageAccessSettings(context)
            }
        }
        PrayerFocusController.Status.NeedsOverlay -> {
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.needs_overlay", language), theme)
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.howto.overlay", language), theme)
            LocationRecoveryButton(LocaleStrings.t("settings.prayer_focus.allow_overlay", language), theme) {
                PrayerFocusPermissions.openOverlaySettings(context)
            }
        }
        PrayerFocusController.Status.NeedsExactAlarm -> {
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.needs_exact_alarm", language), theme)
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.howto.exact_alarm", language), theme)
            LocationRecoveryButton(LocaleStrings.t("settings.prayer_focus.allow_exact_alarm", language), theme) {
                PrayerFocusPermissions.openExactAlarmSettings(context)
            }
        }
        PrayerFocusController.Status.NeedsSelection ->
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.needs_selection", language), theme)
        PrayerFocusController.Status.NoUpcomingTimes ->
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.no_times", language), theme)
        PrayerFocusController.Status.Failed ->
            PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.failed", language), theme)
        is PrayerFocusController.Status.Scheduled ->
            PrayerFocusCaption(
                LocaleStrings.format(
                    "settings.prayer_focus.status.next_format",
                    language,
                    prayerName(status.next),
                    clock(status.next.startEpochMillis),
                ),
                theme,
            )
        is PrayerFocusController.Status.Active -> {
            PrayerFocusCaption(
                LocaleStrings.format("settings.prayer_focus.status.active_format", language, clock(status.window.endEpochMillis)),
                theme,
            )
            InsetActionButton(LocaleStrings.t("settings.prayer_focus.stop", language), theme, onStop)
        }
    }

    val enforcing = status is PrayerFocusController.Status.Active || status is PrayerFocusController.Status.Scheduled
    if (enforcing && !PrayerFocusPermissions.hasNotificationPermission(context)) {
        Spacer(modifier = Modifier.height(8.dp))
        PrayerFocusCaption(LocaleStrings.t("settings.prayer_focus.status.notifications_off", language), theme)
        LocationRecoveryButton(LocaleStrings.t("settings.prayer_focus.open_notification_settings", language), theme) {
            PrayerFocusPermissions.openNotificationSettings(context)
        }
    }
}

@Composable
private fun PrayerFocusCaption(text: String, theme: ResolvedTheme) {
    Text(
        text = text,
        style = rememberAppTextStyle(15f),
        color = theme.textColor.copy(alpha = 0.8f),
        modifier = Modifier.padding(top = 4.dp, bottom = 8.dp),
    )
}

@Composable
private fun NotificationGroupRow(
    title: String,
    expanded: Boolean,
    enabled: Boolean,
    language: AppLanguage,
    theme: ResolvedTheme,
    onExpand: () -> Unit,
    onToggle: (Boolean) -> Unit,
    content: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .heightIn(min = 44.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .hapticClickable(onClick = onExpand),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Expand chevron matching iOS: right-pointing rotated when expanded
                Icon(
                    Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = if (expanded) {
                        LocaleStrings.t("accessibility.collapse", language)
                    } else {
                        LocaleStrings.t("accessibility.expand", language)
                    },
                    tint = theme.textColor,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(if (expanded) 90f else 0f),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    color = theme.textColor,
                    style = rememberAppTextStyle(17f),
                )
            }
            IosSettingsSwitch(checked = enabled, theme = theme, onCheckedChange = onToggle)
        }
        if (expanded) {
            Column(modifier = Modifier.padding(start = 26.dp)) {
                content()
            }
        }
    }
}

@Composable
private fun ReminderPickerRow(
    label: String,
    selected: Int?,
    language: AppLanguage,
    theme: ResolvedTheme,
    onSelect: (Int?) -> Unit,
) {
    var sheetOpen by remember { mutableStateOf(false) }
    val options = listOf(
        null to LocaleStrings.t("settings.reminder.none", language),
        5 to LocaleStrings.t("settings.reminder.5min", language),
        10 to LocaleStrings.t("settings.reminder.10min", language),
        15 to LocaleStrings.t("settings.reminder.15min", language),
        30 to LocaleStrings.t("settings.reminder.30min", language),
    )
    val selectedKey = selected?.toString() ?: "none"
    val displayValue = options.firstOrNull { (key, _) -> (key?.toString() ?: "none") == selectedKey }?.second ?: "—"
    val pickerOptions = remember(options) {
        options.map { (key, value) -> SettingsPickerOption(key?.toString() ?: "none", value) }
    }

    SettingsReminderMenuPickerRow(
        label = label,
        displayValue = displayValue,
        theme = theme,
        onClick = { sheetOpen = true },
    )
    SettingsPickerBottomSheet(
        visible = sheetOpen,
        title = label,
        options = pickerOptions,
        selectedKey = selectedKey,
        theme = theme,
        language = language,
        onDismiss = { sheetOpen = false },
        onSelect = { key ->
            onSelect(if (key == "none") null else key.toIntOrNull())
        },
    )
}

@Composable
private fun IosSettingsSwitch(
    checked: Boolean,
    theme: ResolvedTheme,
    onCheckedChange: (Boolean) -> Unit,
) {
    val thumbOffset by animateDpAsState(
        targetValue = if (checked) 20.dp else 0.dp,
        label = "settingsSwitchThumb",
    )
    Box(
        modifier = Modifier
            .width(51.dp)
            .height(31.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (checked) theme.textColor else theme.textColor.copy(alpha = 0.18f))
            .hapticClickable { onCheckedChange(!checked) }
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = thumbOffset)
                .size(27.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.96f))
                .border(0.5.dp, Color.Black.copy(alpha = if (checked && theme.usesLightForeground) 0.22f else 0.08f), CircleShape),
        )
    }
}

@Composable
private fun SettingsToggleRow(label: String, checked: Boolean, theme: ResolvedTheme, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            label,
            modifier = Modifier.weight(1f),
            color = theme.textColor,
            style = rememberAppTextStyle(17f),
        )
        IosSettingsSwitch(checked = checked, theme = theme, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun PickerRow(
    label: String,
    options: List<Pair<String, String>>,
    selectedKey: String,
    language: AppLanguage,
    theme: ResolvedTheme,
    onSelect: (String) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val selectedLabel = options.firstOrNull { it.first == selectedKey }?.second ?: "—"
    val pickerOptions = remember(options) {
        options.map { (key, value) -> SettingsPickerOption(key, value) }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsMenuPickerRow(
            label = label,
            displayValue = selectedLabel,
            sheetTitle = label,
            theme = theme,
            onClick = { open = !open },
        )
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
            exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(animationSpec = tween(180)),
        ) {
            SearchableDropdownPanel(
                options = pickerOptions,
                selectedKey = selectedKey,
                theme = theme,
                searchPlaceholder = "Search…",
                onSelect = {
                    onSelect(it)
                    open = false
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun MosquePickerRow(
    label: String,
    mosques: List<Mosque>,
    selectedId: String,
    language: AppLanguage,
    theme: ResolvedTheme,
    onSelect: (Mosque) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val displayName = mosques.firstOrNull { it.id == selectedId }?.name
        ?: mosques.firstOrNull()?.name
        ?: ""
    val pickerOptions = remember(mosques) {
        mosques.map { mosque -> SettingsPickerOption(mosque.id, mosque.name) }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        SettingsMenuPickerRow(
            label = label,
            displayValue = displayName,
            sheetTitle = label,
            theme = theme,
            multilineValue = true,
            onClick = { open = !open },
        )
        AnimatedVisibility(
            visible = open,
            enter = expandVertically(animationSpec = tween(220)) + fadeIn(animationSpec = tween(220)),
            exit = shrinkVertically(animationSpec = tween(220)) + fadeOut(animationSpec = tween(180)),
        ) {
            SearchableDropdownPanel(
                options = pickerOptions,
                selectedKey = selectedId,
                theme = theme,
                searchPlaceholder = "Search mosques…",
                onSelect = { id ->
                    mosques.firstOrNull { it.id == id }?.let(onSelect)
                    open = false
                },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
    }
}

@Composable
private fun SelectedMosqueQuickLinks(
    mosque: Mosque,
    language: AppLanguage,
    theme: ResolvedTheme,
    onWebsite: (String) -> Unit,
    onDirections: (Mosque) -> Unit,
) {
    val websiteUrl = mosqueWebsiteUrl(mosque.website)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (websiteUrl != null) {
            SelectedMosqueQuickLinkButton(
                label = LocaleStrings.t("settings.mosque.website", language),
                icon = Icons.Default.Language,
                theme = theme,
            ) { onWebsite(websiteUrl) }
        }
        SelectedMosqueQuickLinkButton(
            label = LocaleStrings.t("settings.closest_mosque.directions", language),
            icon = Icons.Default.Map,
            theme = theme,
        ) { onDirections(mosque) }
    }
}

@Composable
private fun SelectedMosqueQuickLinkButton(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    theme: ResolvedTheme,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .padding(horizontal = 10.dp, vertical = 10.dp)
            .hapticClickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = theme.textColor.copy(alpha = 0.55f),
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = label,
            style = rememberAppTextStyle(14f),
            color = theme.textColor.copy(alpha = 0.55f),
        )
    }
}

private fun mosqueWebsiteUrl(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return if (trimmed.contains("://")) trimmed else "https://$trimmed"
}

@Composable
private fun ClosestMosqueRow(
    mosque: Mosque,
    language: AppLanguage,
    theme: ResolvedTheme,
    onSelect: (Mosque) -> Unit,
    onDirections: (Mosque) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = LocaleStrings.format("settings.closest_mosque.format", language, mosque.name),
            style = rememberAppTextStyle(14f),
            color = theme.textColor.copy(alpha = 0.8f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(modifier = Modifier.height(10.dp))
        ClosestMosqueActionButton(
            label = LocaleStrings.t("settings.closest_mosque.select", language),
            theme = theme,
        ) { onSelect(mosque) }
        Spacer(modifier = Modifier.height(8.dp))
        ClosestMosqueActionButton(
            label = LocaleStrings.t("settings.closest_mosque.directions", language),
            theme = theme,
        ) { onDirections(mosque) }
    }
}

@Composable
private fun ClosestMosqueActionButton(
    label: String,
    theme: ResolvedTheme,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(theme.textColor.copy(alpha = 0.14f))
            .border(1.dp, theme.textColor.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(vertical = 12.dp)
            .hapticClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = theme.textColor,
            style = rememberAppTextStyle(15f, FontWeight.SemiBold),
        )
    }
}

private data class DirectionsAppOption(
    val packageName: String,
    val displayName: String,
)

private fun availableDirectionsApps(context: Context): List<DirectionsAppOption> {
    val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=0,0"))
    return context.packageManager
        .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
        .map { info ->
            DirectionsAppOption(
                packageName = info.activityInfo.packageName,
                displayName = info.loadLabel(context.packageManager).toString(),
            )
        }
        .distinctBy { it.packageName }
        .sortedBy { it.displayName.lowercase() }
}

private fun openDirections(context: Context, mosque: Mosque, packageName: String) {
    val geoUri = Uri.parse("geo:0,0?q=${mosque.lat},${mosque.lng}(${Uri.encode(mosque.name)})")
    val selectedApp = Intent(Intent.ACTION_VIEW, geoUri)
    if (packageName.isNotEmpty()) selectedApp.setPackage(packageName)
    if (runCatching { context.startActivity(selectedApp) }.isSuccess) return

    context.startActivity(
        Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${mosque.lat},${mosque.lng}"),
        ),
    )
}

@Composable
private fun SettingsPlainSection(
    title: String,
    theme: ResolvedTheme,
    content: @Composable ColumnScope.() -> Unit,
) {
    SettingsSectionTitle(title, theme)
    Column(content = content)
}

@Composable
private fun AppIconPickerRow(
    selected: AppIconOption,
    language: AppLanguage,
    theme: ResolvedTheme,
    onSelect: (AppIconOption) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        AppIconOption.entries.forEach { option ->
            val isSelected = selected == option
            val label = LocaleStrings.t(option.titleKey, language)
            Column(
                modifier = Modifier
                    .weight(1f)
                    .hapticClickable(onClick = { onSelect(option) }),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Image(
                    painter = painterResource(option.previewResId),
                    contentDescription = label,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(13.dp))
                        .border(
                            width = if (isSelected) 2.5.dp else 1.dp,
                            color = if (isSelected) {
                                theme.textColor
                            } else {
                                theme.textColor.copy(alpha = 0.18f)
                            },
                            shape = RoundedCornerShape(13.dp),
                        ),
                )
                Text(
                    text = label,
                    style = rememberAppTextStyle(
                        12f,
                        if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                    ),
                    color = theme.textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun InsetActionButton(label: String, theme: ResolvedTheme, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(theme.textColor.copy(alpha = 0.14f))
            .border(1.dp, theme.textColor.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .hapticClickable(onClick = onClick),
    ) {
        Text(
            text = label,
            color = theme.textColor,
            style = rememberAppTextStyle(17f, FontWeight.Medium),
        )
    }
}

@Composable
private fun DevNotificationButton(
    title: String,
    subtitle: String,
    theme: ResolvedTheme,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(theme.textColor.copy(alpha = 0.14f))
            .border(1.dp, theme.textColor.copy(alpha = 0.22f), RoundedCornerShape(14.dp))
            .padding(horizontal = 16.dp, vertical = 14.dp)
            .hapticClickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = title,
                color = theme.textColor,
                style = rememberAppTextStyle(17f, FontWeight.Medium),
                modifier = Modifier.weight(1f),
            )
            Text(
                text = subtitle,
                color = theme.textColor.copy(alpha = 0.55f),
                style = rememberAppTextStyle(13f),
                textAlign = TextAlign.End,
            )
        }
    }
}

@Composable
private fun LocationRecoveryButton(label: String, theme: ResolvedTheme, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(theme.textColor.copy(alpha = 0.25f))
            .padding(vertical = 14.dp)
            .hapticClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = Color.White,
            style = rememberAppTextStyle(16f, FontWeight.SemiBold),
        )
    }
}

private fun prayerThemeLabel(theme: TimeTheme, language: AppLanguage): String = when (theme) {
    TimeTheme.FAJR -> PrayerLocalization.displayName("Fajr", language)
    TimeTheme.SUNRISE -> PrayerLocalization.displayName("Sunrise", language)
    TimeTheme.DHUHR -> PrayerLocalization.displayName("Dhuhr", language)
    TimeTheme.ASR -> PrayerLocalization.displayName("Asr", language)
    TimeTheme.MAGHRIB -> PrayerLocalization.displayName("Maghrib", language)
    TimeTheme.ISHA -> PrayerLocalization.displayName("Isha", language)
    TimeTheme.TAHAJJUD -> PrayerLocalization.displayName("Tahajjud", language)
}

@Composable
private fun SkyGradientSettingsSection(
    language: AppLanguage,
    theme: ResolvedTheme,
    settingsStore: SettingsStore,
    onGradientChanged: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    CollapsibleSettingsSubsection(
        title = LocaleStrings.t("settings.theme.gradient.section_title", language),
        expanded = expanded,
        theme = theme,
        language = language,
        onToggle = { expanded = !expanded },
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            TimeTheme.configurableGradientThemes.forEach { prayerTheme ->
                SkyGradientPickerRow(
                    prayerTheme = prayerTheme,
                    language = language,
                    settingsStore = settingsStore,
                    sheetTheme = theme,
                    onGradientChanged = onGradientChanged,
                )
            }
        }
    }
}

@Composable
private fun SkyGradientPickerRow(
    prayerTheme: TimeTheme,
    language: AppLanguage,
    settingsStore: SettingsStore,
    sheetTheme: ResolvedTheme,
    onGradientChanged: () -> Unit,
) {
    val gradientSet = settingsStore.skyGradientSet(prayerTheme)
    val appearance = settingsStore.resolvedAppearanceFor(prayerTheme)
    val label = LocaleStrings.format(
        "settings.theme.gradient.prayer_format",
        language,
        prayerThemeLabel(prayerTheme, language),
    )
    val options = SkyGradientSet.entries.map { set ->
        set.wireValue to skyGradientSetLabel(set, language)
    }
    val selectedKey = gradientSet.wireValue
    val selectedLabel = options.firstOrNull { it.first == selectedKey }?.second ?: "—"
    val pickerOptions = remember(options) {
        options.map { (key, value) -> SettingsPickerOption(key, value) }
    }
    var sheetOpen by remember { mutableStateOf(false) }
    var topColorPickerOpen by remember { mutableStateOf(false) }
    var bottomColorPickerOpen by remember { mutableStateOf(false) }
    val customColors = settingsStore.customGradientColors(prayerTheme)

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Brush.verticalGradient(appearance.sky.baseColors))
                .border(0.5.dp, appearance.textColor.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
        ) {
            MenuPickerRowContent(
                label = label,
                displayValue = selectedLabel,
                textColor = appearance.textColor,
                onClick = { sheetOpen = true },
                metrics = MenuPickerMetrics.SettingsGradient,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .heightIn(min = 44.dp),
            )

            if (gradientSet == SkyGradientSet.CUSTOM) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    CustomGradientColorButton(
                        label = LocaleStrings.t("settings.theme.gradient.custom.top", language),
                        color = customColors.topColor,
                        textColor = appearance.textColor,
                        onClick = { topColorPickerOpen = true },
                        modifier = Modifier.weight(1f),
                    )
                    CustomGradientColorButton(
                        label = LocaleStrings.t("settings.theme.gradient.custom.bottom", language),
                        color = customColors.bottomColor,
                        textColor = appearance.textColor,
                        onClick = { bottomColorPickerOpen = true },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    SettingsPickerBottomSheet(
        visible = sheetOpen,
        title = label,
        options = pickerOptions,
        selectedKey = selectedKey,
        theme = sheetTheme,
        language = language,
        onDismiss = { sheetOpen = false },
        onSelect = { key ->
            SkyGradientSet.fromWire(key)?.let { set ->
                settingsStore.setSkyGradientSet(set, prayerTheme)
                onGradientChanged()
            }
        },
    )

    SkyGradientColorPickerSheet(
        visible = topColorPickerOpen,
        title = LocaleStrings.t("settings.theme.gradient.custom.top", language),
        initialColor = customColors.topColor,
        theme = sheetTheme,
        language = language,
        onDismiss = { topColorPickerOpen = false },
        onConfirm = { color ->
            settingsStore.setCustomGradientTopColor(color, prayerTheme)
            onGradientChanged()
        },
    )

    SkyGradientColorPickerSheet(
        visible = bottomColorPickerOpen,
        title = LocaleStrings.t("settings.theme.gradient.custom.bottom", language),
        initialColor = customColors.bottomColor,
        theme = sheetTheme,
        language = language,
        onDismiss = { bottomColorPickerOpen = false },
        onConfirm = { color ->
            settingsStore.setCustomGradientBottomColor(color, prayerTheme)
            onGradientChanged()
        },
    )
}

@Composable
private fun CollapsibleSettingsSubsection(
    title: String,
    expanded: Boolean,
    theme: ResolvedTheme,
    language: AppLanguage,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .heightIn(min = 44.dp)
                .hapticClickable(onClick = onToggle),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (expanded) {
                    LocaleStrings.t("accessibility.collapse", language)
                } else {
                    LocaleStrings.t("accessibility.expand", language)
                },
                tint = theme.textColor,
                modifier = Modifier
                    .size(18.dp)
                    .rotate(if (expanded) 90f else 0f),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                title,
                color = theme.textColor,
                style = rememberAppTextStyle(17f),
            )
        }
        if (expanded) {
            Column(modifier = Modifier.padding(start = 26.dp), content = content)
        }
    }
}

private fun skyGradientSetLabel(set: SkyGradientSet, language: AppLanguage): String = when (set) {
    SkyGradientSet.CLASSIC -> LocaleStrings.t("settings.theme.gradient.classic", language)
    SkyGradientSet.SET2 -> LocaleStrings.t("settings.theme.gradient.set2", language)
    SkyGradientSet.CUSTOM -> LocaleStrings.t("settings.theme.gradient.custom", language)
}

private fun showDevToast(context: android.content.Context, message: String) {
    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}

@Composable
private fun SettingsSectionTitle(title: String, theme: ResolvedTheme) {
    Text(
        text = title.uppercase(),
        style = rememberAppTextStyle(13f, FontWeight.SemiBold),
        color = theme.textColor.copy(alpha = 0.52f),
        letterSpacing = 0.4.sp,
        modifier = Modifier.padding(bottom = 4.dp),
    )
}

@Composable
private fun SettingsDivider(theme: ResolvedTheme) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(theme.textColor.copy(alpha = 0.18f))
    )
}

private fun selectMosque(
    mosque: Mosque,
    settingsStore: SettingsStore,
    homeViewModel: HomeViewModel,
    settingsViewModel: SettingsViewModel,
) {
    if (mosque.id !in settingsStore.openMosqueTabIds) {
        settingsStore.openMosqueTabIds = settingsStore.openMosqueTabIds + mosque.id
    }
    settingsStore.activateMosqueSelection(
        id = mosque.id,
        slug = mosque.slug,
        cityGroupingKey = mosque.cityGroupingKey,
        countryGroupingKey = MosqueSelection.countryGroupingKey(mosque),
    )
    homeViewModel.applySelectionFromSettings()
    settingsViewModel.refreshAsrAdhanSupport()
}
