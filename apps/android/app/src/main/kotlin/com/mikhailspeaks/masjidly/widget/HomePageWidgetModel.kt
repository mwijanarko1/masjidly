package com.mikhailspeaks.masjidly.widget

import com.mikhailspeaks.masjidly.domain.PrayerTimesEngine
import java.time.DayOfWeek
import java.time.Instant

/** One letter of the Home widget and what it shows. */
internal data class HomePageSlot(
    val id: String,
    val name: String,
    val letter: String,
    val time: String,
    val iqamahs: List<String>,
    val isJummah: Boolean,
)

/** The app's home page as data: the six letters and what each one shows. Mirrors iOS `HomePageWidgetModel`. */
internal class HomePageModel(state: WidgetPrayerState, selectedPrayerId: String?, selectedFocus: String?) {
    val slots: List<HomePageSlot>
    val currentIndex: Int
    val selectedIndex: Int

    init {
        val isFriday = Instant.ofEpochMilli(state.displayDateEpochMillis)
            .atZone(PrayerTimesEngine.sheffieldTimeZone)
            .dayOfWeek == DayOfWeek.FRIDAY

        slots = listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha").map { id ->
            val isJummah = isFriday && id == "dhuhr"
            // Several Jummah services arrive as one row each (`jummah_0`, `jummah_1`, ...).
            val rows = if (id == "sunrise") {
                listOfNotNull(state.sunriseRow)
            } else {
                state.rows.filter { it.id == id || (isJummah && it.id.startsWith("jummah_")) }
            }
            val unsetAdhan = state.unsetJummahAdhan.takeIf { isJummah }
            val iqamahs = if (unsetAdhan == null) rows.flatMap { it.iqamahs } else emptyList()
            val rowName = rows.firstOrNull()?.name.orEmpty()
            val name = if (isJummah) rowName.replace(Regex("""\s*\d+$"""), "") else rowName
            val adhan = rows.firstOrNull()?.adhan ?: "--:--"
            HomePageSlot(
                id = id,
                name = name,
                // First letter, skipping the Arabic article, like the app's letter picker.
                letter = name.removePrefix("ال").take(1).ifEmpty { "?" },
                time = if (isJummah) unsetAdhan ?: iqamahs.firstOrNull() ?: adhan else adhan,
                iqamahs = if (isJummah) iqamahs.drop(1) else iqamahs,
                isJummah = isJummah,
            )
        }

        currentIndex = slots.indexOfFirst { it.id == state.prayerId }.coerceAtLeast(0)
        // A tapped letter lasts until the current prayer moves on.
        val tapped = selectedPrayerId.takeIf { selectedFocus == focusKey(state) }
        selectedIndex = slots.indexOfFirst { it.id == tapped }.takeIf { it >= 0 } ?: currentIndex
    }

    companion object {
        /** Changes at each prayer change and each day. */
        fun focusKey(state: WidgetPrayerState): String {
            val day = Instant.ofEpochMilli(state.displayDateEpochMillis)
                .atZone(PrayerTimesEngine.sheffieldTimeZone)
                .toLocalDate()
            return "$day|${state.prayerId}"
        }
    }
}
