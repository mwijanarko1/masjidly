import Foundation
import Testing
import UserNotifications
@testable import Masjidly

@MainActor
struct AdhanNotificationIntegrationTests {
    @Test(arguments: [false, true])
    func redbridgeQueuesAdhanWithoutIqamahTimes(iqamahEnabled: Bool) async throws {
        let repository = RedbridgeTimetableRepository()
        let queue = RecordingNotificationQueue()
        let root = FileManager.default.temporaryDirectory.appendingPathComponent(UUID().uuidString)
        defer { try? FileManager.default.removeItem(at: root) }
        let diskCache = PrayerTimesDiskCache(fileManager: NotificationTestFileManager(root: root))
        let suite = "AdhanNotificationIntegration.\(UUID().uuidString)"
        let defaults = try #require(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let settings = SettingsStore(defaults: defaults)
        settings.notifications = NotificationSettings(
            masterEnabled: true, adhanEnabled: true, iqamahEnabled: iqamahEnabled,
            preAdhanReminderMinutes: nil, preIqamahReminderMinutes: iqamahEnabled ? 10 : nil
        )
        let model = SettingsViewModel(
            repository: repository, settings: settings,
            notificationScheduler: PrayerNotificationScheduler(repository: repository, center: queue, diskCache: diskCache),
            diskCache: diskCache
        )

        var london = Calendar(identifier: .gregorian)
        london.timeZone = try #require(TimeZone(identifier: "Europe/London"))
        let tomorrow = try #require(london.date(byAdding: .day, value: 1, to: london.startOfDay(for: Date())))
        let iso = tomorrow.formatted(Date.ISO8601FormatStyle(timeZone: london.timeZone).year().month().day())
        let prefix = "masjidly.prayer.redbridge-islamic-centre.\(iso)."

        await model.load()
        await model.selectMosque(repository.mosque)

        let pending = await queue.pendingPrayerNotificationRequests()
        let tomorrowRequests = pending.filter { $0.identifier.hasPrefix(prefix) }
        let expectedIDs = ["fajr", "dhuhr", "asr", "maghrib", "isha"].map { "\(prefix)\($0).adhan" }.sorted()
        #expect(tomorrowRequests.map(\.identifier).sorted() == expectedIDs, "Expected five Adhan alerts and no Iqamah alerts tomorrow")
        #expect(pending.allSatisfy { $0.identifier.hasSuffix(".adhan") })
        if let fajr = tomorrowRequests.first(where: { $0.identifier == "\(prefix)fajr.adhan" }) {
            let trigger = try #require(fajr.trigger as? UNCalendarNotificationTrigger)
            let expectedFire = try #require(london.date(bySettingHour: 6, minute: 12, second: 0, of: tomorrow))
            #expect(london.date(from: trigger.dateComponents) == expectedFire)
        }
    }
}

private final class RedbridgeTimetableRepository: PrayerRepository {
    let mosque = Mosque(
        id: "redbridge-islamic-centre", name: "Redbridge Islamic Centre", address: "", lat: 51.578, lng: 0.0654,
        slug: "redbridge-islamic-centre", citySlug: "ilford", cityName: "Ilford", countryCode: "GB",
        countryName: "United Kingdom", timezone: "Europe/London", website: nil, isHidden: false
    )

    func listMosques() async throws -> [Mosque] { [mosque] }

    func getMonthlyPrayerTimes(mosqueSlug: String, month: MonthName, year: Int) async throws -> MonthPrayerData? {
        guard mosqueSlug == mosque.slug else { return nil }
        let rows = (1...31).map {
            PrayerTime(date: $0, fajr: "06:12", shurooq: "07:52", dhuhr: "11:59", asr: "14:06", maghrib: "15:55", isha: "17:32")
        }
        return MonthPrayerData(month: month.rawValue, prayerTimes: rows, iqamahTimes: [], jummahIqamah: "13:30")
    }

    func getRamadanTimetable(mosqueSlug: String, date: String?) async throws -> RamadanPrayerData? { nil }
}

private final class NotificationTestFileManager: FileManager, @unchecked Sendable {
    let root: URL
    init(root: URL) { self.root = root; super.init() }
    override func urls(for directory: FileManager.SearchPathDirectory, in domainMask: FileManager.SearchPathDomainMask) -> [URL] { [root] }
}

private final class RecordingNotificationQueue: PrayerNotificationCenter {
    private var requests: [String: UNNotificationRequest] = [:]

    func prayerNotificationAuthorizationStatus() async -> UNAuthorizationStatus { .authorized }
    func requestPrayerNotificationAuthorization() async throws -> Bool { true }
    func pendingPrayerNotificationRequests() async -> [UNNotificationRequest] { Array(requests.values) }

    func removePendingPrayerNotificationRequests(withIdentifiers identifiers: [String]) {
        for id in identifiers { requests.removeValue(forKey: id) }
    }

    func addPrayerNotificationRequest(_ request: UNNotificationRequest) async throws {
        requests[request.identifier] = request
    }
}
