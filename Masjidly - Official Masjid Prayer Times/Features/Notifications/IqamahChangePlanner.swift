import Foundation

/// A local alert sent 15 minutes after today's iqamah when tomorrow's published iqamah for the same prayer differs.
struct IqamahChangeAlert: Equatable, Sendable {
    let prayerKey: String
    /// Mosque-local ISO date the alert is anchored to (the day whose iqamah has just passed).
    let baseISO: String
    /// Mosque-local ISO date on which the new iqamah applies.
    let changeISO: String
    /// `HH:mm`
    let oldTime: String
    /// `HH:mm`
    let newTime: String
    let fireDate: Date
    /// True when the alert fires after midnight, i.e. already on the changed day.
    let firesOnChangeDay: Bool

    func identifier(mosqueSlug: String) -> String {
        "\(IqamahChangePlanner.identifierPrefix)\(mosqueSlug).\(changeISO).\(prayerKey)"
    }
}

/// Decides which iqamah changes deserve a day-before alert. Pure and platform-neutral so it mirrors the Kotlin planner.
enum IqamahChangePlanner {
    /// Own namespace so cancelling regular prayer notifications (`masjidly.prayer.`) never touches change alerts.
    static let identifierPrefix = "masjidly.iqamahchange."
    static let delayAfterIqamahMinutes = 15
    /// Days of "today vs tomorrow" comparisons scheduled ahead.
    static let horizonDays = 14
    /// Keeps change alerts inside the shared iOS 64-pending-notification budget.
    static let maxPendingAlerts = 10
    static let prayerKeys = ["fajr", "dhuhr", "asr", "maghrib", "isha"]

    struct ResolvedIqamah: Equatable, Sendable {
        let minutes: Int
        /// Adhan minutes the iqamah is derived from, used to tell routine drift from a real change.
        let anchorMinutes: Int?

        var time: String { PrayerTimesEngine.minutesToTime(minutes) }
    }

    typealias ResolvedDay = [String: ResolvedIqamah]

    struct Day {
        let iso: String
        /// Start of the mosque-local day.
        let start: Date
        let resolved: ResolvedDay?
    }

    /// Strict `H:mm` / `HH:mm` clock. Text such as "After Maghrib" or "Various" is not a numeric time.
    static func clockMinutes(_ value: String) -> Int? {
        let trimmed = value.trimmingCharacters(in: .whitespacesAndNewlines)
        let parts = trimmed.split(separator: ":", omittingEmptySubsequences: false)
        guard parts.count == 2,
              parts[0].count >= 1, parts[0].count <= 2, parts[1].count == 2,
              let h = Int(parts[0]), let m = Int(parts[1]),
              h >= 0, h < 24, m >= 0, m < 60 else { return nil }
        return h * 60 + m
    }

    /// Resolves each prayer's iqamah the way Home shows it. Friday has no Dhuhr entry (Jummah is a different prayer).
    static func resolveDay(
        date: Date,
        isFriday: Bool,
        slug: String,
        monthly: MonthPrayerData?,
        ramadan: RamadanPrayerData?,
        asrPreference: AsrIqamahPreference
    ) -> ResolvedDay? {
        guard let displayed = try? PrayerTimesEngine.resolvePrayerTimes(
            on: date, monthly: monthly, ramadan: ramadan, asrTimingPreference: asrPreference),
            let iq = try? PrayerTimesEngine.resolveIqamahTimes(on: date, monthly: monthly, ramadan: ramadan)
        else { return nil }

        var out: ResolvedDay = [:]
        func put(_ key: String, resolved: String, anchor: String) {
            guard let minutes = clockMinutes(resolved) else { return }
            out[key] = ResolvedIqamah(
                minutes: minutes,
                anchorMinutes: clockMinutes(anchor))
        }

        put("fajr",
            resolved: PrayerTimesEngine.getIqamahTime(prayer: "fajr", adhanTime: displayed.fajr, iqamahTimes: iq),
            anchor: displayed.fajr)

        if !isFriday {
            put("dhuhr",
                resolved: PrayerTimesEngine.getIqamahTime(prayer: "dhuhr", adhanTime: displayed.dhuhr, iqamahTimes: iq),
                anchor: displayed.dhuhr)
        }

        put("asr",
            resolved: PrayerTimesEngine.selectAsrIqamahTime(iq.asr, adhanTime: displayed.asr, preference: asrPreference),
            anchor: displayed.asr)

        put("maghrib",
            resolved: PrayerTimesEngine.getDisplayIqamah(
                prayer: "maghrib", adhanTime: displayed.maghrib, iqamahTimes: iq,
                mosqueSlug: slug, date: date, maghribAdhan: displayed.maghrib),
            anchor: displayed.maghrib)

        put("isha",
            resolved: PrayerTimesEngine.resolveIshaIqamahForDisplay(
                slug: slug, date: date, ishaAdhan: displayed.isha, iqamahTimes: iq, maghribAdhan: displayed.maghrib),
            anchor: displayed.isha)

        return out
    }

    /// Sunset-driven movement is not a change: the iqamah delay relative to its adhan anchor stayed the same.
    private static func isRoutineDrift(key: String, today: ResolvedIqamah, tomorrow: ResolvedIqamah) -> Bool {
        guard key == "maghrib", let todayAnchor = today.anchorMinutes,
              let tomorrowAnchor = tomorrow.anchorMinutes else { return false }
        return today.minutes - todayAnchor == tomorrow.minutes - tomorrowAnchor
    }

    /// `days` must be consecutive mosque-local calendar days starting today. Alerts are sorted by fire time.
    static func alerts(days: [Day], calendar: Calendar, now: Date) -> [IqamahChangeAlert] {
        guard days.count >= 2 else { return [] }
        var result: [IqamahChangeAlert] = []
        for index in 0..<(days.count - 1) {
            let today = days[index]
            let tomorrow = days[index + 1]
            guard let todayTimes = today.resolved, let tomorrowTimes = tomorrow.resolved else { continue }
            for key in prayerKeys {
                guard let old = todayTimes[key], let new = tomorrowTimes[key], old.minutes != new.minutes else { continue }
                if isRoutineDrift(key: key, today: old, tomorrow: new) { continue }
                guard let iqamahDate = calendar.date(
                        bySettingHour: old.minutes / 60, minute: old.minutes % 60, second: 0, of: today.start),
                      let fire = calendar.date(byAdding: .minute, value: delayAfterIqamahMinutes, to: iqamahDate),
                      fire > now else { continue }
                result.append(IqamahChangeAlert(
                    prayerKey: key,
                    baseISO: today.iso,
                    changeISO: tomorrow.iso,
                    oldTime: old.time,
                    newTime: new.time,
                    fireDate: fire,
                    firesOnChangeDay: calendar.isDate(fire, inSameDayAs: tomorrow.start)))
            }
        }
        return result.sorted {
            if $0.fireDate != $1.fireDate { return $0.fireDate < $1.fireDate }
            return $0.prayerKey < $1.prayerKey
        }
    }
}
