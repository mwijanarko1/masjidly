package com.mikhailspeaks.masjidly.features.map

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.location.LocationManager
import android.icu.text.MeasureFormat
import android.icu.util.Measure
import android.icu.util.MeasureUnit
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DarkMode
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap as PlayMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.maps.android.clustering.Cluster
import com.google.maps.android.clustering.ClusterItem
import com.google.maps.android.clustering.ClusterManager
import com.google.maps.android.clustering.view.DefaultClusterRenderer
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.clustering.Clustering
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberMarkerState
import com.mikhailspeaks.masjidly.data.SettingsStore
import com.mikhailspeaks.masjidly.domain.LocaleStrings
import com.mikhailspeaks.masjidly.domain.Mosque
import com.mikhailspeaks.masjidly.domain.MosqueSelection
import com.mikhailspeaks.masjidly.features.home.HomeViewModel
import com.mikhailspeaks.masjidly.features.settings.SettingsClosestMosqueLocationProvider
import com.mikhailspeaks.masjidly.features.settings.availableDirectionsApps
import com.mikhailspeaks.masjidly.features.settings.openDirections
import com.mikhailspeaks.masjidly.features.settings.selectedPackage
import com.mikhailspeaks.masjidly.ui.glass.GlassLayer
import com.mikhailspeaks.masjidly.ui.glass.liquidGlass
import com.mikhailspeaks.masjidly.ui.haptic.hapticClickable
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.home.TimeTheme
import com.mikhailspeaks.masjidly.ui.theme.rememberAppTextStyle
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private val PinColor = Color(0xFF00838F)
private val ClosestPinColor = Color(0xFFEF6C00)
private const val HomeZoom = 13f

private class MosqueItem(val mosque: Mosque) : ClusterItem {
    private val position = LatLng(mosque.lat, mosque.lng)
    override fun getPosition(): LatLng = position
    override fun getTitle(): String = mosque.name
    override fun getSnippet(): String? = null
    override fun getZIndex(): Float? = null

    // Clustering re-renders only items that change, so equality follows the mosque.
    override fun equals(other: Any?): Boolean = other is MosqueItem && other.mosque == mosque
    override fun hashCode(): Int = mosque.hashCode()
}

/**
 * Draws pins and cluster bubbles without Compose content: maps-compose 6.4.1 can crash
 * while rendering a custom cluster composable.
 */
private class MosqueClusterRenderer(
    context: Context,
    map: PlayMap,
    manager: ClusterManager<MosqueItem>,
) : DefaultClusterRenderer<MosqueItem>(context, map, manager) {
    init {
        // Two pins close enough to overlap become a numbered bubble, as on iOS.
        minClusterSize = 2
    }

    private val pin by lazy {
        BitmapDescriptorFactory.fromBitmap(mosquePinBitmap(context.resources.displayMetrics.density))
    }

    override fun onBeforeClusterItemRendered(item: MosqueItem, markerOptions: MarkerOptions) {
        markerOptions.title(item.title).icon(pin).anchor(0.5f, 0.5f)
    }

    override fun getColor(clusterSize: Int): Int = PinColor.toArgb()

    // Exact counts, like iOS, instead of the library's "10+" buckets.
    override fun getBucket(cluster: Cluster<MosqueItem>): Int = cluster.size
    override fun getClusterText(bucket: Int): String = bucket.toString()
}

/** A teal disc with a white ring and crescent. */
private fun mosquePinBitmap(density: Float): Bitmap {
    val size = (34 * density).roundToInt()
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val center = size / 2f
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = PinColor.toArgb() }
    canvas.drawCircle(center, center, center - density, paint)

    paint.color = Color.White.toArgb()
    val radius = size * 0.24f
    val crescent = Path().apply { addCircle(center, center, radius, Path.Direction.CW) }
    val bite = Path().apply {
        addCircle(center + radius * 0.6f, center - radius * 0.45f, radius * 0.85f, Path.Direction.CW)
    }
    crescent.op(bite, Path.Op.DIFFERENCE)
    canvas.drawPath(crescent, paint)

    paint.style = Paint.Style.STROKE
    paint.strokeWidth = 2 * density
    canvas.drawCircle(center, center, center - density, paint)
    return bitmap
}

/** Mirrors iOS `MosqueMapView`: every visible mosque, with the closest one picked out. */
@OptIn(MapsComposeExperimentalApi::class)
@Composable
fun MosqueMapScreen(
    homeViewModel: HomeViewModel,
    settingsStore: SettingsStore,
    onBack: () -> Unit,
    onOpenMosque: (Mosque) -> Unit,
) {
    val homeState by homeViewModel.uiState.collectAsState()
    val settingsRevision by settingsStore.revision.collectAsState()
    @Suppress("UNUSED_VARIABLE")
    val settingsTick = settingsRevision
    val language = settingsStore.appLanguage
    val locale = settingsStore.resolvedLocale()
    val dynamicTheme = TimeTheme.homeHeroTheme(homeState.displayedPrayerTimes, homeState.selectedPrayerIndex)
    val theme = settingsStore.resolvedTheme(dynamicTheme)

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mosques = remember(homeState.mosques) { MosqueSelection.visibleMosques(homeState.mosques) }

    val provider = remember { SettingsClosestMosqueLocationProvider(context) }
    var hasPermission by remember { mutableStateOf(provider.hasLocationPermission()) }
    var locationEnabled by remember { mutableStateOf(context.isLocationEnabled()) }
    var userLocation by remember { mutableStateOf<LatLng?>(null) }
    var resumeCount by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, provider) {
        provider.onLocationUpdated = { location ->
            userLocation = location?.let { LatLng(it.latitude, it.longitude) }
        }
        // Permission and the location switch can change in system Settings while the map is open.
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasPermission = provider.hasLocationPermission()
                locationEnabled = context.isLocationEnabled()
                resumeCount++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        // Quick Settings can switch location without pausing the screen.
        val locationSwitch = object : BroadcastReceiver() {
            override fun onReceive(receiverContext: Context, intent: Intent) {
                locationEnabled = context.isLocationEnabled()
            }
        }
        ContextCompat.registerReceiver(
            context,
            locationSwitch,
            IntentFilter(LocationManager.MODE_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        onDispose {
            context.unregisterReceiver(locationSwitch)
            lifecycleOwner.lifecycle.removeObserver(observer)
            provider.clear()
            provider.onLocationUpdated = null
        }
    }
    LaunchedEffect(hasPermission, locationEnabled, resumeCount) {
        if (hasPermission && locationEnabled) {
            // Android 8 to 10 can return a fix here without calling onLocationUpdated.
            provider.fetchLocation()?.let { userLocation = LatLng(it.latitude, it.longitude) }
        } else {
            provider.clear()
        }
    }

    // The theme sets status bar icons from the system appearance; this sky follows the prayer time.
    val view = LocalView.current
    val darkStatusIcons = theme.textColor.luminance() < 0.5f
    DisposableEffect(view, darkStatusIcons) {
        val window = context.findActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars
        controller?.isAppearanceLightStatusBars = darkStatusIcons
        onDispose { if (previous != null) controller.isAppearanceLightStatusBars = previous }
    }

    var rationaleBeforeRequest by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        hasPermission = provider.hasLocationPermission()
        // No rationale before or after means Android refused without asking: only Settings can change it.
        if (!hasPermission && !rationaleBeforeRequest && !context.shouldShowLocationRationale()) {
            context.startActivity(
                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                    data = Uri.fromParts("package", context.packageName, null)
                },
            )
        }
    }

    val closest = userLocation?.let { MosqueSelection.closestMosque(mosques, it.latitude, it.longitude) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    // The tapped mosque, or the closest one when nothing is tapped.
    val cardMosque = mosques.firstOrNull { it.id == selectedId } ?: closest

    val homeMosque = homeState.selectedMosque ?: mosques.firstOrNull()
    val cameraPositionState = rememberCameraPositionState {
        homeMosque?.let { position = CameraPosition.fromLatLngZoom(LatLng(it.lat, it.lng), HomeZoom) }
    }
    // Move only when what the camera is on changes, so panning away is not undone by location updates.
    var focus by rememberSaveable { mutableStateOf<String?>(null) }
    val locationAvailable = hasPermission && locationEnabled
    val homeFocus = homeMosque?.let { "home ${it.lat} ${it.lng}" }
    LaunchedEffect(userLocation != null, closest?.id, locationAvailable, homeFocus) {
        val user = userLocation
        val nearest = closest
        if (user != null && nearest != null) {
            if (focus != "user") {
                focus = "user"
                cameraPositionState.position = cameraShowing(user, LatLng(nearest.lat, nearest.lng))
            }
        } else if (homeMosque != null && focus != homeFocus && (focus != "user" || !locationAvailable)) {
            // Also covers a late or changed directory, and location switched off while open.
            focus = homeFocus
            cameraPositionState.position = CameraPosition.fromLatLngZoom(LatLng(homeMosque.lat, homeMosque.lng), HomeZoom)
        }
    }

    val items = remember(mosques, closest?.id) {
        mosques.filter { it.id != closest?.id }.map(::MosqueItem)
    }

    var clusterManager by remember { mutableStateOf<ClusterManager<MosqueItem>?>(null) }

    GlassLayer(
        modifier = Modifier.fillMaxSize(),
        background = { Box(Modifier.fillMaxSize().background(Brush.linearGradient(theme.sky.baseColors))) },
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            MapHeader(
                title = LocaleStrings.t("map.title", language),
                closeLabel = LocaleStrings.t("compare.close", language),
                theme = theme,
                onBack = onBack,
            )

            GoogleMap(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                cameraPositionState = cameraPositionState,
                properties = MapProperties(isMyLocationEnabled = hasPermission),
                uiSettings = MapUiSettings(mapToolbarEnabled = false, zoomControlsEnabled = false),
                // Light or dark follows the app's appearance, not the system's.
                mapColorScheme = if (theme.textColor.luminance() > 0.5f) ComposeMapColorScheme.DARK else ComposeMapColorScheme.LIGHT,
                onMapClick = { selectedId = null },
            ) {
                MapEffect(context) { map ->
                    clusterManager = ClusterManager<MosqueItem>(context, map).apply {
                        renderer = MosqueClusterRenderer(context, map, this)
                        setOnClusterClickListener { cluster ->
                            val members = cluster.items.map { it.mosque }.sortedBy { it.id }
                            val first = members.first()
                            if (members.all { abs(it.lat - first.lat) < 1e-4 && abs(it.lng - first.lng) < 1e-4 }) {
                                // Mosques at one address never separate by zooming: each tap picks the next.
                                val next = members.indexOfFirst { it.id == selectedId } + 1
                                selectedId = members[next % members.size].id
                            } else {
                                scope.launch {
                                    cameraPositionState.animate(
                                        CameraUpdateFactory.newLatLngZoom(
                                            cluster.position,
                                            cameraPositionState.position.zoom + 2f,
                                        ),
                                    )
                                }
                            }
                            true
                        }
                        setOnClusterItemClickListener {
                            selectedId = it.mosque.id
                            true
                        }
                    }
                }
                clusterManager?.let { Clustering(items = items, clusterManager = it) }
                // Drawn outside the clusters so the closest mosque never hides inside one.
                closest?.let { mosque ->
                    key(mosque.id, mosque.lat, mosque.lng) {
                        MarkerComposable(
                            state = rememberMarkerState(position = LatLng(mosque.lat, mosque.lng)),
                            title = mosque.name,
                            anchor = Offset(0.5f, 0.5f),
                            zIndex = 1f,
                            onClick = {
                                selectedId = mosque.id
                                true
                            },
                        ) {
                            Pin(Icons.Default.Star, ClosestPinColor, 44.dp)
                        }
                    }
                }
            }

            // Below the map, not over it: the Google logo stays visible.
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (!hasPermission || !locationEnabled) {
                    Panel(theme) {
                        Text(
                            text = LocaleStrings.t("map.enable_location.message", language),
                            style = rememberAppTextStyle(14f),
                            color = theme.textColor,
                        )
                        Row {
                            ActionButton(LocaleStrings.t("map.enable_location", language), Icons.Default.MyLocation, theme) {
                                if (hasPermission) {
                                    // Allowed for the app, but location is off for the whole device.
                                    context.startActivity(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))
                                } else {
                                    rationaleBeforeRequest = context.shouldShowLocationRationale()
                                    permissionLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }
                cardMosque?.let { mosque ->
                    Panel(theme) {
                        if (mosque.id == closest?.id) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Star, contentDescription = null, tint = theme.textColor, modifier = Modifier.size(14.dp))
                                Text(
                                    text = LocaleStrings.t("map.closest", language),
                                    style = rememberAppTextStyle(12f, FontWeight.Bold),
                                    color = theme.textColor,
                                )
                            }
                        }
                        Text(mosque.name.isolated(), style = rememberAppTextStyle(18f, FontWeight.Medium), color = theme.textColor)
                        Text(
                            text = mosque.address.isolated(),
                            style = rememberAppTextStyle(13f),
                            color = theme.textColor.copy(alpha = 0.75f),
                            maxLines = 2,
                        )
                        userLocation?.let { user ->
                            val meters = MosqueSelection.distanceInMeters(user.latitude, user.longitude, mosque.lat, mosque.lng)
                            Text(
                                text = formatDistance(meters, locale, context.deviceCountry()),
                                style = rememberAppTextStyle(13f, FontWeight.Medium),
                                color = theme.textColor,
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ActionButton(LocaleStrings.t("map.view_times", language), Icons.Default.Schedule, theme) {
                                onOpenMosque(mosque)
                            }
                            ActionButton(
                                LocaleStrings.t("settings.closest_mosque.directions", language),
                                Icons.Default.Directions,
                                theme,
                            ) {
                                val app = availableDirectionsApps(context).selectedPackage(settingsStore.directionsAppPackage)
                                openDirections(context, mosque, app)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Keeps English names and addresses in order inside right-to-left layouts. */
private fun String.isolated(): String = "\u2068$this\u2069"

/** Centres between the user and the closest mosque, zoomed so both are on screen. */
private fun cameraShowing(user: LatLng, mosque: LatLng): CameraPosition {
    val meters = MosqueSelection.distanceInMeters(user.latitude, user.longitude, mosque.latitude, mosque.longitude)
    // Web Mercator: metres per dp at zoom z is 156543 * cos(latitude) / 2^z. About 250dp fit the pair.
    val zoom = log2(156_543 * cos(Math.toRadians(user.latitude)) * 250 / max(meters, 500.0))
    return CameraPosition.fromLatLngZoom(
        LatLng((user.latitude + mosque.latitude) / 2, (user.longitude + mosque.longitude) / 2),
        zoom.toFloat().coerceIn(2f, 15f),
    )
}

/** Straight-line distance, in the units of the device's region. */
private fun formatDistance(meters: Double, locale: Locale, country: String): String {
    val imperial = country in setOf("GB", "US", "LR", "MM")
    val measure = if (imperial) {
        val miles = meters / 1609.344
        if (miles < 0.25) {
            Measure((meters / 0.9144 / 10).roundToInt() * 10, MeasureUnit.YARD)
        } else {
            Measure((miles * 10).roundToInt() / 10.0, MeasureUnit.MILE)
        }
    } else if (meters < 1000) {
        Measure((meters / 10).roundToInt() * 10, MeasureUnit.METER)
    } else {
        Measure((meters / 100).roundToInt() / 10.0, MeasureUnit.KILOMETER)
    }
    return MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT).format(measure)
}

private fun Context.deviceCountry(): String = resources.configuration.locales[0].country

private fun Context.isLocationEnabled(): Boolean =
    LocationManagerCompat.isLocationEnabled(getSystemService(Context.LOCATION_SERVICE) as LocationManager)

private fun Context.findActivity(): Activity? =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

private fun Context.shouldShowLocationRationale(): Boolean =
    findActivity()?.shouldShowRequestPermissionRationale(Manifest.permission.ACCESS_COARSE_LOCATION) == true

@Composable
private fun MapHeader(title: String, closeLabel: String, theme: ResolvedTheme, onBack: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = title, style = rememberAppTextStyle(20f, FontWeight.Medium), color = theme.textColor)
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(36.dp)
                .liquidGlass(CircleShape, theme.textColor.copy(alpha = 0.1f))
                .hapticClickable(onClick = onBack)
                .semantics { contentDescription = closeLabel },
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Default.Close, contentDescription = null, tint = theme.textColor, modifier = Modifier.size(16.dp))
        }
    }
}

@Composable
private fun Panel(theme: ResolvedTheme, content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Brush.verticalGradient(theme.sky.baseColors), shape)
            .border(1.dp, theme.textColor.copy(alpha = 0.2f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        content = content,
    )
}

@Composable
private fun RowScope.ActionButton(title: String, icon: ImageVector, theme: ResolvedTheme, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .liquidGlass(CircleShape, theme.textColor.copy(alpha = 0.12f))
            .hapticClickable(onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = theme.textColor, modifier = Modifier.size(18.dp))
        Text(title, style = rememberAppTextStyle(15f, FontWeight.Medium), color = theme.textColor)
    }
}

@Composable
private fun Pin(icon: ImageVector, color: Color, size: Dp) {
    Box(
        modifier = Modifier
            .size(size)
            .background(color, CircleShape)
            .border(2.dp, Color.White, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.55f))
    }
}
