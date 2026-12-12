import Foundation
import UserNotifications

protocol PrayerNotificationCenter: AnyObject {
    func prayerNotificationAuthorizationStatus() async -> UNAuthorizationStatus
    func requestPrayerNotificationAuthorization() async throws -> Bool
    func pendingPrayerNotificationRequests() async -> [UNNotificationRequest]
    func removePendingPrayerNotificationRequests(withIdentifiers identifiers: [String])
    func addPrayerNotificationRequest(_ request: UNNotificationRequest) async throws
}

extension UNUserNotificationCenter: PrayerNotificationCenter {
    func prayerNotificationAuthorizationStatus() async -> UNAuthorizationStatus {
        await notificationSettings().authorizationStatus
    }

    func requestPrayerNotificationAuthorization() async throws -> Bool {
        try await requestAuthorization(options: [.alert, .sound])
    }

    func pendingPrayerNotificationRequests() async -> [UNNotificationRequest] {
        await pendingNotificationRequests()
    }

    func removePendingPrayerNotificationRequests(withIdentifiers identifiers: [String]) {
        removePendingNotificationRequests(withIdentifiers: identifiers)
    }

    func addPrayerNotificationRequest(_ request: UNNotificationRequest) async throws {
        try await add(request)
    }
}

private actor PrayerNotificationRunLock {
    private var locked = false
    private var waiters: [CheckedContinuation<Void, Never>] = []

    func run<T>(_ operation: () async throws -> T) async rethrows -> T {
        await acquire()
        defer { release() }
        return try await operation()
    }

    private func acquire() async {
        if !locked {
            locked = true
            return
        }
        await withCheckedContinuation { waiters.append($0) }
    }

    private func release() {
        if waiters.isEmpty {
            locked = false
        } else {
            waiters.removeFirst().resume()
        }
    }
}

private actor PrayerNotificationRunGate {
    private var generation = 0

    func next() -> Int {
        generation += 1
        return generation
    }

    func invalidate() {
        generation += 1
    }

    func isCurrent(_ value: Int) -> Bool {
        generation == value
    }
}

/// Synchronous ticket counter: the newest iqamah-change request wins and older queued or in-flight ones stop early.
private final class IqamahChangeTicketGate: @unchecked Sendable {
    private let lock = NSLock()
    private var latest = 0

    func claim() -> Int {
        lock.lock()
        defer { lock.unlock() }
        latest += 1
        return latest
    }

    func isLatest(_ ticket: Int) -> Bool {
        lock.lock()
        defer { lock.unlock() }
        return latest == ticket
    }
}

final class PrayerNotificationScheduler: PrayerNotificationScheduling {
    private let repository: any PrayerRepository
    private let diskCache: PrayerTimesDiskCache?
    private let center: any PrayerNotificationCenter
    private let runLock = PrayerNotificationRunLock()
    private let runGate = PrayerNotificationRunGate()
    private let changeAlertTickets = IqamahChangeTicketGate()
    /// iOS keeps at most 64 pending local notifications; stop submitting beyond that in deterministic loop order.
    private var prayerNotificationAddBudget: Int = 0

    init(repository: any PrayerRepository, center: any PrayerNotificationCenter = UNUserNotificationCenter.current(), diskCache: PrayerTimesDiskCache? = nil) {
        self.repository = repository
        self.center = center
        self.diskCache = diskCache
    }

    func requestAuthorizationIfNeeded() async throws -> Bool {
        let authorizationStatus = await center.prayerNotificationAuthorizationStatus()
        switch authorizationStatus {
        case .authorized, .provisional, .ephemeral:
            return true
        case .denied:
            return false
        case .notDetermined:
            return try await center.requestPrayerNotificationAuthorization()
        @unknown default:
            return false
        }
    }

    func cancelAllPrayerNotifications() async {
        await runLock.run {
            await runGate.invalidate()
            await cancelAllPrayerNotificationsForCurrentRun()
        }
    }

    private func cancelAllPrayerNotificationsForCurrentRun() async {
        let pending = await center.pendingPrayerNotificationRequests()
        let ids = pending.map(\.identifier).filter { $0.hasPrefix("masjidly.prayer.") }
        center.removePendingPrayerNotificationRequests(withIdentifiers: ids)
    }

    func rescheduleUpcomingPrayerNotifications(
        mosque: Mosque,
        days: Int,
        settings: NotificationSettings,
        locale: Locale,
        asrIqamahPreference: AsrIqamahPreference
    ) async throws {
        try await runLock.run {
            try await rescheduleUpcomingPrayerNotificationsForCurrentRun(
                mosque: mosque,
                days: days,
                settings: settings,
                locale: locale,
                asrIqamahPreference: asrIqamahPreference
            )
        }
    }

    private func rescheduleUpcomingPrayerNotificationsForCurrentRun(
        mosque: Mosque,
        days: Int,
        settings: NotificationSettings,
        locale: Locale,
        asrIqamahPreference: AsrIqamahPreference
    ) async throws {
        let generation = await runGate.next()
        await cancelAllPrayerNotificationsForCurrentRun()
        guard settings.masterEnabled else { return }
        let granted = try await requestAuthorizationIfNeeded()
        guard granted, await runGate.isCurrent(generation) else { return }

        let pendingChangeAlerts = await center.pendingPrayerNotificationRequests()
            .filter { $0.identifier.hasPrefix(IqamahChangePlanner.identifierPrefix) }
            .count
        prayerNotificationAddBudget = max(0, 64 - pendingChangeAlerts)

        let slug = mosque.slug
        let mosqueName = mosque.name
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let baseDay = cal.startOfDay(for: Date())
        var monthlyCache: [String: MonthPrayerData?] = [:]

        for offset in 0..<max(1, days) {
            guard let dayDate = cal.date(byAdding: .day, value: offset, to: baseDay) else { continue }
            let comps = PrayerTimesEngine.getDateInSheffield(dayDate)
            let iso = PrayerTimesEngine.isoDateString(year: comps.year, month: comps.month, day: comps.day)
            guard let monthName = MonthName.from(monthNumber: comps.month) else { continue }

            let monthly: MonthPrayerData?
            let monthKey = "\(slug)-\(comps.year)-\(monthName.rawValue)"
            if let cached = monthlyCache[monthKey] {
                monthly = cached
            } else {
                let fetched: MonthPrayerData?
                if let cached = diskCache?.loadMonthly(slug: slug, month: monthName.rawValue, year: comps.year) {
                    fetched = cached
                } else {
                    fetched = try await repository.getMonthlyPrayerTimes(mosqueSlug: slug, month: monthName, year: comps.year)
                    if let fetched { try? diskCache?.saveMonthly(slug: slug, month: monthName.rawValue, year: comps.year, data: fetched) }
                }
                monthlyCache.updateValue(fetched, forKey: monthKey)
                monthly = fetched
            }
            let ramadan: RamadanPrayerData?
            if let cached = diskCache?.loadRamadan(slug: slug, date: iso) {
                ramadan = cached
            } else {
                ramadan = try await repository.getRamadanTimetable(mosqueSlug: slug, date: iso)
                if let ramadan { try? diskCache?.saveRamadan(slug: slug, date: iso, data: ramadan) }
            }

            let displayed: DailyPrayerTimes
            do {
                displayed = try PrayerTimesEngine.resolvePrayerTimes(on: dayDate, monthly: monthly, ramadan: ramadan, asrTimingPreference: asrIqamahPreference)
            } catch {
                continue
            }
            let iq = try? PrayerTimesEngine.resolveIqamahTimes(on: dayDate, monthly: monthly, ramadan: ramadan)

            let weekday = cal.component(.weekday, from: dayDate)
            let isFriday = weekday == 6

            try await scheduleAdhanIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).fajr.adhan",
                reminderId: "masjidly.prayer.\(slug).\(iso).fajr.adhan_reminder",
                prayerKey: "fajr",
                time: displayed.fajr,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )
            let fajrIq = iq.map { PrayerTimesEngine.getIqamahTime(prayer: "fajr", adhanTime: displayed.fajr, iqamahTimes: $0) }
            try await scheduleIqamahIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).fajr.iqamah",
                reminderId: "masjidly.prayer.\(slug).\(iso).fajr.iqamah_reminder",
                prayerKey: "fajr",
                time: fajrIq,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )

            let dhuhrTime = displayed.dhuhr
            try await scheduleAdhanIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).dhuhr.adhan",
                reminderId: "masjidly.prayer.\(slug).\(iso).dhuhr.adhan_reminder",
                prayerKey: "dhuhr",
                time: dhuhrTime,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )
            let iqLabel = iq.map { isFriday ? $0.jummah : PrayerTimesEngine.getIqamahTime(prayer: "dhuhr", adhanTime: dhuhrTime, iqamahTimes: $0) }
            try await scheduleIqamahIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).\(isFriday ? "jummah" : "dhuhr").iqamah",
                reminderId: "masjidly.prayer.\(slug).\(iso).\(isFriday ? "jummah" : "dhuhr").iqamah_reminder",
                prayerKey: "dhuhr",
                time: iqLabel,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )

            try await scheduleAdhanIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).asr.adhan",
                reminderId: "masjidly.prayer.\(slug).\(iso).asr.adhan_reminder",
                prayerKey: "asr",
                time: displayed.asr,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )
            let asrIq = iq.map { PrayerTimesEngine.selectAsrIqamahTime($0.asr, adhanTime: displayed.asr, preference: asrIqamahPreference) }
            try await scheduleIqamahIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).asr.iqamah",
                reminderId: "masjidly.prayer.\(slug).\(iso).asr.iqamah_reminder",
                prayerKey: "asr",
                time: asrIq,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )

            try await scheduleAdhanIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).maghrib.adhan",
                reminderId: "masjidly.prayer.\(slug).\(iso).maghrib.adhan_reminder",
                prayerKey: "maghrib",
                time: displayed.maghrib,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )
            let maghribIq = iq.map { PrayerTimesEngine.getIqamahTime(prayer: "maghrib", adhanTime: displayed.maghrib, iqamahTimes: $0) }
            try await scheduleIqamahIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).maghrib.iqamah",
                reminderId: "masjidly.prayer.\(slug).\(iso).maghrib.iqamah_reminder",
                prayerKey: "maghrib",
                time: maghribIq,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )

            try await scheduleAdhanIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).isha.adhan",
                reminderId: "masjidly.prayer.\(slug).\(iso).isha.adhan_reminder",
                prayerKey: "isha",
                time: displayed.isha,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )
            let ishaIq = iq.map {
                PrayerTimesEngine.resolveIshaIqamahForDisplay(
                    slug: slug,
                    date: cal.startOfDay(for: dayDate),
                    ishaAdhan: displayed.isha,
                    iqamahTimes: $0,
                    maghribAdhan: displayed.maghrib
                )
            }
            try await scheduleIqamahIfEnabled(
                settings: settings,
                mosqueSlug: slug,
                mosqueName: mosqueName,
                iso: iso,
                id: "masjidly.prayer.\(slug).\(iso).isha.iqamah",
                reminderId: "masjidly.prayer.\(slug).\(iso).isha.iqamah_reminder",
                prayerKey: "isha",
                time: ishaIq,
                isFriday: isFriday,
                civilDay: dayDate,
                locale: locale,
                generation: generation
            )
        }
    }

    /// Returns `true` if the given prayerKey's adhan flag is enabled in settings.
    private func isAdhanForPrayerEnabled(prayerKey: String, settings: NotificationSettings) -> Bool {
        switch prayerKey {
        case "fajr":    return settings.adhanFajr
        case "dhuhr":   return settings.adhanDhuhrJummah
        case "asr":     return settings.adhanAsr
        case "maghrib": return settings.adhanMaghrib
        case "isha":    return settings.adhanIsha
        default:         return true
        }
    }

    /// Returns `true` if the given prayerKey's iqamah flag is enabled in settings.
    private func isIqamahForPrayerEnabled(prayerKey: String, settings: NotificationSettings) -> Bool {
        switch prayerKey {
        case "fajr":    return settings.iqamahFajr
        case "dhuhr":   return settings.iqamahDhuhrJummah
        case "asr":     return settings.iqamahAsr
        case "maghrib": return settings.iqamahMaghrib
        case "isha":    return settings.iqamahIsha
        default:         return true
        }
    }

    // MARK: - Scheduling helpers

    private func scheduleAdhanIfEnabled(
        settings: NotificationSettings,
        mosqueSlug: String,
        mosqueName: String,
        iso: String,
        id: String,
        reminderId: String,
        prayerKey: String,
        time: String,
        isFriday: Bool,
        civilDay: Date,
        locale: Locale,
        generation: Int
    ) async throws {
        guard isAdhanForPrayerEnabled(prayerKey: prayerKey, settings: settings) else { return }
        if settings.adhanEnabled {
            let copy = PrayerNotificationContent.adhanCopy(
                prayerKey: prayerKey,
                isFriday: isFriday,
                mosqueName: mosqueName,
                locale: locale
            )
            let info = Self.adhanUserInfo(prayerKey: prayerKey, mosqueSlug: mosqueSlug, iso: iso)
            try await scheduleIfNeeded(
                id: id,
                title: copy.title,
                body: copy.body,
                civilDay: civilDay,
                hhmm: time,
                categoryIdentifier: PrayerNotificationContent.CategoryID.adhan,
                sound: PrayerNotificationContent.sound(for: settings, channel: .adhan),
                userInfo: info,
                generation: generation
            )
        }
        guard let minutes = settings.preAdhanReminderMinutes, minutes > 0 else { return }
        try await scheduleReminderIfNeeded(
            settings: settings,
            id: reminderId,
            mosqueSlug: mosqueSlug,
            mosqueName: mosqueName,
            iso: iso,
            prayerKey: prayerKey,
            kind: .beforeAdhan,
            minutesBefore: minutes,
            isFriday: isFriday,
            civilDay: civilDay,
            hhmm: time,
            locale: locale,
            generation: generation
        )
    }

    private func scheduleIqamahIfEnabled(
        settings: NotificationSettings,
        mosqueSlug: String,
        mosqueName: String,
        iso: String,
        id: String,
        reminderId: String,
        prayerKey: String,
        time: String?,
        isFriday: Bool,
        civilDay: Date,
        locale: Locale,
        generation: Int
    ) async throws {
        guard let time, isIqamahForPrayerEnabled(prayerKey: prayerKey, settings: settings) else { return }
        if settings.iqamahEnabled {
            let copy = PrayerNotificationContent.iqamahCopy(
                prayerKey: prayerKey,
                isFriday: isFriday,
                mosqueName: mosqueName,
                locale: locale
            )
            let info = Self.iqamahUserInfo(prayerKey: prayerKey, mosqueSlug: mosqueSlug, iso: iso)
            try await scheduleIfNeeded(
                id: id,
                title: copy.title,
                body: copy.body,
                civilDay: civilDay,
                hhmm: time,
                categoryIdentifier: PrayerNotificationContent.CategoryID.iqamah,
                sound: PrayerNotificationContent.sound(for: settings, channel: .iqamah),
                userInfo: info,
                generation: generation
            )
        }
        guard let minutes = settings.preIqamahReminderMinutes, minutes > 0 else { return }
        try await scheduleReminderIfNeeded(
            settings: settings,
            id: reminderId,
            mosqueSlug: mosqueSlug,
            mosqueName: mosqueName,
            iso: iso,
            prayerKey: prayerKey,
            kind: .beforeIqamah,
            minutesBefore: minutes,
            isFriday: isFriday,
            civilDay: civilDay,
            hhmm: time,
            locale: locale,
            generation: generation
        )
    }

    private enum ReminderKind {
        case beforeAdhan
        case beforeIqamah
    }

    private func scheduleReminderIfNeeded(
        settings: NotificationSettings,
        id: String,
        mosqueSlug: String,
        mosqueName: String,
        iso: String,
        prayerKey: String,
        kind: ReminderKind,
        minutesBefore: Int,
        isFriday: Bool,
        civilDay: Date,
        hhmm: String,
        locale: Locale,
        generation: Int
    ) async throws {
        guard let targetDate = triggerDate(civilDay: civilDay, hhmm: hhmm) else { return }
        var calMinus = Calendar(identifier: .gregorian)
        calMinus.timeZone = PrayerTimesEngine.sheffieldTimeZone
        guard let fire = calMinus.date(byAdding: .minute, value: -minutesBefore, to: targetDate),
              fire > Date()
        else { return }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let c = cal.dateComponents([.year, .month, .day, .hour, .minute], from: fire)

        let title: String
        let body: String
        let payloadKind: PrayerNotificationContent.PayloadKind
        switch kind {
        case .beforeAdhan:
            let copy = PrayerNotificationContent.beforeAdhanReminderCopy(
                prayerKey: prayerKey,
                isFriday: isFriday,
                minutes: minutesBefore,
                mosqueName: mosqueName,
                locale: locale
            )
            title = copy.title
            body = copy.body
            payloadKind = .reminderBeforeAdhan
        case .beforeIqamah:
            let copy = PrayerNotificationContent.beforeIqamahReminderCopy(
                prayerKey: prayerKey,
                isFriday: isFriday,
                minutes: minutesBefore,
                mosqueName: mosqueName,
                locale: locale
            )
            title = copy.title
            body = copy.body
            payloadKind = .reminderBeforeIqamah
        }

        let notificationSound = UNNotificationSound.default

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = notificationSound
        content.categoryIdentifier = PrayerNotificationContent.CategoryID.reminder
        content.userInfo = Self.reminderUserInfo(
            kind: payloadKind,
            prayerKey: prayerKey,
            mosqueSlug: mosqueSlug,
            iso: iso,
            minutes: minutesBefore
        )

        let trigger = UNCalendarNotificationTrigger(dateMatching: c, repeats: false)
        let request = UNNotificationRequest(identifier: id, content: content, trigger: trigger)
        guard prayerNotificationAddBudget > 0, await runGate.isCurrent(generation) else { return }
        prayerNotificationAddBudget -= 1
        try await center.addPrayerNotificationRequest(request)
        if !(await runGate.isCurrent(generation)) {
            center.removePendingPrayerNotificationRequests(withIdentifiers: [id])
        }
    }

    private func scheduleIfNeeded(
        id: String,
        title: String,
        body: String,
        civilDay: Date,
        hhmm: String,
        categoryIdentifier: String,
        sound: UNNotificationSound,
        userInfo: [AnyHashable: Any],
        generation: Int
    ) async throws {
        guard let fire = triggerDate(civilDay: civilDay, hhmm: hhmm), fire > Date() else { return }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let c = cal.dateComponents([.year, .month, .day, .hour, .minute], from: fire)
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = sound
        content.categoryIdentifier = categoryIdentifier
        content.userInfo = userInfo
        let trigger = UNCalendarNotificationTrigger(dateMatching: c, repeats: false)
        let request = UNNotificationRequest(identifier: id, content: content, trigger: trigger)
        guard prayerNotificationAddBudget > 0, await runGate.isCurrent(generation) else { return }
        prayerNotificationAddBudget -= 1
        try await center.addPrayerNotificationRequest(request)
        if !(await runGate.isCurrent(generation)) {
            center.removePendingPrayerNotificationRequests(withIdentifiers: [id])
        }
    }

    private static func adhanUserInfo(prayerKey: String, mosqueSlug: String, iso: String) -> [AnyHashable: Any] {
        [
            PrayerNotificationContent.UserInfoKey.kind: PrayerNotificationContent.PayloadKind.adhan.rawValue,
            PrayerNotificationContent.UserInfoKey.prayer: prayerKey,
            PrayerNotificationContent.UserInfoKey.mosqueSlug: mosqueSlug,
            PrayerNotificationContent.UserInfoKey.isoDate: iso,
        ]
    }

    private static func iqamahUserInfo(prayerKey: String, mosqueSlug: String, iso: String) -> [AnyHashable: Any] {
        [
            PrayerNotificationContent.UserInfoKey.kind: PrayerNotificationContent.PayloadKind.iqamah.rawValue,
            PrayerNotificationContent.UserInfoKey.prayer: prayerKey,
            PrayerNotificationContent.UserInfoKey.mosqueSlug: mosqueSlug,
            PrayerNotificationContent.UserInfoKey.isoDate: iso,
        ]
    }

    private static func reminderUserInfo(
        kind: PrayerNotificationContent.PayloadKind,
        prayerKey: String,
        mosqueSlug: String,
        iso: String,
        minutes: Int
    ) -> [AnyHashable: Any] {
        [
            PrayerNotificationContent.UserInfoKey.kind: kind.rawValue,
            PrayerNotificationContent.UserInfoKey.prayer: prayerKey,
            PrayerNotificationContent.UserInfoKey.mosqueSlug: mosqueSlug,
            PrayerNotificationContent.UserInfoKey.isoDate: iso,
            "masjidly.reminder_minutes": minutes,
        ]
    }

    private func triggerDate(civilDay: Date, hhmm: String) -> Date? {
        let p = hhmm.split(separator: ":").compactMap { Int($0) }
        guard p.count == 2, p[0] >= 0, p[0] < 24, p[1] >= 0, p[1] < 60 else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let start = cal.startOfDay(for: civilDay)
        return cal.date(bySettingHour: p[0], minute: p[1], second: 0, of: start)
    }
}

// MARK: - Day-before iqamah change alerts

extension PrayerNotificationScheduler {
    /// iOS keeps at most 64 pending local notifications across all families.
    private static let pendingLimit = 64

    func cancelIqamahChangeAlerts() async {
        _ = changeAlertTickets.claim()
        await runLock.run { await removePendingIqamahChangeAlerts() }
    }

    func rescheduleIqamahChangeAlerts(
        mosque: Mosque?,
        locale: Locale,
        uses24Hour: Bool,
        asrIqamahPreference: AsrIqamahPreference
    ) async throws {
        let ticket = changeAlertTickets.claim()
        try await runLock.run {
            guard changeAlertTickets.isLatest(ticket) else { return }
            try await rescheduleIqamahChangeAlertsForCurrentRun(
                ticket: ticket,
                mosque: mosque,
                locale: locale,
                uses24Hour: uses24Hour,
                asrIqamahPreference: asrIqamahPreference
            )
        }
    }

    private func removePendingIqamahChangeAlerts() async {
        let ids = await center.pendingPrayerNotificationRequests()
            .map(\.identifier)
            .filter { $0.hasPrefix(IqamahChangePlanner.identifierPrefix) }
        if !ids.isEmpty { center.removePendingPrayerNotificationRequests(withIdentifiers: ids) }
    }

    private func rescheduleIqamahChangeAlertsForCurrentRun(
        ticket: Int,
        mosque: Mosque?,
        locale: Locale,
        uses24Hour: Bool,
        asrIqamahPreference: AsrIqamahPreference
    ) async throws {
        guard let mosque else {
            await removePendingIqamahChangeAlerts()
            return
        }
        // Never prompt here: change alerts have no opt-in, so they only follow an existing OS grant.
        switch await center.prayerNotificationAuthorizationStatus() {
        case .authorized, .provisional, .ephemeral:
            break
        default:
            await removePendingIqamahChangeAlerts()
            return
        }

        let slug = mosque.slug
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = mosque.timezone.flatMap(TimeZone.init(identifier:)) ?? PrayerTimesEngine.sheffieldTimeZone
        let now = Date()
        let todayStart = cal.startOfDay(for: now)
        var monthlyCache: [String: MonthPrayerData?] = [:]
        var days: [IqamahChangePlanner.Day] = []

        // A fetch failure throws and leaves the previous alerts in place instead of wiping them.
        for offset in 0...IqamahChangePlanner.horizonDays {
            guard changeAlertTickets.isLatest(ticket) else { return }
            guard let shifted = cal.date(byAdding: .day, value: offset, to: todayStart) else { continue }
            let start = cal.startOfDay(for: shifted)
            let c = cal.dateComponents([.year, .month, .day, .weekday], from: start)
            guard let year = c.year, let month = c.month, let day = c.day,
                  let monthName = MonthName.from(monthNumber: month) else { continue }
            let iso = PrayerTimesEngine.isoDateString(year: year, month: month, day: day)

            let monthKey = "\(year)-\(month)"
            let monthly: MonthPrayerData?
            if let cached = monthlyCache[monthKey] {
                monthly = cached
            } else {
                let loaded: MonthPrayerData?
                if let cached = diskCache?.loadMonthly(slug: slug, month: monthName.rawValue, year: year) {
                    loaded = cached
                } else {
                    loaded = try await repository.getMonthlyPrayerTimes(mosqueSlug: slug, month: monthName, year: year)
                    if let loaded { try? diskCache?.saveMonthly(slug: slug, month: monthName.rawValue, year: year, data: loaded) }
                }
                monthlyCache.updateValue(loaded, forKey: monthKey)
                monthly = loaded
            }

            let ramadan: RamadanPrayerData?
            if let cached = diskCache?.loadRamadan(slug: slug, date: iso) {
                ramadan = cached
            } else {
                ramadan = try await repository.getRamadanTimetable(mosqueSlug: slug, date: iso)
                if let ramadan { try? diskCache?.saveRamadan(slug: slug, date: iso, data: ramadan) }
            }

            // Engine dates are Sheffield-noon anchored, so the engine sees the mosque-local calendar day.
            let engineDate = PrayerTimesEngine.sheffieldNoonUTC(year: year, month: month, day: day)
            days.append(IqamahChangePlanner.Day(
                iso: iso,
                start: start,
                resolved: IqamahChangePlanner.resolveDay(
                    date: engineDate,
                    isFriday: c.weekday == 6,
                    slug: slug,
                    monthly: monthly,
                    ramadan: ramadan,
                    asrPreference: asrIqamahPreference)))
        }
        guard changeAlertTickets.isLatest(ticket) else { return }

        let alerts = Array(IqamahChangePlanner.alerts(days: days, calendar: cal, now: now)
            .prefix(IqamahChangePlanner.maxPendingAlerts))

        await removePendingIqamahChangeAlerts()
        guard !alerts.isEmpty else { return }

        // Change alerts are rare and time-critical: when the shared budget is full, drop the furthest regular reminders.
        let others = await center.pendingPrayerNotificationRequests()
        var room = max(0, Self.pendingLimit - others.count)
        if alerts.count > room {
            let furthestRegular = others
                .filter { $0.identifier.hasPrefix("masjidly.prayer.") }
                .sorted { Self.nextTrigger($0) > Self.nextTrigger($1) }
                .prefix(alerts.count - room)
            center.removePendingPrayerNotificationRequests(withIdentifiers: furthestRegular.map(\.identifier))
            room += furthestRegular.count
        }

        for alert in alerts.prefix(room) {
            guard changeAlertTickets.isLatest(ticket) else { return }
            let id = alert.identifier(mosqueSlug: slug)
            let copy = PrayerNotificationContent.iqamahChangeCopy(
                prayerKey: alert.prayerKey,
                mosqueName: mosque.name,
                oldTime: alert.oldTime,
                newTime: alert.newTime,
                firesOnChangeDay: alert.firesOnChangeDay,
                uses24Hour: uses24Hour,
                locale: locale)
            let content = UNMutableNotificationContent()
            content.title = copy.title
            content.body = copy.body
            content.sound = UNNotificationSound.default
            content.categoryIdentifier = PrayerNotificationContent.CategoryID.reminder
            content.userInfo = [
                PrayerNotificationContent.UserInfoKey.kind: PrayerNotificationContent.PayloadKind.iqamahChange.rawValue,
                PrayerNotificationContent.UserInfoKey.prayer: alert.prayerKey,
                PrayerNotificationContent.UserInfoKey.mosqueSlug: slug,
                PrayerNotificationContent.UserInfoKey.isoDate: alert.changeISO,
            ]
            var fireParts = cal.dateComponents([.year, .month, .day, .hour, .minute], from: alert.fireDate)
            fireParts.calendar = cal
            fireParts.timeZone = cal.timeZone
            let trigger = UNCalendarNotificationTrigger(dateMatching: fireParts, repeats: false)
            try await center.addPrayerNotificationRequest(UNNotificationRequest(identifier: id, content: content, trigger: trigger))
            if !changeAlertTickets.isLatest(ticket) {
                center.removePendingPrayerNotificationRequests(withIdentifiers: [id])
            }
        }
    }

    private static func nextTrigger(_ request: UNNotificationRequest) -> Date {
        (request.trigger as? UNCalendarNotificationTrigger)?.nextTriggerDate() ?? .distantFuture
    }
}
