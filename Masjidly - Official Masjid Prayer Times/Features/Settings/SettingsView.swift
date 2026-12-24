import FamilyControls
import Observation
import SwiftUI
import CoreLocation
import MapKit
import UIKit

private func LS(_ key: String, locale: Locale) -> String {
    LocaleBundle.string(forKey: key, locale: locale)
}

struct SettingsView: View {
    @Bindable var model: SettingsViewModel
    private let dynamicTimeTheme: HomeDesign.TimeTheme
    var onDismiss: (() -> Void)? = nil
    @Environment(SettingsStore.self) private var settings
    @Environment(OnboardingFlowController.self) private var onboarding
    @Environment(AppReviewPromptCoordinator.self) private var reviewPrompt
    @Environment(\.dismiss) private var dismiss
    /// Derive locale directly from the observable SettingsStore so that changing
    /// the in-app language inside this sheet instantly re-localizes every string.
    private var locale: Locale { settings.resolvedLocale }
    @State private var locationAuthStatus: CLAuthorizationStatus = {
        let manager = CLLocationManager()
        return manager.authorizationStatus
    }()
    @State private var closestMosqueLocationProvider = ClosestMosqueLocationProvider()
    @State private var adhanPrayerSettingsExpanded = false
    @State private var iqamahPrayerSettingsExpanded = false
    @State private var prayerGradientSettingsExpanded = false
    @State private var openMosquePicker: MosqueSettingsPicker?
    @State private var selectedAppIcon: AppIconOption = .current
    @State private var prayerFocus = PrayerFocusController.shared
    @State private var prayerFocusPrayersExpanded = false

    private enum MosqueSettingsPicker: String, Identifiable {
        case country, city, mosque
        var id: String { rawValue }
    }
    init(model: SettingsViewModel, timeTheme: HomeDesign.TimeTheme, onDismiss: (() -> Void)? = nil) {
        self.model = model
        self.dynamicTimeTheme = timeTheme
        self.onDismiss = onDismiss
    }

    private var timeTheme: HomeDesign.TimeTheme {
        settings.resolvedTheme(dynamicTheme: dynamicTimeTheme)
    }

    private var currentAppearance: HomeDesign.ResolvedTheme {
        settings.resolvedAppearance(for: timeTheme)
    }

    private var shouldShowLocationRecovery: Bool {
        settings.hideQiblaCompass || locationAuthStatus == .denied || locationAuthStatus == .restricted
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 24) {
                settingsTitleHeaderRow

                settingsSectionBlock(titleKey: "settings.section.mosque.title") {
                    VStack(spacing: 0) {
                        countryPickerRow
                            .padding(.vertical, 12)
                        settingsRowDivider
                        cityPickerRow
                            .padding(.vertical, 12)
                        settingsRowDivider
                        VStack(alignment: .leading, spacing: 14) {
                            mosquePickerRow
                            if let selectedMosque {
                                selectedMosqueQuickLinks(for: selectedMosque)
                            }
                        }
                        .padding(.vertical, 14)
                        if let closestMosque {
                            settingsRowDivider
                            closestMosqueRow(closestMosque)
                                .padding(.vertical, 12)
                        }
                    }
                    .animation(SearchablePickerField.expandAnimation, value: openMosquePicker)
                }

                settingsSectionBlock(titleKey: "settings.section.display.title") {
                    VStack(spacing: 0) {
                        SettingsToggleRow(
                            title: localized("settings.time.24h.title"),
                            isOn: Bindable(settings).uses24HourTime,
                            appearance: currentAppearance
                        )
                        .padding(.vertical, 12)

                        settingsRowDivider
                        SettingsToggleRow(
                            title: localized("settings.iqamah_time.title"),
                            isOn: Bindable(settings).showIqamahTime,
                            appearance: currentAppearance
                        )
                        .padding(.vertical, 12)

                        settingsRowDivider
                        SettingsToggleRow(
                            title: localized("settings.duha_time.title"),
                            isOn: Bindable(settings).showDuhaTime,
                            appearance: currentAppearance
                        )
                        .padding(.vertical, 12)

                        settingsRowDivider
                        hijriCalendarPickerRow
                            .padding(.vertical, 12)

                        if model.supportsMultipleAsrAdhan {
                            settingsRowDivider
                            asrIqamahPickerRow
                                .padding(.vertical, 12)
                        }
                    }
                }

                settingsSectionBlock(titleKey: "settings.section.language.title") {
                    languagePickerRow
                        .padding(.vertical, 12)
                }

                settingsSectionBlock(titleKey: "settings.section.theme.title") {
                    VStack(spacing: 0) {
                        themeModePickerRow
                            .padding(.vertical, 12)
                        if settings.themeMode == .fixed {
                            settingsRowDivider
                            fixedThemePickerRow
                                .padding(.vertical, 12)
                        }
                        settingsRowDivider
                        prayerGradientSettingsSection
                            .padding(.vertical, 12)
                    }
                }

                if UIApplication.shared.supportsAlternateIcons {
                    settingsSectionBlock(titleKey: "settings.section.app_icon.title") {
                        appIconPickerRow
                            .padding(.vertical, 12)
                    }
                }

                settingsSectionBlock(titleKey: "settings.section.qibla.title") {
                    SettingsToggleRow(
                        title: localized("settings.qibla.enabled.title"),
                        isOn: qiblaEnabledBinding,
                        appearance: currentAppearance
                    )
                    .padding(.vertical, 12)
                }

                settingsSectionBlock(titleKey: "settings.closest_mosque.directions") {
                    directionsAppPickerRow
                        .padding(.vertical, 12)
                }

                if shouldShowLocationRecovery {
                    settingsSectionBlock(titleKey: "settings.section.location.title") {
                        locationRecoveryRow
                            .padding(.vertical, 12)
                    }
                }

                settingsSectionBlock(titleKey: "settings.notifications.title") {
                    VStack(spacing: 0) {
                        SettingsToggleRow(
                            title: localized("settings.notifications.master.title"),
                            isOn: masterNotificationsBinding,
                            appearance: currentAppearance
                        )
                        .padding(.vertical, 12)

                        if settings.notifications.masterEnabled {
                            settingsRowDivider
                            NotificationPrayerToggleSection(
                                title: localized("notification.channel.adhan"),
                                isExpanded: $adhanPrayerSettingsExpanded,
                                isOn: adhanNotificationsBinding,
                                appearance: currentAppearance
                            ) {
                                ForEach(Array(AdhanPrayerToggleKey.allCases.enumerated()), id: \.element.rawValue) { index, prayer in
                                    if index > 0 { settingsRowDivider }
                                    NotificationToggleRow(
                                        title: localized(prayer.labelKey),
                                        isOn: adhanPrayerBinding(prayer),
                                        appearance: currentAppearance
                                    )
                                    .padding(.vertical, 12)
                                }
                            }
                            settingsRowDivider
                            NotificationPrayerToggleSection(
                                title: localized("notification.channel.iqamah"),
                                isExpanded: $iqamahPrayerSettingsExpanded,
                                isOn: iqamahNotificationsBinding,
                                appearance: currentAppearance
                            ) {
                                ForEach(Array(IqamahPrayerToggleKey.allCases.enumerated()), id: \.element.rawValue) { index, prayer in
                                    if index > 0 { settingsRowDivider }
                                    NotificationToggleRow(
                                        title: localized(prayer.labelKey),
                                        isOn: iqamahPrayerBinding(prayer),
                                        appearance: currentAppearance
                                    )
                                    .padding(.vertical, 12)
                                }
                            }
                            settingsRowDivider
                            adhanReminderPickerRow
                                .padding(.vertical, 12)
                            settingsRowDivider
                            iqamahReminderPickerRow
                                .padding(.vertical, 12)
                        }
                    }
                }

                settingsSectionBlock(titleKey: "settings.prayer_focus.title") {
                    prayerFocusSection
                }

                settingsSectionBlock(titleKey: "settings.section.contact.title") {
                    VStack(spacing: 10) {
                        contactActionButton(
                            title: localized("settings.contact.feedback.title")
                        ) {
                            openSupportEmail(.feedback)
                        }
                        contactActionButton(
                            title: localized("settings.contact.prayer_times.title")
                        ) {
                            openSupportEmail(.prayerTimes)
                        }
                        contactActionButton(
                            title: localized("settings.contact.request_masjid.title")
                        ) {
                            openSupportEmail(.requestMasjid)
                        }
                        contactActionButton(title: localized("settings.legal.privacy")) {
                            guard let url = URL(string: "https://masjidly.com/masjidly/privacy") else { return }
                            UIApplication.shared.open(url)
                        }
                    }
                }

                #if DEBUG
                settingsSectionBlock(titleKey: "settings.section.development.title") {
                    VStack(spacing: 10) {
                        Button {
                            onboarding.restartTutorialFromDeveloperTools()
                            onDismiss?()
                            dismiss()
                        } label: {
                            developmentChrome {
                                Text(localized("settings.development.test_tutorial"))
                                    .appFont(size: 17, weight: .medium)
                                    .foregroundColor(currentAppearance.textColor)
                                    .multilineTextAlignment(.leading)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.hapticPlain)

                        ForEach(TestNotificationType.allCases, id: \.rawValue) { testType in
                            Button {
                                Task { await model.fireTestNotification(testType) }
                            } label: {
                                developmentChrome {
                                    HStack(alignment: .center, spacing: 12) {
                                        Text(testNotificationTitle(testType))
                                            .appFont(size: 17, weight: .medium)
                                            .foregroundColor(currentAppearance.textColor)
                                        Spacer(minLength: 8)
                                        Text(testDescription(testType))
                                            .appFont(size: 13, weight: .regular)
                                            .foregroundColor(currentAppearance.textColor.opacity(0.55))
                                            .multilineTextAlignment(.trailing)
                                    }
                                }
                            }
                            .buttonStyle(.hapticPlain)
                        }

                        Button {
                            NotificationCenter.default.post(name: .masjidlyShowWhatsNew, object: nil)
                            onDismiss?()
                            dismiss()
                        } label: {
                            developmentChrome {
                                Text("Test What's New")
                                    .appFont(size: 17, weight: .medium)
                                    .foregroundColor(currentAppearance.textColor)
                                    .multilineTextAlignment(.leading)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.hapticPlain)

                        Button {
                            NotificationCenter.default.post(name: .masjidlyShowUpdatePrompt, object: nil)
                            onDismiss?()
                            dismiss()
                        } label: {
                            developmentChrome {
                                Text("Test Update Prompt")
                                    .appFont(size: 17, weight: .medium)
                                    .foregroundColor(currentAppearance.textColor)
                                    .multilineTextAlignment(.leading)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.hapticPlain)

                        Button {
                            NotificationCenter.default.post(name: .masjidlyShowTimetableChangePreview, object: nil)
                            onDismiss?()
                            dismiss()
                        } label: {
                            developmentChrome {
                                Text("Test Timetable Changes")
                                    .appFont(size: 17, weight: .medium)
                                    .foregroundColor(currentAppearance.textColor)
                                    .multilineTextAlignment(.leading)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.hapticPlain)

                        Button {
                            Task { await model.fireTestIqamahChangeNotification() }
                        } label: {
                            developmentChrome {
                                HStack(alignment: .center, spacing: 12) {
                                    Text("Test Iqamah Change Notification")
                                        .appFont(size: 17, weight: .medium)
                                        .foregroundColor(currentAppearance.textColor)
                                        .multilineTextAlignment(.leading)
                                    Spacer(minLength: 8)
                                    Text("In 5 seconds")
                                        .appFont(size: 13, weight: .regular)
                                        .foregroundColor(currentAppearance.textColor.opacity(0.55))
                                        .multilineTextAlignment(.trailing)
                                }
                            }
                        }
                        .buttonStyle(.hapticPlain)

                        Button {
                            NotificationCenter.default.post(name: .masjidlyShowClosestMosquePrompt, object: nil)
                            onDismiss?()
                            dismiss()
                        } label: {
                            developmentChrome {
                                Text("Test Nearest Mosque Prompt")
                                    .appFont(size: 17, weight: .medium)
                                    .foregroundColor(currentAppearance.textColor)
                                    .multilineTextAlignment(.leading)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.hapticPlain)

                        Button {
                            reviewPrompt.resetAndPresentEnjoymentPromptForTesting()
                            onDismiss?()
                            dismiss()
                        } label: {
                            developmentChrome {
                                Text(localized("settings.development.test_review_prompt"))
                                    .appFont(size: 17, weight: .medium)
                                    .foregroundColor(currentAppearance.textColor)
                                    .multilineTextAlignment(.leading)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                            }
                        }
                        .buttonStyle(.hapticPlain)
                    }
                }
                #endif
            }
            .padding(.horizontal, 22)
            .padding(.bottom, 32)
        }
        .scrollContentBackground(.hidden)
        .background(settingsBackground)
        .preferredColorScheme(currentAppearance.usesLightForeground ? .dark : .light)
        .accessibilityIdentifier("tabSettings")
        .task {
            await model.load()
        }
        .onAppear {
            locationAuthStatus = CLLocationManager().authorizationStatus
            if !settings.hideQiblaCompass {
                closestMosqueLocationProvider.start()
            } else {
                closestMosqueLocationProvider.clear()
            }
        }
        .onReceive(NotificationCenter.default.publisher(for: UIApplication.willEnterForegroundNotification)) { _ in
            locationAuthStatus = CLLocationManager().authorizationStatus
            if !settings.hideQiblaCompass {
                closestMosqueLocationProvider.start()
            }
        }
        .onChange(of: settings.hideQiblaCompass) { _, isHidden in
            if isHidden {
                closestMosqueLocationProvider.clear()
            } else {
                locationAuthStatus = CLLocationManager().authorizationStatus
                closestMosqueLocationProvider.start()
            }
        }

    }

    private func localized(_ key: String) -> String {
        LS(key, locale: locale)
    }

    private var settingsTitleHeaderRow: some View {
        HStack(alignment: .center, spacing: 16) {
            Text(localized("settings.navigation.title"))
                .appFont(size: 34, weight: .bold)
                .foregroundColor(currentAppearance.textColor)
                .multilineTextAlignment(.leading)
            Spacer(minLength: 8)
            Button {
                onDismiss?()
                dismiss()
            } label: {
                Image(systemName: "xmark")
                    .appFont(size: 16, weight: .bold)
                    .foregroundColor(currentAppearance.textColor)
                    .frame(width: 44, height: 44)
                    .homeGlass(in: Circle(), fallback: currentAppearance.textColor.opacity(0.1))
            }
            .buttonStyle(.hapticPlain)
            .accessibilityIdentifier("Onboarding.SettingsClose")
        }
        .padding(.bottom, 4)
    }

    private func settingsSectionBlock(titleKey: String, @ViewBuilder content: () -> some View) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            sectionCaption(localized(titleKey))
            content()
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private var settingsRowDivider: some View {
        Rectangle()
            .fill(currentAppearance.textColor.opacity(0.18))
            .frame(height: 0.5)
    }

    private func sectionCaption(_ title: String) -> some View {
        Text(title)
            .appFont(size: 13, weight: .semibold)
            .foregroundColor(currentAppearance.textColor.opacity(0.52))
            .textCase(.uppercase)
            .tracking(0.4)
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
            .padding(.bottom, 4)
    }

    @ViewBuilder
    private var locationRecoveryRow: some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(localized("settings.location.recovery.message"))
                .appFont(size: 15, weight: .regular)
                .foregroundColor(currentAppearance.textColor.opacity(0.8))
                .fixedSize(horizontal: false, vertical: true)

            Button {
                if locationAuthStatus == .notDetermined {
                    let manager = CLLocationManager()
                    manager.requestWhenInUseAuthorization()
                    locationAuthStatus = .notDetermined
                } else {
                    UIApplication.shared.open(URL(string: UIApplication.openSettingsURLString)!)
                }
            } label: {
                Text(locationButtonLabel)
                    .appFont(size: 16, weight: .semibold)
                    .foregroundColor(currentAppearance.settingsActionButtonForeground)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 14)
                    .homeGlass(
                        in: RoundedRectangle(cornerRadius: 14, style: .continuous),
                        tint: currentAppearance.settingsActionButtonBackground,
                        fallback: currentAppearance.settingsActionButtonBackground
                    )
            }
            .buttonStyle(.hapticPlain)
            .accessibilityIdentifier("Settings.LocationRecoveryAction")
        }
    }

    private var locationButtonLabel: String {
        switch locationAuthStatus {
        case .notDetermined:
            localized("settings.location.allow")
        default:
            localized("settings.location.open_settings")
        }
    }

    private var qiblaEnabledBinding: Binding<Bool> {
        Binding(
            get: { !settings.hideQiblaCompass },
            set: { isEnabled in
                settings.hideQiblaCompass = !isEnabled
                if isEnabled, locationAuthStatus == .notDetermined {
                    CLLocationManager().requestWhenInUseAuthorization()
                    locationAuthStatus = CLLocationManager().authorizationStatus
                }
            }
        )
    }

    @ViewBuilder
    private func insetListRowChrome<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        content()
            .padding(.horizontal, 16)
            .padding(.vertical, 14)
            .frame(maxWidth: .infinity, alignment: .leading)
            .homeGlass(
                in: RoundedRectangle(cornerRadius: 14, style: .continuous),
                fallback: currentAppearance.textColor.opacity(0.14),
                fallbackStroke: currentAppearance.textColor.opacity(0.22),
                fallbackStrokeWidth: 1
            )
    }

    private func contactActionButton(title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            insetListRowChrome {
                Text(title)
                    .appFont(size: 17, weight: .medium)
                    .foregroundColor(currentAppearance.textColor)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
        }
        .buttonStyle(.hapticPlain)
    }

    private func openSupportEmail(_ category: MasjidlySupportMail.Category) {
        let mosqueName: String? = {
            guard let id = settings.selectedMosqueId else { return nil }
            return model.mosques.first { $0.id == id }?.name
        }()
        let ctx = MasjidlySupportMail.currentContext(mosqueName: mosqueName)
        guard let url = MasjidlySupportMail.mailtoURL(category: category, locale: locale, context: ctx) else { return }
        UIApplication.shared.open(url)
    }

    #if DEBUG
    @ViewBuilder
    private func developmentChrome<Content: View>(@ViewBuilder content: () -> Content) -> some View {
        insetListRowChrome(content: content)
    }

    private func testNotificationTitle(_ type: TestNotificationType) -> String {
        let format = localized("settings.development.test_notification_format")
        let name: String
        switch type {
        case .adhan: name = localized("notification.channel.adhan")
        case .iqamah: name = localized("notification.channel.iqamah")
        case .reminder: name = localized("settings.development.notification_type.reminder")
        case .all: name = localized("settings.development.notification_type.all")
        }
        return String(format: format, locale: locale, arguments: [name])
    }

    private func testDescription(_ type: TestNotificationType) -> String {
        switch type {
        case .adhan, .iqamah, .reminder: return localized("settings.development.instant")
        case .all: return localized("settings.development.three_instant")
        }
    }
    #endif

    private var countryOptions: [(key: String, label: String)] {
        MosqueDefaults.countryOptions(from: model.mosques)
    }

    private var effectiveCountryGroupingKey: String {
        if let k = settings.selectedCountryGroupingKey,
           !MosqueDefaults.mosques(inCountryGroupingKey: k, mosques: model.mosques).isEmpty {
            // Canonicalise (e.g. stored UNKNOWN -> unknown) so picker option
            // IDs, which use the canonical form, always match for display.
            return MosqueDefaults.normalizedCountryGroupingKey(k)
        }
        if let id = settings.selectedMosqueId,
           let m = model.mosques.first(where: { $0.id == id }) {
            return MosqueDefaults.countryGroupingKey(for: m)
        }
        return countryOptions.first?.key ?? ""
    }

    private var cityOptions: [(key: String, label: String)] {
        MosqueDefaults.cityOptions(from: model.mosques, countryKey: effectiveCountryGroupingKey)
    }

    private var effectiveCityGroupingKey: String {
        // Resolve legacy stored keys (no country scope) within the effective country.
        if let k = settings.selectedCityGroupingKey,
           let resolved = MosqueDefaults.resolvedCityGroupingKey(
               k, countryKey: effectiveCountryGroupingKey, mosques: model.mosques
           ) {
            return resolved
        }
        // Only fall back to the selected mosque's city when it belongs to the
        // effective country; otherwise that city is not among this country's options.
        if let id = settings.selectedMosqueId,
           let m = model.mosques.first(where: { $0.id == id }),
           MosqueDefaults.countryGroupingKey(for: m)
               == MosqueDefaults.normalizedCountryGroupingKey(effectiveCountryGroupingKey) {
            return m.cityGroupingKey
        }
        return cityOptions.first?.key ?? ""
    }

    private var mosquesInSelectedCity: [Mosque] {
        let countryMosques = MosqueDefaults.mosques(inCountryGroupingKey: effectiveCountryGroupingKey, mosques: model.mosques)
        let key = effectiveCityGroupingKey
        guard !key.isEmpty else { return countryMosques }
        return MosqueDefaults.mosques(inCityGroupingKey: key, mosques: countryMosques)
    }

    private var closestMosque: Mosque? {
        guard !settings.hideQiblaCompass,
              locationAuthStatus == .authorizedWhenInUse || locationAuthStatus == .authorizedAlways,
              let userLocation = closestMosqueLocationProvider.currentLocation else {
            return nil
        }
        return model.mosques.min { lhs, rhs in
            let lhsLocation = CLLocation(latitude: lhs.lat, longitude: lhs.lng)
            let rhsLocation = CLLocation(latitude: rhs.lat, longitude: rhs.lng)
            return lhsLocation.distance(from: userLocation) < rhsLocation.distance(from: userLocation)
        }
    }

    private func closestMosqueText(for mosqueName: String) -> String {
        "Closest mosque: \(mosqueName)"
    }

    private func closestMosqueRow(_ mosque: Mosque) -> some View {
        VStack(spacing: 10) {
            Text(closestMosqueText(for: mosque.name))
                .appFont(size: 14, weight: .regular)
                .foregroundColor(currentAppearance.textColor.opacity(0.8))
                .multilineTextAlignment(.center)
                .frame(maxWidth: .infinity, alignment: .center)

            closestMosqueActionButton(
                title: localized("Use closest mosque"),
                accessibilityIdentifier: "Settings.UseClosestMosque"
            ) {
                Task { await model.selectMosque(mosque) }
            }

            closestMosqueActionButton(
                title: localized("settings.closest_mosque.directions"),
                accessibilityIdentifier: "Settings.ClosestMosqueDirections"
            ) {
                openDirections(to: mosque)
            }
        }
        .padding(.horizontal, 16)
    }

    private func closestMosqueActionButton(
        title: String,
        accessibilityIdentifier: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(title)
                .appFont(size: 15, weight: .semibold)
                .foregroundColor(currentAppearance.textColor)
                .frame(maxWidth: .infinity)
                .padding(.vertical, 12)
                .homeGlass(
                    in: RoundedRectangle(cornerRadius: 14, style: .continuous),
                    fallback: currentAppearance.textColor.opacity(0.14),
                    fallbackStroke: currentAppearance.textColor.opacity(0.22),
                    fallbackStrokeWidth: 1
                )
        }
        .buttonStyle(.hapticPlain)
        .accessibilityIdentifier(accessibilityIdentifier)
    }

    private var availableDirectionsApps: [DirectionsApp] {
        DirectionsApp.allCases.filter { app in
            guard app != .appleMaps,
                  let url = directionsAppURL(for: app, mosque: nil) else {
                return app == .appleMaps
            }
            return UIApplication.shared.canOpenURL(url)
        }
    }

    private var selectedDirectionsApp: DirectionsApp {
        availableDirectionsApps.contains(settings.directionsApp) ? settings.directionsApp : .appleMaps
    }

    private var directionsAppPickerRow: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(localized("settings.directions.app"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)

            Spacer(minLength: 12)

            Picker("", selection: Binding(
                get: { selectedDirectionsApp },
                set: { settings.directionsApp = $0 }
            )) {
                ForEach(availableDirectionsApps) { app in
                    Text(app.displayName)
                        .appFont(size: 17)
                        .tag(app)
                }
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
        }
        .frame(minHeight: 44)
    }

    private func openDirections(to mosque: Mosque) {
        let app = selectedDirectionsApp
        if app == .appleMaps {
            let destination = MKMapItem(
                placemark: MKPlacemark(
                    coordinate: CLLocationCoordinate2D(latitude: mosque.lat, longitude: mosque.lng)
                )
            )
            destination.name = mosque.name
            destination.openInMaps(launchOptions: [
                MKLaunchOptionsDirectionsModeKey: MKLaunchOptionsDirectionsModeDriving
            ])
            return
        }

        guard let url = directionsAppURL(for: app, mosque: mosque) else { return }
        UIApplication.shared.open(url)
    }

    private func directionsAppURL(for app: DirectionsApp, mosque: Mosque?) -> URL? {
        let coordinate = mosque.map { "\($0.lat),\($0.lng)" } ?? ""
        var components = URLComponents()

        switch app {
        case .appleMaps:
            return nil
        case .googleMaps:
            components.scheme = "comgooglemaps"
            components.host = ""
            components.queryItems = mosque.map { _ in
                [URLQueryItem(name: "daddr", value: coordinate), URLQueryItem(name: "directionsmode", value: "driving")]
            }
        case .waze:
            components.scheme = "waze"
            components.host = ""
            components.queryItems = mosque.map { _ in
                [URLQueryItem(name: "ll", value: coordinate), URLQueryItem(name: "navigate", value: "yes")]
            }
        case .citymapper:
            components.scheme = "citymapper"
            components.host = "directions"
            components.queryItems = mosque.map {
                [URLQueryItem(name: "endcoord", value: coordinate), URLQueryItem(name: "endname", value: $0.name)]
            }
        }

        return components.url
    }

    private var countryPickerRow: some View {
        SearchablePickerField(
            title: localized("settings.country.picker"),
            value: countryOptions.first(where: { $0.key == effectiveCountryGroupingKey })?.label ?? "",
            options: countryOptions.map { SearchablePickerOption(id: $0.key, label: $0.label) },
            selectedId: effectiveCountryGroupingKey,
            timeTheme: timeTheme,
            searchPlaceholder: "Search countries…",
            isOpen: openMosquePicker == .country,
            onToggle: {
                withAnimation(SearchablePickerField.expandAnimation) {
                    openMosquePicker = openMosquePicker == .country ? nil : .country
                }
            },
            onSelect: { key in
                countrySelectionBinding.wrappedValue = key
                withAnimation(SearchablePickerField.expandAnimation) {
                    openMosquePicker = nil
                }
            }
        )
    }

    private var cityPickerRow: some View {
        SearchablePickerField(
            title: localized("settings.city.picker"),
            value: cityOptions.first(where: { $0.key == effectiveCityGroupingKey })?.label ?? "",
            options: cityOptions.map { SearchablePickerOption(id: $0.key, label: $0.label) },
            selectedId: effectiveCityGroupingKey,
            timeTheme: timeTheme,
            searchPlaceholder: "Search cities…",
            isOpen: openMosquePicker == .city,
            onToggle: {
                withAnimation(SearchablePickerField.expandAnimation) {
                    openMosquePicker = openMosquePicker == .city ? nil : .city
                }
            },
            onSelect: { key in
                citySelectionBinding.wrappedValue = key
                withAnimation(SearchablePickerField.expandAnimation) {
                    openMosquePicker = nil
                }
            }
        )
    }

    private var languagePickerRow: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(localized("settings.language.app"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .multilineTextAlignment(.leading)
                .lineLimit(1)
                .layoutPriority(1)
                .fixedSize(horizontal: true, vertical: false)

            Spacer(minLength: 12)

            Picker("", selection: Bindable(settings).appLanguage) {
                ForEach(AppLanguage.allCases) { language in
                    Text(localized(language.displayNameKey))
                        .appFont(size: 17)
                        .tag(language)
                }
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(minHeight: 44)
    }

    private var themeModePickerRow: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(localized("settings.theme.mode"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .multilineTextAlignment(.leading)
                .lineLimit(1)
                .layoutPriority(1)
                .fixedSize(horizontal: true, vertical: false)

            Spacer(minLength: 12)

            Picker("", selection: Bindable(settings).themeMode) {
                ForEach(HomeDesign.ThemeMode.allCases) { mode in
                    Text(themeModeLabel(mode))
                        .appFont(size: 17)
                        .tag(mode)
                }
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(minHeight: 44)
    }

    private var hijriCalendarPickerRow: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(localized("settings.hijri_calendar"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .multilineTextAlignment(.leading)
                .lineLimit(1)
                .layoutPriority(1)
                .fixedSize(horizontal: true, vertical: false)

            Spacer(minLength: 12)

            Picker("", selection: Bindable(settings).hijriCalendar) {
                ForEach(HijriCalendar.allCases) { calendar in
                    Text(localized(calendar == .civil ? "settings.hijri_civil" : "settings.hijri_umm_al_qura"))
                        .appFont(size: 17)
                        .tag(calendar)
                }
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(minHeight: 44)
        .accessibilityIdentifier("Settings.HijriCalendar")
    }

    private var asrIqamahPickerRow: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text("Asr adhan time")
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .multilineTextAlignment(.leading)
                .lineLimit(1)
                .layoutPriority(1)
                .fixedSize(horizontal: true, vertical: false)

            Spacer(minLength: 12)

            Picker("", selection: asrIqamahPreferenceBinding) {
                Text("First Asr (Mithl 1)").appFont(size: 17).tag(AsrIqamahPreference.first)
                Text("Second Asr (Mithl 2)").appFont(size: 17).tag(AsrIqamahPreference.second)
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(minHeight: 44)
    }

    private var asrIqamahPreferenceBinding: Binding<AsrIqamahPreference> {
        Binding(
            get: { settings.asrIqamahPreference },
            set: { value in
                settings.asrIqamahPreference = value
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private var fixedThemePickerRow: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(localized("settings.theme.fixed_theme"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .multilineTextAlignment(.leading)
                .lineLimit(1)
                .layoutPriority(1)
                .fixedSize(horizontal: true, vertical: false)

            Spacer(minLength: 12)

            Picker("", selection: Bindable(settings).fixedTheme) {
                ForEach(HomeDesign.TimeTheme.selectablePrayerThemes) { theme in
                    Text(themeLabel(theme))
                        .appFont(size: 17)
                        .tag(theme)
                }
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .frame(maxWidth: .infinity, alignment: .trailing)
        }
        .frame(minHeight: 44)
    }

    private var appIconPickerRow: some View {
        HStack(spacing: 10) {
            ForEach(AppIconOption.allCases) { option in
                Button {
                    selectedAppIcon = option
                    AppIconOption.apply(option)
                } label: {
                    VStack(spacing: 8) {
                        Image(option.previewAssetName)
                            .resizable()
                            .aspectRatio(1, contentMode: .fit)
                            .frame(width: 56, height: 56)
                            .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                            .overlay {
                                RoundedRectangle(cornerRadius: 13, style: .continuous)
                                    .strokeBorder(
                                        selectedAppIcon == option
                                            ? currentAppearance.textColor
                                            : currentAppearance.textColor.opacity(0.18),
                                        lineWidth: selectedAppIcon == option ? 2.5 : 1
                                    )
                            }
                            .shadow(color: .black.opacity(0.12), radius: 6, y: 3)

                        Text(localized(option.titleKey))
                            .appFont(size: 12, weight: selectedAppIcon == option ? .semibold : .regular)
                            .foregroundColor(currentAppearance.textColor)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(localized(option.titleKey))
                .accessibilityAddTraits(selectedAppIcon == option ? .isSelected : [])
            }
        }
        .onAppear { selectedAppIcon = .current }
    }

    private var prayerGradientSettingsSection: some View {
        CollapsibleSettingsSection(
            title: localized("settings.theme.gradient.section_title"),
            isExpanded: $prayerGradientSettingsExpanded,
            appearance: currentAppearance
        ) {
            VStack(spacing: 8) {
                ForEach(HomeDesign.TimeTheme.configurableGradientThemes) { theme in
                    prayerGradientPickerRow(for: theme)
                }
            }
        }
    }

    private func prayerGradientPickerRow(for theme: HomeDesign.TimeTheme) -> some View {
        let appearance = settings.resolvedAppearance(for: theme)
        let isCustom = settings.skyGradientSet(for: theme) == .custom

        return VStack(spacing: 0) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text(gradientPickerTitle(for: theme))
                    .appFont(size: 17, weight: .regular)
                    .foregroundColor(appearance.textColor)
                    .multilineTextAlignment(.leading)
                    .lineLimit(2)
                    .layoutPriority(1)
                    .fixedSize(horizontal: true, vertical: false)

                Spacer(minLength: 12)

                Picker("", selection: skyGradientSetBinding(for: theme)) {
                    ForEach(HomeDesign.SkyGradientSet.allCases) { set in
                        Text(skyGradientSetLabel(set))
                            .appFont(size: 17)
                            .tag(set)
                    }
                }
                .pickerStyle(.menu)
                .tint(appearance.textColor)
                .frame(maxWidth: .infinity, alignment: .trailing)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)

            if isCustom {
                customGradientColorControls(for: theme, appearance: appearance)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .background {
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .fill(
                    LinearGradient(
                        gradient: appearance.gradient,
                        startPoint: .top,
                        endPoint: .bottom
                    )
                )
        }
        .overlay {
            RoundedRectangle(cornerRadius: 12, style: .continuous)
                .strokeBorder(appearance.textColor.opacity(0.16), lineWidth: 0.5)
        }
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    private func customGradientColorControls(for theme: HomeDesign.TimeTheme, appearance: HomeDesign.ResolvedTheme) -> some View {
        HStack(alignment: .top, spacing: 12) {
            CustomSkyColorPickerCard(
                label: localized("settings.theme.gradient.custom.top"),
                color: customTopColorBinding(for: theme),
                textColor: appearance.textColor
            )
            CustomSkyColorPickerCard(
                label: localized("settings.theme.gradient.custom.bottom"),
                color: customBottomColorBinding(for: theme),
                textColor: appearance.textColor
            )
        }
        .padding(.horizontal, 14)
        .padding(.bottom, 14)
    }

    private func customTopColorBinding(for theme: HomeDesign.TimeTheme) -> Binding<Color> {
        Binding(
            get: { settings.customGradientColors(for: theme).topColor },
            set: { settings.setCustomGradientTopColor($0, for: theme) }
        )
    }

    private func customBottomColorBinding(for theme: HomeDesign.TimeTheme) -> Binding<Color> {
        Binding(
            get: { settings.customGradientColors(for: theme).bottomColor },
            set: { settings.setCustomGradientBottomColor($0, for: theme) }
        )
    }

    private func skyGradientSetBinding(for theme: HomeDesign.TimeTheme) -> Binding<HomeDesign.SkyGradientSet> {
        Binding(
            get: { settings.skyGradientSet(for: theme) },
            set: { settings.setSkyGradientSet($0, for: theme) }
        )
    }

    private func gradientPickerTitle(for theme: HomeDesign.TimeTheme) -> String {
        let format = localized("settings.theme.gradient.prayer_format")
        return String(format: format, locale: locale, arguments: [themeLabel(theme)])
    }

    private func skyGradientSetLabel(_ set: HomeDesign.SkyGradientSet) -> String {
        switch set {
        case .classic: localized("settings.theme.gradient.classic")
        case .set2: localized("settings.theme.gradient.set2")
        case .custom: localized("settings.theme.gradient.custom")
        }
    }

    private func themeModeLabel(_ mode: HomeDesign.ThemeMode) -> String {
        switch mode {
        case .dynamic: localized("settings.theme.mode.dynamic")
        case .fixed: localized("settings.theme.mode.fixed")
        }
    }

    private func themeLabel(_ theme: HomeDesign.TimeTheme) -> String {
        let key: String = switch theme {
        case .fajr: "prayer.fajr"
        case .sunrise: "prayer.sunrise"
        case .dhuhr: "prayer.dhuhr"
        case .asr: "prayer.asr"
        case .maghrib: "prayer.maghrib"
        case .isha: "prayer.isha"
        case .tahajjud: "prayer.tahajjud"
        }
        return localized(key)
    }

    private var selectedMosque: Mosque? {
        if let id = settings.selectedMosqueId,
           let selected = mosquesInSelectedCity.first(where: { $0.id == id }) {
            return selected
        }
        return mosquesInSelectedCity.first
    }

    private var selectedMosqueDisplayName: String {
        selectedMosque?.name ?? ""
    }

    private var mosquePickerRow: some View {
        SearchablePickerField(
            title: localized("settings.mosque.picker"),
            value: selectedMosqueDisplayName,
            options: mosquesInSelectedCity.map { SearchablePickerOption(id: $0.id, label: $0.name) },
            selectedId: mosqueSelectionBinding.wrappedValue,
            timeTheme: timeTheme,
            searchPlaceholder: "Search mosques…",
            minRowHeight: 52,
            multilineValue: true,
            isOpen: openMosquePicker == .mosque,
            onToggle: {
                withAnimation(SearchablePickerField.expandAnimation) {
                    openMosquePicker = openMosquePicker == .mosque ? nil : .mosque
                }
            },
            onSelect: { id in
                mosqueSelectionBinding.wrappedValue = id
                withAnimation(SearchablePickerField.expandAnimation) {
                    openMosquePicker = nil
                }
            }
        )
    }

    private func selectedMosqueQuickLinks(for mosque: Mosque) -> some View {
        HStack(spacing: 28) {
            if let websiteURL = mosqueWebsiteURL(mosque.website) {
                selectedMosqueQuickLinkButton(
                    title: localized("settings.mosque.website"),
                    systemImage: "globe",
                    accessibilityIdentifier: "Settings.SelectedMosqueWebsite"
                ) {
                    UIApplication.shared.open(websiteURL)
                }
            }
            selectedMosqueQuickLinkButton(
                title: localized("settings.closest_mosque.directions"),
                systemImage: "map",
                accessibilityIdentifier: "Settings.SelectedMosqueDirections"
            ) {
                openDirections(to: mosque)
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func selectedMosqueQuickLinkButton(
        title: String,
        systemImage: String,
        accessibilityIdentifier: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 6) {
                Image(systemName: systemImage)
                    .font(.system(size: 14, weight: .regular))
                Text(title)
                    .appFont(size: 14, weight: .regular)
            }
            .foregroundColor(currentAppearance.textColor.opacity(0.55))
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .contentShape(Capsule())
            .homeGlass(in: Capsule(), fallback: .clear)
        }
        .buttonStyle(.hapticPlain)
        .accessibilityIdentifier(accessibilityIdentifier)
    }

    private func mosqueWebsiteURL(_ raw: String?) -> URL? {
        guard let raw = raw?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        if let url = URL(string: raw), url.scheme != nil {
            return url
        }
        return URL(string: "https://\(raw)")
    }

    private var adhanReminderPickerRow: some View {
        HStack(alignment: .center, spacing: 16) {
            Text(localized("settings.reminder.before_adhan"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .frame(maxWidth: .infinity, alignment: .leading)

            Picker("", selection: adhanReminderMinutesBinding) {
                reminderOptionText(nil).tag(nil as Int?)
                reminderOptionText(5).tag(5 as Int?)
                reminderOptionText(10).tag(10 as Int?)
                reminderOptionText(15).tag(15 as Int?)
                reminderOptionText(30).tag(30 as Int?)
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .fixedSize()
        }
        .frame(minHeight: 44)
    }

    private var iqamahReminderPickerRow: some View {
        HStack(alignment: .center, spacing: 16) {
            Text(localized("settings.reminder.before_iqamah"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .frame(maxWidth: .infinity, alignment: .leading)

            Picker("", selection: iqamahReminderMinutesBinding) {
                reminderOptionText(nil).tag(nil as Int?)
                reminderOptionText(5).tag(5 as Int?)
                reminderOptionText(10).tag(10 as Int?)
                reminderOptionText(15).tag(15 as Int?)
                reminderOptionText(30).tag(30 as Int?)
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .fixedSize()
        }
        .frame(minHeight: 44)
    }

    private var countrySelectionBinding: Binding<String> {
        Binding(
            get: { effectiveCountryGroupingKey },
            set: { newKey in
                settings.selectedCountryGroupingKey = newKey
                // Reset city selection when country changes
                let inCountry = MosqueDefaults.mosques(inCountryGroupingKey: newKey, mosques: model.mosques)
                let inCity = MosqueDefaults.mosques(inCityGroupingKey: effectiveCityGroupingKey, mosques: inCountry)
                if inCity.contains(where: { $0.id == settings.selectedMosqueId }) { return }
                guard let first = inCountry.first else { return }
                Task { await model.selectMosque(first) }
            }
        )
    }

    private var citySelectionBinding: Binding<String> {
        Binding(
            get: { effectiveCityGroupingKey },
            set: { newKey in
                settings.selectedCityGroupingKey = newKey
                let inCountry = MosqueDefaults.mosques(inCountryGroupingKey: effectiveCountryGroupingKey, mosques: model.mosques)
                let inCity = MosqueDefaults.mosques(inCityGroupingKey: newKey, mosques: inCountry)
                guard let first = inCity.first else { return }
                if inCity.contains(where: { $0.id == settings.selectedMosqueId }) { return }
                Task { await model.selectMosque(first) }
            }
        )
    }

    private var mosqueSelectionBinding: Binding<String> {
        Binding(
            get: {
                if let id = settings.selectedMosqueId,
                   mosquesInSelectedCity.contains(where: { $0.id == id }) {
                    return id
                }
                return mosquesInSelectedCity.first?.id ?? ""
            },
            set: { id in
                guard let m = mosquesInSelectedCity.first(where: { $0.id == id }) else { return }
                Task { await model.selectMosque(m) }
            }
        )
    }

    private func reminderOptionText(_ minutes: Int?) -> some View {
        let label: String
        if let minutes {
            let format = localized("settings.reminder.minutes_format")
            label = String(format: format, locale: locale, arguments: [minutes])
        } else {
            label = localized("settings.reminder.none")
        }
        return Text(label).appFont(size: 17)
    }

    private var settingsBackground: some View {
        ZStack(alignment: .topTrailing) {
            AtmosphericSkyBackground(sky: currentAppearance.sky)
            Circle()
                .fill(currentAppearance.iconColor.opacity(0.12))
                .frame(width: 420, height: 420)
                .blur(radius: 80)
                .offset(x: 150, y: -100)
        }
        .ignoresSafeArea()
    }

    private var masterNotificationsBinding: Binding<Bool> {
        Binding(
            get: { settings.notifications.masterEnabled },
            set: { newValue in
                var n = settings.notifications
                n.masterEnabled = newValue
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private var adhanNotificationsBinding: Binding<Bool> {
        Binding(
            get: { settings.notifications.adhanEnabled },
            set: { newValue in
                var n = settings.notifications
                n.adhanEnabled = newValue
                if newValue {
                    setAllAdhanPrayerToggles(true, in: &n)
                }
                updateMasterNotificationsFlag(in: &n)
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private var iqamahNotificationsBinding: Binding<Bool> {
        Binding(
            get: { settings.notifications.iqamahEnabled },
            set: { newValue in
                var n = settings.notifications
                n.iqamahEnabled = newValue
                if newValue {
                    setAllIqamahPrayerToggles(true, in: &n)
                }
                updateMasterNotificationsFlag(in: &n)
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private func adhanPrayerBinding(_ prayer: AdhanPrayerToggleKey) -> Binding<Bool> {
        Binding(
            get: { settings.notifications[keyPath: prayer.keyPath] },
            set: { newValue in
                var n = settings.notifications
                n[keyPath: prayer.keyPath] = newValue
                updateMasterNotificationsFlag(in: &n)
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private func iqamahPrayerBinding(_ prayer: IqamahPrayerToggleKey) -> Binding<Bool> {
        Binding(
            get: { settings.notifications[keyPath: prayer.keyPath] },
            set: { newValue in
                var n = settings.notifications
                n[keyPath: prayer.keyPath] = newValue
                updateMasterNotificationsFlag(in: &n)
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private func updateMasterNotificationsFlag(in notifications: inout NotificationSettings) {
        notifications.masterEnabled = notifications.adhanEnabled ||
                                      notifications.iqamahEnabled ||
                                      notifications.preAdhanReminderMinutes != nil ||
                                      notifications.preIqamahReminderMinutes != nil
    }

    private func setAllAdhanPrayerToggles(_ enabled: Bool, in n: inout NotificationSettings) {
        for prayer in AdhanPrayerToggleKey.allCases {
            n[keyPath: prayer.keyPath] = enabled
        }
    }

    private func setAllIqamahPrayerToggles(_ enabled: Bool, in n: inout NotificationSettings) {
        for prayer in IqamahPrayerToggleKey.allCases {
            n[keyPath: prayer.keyPath] = enabled
        }
    }

    private var adhanReminderMinutesBinding: Binding<Int?> {
        Binding(
            get: { settings.notifications.preAdhanReminderMinutes },
            set: { newValue in
                var n = settings.notifications
                n.preAdhanReminderMinutes = newValue
                n.masterEnabled = n.adhanEnabled || 
                                  n.iqamahEnabled || 
                                  n.preAdhanReminderMinutes != nil ||
                                  n.preIqamahReminderMinutes != nil
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    private var iqamahReminderMinutesBinding: Binding<Int?> {
        Binding(
            get: { settings.notifications.preIqamahReminderMinutes },
            set: { newValue in
                var n = settings.notifications
                n.preIqamahReminderMinutes = newValue
                n.masterEnabled = n.adhanEnabled || 
                                  n.iqamahEnabled || 
                                  n.preAdhanReminderMinutes != nil ||
                                  n.preIqamahReminderMinutes != nil
                settings.notifications = n
                Task { await model.onNotificationsChanged() }
            }
        )
    }

    // MARK: - Prayer Focus

    private var prayerFocusSection: some View {
        VStack(alignment: .leading, spacing: 0) {
            SettingsToggleRow(
                title: localized("settings.prayer_focus.enabled.title"),
                isOn: prayerFocusEnabledBinding,
                appearance: currentAppearance
            )
            .padding(.vertical, 12)

            if prayerFocus.settings.isEnabled {
                settingsRowDivider
                // Status depends on the clock; redraw at each minute, when windows start and end.
                TimelineView(.everyMinute) { context in
                    let status = prayerFocus.status(at: context.date)
                    // Scheduled is the normal state; only surface states that need attention.
                    if case .scheduled = status {
                        EmptyView()
                    } else {
                        VStack(alignment: .leading, spacing: 0) {
                            prayerFocusStatusRow(status)
                                .padding(.vertical, 12)
                            settingsRowDivider
                        }
                    }
                }
                prayerFocusAppsRow
                    .padding(.vertical, 12)
                settingsRowDivider
                prayerFocusStartPickerRow
                    .padding(.vertical, 12)
                settingsRowDivider
                prayerFocusDurationPickerRow
                    .padding(.vertical, 12)
                settingsRowDivider
                CollapsibleSettingsSection(
                    title: localized("settings.prayer_focus.prayers.title"),
                    isExpanded: $prayerFocusPrayersExpanded,
                    appearance: currentAppearance
                ) {
                    ForEach(Array(PrayerFocusPrayer.allCases.enumerated()), id: \.element.rawValue) { index, prayer in
                        if index > 0 { settingsRowDivider }
                        NotificationToggleRow(
                            title: localized(prayer.labelKey),
                            isOn: prayerFocusPrayerBinding(prayer),
                            appearance: currentAppearance
                        )
                        .padding(.vertical, 12)
                    }
                }
            }
        }
        .familyActivityPicker(isPresented: $prayerFocus.isPickerPresented, selection: $prayerFocus.selection)
    }

    @ViewBuilder
    private func prayerFocusStatusRow(_ status: PrayerFocusController.Status) -> some View {
        switch status {
        case .off:
            EmptyView()
        case .needsAuthorization:
            VStack(alignment: .leading, spacing: 10) {
                prayerFocusCaption(localized("settings.prayer_focus.status.needs_authorization"))
                contactActionButton(title: localized("settings.prayer_focus.allow_access")) {
                    Task { await prayerFocus.enable() }
                }
            }
        case .needsSelection:
            prayerFocusCaption(localized("settings.prayer_focus.status.needs_selection"))
        case .noUpcomingTimes:
            prayerFocusCaption(localized("settings.prayer_focus.status.no_times"))
        case .failed:
            prayerFocusCaption(localized("settings.prayer_focus.status.failed"))
        case .scheduled:
            EmptyView()
        case .active(let until):
            VStack(alignment: .leading, spacing: 10) {
                prayerFocusCaption(prayerFocusFormat("settings.prayer_focus.status.active_format", until))
                contactActionButton(title: localized("settings.prayer_focus.stop")) {
                    prayerFocus.stopCurrentWindow()
                }
            }
        }
    }

    private var prayerFocusAppsRow: some View {
        Button {
            prayerFocus.isPickerPresented = true
        } label: {
            HStack(alignment: .center, spacing: 16) {
                Text(localized("settings.prayer_focus.choose_apps"))
                    .appFont(size: 17, weight: .regular)
                    .foregroundColor(currentAppearance.textColor)
                    .frame(maxWidth: .infinity, alignment: .leading)
                Text(PrayerFocusController.selectionSummary(prayerFocus.selection, locale: locale, localized: localized))
                    .appFont(size: 17, weight: .regular)
                    .foregroundColor(currentAppearance.textColor.opacity(0.6))
            }
            .frame(minHeight: 44)
            .contentShape(Rectangle())
        }
        .buttonStyle(.hapticPlain)
    }

    private var prayerFocusStartPickerRow: some View {
        HStack(alignment: .center, spacing: 16) {
            Text(localized("settings.prayer_focus.start.title"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .frame(maxWidth: .infinity, alignment: .leading)

            Picker("", selection: $prayerFocus.settings.start) {
                Text(localized("notification.channel.adhan")).appFont(size: 17).tag(PrayerFocusStart.adhan)
                Text(localized("notification.channel.iqamah")).appFont(size: 17).tag(PrayerFocusStart.iqamah)
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .fixedSize()
        }
        .frame(minHeight: 44)
    }

    private var prayerFocusDurationPickerRow: some View {
        HStack(alignment: .center, spacing: 16) {
            Text(localized("settings.prayer_focus.duration.title"))
                .appFont(size: 17, weight: .regular)
                .foregroundColor(currentAppearance.textColor)
                .frame(maxWidth: .infinity, alignment: .leading)

            Picker("", selection: $prayerFocus.settings.durationMinutes) {
                ForEach(PrayerFocusSettings.durationOptions, id: \.self) { minutes in
                    reminderOptionText(minutes).tag(minutes)
                }
            }
            .pickerStyle(.menu)
            .tint(currentAppearance.textColor)
            .fixedSize()
        }
        .frame(minHeight: 44)
    }

    private func prayerFocusCaption(_ text: String) -> some View {
        Text(text)
            .appFont(size: 13, weight: .regular)
            .foregroundColor(currentAppearance.textColor.opacity(0.6))
            .multilineTextAlignment(.leading)
            .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func prayerFocusFormat(_ key: String, _ date: Date) -> String {
        // Device zone with its name shown, so travellers see local time (e.g. "18:30 GMT+3").
        let time = date.formatted(.dateTime.weekday(.abbreviated).hour().minute().timeZone(.specificName(.short)).locale(locale))
        return String(format: localized(key), locale: locale, arguments: [time])
    }

    private var prayerFocusEnabledBinding: Binding<Bool> {
        Binding(
            get: { prayerFocus.settings.isEnabled },
            set: { isOn in
                if isOn {
                    Task { await prayerFocus.enable() }
                } else {
                    prayerFocus.disable()
                }
            }
        )
    }

    private func prayerFocusPrayerBinding(_ prayer: PrayerFocusPrayer) -> Binding<Bool> {
        Binding(
            get: { prayerFocus.settings.prayers.contains(prayer) },
            set: { isOn in
                if isOn {
                    prayerFocus.settings.prayers.insert(prayer)
                } else {
                    prayerFocus.settings.prayers.remove(prayer)
                }
            }
        )
    }

}


private struct SettingsToggleRow: View {
    let title: String
    @Binding var isOn: Bool
    let appearance: HomeDesign.ResolvedTheme

    var body: some View {
        Toggle(isOn: $isOn) {
            Text(title)
                .appFont(size: 17, weight: .regular)
                .foregroundColor(appearance.textColor)
                .multilineTextAlignment(.leading)
        }
        .tint(.black)
        .frame(minHeight: 44)
    }
}

/// Per-prayer Adhan toggle keys for use in the notifications settings section.
private enum AdhanPrayerToggleKey: String, CaseIterable {
    case fajr
    case dhuhrJummah
    case asr
    case maghrib
    case isha

    var keyPath: WritableKeyPath<NotificationSettings, Bool> {
        switch self {
        case .fajr: return \.adhanFajr
        case .dhuhrJummah: return \.adhanDhuhrJummah
        case .asr: return \.adhanAsr
        case .maghrib: return \.adhanMaghrib
        case .isha: return \.adhanIsha
        }
    }

    var labelKey: String {
        switch self {
        case .fajr: return "settings.notification.fajr"
        case .dhuhrJummah: return "settings.notification.dhuhr_jummah"
        case .asr: return "settings.notification.asr"
        case .maghrib: return "settings.notification.maghrib"
        case .isha: return "settings.notification.isha"
        }
    }
}

/// Per-prayer Iqamah toggle keys for use in the notifications settings section.
private enum IqamahPrayerToggleKey: String, CaseIterable {
    case fajr
    case dhuhrJummah
    case asr
    case maghrib
    case isha

    var keyPath: WritableKeyPath<NotificationSettings, Bool> {
        switch self {
        case .fajr: return \.iqamahFajr
        case .dhuhrJummah: return \.iqamahDhuhrJummah
        case .asr: return \.iqamahAsr
        case .maghrib: return \.iqamahMaghrib
        case .isha: return \.iqamahIsha
        }
    }

    var labelKey: String {
        switch self {
        case .fajr: return "settings.notification.fajr"
        case .dhuhrJummah: return "settings.notification.dhuhr_jummah"
        case .asr: return "settings.notification.asr"
        case .maghrib: return "settings.notification.maghrib"
        case .isha: return "settings.notification.isha"
        }
    }
}

private struct CollapsibleSettingsSection<Content: View>: View {
    let title: String
    @Binding var isExpanded: Bool
    let appearance: HomeDesign.ResolvedTheme
    let content: () -> Content

    init(
        title: String,
        isExpanded: Binding<Bool>,
        appearance: HomeDesign.ResolvedTheme,
        @ViewBuilder content: @escaping () -> Content
    ) {
        self.title = title
        self._isExpanded = isExpanded
        self.appearance = appearance
        self.content = content
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            Button {
                withAnimation(.spring(response: 0.32, dampingFraction: 0.9)) {
                    isExpanded.toggle()
                }
            } label: {
                HStack(spacing: 8) {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(appearance.textColor)
                        .frame(width: 18, height: 18)
                        .rotationEffect(.degrees(isExpanded ? 90 : 0))

                    Text(title)
                        .appFont(size: 17, weight: .regular)
                        .foregroundStyle(appearance.textColor)
                        .multilineTextAlignment(.leading)

                    Spacer(minLength: 8)
                }
                .contentShape(Rectangle())
                .frame(maxWidth: .infinity, alignment: .leading)
            }
            .buttonStyle(.hapticPlain)
            .padding(.vertical, 12)

            if isExpanded {
                VStack(alignment: .leading, spacing: 0) {
                    content()
                }
                .padding(.leading, 26)
                .transition(.opacity)
            }
        }
        .animation(.spring(response: 0.32, dampingFraction: 0.9), value: isExpanded)
    }
}

private struct NotificationPrayerToggleSection<Content: View>: View {
    let title: String
    @Binding var isExpanded: Bool
    @Binding var isOn: Bool
    let appearance: HomeDesign.ResolvedTheme
    let content: () -> Content

    init(
        title: String,
        isExpanded: Binding<Bool>,
        isOn: Binding<Bool>,
        appearance: HomeDesign.ResolvedTheme,
        @ViewBuilder content: @escaping () -> Content
    ) {
        self.title = title
        self._isExpanded = isExpanded
        self._isOn = isOn
        self.appearance = appearance
        self.content = content
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            HStack(spacing: 10) {
                Button {
                    withAnimation(.spring(response: 0.32, dampingFraction: 0.9)) {
                        isExpanded.toggle()
                    }
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "chevron.right")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(appearance.textColor)
                            .frame(width: 18, height: 18)
                            .rotationEffect(.degrees(isExpanded ? 90 : 0))

                        Text(title)
                            .appFont(size: 17, weight: .regular)
                            .foregroundStyle(appearance.textColor)
                            .multilineTextAlignment(.leading)

                        Spacer(minLength: 8)
                    }
                    .contentShape(Rectangle())
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .buttonStyle(.hapticPlain)
                .frame(maxWidth: .infinity, alignment: .leading)

                Toggle("", isOn: $isOn)
                    .labelsHidden()
                    .tint(.black)
                    .fixedSize()
                    .padding(.trailing, 2)
            }
            .padding(.vertical, 12)

            if isExpanded {
                VStack(alignment: .leading, spacing: 0) {
                    content()
                }
                .padding(.leading, 26)
                .transition(.opacity)
            }
        }
        .animation(.spring(response: 0.32, dampingFraction: 0.9), value: isExpanded)
    }
}

private struct NotificationToggleRow: View {
    let title: String
    @Binding var isOn: Bool
    let appearance: HomeDesign.ResolvedTheme

    var body: some View {
        Toggle(isOn: $isOn) {
            Text(title)
                .appFont(size: 17, weight: .regular)
                .foregroundColor(appearance.textColor)
                .multilineTextAlignment(.leading)
        }
        .tint(.black)
        .frame(minHeight: 44)
    }
}

private struct CustomSkyColorPickerCard: View {
    let label: String
    @Binding var color: Color
    let textColor: Color

    var body: some View {
        HStack(alignment: .center, spacing: 10) {
            ColorPicker("", selection: $color, supportsOpacity: false)
                .labelsHidden()

            Text(label)
                .appFont(size: 15, weight: .regular)
                .foregroundColor(textColor)
                .multilineTextAlignment(.leading)
                .lineLimit(2)
                .minimumScaleFactor(0.85)
                .frame(maxWidth: .infinity, alignment: .leading)
                .allowsHitTesting(false)
        }
        .frame(maxWidth: .infinity, minHeight: 44, alignment: .leading)
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .background {
            RoundedRectangle(cornerRadius: 10, style: .continuous)
                .fill(textColor.opacity(0.12))
        }
        .accessibilityElement(children: .combine)
        .accessibilityLabel(Text(label))
    }
}

#Preview {
    let settings = SettingsStore()
    let repo = ConvexPrayerRepository(service: ConvexService())
    let scheduler = PrayerNotificationScheduler(repository: repo)
    let cache = PrayerTimesDiskCache()
    let model = SettingsViewModel(repository: repo, settings: settings, notificationScheduler: scheduler, diskCache: cache)
    let homeVM = HomeViewModel(repository: repo, settings: settings, notificationScheduler: scheduler, diskCache: cache)
    let onboarding = OnboardingFlowController(
        settings: settings,
        homeViewModel: homeVM,
        settingsViewModel: model,
        notificationScheduler: scheduler
    )
    let review = AppReviewPromptCoordinator(settings: settings)
    return SettingsView(model: model, timeTheme: .dhuhr)
        .environment(settings)
        .environment(onboarding)
        .environment(review)
}
