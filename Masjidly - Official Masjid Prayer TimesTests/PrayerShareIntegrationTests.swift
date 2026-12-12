import Foundation
import ImageIO
import Testing
import UniformTypeIdentifiers
@testable import Masjidly

@MainActor
struct PrayerShareIntegrationTests {
    // The system share sheet cannot expose row values or decode the full PNG.
    @Test func selectedTimetableRendersAsPNG() throws {
        let locale = Locale(identifier: "en_GB")
        let thursday = try makeCard(day: 22, uses24Hour: true, preference: .first, locale: locale)
        #expect(thursday.mosqueName == "Test Masjid")
        #expect(thursday.gregorianDate.contains("22"))
        #expect(thursday.gregorianDate.contains("Oct"))
        #expect(thursday.hijriDate.contains("1448"))
        #expect(thursday.rows.map(\.id) == ["fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"])
        let fajr = try #require(thursday.rows.first { $0.id == "fajr" })
        #expect(fajr.adhan == "05:34")
        #expect(fajr.iqamah == "05:54")
        let sunrise = try #require(thursday.rows.first { $0.id == "sunrise" })
        #expect(sunrise.iqamah == nil)
        let asr = try #require(thursday.rows.first { $0.id == "asr" })
        #expect(asr.adhan == "15:12")
        #expect(asr.iqamah == "15:30")

        let friday = try makeCard(day: 23, uses24Hour: false, preference: .second, locale: locale)
        #expect(friday.gregorianDate.contains("23"))
        #expect(friday.hijriDate != thursday.hijriDate)
        #expect(friday.rows.map(\.id) == ["fajr", "sunrise", "jummah_0", "jummah_1", "asr", "maghrib", "isha"])
        for (id, expected) in [("jummah_0", "1:15pm"), ("jummah_1", "2:20pm")] {
            let slot = try #require(friday.rows.first { $0.id == id })
            let clocks = [slot.adhan, slot.iqamah].compactMap { $0 }.map(normalizedClock)
            #expect(clocks.contains(expected))
        }
        let fridayAsr = try #require(friday.rows.first { $0.id == "asr" })
        #expect(normalizedClock(fridayAsr.adhan) == "3:12pm")
        #expect(fridayAsr.iqamah.map(normalizedClock) == "4:05pm")

        let arabicLocale = Locale(identifier: "ar")
        let arabic = try makeCard(day: 23, uses24Hour: true, preference: .second, locale: arabicLocale)
        let arabicFajr = try #require(arabic.rows.first { $0.id == "fajr" })
        #expect(arabicFajr.name == PrayerLocalization.displayName(canonicalEnglish: "Fajr", locale: arabicLocale))
        #expect(arabicFajr.name != fajr.name)
        let appearance = HomeDesign.ResolvedTheme(timeTheme: .asr, gradientSet: .set2)
        let png = try #require(PrayerShareImageRenderer.pngData(for: arabic, appearance: appearance, locale: arabicLocale))
        let source = try #require(CGImageSourceCreateWithData(png as CFData, nil))
        #expect(CGImageSourceGetType(source) as String? == UTType.png.identifier)
        let image = try #require(CGImageSourceCreateImageAtIndex(source, 0, nil))
        #expect(image.width == 1080)
        #expect(image.height > 0)

        Attachment.record(png, named: "ios-card-ar.png")
        let englishPNG = try #require(PrayerShareImageRenderer.pngData(for: thursday, appearance: appearance, locale: locale))
        Attachment.record(englishPNG, named: "ios-card-en.png")
        let indonesianLocale = Locale(identifier: "id")
        let indonesian = try makeCard(day: 22, uses24Hour: true, preference: .first, locale: indonesianLocale)
        let indonesianPNG = try #require(PrayerShareImageRenderer.pngData(for: indonesian, appearance: appearance, locale: indonesianLocale))
        Attachment.record(indonesianPNG, named: "ios-card-id.png")
    }

    private func makeCard(day: Int, uses24Hour: Bool, preference: AsrIqamahPreference, locale: Locale) throws -> PrayerShareCard {
        let date = try #require(ISO8601DateFormatter().date(from: "2026-10-\(day)T12:00:00Z"))
        let daily = DailyPrayerTimes(
            date: "2026-10-\(day)", fajr: "05:34", sunrise: "07:39", dhuhr: "12:50",
            asr: "15:12", maghrib: "17:55", isha: "19:32"
        )
        let iqamah = DailyIqamahTimes(
            fajr: "adhan + 20 mins", dhuhr: "13:00", asr: "15:30, 16:05",
            maghrib: "sunset", isha: "19:50", jummah: "13:15, 14:20"
        )
        return PrayerShareCard.make(
            mosqueName: "Test Masjid", mosqueSlug: "test-masjid", date: date, daily: daily,
            iqamah: iqamah, jummahFallback: "13:45", uses24Hour: uses24Hour, asrPreference: preference, locale: locale
        )
    }

    private func normalizedClock(_ string: String) -> String {
        string.filter { !$0.isWhitespace }.lowercased()
    }
}
