import SwiftUI

func compareLS(_ key: String, locale: Locale) -> String {
    LocaleBundle.string(forKey: key, locale: locale)
}

struct CompareView: View {
    let mosques: [Mosque]
    let homeMosque: Mosque?
    let timeTheme: HomeDesign.TimeTheme
    let settings: SettingsStore
    let onOpenMosque: (Mosque) -> Void

    @State private var model: CompareViewModel
    @State private var showingPicker = false
    @Environment(\.dismiss) private var dismiss

    private var locale: Locale { settings.resolvedLocale }
    private var appearance: HomeDesign.ResolvedTheme { settings.resolvedAppearance(for: timeTheme) }

    init(
        mosques: [Mosque],
        homeMosque: Mosque?,
        timeTheme: HomeDesign.TimeTheme,
        settings: SettingsStore,
        store: CompareDataStore,
        initialDate: Date,
        onOpenMosque: @escaping (Mosque) -> Void
    ) {
        self.mosques = mosques
        self.homeMosque = homeMosque
        self.timeTheme = timeTheme
        self.settings = settings
        self.onOpenMosque = onOpenMosque
        _model = State(initialValue: CompareViewModel(
            mosques: mosques,
            homeMosque: homeMosque,
            settings: settings,
            store: store,
            initialDate: initialDate
        ))
    }

    private struct LoadKey: Hashable {
        let mode: CompareMode
        let day: TimeInterval
        let city: String
        let listed: [String]
    }

    private var loadKey: LoadKey {
        LoadKey(
            mode: model.mode,
            day: model.date.timeIntervalSince1970,
            city: model.mode == .byTime ? model.cityKey : "",
            listed: model.mode == .masjids ? model.listedMosques.map(\.id) : []
        )
    }

    var body: some View {
        ZStack {
            AtmosphericSkyBackground(sky: appearance.sky)
                .ignoresSafeArea()

            VStack(spacing: 0) {
                headerBar
                    .padding(.horizontal, 20)
                    .padding(.top, 12)

                modeSwitch
                    .padding(.horizontal, 20)
                    .padding(.top, 10)

                dayStepper
                    .padding(.horizontal, 12)
                    .padding(.top, 4)

                content
            }
        }
        .preferredColorScheme(appearance.usesLightForeground ? .dark : .light)
        .accessibilityIdentifier("Compare.Root")
        .task(id: loadKey) {
            switch model.mode {
            case .masjids: await model.loadMasjids()
            case .byTime: await model.loadFind()
            }
        }
        .onDisappear { model.cancelLoading() }
        .sheet(isPresented: $showingPicker) {
            CompareMosquePicker(
                mosques: mosques,
                homeMosqueId: homeMosque?.id,
                model: model,
                timeTheme: timeTheme,
                appearance: appearance,
                locale: locale
            )
            .environment(\.locale, locale)
            .environment(\.layoutDirection, settings.appLanguage.layoutDirection)
            .environment(\.appFontName, settings.appFontName)
        }
    }

    // MARK: - Chrome

    private var headerBar: some View {
        ZStack {
            Text(compareLS("compare.title", locale: locale))
                .appFont(size: 20, weight: .medium)
                .foregroundStyle(appearance.textColor)
                .accessibilityAddTraits(.isHeader)

            HStack {
                Spacer()
                Button {
                    dismiss()
                } label: {
                    Image(systemName: "xmark")
                        .appFont(size: 16, weight: .bold)
                        .foregroundColor(appearance.textColor)
                        .frame(width: 44, height: 44)
                        .homeGlass(in: Circle(), fallback: appearance.textColor.opacity(0.1))
                }
                .buttonStyle(.hapticPlain)
                .accessibilityIdentifier("Compare.Close")
                .accessibilityLabel(Text(compareLS("compare.close", locale: locale)))
            }
        }
    }

    private var modeSwitch: some View {
        CompareModeControl(
            selection: Binding(get: { model.mode }, set: { model.mode = $0 }),
            titles: [
                compareLS("compare.mode.masjids", locale: locale),
                compareLS("compare.mode.byTime", locale: locale)
            ],
            fontName: settings.appFontName,
            locale: locale
        )
        .accessibilityIdentifier("Compare.ModePicker")
    }

    private var dayStepper: some View {
        HStack {
            stepButton(systemName: "chevron.left", id: "Compare.DayPrev", delta: -1)
            Spacer()
            Text(dayTitle)
                .appFont(size: 17, weight: .medium)
                .foregroundStyle(appearance.textColor)
                .accessibilityIdentifier("Compare.DayTitle")
            Spacer()
            stepButton(systemName: "chevron.right", id: "Compare.DayNext", delta: 1)
        }
    }

    private func stepButton(systemName: String, id: String, delta: Int) -> some View {
        Button {
            model.stepDay(delta)
        } label: {
            Image(systemName: systemName)
                .appFont(size: 16, weight: .medium)
                .foregroundStyle(appearance.textColor)
                .frame(width: 44, height: 44)
        }
        .buttonStyle(.hapticPlain)
        .accessibilityIdentifier(id)
    }

    private var dayTitle: String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = TimeZone(secondsFromGMT: 0)
        formatter.setLocalizedDateFormatFromTemplate("EEEdMMM")
        return formatter.string(from: model.date)
    }

    @ViewBuilder
    private var content: some View {
        switch model.mode {
        case .masjids:
            CompareMasjidsView(
                model: model,
                settings: settings,
                appearance: appearance,
                locale: locale,
                onAdd: { showingPicker = true },
                onOpen: openOnHome
            )
        case .byTime:
            CompareFindView(
                model: model,
                settings: settings,
                appearance: appearance,
                locale: locale,
                onOpen: openOnHome
            )
        }
    }

    private func openOnHome(_ mosque: Mosque) {
        onOpenMosque(mosque)
        dismiss()
    }
}

/// The system segmented control: its Liquid Glass thumb can be dragged and released, which plain buttons cannot do.
private struct CompareModeControl: UIViewRepresentable {
    @Binding var selection: CompareMode
    let titles: [String]
    let fontName: String
    let locale: Locale

    private static let modes: [CompareMode] = [.masjids, .byTime]

    func makeCoordinator() -> Coordinator { Coordinator(selection: $selection) }

    func makeUIView(context: Context) -> UISegmentedControl {
        let control = UISegmentedControl(items: titles)
        control.addTarget(context.coordinator, action: #selector(Coordinator.changed(_:)), for: .valueChanged)
        return control
    }

    func updateUIView(_ control: UISegmentedControl, context: Context) {
        context.coordinator.selection = $selection
        for (index, title) in titles.enumerated() {
            control.setTitle(title, forSegmentAt: index)
        }
        let typeSize = context.environment.dynamicTypeSize
        control.setTitleTextAttributes([.font: font(.regular, typeSize: typeSize)], for: .normal)
        control.setTitleTextAttributes([.font: font(.semibold, typeSize: typeSize)], for: .selected)
        control.semanticContentAttribute = context.environment.layoutDirection == .rightToLeft
            ? .forceRightToLeft
            : .forceLeftToRight
        control.selectedSegmentIndex = Self.modes.firstIndex(of: selection) ?? 0
    }

    /// Taller than the 32pt system default, for a full size touch target.
    func sizeThatFits(_ proposal: ProposedViewSize, uiView: UISegmentedControl, context: Context) -> CGSize? {
        let textHeight = font(.semibold, typeSize: context.environment.dynamicTypeSize).lineHeight
        return CGSize(width: proposal.width ?? uiView.intrinsicContentSize.width, height: max(44, textHeight.rounded(.up) + 16))
    }

    /// Same family, Arabic / Urdu scaling and Dynamic Type as `appFont`, capped so both titles still fit.
    private func font(_ weight: UIFont.Weight, typeSize: DynamicTypeSize) -> UIFont {
        let language = locale.identifier.prefix(2)
        let scale: CGFloat = language == "ur" ? 1.25 : (language == "ar" ? 1.20 : 1)
        let descriptor = UIFontDescriptor(fontAttributes: [
            .family: fontName,
            .traits: [UIFontDescriptor.TraitKey.weight: weight]
        ])
        return UIFontMetrics(forTextStyle: .body).scaledFont(
            for: UIFont(descriptor: descriptor, size: 15 * scale),
            maximumPointSize: 22,
            compatibleWith: UITraitCollection(preferredContentSizeCategory: UIContentSizeCategory(typeSize))
        )
    }

    final class Coordinator: NSObject {
        var selection: Binding<CompareMode>

        init(selection: Binding<CompareMode>) {
            self.selection = selection
        }

        @MainActor @objc func changed(_ control: UISegmentedControl) {
            HapticFeedback.buttonTap()
            selection.wrappedValue = CompareModeControl.modes[control.selectedSegmentIndex]
        }
    }
}
