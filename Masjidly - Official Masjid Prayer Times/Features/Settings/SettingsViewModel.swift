import Foundation
import Observation
import UserNotifications

enum TestNotificationType: String, CaseIterable {
    case adhan = "Adhan"
    case iqamah = "Iqamah"
    case reminder = "Reminder"
    case all = "All Three"
}

@Observable
@MainActor
final class SettingsViewModel {
    private let repository: any PrayerRepository
    private let settings: SettingsStore
    private let notificationScheduler: any PrayerNotificationScheduling
    private let diskCache: PrayerTimesDiskCache

    var mosques: [Mosque] = []
    var loadError: String?
    var supportsMultipleAsrAdhan = false

    init(
        repository: any PrayerRepository,
        settings: SettingsStore,
        notificationScheduler: any PrayerNotificationScheduling,
        diskCache: PrayerTimesDiskCache
    ) {
        self.repository = repository
        self.settings = settings
        self.notificationScheduler = notificationScheduler
        self.diskCache = diskCache
    }

    func load() async {
        loadError = nil

        // Hydrate from cache first for instant display.
        if let cached = diskCache.loadMosques() {
            mosques = MosqueDefaults.visibleMosques(cached)
        }

        // Then fetch from Convex and save to cache.
        do {
            let all = try await repository.listMosques()
            mosques = MosqueDefaults.visibleMosques(all)
            try? diskCache.saveMosques(all)
            await refreshAsrAdhanSupport()
        } catch {
            loadError = error.localizedDescription
        }
    }

    func selectMosque(_ mosque: Mosque) async {
        settings.selectedMosqueId = mosque.id
        settings.selectedMosqueSlug = mosque.slug
        settings.selectedCityGroupingKey = mosque.cityGroupingKey
        settings.selectedCountryGroupingKey = MosqueDefaults.countryGroupingKey(for: mosque)
        await refreshAsrAdhanSupport()
        await applyNotificationPolicy()
    }

    func refreshAsrAdhanSupport() async {
        guard let slug = settings.selectedMosqueSlug ?? mosques.first(where: { $0.id == settings.selectedMosqueId })?.slug else {
            supportsMultipleAsrAdhan = false
            return
        }
        let parts = PrayerTimesEngine.getDateInSheffield(Date())
        guard let month = MonthName.from(monthNumber: parts.month) else {
            supportsMultipleAsrAdhan = false
            return
        }
        do {
            let monthly = try await repository.getMonthlyPrayerTimes(mosqueSlug: slug, month: month, year: parts.year)
            if let monthly {
                try? diskCache.saveMonthly(slug: slug, month: month.rawValue, year: parts.year, data: monthly)
            }
            let resolved = monthly ?? diskCache.loadMonthly(slug: slug, month: month.rawValue, year: parts.year)
            supportsMultipleAsrAdhan = resolved?.prayerTimes.contains { ($0.asrMithl2?.isEmpty == false) } ?? false
        } catch {
            let cached = diskCache.loadMonthly(slug: slug, month: month.rawValue, year: parts.year)
            supportsMultipleAsrAdhan = cached?.prayerTimes.contains { ($0.asrMithl2?.isEmpty == false) } ?? false
        }
    }

    func onNotificationsChanged() async {
        await applyNotificationPolicy()
    }

    func fireTestNotification(_ type: TestNotificationType) async {
        do {
            _ = try await notificationScheduler.requestAuthorizationIfNeeded()
        } catch {
            return
        }
        let auth = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        guard auth == .authorized || auth == .provisional else { return }

        let slug = settings.selectedMosqueSlug ?? ""
        let mosqueName = mosques.first(where: { $0.slug == slug })?.name
            ?? mosques.first(where: { $0.id == settings.selectedMosqueId })?.name
            ?? ""

        switch type {
        case .adhan:
            let copy = PrayerNotificationContent.adhanCopy(prayerKey: "maghrib", isFriday: false, mosqueName: mosqueName)
            await enqueueTestNotification(
                title: copy.title,
                body: copy.body,
                categoryIdentifier: PrayerNotificationContent.CategoryID.adhan,
                sound: PrayerNotificationContent.sound(for: settings.notifications, channel: .adhan),
                userInfo: PrayerNotificationContent.debugUserInfo(kind: .adhan, prayerKey: "maghrib", mosqueSlug: slug)
            )
        case .iqamah:
            let copy = PrayerNotificationContent.iqamahCopy(prayerKey: "maghrib", isFriday: false, mosqueName: mosqueName)
            await enqueueTestNotification(
                title: copy.title,
                body: copy.body,
                categoryIdentifier: PrayerNotificationContent.CategoryID.iqamah,
                sound: PrayerNotificationContent.sound(for: settings.notifications, channel: .iqamah),
                userInfo: PrayerNotificationContent.debugUserInfo(kind: .iqamah, prayerKey: "maghrib", mosqueSlug: slug)
            )
        case .reminder:
            let copy = PrayerNotificationContent.beforeAdhanReminderCopy(
                prayerKey: "maghrib",
                isFriday: false,
                minutes: 10,
                mosqueName: mosqueName
            )
            await enqueueTestNotification(
                title: copy.title,
                body: copy.body,
                categoryIdentifier: PrayerNotificationContent.CategoryID.reminder,
                sound: PrayerNotificationContent.sound(for: settings.notifications, channel: .reminder),
                userInfo: PrayerNotificationContent.debugUserInfo(kind: .reminderBeforeAdhan, prayerKey: "maghrib", mosqueSlug: slug)
            )
        case .all:
            let adhan = PrayerNotificationContent.adhanCopy(prayerKey: "maghrib", isFriday: false, mosqueName: mosqueName)
            await enqueueTestNotification(
                title: adhan.title,
                body: adhan.body,
                categoryIdentifier: PrayerNotificationContent.CategoryID.adhan,
                sound: PrayerNotificationContent.sound(for: settings.notifications, channel: .adhan),
                userInfo: PrayerNotificationContent.debugUserInfo(kind: .adhan, prayerKey: "maghrib", mosqueSlug: slug)
            )
            let iq = PrayerNotificationContent.iqamahCopy(prayerKey: "maghrib", isFriday: false, mosqueName: mosqueName)
            await enqueueTestNotification(
                title: iq.title,
                body: iq.body,
                categoryIdentifier: PrayerNotificationContent.CategoryID.iqamah,
                sound: PrayerNotificationContent.sound(for: settings.notifications, channel: .iqamah),
                userInfo: PrayerNotificationContent.debugUserInfo(kind: .iqamah, prayerKey: "maghrib", mosqueSlug: slug)
            )
            let rem = PrayerNotificationContent.beforeAdhanReminderCopy(
                prayerKey: "maghrib",
                isFriday: false,
                minutes: 10,
                mosqueName: mosqueName
            )
            await enqueueTestNotification(
                title: rem.title,
                body: rem.body,
                categoryIdentifier: PrayerNotificationContent.CategoryID.reminder,
                sound: PrayerNotificationContent.sound(for: settings.notifications, channel: .reminder),
                userInfo: PrayerNotificationContent.debugUserInfo(kind: .reminderBeforeAdhan, prayerKey: "maghrib", mosqueSlug: slug)
            )
        }
    }

    /// DEBUG helper: real local sample of the day-before iqamah change alert, delivered a few seconds after the tap
    /// so the app can be backgrounded. Uses the masjid shown on Home and never touches real alert state.
    func fireTestIqamahChangeNotification() async {
        do {
            _ = try await notificationScheduler.requestAuthorizationIfNeeded()
        } catch {
            return
        }
        let auth = await UNUserNotificationCenter.current().notificationSettings().authorizationStatus
        guard auth == .authorized || auth == .provisional else { return }
        guard let mosque = activeHomeMosque() else { return }

        let copy = PrayerNotificationContent.iqamahChangeCopy(
            prayerKey: "fajr",
            mosqueName: mosque.name,
            oldTime: "05:45",
            newTime: "06:00",
            firesOnChangeDay: false,
            uses24Hour: settings.uses24HourTime,
            isTest: true,
            locale: settings.resolvedLocale
        )
        await enqueueTestNotification(
            title: copy.title,
            body: copy.body,
            categoryIdentifier: PrayerNotificationContent.CategoryID.reminder,
            sound: UNNotificationSound.default,
            userInfo: PrayerNotificationContent.debugUserInfo(kind: .iqamahChange, prayerKey: "fajr", mosqueSlug: mosque.slug),
            trigger: UNTimeIntervalNotificationTrigger(timeInterval: 5, repeats: false)
        )
    }

    /// Same rule as Home: the active tab if it is open, otherwise the saved default masjid.
    private func activeHomeMosque() -> Mosque? {
        if let id = settings.activeMosqueTabId, settings.openMosqueTabIds.contains(id),
           let mosque = mosques.first(where: { $0.id == id }) {
            return mosque
        }
        return MosqueDefaults.resolveSelectedMosque(
            mosques: mosques, selectedId: settings.selectedMosqueId, selectedSlug: settings.selectedMosqueSlug)
    }

    /// Immediate delivery (`trigger: nil`), unique identifiers per fire — same approach as Al Muraja’ah / QuranScroll test hooks.
    private func enqueueTestNotification(
        title: String,
        body: String,
        categoryIdentifier: String,
        sound: UNNotificationSound,
        userInfo: [AnyHashable: Any],
        trigger: UNNotificationTrigger? = nil
    ) async {
        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        content.sound = sound
        content.categoryIdentifier = categoryIdentifier
        content.userInfo = userInfo
        let identifier = "masjidly.debug.\(UUID().uuidString)"
        let request = UNNotificationRequest(identifier: identifier, content: content, trigger: trigger)
        await withCheckedContinuation { (continuation: CheckedContinuation<Void, Never>) in
            UNUserNotificationCenter.current().add(request) { _ in
                continuation.resume()
            }
        }
    }

    private func applyNotificationPolicy() async {
        let n = settings.notifications
        if n.masterEnabled, let slug = settings.selectedMosqueSlug,
           let mosque = mosques.first(where: { $0.slug == slug }) ?? mosques.first(where: { $0.id == settings.selectedMosqueId }) {
            try? await notificationScheduler.rescheduleUpcomingPrayerNotifications(
                mosque: mosque,
                days: 7,
                settings: n,
                locale: settings.resolvedLocale,
                asrIqamahPreference: settings.asrIqamahPreference
            )
        } else {
            await notificationScheduler.cancelAllPrayerNotifications()
        }
        // Change alerts have their own lifecycle: they follow Home's masjid and survive the daily toggles.
        if let active = activeHomeMosque() {
            try? await notificationScheduler.rescheduleIqamahChangeAlerts(
                mosque: active,
                locale: settings.resolvedLocale,
                uses24Hour: settings.uses24HourTime,
                asrIqamahPreference: settings.asrIqamahPreference
            )
        }
    }
}
