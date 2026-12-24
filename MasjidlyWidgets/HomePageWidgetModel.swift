import Foundation

/// What the user has tapped on the Home widget, kept in the app group between renders.
struct HomePageWidgetStore {
    private static let prayerKey = "homePageWidget.prayerId"
    private static let focusKey = "homePageWidget.focus"
    private static let countdownKey = "homePageWidget.showsCountdown"

    private let defaults: UserDefaults

    init(defaults: UserDefaults) {
        self.defaults = defaults
    }

    var showsCountdown: Bool { defaults.bool(forKey: Self.countdownKey) }

    /// Takes the wanted value, so a second copy of the widget that is behind cannot flip it back.
    func setShowsCountdown(_ shows: Bool) {
        defaults.set(shows, forKey: Self.countdownKey)
    }

    func select(prayerId: String, focus: String) {
        defaults.set(prayerId, forKey: Self.prayerKey)
        defaults.set(focus, forKey: Self.focusKey)
    }

    /// A tap counts for the prayer that is current when it happens. The tile on screen can be a little older.
    func select(prayerId: String, snapshot: MasjidlyWidgetSnapshot, now: Date) {
        let state = MasjidlyWidgetResolver.resolve(snapshot: snapshot, now: now, includeTomorrowFajr: false)
        select(prayerId: prayerId, focus: HomePageWidgetModel.focusKey(for: state))
    }

    /// Nil once the current prayer has moved on, so the widget goes back to following it.
    func selectedPrayerId(focus: String) -> String? {
        guard defaults.string(forKey: Self.focusKey) == focus else { return nil }
        return defaults.string(forKey: Self.prayerKey)
    }
}

/// The app's home page as data: the six letters and what each one shows.
struct HomePageWidgetModel {
    struct Slot {
        let id: String
        let name: String
        let letter: String
        let time: String
        let iqamahs: [String]
        let isJummah: Bool
    }

    let slots: [Slot]
    let currentIndex: Int
    let selectedIndex: Int
    let showsCountdown: Bool

    init(state: MasjidlyWidgetState, store: HomePageWidgetStore) {
        let isFriday = Self.londonCalendar.component(.weekday, from: state.displayDate) == 6

        let slots = ["fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"].map { id in
            let isJummah = isFriday && id == "dhuhr"
            // Several Jummah services arrive as one row each (`jummah_0`, `jummah_1`, ...).
            let rows = id == "sunrise"
                ? [state.sunriseRow].compactMap { $0 }
                : state.rows.filter { $0.id == id || (isJummah && $0.id.hasPrefix("jummah_")) }
            let unsetAdhan = isJummah ? state.unsetJummahAdhan : nil
            let iqamahs = unsetAdhan == nil ? rows.flatMap(\.iqamahs) : []
            let rowName = rows.first?.name ?? ""
            let name = isJummah
                ? rowName.replacingOccurrences(of: #"\s*\d+$"#, with: "", options: .regularExpression)
                : rowName
            let adhan = rows.first?.adhan ?? "--:--"

            return Slot(
                id: id,
                name: name,
                letter: Self.letter(for: name),
                time: isJummah ? (unsetAdhan ?? iqamahs.first ?? adhan) : adhan,
                iqamahs: isJummah ? Array(iqamahs.dropFirst()) : iqamahs,
                isJummah: isJummah
            )
        }

        let currentIndex = slots.firstIndex { $0.id == state.prayerId } ?? 0
        let selectedId = store.selectedPrayerId(focus: Self.focusKey(for: state))

        self.slots = slots
        self.currentIndex = currentIndex
        selectedIndex = slots.firstIndex { $0.id == selectedId } ?? currentIndex
        showsCountdown = store.showsCountdown
    }

    /// The next hour of the widget. Every tap rebuilds the whole list, so it is kept short: an entry when
    /// what it shows changes, and a regular one to move the countdown ring. The countdown ticks by itself.
    static func timeline(snapshot: MasjidlyWidgetSnapshot, now: Date) -> [(date: Date, state: MasjidlyWidgetState)] {
        func state(at date: Date) -> MasjidlyWidgetState {
            MasjidlyWidgetResolver.resolve(snapshot: snapshot, now: date, includeTomorrowFajr: false)
        }
        func multiple(of seconds: TimeInterval, after date: Date) -> Date {
            Date(timeIntervalSinceReferenceDate: ((date.timeIntervalSinceReferenceDate / seconds).rounded(.down) + 1) * seconds)
        }

        let end = now.addingTimeInterval(3_600)
        // The next timeline can arrive late, so changes just past the hour are included in this one.
        let horizon = end.addingTimeInterval(300)
        var date = now
        var current = state(at: now)
        var entries: [(date: Date, state: MasjidlyWidgetState)] = [(now, current)]

        while current.kind == .content {
            var next = multiple(of: 300, after: date)
            var nextState = state(at: next)
            // Resolving is slow and a state never changes back, so only a stride that ends differently,
            // or one inside a short countdown, is walked minute by minute.
            if nextState != current || ringStep(for: current) == 60 {
                next = multiple(of: 60, after: date)
                nextState = state(at: next)
            }
            guard next <= horizon else { break }
            if nextState != current
                || next.timeIntervalSinceReferenceDate.truncatingRemainder(dividingBy: ringStep(for: nextState)) == 0 {
                entries.append((next, nextState))
            }
            date = next
            current = nextState
        }

        // Past the hour, a ring step with no change after it is not needed.
        while let last = entries.last, last.date > end, last.state == entries[entries.count - 2].state {
            entries.removeLast()
        }
        return entries
    }

    /// A short countdown, such as adhan to iqamah, needs a step every minute for the ring to be seen moving.
    private static func ringStep(for state: MasjidlyWidgetState) -> TimeInterval {
        guard let start = state.progressStartDate, let target = state.targetDate,
              target.timeIntervalSince(start) <= 900 else { return 300 }
        return 60
    }

    /// Changes at each prayer change and each day, which is what expires a tapped letter.
    static func focusKey(for state: MasjidlyWidgetState) -> String {
        let day = londonCalendar.dateComponents([.year, .month, .day], from: state.displayDate)
        return "\(day.year ?? 0)-\(day.month ?? 0)-\(day.day ?? 0)|\(state.prayerId)"
    }

    private static var londonCalendar: Calendar {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: "Europe/London") ?? .current
        return calendar
    }

    /// First letter, skipping the Arabic article, like the app's letter picker.
    private static func letter(for name: String) -> String {
        let stripped = name.hasPrefix("ال") ? String(name.dropFirst(2)) : name
        return stripped.unicodeScalars.first.map { String($0) } ?? "?"
    }
}
