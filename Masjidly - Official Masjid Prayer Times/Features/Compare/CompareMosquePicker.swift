import SwiftUI

/// Multi-select masjid picker for Compare. Pick a country, then a city, then tick masjids in that city.
struct CompareMosquePicker: View {
    let mosques: [Mosque]
    let homeMosqueId: String?
    let model: CompareViewModel
    let timeTheme: HomeDesign.TimeTheme
    let appearance: HomeDesign.ResolvedTheme
    let locale: Locale

    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    @State private var countryKey: String
    @State private var cityKey: String
    @State private var openField: Field?

    private enum Field { case country, city }

    init(
        mosques: [Mosque],
        homeMosqueId: String?,
        model: CompareViewModel,
        timeTheme: HomeDesign.TimeTheme,
        appearance: HomeDesign.ResolvedTheme,
        locale: Locale
    ) {
        self.mosques = mosques
        self.homeMosqueId = homeMosqueId
        self.model = model
        self.timeTheme = timeTheme
        self.appearance = appearance
        self.locale = locale
        let visible = MosqueDefaults.visibleMosques(mosques)
        let home = visible.first { $0.id == homeMosqueId }
        let country = home.map(MosqueDefaults.countryGroupingKey(for:))
            ?? MosqueDefaults.countryOptions(from: visible).first?.key ?? ""
        let city = home?.cityGroupingKey
            ?? MosqueDefaults.cityOptions(from: visible, countryKey: country).first?.key ?? ""
        _countryKey = State(initialValue: country)
        _cityKey = State(initialValue: city)
    }

    private var visible: [Mosque] { MosqueDefaults.visibleMosques(mosques) }

    private var countryOptions: [(key: String, label: String)] {
        MosqueDefaults.countryOptions(from: visible)
    }

    private var cityOptions: [(key: String, label: String)] {
        MosqueDefaults.cityOptions(from: visible, countryKey: countryKey)
    }

    private var cityMosques: [Mosque] {
        let inCountry = MosqueDefaults.mosques(inCountryGroupingKey: countryKey, mosques: visible)
        let inCity = MosqueDefaults.mosques(inCityGroupingKey: cityKey, mosques: inCountry)
        let query = search.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !query.isEmpty else { return inCity }
        return inCity.filter { $0.name.localizedCaseInsensitiveContains(query) }
    }

    var body: some View {
        VStack(spacing: 0) {
            header
                .padding(.horizontal, 20)
                .padding(.top, 20)
            // Everything under the header scrolls, so an open country or city list cannot run off the sheet.
            ScrollView {
                VStack(spacing: 0) {
                    VStack(spacing: 0) {
                        pickerField(
                            .country,
                            title: compareLS("settings.country.picker", locale: locale),
                            options: countryOptions,
                            selected: countryKey,
                            placeholder: "Search countries…"
                        ) { key in
                            countryKey = key
                            cityKey = MosqueDefaults.cityOptions(from: visible, countryKey: key).first?.key ?? ""
                        }
                        Rectangle()
                            .fill(appearance.textColor.opacity(0.12))
                            .frame(height: 0.5)
                        pickerField(
                            .city,
                            title: compareLS("settings.city.picker", locale: locale),
                            options: cityOptions,
                            selected: cityKey,
                            placeholder: "Search cities…"
                        ) { key in
                            cityKey = key
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.top, 8)
                    searchField
                        .padding(.horizontal, 20)
                        .padding(.top, 8)
                    if !model.canAddMore {
                        Text(compareLS("compare.limit", locale: locale))
                            .appFont(size: 13, weight: .medium)
                            .foregroundStyle(appearance.textColor.opacity(0.7))
                            .padding(.top, 8)
                    }
                    LazyVStack(alignment: .leading, spacing: 0) {
                        ForEach(cityMosques) { mosque in
                            row(mosque)
                        }
                    }
                    .padding(.top, 8)
                    .padding(.bottom, 24)
                }
            }
        }
        .compareSheetBackground(appearance.sky)
        .preferredColorScheme(appearance.usesLightForeground ? .dark : .light)
        .presentationDetents(detents)
    }

    /// Below full height on iOS 26, where a full height sheet turns solid instead of Liquid Glass.
    private var detents: Set<PresentationDetent> {
        if #available(iOS 26.0, *) { return [.fraction(0.75)] }
        return [.large]
    }

    private var header: some View {
        HStack {
            Text(compareLS("compare.add", locale: locale))
                .appFont(size: 20, weight: .semibold)
                .foregroundStyle(appearance.textColor)
            Spacer()
            CompareDoneButton(appearance: appearance, locale: locale) {
                dismiss()
            }
            .accessibilityIdentifier("Compare.Picker.Done")
        }
    }

    private func pickerField(
        _ field: Field,
        title: String,
        options: [(key: String, label: String)],
        selected: String,
        placeholder: String,
        onSelect: @escaping (String) -> Void
    ) -> some View {
        SearchablePickerField(
            title: title,
            value: options.first { $0.key == selected }?.label ?? "",
            options: options.map { SearchablePickerOption(id: $0.key, label: $0.label) },
            selectedId: selected,
            timeTheme: timeTheme,
            searchPlaceholder: placeholder,
            titleFontSize: 16,
            valueFontSize: 16,
            minRowHeight: 44,
            isOpen: openField == field,
            onToggle: {
                withAnimation(SearchablePickerField.expandAnimation) {
                    openField = openField == field ? nil : field
                }
            },
            onSelect: { id in
                onSelect(id)
                withAnimation(SearchablePickerField.expandAnimation) { openField = nil }
            }
        )
    }

    private var searchField: some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .foregroundStyle(appearance.textColor.opacity(0.6))
            TextField(compareLS("compare.search", locale: locale), text: $search)
                .appFont(size: 16)
                .foregroundStyle(appearance.textColor)
                .autocorrectionDisabled()
                .accessibilityIdentifier("Compare.Picker.Search")
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 10)
        .homeGlass(in: Capsule(), fallback: appearance.textColor.opacity(0.1))
    }

    private func row(_ mosque: Mosque) -> some View {
        let listed = model.isListed(mosque)
        let isYours = model.isYours(mosque)
        let disabled = isYours || (!listed && !model.canAddMore)
        return Button {
            if listed {
                model.remove(mosque)
            } else {
                model.add(mosque)
            }
        } label: {
            HStack(spacing: 12) {
                Text(mosque.name)
                    .appFont(size: 16, weight: mosque.id == homeMosqueId ? .semibold : .regular)
                    .foregroundStyle(appearance.textColor)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 8)
                Image(systemName: listed ? "checkmark.circle.fill" : "circle")
                    .foregroundStyle(listed ? HomeDesign.Colors.accent : appearance.textColor.opacity(0.4))
            }
            .padding(.horizontal, 20)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
            .opacity(isYours ? 0.6 : (disabled ? 0.4 : 1))
        }
        .buttonStyle(.hapticPlain)
        .disabled(disabled)
        .accessibilityAddTraits(listed ? .isSelected : [])
        .accessibilityIdentifier("Compare.Picker.Row.\(mosque.slug)")
    }
}

/// Done button for the Compare sheets: Liquid Glass like the date sheet's, a solid capsule before iOS 26.
struct CompareDoneButton: View {
    let appearance: HomeDesign.ResolvedTheme
    let locale: Locale
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            Text(compareLS("compare.done", locale: locale))
                .appFont(size: 16, weight: .semibold)
                .foregroundStyle(textColor)
                .padding(.horizontal, 18)
                .padding(.vertical, 8)
                .frame(minHeight: minHeight)
                .homeGlass(in: Capsule(), fallback: appearance.textColor.opacity(0.92))
        }
        .buttonStyle(.hapticPlain)
    }

    /// A full size target for the glass button. Earlier systems keep the compact capsule.
    private var minHeight: CGFloat? {
        if #available(iOS 26.0, *) { return 44 }
        return nil
    }

    private var textColor: Color {
        if #available(iOS 26.0, *) { return appearance.textColor }
        return appearance.usesLightForeground ? .black : .white
    }
}

extension View {
    /// Leaves an iOS 26 sheet's own Liquid Glass showing; earlier systems get the sky behind it.
    @ViewBuilder
    func compareSheetBackground(_ sky: HomeDesign.SkyTheme) -> some View {
        if #available(iOS 26.0, *) {
            self
        } else {
            background { AtmosphericSkyBackground(sky: sky).ignoresSafeArea() }
        }
    }
}
