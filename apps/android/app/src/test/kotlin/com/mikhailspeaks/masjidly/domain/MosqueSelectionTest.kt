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

    @Test
    fun legacyKeyDoesNotResolveToBlankCountryGroupWhenHomeCountryKnown() {
        // A no-country Nottingham row shares the legacy key textually; resolving the
        // stored legacy key within the US home country must pick the US group.
        val blankCountry = mosque("blank-nottingham", "nottingham", "Nottingham", "", "")
        val withBlank = mosques + blankCountry
        assertEquals(
            "slug:US:nottingham",
            MosqueSelection.resolvedCityGroupingKey(
                "slug:nottingham", countryKey = "US", mosques = withBlank,
            ),
        )
        // Unscoped it is ambiguous (GB/US/blank) and must not resolve.
        assertNull(MosqueSelection.resolvedCityGroupingKey("slug:nottingham", mosques = withBlank))
        // The blank-country group is under the canonical `unknown` country key.
        assertEquals("unknown", MosqueSelection.countryGroupingKey(blankCountry))
        assertEquals(
            "slug:nottingham",
            MosqueSelection.resolvedCityGroupingKey(
                "slug:nottingham", countryKey = "unknown", mosques = withBlank,
            ),
        )
        assertEquals(
            "slug:nottingham",
            MosqueSelection.resolvedCityGroupingKey(
                "slug:nottingham", countryKey = "UNKNOWN", mosques = withBlank,
            ),
        )
        assertEquals(
            listOf(blankCountry),
            MosqueSelection.mosquesInCountry("unknown", withBlank),
        )
    }

    @Test
    fun legacyNameKeyWithColonResolves() {
        val oldTown = mosque("old-town", "", "Old Town: East", "GB", "United Kingdom")
            .copy(citySlug = null)
        assertEquals("name:GB:old town: east", oldTown.cityGroupingKey)
        assertEquals(
            "name:GB:old town: east",
            MosqueSelection.resolvedCityGroupingKey(
                "name:old town: east", countryKey = "GB", mosques = listOf(oldTown),
            ),
        )
    }

    @Test
    fun pickerIdRestoresWithinUnknownScopeWithBothBlankAndUnknownRows() {
        // The `unknown` country scope contains both blank-code rows
        // (slug:nottingham) and literal-`unknown`-code rows
        // (slug:UNKNOWN:nottingham). Restoring either current picker ID within
        // that scope must exact-match its own group.
        val blankCountry = mosque("blank-nottingham", "nottingham", "Nottingham", "", "")
        val unknownCountry = mosque("unknown-nottingham", "nottingham", "Nottingham", "unknown", "")
        val all = mosques + blankCountry + unknownCountry
        assertEquals(
            "slug:nottingham",
            MosqueSelection.resolvedCityGroupingKey(
                "slug:nottingham", countryKey = "unknown", mosques = all,
            ),
        )
        assertEquals(
            "slug:UNKNOWN:nottingham",
            MosqueSelection.resolvedCityGroupingKey(
                "slug:UNKNOWN:nottingham", countryKey = "unknown", mosques = all,
            ),
        )
        // Unscoped, the legacy-form key stays ambiguous across all four rows.
        assertNull(MosqueSelection.resolvedCityGroupingKey("slug:nottingham", mosques = all))
    }

    @Test
    fun pickerIdForBlankCountryGroupReturnsOnlyThatGroup() {
        // `slug:nottingham` is the blank-country group's current picker ID: exact
        // group membership must win over the legacy match-all fallback.
        val blankCountry = mosque("blank-nottingham", "nottingham", "Nottingham", "", "")
        assertEquals(
            listOf(blankCountry),
            MosqueSelection.mosquesInCity("slug:nottingham", mosques + blankCountry),
        )
        // And a current-format US picker ID returns only the US group.
        assertEquals(
            listOf(usNottingham),
            MosqueSelection.mosquesInCity("slug:US:nottingham", mosques + blankCountry),
        )
    }

    @Test
    fun nameKeyWithUnknownCountryScopeIsCurrentFormat() {
        val oldTown = mosque("old-town", "", "Old Town", "unknown", "")
            .copy(citySlug = null)
        assertEquals("name:UNKNOWN:old town", oldTown.cityGroupingKey)
        assertEquals(
            "name:UNKNOWN:old town",
            MosqueSelection.resolvedCityGroupingKey("name:UNKNOWN:old town", mosques = listOf(oldTown)),
        )
        assertEquals(
            listOf(oldTown),
            MosqueSelection.mosquesInCity("name:UNKNOWN:old town", listOf(oldTown)),
        )
        // Effective country canonicalises a stored UNKNOWN to the unknown sentinel.
        assertEquals(
            "unknown",
            MosqueSelection.effectiveCountryGroupingKey(
                mosques = listOf(oldTown),
                storedKey = "UNKNOWN",
                selectedMosqueId = null,
            ),
        )
    }

    @Test
    fun upgradedUserCanSwitchCountryAndSelectOmarAlFarouq() {
        // Stored legacy key from the GB Nottingham group, then country switched to US.
        val effectiveCity = MosqueSelection.effectiveCityGroupingKey(
            mosques = mosques,
            countryKey = "US",
            storedKey = "slug:nottingham",
            selectedMosqueId = null,
        )
        assertEquals("slug:US:nottingham", effectiveCity)
        assertEquals(
            listOf("masjid-omar-al-farouq"),
            MosqueSelection.mosquesInSelectedCity(mosques, "US", effectiveCity).map { it.slug },
        )
    }
}
