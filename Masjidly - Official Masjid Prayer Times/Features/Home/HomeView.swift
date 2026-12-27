import SwiftUI
import CoreLocation
import UniformTypeIdentifiers

private func homeLS(_ key: String, locale: Locale) -> String {
    LocaleBundle.string(forKey: key, locale: locale)
}

struct HomeView: View {
    @Bindable var model: HomeViewModel
    @Environment(SettingsStore.self) private var settings
    @Environment(SettingsViewModel.self) private var settingsViewModel
    @Environment(OnboardingFlowController.self) private var onboarding
    @Environment(AppReviewPromptCoordinator.self) private var reviewPrompt
    @Environment(\.scenePhase) private var scenePhase
    @Environment(\.openURL) private var openURL
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    /// Derived from the observable store so language changes re-localize the entire home immediately.
    private var locale: Locale { settings.resolvedLocale }

    @State private var showingSettings = false
    @State private var showingTimetable = false
    @State private var showingCompare = false
    @State private var showingMap = false
    @State private var showingHomeMenu = false
    @Namespace private var homeMenuGlass
    @State private var mosqueToOpenAfterDismiss: Mosque?
    @State private var compareStoreHolder = CompareStoreHolder()
    @State private var showingWhatsNew = false
    @State private var showingClosestMosquePrompt = false
    @State private var pendingClosestMosque: Mosque?
    @State private var showingDatePicker = false
    @State private var shareItem: PrayerShareSheet.Item?
    @State private var datePickerSelection = Date()
    @State private var showUpdateAlert = false
    @State private var tabPendingClose: Mosque?
    @State private var showReviewFeedbackPrompt = false
    @State private var pendingRelease: MasjidlyRelease?
    @State private var hasCheckedForUpdate = false
    @State private var qiblaDirectionProvider = QiblaDirectionProvider()
    @State private var closestMosqueLocationProvider = ClosestMosqueLocationProvider()
    @State private var hasRequestedClosestMosqueCheck = false
    @State private var awaitingOnboardingLocationPermission = false
    @State private var showingAddMosqueTab = false
    @State private var addTabSelectedMosqueId = ""
    @State private var addMosqueTabButtonFrame = CGRect.zero
    @State private var draggingTabId: String?
    #if DEBUG
    @State private var testTimetableChangeNotice: TimetableChangeNotice?
    #endif

    private var openMosqueTabIds: [String] {
        settings.openMosqueTabIds.isEmpty
            ? [settings.selectedMosqueId ?? model.selectedMosque?.id].compactMap { $0 }
            : settings.openMosqueTabIds
    }

    private var availableMosqueTabs: [Mosque] {
        model.mosques.filter { !openMosqueTabIds.contains($0.id) }
    }

    private var dynamicTheme: HomeDesign.TimeTheme {
        HomeDesign.TimeTheme.homeHeroTheme(
            displayedPrayerTimes: model.displayedPrayerTimes,
            selectedPrayerIndex: model.selectedPrayerIndex
        )
    }

    private var currentTheme: HomeDesign.TimeTheme {
        settings.resolvedTheme(dynamicTheme: dynamicTheme)
    }

    private var currentAppearance: HomeDesign.ResolvedTheme {
        settings.resolvedAppearance(for: currentTheme)
    }

    var body: some View {
        homeChromeStack
            // Without this the Liquid Glass follows the phone's Dark Mode and turns dark over a light sky.
            .preferredColorScheme(currentAppearance.usesLightForeground ? .dark : .light)
    }

    private var homeChromeStack: some View {
        homePresentationChrome
    }

    private var homePresentationChrome: some View {
        AnyView(homeNotificationChrome)
            .fullScreenCover(isPresented: $showingTimetable, content: timetableFullScreenView)
            .fullScreenCover(isPresented: $showingCompare, onDismiss: openPendingMosque, content: compareFullScreenView)
            .fullScreenCover(isPresented: $showingMap, onDismiss: openPendingMosque, content: mapFullScreenView)
            .fullScreenCover(isPresented: $showingSettings, content: settingsFullScreenView)
            // Skip the system slide up (about half a second); the pages fade in instead.
            .transaction(value: showingTimetable) { $0.disablesAnimations = true }
            .transaction(value: showingCompare) { $0.disablesAnimations = true }
            .transaction(value: showingMap) { $0.disablesAnimations = true }
            .transaction(value: showingSettings) { $0.disablesAnimations = true }
            .sheet(isPresented: $showingDatePicker, content: datePickerSheet)
            .sheet(item: $shareItem) { item in
                PrayerShareSheet(item: item)
                    .presentationDetents([.medium, .large])
            }
            .enjoymentReviewAlert(
                title: homeLS("review.enjoyment.title", locale: locale),
                message: homeLS("review.enjoyment.message", locale: locale),
                loveTitle: homeLS("review.enjoyment.love_it", locale: locale),
                notReallyTitle: homeLS("review.enjoyment.not_really", locale: locale),
                isPresented: Binding(
                    get: { reviewPrompt.showEnjoymentPrompt },
                    set: { reviewPrompt.showEnjoymentPrompt = $0 }
                ),
                onLoveIt: {
                    reviewPrompt.userConfirmedEnjoymentPositive()
                    presentUpdateAlertIfReady()
                    presentClosestMosquePromptIfReady()
                },
                onNotReally: {
                    reviewPrompt.userConfirmedEnjoymentNegative()
                    showReviewFeedbackPrompt = true
                }
            )
            .alert(
                reviewFeedbackTitle,
                isPresented: $showReviewFeedbackPrompt
            ) {
                Button(reviewFeedbackLaterLabel, role: .cancel) {
                    HapticFeedback.buttonTap()
                    showReviewFeedbackPrompt = false
                    presentUpdateAlertIfReady()
                    presentClosestMosquePromptIfReady()
                }
                Button(reviewFeedbackSendLabel) {
                    HapticFeedback.buttonTap()
                    openReviewFeedbackEmail()
                    showReviewFeedbackPrompt = false
                    presentUpdateAlertIfReady()
                    presentClosestMosquePromptIfReady()
                }
            } message: {
                Text(reviewFeedbackMessage)
            }
            .alert(
                updateAlertTitle,
                isPresented: $showUpdateAlert,
                presenting: pendingRelease
            ) { _ in
                Button(updateLaterLabel) {
                    HapticFeedback.buttonTap()
                    showUpdateAlert = false
                }
                Button(updateNowLabel) {
                    HapticFeedback.buttonTap()
                    AppUpdateChecker.openAppStore()
                    showUpdateAlert = false
                }
            } message: { _ in
                Text(updateMessage)
            }
    }

    private var homeNotificationChrome: some View {
        AnyView(homeStateChangeChrome)
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyOpenTimetable)) { _ in
                showingSettings = false
                showingTimetable = true
            }
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyOpenSettingsMosque)) { _ in
                showingTimetable = false
                showingSettings = true
            }
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyFocusHomeTimes)) { _ in
                showingTimetable = false
                showingSettings = false
            }
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyShowWhatsNew)) { _ in
                showingTimetable = false
                showingSettings = false
                showingWhatsNew = true
            }
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyShowUpdatePrompt)) { _ in
                showingTimetable = false
                showingSettings = false
                presentTestUpdateAlert()
            }
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyShowClosestMosquePrompt)) { _ in
                showingTimetable = false
                showingSettings = false
                presentTestClosestMosquePrompt()
            }
            #if DEBUG
            .onReceive(NotificationCenter.default.publisher(for: .masjidlyShowTimetableChangePreview)) { _ in
                showingTimetable = false
                showingSettings = false
                testTimetableChangeNotice = makeTestTimetableChangeNotice()
            }
            .onChange(of: model.selectedMosque?.slug) { _, _ in
                testTimetableChangeNotice = nil
            }
            #endif
    }

    private var homeStateChangeChrome: some View {
        AnyView(homeLifecycleChrome)
            .onChange(of: settings.uses24HourTime) { _, _ in
                Task { await model.refreshWidgetSnapshotForCurrentMosque() }
            }
            .onChange(of: settings.selectedMosqueId) { _, newId in
                guard let newId, settings.activeMosqueTabId != newId else { return }
                if !settings.openMosqueTabIds.contains(newId) { settings.openMosqueTabIds.append(newId) }
                settings.activeMosqueTabId = newId
                Task { await model.applySelectionFromSettings() }
            }
            .onChange(of: model.selectedMosque) { _, newValue in
                qiblaDirectionProvider.updateFallbackMosque(newValue)
            }
            .onChange(of: qiblaDirectionProvider.authorizationStatus) { _, newStatus in
                handleQiblaAuthorizationStatusChange(newStatus)
            }
    }

    private var homeLifecycleChrome: some View {
        AnyView(homeClosestMosquePromptChrome)
            .task {
                if model.loadState == .idle { await model.load() }
                await settingsViewModel.load()
                onboarding.startIfNeeded()
                await model.resyncNotificationsIfNeeded()
                checkWhatsNew()
                checkForUpdateIfNeeded()
                requestClosestMosquePromptCheckIfNeeded()
            }
            .onAppear {
                Task { await model.applySelectionFromSettings() }
                reviewPrompt.recordLaunchIfNeeded()
                reviewPrompt.considerPresentingEnjoymentPromptIfEligible(
                    isOnboardingBlocking: enjoymentReviewFlowBlocked
                )
                requestClosestMosquePromptCheckIfNeeded()
            }
            .onChange(of: settings.hasCompletedOnboarding) { _, completed in
                guard completed else { return }
                reviewPrompt.recordLaunchIfNeeded()
                reviewPrompt.considerPresentingEnjoymentPromptIfEligible(
                    isOnboardingBlocking: enjoymentReviewFlowBlocked
                )
                checkWhatsNew()
                checkForUpdateIfNeeded()
                presentUpdateAlertIfReady()
                requestClosestMosquePromptCheckIfNeeded()
            }
            .onChange(of: onboarding.isActive) { _, isActive in
                guard !isActive else { return }
                reviewPrompt.considerPresentingEnjoymentPromptIfEligible(
                    isOnboardingBlocking: enjoymentReviewFlowBlocked
                )
                presentUpdateAlertIfReady()
                presentClosestMosquePromptIfReady()
            }
            .onChange(of: settings.notifications.masterEnabled) { _, _ in
                Task { await model.resyncNotificationsIfNeeded() }
            }
            .onChange(of: scenePhase) { _, newPhase in
                guard newPhase == .active else { return }
                Task {
                    await model.refreshFromNetworkIfStale()
                    await model.resyncNotificationsIfNeeded()
                }
                reviewPrompt.considerPresentingEnjoymentPromptIfEligible(
                    isOnboardingBlocking: enjoymentReviewFlowBlocked
                )
                hasRequestedClosestMosqueCheck = false
                requestClosestMosquePromptCheckIfNeeded()
            }
            .onChange(of: onboardingLocationSignal) { _, _ in
                handleOnboardingLocationSignal()
            }
    }

    private var homeClosestMosquePromptChrome: some View {
        homeContent
            .onChange(of: model.mosques.count) { _, _ in
                evaluateClosestMosquePromptCandidate()
            }
            .onChange(of: settings.selectedMosqueId) { _, _ in
                evaluateClosestMosquePromptCandidate()
            }
            .onChange(of: settings.openMosqueTabIds) { _, _ in
                evaluateClosestMosquePromptCandidate()
            }
            .onChange(of: showingWhatsNew) { _, showing in
                guard !showing else { return }
                presentClosestMosquePromptIfReady()
            }
            .onChange(of: showUpdateAlert) { _, showing in
                guard !showing else { return }
                presentClosestMosquePromptIfReady()
            }
            .onChange(of: reviewPrompt.showEnjoymentPrompt) { _, showing in
                guard !showing else { return }
                presentClosestMosquePromptIfReady()
            }
            .onChange(of: showReviewFeedbackPrompt) { _, showing in
                guard !showing else { return }
                presentClosestMosquePromptIfReady()
            }
            .onChange(of: showingSettings) { _, showing in
                guard !showing else { return }
                presentClosestMosquePromptIfReady()
            }
            .onChange(of: showingTimetable) { _, showing in
                guard !showing else { return }
                presentClosestMosquePromptIfReady()
            }
    }

    private var homeContent: some View {
        // The inner reader ignores the safe area, so its insets are zero; read side insets
        // (Dynamic Island / notch in landscape) from an outer reader that respects them.
        GeometryReader { safeGeo in
            GeometryReader { geo in
                let metrics = HomeViewportMetrics(geometry: geo, sideInsets: safeGeo.safeAreaInsets)
                homeMainZStack(metrics: metrics)
                    .frame(width: geo.size.width, height: geo.size.height)
            }
            .ignoresSafeArea()
            .overlay {
                if showingWhatsNew {
                    whatsNewOverlay
                } else if showingClosestMosquePrompt, let pendingClosestMosque {
                    closestMosquePromptOverlay(closest: pendingClosestMosque)
                } else if let notice = visibleTimetableChangeNotice {
                    timetableChangeOverlay(notice: notice)
                } else {
                    addMosqueTabOverlay
                }
            }
        }
        .navigationBarHidden(true)
        .accessibilityIdentifier("tabHome")
    }

    private func homeMainZStack(metrics: HomeViewportMetrics) -> AnyView {
        AnyView(
            ZStack(alignment: .bottom) {
                backgroundLayer(metrics: metrics)

                if let d = model.displayedPrayerTimes {
                    homePrayerPage(for: d, metrics: metrics)
                } else if model.isLoadingDisplayedDate || model.loadState == .loading || model.loadState == .idle {
                    ProgressView()
                        .tint(currentAppearance.textColor)
                } else if shouldShowMissingCurrentMonthTimes {
                    missingCurrentMonthTimesView(metrics: metrics)
                } else {
                    loadErrorRecoveryView(metrics: metrics)
                }

                // A tap outside the open menu closes it.
                if showingHomeMenu {
                    Color.clear
                        .contentShape(Rectangle())
                        .onTapGesture { showingHomeMenu = false }
                        .accessibilityHidden(true)
                }

                VStack(spacing: 0) {
                    HStack(alignment: .top, spacing: 8) {
                        calendarButton
                            .fixedSize()
                            .padding(.leading, metrics.leadingChromeInset)

                        dateDisplay
                            .frame(maxWidth: 560)
                            .frame(maxWidth: .infinity)

                        VStack {
                            homeMenuColumn
                        }
                        // Without a container, the screen's "tabHome" identifier replaces each button's own.
                        .accessibilityElement(children: .contain)
                        .fixedSize()
                        .padding(.trailing, metrics.trailingChromeInset)
                    }
                    .padding(.top, metrics.topChromeInset)

                    Spacer(minLength: 0)
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .top)

                if !onboarding.isActive, !model.mosques.isEmpty {
                    mosqueTabs
                        .padding(.leading, max(metrics.safeLeading, 12))
                        .padding(.trailing, max(metrics.safeTrailing, 12))
                        // Extra lift above home indicator so tab taps do not fight app switcher.
                        .padding(.bottom, max(metrics.safeBottom, 12) + 20)
                }

                ZStack {
                    onboardingOverlay
                        .transition(.opacity)
                }
                .animation(.easeInOut(duration: reduceMotion ? 0.15 : 0.35), value: onboarding.currentStep)

                if let mosque = tabPendingClose {
                    OnboardingCoachMarkView(
                        title: "Remove tab?",
                        message: "Remove \(mosque.name) from your tabs?",
                        timeTheme: currentTheme,
                        appearance: currentAppearance,
                        variant: .center,
                        primaryButtonTitle: "Remove",
                        onPrimaryButton: {
                            closeTab(mosque.id, in: openMosqueTabIds)
                            tabPendingClose = nil
                        },
                        secondaryButtonTitle: "Cancel",
                        onSecondaryButton: { tabPendingClose = nil },
                        isDestructiveConfirmation: true
                    )
                }
            }
            .contentShape(Rectangle())
            .simultaneousGesture(homeDaySwipeGesture(maxStartY: metrics.height - max(metrics.safeBottom, 12) - 80))
        )
    }

    private var mosqueTabs: some View {
        let storedIds = openMosqueTabIds
        let ids = storedIds
        return HStack(spacing: 8) {
            ScrollViewReader { proxy in
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(ids, id: \.self) { id in
                            if let mosque = model.mosques.first(where: { $0.id == id }) {
                                let isSelected = model.selectedMosque?.id == id
                                HStack(spacing: 4) {
                                    Button {
                                        activateTab(mosque)
                                    } label: {
                                        Text(mosque.name)
                                            .lineLimit(1)
                                            .truncationMode(.tail)
                                            .frame(maxWidth: isSelected ? 168 : 88, alignment: .leading)
                                    }
                                    .buttonStyle(.hapticPlain)
                                    if ids.count > 1 {
                                        Button {
                                            tabPendingClose = mosque
                                        } label: {
                                            Image(systemName: "xmark")
                                                .font(.system(size: 10, weight: .bold))
                                        }
                                        .buttonStyle(.hapticPlain)
                                        .accessibilityLabel("Close \(mosque.name) tab")
                                    }
                                }
                                .appFont(size: 13, weight: isSelected ? .bold : .semibold)
                                .foregroundStyle(
                                    isSelected
                                        ? (currentAppearance.usesLightForeground ? Color.black : Color.white)
                                        : currentAppearance.textColor.opacity(0.72)
                                )
                                .padding(.horizontal, isSelected ? 12 : 10)
                                .padding(.vertical, 10)
                                .homeGlass(
                                    in: Capsule(),
                                    tint: isSelected ? currentAppearance.textColor.opacity(0.92) : nil,
                                    fallback: currentAppearance.textColor.opacity(isSelected ? 0.92 : 0.12)
                                )
                                .accessibilityAddTraits(isSelected ? .isSelected : [])
                                .onDrag {
                                    draggingTabId = id
                                    return NSItemProvider(object: id as NSString)
                                }
                                .onDrop(
                                    of: [.plainText],
                                    delegate: MosqueTabDropDelegate(
                                        targetId: id,
                                        ids: ids,
                                        draggingId: $draggingTabId,
                                        reorder: { settings.openMosqueTabIds = $0 }
                                    )
                                )
                                .id(id)
                            }
                        }
                        if !availableMosqueTabs.isEmpty {
                            Button {
                                addTabSelectedMosqueId = defaultAddTabMosqueId()
                                setAddMosqueTabVisible(true)
                            } label: {
                                Image(systemName: "plus")
                                    .foregroundStyle(currentAppearance.textColor)
                                    .padding(10)
                                    .homeGlass(in: Circle(), fallback: currentAppearance.textColor.opacity(0.12))
                                    .opacity(showingAddMosqueTab ? 0 : 1)
                            }
                            .buttonStyle(.hapticPlain)
                            .onGeometryChange(for: CGRect.self) { proxy in
                                proxy.frame(in: .global)
                            } action: { frame in
                                addMosqueTabButtonFrame = frame
                            }
                            .allowsHitTesting(!showingAddMosqueTab)
                            .accessibilityHidden(showingAddMosqueTab)
                            .accessibilityLabel("Add mosque tab")
                        }
                    }
                    .animation(.easeInOut(duration: 0.2), value: model.selectedMosque?.id)
                    .animation(.spring(duration: 0.28, bounce: 0.12), value: ids)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .mask(
                    LinearGradient(
                        stops: [
                            .init(color: .white, location: 0),
                            .init(color: .white, location: 0.96),
                            .init(color: .white.opacity(0.25), location: 1)
                        ],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )
                .onChange(of: model.selectedMosque?.id) { _, newId in
                    guard let newId else { return }
                    proxy.scrollTo(newId, anchor: .center)
                }
            }
        }
    }

    private func setAddMosqueTabVisible(_ visible: Bool) {
        let animation: Animation = reduceMotion
            ? .easeOut(duration: 0.18)
            : visible
                ? .spring(response: 0.48, dampingFraction: 0.88)
                : .easeOut(duration: 0.24)
        withAnimation(animation) {
            showingAddMosqueTab = visible
        }
    }

    private func defaultAddTabMosqueId() -> String {
        let available = availableMosqueTabs
        guard let current = model.selectedMosque else {
            return available.first?.id ?? ""
        }
        let currentCountry = MosqueDefaults.countryGroupingKey(for: current)
        if let sameCity = available.first(where: {
            MosqueDefaults.countryGroupingKey(for: $0) == currentCountry
                && $0.cityGroupingKey == current.cityGroupingKey
        }) {
            return sameCity.id
        }
        if let sameCountry = available.first(where: {
            MosqueDefaults.countryGroupingKey(for: $0) == currentCountry
        }) {
            return sameCountry.id
        }
        return available.first?.id ?? ""
    }

    private func activateTab(_ mosque: Mosque) {
        settings.activeMosqueTabId = mosque.id
        settings.selectedMosqueId = mosque.id
        settings.selectedMosqueSlug = mosque.slug
        settings.selectedCityGroupingKey = mosque.cityGroupingKey
        settings.selectedCountryGroupingKey = MosqueDefaults.countryGroupingKey(for: mosque)
        Task {
            await model.applySelectionFromSettings(tabSwitch: true)
            guard settings.activeMosqueTabId == mosque.id else { return }
            await model.resyncNotificationsIfNeeded()
            guard settings.activeMosqueTabId == mosque.id else { return }
            await model.refreshWidgetSnapshotForCurrentMosque()
        }
    }

    private func closeTab(_ id: String, in ids: [String]) {
        let remaining = ids.filter { $0 != id }
        guard !remaining.isEmpty else { return }
        settings.openMosqueTabIds = remaining
        if settings.activeMosqueTabId == id || (settings.activeMosqueTabId == nil && model.selectedMosque?.id == id),
           let next = model.mosques.first(where: { $0.id == remaining[0] }) {
            activateTab(next)
        }
    }

    private func homeDaySwipeGesture(maxStartY: CGFloat) -> some Gesture {
        DragGesture(minimumDistance: 28, coordinateSpace: .local)
            .onEnded { value in
                guard value.startLocation.y < maxStartY else { return }
                let horizontal = value.translation.width
                let vertical = value.translation.height
                guard abs(horizontal) > abs(vertical), abs(horizontal) > 56 else { return }
                if horizontal > 0 {
                    model.goToPreviousDay()
                } else {
                    model.goToNextDay()
                }
            }
    }

    private var shouldShowMissingCurrentMonthTimes: Bool {
        model.selectedMosque != nil
            && !model.isLoadingDisplayedDate
            && (model.loadState == .loaded || model.loadState == .empty)
    }

    private func loadErrorRecoveryView(metrics: HomeViewportMetrics) -> some View {
        VStack(spacing: 18) {
            Button {
                Task {
                    if model.selectedMosque != nil {
                        await model.manualRefresh()
                    } else {
                        await model.load()
                    }
                }
            } label: {
                Text(homeLS("action.retry", locale: locale))
                    .appFont(size: 16, weight: .semibold)
                    .foregroundStyle(currentAppearance.usesLightForeground ? Color.black : Color.white)
                    .padding(.horizontal, 22)
                    .padding(.vertical, 13)
                    .background(Capsule().fill(currentAppearance.textColor.opacity(0.92)))
            }
            .buttonStyle(.hapticPlain)
            .accessibilityIdentifier("Home.LoadError.RetryButton")
        }
        .padding(.horizontal, 32)
        .padding(.top, metrics.topChromeInset + 56)
        .frame(maxWidth: 420)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
    }

    private func missingCurrentMonthTimesView(metrics: HomeViewportMetrics) -> some View {
        VStack(spacing: 18) {
            Image(systemName: "calendar.badge.exclamationmark")
                .appFont(size: 44, weight: .light)
                .foregroundStyle(currentAppearance.textColor.opacity(0.9))

            Text(homeLS("home.current_month_times_missing", locale: locale))
                .appFont(size: 22, weight: .semibold)
                .multilineTextAlignment(.center)
                .foregroundStyle(currentAppearance.textColor)

            Text(currentMissingMonthTitle)
                .appFont(size: 15, weight: .regular)
                .foregroundStyle(currentAppearance.textColor.opacity(0.72))

            if model.hasAvailablePrayerTimesFallback {
                Button {
                    model.goToLastAvailablePrayerDate()
                } label: {
                    Text(homeLS("home.go_to_available_times_button", locale: locale))
                        .appFont(size: 16, weight: .semibold)
                        .foregroundStyle(currentAppearance.usesLightForeground ? Color.black : Color.white)
                        .padding(.horizontal, 22)
                        .padding(.vertical, 13)
                        .background(Capsule().fill(currentAppearance.textColor.opacity(0.92)))
                }
                .buttonStyle(.hapticPlain)
                .accessibilityIdentifier("Home.MissingTimes.AvailableTimesButton")
            }

            Button {
                openMissingTimesEmail()
            } label: {
                Text(homeLS("home.request_times_button", locale: locale))
                    .appFont(size: 15, weight: .semibold)
                    .foregroundStyle(currentAppearance.textColor)
                    .padding(.horizontal, 20)
                    .padding(.vertical, 12)
                    .background(Capsule().strokeBorder(currentAppearance.textColor.opacity(0.55), lineWidth: 1))
            }
            .buttonStyle(.hapticPlain)
            .accessibilityIdentifier("Home.MissingTimes.EmailButton")
        }
        .padding(.horizontal, 32)
        .padding(.top, metrics.topChromeInset + 56)
        .frame(maxWidth: 420)
        .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)
    }

    private var currentMissingMonthTitle: String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.timeZone = PrayerTimesEngine.sheffieldTimeZone
        formatter.dateFormat = "LLLL yyyy"
        return formatter.string(from: model.displayedDate)
    }

    private func openMissingTimesEmail() {
        let context = MasjidlySupportMail.currentContext(mosqueName: model.selectedMosque?.name)
        guard let url = MasjidlySupportMail.missingPrayerTimesURL(
            locale: locale,
            context: context,
            monthDisplay: currentMissingMonthTitle
        ) else { return }
        openURL(url)
    }

    private func homePrayerPage(for daily: DailyPrayerTimes, metrics: HomeViewportMetrics) -> AnyView {
        let isFriday = isFridayInSheffield(model.displayedDate)
        let jummahTime = displayJummahTime(raw: model.iqamahTimes?.jummah, fallbackDhuhr: daily.dhuhr)
        let prayers: [(canonical: String, time: String, theme: HomeDesign.TimeTheme)] = [
            ("Fajr", daily.fajr, .fajr),
            ("Sunrise", daily.sunrise, .sunrise),
            (isFriday ? "Jummah" : "Dhuhr", isFriday ? jummahTime : daily.dhuhr, .dhuhr),
            ("Asr", daily.asr, .asr),
            ("Maghrib", daily.maghrib, .maghrib),
            ("Isha", daily.isha, .isha)
        ]
        let slug = model.selectedMosque?.slug ?? ""
        let prayer = prayers[model.selectedPrayerIndex]
        let heroParts = PrayerTimesEngine.formatPrayerTimeHeroParts(
            prayer.time,
            uses24Hour: settings.uses24HourTime,
            locale: locale
        )
        let prayerTimeDisplay: String = {
            if let meridiem = heroParts.meridiem, !meridiem.isEmpty {
                return "\(heroParts.clock)\(meridiem)"
            }
            return heroParts.clock
        }()
        let iqSubtitle: String? = {
            switch prayer.canonical {
            case "Sunrise":
                return duhaSubtitleLine(daily: daily)
            case "Jummah":
                guard settings.showIqamahTime else { return nil }
                return secondJummahSubtitleLine(raw: model.iqamahTimes?.jummah)
            default:
                guard settings.showIqamahTime else { return nil }
                return iqamahSubtitleLine(
                    prayerName: prayer.canonical,
                    adhanRaw: prayer.time,
                    daily: daily,
                    iq: model.iqamahTimes,
                    mosqueSlug: slug
                )
            }
        }()
        let displayName = PrayerLocalization.displayName(canonicalEnglish: prayer.canonical, locale: locale)
        let labels = prayers.map { PrayerLocalization.displayName(canonicalEnglish: $0.canonical, locale: locale) }

        return AnyView(
            MinimalistPrayerPage(
                prayerName: displayName,
                prayerTime: prayerTimeDisplay,
                iqamahTime: iqSubtitle,
                appearance: currentAppearance,
                showQiblaCompass: !settings.hideQiblaCompass,
                qiblaRotationDegrees: qiblaDirectionProvider.displayedRotationDegrees,
                qiblaOnboardingHighlighted: false,
                mosqueSlug: slug,
                dailyPrayerTimes: daily,
                dailyIqamahTimes: model.iqamahTimes,
                asrIqamahPreference: settings.asrIqamahPreference,
                prayerLabels: labels,
                selectedIndex: model.selectedPrayerIndex,
                currentPrayerIndex: model.currentPrayerIndex,
                totalCount: prayers.count,
                onSelectPrayer: { model.selectedPrayerIndex = $0 },
                highlightedShortcutIndex: nil,
                onShortcutTapped: { _ in },
                landscapeInsets: metrics.isCompactLandscape ? metrics.landscapeContentInsets : nil,
                scale: metrics.contentScale
            )
            .onAppear {
                let deferAuth = !settings.hasCompletedOnboarding || settings.hideQiblaCompass
                if settings.hideQiblaCompass {
                    qiblaDirectionProvider.stop()
                } else {
                    qiblaDirectionProvider.start(fallbackMosque: model.selectedMosque, deferAuthorization: deferAuth)
                }
            }
        )
    }

    @ViewBuilder
    private var addMosqueTabOverlay: some View {
        GeometryReader { geo in
            let frame = geo.frame(in: .global)
            let origin = CGSize(
                width: addMosqueTabButtonFrame.midX - frame.midX,
                height: addMosqueTabButtonFrame.midY - frame.midY
            )
            let cardTransition: AnyTransition = reduceMotion || addMosqueTabButtonFrame.isEmpty
                ? .opacity
                : .asymmetric(
                    insertion: .scale(scale: 0.08)
                        .combined(with: .offset(origin))
                        .combined(with: .opacity),
                    removal: .scale(scale: 0.96).combined(with: .opacity)
                )
            ZStack {
                if showingAddMosqueTab {
                    ZStack {
                        Color.black.opacity(0.4)

                        let sky = currentAppearance.sky
                        LinearGradient(
                            colors: sky.baseColors.map { $0.opacity(0.55) },
                            startPoint: .top,
                            endPoint: .bottom
                        )

                        if let glow = sky.glowColor {
                            RadialGradient(
                                colors: [glow.opacity(0.4 * sky.glowBaseAlpha), glow.opacity(0.15 * sky.glowBaseAlpha), .clear],
                                center: UnitPoint(x: 0.5, y: 0.82),
                                startRadius: 0,
                                endRadius: 500
                            )
                            .blendMode(.screen)
                        }
                    }
                    .ignoresSafeArea()
                    .onTapGesture {
                        HapticFeedback.buttonTap()
                        setAddMosqueTabVisible(false)
                    }
                    .transition(.opacity.animation(reduceMotion ? .easeOut(duration: 0.18) : .easeOut(duration: 0.24)))
                    .zIndex(0)

                    MosqueSelectionOnboardingView(
                        mosques: availableMosqueTabs,
                        timeTheme: currentTheme,
                        showsBackdrop: false,
                        selectedMosqueId: $addTabSelectedMosqueId,
                        isContinuing: false,
                        onContinue: { mosque in
                            settings.openMosqueTabIds = openMosqueTabIds + [mosque.id]
                            activateTab(mosque)
                            setAddMosqueTabVisible(false)
                        }
                    )
                    .padding(.horizontal, 18)
                    .frame(maxWidth: 420)
                    .frame(maxHeight: min(620, geo.size.height - 80))
                    .transition(cardTransition)
                    .zIndex(1)
                }
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .allowsHitTesting(showingAddMosqueTab)
    }

    @ViewBuilder
    private var whatsNewOverlay: some View {
        GeometryReader { geo in
            ZStack {
                // Full-bleed backdrop (dimming + adaptive atmospheric gradient)
                ZStack {
                    Color.black.opacity(0.4)
                    
                    let whatsNewSky = currentAppearance.sky
                    LinearGradient(
                        colors: whatsNewSky.baseColors.map { $0.opacity(0.55) },
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    
                    if let glow = whatsNewSky.glowColor {
                        RadialGradient(
                            colors: [glow.opacity(0.4 * whatsNewSky.glowBaseAlpha), glow.opacity(0.15 * whatsNewSky.glowBaseAlpha), .clear],
                            center: UnitPoint(x: 0.5, y: 0.82),
                            startRadius: 0,
                            endRadius: 500
                        )
                        .blendMode(.screen)
                    }
                }
                .ignoresSafeArea()
                .onTapGesture {
                    HapticFeedback.buttonTap()
                    dismissWhatsNew()
                }

                WhatsNewModalView(
                    version: WhatsNew.currentVersion,
                    items: WhatsNew.localizedUpdates(locale: locale),
                    timeTheme: currentTheme,
                    locale: locale,
                    onDismiss: {
                        dismissWhatsNew()
                    }
                )
                .padding(.horizontal, 24)
                .frame(maxWidth: 380)
                .frame(maxHeight: min(580, geo.size.height - 80))
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .transition(.opacity.animation(.easeInOut(duration: 0.25)))
    }

    /// Shows only when nothing else owns the screen; it returns by itself once those finish.
    private var visibleTimetableChangeNotice: TimetableChangeNotice? {
        #if DEBUG
        let preview = testTimetableChangeNotice
        #else
        let preview: TimetableChangeNotice? = nil
        #endif
        guard let notice = preview ?? model.timetableChangeNotice,
              notice.mosqueSlug == model.selectedMosque?.slug,
              settings.hasCompletedOnboarding,
              !onboarding.isActive,
              preview != nil || settings.lastSeenBuildVersion == WhatsNew.fullVersionString,
              !showingWhatsNew,
              !showingClosestMosquePrompt,
              !showUpdateAlert,
              !reviewPrompt.showEnjoymentPrompt,
              !showReviewFeedbackPrompt,
              !showingSettings,
              !showingTimetable,
              !showingCompare,
              !showingMap,
              !showingDatePicker,
              !showingAddMosqueTab else { return nil }
        return notice
    }

    private var timetableChangeMosqueName: String {
        let name = model.selectedMosque?.name ?? ""
        #if DEBUG
        if testTimetableChangeNotice != nil { return "\(name) (Test)" }
        #endif
        return name
    }

    #if DEBUG
    private func makeTestTimetableChangeNotice() -> TimetableChangeNotice? {
        guard let mosque = model.selectedMosque else { return nil }
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone(identifier: mosque.timezone ?? "Europe/London") ?? .gmt
        let formatter = DateFormatter()
        formatter.locale = Locale(identifier: "en_US_POSIX")
        formatter.calendar = calendar
        formatter.timeZone = calendar.timeZone
        formatter.dateFormat = "yyyy-MM-dd"
        let today = Date()
        let changes = (0..<7).flatMap { offset -> [TimetableChange] in
            guard let date = calendar.date(byAdding: .day, value: offset, to: today) else { return [] }
            let isoDate = formatter.string(from: date)
            return [
                TimetableChange(date: isoDate, prayer: .fajr, kind: .iqamah, oldTime: "05:45", newTime: "06:00"),
                TimetableChange(date: isoDate, prayer: .isha, kind: .adhan,
                                oldTime: PrayerTimesEngine.minutesToTime(18 * 60 + offset),
                                newTime: PrayerTimesEngine.minutesToTime(18 * 60 + 15 + offset)),
            ]
        }
        return TimetableChangeNotice(mosqueSlug: mosque.slug, changes: changes)
    }
    #endif

    @ViewBuilder
    private func timetableChangeOverlay(notice: TimetableChangeNotice) -> some View {
        GeometryReader { geo in
            ZStack {
                ZStack {
                    Color.black.opacity(0.4)

                    let sky = currentAppearance.sky
                    LinearGradient(
                        colors: sky.baseColors.map { $0.opacity(0.55) },
                        startPoint: .top,
                        endPoint: .bottom
                    )

                    if let glow = sky.glowColor {
                        RadialGradient(
                            colors: [glow.opacity(0.4 * sky.glowBaseAlpha), glow.opacity(0.15 * sky.glowBaseAlpha), .clear],
                            center: UnitPoint(x: 0.5, y: 0.82),
                            startRadius: 0,
                            endRadius: 500
                        )
                        .blendMode(.screen)
                    }
                }
                .ignoresSafeArea()
                .onTapGesture {
                    HapticFeedback.buttonTap()
                    dismissTimetableChange()
                }

                TimetableChangeModalView(
                    mosqueName: timetableChangeMosqueName,
                    changes: notice.changes,
                    timeTheme: currentTheme,
                    uses24Hour: settings.uses24HourTime,
                    locale: locale,
                    onDismiss: { dismissTimetableChange() }
                )
                .padding(.horizontal, 24)
                .frame(maxWidth: 380)
                .frame(maxHeight: min(560, geo.size.height - 80))
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .transition(.opacity.animation(.easeInOut(duration: 0.25)))
    }

    private func dismissTimetableChange() {
        #if DEBUG
        if testTimetableChangeNotice != nil {
            withAnimation(.easeInOut(duration: 0.18)) {
                testTimetableChangeNotice = nil
            }
            return
        }
        #endif
        withAnimation(.easeInOut(duration: 0.18)) {
            model.acknowledgeTimetableChange()
        }
        presentUpdateAlertIfReady()
        presentClosestMosquePromptIfReady()
    }

    private func dismissWhatsNew() {
        settings.lastSeenBuildVersion = WhatsNew.fullVersionString
        withAnimation(.easeInOut(duration: 0.18)) {
            showingWhatsNew = false
        }
        presentPrayerFocusOnboardingIfNeeded()
        guard !onboarding.isActive else { return }
        presentUpdateAlertIfReady()
        presentClosestMosquePromptIfReady()
    }

    private func presentPrayerFocusOnboardingIfNeeded() {
        onboarding.startPrayerFocusOnboardingIfNeeded(prayerFocus: .shared)
    }

    @ViewBuilder
    private func closestMosquePromptOverlay(closest: Mosque) -> some View {
        GeometryReader { geo in
            ZStack {
                ZStack {
                    Color.black.opacity(0.35)

                    let whatsNewSky = currentAppearance.sky
                    LinearGradient(
                        colors: whatsNewSky.baseColors.map { $0.opacity(0.55) },
                        startPoint: .top,
                        endPoint: .bottom
                    )

                    if let glow = whatsNewSky.glowColor {
                        RadialGradient(
                            colors: [glow.opacity(0.4 * whatsNewSky.glowBaseAlpha), glow.opacity(0.15 * whatsNewSky.glowBaseAlpha), .clear],
                            center: UnitPoint(x: 0.5, y: 0.82),
                            startRadius: 0,
                            endRadius: 500
                        )
                        .blendMode(.screen)
                    }
                }
                .ignoresSafeArea()
                .onTapGesture {
                    HapticFeedback.buttonTap()
                    dismissClosestMosquePromptKeepingSelection(closestId: closest.id)
                }

                ClosestMosquePromptModalView(
                    closestMosqueName: closest.name,
                    selectedMosqueName: model.selectedMosque?.name ?? "",
                    timeTheme: currentTheme,
                    locale: locale,
                    onUseClosest: {
                        selectMosque(closest)
                        settings.dismissedClosestMosqueId = closest.id
                        withAnimation(.easeInOut(duration: 0.18)) {
                            showingClosestMosquePrompt = false
                            pendingClosestMosque = nil
                        }
                    },
                    onKeepSelected: {
                        dismissClosestMosquePromptKeepingSelection(closestId: closest.id)
                    }
                )
                .padding(.horizontal, 24)
                .frame(maxWidth: 380)
            }
            .frame(width: geo.size.width, height: geo.size.height)
        }
        .transition(.opacity.animation(.easeInOut(duration: 0.25)))
    }

    private func dismissClosestMosquePromptKeepingSelection(closestId: String) {
        settings.dismissedClosestMosqueId = closestId
        withAnimation(.easeInOut(duration: 0.18)) {
            showingClosestMosquePrompt = false
            pendingClosestMosque = nil
        }
    }

    private func requestClosestMosquePromptCheckIfNeeded() {
        guard settings.hasCompletedOnboarding else { return }
        guard !onboarding.isActive else { return }
        guard !hasRequestedClosestMosqueCheck else { return }
        hasRequestedClosestMosqueCheck = true
        closestMosqueLocationProvider.start()
        evaluateClosestMosquePromptCandidate()
    }

    private func finishOnboardingLocationStep() {
        awaitingOnboardingLocationPermission = false
        if let location = closestMosqueLocationProvider.currentLocation {
            onboarding.applyClosestMosqueIfNeeded(
                from: model.mosques,
                latitude: location.coordinate.latitude,
                longitude: location.coordinate.longitude
            )
        }
        guard onboarding.currentStep == .requestLocation else { return }
        onboarding.continueAfterLocationStep()
    }

    /// Lightweight signal so HomeView body only needs one location-related onChange.
    private var onboardingLocationSignal: Int {
        var hasher = Hasher()
        hasher.combine(closestMosqueLocationProvider.authorizationDecisionEpoch)
        hasher.combine(closestMosqueLocationProvider.currentLocation?.timestamp.timeIntervalSince1970 ?? -1)
        hasher.combine(closestMosqueLocationProvider.authorizationStatus.rawValue)
        return hasher.finalize()
    }

    private func handleOnboardingLocationSignal() {
        handleOnboardingLocationUpdate(closestMosqueLocationProvider.currentLocation)
        handleOnboardingLocationAuthorizationDecision()
    }

    private func handleOnboardingLocationUpdate(_ location: CLLocation?) {
        if let location,
           onboarding.currentStep == .requestLocation || onboarding.currentStep == .chooseMosque {
            onboarding.applyClosestMosqueIfNeeded(
                from: model.mosques,
                latitude: location.coordinate.latitude,
                longitude: location.coordinate.longitude
            )
        }
        if awaitingOnboardingLocationPermission,
           onboarding.currentStep == .requestLocation,
           closestMosqueLocationProvider.isAuthorized,
           location != nil {
            finishOnboardingLocationStep()
        }
        evaluateClosestMosquePromptCandidate()
    }

    private func handleOnboardingLocationAuthorizationDecision() {
        guard awaitingOnboardingLocationPermission else { return }
        guard onboarding.currentStep == .requestLocation else { return }
        if !closestMosqueLocationProvider.isAuthorized {
            finishOnboardingLocationStep()
            return
        }
        if closestMosqueLocationProvider.currentLocation != nil {
            finishOnboardingLocationStep()
            return
        }
        Task { @MainActor in
            try? await Task.sleep(for: .seconds(2.5))
            guard awaitingOnboardingLocationPermission else { return }
            guard onboarding.currentStep == .requestLocation else { return }
            finishOnboardingLocationStep()
        }
    }

    private func evaluateClosestMosquePromptCandidate() {
        guard settings.hasCompletedOnboarding else { return }
        guard !onboarding.isActive else { return }
        guard let location = closestMosqueLocationProvider.currentLocation else { return }
        guard let closest = ClosestMosquePromptDecision.closestMosque(
            in: model.mosques,
            userLatitude: location.coordinate.latitude,
            userLongitude: location.coordinate.longitude
        ) else { return }

        let shouldPresent = ClosestMosquePromptDecision.shouldPresent(
            closestMosqueId: closest.id,
            selectedMosqueId: model.selectedMosque?.id ?? settings.selectedMosqueId,
            dismissedClosestMosqueId: settings.dismissedClosestMosqueId,
            visibleMosqueCount: MosqueDefaults.visibleMosques(model.mosques).count,
            openMosqueTabIds: openMosqueTabIds
        )
        guard shouldPresent else {
            if pendingClosestMosque?.id == closest.id, !showingClosestMosquePrompt {
                pendingClosestMosque = nil
            }
            return
        }

        pendingClosestMosque = closest
        presentClosestMosquePromptIfReady()
    }

    private func presentClosestMosquePromptIfReady() {
        guard let pendingClosestMosque else { return }
        guard settings.hasCompletedOnboarding else { return }
        guard !onboarding.isActive else { return }
        guard !showingWhatsNew else { return }
        guard !showUpdateAlert else { return }
        guard !reviewPrompt.showEnjoymentPrompt else { return }
        guard !showReviewFeedbackPrompt else { return }
        guard !showingSettings else { return }
        guard !showingTimetable else { return }
        guard !showingCompare else { return }
        guard !showingMap else { return }
        guard !showingClosestMosquePrompt else { return }
        guard !openMosqueTabIds.contains(pendingClosestMosque.id) else {
            self.pendingClosestMosque = nil
            return
        }
        withAnimation(.easeInOut(duration: 0.18)) {
            showingClosestMosquePrompt = true
        }
    }

    private func presentTestClosestMosquePrompt() {
        let selectedId = model.selectedMosque?.id ?? settings.selectedMosqueId
        guard let mosque = MosqueDefaults.visibleMosques(model.mosques).first(where: { $0.id != selectedId }) else { return }
        pendingClosestMosque = mosque
        showingClosestMosquePrompt = true
    }

    @ViewBuilder
    private var whatsNewSheet: some View {
        WhatsNewModalView(
            version: WhatsNew.currentVersion,
            items: WhatsNew.localizedUpdates(locale: locale),
            timeTheme: currentTheme,
            locale: locale
        )
        .onDisappear {
            settings.lastSeenBuildVersion = WhatsNew.fullVersionString
        }
    }

    private func timetableFullScreenView() -> AnyView {
        AnyView(timetableFullScreen.modifier(QuickFadeCover()))
    }

    private func compareFullScreenView() -> AnyView {
        AnyView(compareFullScreen.modifier(QuickFadeCover()))
    }

    private func mapFullScreenView() -> AnyView {
        AnyView(mapFullScreen.modifier(QuickFadeCover()))
    }

    private func settingsFullScreenView() -> AnyView {
        AnyView(settingsFullScreen.modifier(QuickFadeCover()))
    }

    @ViewBuilder
    private var timetableFullScreen: some View {
        if let monthData = model.monthData, let mosque = model.selectedMosque {
            TimetableView(
                initialMonthData: monthData,
                mosqueName: mosque.name,
                mosqueSlug: mosque.slug,
                timeTheme: currentTheme,
                model: model,
                onDismiss: nil
            )
            .environment(onboarding)
            .environment(\.locale, settings.resolvedLocale)
            .environment(\.layoutDirection, settings.appLanguage.layoutDirection)
            .environment(\.appFontName, settings.appFontName)
        }
    }

    @ViewBuilder
    private var compareFullScreen: some View {
        CompareView(
            mosques: model.mosques,
            homeMosque: model.selectedMosque,
            timeTheme: currentTheme,
            settings: settings,
            store: compareStoreHolder.resolve { model.makeCompareDataStore() },
            initialDate: model.displayedDate,
            onOpenMosque: { mosqueToOpenAfterDismiss = $0 }
        )
        .environment(\.locale, settings.resolvedLocale)
        .environment(\.layoutDirection, settings.appLanguage.layoutDirection)
        .environment(\.appFontName, settings.appFontName)
    }

    @ViewBuilder
    private var mapFullScreen: some View {
        MosqueMapView(
            mosques: model.mosques,
            homeMosque: model.selectedMosque,
            timeTheme: currentTheme,
            settings: settings,
            locationProvider: closestMosqueLocationProvider,
            onOpenMosque: { mosqueToOpenAfterDismiss = $0 }
        )
        .environment(\.locale, settings.resolvedLocale)
        .environment(\.layoutDirection, settings.appLanguage.layoutDirection)
        .environment(\.appFontName, settings.appFontName)
    }

    /// Runs once Compare or the map has closed. Changing tabs while it closes brings back the system slide.
    private func openPendingMosque() {
        guard let mosque = mosqueToOpenAfterDismiss else { return }
        mosqueToOpenAfterDismiss = nil
        if !openMosqueTabIds.contains(mosque.id) {
            settings.openMosqueTabIds = openMosqueTabIds + [mosque.id]
        }
        activateTab(mosque)
    }

    @ViewBuilder
    private var settingsFullScreen: some View {
        SettingsView(
            model: settingsViewModel,
            timeTheme: currentTheme,
            onDismiss: nil
        )
        .environment(onboarding)
        .environment(settings)
        .environment(reviewPrompt)
        .environment(\.locale, settings.resolvedLocale)
        .environment(\.layoutDirection, settings.appLanguage.layoutDirection)
        .environment(\.appFontName, settings.appFontName)
    }

    private var enjoymentReviewFlowBlocked: Bool {
        onboarding.isActive || !settings.hasCompletedOnboarding
    }

    @ViewBuilder
    private func backgroundLayer(metrics: HomeViewportMetrics) -> some View {
        let sky = currentAppearance.sky

        AtmosphericSkyBackground(sky: sky, height: metrics.height)
            .animation(.easeInOut(duration: 0.8), value: model.selectedPrayerIndex)
            .animation(.easeInOut(duration: 0.8), value: settings.fixedTheme)
            .animation(.easeInOut(duration: 0.8), value: settings.themeMode)
            .animation(.easeInOut(duration: 0.8), value: settings.skyGradientSet(for: currentTheme).rawValue)
            .animation(.easeInOut(duration: 0.8), value: settings.customGradientColors(for: currentTheme).topHex)
            .animation(.easeInOut(duration: 0.8), value: settings.customGradientColors(for: currentTheme).bottomHex)
            .ignoresSafeArea()
    }

    /// The menu button and the buttons that split out of it.
    private var homeMenuColumn: some View {
        HomeGlassGroup(spacing: 8) {
            VStack(spacing: 8) {
                homeMenuButton
                if showingHomeMenu {
                    // No button until there are times to share.
                    if model.displayedPrayerTimes != nil, model.displayedTimesMosqueID == model.selectedMosque?.id {
                        shareButton
                    }
                    compareButton
                    mapButton
                    settingsButton
                }
            }
        }
        .animation(reduceMotion ? nil : .bouncy(duration: 0.4), value: showingHomeMenu)
    }

    private var homeMenuButton: some View {
        Button {
            showingHomeMenu.toggle()
        } label: {
            Image(systemName: "line.3.horizontal")
                .appFont(size: 20, weight: .bold)
                .fontWeight(.bold)
                .foregroundColor(currentAppearance.textColor)
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
                .homeMenuGlassID("menu", in: homeMenuGlass)
        }
        .buttonStyle(.hapticPlain)
        .accessibilityLabel(Text(homeLS("accessibility.menu", locale: locale)))
        .accessibilityIdentifier("Home.MenuButton")
    }

    private var settingsButton: some View {
        Button {
            showingHomeMenu = false
            showingSettings = true
        } label: {
            Image(systemName: "gearshape.fill")
                .appFont(size: 20, weight: .light)
                .foregroundColor(currentAppearance.textColor)
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
                .homeMenuGlassID("settings", in: homeMenuGlass)
        }
        .buttonStyle(.hapticPlain)
        .accessibilityLabel(Text(homeLS("accessibility.settings", locale: locale)))
    }

    private var shareButton: some View {
        Button {
            showingHomeMenu = false
            sharePrayerTimes()
        } label: {
            Image(systemName: "square.and.arrow.up")
                .appFont(size: 20, weight: .bold)
                .fontWeight(.bold)
                .foregroundColor(currentAppearance.textColor)
                // The arrow makes the symbol sit 1pt low in the circle.
                .offset(y: -1)
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
                .homeMenuGlassID("share", in: homeMenuGlass)
        }
        .buttonStyle(.hapticPlain)
        .disabled(model.isLoadingDisplayedDate)
        .accessibilityLabel(Text(homeLS("accessibility.share", locale: locale)))
        .accessibilityIdentifier("sharePrayerTimesButton")
    }

    private func sharePrayerTimes() {
        guard let mosque = model.selectedMosque, let daily = model.displayedPrayerTimes else { return }
        let card = PrayerShareCard.make(
            mosqueName: mosque.name,
            mosqueSlug: mosque.slug,
            date: model.displayedDate,
            daily: daily,
            iqamah: model.iqamahTimes,
            jummahFallback: model.monthData?.jummahIqamah ?? "",
            uses24Hour: settings.uses24HourTime,
            asrPreference: settings.asrIqamahPreference,
            locale: locale,
            hijriCalendar: settings.hijriCalendar
        )
        guard let png = PrayerShareImageRenderer.pngData(
            for: card,
            appearance: currentAppearance,
            locale: locale,
            fontName: settings.appFontName
        ) else { return }
        shareItem = try? PrayerShareSheet.item(png: png)
    }

    private var calendarButton: some View {
        Button {
            showingTimetable = true
        } label: {
            Image(systemName: "calendar")
                .appFont(size: 20, weight: .light)
                .foregroundColor(currentAppearance.textColor)
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
        }
        .buttonStyle(.hapticPlain)
        .accessibilityLabel(Text(homeLS("accessibility.timetable", locale: locale)))
    }

    private var compareButton: some View {
        Button {
            showingHomeMenu = false
            compareStoreHolder.reset()
            showingCompare = true
        } label: {
            Image(systemName: "clock.badge.checkmark")
                .appFont(size: 20, weight: .bold)
                .fontWeight(.bold)
                .foregroundColor(currentAppearance.textColor)
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
                .homeMenuGlassID("compare", in: homeMenuGlass)
        }
        .buttonStyle(.hapticPlain)
        .accessibilityLabel(Text(homeLS("accessibility.compare", locale: locale)))
        .accessibilityIdentifier("Home.CompareButton")
    }

    private var mapButton: some View {
        Button {
            showingHomeMenu = false
            showingMap = true
        } label: {
            Image(systemName: "map.fill")
                .appFont(size: 20, weight: .bold)
                .fontWeight(.bold)
                .foregroundColor(currentAppearance.textColor)
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
                .homeMenuGlassID("map", in: homeMenuGlass)
        }
        .buttonStyle(.hapticPlain)
        .accessibilityLabel(Text(homeLS("accessibility.map", locale: locale)))
        .accessibilityIdentifier("Home.MapButton")
    }

    @ViewBuilder private var onboardingOverlay: some View {
        switch onboarding.currentStep {
        case .chooseLanguage:
            LanguageSelectionOnboardingView(
                timeTheme: currentTheme,
                selectedLanguage: Binding(
                    get: { onboarding.selectedLanguage },
                    set: { onboarding.selectedLanguage = $0 }
                ),
                onContinue: { language in
                    onboarding.selectLanguage(language)
                }
            )
        case .requestLocation:
            LocationPermissionOnboardingView(
                timeTheme: currentTheme,
                onAllow: {
                    // Stay on this card until auth + (when possible) a location fix settle.
                    awaitingOnboardingLocationPermission = true
                    let prompted = closestMosqueLocationProvider.requestWhenInUseAuthorizationIfNeeded()
                    if !prompted {
                        if closestMosqueLocationProvider.isAuthorized {
                            if closestMosqueLocationProvider.currentLocation != nil {
                                finishOnboardingLocationStep()
                            } else {
                                // Already authorized: wait briefly for requestLocation().
                                Task { @MainActor in
                                    try? await Task.sleep(for: .seconds(2.5))
                                    guard awaitingOnboardingLocationPermission else { return }
                                    guard onboarding.currentStep == .requestLocation else { return }
                                    finishOnboardingLocationStep()
                                }
                            }
                        } else {
                            finishOnboardingLocationStep()
                        }
                    }
                }
            )
        case .chooseMosque:
            MosqueSelectionOnboardingView(
                mosques: model.mosques,
                timeTheme: currentTheme,
                selectedMosqueId: Binding(
                    get: { onboarding.selectedMosqueId },
                    set: { onboarding.selectedMosqueId = $0 }
                ),
                isContinuing: onboarding.isSelectingMosque,
                onContinue: { mosque in
                    Task { await onboarding.selectMosque(mosque) }
                }
            )
            .onAppear {
                if let location = closestMosqueLocationProvider.currentLocation {
                    onboarding.applyClosestMosqueIfNeeded(
                        from: model.mosques,
                        latitude: location.coordinate.latitude,
                        longitude: location.coordinate.longitude
                    )
                }
            }
        case .notifications:
            OnboardingNotificationSetupView(
                timeTheme: currentTheme,
                draft: Binding(
                    get: { onboarding.notificationDraft },
                    set: { onboarding.notificationDraft = $0 }
                ),
                isSaving: onboarding.isCompletingNotifications,
                onContinue: {
                    Task { await onboarding.completeNotificationSetup() }
                }
            )
        case .prayerFocusIntro:
            OnboardingPrayerFocusIntroView(
                timeTheme: currentTheme,
                onTurnOn: { onboarding.turnOnPrayerFocusFromOnboarding() },
                onSkip: {
                    onboarding.skipPrayerFocusOnboarding(prayerFocus: .shared)
                    presentClosestMosquePromptIfReady()
                }
            )
        case .prayerFocusApps:
            OnboardingPrayerFocusAppsView(
                timeTheme: currentTheme,
                onContinue: { onboarding.continuePrayerFocusAfterApps() },
                onSkip: {
                    onboarding.skipPrayerFocusOnboarding(prayerFocus: .shared)
                    presentClosestMosquePromptIfReady()
                }
            )
        case .prayerFocusSchedule:
            OnboardingPrayerFocusScheduleView(
                timeTheme: currentTheme,
                onFinish: {
                    onboarding.completePrayerFocusSchedule(prayerFocus: .shared)
                    presentClosestMosquePromptIfReady()
                }
            )
        case nil:
            EmptyView()
        }
    }


    private func shortcutLetter(for index: Int) -> String {
        let letters = ["F", "S", "D", "A", "M", "I"]
        guard index >= 0, index < letters.count else { return "?" }
        return letters[index]
    }

    private var dateDisplay: some View {
        HStack(spacing: 6) {
            dateNavStepButton(
                systemName: "chevron.left",
                accessibilityKey: "accessibility.previous_day",
                action: model.goToPreviousDay
            )
            .fixedSize()

            ZStack(alignment: .trailing) {
                Button {
                    datePickerSelection = model.displayedDate
                    showingDatePicker = true
                } label: {
                    VStack(alignment: .center, spacing: 2) {
                        Text(dateString(for: model.displayedDate))
                            .appFont(size: 13, weight: .semibold)
                            .foregroundColor(currentAppearance.textColor.opacity(0.88))
                            .lineLimit(1)
                            .minimumScaleFactor(0.5)

                        Text(hijriDateString(for: model.displayedDate))
                            .appFont(size: 10, weight: .medium)
                            .foregroundColor(currentAppearance.textColor.opacity(0.55))
                            .lineLimit(1)
                            .minimumScaleFactor(0.5)
                    }
                    .padding(.leading, 10)
                    .padding(.trailing, isTodayInSheffield(model.displayedDate) ? 10 : 40)
                    .padding(.vertical, 8)
                    .frame(minWidth: 0, maxWidth: .infinity)
                }
                .buttonStyle(.hapticPlain)
                .accessibilityLabel(Text(homeLS("accessibility.pick_date", locale: locale)))
                .accessibilityHint(Text(homeLS("accessibility.pick_date_hint", locale: locale)))

                if !isTodayInSheffield(model.displayedDate) {
                    Button(action: model.goToToday) {
                        Image(systemName: "arrow.counterclockwise")
                            .appFont(size: 13, weight: .semibold)
                            .foregroundStyle(currentAppearance.textColor.opacity(0.9))
                            .frame(width: 28, height: 28)
                            .background(Circle().fill(Color.white.opacity(0.18)))
                    }
                    .frame(width: 44, height: 44)
                    .buttonStyle(.hapticPlain)
                    .accessibilityLabel(Text(homeLS("home.return_to_today", locale: locale)))
                }
            }
            .frame(minWidth: 0, maxWidth: .infinity)
            .homeGlass(
                in: Capsule(style: .continuous),
                fallback: Color.white.opacity(0.18),
                fallbackStroke: currentAppearance.textColor.opacity(0.12)
            )

            dateNavStepButton(
                systemName: "chevron.right",
                accessibilityKey: "accessibility.next_day",
                action: model.goToNextDay
            )
            .fixedSize()
        }
    }

    private func dateNavStepButton(
        systemName: String,
        accessibilityKey: String,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemName)
                .appFont(size: 16, weight: .semibold)
                .foregroundColor(currentAppearance.textColor.opacity(0.72))
                .frame(width: 44, height: 44)
                .homeGlass(in: Circle(), fallback: Color.white.opacity(0.18))
        }
        .buttonStyle(.hapticPlain)
        .accessibilityLabel(Text(homeLS(accessibilityKey, locale: locale)))
    }

    @ViewBuilder
    private func datePickerSheet() -> some View {
        NavigationStack {
            DatePicker(
                homeLS("home.pick_date_title", locale: locale),
                selection: $datePickerSelection,
                displayedComponents: .date
            )
            .datePickerStyle(.graphical)
            .labelsHidden()
            .environment(\.timeZone, PrayerTimesEngine.sheffieldTimeZone)
            .padding(.horizontal, 12)
            .navigationTitle(homeLS("home.pick_date_title", locale: locale))
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(homeLS("action.cancel", locale: locale)) {
                        showingDatePicker = false
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(homeLS("settings.done", locale: locale)) {
                        model.goToDate(datePickerSelection)
                        showingDatePicker = false
                    }
                    .fontWeight(.semibold)
                }
            }
        }
        // Never full height, where the system turns the sheet solid instead of Liquid Glass.
        // A fixed height, not `.medium`, so a six week month also fits on small phones.
        .presentationDetents([.height(460)])
    }

    private func dateString(for date: Date) -> String {
        let formatter = DateFormatter()
        formatter.locale = locale
        formatter.dateFormat = "EEEE, d MMMM"
        return formatter.string(from: date)
    }

    private func hijriDateString(for date: Date) -> String {
        let islamicCalendar = Calendar(identifier: settings.hijriCalendar.identifier)
        let formatter = DateFormatter()
        formatter.calendar = islamicCalendar
        formatter.locale = locale
        formatter.dateFormat = "d MMMM yyyy"
        return formatter.string(from: date)
    }

    private func checkWhatsNew() {
        let currentBuild = WhatsNew.fullVersionString
        guard settings.hasCompletedOnboarding else { return }
        guard !onboarding.isActive else { return }
        if settings.lastSeenBuildVersion != currentBuild {
            showingWhatsNew = true
            return
        }
        // What’s New already seen for this build — still offer Prayer Focus once if needed.
        presentPrayerFocusOnboardingIfNeeded()
    }

    private func checkForUpdateIfNeeded() {
        guard !hasCheckedForUpdate else { return }
        guard settings.hasCompletedOnboarding else { return }
        hasCheckedForUpdate = true

        Task {
            let status = await AppUpdateChecker.checkForUpdate()
            switch status {
            case .updateAvailable(let release):
                pendingRelease = release
                presentUpdateAlertIfReady()
            case .upToDate, .checkFailed:
                break
            }
        }
    }

    private func presentTestUpdateAlert() {
        Task {
            pendingRelease = await AppUpdateChecker.fetchLatestRelease() ?? MasjidlyRelease.testRelease
            presentUpdateAlertIfReady()
        }
    }

    private func presentUpdateAlertIfReady() {
        guard pendingRelease != nil else { return }
        guard settings.hasCompletedOnboarding else { return }
        guard !onboarding.isActive else { return }
        guard !showingWhatsNew else { return }
        guard !reviewPrompt.showEnjoymentPrompt else { return }
        guard !showReviewFeedbackPrompt else { return }
        guard !showingSettings else { return }
        guard !showingTimetable else { return }
        guard !showingClosestMosquePrompt else { return }
        showUpdateAlert = true
    }

    private func openReviewFeedbackEmail() {
        let mosqueName: String? = {
            guard let id = settings.selectedMosqueId else { return nil }
            return model.mosques.first { $0.id == id }?.name
        }()
        let context = MasjidlySupportMail.currentContext(mosqueName: mosqueName)
        guard let url = MasjidlySupportMail.mailtoURL(category: .feedback, locale: locale, context: context) else { return }
        openURL(url)
    }

    private var reviewFeedbackTitle: String {
        homeLS("review.feedback.title", locale: locale)
    }

    private var reviewFeedbackMessage: String {
        homeLS("review.feedback.message", locale: locale)
    }

    private var reviewFeedbackSendLabel: String {
        homeLS("review.feedback.send", locale: locale)
    }

    private var reviewFeedbackLaterLabel: String {
        homeLS("review.feedback.later", locale: locale)
    }

    private var updateAlertTitle: String {
        switch settings.appLanguage {
        case .arabic: return "تحديث متوفر"
        case .urdu: return "اپ ڈیٹ دستیاب ہے"
        case .indonesian: return "Pembaruan Tersedia"
        default: return "Update Available"
        }
    }

    private var updateNowLabel: String {
        switch settings.appLanguage {
        case .arabic: return "فتح المتجر"
        case .urdu: return "اسٹور کھولیں"
        case .indonesian: return "Buka App Store"
        default: return "Open App Store"
        }
    }

    private var updateLaterLabel: String {
        switch settings.appLanguage {
        case .arabic: return "لاحقاً"
        case .urdu: return "بعد میں"
        case .indonesian: return "Nanti"
        default: return "Later"
        }
    }

    private var updateMessage: String {
        switch settings.appLanguage {
        case .arabic: return "نسخة أحدث من مسجدلي جاهزة للتثبيت."
        case .urdu: return "مسجدلی کا نیا ورژن انسٹال کرنے کے لیے تیار ہے۔"
        case .indonesian: return "Versi baru Masjidly siap dipasang."
        default: return "A newer version of Masjidly is ready."
        }
    }

    private func handleQiblaAuthorizationStatusChange(_ status: CLAuthorizationStatus) {
        let isAuthorized = status == .authorizedWhenInUse || status == .authorizedAlways
        if isAuthorized {
            settings.hideQiblaCompass = false
        }
    }

    private func selectMosque(_ mosque: Mosque) {
        if settings.openMosqueTabIds.isEmpty, let previous = settings.selectedMosqueId ?? model.selectedMosque?.id {
            settings.openMosqueTabIds = [previous]
        }
        if !settings.openMosqueTabIds.contains(mosque.id) {
            settings.openMosqueTabIds.append(mosque.id)
        }
        settings.activeMosqueTabId = mosque.id
        model.selectedMosque = mosque
        settings.selectedMosqueId = mosque.id
        settings.selectedMosqueSlug = mosque.slug
        settings.selectedCityGroupingKey = mosque.cityGroupingKey
        settings.selectedCountryGroupingKey = MosqueDefaults.countryGroupingKey(for: mosque)
        Task {
            try? await model.refreshPrayerPayload(for: mosque)
            await model.refreshWidgetSnapshotForCurrentMosque()
            await model.resyncNotificationsIfNeeded()
        }
    }

    private func formatTime(_ t: String) -> String {
        PrayerTimesEngine.formatPrayerTimeForDisplay(t, uses24Hour: settings.uses24HourTime, locale: locale)
    }

    private func isFridayInSheffield(_ date: Date) -> Bool {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        return cal.component(.weekday, from: date) == 6
    }

    private func isTodayInSheffield(_ date: Date) -> Bool {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        return cal.isDate(date, inSameDayAs: Date())
    }

    private func secondJummahSubtitleLine(raw: String?) -> String? {
        let slots = PrayerTimesEngine.splitJummahIqamahTimes(raw)
        guard slots.count >= 2 else { return nil }
        let base = PrayerLocalization.displayName(canonicalEnglish: "Jummah", locale: locale)
        return "\(base) 2: \(formatTime(slots[1]))"
    }

    private func displayJummahTime(raw: String?, fallbackDhuhr: String) -> String {
        let slots = PrayerTimesEngine.splitJummahIqamahTimes(raw)
        return slots.first ?? fallbackDhuhr
    }

    private func wallClockToday(_ time: String, now: Date) -> Date? {
        let parts = time.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return nil }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = PrayerTimesEngine.sheffieldTimeZone
        return cal.date(bySettingHour: parts[0], minute: parts[1], second: 0, of: cal.startOfDay(for: now))
    }

    private func iqamahString(for prayerName: String, daily: DailyPrayerTimes, iq: DailyIqamahTimes?, mosqueSlug: String) -> String? {
        guard let iq else { return nil }
        let date = model.displayedDate
        switch prayerName {
        case "Fajr":
            return PrayerTimesEngine.getIqamahTime(prayer: "fajr", adhanTime: daily.fajr, iqamahTimes: iq)
        case "Sunrise":
            return nil
        case "Dhuhr":
            if isFridayInSheffield(date) { return nil }
            return PrayerTimesEngine.getDisplayIqamah(
                prayer: "dhuhr", adhanTime: daily.dhuhr, iqamahTimes: iq,
                mosqueSlug: mosqueSlug, date: date, maghribAdhan: daily.maghrib
            )
        case "Jummah":
            return nil
        case "Asr":
            return PrayerTimesEngine.selectAsrIqamahTime(iq.asr, adhanTime: daily.asr, preference: settings.asrIqamahPreference)
        case "Maghrib":
            return PrayerTimesEngine.getDisplayIqamah(
                prayer: "maghrib", adhanTime: daily.maghrib, iqamahTimes: iq,
                mosqueSlug: mosqueSlug, date: date, maghribAdhan: daily.maghrib
            )
        case "Isha":
            return PrayerTimesEngine.resolveIshaIqamahForDisplay(
                slug: mosqueSlug,
                date: date,
                ishaAdhan: daily.isha,
                iqamahTimes: iq,
                maghribAdhan: daily.maghrib
            )
        default:
            return nil
        }
    }

    private func duhaSubtitleLine(daily: DailyPrayerTimes) -> String? {
        guard settings.showDuhaTime else { return nil }
        guard let window = PrayerTimesEngine.duhaWindow(sunrise: daily.sunrise, dhuhr: daily.dhuhr) else { return nil }
        let start = formatTime(window.start)
        let end = formatTime(window.end)
        let format = homeLS("home.duha_format", locale: locale)
        return String(format: format, locale: locale, arguments: [start, end])
    }

    /// Subtitle under adhan as localized `Iqamah: <time>`; when iqamah equals adhan, uses the same formatted string as the hero adhan.
    private func iqamahSubtitleLine(
        prayerName: String,
        adhanRaw: String,
        daily: DailyPrayerTimes,
        iq: DailyIqamahTimes?,
        mosqueSlug: String
    ) -> String? {
        guard let raw = iqamahString(for: prayerName, daily: daily, iq: iq, mosqueSlug: mosqueSlug) else { return nil }
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        if trimmed.isEmpty { return nil }
        let adhanFormatted = formatTime(adhanRaw)
        let iqFormatted: String
        iqFormatted = formatTime(raw)
        let displayTime = iqFormatted == adhanFormatted ? adhanFormatted : iqFormatted
        let format = homeLS("home.iqamah_format", locale: locale)
        return String(format: format, locale: locale, arguments: [displayTime])
    }
}

private extension View {
    func enjoymentReviewAlert(
        title: String,
        message: String,
        loveTitle: String,
        notReallyTitle: String,
        isPresented: Binding<Bool>,
        onLoveIt: @escaping () -> Void,
        onNotReally: @escaping () -> Void
    ) -> some View {
        alert(title, isPresented: isPresented) {
            Button(loveTitle) {
                HapticFeedback.buttonTap()
                onLoveIt()
            }
            Button(notReallyTitle, role: .cancel) {
                HapticFeedback.buttonTap()
                onNotReally()
            }
        } message: {
            Text(message)
        }
    }
}

// MARK: - Notification Names

extension Notification.Name {
    #if DEBUG
    static let masjidlyShowTimetableChangePreview = Notification.Name("masjidly.show.timetableChangePreview")
    #endif
    static let masjidlyShowWhatsNew = Notification.Name("masjidly.show.whatsnew")
    static let masjidlyShowUpdatePrompt = Notification.Name("masjidly.show.updatePrompt")
    static let masjidlyShowClosestMosquePrompt = Notification.Name("masjidly.show.closestMosquePrompt")
}

// MARK: - Viewport-aware layout

extension View {
    /// Liquid Glass on iOS 26 and later, the flat fill on earlier systems.
    @ViewBuilder
    func homeGlass<S: InsettableShape>(
        in shape: S,
        tint: Color? = nil,
        fallback: Color,
        fallbackStroke: Color = .clear,
        fallbackStrokeWidth: CGFloat = 0.5
    ) -> some View {
        if #available(iOS 26.0, *) {
            contentShape(shape)
                .glassEffect(.regular.tint(tint).interactive(), in: shape)
        } else {
            background(shape.fill(fallback))
                .overlay(shape.strokeBorder(fallbackStroke, lineWidth: fallbackStrokeWidth).allowsHitTesting(false))
        }
    }
}

/// Lets neighbouring glass shapes flow into each other on iOS 26 and later.
private struct HomeGlassGroup<Content: View>: View {
    let spacing: CGFloat
    @ViewBuilder let content: Content

    var body: some View {
        if #available(iOS 26.0, *) {
            GlassEffectContainer(spacing: spacing) { content }
        } else {
            content
        }
    }
}

private extension View {
    /// Identifies a glass shape so it can split from and merge into its neighbours.
    @ViewBuilder
    func homeMenuGlassID(_ id: String, in namespace: Namespace.ID) -> some View {
        if #available(iOS 26.0, *) {
            glassEffectID(id, in: namespace)
        } else {
            self
        }
    }
}

private struct MosqueTabDropDelegate: DropDelegate {
    let targetId: String
    let ids: [String]
    @Binding var draggingId: String?
    let reorder: ([String]) -> Void

    func validateDrop(info: DropInfo) -> Bool { draggingId != nil }

    func dropEntered(info: DropInfo) {
        guard let dragging = draggingId, dragging != targetId,
              let from = ids.firstIndex(of: dragging),
              let to = ids.firstIndex(of: targetId) else { return }
        var reordered = ids
        reordered.move(fromOffsets: IndexSet(integer: from), toOffset: to > from ? to + 1 : to)
        reorder(reordered)
    }

    func dropUpdated(info: DropInfo) -> DropProposal? { DropProposal(operation: .move) }

    func performDrop(info: DropInfo) -> Bool {
        draggingId = nil
        return true
    }
}

private struct HomeViewportMetrics: Sendable {
    let width: CGFloat
    let height: CGFloat
    let safeTop: CGFloat
    let safeBottom: CGFloat
    let safeTrailing: CGFloat
    let safeLeading: CGFloat

    init(geometry: GeometryProxy, sideInsets: EdgeInsets) {
        let s = geometry.size
        width = s.width
        height = s.height
        safeTop = geometry.safeAreaInsets.top
        safeBottom = geometry.safeAreaInsets.bottom
        safeTrailing = sideInsets.trailing
        safeLeading = sideInsets.leading
    }

    private var contentWidth: CGFloat { min(width, 560) }
    private var compactHeight: Bool { height < 700 }
    private var narrowWidth: Bool { width < 360 }

    var backgroundGlowDiameter: CGFloat {
        min(480, max(280, width * 1.05))
    }

    var backgroundGlowOffsetX: CGFloat { width * 0.48 }

    var backgroundGlowOffsetY: CGFloat { -max(80, width * 0.22) }

    /// Short, wide viewport (landscape phone) where the stacked portrait layout cannot fit.
    var isCompactLandscape: Bool { width > height && height < 600 }

    var topChromeInset: CGFloat {
        isCompactLandscape ? max(safeTop, 12) + 4 : max(safeTop, 56) + 12
    }

    /// Grows the prayer page on large screens (iPad); phones stay at 1.
    var contentScale: CGFloat {
        guard !isCompactLandscape else { return 1 }
        return min(max(min(width / 430, height / 760), 1), 1.6)
    }

    /// Space the landscape prayer page leaves for the top bar (44pt buttons) and bottom mosque tabs.
    var landscapeContentInsets: EdgeInsets {
        EdgeInsets(
            top: topChromeInset + 44 + 8,
            leading: leadingChromeInset,
            bottom: max(safeBottom, 12) + 20 + 44 + 8,
            trailing: trailingChromeInset
        )
    }

    var trailingChromeInset: CGFloat {
        max(safeTrailing, 20)
    }

    var leadingChromeInset: CGFloat {
        max(safeLeading, 20)
    }
}

#Preview {
    let settings = SettingsStore()
    let repo = ConvexPrayerRepository(service: ConvexService())
    let scheduler = PrayerNotificationScheduler(repository: repo)
    let cache = PrayerTimesDiskCache()
    let homeVM = HomeViewModel(repository: repo, settings: settings, notificationScheduler: scheduler, diskCache: cache)
    let settingsVM = SettingsViewModel(repository: repo, settings: settings, notificationScheduler: scheduler, diskCache: cache)
    let onboarding = OnboardingFlowController(
        settings: settings,
        homeViewModel: homeVM,
        settingsViewModel: settingsVM,
        notificationScheduler: scheduler
    )
    let review = AppReviewPromptCoordinator(settings: settings)
    return NavigationStack {
        MasjidlyRootView(homeViewModel: homeVM)
            .environment(settings)
            .environment(settingsVM)
            .environment(onboarding)
            .environment(review)
    }
}

/// Fades a full screen cover in over the home screen.
private struct QuickFadeCover: ViewModifier {
    @State private var isShown = false

    func body(content: Content) -> some View {
        content
            .opacity(isShown ? 1 : 0)
            .onAppear {
                withAnimation(.easeOut(duration: 0.15)) { isShown = true }
            }
            .presentationBackground(.clear)
    }
}
