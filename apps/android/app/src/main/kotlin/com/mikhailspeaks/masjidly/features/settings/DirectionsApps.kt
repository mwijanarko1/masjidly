package com.mikhailspeaks.masjidly.features.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.mikhailspeaks.masjidly.domain.Mosque

internal data class DirectionsAppOption(
    val packageName: String,
    val displayName: String,
)

internal fun availableDirectionsApps(context: Context): List<DirectionsAppOption> {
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

internal fun openDirections(context: Context, mosque: Mosque, packageName: String) {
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

/** The saved choice, or the first installed maps app. */
internal fun List<DirectionsAppOption>.selectedPackage(saved: String?): String =
    (firstOrNull { it.packageName == saved } ?: firstOrNull())?.packageName.orEmpty()
