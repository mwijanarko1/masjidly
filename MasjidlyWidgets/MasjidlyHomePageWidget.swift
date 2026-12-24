import AppIntents
import SwiftUI
import WidgetKit

/// A small copy of the app's home page: orb, time, prayer name and the letter picker.
struct MasjidlyHomePageWidget: Widget {
    var body: some WidgetConfiguration {
        StaticConfiguration(kind: "MasjidlyHomePage", provider: MasjidlyHomePageTimelineProvider()) { entry in
            MasjidlyHomePageView(entry: entry)
        }
        .configurationDisplayName("Home")
        .description("The app's home page. Tap a letter to see that prayer, or the circle for the countdown.")
        .supportedFamilies([.systemLarge])
        .contentMarginsDisabled()
    }
}

// MARK: - Timeline

/// The shared widgets' placeholder and preview, with a much shorter timeline (see `HomePageWidgetModel.timeline`).
struct MasjidlyHomePageTimelineProvider: TimelineProvider {
    private let shared = MasjidlyPrayerTimelineProvider()

    func placeholder(in context: Context) -> MasjidlyPrayerEntry {
        shared.placeholder(in: context)
    }

    func getSnapshot(in context: Context, completion: @escaping (MasjidlyPrayerEntry) -> Void) {
        shared.getSnapshot(in: context, completion: completion)
    }

    func getTimeline(in context: Context, completion: @escaping (Timeline<MasjidlyPrayerEntry>) -> Void) {
        guard let snapshot = MasjidlyWidgetSnapshotStore().readSnapshot() else {
            shared.getTimeline(in: context, completion: completion)
            return
        }
        let locale = AppLanguage(persistedRawValue: snapshot.appLanguageRawValue).resolvedLocale()
        let entries = HomePageWidgetModel.timeline(snapshot: snapshot, now: Date())
            .map { MasjidlyPrayerEntry(date: $0.date, state: $0.state, locale: locale) }
        completion(Timeline(entries: entries, policy: .atEnd))
    }
}

// MARK: - Taps

private func homePageWidgetStore() -> HomePageWidgetStore {
    HomePageWidgetStore(defaults: UserDefaults(suiteName: MasjidlyWidgetSharedConfig.appGroupIdentifier) ?? .standard)
}

struct SelectHomePagePrayerIntent: AppIntent {
    static let title: LocalizedStringResource = "Show Prayer"
    static let isDiscoverable = false

    @Parameter(title: "Prayer") var prayerId: String

    init() {}

    init(prayerId: String) {
        self.prayerId = prayerId
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        if let snapshot = MasjidlyWidgetSnapshotStore().readSnapshot() {
            homePageWidgetStore().select(prayerId: prayerId, snapshot: snapshot, now: Date())
        }
        return .result()
    }
}

struct SetHomePageCountdownIntent: AppIntent {
    static let title: LocalizedStringResource = "Show Countdown"
    static let isDiscoverable = false

    @Parameter(title: "Show") var shows: Bool

    init() {}

    init(shows: Bool) {
        self.shows = shows
    }

    @MainActor
    func perform() async throws -> some IntentResult {
        homePageWidgetStore().setShowsCountdown(shows)
        return .result()
    }
}

// MARK: - View

struct MasjidlyHomePageView: View {
    let entry: MasjidlyPrayerEntry

    var body: some View {
        let isContent = entry.state.kind == .content
        let model = HomePageWidgetModel(state: entry.state, store: homePageWidgetStore())
        // Like the app, the sky follows the prayer on screen, not only the current one.
        let prayerId = isContent ? model.slots[model.selectedIndex].id : entry.state.prayerId
        let theme = MasjidlyWidgetTheme.resolvedTheme(for: prayerId)
        let gradientSet = MasjidlyWidgetTheme.resolvedGradientSet(for: prayerId)
        let customColors = MasjidlyWidgetTheme.resolvedCustomGradientColors(for: prayerId)
        let ink = MasjidlyWidgetTheme.resolvedWidgetTextColor(theme: theme, gradientSet: gradientSet, customColors: customColors)

        Group {
            if isContent {
                page(model: model, ink: ink)
            } else {
                unavailable
            }
        }
        .environment(\.layoutDirection, ["ar", "ur"].contains(String(entry.locale.identifier.prefix(2))) ? .rightToLeft : .leftToRight)
        .containerBackground(for: .widget) {
            if isContent {
                MasjidlyPrayerWidgetView(entry: entry)
                    .backgroundView(for: theme, gradientSet: gradientSet, customColors: customColors)
            } else {
                Color(hex: "111111")
            }
        }
    }

    private var unavailable: some View {
        VStack(spacing: 6) {
            Image(systemName: "exclamationmark.triangle")
                .widgetFont(.title3, locale: entry.locale)
            Text(widgetLS("widget.unavailable", locale: entry.locale))
                .widgetFont(size: 14, weight: .medium, locale: entry.locale)
            Text(widgetLS("widget.open_app", locale: entry.locale))
                .widgetFont(.caption2, locale: entry.locale)
                .opacity(0.6)
        }
        .foregroundStyle(.white)
        .multilineTextAlignment(.center)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func page(model: HomePageWidgetModel, ink: Color) -> some View {
        let slot = model.slots[model.selectedIndex]
        return VStack(spacing: 0) {
            orb(slot: slot, showsCountdown: model.showsCountdown, ink: ink)
            Spacer(minLength: 4)
            WidgetMeridiemText(text: slot.time, size: 64, weight: .light, meridiemScale: 0.34, locale: entry.locale)
                .foregroundStyle(ink)
                .lineLimit(1)
                .minimumScaleFactor(0.5)
            // A blank line for Sunrise keeps the layout still when switching letters.
            WidgetMeridiemText(text: subtitle(for: slot), size: 18, weight: .regular, meridiemScale: 0.62, locale: entry.locale)
                .foregroundStyle(ink.opacity(0.78))
                .lineLimit(1)
                .minimumScaleFactor(0.65)
            Spacer(minLength: 4)
            Text(slot.name)
                .widgetFont(size: 26, locale: entry.locale)
                .foregroundStyle(ink)
                .lineLimit(1)
                .minimumScaleFactor(0.6)
            letterPicker(model: model, ink: ink)
                .padding(.top, 6)
        }
        .padding(.horizontal, 16)
        .padding(.top, 18)
        .padding(.bottom, 10)
        .frame(maxWidth: .infinity, maxHeight: .infinity)
    }

    private func subtitle(for slot: HomePageWidgetModel.Slot) -> String {
        guard let first = slot.iqamahs.first else { return " " }
        if slot.isJummah { return "\(slot.name) 2: \(first)" }
        return String(format: widgetLS("widget.iqamah_format", locale: entry.locale), slot.iqamahs.joined(separator: ", "))
    }

    private func orb(slot: HomePageWidgetModel.Slot, showsCountdown: Bool, ink: Color) -> some View {
        let state = entry.state
        let target = state.targetDate.flatMap { $0 > entry.date ? $0 : nil }

        // A toggle, not a button: iOS draws both faces ahead of time and swaps them as soon as you tap.
        return Toggle(isOn: showsCountdown, intent: SetHomePageCountdownIntent(shows: !showsCountdown)) {
            Text(slot.name)
        }
        .toggleStyle(HomePageOrbStyle { isOn in
            orbFace(slot: slot, countdown: isOn ? target : nil, ink: ink)
        })
    }

    private func orbFace(slot: HomePageWidgetModel.Slot, countdown: Date?, ink: Color) -> some View {
        let state = entry.state
        return ZStack {
            Circle().stroke(ink.opacity(countdown == nil ? 0.24 : 0.42), lineWidth: 1)
            Circle().stroke(ink.opacity(0.08), lineWidth: 0.8).padding(3)

            if let countdown {
                Circle()
                    .trim(from: 0, to: progress(to: countdown))
                    .stroke(ink.opacity(0.6), style: StrokeStyle(lineWidth: 2.5, lineCap: .round))
                    .rotationEffect(.degrees(-90))

                VStack(spacing: 2) {
                    Text(widgetLS(
                        state.targetDate == state.iqamahDate ? "widget.countdown.iqamah_in" : "widget.countdown.adhan_in",
                        locale: entry.locale
                    ))
                    .widgetFont(size: 9, weight: .semibold, locale: entry.locale)
                    .foregroundStyle(ink.opacity(0.6))
                    Text(timerInterval: entry.date...countdown, countsDown: true)
                        .widgetFont(size: 20, weight: .medium, locale: entry.locale)
                        .monospacedDigit()
                        .multilineTextAlignment(.center)
                        .foregroundStyle(ink)
                        .environment(\.locale, Locale(identifier: "en_GB"))
                }
                .lineLimit(1)
                .minimumScaleFactor(0.6)
                .padding(.horizontal, 10)
            } else {
                WidgetPrayerSunPhaseIcon(prayerId: slot.id, color: ink, size: 84)
            }
        }
        .frame(width: 108, height: 108)
        .contentShape(Circle())
    }

    private func progress(to target: Date) -> Double {
        guard let start = entry.state.progressStartDate, target > start else { return 0 }
        return min(1, max(0, entry.date.timeIntervalSince(start) / target.timeIntervalSince(start)))
    }

    private func letterPicker(model: HomePageWidgetModel, ink: Color) -> some View {
        HStack(spacing: 0) {
            ForEach(Array(model.slots.enumerated()), id: \.element.id) { index, slot in
                let isSelected = index == model.selectedIndex
                Button(intent: SelectHomePagePrayerIntent(prayerId: slot.id)) {
                    VStack(spacing: 3) {
                        Text(slot.letter)
                            .widgetFont(size: 20, weight: isSelected ? .semibold : .regular, locale: entry.locale)
                            .foregroundStyle(ink.opacity(isSelected ? 1 : 0.38))
                        Circle()
                            .fill(ink.opacity(index == model.currentIndex ? 0.9 : 0))
                            .frame(width: 4, height: 4)
                    }
                    .frame(maxWidth: .infinity, minHeight: 40)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel(slot.name)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .padding(.horizontal, 12)
    }
}

/// Draws the orb's two faces for the countdown toggle.
private struct HomePageOrbStyle<Face: View>: ToggleStyle {
    @ViewBuilder let face: (Bool) -> Face

    func makeBody(configuration: Configuration) -> some View {
        face(configuration.isOn)
    }
}
