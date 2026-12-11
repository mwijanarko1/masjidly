package com.mikhailspeaks.masjidly.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MosqueSelectionTest {
    private fun mosque(
        slug: String,
        citySlug: String,
        cityName: String,
        countryCode: String,
        countryName: String,
    ) = Mosque(
        id = slug,
        name = slug,
        address = "",
        lat = 0.0,
        lng = 0.0,
        slug = slug,
        citySlug = citySlug,
        cityName = cityName,
        countryCode = countryCode,
        countryName = countryName,
        timezone = "Europe/London",
        isHidden = false,
    )

    private val gbNottingham = mosque("madni-masjid", "nottingham", "Nottingham", "GB", "United Kingdom")
    private val usNottingham = mosque(
        "masjid-omar-al-farouq", "nottingham", "Nottingham", "US", "United States",
    )
    private val sheffield = mosque("muslim-welfare-house", "sheffield", "Sheffield", "GB", "United Kingdom")
    private val mosques = listOf(gbNottingham, usNottingham, sheffield)

    @Test
    fun cityGroupingKeyIncludesCountryCode() {
        assertEquals("slug:GB:nottingham", gbNottingham.cityGroupingKey)
        assertEquals("slug:US:nottingham", usNottingham.cityGroupingKey)
    }

    @Test
    fun cityOptionsSeparateSameNamedCitiesByCountry() {
        assertEquals(
            listOf(
                "slug:GB:nottingham" to "Nottingham (United Kingdom)",
                "slug:US:nottingham" to "Nottingham (United States)",
                "slug:GB:sheffield" to "Sheffield",
            ),
            MosqueSelection.cityOptions(mosques),
        )
        // Country-scoped options keep plain labels.
        assertEquals(
            listOf("slug:GB:nottingham" to "Nottingham", "slug:GB:sheffield" to "Sheffield"),
            MosqueSelection.cityOptions(mosques, countryKey = "GB"),
        )
        assertEquals(
            listOf(usNottingham),
            MosqueSelection.mosquesInCity("slug:US:nottingham", mosques),
        )
        assertEquals(
            listOf(usNottingham),
            MosqueSelection.mosquesInSelectedCity(mosques, "US", "slug:US:nottingham"),
        )
    }

    @Test
    fun legacyStoredKeyResolvesWithinCountryScope() {
        // The pre-fix stored key for either Nottingham was the unscoped "slug:nottingham".
        assertEquals(
            "slug:GB:nottingham",
            MosqueSelection.resolvedCityGroupingKey("slug:nottingham", countryKey = "GB", mosques = mosques),
        )
        assertEquals(
            "slug:US:nottingham",
            MosqueSelection.resolvedCityGroupingKey("slug:nottingham", countryKey = "US", mosques = mosques),
        )
        // Unscoped, the legacy key is ambiguous and must not resolve.
        assertNull(MosqueSelection.resolvedCityGroupingKey("slug:nottingham", mosques = mosques))
        // A current key resolves to itself.
        assertEquals(
            "slug:US:nottingham",
            MosqueSelection.resolvedCityGroupingKey("slug:US:nottingham", mosques = mosques),
        )
        // Country-scoped mosquesInCity honours the legacy key for that country.
        val gbOnly = MosqueSelection.mosquesInCountry("GB", mosques)
        assertEquals(listOf(gbNottingham), MosqueSelection.mosquesInCity("slug:nottingham", gbOnly))
    }

    @Test
    fun effectiveCityGroupingKeyMigratesLegacyKey() {
        assertEquals(
            "slug:US:nottingham",
            MosqueSelection.effectiveCityGroupingKey(
                mosques = mosques,
                countryKey = "US",
                storedKey = "slug:nottingham",
                selectedMosqueId = null,
            ),
        )
    }

    @Test
    fun missingCountryCodeKeepsLegacyKeyForm() {
        val noCountry = sheffield.copy(countryCode = null)
        assertEquals("slug:sheffield", noCountry.cityGroupingKey)
    }
}
