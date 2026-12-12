package com.mikhailspeaks.masjidly

import android.content.ContentResolver
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.toArgb
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mikhailspeaks.masjidly.domain.AppLanguage
import com.mikhailspeaks.masjidly.domain.AsrIqamahPreference
import com.mikhailspeaks.masjidly.domain.DailyIqamahTimes
import com.mikhailspeaks.masjidly.domain.DailyPrayerTimes
import com.mikhailspeaks.masjidly.domain.PrayerLocalization
import com.mikhailspeaks.masjidly.features.share.PrayerShareCard
import com.mikhailspeaks.masjidly.features.share.PrayerShareCardRenderer
import com.mikhailspeaks.masjidly.features.share.PrayerShareColors
import com.mikhailspeaks.masjidly.features.share.PrayerShareIntent
import com.mikhailspeaks.masjidly.ui.home.ResolvedTheme
import com.mikhailspeaks.masjidly.ui.home.SkyGradientSet
import com.mikhailspeaks.masjidly.ui.home.TimeTheme
import java.io.File
import java.time.Instant
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PrayerShareIntegrationTest {
    // The system chooser cannot expose row values or read the attached PNG back to the test.
    @Test fun selectedTimetableRendersAsShareablePng() {
        val thursday = makeCard(22, true, AsrIqamahPreference.FIRST, AppLanguage.ENGLISH)
        assertEquals("Test Masjid", thursday.mosqueName)
        assertTrue(thursday.gregorianDate.contains("22") && thursday.gregorianDate.contains("Oct"))
        assertTrue(thursday.hijriDate.contains("1448"))
        assertEquals(listOf("fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"), thursday.rows.map { it.id })
        val fajr = thursday.rows.first { it.id == "fajr" }
        assertEquals("05:34", fajr.adhan)
        assertEquals("05:54", fajr.iqamah)
        assertNull(thursday.rows.first { it.id == "sunrise" }.iqamah)
        val asr = thursday.rows.first { it.id == "asr" }
        assertEquals("15:12", asr.adhan)
        assertEquals("15:30", asr.iqamah)

        val friday = makeCard(23, false, AsrIqamahPreference.SECOND, AppLanguage.ENGLISH)
        assertTrue(friday.gregorianDate.contains("23"))
        assertNotEquals(thursday.hijriDate, friday.hijriDate)
        assertEquals(listOf("fajr", "sunrise", "jummah_0", "jummah_1", "asr", "maghrib", "isha"), friday.rows.map { it.id })
        for ((id, expected) in listOf("jummah_0" to "1:15pm", "jummah_1" to "2:20pm")) {
            val slot = friday.rows.first { it.id == id }
            val clocks = listOfNotNull(slot.adhan, slot.iqamah).map(::normalizedClock)
            assertTrue("$id clocks: $clocks", expected in clocks)
        }
        val fridayAsr = friday.rows.first { it.id == "asr" }
        assertEquals("3:12pm", normalizedClock(fridayAsr.adhan))
        assertEquals("4:05pm", fridayAsr.iqamah?.let(::normalizedClock))

        val language = AppLanguage.ARABIC
        val arabic = makeCard(23, true, AsrIqamahPreference.SECOND, language)
        val arabicFajr = arabic.rows.first { it.id == "fajr" }
        assertEquals(PrayerLocalization.displayName("Fajr", language), arabicFajr.name)
        assertNotEquals(fajr.name, arabicFajr.name)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val theme = ResolvedTheme(TimeTheme.ASR, SkyGradientSet.SET2)
        val colors = PrayerShareColors(theme.top.toArgb(), theme.bottom.toArgb(), theme.textColor.toArgb())
        val bitmap = PrayerShareCardRenderer.render(context, arabic, colors, language)
        val send = PrayerShareIntent.create(context, bitmap)
        @Suppress("DEPRECATION")
        val uri = requireNotNull(send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)) { "No shared image URI" }
        try {
            assertEquals(Intent.ACTION_SEND, send.action)
            assertEquals("image/png", send.type)
            assertEquals(ContentResolver.SCHEME_CONTENT, uri.scheme)
            assertTrue(send.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0)
            val bytes = requireNotNull(context.contentResolver.openInputStream(uri)).use { it.readBytes() }
            assertArrayEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A), bytes.copyOfRange(0, 8))
            val decoded = requireNotNull(BitmapFactory.decodeByteArray(bytes, 0, bytes.size)) { "Invalid PNG" }
            assertEquals(1080, decoded.width)
            assertTrue(decoded.height > 0)
            val arguments = InstrumentationRegistry.getArguments()
            if (arguments.getString("shareEvidence") == "true") {
                val outputDir = File(requireNotNull(arguments.getString("additionalTestOutputDir")))
                check(outputDir.isDirectory || outputDir.mkdirs())
                fun saveCard(name: String, card: PrayerShareCard, language: AppLanguage) {
                    val evidence = PrayerShareCardRenderer.render(context, card, colors, language)
                    try {
                        File(outputDir, name).outputStream().use {
                            assertTrue(evidence.compress(Bitmap.CompressFormat.PNG, 100, it))
                        }
                    } finally {
                        evidence.recycle()
                    }
                }
                File(outputDir, "android-card-ar.png").writeBytes(bytes)
                saveCard("android-card-en.png", thursday, AppLanguage.ENGLISH)
                val indonesian = AppLanguage.INDONESIAN
                saveCard("android-card-id.png", makeCard(22, true, AsrIqamahPreference.FIRST, indonesian), indonesian)
            }
        } finally {
            context.contentResolver.delete(uri, null, null)
        }
    }

    private fun makeCard(day: Int, uses24Hour: Boolean, preference: AsrIqamahPreference, language: AppLanguage): PrayerShareCard {
        val date = Instant.parse("2026-10-${day}T12:00:00Z")
        val daily = DailyPrayerTimes("2026-10-$day", "05:34", "07:39", "12:50", "15:12", "17:55", "19:32")
        val iqamah = DailyIqamahTimes("adhan + 20 mins", "13:00", "15:30, 16:05", "sunset", "19:50", "13:15, 14:20")
        return PrayerShareCard.create(
            mosqueName = "Test Masjid", mosqueSlug = "test-masjid", date = date, daily = daily,
            iqamah = iqamah, jummahFallback = "13:45", uses24Hour = uses24Hour,
            asrPreference = preference, locale = language.resolvedLocale(), language = language,
        )
    }

    private fun normalizedClock(value: String) = value.filterNot { it.isWhitespace() }.lowercase()
}
