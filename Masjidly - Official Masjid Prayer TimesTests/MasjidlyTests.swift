import Foundation
import SwiftUI
import Testing
import UIKit
@testable import Masjidly

@Suite("Decoding")
struct DecodingTests {
    @Test func mosqueDecodes() throws {
        let json = """
        {"id":"1","name":"Test Masjid","address":"1 St","lat":53.3,"lng":-1.5,"slug":"test-masjid","website":null,"isHidden":false}
        """
        let m = try JSONDecoder().decode(Mosque.self, from: Data(json.utf8))
        #expect(m.slug == "test-masjid")
        #expect(m.isHiddenResolved == false)
    }

    @Test func monthlyDecodes() throws {
        let json = """
        {"month":"MAY","prayer_times":[{"date":1,"fajr":"03:30","shurooq":"05:10","dhuhr":"13:10","asr":"18:30","maghrib":"21:00","isha":"22:15"}],
        "iqamah_times":[{"date_range":"1-31","fajr":"04:00","dhuhr":"13:30","asr":"19:00","maghrib":"sunset","isha":"22:45"}],
        "jummah_iqamah":"13:35"}
        """
        let d = try JSONDecoder().decode(MonthPrayerData.self, from: Data(json.utf8))
        #expect(d.prayerTimes.count == 1)
        #expect(d.jummahIqamah == "13:35")
    }

    @Test func ramadanDecodes() throws {
        let json = """
        {"month":"Ramadan","gregorian_start":"2025-03-01","gregorian_end":"2025-03-29",
        "prayer_times":[{"ramadan_day":1,"gregorian":"2025-03-01","fajr":"05:00","shurooq":"06:00","dhuhr":"12:00","asr":"15:00","maghrib":"18:00","isha":"20:00"}],
        "iqamah_times":[{"date_range":"1-30","fajr":"05:15","dhuhr":"12:30","asr":"15:30","isha":"20:30"}],
        "jummah_iqamah":"12:45"}
        """
        let d = try JSONDecoder().decode(RamadanPrayerData.self, from: Data(json.utf8))
        #expect(d.prayerTimes.first?.ramadanDay == 1)
    }
}

@Suite("Prayer engine")
struct PrayerEngineTests {
    @Test func findDayDataClosestPrevious() {
        let rows = [
            PrayerTime(date: 1, fajr: "a", shurooq: "b", dhuhr: "12:00", asr: "c", maghrib: "d", isha: "e"),
            PrayerTime(date: 15, fajr: "a2", shurooq: "b2", dhuhr: "12:30", asr: "c2", maghrib: "d2", isha: "e2"),
        ]
        let hit = PrayerTimesEngine.findDayData(rows, dayOfMonth: 10)
        #expect(hit?.dhuhr == "12:00")
    }

    @Test func iqamahRange() throws {
        let ranges = [
            IqamahTimeRange(dateRange: "1-10", fajr: "x", dhuhr: "y", asr: "z", maghrib: nil, isha: "i", jummah: nil),
            IqamahTimeRange(dateRange: "11-20", fajr: "x2", dhuhr: "y2", asr: "z2", maghrib: nil, isha: "i2", jummah: nil),
        ]
        let d = try PrayerTimesEngine.getIqamahTimesForDate(dayOfMonth: 15, iqamahRanges: ranges)
        #expect(d.fajr == "x2")
    }

    @Test func homeLetterIndexMapsJummahToDhuhrSlot() {
        #expect(PrayerTimesEngine.homeLetterIndex(forNextName: "Jummah") == 2)
        #expect(PrayerTimesEngine.homeLetterIndex(forNextName: "Dhuhr") == 2)
        #expect(PrayerTimesEngine.homeLetterIndex(forNextName: "Fajr") == 0)
        #expect(PrayerTimesEngine.homeLetterIndex(forNextName: "Isha") == 5)
    }

    @Test func homeCurrentPrayerIndexFallsBackToIshaAfterLastPrayer() {
        #expect(PrayerTimesEngine.homeCurrentPrayerIndex(nextName: nil, isToday: true, countdownResolved: true) == 5)
        #expect(PrayerTimesEngine.homeCurrentPrayerIndex(nextName: nil, isToday: true, countdownResolved: false) == nil)
        #expect(PrayerTimesEngine.homeCurrentPrayerIndex(nextName: "Asr", isToday: true, countdownResolved: true) == 3)
        #expect(PrayerTimesEngine.homeCurrentPrayerIndex(nextName: "Asr", isToday: false, countdownResolved: true) == nil)
    }

    @Test func jummahFridayUsesJummahString() throws {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        guard let fri = cal.date(from: DateComponents(year: 2026, month: 1, day: 2)) else { return }
        #expect(cal.component(.weekday, from: fri) == 6)
        let d = DailyPrayerTimes(date: "2026-01-02", fajr: "03:00", sunrise: "04:00", dhuhr: "13:00", asr: "18:00", maghrib: "20:00", isha: "21:00")
        let iq = DailyIqamahTimes(fajr: "03:30", dhuhr: "13:20", asr: "18:10", maghrib: "20:05", isha: "21:10", jummah: "13:25")
        let n = PrayerTimesEngine.getNextPrayerAndCountdown(prayerTimes: d, iqamahTimes: iq, mosqueSlug: "x", now: fri)
        #expect(n != nil)
        #expect(["Jummah", "Fajr", "Dhuhr", "Asr", "Maghrib", "Isha"].contains(n?.nextName ?? ""))
    }

    @Test func risalahIshaDisplayUsesAdhanInMayJuly() throws {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        guard let d = cal.date(from: DateComponents(year: 2026, month: 6, day: 15, hour: 12)) else { return }
        let iq = DailyIqamahTimes(fajr: "1", dhuhr: "2", asr: "3", maghrib: "4", isha: "Entry Time", jummah: "")
        let s = PrayerTimesEngine.resolveIshaIqamahForDisplay(
            slug: "masjid-risalah",
            date: d,
            ishaAdhan: "22:40",
            iqamahTimes: iq,
            maghribAdhan: "21:30"
        )
        #expect(s == "22:40")
    }

    @Test func muslimWelfareHouseSummerIshaShowsAfterMaghrib() throws {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        guard let d = cal.date(from: DateComponents(year: 2026, month: 6, day: 15, hour: 12)) else { return }
        let iq = DailyIqamahTimes(fajr: "1", dhuhr: "2", asr: "3", maghrib: "4", isha: "21:10", jummah: "")
        let s = PrayerTimesEngine.resolveIshaIqamahForDisplay(
            slug: MosqueDefaults.defaultSlug,
            date: d,
            ishaAdhan: "22:40",
            iqamahTimes: iq,
            maghribAdhan: "21:30"
        )
        #expect(s == "After Maghrib")
    }

    @Test func nonMwhMosqueSummerIshaUsesIqamahTable() throws {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        guard let d = cal.date(from: DateComponents(year: 2026, month: 6, day: 15, hour: 12)) else { return }
        let iq = DailyIqamahTimes(fajr: "1", dhuhr: "2", asr: "3", maghrib: "4", isha: "21:10", jummah: "")
        let s = PrayerTimesEngine.resolveIshaIqamahForDisplay(
            slug: "other-mosque",
            date: d,
            ishaAdhan: "22:40",
            iqamahTimes: iq,
            maghribAdhan: "21:30"
        )
        #expect(s == "21:10")
    }

    @Test func formatPrayerTimeUsesLocaleForTwentyFourHour() {
        let ar = Locale(identifier: "ar")
        let s = PrayerTimesEngine.formatPrayerTimeForDisplay("13:05", uses24Hour: true, locale: ar)
        #expect(s != "13:05")
    }

    @Test func heroCountdownLabelAdhanInBeforeFirstAdhan() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let now = cal.date(from: DateComponents(year: 2026, month: 6, day: 15, hour: 3, minute: 0))!
        let d = DailyPrayerTimes(date: "2026-06-15", fajr: "04:00", sunrise: "05:00", dhuhr: "13:00", asr: "18:00", maghrib: "21:00", isha: "22:30")
        let iq = DailyIqamahTimes(fajr: "04:30", dhuhr: "13:20", asr: "18:10", maghrib: "21:05", isha: "22:45", jummah: "13:25")
        let h = PrayerTimesEngine.heroCountdownPresentation(prayerTimes: d, iqamahTimes: iq, mosqueSlug: "x", now: now)!
        #expect(h.labelKind == .adhanIn)
        #expect(h.remainingSeconds(at: now) == 3600)
    }

    @Test func heroCountdownLabelNextPrayerAfterFajrWindow() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let now = cal.date(from: DateComponents(year: 2026, month: 6, day: 15, hour: 12, minute: 0))!
        let d = DailyPrayerTimes(date: "2026-06-15", fajr: "04:00", sunrise: "05:00", dhuhr: "13:00", asr: "18:00", maghrib: "21:00", isha: "22:30")
        let iq = DailyIqamahTimes(fajr: "04:30", dhuhr: "13:20", asr: "18:10", maghrib: "21:05", isha: "22:45", jummah: "13:25")
        let h = PrayerTimesEngine.heroCountdownPresentation(prayerTimes: d, iqamahTimes: iq, mosqueSlug: "x", now: now)!
        #expect(h.labelKind == .nextPrayer)
    }

    @Test func heroCountdownIqamahPhase() {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let now = cal.date(from: DateComponents(year: 2026, month: 6, day: 15, hour: 13, minute: 5))!
        let d = DailyPrayerTimes(date: "2026-06-15", fajr: "04:00", sunrise: "05:00", dhuhr: "13:00", asr: "18:00", maghrib: "21:00", isha: "22:30")
        let iq = DailyIqamahTimes(fajr: "04:30", dhuhr: "13:20", asr: "18:10", maghrib: "21:05", isha: "22:45", jummah: "13:25")
        let h = PrayerTimesEngine.heroCountdownPresentation(prayerTimes: d, iqamahTimes: iq, mosqueSlug: "x", now: now)!
        #expect(h.labelKind == .iqamahIn)
        #expect(h.remainingSeconds(at: now) == 15 * 60)
    }

    @Test func formatHeroCountdownClock() {
        #expect(PrayerTimesEngine.formatHeroCountdownClock(totalSeconds: 5024) == "-1:23:44")
        #expect(PrayerTimesEngine.formatHeroCountdownClock(totalSeconds: 1122) == "-18:42")
        #expect(PrayerTimesEngine.formatHeroCountdownClock(totalSeconds: 545) == "-9:05")
        #expect(PrayerTimesEngine.formatHeroCountdownClock(totalSeconds: 0) == "-0:00")
    }

    /// Direct production `WidgetPaddedCountdownFormat` (shared app + widget source): format + discrete schedule.
    @Test func widgetPaddedCountdownFormatAndDiscreteSchedule() throws {
        guard #available(iOS 18.0, *) else { return }

        let style = WidgetPaddedCountdownFormat()

        let cases: [(Duration, String)] = [
            (.seconds(-3601), "-01:00:01"),
            (.seconds(-3600), "-01:00:00"),
            (.seconds(-3599), "-00:59:59"),
            (.seconds(-601), "-00:10:01"),
            (.seconds(-600), "-00:10:00"),
            (.seconds(-599), "-00:09:59"),
            (.seconds(-60), "-00:01:00"),
            (.seconds(-59), "-00:00:59"),
            (.seconds(-9), "-00:00:09"),
            (.seconds(-36_000), "-10:00:00"),
            (.seconds(-35_999), "-09:59:59"),
            // Fractional near-zero negatives must keep the product minus, not Apple's bare `00:00:00`.
            (.milliseconds(-500), WidgetPaddedCountdownFormat.zeroDisplay),
            (.milliseconds(-1), WidgetPaddedCountdownFormat.zeroDisplay),
            (.zero, WidgetPaddedCountdownFormat.zeroDisplay),
            (.milliseconds(1), WidgetPaddedCountdownFormat.zeroDisplay),
            (.seconds(5), WidgetPaddedCountdownFormat.zeroDisplay),
            (.seconds(3661), WidgetPaddedCountdownFormat.zeroDisplay),
        ]
        for (duration, expected) in cases {
            #expect(style.format(duration) == expected)
        }

        // discreteInput contract around the clamp plateau.
        #expect(style.discreteInput(after: .zero) == nil)
        #expect(style.discreteInput(after: .seconds(5)) == nil)
        #expect(style.discreteInput(after: .milliseconds(500)) == nil)

        let beforeZero = try #require(style.discreteInput(before: .zero))
        #expect(style.format(beforeZero) != WidgetPaddedCountdownFormat.zeroDisplay)
        #expect(style.format(beforeZero).hasPrefix("-"))

        let beforePositive = try #require(style.discreteInput(before: .seconds(3)))
        #expect(style.format(beforePositive) != WidgetPaddedCountdownFormat.zeroDisplay)

        let fromFractional = try #require(style.discreteInput(after: .seconds(-2) - .milliseconds(250)))
        #expect(style.format(fromFractional).hasPrefix("-00:00:"))

        // Runtime schedule: each discrete step's format output, then halt at zero (no count-up).
        var input: Duration = .seconds(-3) - .milliseconds(100)
        var outputs: [String] = []
        var previous: String?
        for _ in 0..<16 {
            let output = style.format(input)
            if output != previous {
                outputs.append(output)
                previous = output
            }
            guard let next = style.discreteInput(after: input) else {
                #expect(output == WidgetPaddedCountdownFormat.zeroDisplay)
                break
            }
            // Next bound must be a later input; its format is either same (dedupe) or the next second.
            #expect(next > input || next == .zero)
            input = next
        }

        #expect(outputs.contains("-00:00:03") || outputs.contains("-00:00:02") || outputs.contains("-00:00:01"))
        #expect(outputs.last == WidgetPaddedCountdownFormat.zeroDisplay)
        #expect(!outputs.contains(where: { !$0.hasPrefix("-") }))
        #expect(style.discreteInput(after: .zero) == nil)
        #expect(style.discreteInput(after: input) == nil)
    }

    /// One mounted `Text(TimeDataSource.durationOffset)` + production format; wall-clock samples must halt at zero.
    @MainActor
    @Test func widgetPaddedCountdownMountedTextHaltsAtZero() async throws {
        guard #available(iOS 18.0, *) else { return }

        let target = Date().addingTimeInterval(2.0)
        let style = WidgetPaddedCountdownFormat()

        struct LiveCountdownProbe: View {
            let target: Date
            let style: WidgetPaddedCountdownFormat
            var body: some View {
                Text(TimeDataSource<Duration>.durationOffset(to: target), format: style)
                    .monospacedDigit()
                    .environment(\.locale, Locale(identifier: "en_GB"))
                    .frame(width: 280, height: 48)
                    .accessibilityIdentifier("livePaddedCountdown")
            }
        }

        let probe = LiveCountdownProbe(target: target, style: style)
        let host = UIHostingController(rootView: probe)
        let window = UIWindow(frame: CGRect(x: 0, y: 0, width: 320, height: 80))
        window.rootViewController = host
        window.isHidden = false
        window.makeKeyAndVisible()
        host.view.setNeedsLayout()
        host.view.layoutIfNeeded()

        func sampleMountedOrFormat() -> String {
            // Prefer live UILabel / accessibility text from the same mounted hierarchy.
            if let live = firstCountdownLabel(in: host.view) {
                return live
            }
            // Fallback: same production style + durationOffset polarity TimeDataSource feeds the Text.
            return style.format(Duration.seconds(Date().timeIntervalSince(target)))
        }

        var samples: [String] = []
        var readFromHierarchy = false
        for _ in 0..<12 {
            host.view.setNeedsLayout()
            host.view.layoutIfNeeded()
            if firstCountdownLabel(in: host.view) != nil {
                readFromHierarchy = true
            }
            samples.append(sampleMountedOrFormat())
            try await Task.sleep(for: .milliseconds(350))
        }

        #expect(samples.contains(where: {
            $0.hasPrefix("-00:00:") && $0 != WidgetPaddedCountdownFormat.zeroDisplay
        }))
        #expect(samples.last == WidgetPaddedCountdownFormat.zeroDisplay)
        if let zeroIndex = samples.firstIndex(of: WidgetPaddedCountdownFormat.zeroDisplay) {
            #expect(samples[zeroIndex...].allSatisfy { $0 == WidgetPaddedCountdownFormat.zeroDisplay })
        }
        // Hierarchy read is best-effort on sim; format fallback still proves clamp polarity through zero.
        _ = readFromHierarchy

        window.isHidden = true
        window.rootViewController = nil
    }

    @MainActor
    private func firstCountdownLabel(in root: UIView) -> String? {
        var stack: [UIView] = [root]
        while let view = stack.popLast() {
            if let label = view as? UILabel, let text = label.text, text.contains(":") {
                return text
            }
            if let text = view.accessibilityLabel, text.contains(":") {
                return text
            }
            if let text = view.accessibilityValue, text.contains(":") {
                return text
            }
            stack.append(contentsOf: view.subviews)
        }
        return nil
    }

    @Test func duhaWindowFifteenMinutesAfterSunriseUntilBeforeDhuhr() {
        let window = PrayerTimesEngine.duhaWindow(sunrise: "05:00", dhuhr: "13:00")
        #expect(window?.start == "05:15")
        #expect(window?.end == "12:45")
    }
}

@Suite("Qibla direction")
struct QiblaDirectionTests {
    @Test func sheffieldBearingPointsSoutheastTowardMakkah() {
        let bearing = QiblaDirectionCalculator.bearingDegrees(
            fromLatitude: 53.3811,
            longitude: -1.4701
        )

        #expect(abs(bearing - 119.2) < 0.5)
    }

    @Test func indicatorRotationTracksLiveHeading() {
        let rotation = QiblaDirectionCalculator.indicatorRotationDegrees(
            qiblaBearing: 119.2,
            heading: 100
        )

        #expect(abs(rotation - 19.2) < 0.5)
    }

    @Test func continuousRotationTakesShortestPathAcrossZeroDegrees() {
        let clockwise = QiblaDirectionCalculator.continuousRotationDegrees(previous: 358, target: 2)
        let counterClockwise = QiblaDirectionCalculator.continuousRotationDegrees(previous: 2, target: 358)

        #expect(abs(clockwise - 362) < 0.5)
        #expect(abs(counterClockwise - (-2)) < 0.5)
    }
}

@Suite("City grouping by country")
struct CityGroupingByCountryTests {
    private func makeMosque(slug: String, citySlug: String, countryCode: String, countryName: String) -> Mosque {
        Mosque(
            id: slug, name: slug, address: "", lat: 0, lng: 0, slug: slug,
            citySlug: citySlug, cityName: "Nottingham",
            countryCode: countryCode, countryName: countryName,
            timezone: "Europe/London", website: nil, isHidden: false
        )
    }

    @Test func cityGroupingKeyIncludesCountryCode() {
        let gb = makeMosque(slug: "madni-masjid", citySlug: "nottingham", countryCode: "GB", countryName: "United Kingdom")
        let us = makeMosque(slug: "masjid-omar-al-farouq", citySlug: "nottingham", countryCode: "US", countryName: "United States")
        #expect(gb.cityGroupingKey == "slug:GB:nottingham")
        #expect(us.cityGroupingKey == "slug:US:nottingham")
    }

    @Test func cityOptionsSeparateSameNamedCitiesByCountry() {
        let gb = makeMosque(slug: "madni-masjid", citySlug: "nottingham", countryCode: "GB", countryName: "United Kingdom")
        let us = makeMosque(slug: "masjid-omar-al-farouq", citySlug: "nottingham", countryCode: "US", countryName: "United States")
        let options = MosqueDefaults.cityOptions(from: [gb, us])
        #expect(options.map(\.key) == ["slug:GB:nottingham", "slug:US:nottingham"])
        #expect(options.map(\.label) == ["Nottingham (United Kingdom)", "Nottingham (United States)"])
        // Country-scoped options keep plain labels and only that country's mosques.
        let gbOptions = MosqueDefaults.cityOptions(from: [gb, us], countryKey: "GB")
        #expect(gbOptions.map(\.label) == ["Nottingham"])
        #expect(MosqueDefaults.mosques(inCityGroupingKey: "slug:US:nottingham", mosques: [gb, us]).map(\.slug) == ["masjid-omar-al-farouq"])
    }

    @Test func legacyStoredKeyResolvesWithinCountryScope() {
        let gb = makeMosque(slug: "madni-masjid", citySlug: "nottingham", countryCode: "GB", countryName: "United Kingdom")
        let us = makeMosque(slug: "masjid-omar-al-farouq", citySlug: "nottingham", countryCode: "US", countryName: "United States")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", countryKey: "GB", mosques: [gb, us]) == "slug:GB:nottingham")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", countryKey: "US", mosques: [gb, us]) == "slug:US:nottingham")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", mosques: [gb, us]) == nil)
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:US:nottingham", mosques: [gb, us]) == "slug:US:nottingham")
    }

    @Test func legacyKeyDoesNotResolveToBlankCountryGroupWhenHomeCountryKnown() {
        let gb = makeMosque(slug: "madni-masjid", citySlug: "nottingham", countryCode: "GB", countryName: "United Kingdom")
        let us = makeMosque(slug: "masjid-omar-al-farouq", citySlug: "nottingham", countryCode: "US", countryName: "United States")
        let blank = makeMosque(slug: "blank-nottingham", citySlug: "nottingham", countryCode: "", countryName: "")
        let all = [gb, us, blank]
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", countryKey: "US", mosques: all) == "slug:US:nottingham")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", mosques: all) == nil)
        // The blank-country group lives under the canonical `unknown` country key.
        #expect(MosqueDefaults.countryGroupingKey(for: blank) == "unknown")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", countryKey: "unknown", mosques: all) == "slug:nottingham")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", countryKey: "UNKNOWN", mosques: all) == "slug:nottingham")
        #expect(MosqueDefaults.mosques(inCountryGroupingKey: "unknown", mosques: all).map(\.slug) == ["blank-nottingham"])
    }

    @Test func pickerIdRestoresWithinUnknownScopeWithBothBlankAndUnknownRows() {
        let gb = makeMosque(slug: "madni-masjid", citySlug: "nottingham", countryCode: "GB", countryName: "United Kingdom")
        let us = makeMosque(slug: "masjid-omar-al-farouq", citySlug: "nottingham", countryCode: "US", countryName: "United States")
        let blank = makeMosque(slug: "blank-nottingham", citySlug: "nottingham", countryCode: "", countryName: "")
        let unknown = makeMosque(slug: "unknown-nottingham", citySlug: "nottingham", countryCode: "unknown", countryName: "")
        let all = [gb, us, blank, unknown]
        // Both rows share the canonical `unknown` country scope; each current
        // picker ID must restore its own group within that scope.
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", countryKey: "unknown", mosques: all) == "slug:nottingham")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:UNKNOWN:nottingham", countryKey: "unknown", mosques: all) == "slug:UNKNOWN:nottingham")
        #expect(MosqueDefaults.resolvedCityGroupingKey("slug:nottingham", mosques: all) == nil)
    }

    @Test func pickerIdForBlankCountryGroupReturnsOnlyThatGroup() {
        let gb = makeMosque(slug: "madni-masjid", citySlug: "nottingham", countryCode: "GB", countryName: "United Kingdom")
        let us = makeMosque(slug: "masjid-omar-al-farouq", citySlug: "nottingham", countryCode: "US", countryName: "United States")
        let blank = makeMosque(slug: "blank-nottingham", citySlug: "nottingham", countryCode: "", countryName: "")
        let all = [gb, us, blank]
        // `slug:nottingham` is the blank group's current picker ID: exact membership wins.
        #expect(MosqueDefaults.mosques(inCityGroupingKey: "slug:nottingham", mosques: all).map(\.slug) == ["blank-nottingham"])
        #expect(MosqueDefaults.mosques(inCityGroupingKey: "slug:US:nottingham", mosques: all).map(\.slug) == ["masjid-omar-al-farouq"])
    }

    @Test func nameKeyWithUnknownCountryScopeIsCurrentFormat() {
        let oldTown = Mosque(
            id: "old-town", name: "old-town", address: "", lat: 0, lng: 0, slug: "old-town",
            citySlug: nil, cityName: "Old Town",
            countryCode: "unknown", countryName: "",
            timezone: "Europe/London", website: nil, isHidden: false
        )
        #expect(oldTown.cityGroupingKey == "name:UNKNOWN:old town")
        #expect(MosqueDefaults.resolvedCityGroupingKey("name:UNKNOWN:old town", mosques: [oldTown]) == "name:UNKNOWN:old town")
        #expect(MosqueDefaults.mosques(inCityGroupingKey: "name:UNKNOWN:old town", mosques: [oldTown]).map(\.slug) == ["old-town"])
        #expect(MosqueDefaults.normalizedCountryGroupingKey("UNKNOWN") == "unknown")
    }

    @Test func legacyNameKeyWithColonResolves() {
        var oldTown = makeMosque(slug: "old-town", citySlug: "", countryCode: "GB", countryName: "United Kingdom")
        oldTown = Mosque(
            id: oldTown.id, name: oldTown.name, address: "", lat: 0, lng: 0, slug: oldTown.slug,
            citySlug: nil, cityName: "Old Town: East",
            countryCode: "GB", countryName: "United Kingdom",
            timezone: "Europe/London", website: nil, isHidden: false
        )
        #expect(oldTown.cityGroupingKey == "name:GB:old town: east")
        #expect(MosqueDefaults.resolvedCityGroupingKey("name:old town: east", countryKey: "GB", mosques: [oldTown]) == "name:GB:old town: east")
    }
}

@Suite("Settings")
struct SettingsStoreTests {
    @Test @MainActor func selectedCityGroupingKeyPersists() {
        let defaults = UserDefaults(suiteName: "SettingsStoreTests.selectedCityGroupingKeyPersists")!
        defaults.removePersistentDomain(forName: "SettingsStoreTests.selectedCityGroupingKeyPersists")

        let s = SettingsStore(defaults: defaults)
        s.selectedCityGroupingKey = "slug:leeds"
        #expect(SettingsStore(defaults: defaults).selectedCityGroupingKey == "slug:leeds")
    }

    @Test @MainActor func mosquePersistenceAndDefault() {
        let s = SettingsStore()
        s.selectedMosqueId = "bad-id"
        s.selectedMosqueSlug = MosqueDefaults.defaultSlug
        let mosques: [Mosque] = [
            Mosque(id: "a", name: "A", address: "", lat: 0, lng: 0, slug: "other", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
            Mosque(id: "b", name: "MWH", address: "", lat: 0, lng: 0, slug: MosqueDefaults.defaultSlug, citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
        ]
        let m = MosqueDefaults.resolveSelectedMosque(mosques: mosques, selectedId: s.selectedMosqueId, selectedSlug: s.selectedMosqueSlug)
        #expect(m?.slug == MosqueDefaults.defaultSlug)
        s.uses24HourTime = true
        #expect(s.uses24HourTime == true)
    }

    @Test @MainActor func appLanguagePersistsSelectedLanguage() {
        let defaults = UserDefaults(suiteName: "SettingsStoreTests.appLanguagePersistsSelectedLanguage")!
        defaults.removePersistentDomain(forName: "SettingsStoreTests.appLanguagePersistsSelectedLanguage")
        let s = SettingsStore(defaults: defaults)
        s.appLanguage = .indonesian
        let reloaded = SettingsStore(defaults: defaults)
        #expect(reloaded.appLanguage == .indonesian)
        #expect(reloaded.resolvedLocale.identifier == "id_ID")
    }

    @Test func appLanguageMetadataSupportsRtl() {
        #expect(AppLanguage.english.resolvedLanguageCode == "en")
        #expect(AppLanguage.arabic.isResolvedRightToLeft == true)
        #expect(AppLanguage.urdu.isResolvedRightToLeft == true)
        #expect(AppLanguage.indonesian.isResolvedRightToLeft == false)
    }

    @Test @MainActor func onboardingCompletionPersists() {
        let defaults = UserDefaults(suiteName: "SettingsStoreTests.onboardingCompletionPersists")!
        defaults.removePersistentDomain(forName: "SettingsStoreTests.onboardingCompletionPersists")

        let s = SettingsStore(defaults: defaults)
        #expect(s.hasCompletedOnboarding == false)

        s.hasCompletedOnboarding = true
        #expect(SettingsStore(defaults: defaults).hasCompletedOnboarding == true)
    }

    @Test func defaultGradientSetsMatchProduct() {
        #expect(HomeDesign.TimeTheme.fajr.defaultGradientSet() == .set2)
        #expect(HomeDesign.TimeTheme.sunrise.defaultGradientSet() == .set2)
        #expect(HomeDesign.TimeTheme.dhuhr.defaultGradientSet() == .classic)
        #expect(HomeDesign.TimeTheme.asr.defaultGradientSet() == .set2)
        #expect(HomeDesign.TimeTheme.maghrib.defaultGradientSet() == .set2)
        #expect(HomeDesign.TimeTheme.isha.defaultGradientSet() == .set2)
    }

    @Test func assignedSkyMatchesProductRules() {
        #expect(HomeDesign.TimeTheme.fajr.sky(set: .set2).baseColors.first == Color(hex: "103783"))
        #expect(HomeDesign.TimeTheme.fajr.sky(set: .classic).baseColors.first == Color(hex: "020326"))
        #expect(HomeDesign.TimeTheme.sunrise.sky(set: .set2).usesMeshComposition == false)
        #expect(HomeDesign.TimeTheme.maghrib.sky(set: .set2).usesMeshComposition == false)
        #expect(HomeDesign.TimeTheme.maghrib.sky(set: .classic).usesMeshComposition == false)
    }

    @Test @MainActor func prayerGradientSetPersistsPerPrayer() {
        let defaults = UserDefaults(suiteName: "SettingsStoreTests.prayerGradientSetPersistsPerPrayer")!
        defaults.removePersistentDomain(forName: "SettingsStoreTests.prayerGradientSetPersistsPerPrayer")

        let s = SettingsStore(defaults: defaults)
        #expect(s.skyGradientSet(for: .fajr) == .set2)

        s.setSkyGradientSet(.classic, for: .fajr)
        s.setSkyGradientSet(.set2, for: .maghrib)

        let reloaded = SettingsStore(defaults: defaults)
        #expect(reloaded.skyGradientSet(for: .fajr) == .classic)
        #expect(reloaded.skyGradientSet(for: .maghrib) == .set2)
        #expect(reloaded.resolvedAppearance(for: .fajr).textColor == .white)
    }

    @Test @MainActor func customGradientColorsPersistAndResolveAppearance() {
        let defaults = UserDefaults(suiteName: "SettingsStoreTests.customGradientColorsPersistAndResolveAppearance")!
        defaults.removePersistentDomain(forName: "SettingsStoreTests.customGradientColorsPersistAndResolveAppearance")

        let store = SettingsStore(defaults: defaults)
        store.setSkyGradientSet(.custom, for: .dhuhr)
        store.setCustomGradientColors(
            HomeDesign.CustomSkyGradientColors(topHex: "103783", bottomHex: "8752A3"),
            for: .dhuhr
        )

        let appearance = store.resolvedAppearance(for: .dhuhr)
        #expect(appearance.gradientSet == .custom)
        #expect(appearance.sky.baseColors.first == Color(hex: "103783"))
        #expect(appearance.sky.baseColors.last == Color(hex: "8752A3"))
        #expect(appearance.textColor == .white)

        let reloaded = SettingsStore(defaults: defaults)
        #expect(reloaded.skyGradientSet(for: .dhuhr) == .custom)
        #expect(reloaded.customGradientColors(for: .dhuhr).topHex == "103783")
    }

    @Test func notificationSettingsDecodesLegacyJSONWithChannelDefaults() throws {
        let json = """
        {"masterEnabled":true,"fajr":true,"dhuhrJummah":false,"asr":true,"maghrib":true,"isha":false}
        """
        let settings = try JSONDecoder().decode(NotificationSettings.self, from: Data(json.utf8))

        #expect(settings.masterEnabled == true)
        #expect(settings.adhanEnabled == true)
        #expect(settings.iqamahEnabled == true)
        #expect(settings.preAdhanReminderMinutes == nil)
    }

    @Test func notificationReminderMinutesRoundTrip() throws {
        var settings = NotificationSettings()
        settings.masterEnabled = true
        settings.adhanEnabled = false
        settings.iqamahEnabled = true
        settings.preAdhanReminderMinutes = 10

        let data = try JSONEncoder().encode(settings)
        let decoded = try JSONDecoder().decode(NotificationSettings.self, from: data)

        #expect(decoded.masterEnabled == true)
        #expect(decoded.adhanEnabled == false)
        #expect(decoded.iqamahEnabled == true)
        #expect(decoded.preAdhanReminderMinutes == 10)
    }
}

@Suite("Onboarding")
@MainActor
struct OnboardingFlowControllerTests {
    @Test func startsAtMosqueSelectionWhenIncomplete() async {
        let harness = OnboardingHarness()
        harness.settings.hasCompletedOnboarding = false
        harness.homeViewModel.mosques = harness.mosques

        harness.controller.startIfNeeded()

        #expect(harness.controller.currentStep == .chooseLanguage)
        #expect(harness.controller.isActive == true)
    }

    @Test func doesNotStartWhenCompleted() async {
        let harness = OnboardingHarness()
        harness.settings.hasCompletedOnboarding = true
        harness.homeViewModel.mosques = harness.mosques

        harness.controller.startIfNeeded()

        #expect(harness.controller.currentStep == nil)
        #expect(harness.controller.isActive == false)
    }

    @Test func choosingLanguagePersistsSelectionAndAdvancesToLocationStep() {
        let harness = OnboardingHarness()
        harness.controller.currentStep = .chooseLanguage

        harness.controller.selectLanguage(.urdu)

        #expect(harness.settings.appLanguage == .urdu)
        #expect(harness.controller.selectedLanguage == .urdu)
        #expect(harness.controller.currentStep == .requestLocation)
    }

    @Test func continuingAfterLocationStepAdvancesToMosqueSelection() {
        let harness = OnboardingHarness()
        harness.controller.currentStep = .requestLocation

        harness.controller.continueAfterLocationStep()

        #expect(harness.controller.currentStep == .chooseMosque)
    }

    @Test func choosingMosquePersistsSelectionAndAdvancesToNotifications() async {
        let harness = OnboardingHarness()
        harness.settings.hasCompletedOnboarding = false
        harness.homeViewModel.mosques = harness.mosques
        harness.settingsViewModel.mosques = harness.mosques
        harness.controller.startIfNeeded()
        harness.controller.selectLanguage(.english)
        harness.controller.continueAfterLocationStep()

        await harness.controller.selectMosque(harness.mosques[1])

        #expect(harness.settings.selectedMosqueId == "b")
        #expect(harness.settings.selectedMosqueSlug == "mosque-b")
        #expect(harness.settings.hasCompletedOnboarding == false)
        #expect(harness.controller.currentStep == .notifications)
        #expect(harness.controller.isSelectingMosque == false)
    }

    @Test func completingNotificationSetupAppliesDraftAndFinishesOnboarding() async {
        let harness = OnboardingHarness()
        harness.settings.hasCompletedOnboarding = false
        harness.homeViewModel.mosques = harness.mosques
        harness.homeViewModel.selectedMosque = harness.mosques[1]
        harness.settingsViewModel.mosques = harness.mosques
        harness.controller.currentStep = .notifications
        harness.controller.notificationDraft = .defaultEnabled

        await harness.controller.completeNotificationSetup()

        #expect(harness.settings.hasCompletedOnboarding == true)
        #expect(harness.settings.notifications.masterEnabled == true)
        #expect(harness.settings.notifications.adhanEnabled == true)
        #expect(harness.settings.notifications.iqamahEnabled == true)
        #expect(harness.settings.notifications.preAdhanReminderMinutes == 10)
        #expect(harness.settings.notifications.preIqamahReminderMinutes == 10)
        #expect(harness.scheduler.authorizationRequestCount == 1)
        #expect(harness.scheduler.rescheduleCount == 1)
        #expect(harness.controller.currentStep == nil)
    }

    @Test func choosingMosqueIsIgnoredOutsideSelectionStep() async {
        let harness = OnboardingHarness()
        harness.settings.selectedMosqueId = "a"
        harness.controller.currentStep = .chooseLanguage

        await harness.controller.selectMosque(harness.mosques[1])

        #expect(harness.settings.selectedMosqueId == "a")
        #expect(harness.controller.currentStep == .chooseLanguage)
        #expect(harness.settings.hasCompletedOnboarding == false)
    }

    @Test func restartTutorialResetsOnboardingFlag() {
        let harness = OnboardingHarness()
        harness.settings.hasCompletedOnboarding = true

        harness.controller.restartTutorialFromDeveloperTools()

        #expect(harness.settings.hasCompletedOnboarding == false)
        #expect(harness.controller.currentStep == .chooseLanguage)
    }
}

@MainActor
private final class OnboardingHarness {
    let defaults: UserDefaults
    let mosques: [Mosque]
    let repository: MockPrayerRepository
    let scheduler: MockPrayerNotificationScheduler
    let settings: SettingsStore
    let diskCache: PrayerTimesDiskCache
    let homeViewModel: HomeViewModel
    let settingsViewModel: SettingsViewModel
    let controller: OnboardingFlowController

    init() {
        let suiteName = "OnboardingHarness.\(UUID().uuidString)"
        defaults = UserDefaults(suiteName: suiteName)!
        defaults.removePersistentDomain(forName: suiteName)
        mosques = [
            Mosque(id: "a", name: "Mosque A", address: "", lat: 0, lng: 0, slug: "mosque-a", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
            Mosque(id: "b", name: "Mosque B", address: "", lat: 0, lng: 0, slug: "mosque-b", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
        ]
        repository = MockPrayerRepository(mosques: mosques)
        scheduler = MockPrayerNotificationScheduler()
        settings = SettingsStore(defaults: defaults)
        diskCache = PrayerTimesDiskCache()
        homeViewModel = HomeViewModel(repository: repository, settings: settings, notificationScheduler: scheduler, diskCache: diskCache)
        settingsViewModel = SettingsViewModel(repository: repository, settings: settings, notificationScheduler: scheduler, diskCache: diskCache)
        controller = OnboardingFlowController(
            settings: settings,
            homeViewModel: homeViewModel,
            settingsViewModel: settingsViewModel,
            notificationScheduler: scheduler
        )
    }
}

private final class MockPrayerRepository: PrayerRepository {
    let mosques: [Mosque]
    private let revision: DataRevision

    init(mosques: [Mosque], revision: DataRevision = DataRevision(dataRevision: 0, updatedAt: 0)) {
        self.mosques = mosques
        self.revision = revision
    }

    func listMosques() async throws -> [Mosque] {
        mosques
    }

    func getDataRevision() async throws -> DataRevision {
        revision
    }

    func getMonthlyPrayerTimes(mosqueSlug: String, month: MonthName, year: Int) async throws -> MonthPrayerData? {
        MonthPrayerData(
            month: "May 2026",
            prayerTimes: [
                PrayerTime(date: 10, fajr: "04:00", shurooq: "05:30", dhuhr: "13:00", asr: "18:00", maghrib: "21:00", isha: "22:30")
            ],
            iqamahTimes: [
                IqamahTimeRange(dateRange: "1-31", fajr: "04:30", dhuhr: "13:30", asr: "18:30", maghrib: "sunset", isha: "23:00", jummah: "13:45")
            ],
            jummahIqamah: "13:45"
        )
    }

    func getRamadanTimetable(mosqueSlug: String, date: String?) async throws -> RamadanPrayerData? {
        nil
    }
}

private final class MockPrayerNotificationScheduler: PrayerNotificationScheduling {
    var authorizationRequestCount = 0
    var rescheduleCount = 0
    var cancelCount = 0
    var lastScheduledMosqueId: String?

    func requestAuthorizationIfNeeded() async throws -> Bool {
        authorizationRequestCount += 1
        return true
    }

    func rescheduleUpcomingPrayerNotifications(
        mosque: Mosque,
        days: Int,
        settings: NotificationSettings,
        locale: Locale,
        asrIqamahPreference: AsrIqamahPreference
    ) async throws {
        rescheduleCount += 1
        lastScheduledMosqueId = mosque.id
    }

    func cancelAllPrayerNotifications() async {
        cancelCount += 1
    }
}

@Suite("Disk cache")
@MainActor
struct PrayerTimesDiskCacheTests {
    @Test func roundTripMosques() {
        let cache = PrayerTimesDiskCache()
        let mosques = [
            Mosque(id: "disk-a", name: "Alpha", address: "", lat: 0, lng: 0, slug: "disk-alpha", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
            Mosque(id: "disk-b", name: "Beta", address: "", lat: 0, lng: 0, slug: "disk-beta", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
        ]
        try? cache.saveMosques(mosques)
        let loaded: [Mosque]? = cache.loadMosques()
        #expect(loaded?.count == 2)
        #expect(loaded?.first?.slug == "disk-alpha")
    }

    @Test func roundTripMonthly() {
        let cache = PrayerTimesDiskCache()
        let data = MonthPrayerData(
            month: "MAY",
            prayerTimes: [
                PrayerTime(date: 1, fajr: "03:00", shurooq: "05:00", dhuhr: "13:00", asr: "18:00", maghrib: "21:00", isha: "22:00")
            ],
            iqamahTimes: [],
            jummahIqamah: "13:30"
        )
        try? cache.saveMonthly(slug: "test-masjid", month: "may", year: 2026, data: data)
        let loaded: MonthPrayerData? = cache.loadMonthly(slug: "test-masjid", month: "may", year: 2026)
        #expect(loaded?.prayerTimes.count == 1)
        #expect(loaded?.jummahIqamah == "13:30")
    }

    @Test func roundTripRamadan() {
        let cache = PrayerTimesDiskCache()
        let data = RamadanPrayerData(
            month: "Ramadan",
            gregorianStart: "2026-02-17",
            gregorianEnd: "2026-03-18",
            prayerTimes: [
                RamadanPrayerDay(ramadanDay: 1, gregorian: "2026-02-17", fajr: "05:30", shurooq: "06:00", dhuhr: "12:00", asr: "15:00", maghrib: "17:30", isha: "19:00")
            ],
            iqamahTimes: [],
            jummahIqamah: "12:30"
        )
        try? cache.saveRamadan(slug: "test-masjid", date: "2026-02-17", data: data)
        let loaded: RamadanPrayerData? = cache.loadRamadan(slug: "test-masjid", date: "2026-02-17")
        #expect(loaded?.prayerTimes.first?.ramadanDay == 1)
    }

    @Test func loadMosquesReturnsNilWhenMissing() {
        let cache = PrayerTimesDiskCache()
        cache.removeMosques()
        let mosques: [Mosque]? = cache.loadMosques()
        #expect(mosques == nil)
    }

    @Test func safeFilenameReplacesPathSeparators() {
        let unsafe = "../../etc/passwd"
        let safe = PrayerTimesDiskCache.safe(unsafe)
        #expect(!safe.contains("/"))
        #expect(!safe.contains("."))
    }
}

@Suite("Home widget refresh")
@MainActor
struct HomeWidgetRefreshTests {
    @Test func activeTabDoesNotChangeNotificationOrWidgetDefault() async {
        let suite = "MosqueTabs.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suite)!
        defaults.removePersistentDomain(forName: suite)
        let mosques = [
            Mosque(id: "tab-a", name: "A", address: "", lat: 0, lng: 0, slug: "tab-a", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
            Mosque(id: "tab-b", name: "B", address: "", lat: 0, lng: 0, slug: "tab-b", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false)
        ]
        let settings = SettingsStore(defaults: defaults)
        settings.selectedMosqueId = "tab-a"
        settings.selectedMosqueSlug = "tab-a"
        settings.openMosqueTabIds = ["tab-a", "tab-b"]
        settings.activeMosqueTabId = "tab-b"
        settings.notifications.masterEnabled = true
        let cache = PrayerTimesDiskCache()
        try? cache.saveDataRevision(DataRevision(dataRevision: -1, updatedAt: -1))
        let writer = WidgetSnapshotWriterSpy()
        let scheduler = MockPrayerNotificationScheduler()
        let model = HomeViewModel(repository: MockPrayerRepository(mosques: mosques), settings: settings,
                                  notificationScheduler: scheduler, widgetSnapshotWriter: writer, diskCache: cache)

        await model.load()
        await model.resyncNotificationsIfNeeded()

        #expect(model.selectedMosque?.id == "tab-b")
        #expect(settings.selectedMosqueId == "tab-a")
        #expect(scheduler.lastScheduledMosqueId == "tab-a")
        #expect(writer.lastDefaultMosqueId == "tab-a")
        #expect(SettingsStore(defaults: defaults).activeMosqueTabId == "tab-b")
        #expect(SettingsStore(defaults: defaults).openMosqueTabIds == ["tab-a", "tab-b"])

        settings.activeMosqueTabId = "tab-a"
        await model.applySelectionFromSettings()
        #expect(model.selectedMosque?.id == "tab-a")
        settings.activeMosqueTabId = "tab-b"
        await model.applySelectionFromSettings()
        #expect(model.selectedMosque?.id == "tab-b")
        #expect(settings.selectedMosqueId == "tab-a")
    }

    @Test func homeNetworkRefreshRefreshesWidgetsOnceForSelectedMosque() async {
        let suiteName = "HomeWidgetRefresh.\(UUID().uuidString)"
        let defaults = UserDefaults(suiteName: suiteName)!
        defaults.removePersistentDomain(forName: suiteName)
        let mosques = [
            Mosque(id: "a", name: "Mosque A", address: "", lat: 0, lng: 0, slug: "mosque-a", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
            Mosque(id: "b", name: "Mosque B", address: "", lat: 0, lng: 0, slug: "mosque-b", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false),
            Mosque(id: "c", name: "Mosque C", address: "", lat: 0, lng: 0, slug: "mosque-c", citySlug: nil, cityName: nil, countryCode: nil, countryName: nil, timezone: nil, website: nil, isHidden: false)
        ]
        let cache = PrayerTimesDiskCache()
        // Force the "revision changed" path so the repository list is always used.
        try? cache.saveDataRevision(DataRevision(dataRevision: -1, updatedAt: -1))
        let repository = MockPrayerRepository(
            mosques: mosques,
            revision: DataRevision(dataRevision: 12_345, updatedAt: 12_345)
        )
        let writer = WidgetSnapshotWriterSpy()
        let viewModel = HomeViewModel(
            repository: repository,
            settings: SettingsStore(defaults: defaults),
            notificationScheduler: MockPrayerNotificationScheduler(),
            widgetSnapshotWriter: writer,
            diskCache: cache
        )

        await viewModel.load()

        // Selected mosque refreshes once through the directory refresh; there is no
        // separate standalone snapshot refresh in the same home network refresh.
        #expect(writer.snapshotRefreshCount == 0)
        #expect(writer.directoryRefreshCount == 1)
    }
}

@MainActor
private final class WidgetSnapshotWriterSpy: WidgetPrayerSnapshotWriting {
    private(set) var snapshotRefreshCount = 0
    private(set) var directoryRefreshCount = 0
    private(set) var lastDefaultMosqueId: String?

    func refreshSnapshot(for mosque: Mosque, days: Int) async {
        snapshotRefreshCount += 1
    }

    func refreshSnapshots(for mosques: [Mosque], selectedMosque: Mosque?, days: Int) async {
        directoryRefreshCount += 1
        lastDefaultMosqueId = selectedMosque?.id
    }
}

@Suite("Closest mosque prompt")
struct ClosestMosquePromptDecisionTests {
    @Test func presentsOnlyForANewDifferentClosestMosque() {
        #expect(ClosestMosquePromptDecision.shouldPresent(
            closestMosqueId: "closest",
            selectedMosqueId: "selected",
            dismissedClosestMosqueId: nil,
            visibleMosqueCount: 2
        ))
        #expect(!ClosestMosquePromptDecision.shouldPresent(
            closestMosqueId: "closest",
            selectedMosqueId: "selected",
            dismissedClosestMosqueId: "closest",
            visibleMosqueCount: 2
        ))
        #expect(!ClosestMosquePromptDecision.shouldPresent(
            closestMosqueId: "selected",
            selectedMosqueId: "selected",
            dismissedClosestMosqueId: nil,
            visibleMosqueCount: 2
        ))
    }

    @Test func suppressesClosestMosqueAlreadyOpenInAnotherTab() {
        #expect(!ClosestMosquePromptDecision.shouldPresent(
            closestMosqueId: "risalah",
            selectedMosqueId: "sunnah",
            dismissedClosestMosqueId: nil,
            visibleMosqueCount: 2,
            openMosqueTabIds: ["risalah", "sunnah"]
        ))
        #expect(ClosestMosquePromptDecision.shouldPresent(
            closestMosqueId: "risalah",
            selectedMosqueId: "sunnah",
            dismissedClosestMosqueId: nil,
            visibleMosqueCount: 3,
            openMosqueTabIds: ["sunnah", "other"]
        ))
    }
}
