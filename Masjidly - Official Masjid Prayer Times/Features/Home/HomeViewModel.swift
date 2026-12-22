import Foundation
import Observation

@Observable
@MainActor
final class HomeViewModel {
    private let repository: any PrayerRepository
    private let settings: SettingsStore
    private let notificationScheduler: any PrayerNotificationScheduling
    private let widgetSnapshotWriter: (any WidgetPrayerSnapshotWriting)?
    private let diskCache: PrayerTimesDiskCache

    var mosques: [Mosque] = []
    var selectedMosque: Mosque?
    private var defaultMosque: Mosque? {
        MosqueDefaults.resolveSelectedMosque(mosques: mosques, selectedId: settings.selectedMosqueId, selectedSlug: settings.selectedMosqueSlug)
    }

    private func displayedMosque(in mosques: [Mosque]) -> Mosque? {
        if let id = settings.activeMosqueTabId, settings.openMosqueTabIds.contains(id),
           let mosque = mosques.first(where: { $0.id == id }) { return mosque }
        return MosqueDefaults.resolveSelectedMosque(mosques: mosques, selectedId: settings.selectedMosqueId, selectedSlug: settings.selectedMosqueSlug)
    }
    var monthData: MonthPrayerData?
    var ramadanData: RamadanPrayerData?

    /// Month and year of `monthData`, whose label carries no year.
    private(set) var loadedMonthNumber: Int?
    private(set) var loadedMonthYear: Int?
    private var lastAvailablePrayerDate: Date?

    var hasAvailablePrayerTimesFallback: Bool { lastAvailablePrayerDate != nil }

    var displayedPrayerTimes: DailyPrayerTimes?
    /// Masjid that `displayedPrayerTimes` belongs to. It lags `selectedMosque` while a new payload loads.
    private(set) var displayedTimesMosqueID: String?
    var iqamahTimes: DailyIqamahTimes?
    var nextCountdown: NextPrayerCountdownResult?

    /// Which prayer is shown on the home hero; drives sky / glass theme (shared with chrome like `AdhanMiniPlayerBar`).
    var selectedPrayerIndex: Int = 0

    /// Letter-picker index for the upcoming (or post-Isha) prayer when viewing today; nil otherwise.
    var currentPrayerIndex: Int?

    /// The date currently displayed on the home screen. Changed by left/right arrow navigation.
    var displayedDate: Date = Date()

    var loadState: LoadState = .idle

    /// Unacknowledged timetable changes (today and later) for the mosque shown on Home.
    var timetableChangeNotice: TimetableChangeNotice?
    /// After a masjid switch, the next network-confirmed timetable becomes the baseline without a notice.
    private var silentBaselineSlug: String?
    /// True while fetching prayer payload for a newly navigated month/day.
    private(set) var isLoadingDisplayedDate = false
    var lastError: String?

    private var activeDisplayedDateLoads = 0

    enum LoadState: Equatable {
        case idle, loading, loaded, empty
    }

    /// Single-flight token — non-nil while a network refresh is in flight.
    private var refreshTask: Task<Void, Never>?

    /// Bumped on every selection change so a response for an earlier selection (A -> B -> A) is never published.
    private var selectionGeneration = 0

    init(
        repository: any PrayerRepository,
        settings: SettingsStore,
        notificationScheduler: any PrayerNotificationScheduling,
        widgetSnapshotWriter: (any WidgetPrayerSnapshotWriting)? = nil,
        diskCache: PrayerTimesDiskCache
    ) {
        self.repository = repository
        self.settings = settings
        self.notificationScheduler = notificationScheduler
        self.widgetSnapshotWriter = widgetSnapshotWriter
        self.diskCache = diskCache
    }

    // MARK: - Load (SWR)

    func load() async {
        loadState = .loading
        lastError = nil

        // 1. Hydrate from cache first for instant first paint.
        let cachedMosques = diskCache.loadMosques()
        if let cachedMosques {
            mosques = cachedMosques
            selectedMosque = displayedMosque(in: cachedMosques)
            if let m = selectedMosque {
                hydrateFromCache(for: m)
                publishStoredTimetableNotice(for: m)
            }
        }

        // 2. Full network refresh (overwrites in-memory state on success).
        await runNetworkRefresh()
    }

    // MARK: - Refresh prayer payload

    /// Revalidates the displayed month against the server's per-mosque data versions.
    /// Cached content stays visible until a newer payload replaces it.
    func refreshPrayerPayload(for mosque: Mosque) async throws {
        let generation = selectionGeneration
        let sh = PrayerTimesEngine.getDateInSheffield(displayedDate)
        guard let monthName = MonthName.from(monthNumber: sh.month) else { return }
        let isoDate = PrayerTimesEngine.isoDateString(year: sh.year, month: sh.month, day: sh.day)
        let cachedMonthly = diskCache.loadMonthly(slug: mosque.slug, month: monthName.rawValue, year: sh.year)
        let cachedRamadan = diskCache.loadRamadan(slug: mosque.slug, date: isoDate)
        let cachedVersions = diskCache.loadVersions(slug: mosque.slug, month: monthName.rawValue, year: sh.year)

        func isCurrent() -> Bool {
            selectionGeneration == generation && selectedMosque?.id == mosque.id
        }
        func showsRequestedMonth() -> Bool {
            let shown = PrayerTimesEngine.getDateInSheffield(displayedDate)
            return shown.month == sh.month && shown.year == sh.year
        }

        let versions = cachedMonthly == nil
            ? nil
            : try? await repository.getPrayerDataVersions(mosqueSlug: mosque.slug, month: monthName, year: sh.year)
        if let versions, let cachedVersions, cachedVersions.versions == versions, let cachedMonthly {
            guard isCurrent() else { return }
            try? diskCache.saveVersions(slug: mosque.slug, month: monthName.rawValue, year: sh.year, versions: versions)
            guard showsRequestedMonth() else { return }
            monthData = cachedMonthly
            ramadanData = cachedRamadan
            loadedMonthNumber = sh.month
            loadedMonthYear = sh.year
            reconcileTimetable(for: mosque, monthly: cachedMonthly, ramadan: cachedRamadan, year: sh.year, month: sh.month, source: .network)
            applyPrayerTimes(for: displayedDate, mosque: mosque)
            return
        }

        let fetchedMonthly: MonthPrayerData?
        let fetchedRamadan: RamadanPrayerData?
        do {
            async let monthly = repository.getMonthlyPrayerTimes(mosqueSlug: mosque.slug, month: monthName, year: sh.year)
            async let ramadan = repository.getRamadanTimetable(mosqueSlug: mosque.slug, date: isoDate)
            fetchedMonthly = try await monthly
            fetchedRamadan = try await ramadan
        } catch {
            guard isCurrent() else { return }
            throw error
        }

        guard isCurrent() else { return }

        if let fetchedMonthly, !fetchedMonthly.prayerTimes.isEmpty {
            try? diskCache.saveMonthly(slug: mosque.slug, month: monthName.rawValue, year: sh.year, data: fetchedMonthly)
        } else {
            diskCache.removeMonthly(slug: mosque.slug, month: monthName.rawValue, year: sh.year)
        }
        if let fetchedRamadan {
            try? diskCache.saveRamadan(slug: mosque.slug, date: isoDate, data: fetchedRamadan)
        }
        if let versions {
            try? diskCache.saveVersions(slug: mosque.slug, month: monthName.rawValue, year: sh.year, versions: versions)
        }

        guard showsRequestedMonth() else { return }
        monthData = fetchedMonthly
        ramadanData = fetchedRamadan
        loadedMonthNumber = sh.month
        loadedMonthYear = sh.year
        reconcileTimetable(for: mosque, monthly: fetchedMonthly, ramadan: fetchedRamadan, year: sh.year, month: sh.month, source: .network)

        applyPrayerTimes(for: displayedDate, mosque: mosque)
    }

    func manualRefresh() async {
        guard let m = selectedMosque else { return }
        loadState = .loading
        do {
            try await refreshPrayerPayload(for: m)
            await refreshWidgetSnapshotForCurrentMosque()
            lastError = nil
            loadState = .loaded
        } catch {
            lastError = error.localizedDescription
            loadState = .loaded
        }
    }

    // MARK: - Date navigation

    /// Navigate to the previous day (resolves prayer times from cached monthly data).
    func goToPreviousDay() {
        guard let newDate = Calendar.current.date(byAdding: .day, value: -1, to: displayedDate) else { return }
        displayedDate = newDate
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    /// Navigate to the next day (resolves prayer times from cached monthly data, fetching the next month if needed).
    func goToNextDay() {
        guard let newDate = Calendar.current.date(byAdding: .day, value: 1, to: displayedDate) else { return }
        displayedDate = newDate
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    /// Reset the displayed date back to today.
    func goToToday() {
        displayedDate = Date()
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    /// Jump to a specific calendar day (e.g. from the native date picker).
    func goToDate(_ date: Date) {
        let parts = PrayerTimesEngine.getDateInSheffield(date)
        displayedDate = PrayerTimesEngine.sheffieldNoonUTC(year: parts.year, month: parts.month, day: parts.day)
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    /// Return to the most recent date that successfully displayed prayer times.
    func goToLastAvailablePrayerDate() {
        guard let lastAvailablePrayerDate else { return }
        displayedDate = lastAvailablePrayerDate
        loadOrApplyPrayerTimesForDisplayedDate()
    }

    /// Resolve prayer times and iqamah times for the given date using the currently loaded monthly data.
    /// Only shows countdown when viewing today.
    private func applyPrayerTimes(for date: Date, mosque: Mosque?) {
        guard let mosque, let monthly = monthData, loadedMonthMatches(date) else {
            clearDisplayedPrayerTimes()
            return
        }
        do {
            displayedPrayerTimes = try PrayerTimesEngine.resolvePrayerTimes(
                on: date,
                monthly: monthly,
                ramadan: ramadanData,
                asrTimingPreference: settings.asrIqamahPreference
            )
            displayedTimesMosqueID = mosque.id
            lastAvailablePrayerDate = date
        } catch {
            displayedPrayerTimes = nil
        }
        if let iq = try? PrayerTimesEngine.resolveIqamahTimes(
            on: date,
            monthly: monthly,
            ramadan: ramadanData
        ) {
            iqamahTimes = iq
        } else {
            iqamahTimes = nil
        }
        var sheffieldCal = Calendar(identifier: .gregorian)
        sheffieldCal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        let isToday = sheffieldCal.isDate(date, inSameDayAs: Date())
        let countdownResolved: Bool
        if isToday, let d = displayedPrayerTimes, let iq = iqamahTimes {
            nextCountdown = PrayerTimesEngine.getNextPrayerAndCountdown(
                prayerTimes: d,
                iqamahTimes: iq,
                mosqueSlug: mosque.slug,
                now: Date(),
                asrIqamahPreference: settings.asrIqamahPreference,
                includeTomorrowFajr: false
            )
            countdownResolved = true
        } else {
            nextCountdown = nil
            countdownResolved = false
        }
        let current = PrayerTimesEngine.homeCurrentPrayerIndex(
            nextName: nextCountdown?.nextName,
            isToday: isToday,
            countdownResolved: countdownResolved
        )
        let previousCurrent = currentPrayerIndex
        currentPrayerIndex = current
        if let current, current != previousCurrent {
            selectedPrayerIndex = current
        }
    }

    private func loadOrApplyPrayerTimesForDisplayedDate() {
        guard let mosque = selectedMosque else {
            clearDisplayedPrayerTimes()
            return
        }
        let targetDate = displayedDate
        if loadedMonthMatches(targetDate) {
            applyPrayerTimes(for: targetDate, mosque: mosque)
            return
        }

        if hydrateMonthFromCache(for: targetDate, mosque: mosque) {
            return
        }

        activeDisplayedDateLoads += 1
        isLoadingDisplayedDate = true
        clearDisplayedPrayerTimes()
        Task { [weak self] in
            guard let self else { return }
            defer { self.finishDisplayedDateLoad() }
            await self.loadPrayerPayload(for: targetDate, mosque: mosque)
        }
    }

    private func finishDisplayedDateLoad() {
        activeDisplayedDateLoads = max(0, activeDisplayedDateLoads - 1)
        isLoadingDisplayedDate = activeDisplayedDateLoads > 0
    }

    private func loadedMonthMatches(_ date: Date) -> Bool {
        let parts = PrayerTimesEngine.getDateInSheffield(date)
        return loadedMonthNumber == parts.month && loadedMonthYear == parts.year
    }

    private func clearDisplayedPrayerTimes() {
        displayedPrayerTimes = nil
        iqamahTimes = nil
        nextCountdown = nil
        currentPrayerIndex = nil
    }

    private func loadPrayerPayload(for date: Date, mosque: Mosque) async {
        let parts = PrayerTimesEngine.getDateInSheffield(date)
        guard let monthName = MonthName.from(monthNumber: parts.month) else { return }
        let isoDate = PrayerTimesEngine.isoDateString(year: parts.year, month: parts.month, day: parts.day)

        do {
            async let monthly = repository.getMonthlyPrayerTimes(mosqueSlug: mosque.slug, month: monthName, year: parts.year)
            async let ramadan = repository.getRamadanTimetable(mosqueSlug: mosque.slug, date: isoDate)
            let fetchedMonthly = try await monthly
            let fetchedRamadan = try await ramadan

            if let fetchedMonthly, !fetchedMonthly.prayerTimes.isEmpty {
                try? diskCache.saveMonthly(slug: mosque.slug, month: monthName.rawValue, year: parts.year, data: fetchedMonthly)
            } else {
                diskCache.removeMonthly(slug: mosque.slug, month: monthName.rawValue, year: parts.year)
            }
            if let fetchedRamadan { try? diskCache.saveRamadan(slug: mosque.slug, date: isoDate, data: fetchedRamadan) }

            guard PrayerTimesEngine.getDateInSheffield(displayedDate).month == parts.month,
                  PrayerTimesEngine.getDateInSheffield(displayedDate).year == parts.year,
                  selectedMosque?.slug == mosque.slug else { return }

            monthData = fetchedMonthly
            ramadanData = fetchedRamadan
            loadedMonthNumber = parts.month
            loadedMonthYear = parts.year
            reconcileTimetable(for: mosque, monthly: fetchedMonthly, ramadan: fetchedRamadan, year: parts.year, month: parts.month, source: .network)
            applyPrayerTimes(for: displayedDate, mosque: mosque)
        } catch {
            guard selectedMosque?.slug == mosque.slug else { return }
            if let cached = diskCache.loadMonthly(slug: mosque.slug, month: monthName.rawValue, year: parts.year) {
                let cachedRamadan = diskCache.loadRamadan(slug: mosque.slug, date: isoDate)
                monthData = cached
                ramadanData = cachedRamadan
                loadedMonthNumber = parts.month
                loadedMonthYear = parts.year
                reconcileTimetable(for: mosque, monthly: cached, ramadan: cachedRamadan, year: parts.year, month: parts.month, source: .cache)
                applyPrayerTimes(for: displayedDate, mosque: mosque)
            }
        }
    }

    func applySelectionFromSettings(tabSwitch: Bool = false) async {
        guard let mosque = displayedMosque(in: mosques) else { return }
        let previousMosqueID = selectedMosque?.id
        selectionGeneration += 1
        let generation = selectionGeneration
        if selectedMosque?.id != mosque.id {
            clearDisplayedPrayerTimes()
            monthData = nil
            timetableChangeNotice = nil
            silentBaselineSlug = mosque.slug
        }
        selectedMosque = mosque
        publishStoredTimetableNotice(for: mosque)
        if hydrateMonthFromCache(for: displayedDate, mosque: mosque) { loadState = .loaded }

        if let previousMosqueID, previousMosqueID != mosque.id {
            await notificationScheduler.cancelIqamahChangeAlerts()
            guard selectionGeneration == generation, selectedMosque?.id == mosque.id else { return }
        }

        do {
            try await refreshPrayerPayload(for: mosque)
            if !tabSwitch { await refreshWidgetSnapshotForCurrentMosque() }
        } catch {
            lastError = error.localizedDescription
        }
        await resyncIqamahChangeAlerts()
    }

    // MARK: - Stale-while-revalidate helper

    /// Called on foreground transition. Revalidates the selected mosque; concurrent calls share one flight.
    func refreshFromNetworkIfStale() async {
        guard selectedMosque != nil else { return }
        // Single-flight: skip if a refresh is already running.
        if refreshTask != nil { return }
        refreshTask = Task {
            defer { refreshTask = nil }
            await runNetworkRefresh()
        }
        _ = await refreshTask?.value
    }

    // MARK: - Private helpers

    /// Runs network refresh. The global revision only gates the mosque directory read; payload freshness is per-mosque.
    private func runNetworkRefresh() async {
        do {
            let cachedRevision = diskCache.loadDataRevision()
            let revision = try? await repository.getDataRevision()
            let cachedMosques = diskCache.loadMosques()
            let revisionUnchanged = revision != nil && cachedRevision == revision && cachedMosques != nil
            let list = revisionUnchanged ? cachedMosques! : try await repository.listMosques()
            let visible = MosqueDefaults.visibleMosques(list)
            mosques = visible
            if !revisionUnchanged { try? diskCache.saveMosques(visible) }

            selectedMosque = displayedMosque(in: visible)
            guard let mosque = selectedMosque else {
                loadState = .empty
                return
            }
            publishStoredTimetableNotice(for: mosque)
            // Only persist a resolved mosque once the user has finished onboarding.
            // Writing the default (MWHS) here blocked closest-mosque prefill.
            if settings.hasCompletedOnboarding, let defaultMosque {
                settings.selectedMosqueId = defaultMosque.id
                settings.selectedMosqueSlug = defaultMosque.slug
                settings.selectedCityGroupingKey = defaultMosque.cityGroupingKey
                settings.selectedCountryGroupingKey = MosqueDefaults.countryGroupingKey(for: defaultMosque)
            }
            try await refreshPrayerPayload(for: mosque)
            if let revision { try? diskCache.saveDataRevision(revision) }
            await refreshWidgetSnapshots(selected: defaultMosque ?? mosque)
            loadState = .loaded
            await resyncIqamahChangeAlerts()
        } catch {
            lastError = error.localizedDescription
            loadState = mosques.isEmpty ? .empty : .loaded
        }
    }

    /// Fill in-memory state from disk cache for the given mosque (no-op if cache miss).
    private func hydrateFromCache(for mosque: Mosque) {
        if hydrateMonthFromCache(for: displayedDate, mosque: mosque) {
            loadState = .loaded
        }
    }

    @discardableResult
    private func hydrateMonthFromCache(for date: Date, mosque: Mosque) -> Bool {
        let sh = PrayerTimesEngine.getDateInSheffield(date)
        guard let monthName = MonthName.from(monthNumber: sh.month) else { return false }

        let isoDate = PrayerTimesEngine.isoDateString(year: sh.year, month: sh.month, day: sh.day)
        guard let monthly = diskCache.loadMonthly(slug: mosque.slug, month: monthName.rawValue, year: sh.year) else {
            return false
        }

        let ramadan = diskCache.loadRamadan(slug: mosque.slug, date: isoDate)
        monthData = monthly
        ramadanData = ramadan
        loadedMonthNumber = sh.month
        loadedMonthYear = sh.year
        reconcileTimetable(for: mosque, monthly: monthly, ramadan: ramadan, year: sh.year, month: sh.month, source: .cache)
        applyPrayerTimes(for: date, mosque: mosque)
        return displayedPrayerTimes != nil
    }

    // MARK: - Timetable change detection

    private enum TimetableSource {
        /// Disk cache that another consumer may have rewritten. Only seeds a missing baseline.
        case cache
        /// Freshly fetched, or confirmed current by the server's per-mosque version.
        case network
    }

    /// Compares the timetable Home is about to show with the baseline Home last accepted, then moves the baseline forward.
    /// The baseline lives in its own file because Compare and widgets rewrite the shared cache.
    private func reconcileTimetable(
        for mosque: Mosque,
        monthly: MonthPrayerData?,
        ramadan: RamadanPrayerData?,
        year: Int,
        month: Int,
        source: TimetableSource
    ) {
        let slug = mosque.slug
        let today = TimetableChangeDetector.todayISO(timeZoneIdentifier: mosque.timezone)
        let original = diskCache.loadTimetableSeen(slug: slug)
        var state = original ?? TimetableSeenState()
        let preference = settings.asrIqamahPreference
        if state.asrPreference != preference {
            // Asr display depends on the preference; a preference change is not a timetable change.
            state.months = [:]
            state.asrPreference = preference
        }

        let fresh = TimetableChangeDetector.snapshot(
            monthly: monthly, ramadan: ramadan, year: year, month: month, mosqueSlug: slug, asrPreference: preference)
        let key = TimetableChangeDetector.monthKey(year: year, month: month, ramadanStart: ramadan?.gregorianStart)
        if !fresh.isEmpty {
            let known = state.months[key]
            if source == .network {
                let silent = silentBaselineSlug == slug
                if let known {
                    let pendingIDs = Set(state.pending.map(\.id))
                    let found = TimetableChangeDetector.changes(old: known, new: fresh, from: today)
                        .filter { !silent || pendingIDs.contains($0.id) }
                    if !found.isEmpty {
                        state.pending = TimetableChangeDetector.merge(pending: state.pending, with: found, from: today)
                    }
                }
                state.months[key] = TimetableChangeDetector.upcoming(fresh, from: today)
                if silent { silentBaselineSlug = nil }
            } else if known == nil {
                state.months[key] = TimetableChangeDetector.upcoming(fresh, from: today)
            }
        }
        state.pending = state.pending.filter { $0.date >= today }
        let currentMonthKey = String(today.prefix(7))
        state.months = state.months.filter { $0.key >= currentMonthKey }

        if state != original { try? diskCache.saveTimetableSeen(slug: slug, state: state) }
        publishTimetableNotice(for: mosque, pending: state.pending)
    }

    private func publishStoredTimetableNotice(for mosque: Mosque) {
        let today = TimetableChangeDetector.todayISO(timeZoneIdentifier: mosque.timezone)
        let pending = (diskCache.loadTimetableSeen(slug: mosque.slug)?.pending ?? []).filter { $0.date >= today }
        publishTimetableNotice(for: mosque, pending: pending)
    }

    private func publishTimetableNotice(for mosque: Mosque, pending: [TimetableChange]) {
        guard selectedMosque?.slug == mosque.slug else { return }
        let notice = pending.isEmpty ? nil : TimetableChangeNotice(mosqueSlug: mosque.slug, changes: pending)
        if timetableChangeNotice != notice { timetableChangeNotice = notice }
    }

    /// Dismisses the shown changes for good. Newer unseen changes, if any, stay pending.
    func acknowledgeTimetableChange() {
        guard let notice = timetableChangeNotice else { return }
        let slug = notice.mosqueSlug
        var state = diskCache.loadTimetableSeen(slug: slug) ?? TimetableSeenState()
        let shown = Set(notice.changes)
        state.pending.removeAll { shown.contains($0) }
        try? diskCache.saveTimetableSeen(slug: slug, state: state)
        if let mosque = selectedMosque, mosque.slug == slug {
            publishTimetableNotice(for: mosque, pending: state.pending)
        } else {
            timetableChangeNotice = nil
        }
    }

    func refreshWidgetSnapshotForCurrentMosque() async {
        guard let mosque = defaultMosque else { return }
        await refreshWidgetSnapshot(for: mosque)
    }

    /// Day-before iqamah change alerts follow the masjid shown on Home and ignore the daily reminder toggles.
    func resyncIqamahChangeAlerts() async {
        // Before the mosque list loads there is no selection; keep existing alerts rather than cancelling them.
        guard let mosque = selectedMosque else { return }
        try? await notificationScheduler.rescheduleIqamahChangeAlerts(
            mosque: mosque,
            locale: settings.resolvedLocale,
            uses24Hour: settings.uses24HourTime,
            asrIqamahPreference: settings.asrIqamahPreference
        )
    }

    func resyncNotificationsIfNeeded() async {
        await resyncDailyNotifications()
        await resyncIqamahChangeAlerts()
    }

    private func resyncDailyNotifications() async {
        let n = settings.notifications
        guard n.masterEnabled, let mosque = defaultMosque else {
            await notificationScheduler.cancelAllPrayerNotifications()
            return
        }
        try? await notificationScheduler.rescheduleUpcomingPrayerNotifications(
            mosque: mosque,
            days: 7,
            settings: n,
            locale: settings.resolvedLocale,
            asrIqamahPreference: settings.asrIqamahPreference
        )
    }

    func makeCompareDataStore() -> CompareDataStore {
        CompareDataStore(repository: repository, diskCache: diskCache)
    }

    func fetchMonthData(mosqueSlug: String, month: Int, year: Int) async -> MonthPrayerData? {
        guard let monthName = MonthName.from(monthNumber: month) else { return nil }

        do {
            let data = try await repository.getMonthlyPrayerTimes(mosqueSlug: mosqueSlug, month: monthName, year: year)
            if let data, !data.prayerTimes.isEmpty {
                try? diskCache.saveMonthly(slug: mosqueSlug, month: monthName.rawValue, year: year, data: data)
                return data
            }
            diskCache.removeMonthly(slug: mosqueSlug, month: monthName.rawValue, year: year)
            return data
        } catch {
            return diskCache.loadMonthly(slug: mosqueSlug, month: monthName.rawValue, year: year)
        }
    }

    private func refreshWidgetSnapshot(for mosque: Mosque) async {
        await widgetSnapshotWriter?.refreshSnapshot(for: mosque, days: 7)
    }

    private func refreshWidgetSnapshots(selected mosque: Mosque) async {
        await widgetSnapshotWriter?.refreshSnapshots(for: mosques, selectedMosque: mosque, days: 7)
    }
}
