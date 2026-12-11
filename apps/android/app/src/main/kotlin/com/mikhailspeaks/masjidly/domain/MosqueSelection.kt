package com.mikhailspeaks.masjidly.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object MosqueSelection {
    fun visibleMosques(all: List<Mosque>): List<Mosque> =
        all.filter { !it.isHiddenResolved }
            .sortedBy { it.name.lowercase() }

    fun resolveSelectedMosque(
        mosques: List<Mosque>,
        selectedId: String?,
        selectedSlug: String?,
    ): Mosque? {
        val visible = visibleMosques(mosques)
        if (visible.isEmpty()) return null
        selectedId?.let { id ->
            visible.firstOrNull { it.id == id }?.let { return it }
        }
        selectedSlug?.let { slug ->
            visible.firstOrNull { it.slug == slug }?.let { return it }
        }
        return visible.firstOrNull { it.slug == MosqueDefaults.DEFAULT_MOSQUE_SLUG } ?: visible.first()
    }

    fun countryGroupingKey(mosque: Mosque): String =
        normalizedCountryGroupingKey(mosque.countryCode.orEmpty())

    /**
     * Canonical country grouping key: trimmed/uppercased, with blank and the
     * literal sentinel all mapping to lowercase `unknown` (the form
     * [countryGroupingKey] emits for mosques without a country code).
     */
    fun normalizedCountryGroupingKey(key: String): String {
        val trimmed = key.trim()
        return if (trimmed.isEmpty() || trimmed.uppercase() == "UNKNOWN") "unknown"
        else trimmed.uppercase()
    }

    /** Distinct countries for pickers (sorted by label). */
    fun countryOptions(mosques: List<Mosque>): List<Pair<String, String>> {
        val visible = visibleMosques(mosques)
        val grouped = visible.groupBy { countryGroupingKey(it) }
        return grouped.keys.sortedBy { key ->
            val label = grouped[key]?.first()?.countryName
                ?: grouped[key]?.first()?.countryCode
                ?: key
            label.lowercase()
        }.map { key ->
            val label = grouped[key]?.first()?.countryName
                ?: grouped[key]?.first()?.countryCode
                ?: key
            key to label
        }
    }

    /** Filter mosques to those belonging to the given country key. */
    fun mosquesInCountry(countryGroupingKey: String, mosques: List<Mosque>): List<Mosque> {
        val normalized = normalizedCountryGroupingKey(countryGroupingKey)
        return visibleMosques(mosques).filter { countryGroupingKey(it) == normalized }
    }

    /** Distinct cities for pickers (sorted by label), optionally filtered to a country. */
    fun cityOptions(mosques: List<Mosque>, countryKey: String? = null): List<Pair<String, String>> {
        val filtered = if (!countryKey.isNullOrEmpty()) {
            mosquesInCountry(countryGroupingKey = countryKey, mosques = mosques)
        } else {
            visibleMosques(mosques)
        }
        if (filtered.isEmpty()) return emptyList()
        val grouped = filtered.groupBy { it.cityGroupingKey }
        // Same-named cities in different countries (e.g. Nottingham GB/US) get a
        // country suffix so unfiltered pickers can tell the groups apart.
        fun baseLabel(key: String): String =
            grouped[key]?.first()?.cityName
                ?: grouped[key]?.first()?.cityDisplayName
                ?: key
        val counts = grouped.keys.groupingBy { baseLabel(it).lowercase() }.eachCount()
        fun displayLabel(key: String): String {
            val base = baseLabel(key)
            if ((counts[base.lowercase()] ?: 0) <= 1) return base
            val mosque = grouped[key]?.first() ?: return base
            val suffix = mosque.countryName?.trim()?.takeIf { it.isNotEmpty() }
                ?: mosque.countryCode?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                ?: return base
            return "$base ($suffix)"
        }
        // Pass 2: labels that still collide after the country-name suffix (e.g. two
        // groups sharing a country name) fall back to the country code, then to the
        // grouping key itself, so every option label stays distinct.
        val labels = grouped.keys.associateWith { displayLabel(it) }.toMutableMap()
        // Loop until no duplicates remain (bounded): a fallback label can itself
        // collide with another city's literal name, needing a further pass.
        for (pass in 0 until maxOf(2, grouped.size)) {
            val labelCounts = labels.values.groupingBy { it.lowercase() }.eachCount()
            var changed = false
            for (key in grouped.keys) {
                val label = labels.getValue(key)
                if ((labelCounts[label.lowercase()] ?: 0) <= 1) continue
                val code = grouped[key]?.first()?.countryCode?.trim()?.uppercase()
                val fallback = if (pass == 0 && !code.isNullOrEmpty() && !label.contains(code)) {
                    "$label · $code"
                } else {
                    "$label · $key"
                }
                if (fallback != label) {
                    labels[key] = fallback
                    changed = true
                }
            }
            if (!changed) break
        }
        return grouped.keys.sortedWith(
            compareBy<String> { labels.getValue(it).lowercase() }.thenBy { it },
        ).map { key -> key to labels.getValue(key) }
    }

    /** Filter mosques to those belonging to the given city grouping key. */
    fun mosquesInCity(cityGroupingKey: String, mosques: List<Mosque>): List<Mosque> {
        val visible = visibleMosques(mosques)
        // Exact group membership first: picker option IDs are current keys, and a
        // no-country group's key (`slug:<city>`) must return only its own mosques,
        // never the legacy match-all fallback across countries.
        val exact = visible.filter { it.cityGroupingKey == cityGroupingKey }
        if (exact.isNotEmpty()) return exact
        resolvedCityGroupingKey(cityGroupingKey, mosques = visible)?.let { resolved ->
            return visible.filter { it.cityGroupingKey == resolved }
        }
        // Unresolved legacy key in an unscoped list (same city slug in several
        // countries): preserve the pre-fix behaviour of matching every mosque
        // whose slug/name the legacy key named. Country-scoped callers resolve
        // the key to a single country via `resolvedCityGroupingKey`.
        return visible.filter { matchesLegacyCityKey(it, cityGroupingKey) }
    }

    /**
     * Resolves a stored city grouping key to a current [Mosque.cityGroupingKey].
     * Current keys match themselves. Legacy keys (`slug:<city>` / `name:<label>`,
     * written before keys gained a country scope) are matched against the slug or
     * name they named; when [countryKey] is given that scope disambiguates, otherwise
     * the match must be unique across [mosques].
     */
    fun resolvedCityGroupingKey(
        key: String,
        countryKey: String? = null,
        mosques: List<Mosque>,
    ): String? {
        val visible = visibleMosques(mosques)
        val explicitScope = !countryKey.isNullOrEmpty()
        val scoped = if (explicitScope) {
            val normalized = normalizedCountryGroupingKey(countryKey.orEmpty())
            visible.filter { countryGroupingKey(it) == normalized }
        } else {
            visible
        }
        // With an explicit country scope, an exact match inside that scope is a
        // current picker ID and wins. This matters in the `unknown` scope, which
        // contains both blank-code rows (`slug:<city>`) and literal-`unknown`-code
        // rows (`slug:UNKNOWN:<city>`): legacy candidate counting would see two
        // candidates for `slug:<city>` and wrongly drop a still-valid selection.
        if (explicitScope && scoped.any { it.cityGroupingKey == key }) return key
        // Unscoped, current-format keys match themselves. Legacy-form keys must NOT
        // take this shortcut: a legacy `slug:<city>` is textually identical to the
        // current key of a no-country mosque with that slug, so an exact match
        // could silently return the blank-country group instead of the user's group.
        if (!isLegacyCityKey(key) && scoped.any { it.cityGroupingKey == key }) return key
        if (!isLegacyCityKey(key)) return null
        return scoped.filter { legacyCityKey(it) == key }
            .map { it.cityGroupingKey }.distinct().singleOrNull()
    }

    /**
     * The legacy (pre-country-scope) grouping key a mosque would have produced:
     * `slug:<citySlug>` when it has a slug, else `name:<label>`. Derived from the
     * mosque's own fields so labels containing colons still match.
     */
    private fun legacyCityKey(mosque: Mosque): String {
        val slug = mosque.citySlug
        if (!slug.isNullOrEmpty()) return "slug:$slug"
        val label = mosque.cityName ?: mosque.cityDisplayName
        return "name:${label.lowercase()}"
    }

    private fun matchesLegacyCityKey(mosque: Mosque, key: String): Boolean =
        legacyCityKey(mosque) == key

    /**
     * Legacy keys carry no country segment: `slug:<citySlug>`, or `name:<label>`
     * where the label is not preceded by a country scope (`name:<CC>:<label>`).
     * City slugs never contain `:`, but name labels may, so for `name:` keys only
     * a leading country scope marks the current format: a two-letter uppercase
     * code, or the `UNKNOWN` sentinel emitted for `countryCode == "unknown"`.
     */
    private fun isLegacyCityKey(key: String): Boolean = when {
        key.startsWith("slug:") -> !key.removePrefix("slug:").contains(":")
        key.startsWith("name:") -> {
            val rest = key.removePrefix("name:")
            val scoped = rest.startsWith("UNKNOWN:") ||
                (rest.length >= 3 && rest[2] == ':' &&
                    rest[0].isLetter() && rest[0].isUpperCase() &&
                    rest[1].isLetter() && rest[1].isUpperCase())
            !scoped
        }
        else -> false
    }

    /** Mirrors iOS `effectiveCountryGroupingKey` in `SettingsView`. */
    fun effectiveCountryGroupingKey(
        mosques: List<Mosque>,
        storedKey: String?,
        selectedMosqueId: String?,
    ): String {
        if (!storedKey.isNullOrEmpty() && mosquesInCountry(storedKey, mosques).isNotEmpty()) {
            // Canonicalise (e.g. stored UNKNOWN -> unknown) so picker option
            // IDs, which use the canonical form, always match for display.
            return normalizedCountryGroupingKey(storedKey)
        }
        selectedMosqueId?.let { id ->
            visibleMosques(mosques).firstOrNull { it.id == id }?.let { mosque ->
                return countryGroupingKey(mosque)
            }
        }
        return countryOptions(mosques).firstOrNull()?.first.orEmpty()
    }

    /** Mirrors iOS `effectiveCityGroupingKey` in `SettingsView`. */
    fun effectiveCityGroupingKey(
        mosques: List<Mosque>,
        countryKey: String,
        storedKey: String?,
        selectedMosqueId: String?,
    ): String {
        val countryMosques = mosquesInCountry(countryKey, mosques)
        // Resolve legacy stored keys (no country scope) within the effective country.
        if (!storedKey.isNullOrEmpty()) {
            resolvedCityGroupingKey(storedKey, countryKey = countryKey, mosques = mosques)
                ?.let { return it }
        }
        selectedMosqueId?.let { id ->
            countryMosques.firstOrNull { it.id == id }?.let { mosque ->
                return mosque.cityGroupingKey
            }
        }
        return cityOptions(mosques, countryKey).firstOrNull()?.first.orEmpty()
    }

    /** Mosques in the selected country + city — mirrors iOS `mosquesInSelectedCity`. */
    fun mosquesInSelectedCity(
        mosques: List<Mosque>,
        countryKey: String,
        cityKey: String,
    ): List<Mosque> {
        val countryMosques = mosquesInCountry(countryKey, mosques)
        if (cityKey.isEmpty()) return countryMosques
        return mosquesInCity(cityKey, countryMosques)
    }

    fun effectiveSelectedMosqueId(
        mosquesInCity: List<Mosque>,
        selectedMosqueId: String?,
    ): String {
        selectedMosqueId?.let { id ->
            if (mosquesInCity.any { it.id == id }) return id
        }
        return mosquesInCity.firstOrNull()?.id.orEmpty()
    }

    fun closestMosque(
        mosques: List<Mosque>,
        userLat: Double,
        userLng: Double,
    ): Mosque? =
        visibleMosques(mosques).minByOrNull { mosque ->
            distanceInMeters(userLat, userLng, mosque.lat, mosque.lng)
        }

    fun distanceInMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val earthRadiusMeters = 6_371_000.0
        val toRadians = { degrees: Double -> Math.toRadians(degrees) }
        val deltaLat = toRadians(lat2 - lat1)
        val deltaLng = toRadians(lng2 - lng1)
        val a = sin(deltaLat / 2) * sin(deltaLat / 2) +
            cos(toRadians(lat1)) * cos(toRadians(lat2)) *
            sin(deltaLng / 2) * sin(deltaLng / 2)
        val c = 2 * atan2(sqrt(a), sqrt(1 - a))
        return earthRadiusMeters * c
    }
}
