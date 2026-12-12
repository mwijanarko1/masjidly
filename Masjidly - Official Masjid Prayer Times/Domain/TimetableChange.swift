import Foundation

enum TimetableChangeKind: String, Codable, CaseIterable, Sendable {
    case adhan
    case iqamah
}

enum TimetableChangePrayer: String, Codable, CaseIterable, Sendable {
    case fajr, sunrise, dhuhr, jummah, asr, maghrib, isha

    /// Canonical English name used by `PrayerLocalization`.
    var canonicalEnglish: String {
        switch self {
        case .fajr: "Fajr"
        case .sunrise: "Sunrise"
        case .dhuhr: "Dhuhr"
        case .jummah: "Jummah"
        case .asr: "Asr"
        case .maghrib: "Maghrib"
        case .isha: "Isha"
        }
    }
}

/// One prayer time that differs between what Home last showed and the newly fetched timetable.
/// `oldTime` and `newTime` are the raw values Home resolves (`HH:mm`, or text such as "After Maghrib").
struct TimetableChange: Codable, Equatable, Hashable, Identifiable, Sendable {
    /// ISO `yyyy-MM-dd` calendar date.
    let date: String
    let prayer: TimetableChangePrayer
    let kind: TimetableChangeKind
    let oldTime: String
    let newTime: String

    var id: String { "\(date)|\(prayer.rawValue)|\(kind.rawValue)" }
}

struct TimetableChangeNotice: Equatable, Sendable {
    let mosqueSlug: String
    let changes: [TimetableChange]
}

/// Consecutive dates that share exactly the same set of changes, shown as one block in the modal.
struct TimetableChangeGroup: Equatable, Identifiable, Sendable {
    let startDate: String
    let endDate: String
    let changes: [TimetableChange]

    var id: String { "\(startDate)|\(endDate)" }
}

/// What Home last accepted for one mosque, kept apart from the shared prayer cache.
/// Compare and widgets rewrite the shared cache, so it cannot be the only baseline for a diff.
struct TimetableSeenState: Codable, Equatable, Sendable {
    /// `yyyy-MM` -> ISO date -> field key -> resolved time.
    var months: [String: [String: [String: String]]] = [:]
    var pending: [TimetableChange] = []
    /// Asr times depend on this preference, so a change resets the baseline instead of reading as a timetable change.
    var asrPreference: AsrIqamahPreference?
}

enum TimetableChangeDetector {
    private static func fieldKey(_ kind: TimetableChangeKind, _ prayer: TimetableChangePrayer) -> String {
        "\(kind.rawValue).\(prayer.rawValue)"
    }

    private static func parseFieldKey(_ key: String) -> (TimetableChangeKind, TimetableChangePrayer)? {
        let parts = key.split(separator: ".").map(String.init)
        guard parts.count == 2,
              let kind = TimetableChangeKind(rawValue: parts[0]),
              let prayer = TimetableChangePrayer(rawValue: parts[1]) else { return nil }
        return (kind, prayer)
    }

    /// Baselines are kept per Ramadan context. Home loads Ramadan data for one date at a time, so the same
    /// month can resolve with or without it; comparing across that switch would read as a timetable change.
    static func monthKey(year: Int, month: Int, ramadanStart: String?) -> String {
        String(format: "%04d-%02d|%@", year, month, ramadanStart ?? "-")
    }

    /// Today's ISO date in the mosque timezone, falling back to the engine's Sheffield convention.
    static func todayISO(timeZoneIdentifier: String?, now: Date = Date()) -> String {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = timeZoneIdentifier.flatMap(TimeZone.init(identifier:)) ?? PrayerTimesEngine.sheffieldTimeZone
        let c = cal.dateComponents([.year, .month, .day], from: now)
        return PrayerTimesEngine.isoDateString(year: c.year ?? 0, month: c.month ?? 0, day: c.day ?? 0)
    }

    /// Resolves each day of the month the way Home shows it (Ramadan rows, Friday Jummah, special Isha rules).
    static func snapshot(
        monthly: MonthPrayerData?,
        ramadan: RamadanPrayerData?,
        year: Int,
        month: Int,
        mosqueSlug: String,
        asrPreference: AsrIqamahPreference
    ) -> [String: [String: String]] {
        guard monthly != nil || ramadan != nil else { return [:] }
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(secondsFromGMT: 0)!
        var sheffield = Calendar(identifier: .gregorian)
        sheffield.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let first = PrayerTimesEngine.sheffieldNoonUTC(year: year, month: month, day: 1)
        let dayCount = utc.range(of: .day, in: .month, for: first)?.count ?? 0

        guard dayCount > 0 else { return [:] }

        var result: [String: [String: String]] = [:]
        for day in 1...dayCount {
            let date = PrayerTimesEngine.sheffieldNoonUTC(year: year, month: month, day: day)
            guard let adhan = try? PrayerTimesEngine.resolvePrayerTimes(
                on: date, monthly: monthly, ramadan: ramadan, asrTimingPreference: asrPreference
            ) else { continue }
            var values: [String: String] = [:]
            func put(_ kind: TimetableChangeKind, _ prayer: TimetableChangePrayer, _ raw: String) {
                let value = raw.trimmingCharacters(in: .whitespacesAndNewlines)
                if !value.isEmpty { values[fieldKey(kind, prayer)] = value }
            }
            put(.adhan, .fajr, adhan.fajr)
            put(.adhan, .sunrise, adhan.sunrise)
            put(.adhan, .dhuhr, adhan.dhuhr)
            put(.adhan, .asr, adhan.asr)
            put(.adhan, .maghrib, adhan.maghrib)
            put(.adhan, .isha, adhan.isha)

            if let iq = try? PrayerTimesEngine.resolveIqamahTimes(on: date, monthly: monthly, ramadan: ramadan) {
                put(.iqamah, .fajr, PrayerTimesEngine.getIqamahTime(prayer: "fajr", adhanTime: adhan.fajr, iqamahTimes: iq))
                if sheffield.component(.weekday, from: date) == 6 {
                    let slots = PrayerTimesEngine.splitJummahIqamahTimes(iq.jummah)
                    put(.iqamah, .jummah, slots.isEmpty ? adhan.dhuhr : slots.joined(separator: ", "))
                } else {
                    put(.iqamah, .dhuhr, PrayerTimesEngine.getDisplayIqamah(
                        prayer: "dhuhr", adhanTime: adhan.dhuhr, iqamahTimes: iq,
                        mosqueSlug: mosqueSlug, date: date, maghribAdhan: adhan.maghrib))
                }
                put(.iqamah, .asr, PrayerTimesEngine.selectAsrIqamahTime(iq.asr, adhanTime: adhan.asr, preference: asrPreference))
                put(.iqamah, .maghrib, PrayerTimesEngine.getDisplayIqamah(
                    prayer: "maghrib", adhanTime: adhan.maghrib, iqamahTimes: iq,
                    mosqueSlug: mosqueSlug, date: date, maghribAdhan: adhan.maghrib))
                put(.iqamah, .isha, PrayerTimesEngine.resolveIshaIqamahForDisplay(
                    slug: mosqueSlug, date: date, ishaAdhan: adhan.isha, iqamahTimes: iq, maghribAdhan: adhan.maghrib))
            }
            result[adhan.date] = values
        }
        return result
    }

    /// Keeps only today and later; past dates never produce a notice.
    static func upcoming(_ snapshot: [String: [String: String]], from today: String) -> [String: [String: String]] {
        snapshot.filter { $0.key >= today }
    }

    private static func sameTime(_ a: String, _ b: String) -> Bool {
        if a == b { return true }
        if a.contains(",") || b.contains(",") { return false }
        if let x = PrayerTimesEngine.timeToMinutes(a), let y = PrayerTimesEngine.timeToMinutes(b) { return x == y }
        return false
    }

    /// Values that differ on dates both snapshots know, from `today` on.
    static func changes(
        old: [String: [String: String]],
        new: [String: [String: String]],
        from today: String
    ) -> [TimetableChange] {
        var result: [TimetableChange] = []
        for (date, newDay) in new where date >= today {
            guard let oldDay = old[date] else { continue }
            for (key, newValue) in newDay {
                guard let oldValue = oldDay[key], !sameTime(oldValue, newValue),
                      let (kind, prayer) = parseFieldKey(key) else { continue }
                result.append(TimetableChange(date: date, prayer: prayer, kind: kind, oldTime: oldValue, newTime: newValue))
            }
        }
        return sorted(result)
    }

    /// Folds newly found changes into unacknowledged ones. The oldest seen value stays as `oldTime`; a change that reverts disappears.
    static func merge(pending: [TimetableChange], with fresh: [TimetableChange], from today: String) -> [TimetableChange] {
        var byId: [String: TimetableChange] = [:]
        for change in pending where change.date >= today { byId[change.id] = change }
        for change in fresh where change.date >= today {
            if let existing = byId[change.id] {
                if sameTime(existing.oldTime, change.newTime) {
                    byId[change.id] = nil
                } else {
                    byId[change.id] = TimetableChange(
                        date: change.date, prayer: change.prayer, kind: change.kind,
                        oldTime: existing.oldTime, newTime: change.newTime)
                }
            } else {
                byId[change.id] = change
            }
        }
        return sorted(Array(byId.values))
    }

    static func sorted(_ changes: [TimetableChange]) -> [TimetableChange] {
        let prayerOrder = Dictionary(uniqueKeysWithValues: TimetableChangePrayer.allCases.enumerated().map { ($1, $0) })
        return changes.sorted {
            if $0.date != $1.date { return $0.date < $1.date }
            let a = prayerOrder[$0.prayer] ?? 0, b = prayerOrder[$1.prayer] ?? 0
            if a != b { return a < b }
            return $0.kind == .adhan && $1.kind == .iqamah
        }
    }

    /// Merges runs of consecutive dates that carry identical changes so a monthly iqamah change reads as one block.
    static func groups(for changes: [TimetableChange]) -> [TimetableChangeGroup] {
        var utc = Calendar(identifier: .gregorian)
        utc.timeZone = TimeZone(secondsFromGMT: 0)!
        func next(_ iso: String) -> String? {
            let p = iso.split(separator: "-").compactMap { Int($0) }
            guard p.count == 3,
                  let d = utc.date(from: DateComponents(year: p[0], month: p[1], day: p[2], hour: 12)),
                  let n = utc.date(byAdding: .day, value: 1, to: d) else { return nil }
            let c = utc.dateComponents([.year, .month, .day], from: n)
            return PrayerTimesEngine.isoDateString(year: c.year ?? 0, month: c.month ?? 0, day: c.day ?? 0)
        }
        func signature(_ day: [TimetableChange]) -> String {
            day.map { "\($0.prayer.rawValue)|\($0.kind.rawValue)|\($0.oldTime)|\($0.newTime)" }.joined(separator: ";")
        }
        let byDate = Dictionary(grouping: sorted(changes), by: \.date)
        var groups: [TimetableChangeGroup] = []
        var runStart: String?
        var runEnd: String?
        var runSignature: String?
        var runChanges: [TimetableChange] = []
        func flush() {
            if let s = runStart, let e = runEnd { groups.append(TimetableChangeGroup(startDate: s, endDate: e, changes: runChanges)) }
        }
        for date in byDate.keys.sorted() {
            let day = byDate[date] ?? []
            let sig = signature(day)
            if let end = runEnd, runSignature == sig, next(end) == date {
                runEnd = date
            } else {
                flush()
                runStart = date
                runEnd = date
                runSignature = sig
                runChanges = day
            }
        }
        flush()
        return groups
    }
}
