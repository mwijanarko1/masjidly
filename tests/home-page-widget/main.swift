import Foundation

func expectEqual<T: Equatable>(_ actual: T, _ expected: T, _ context: String) {
    guard actual == expected else {
        let message = "FAIL \(context): expected \(expected), got \(actual)\n"
        FileHandle.standardError.write(Data(message.utf8))
        exit(EXIT_FAILURE)
    }
}

func instant(_ isoDate: String) -> Date {
    ISO8601DateFormatter().date(from: isoDate)!
}

func day(
    _ date: String,
    fajr: String = "05:00",
    fajrIqamah: String = "05:20",
    dhuhr: String = "13:00",
    dhuhrIqamah: String = "13:30",
    maghrib: String = "19:45",
    ishaIqamah: String = "21:30",
    jummah: String = "13:15,14:00,14:30"
) -> MasjidlyWidgetDaySnapshot {
    MasjidlyWidgetDaySnapshot(
        date: date,
        prayers: MasjidlyWidgetDailyPrayerTimes(
            date: date, fajr: fajr, sunrise: "06:10", dhuhr: dhuhr,
            asr: "17:10", maghrib: maghrib, isha: "21:10"
        ),
        iqamah: MasjidlyWidgetDailyIqamahTimes(
            fajr: fajrIqamah, dhuhr: dhuhrIqamah, asr: "17:25",
            maghrib: "19:50", isha: ishaIqamah, jummah: jummah
        )
    )
}

func makeSnapshot(
    _ days: [MasjidlyWidgetDaySnapshot],
    at isoDate: String,
    language: AppLanguage = .english,
    uses24HourTime: Bool = false
) -> MasjidlyWidgetSnapshot {
    MasjidlyWidgetSnapshot(
        schemaVersion: 1,
        generatedAt: instant(isoDate),
        mosque: MasjidlyWidgetMosqueSnapshot(
            id: "home-widget-test", name: "Test Mosque", slug: "home-widget-test",
            citySlug: nil, cityName: nil, countryCode: nil, countryName: nil
        ),
        days: days,
        uses24HourTime: uses24HourTime,
        appLanguageRawValue: language.rawValue,
        asrIqamahPreference: nil
    )
}

func resolve(
    _ days: [MasjidlyWidgetDaySnapshot],
    at isoDate: String,
    language: AppLanguage = .english,
    uses24HourTime: Bool = false
) -> MasjidlyWidgetState {
    let snapshot = makeSnapshot(days, at: isoDate, language: language, uses24HourTime: uses24HourTime)
    let state = MasjidlyWidgetResolver.resolve(snapshot: snapshot, now: instant(isoDate), includeTomorrowFajr: false)
    expectEqual(state.kind, .content, "resolver content at \(isoDate)")
    return state
}

func withDefaults(_ run: (String) -> Void) {
    let suite = "masjidly.home-widget.integration.\(UUID().uuidString)"
    defer { UserDefaults(suiteName: suite)?.removePersistentDomain(forName: suite) }
    run(suite)
}

func verifySelectionAndCountdown() {
    withDefaults { suite in
        let store = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        let days = [day("2026-06-25")]
        let beforeAdhan = resolve(days, at: "2026-06-25T11:59:59Z")
        let initial = HomePageWidgetModel(state: beforeAdhan, store: store)
        expectEqual(initial.slots.map(\.id), ["fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"], "slot order")
        expectEqual(initial.slots.map(\.letter), ["F", "S", "D", "A", "M", "I"], "English letters")
        expectEqual(initial.currentIndex, 2, "Dhuhr current before adhan")
        expectEqual(initial.selectedIndex, 2, "default selection follows Dhuhr")
        expectEqual(initial.showsCountdown, false, "default countdown state")

        let focus = HomePageWidgetModel.focusKey(for: beforeAdhan)
        store.select(prayerId: "isha", focus: focus)

        let staleStore = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        let staleFace = HomePageWidgetModel(state: beforeAdhan, store: staleStore)
        store.setShowsCountdown(!initial.showsCountdown)
        expectEqual(store.showsCountdown, true, "first tap turns the countdown on")
        staleStore.setShowsCountdown(!staleFace.showsCountdown)
        expectEqual(staleStore.showsCountdown, true, "a second widget still showing prayers leaves the countdown on")

        let reopenedStore = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        let drawTime = "2026-06-25T12:29:59Z"
        let snapshot = makeSnapshot(days, at: drawTime)
        let beforeIqamah = MasjidlyWidgetResolver.resolve(snapshot: snapshot, now: instant(drawTime), includeTomorrowFajr: false)
        let duringDhuhr = HomePageWidgetModel(state: beforeIqamah, store: reopenedStore)
        expectEqual(HomePageWidgetModel.focusKey(for: beforeIqamah), focus, "focus across Dhuhr adhan")
        expectEqual(duringDhuhr.currentIndex, 2, "Dhuhr current before iqamah")
        expectEqual(duringDhuhr.selectedIndex, 5, "persisted Isha selection during Dhuhr")
        expectEqual(duringDhuhr.slots[duringDhuhr.selectedIndex].name, "Isha", "selected prayer name")
        expectEqual(duringDhuhr.slots[duringDhuhr.selectedIndex].time.lowercased(), "9:10pm", "selected prayer adhan")
        expectEqual(duringDhuhr.slots[duringDhuhr.selectedIndex].iqamahs.map { $0.lowercased() }, ["9:30pm"], "selected prayer iqamah")
        expectEqual(duringDhuhr.showsCountdown, true, "countdown persists when store reopens")

        let atIqamah = resolve(days, at: "2026-06-25T12:30:00Z")
        let asr = HomePageWidgetModel(state: atIqamah, store: reopenedStore)
        expectEqual(asr.currentIndex, 3, "Asr current at Dhuhr iqamah")
        expectEqual(asr.selectedIndex, 3, "selection expires when focus advances to Asr")
        expectEqual(asr.showsCountdown, true, "countdown survives a prayer change")

        reopenedStore.setShowsCountdown(!asr.showsCountdown)
        let restored = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        expectEqual(HomePageWidgetModel(state: atIqamah, store: restored).showsCountdown, false, "turning the countdown off persists")

        let tapTime = instant("2026-06-25T12:30:01Z")
        let tappedPrayerId = duringDhuhr.slots[4].id
        reopenedStore.select(prayerId: tappedPrayerId, snapshot: snapshot, now: tapTime)
        let afterTapState = MasjidlyWidgetResolver.resolve(snapshot: snapshot, now: tapTime, includeTomorrowFajr: false)
        let afterTap = HomePageWidgetModel(state: afterTapState, store: restored)
        expectEqual(afterTap.slots[afterTap.currentIndex].id, "asr", "Asr remains current when the old tile is tapped")
        expectEqual(afterTap.slots[afterTap.selectedIndex].id, "maghrib", "tap on the Dhuhr tile persists under Asr")
        expectEqual(restored.selectedPrayerId(focus: focus), nil, "the tap is no longer filed under Dhuhr")
    }
}

func verifyFriday() {
    withDefaults { suite in
        let store = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        let state = resolve([day("2026-06-26")], at: "2026-06-26T12:45:00Z", language: .arabic)
        let model = HomePageWidgetModel(state: state, store: store)
        expectEqual(state.prayerName, "الجمعة 2", "resolver focuses the second Jummah service")
        expectEqual(model.slots.map(\.id), ["fajr", "sunrise", "dhuhr", "asr", "maghrib", "isha"], "Friday slot order")
        expectEqual(model.currentIndex, 2, "Jummah occupies the current Dhuhr slot")
        let jummah = model.slots[2]
        let services = state.rows.filter { $0.id.hasPrefix("jummah_") }.flatMap(\.iqamahs)
        expectEqual(services.count, 3, "resolver Jummah service count")
        expectEqual(jummah.isJummah, true, "multi-service Jummah")
        expectEqual(jummah.name, "الجمعة", "localized Jummah name without service number")
        expectEqual(jummah.letter, "ج", "Jummah letter without Arabic article")
        expectEqual(jummah.time, services[0], "Jummah displays the first service after it ends")
        expectEqual(jummah.iqamahs, Array(services.dropFirst()), "Jummah lists the remaining services")

        let singleState = resolve([day("2026-06-26", jummah: "14:00")], at: "2026-06-26T12:45:00Z", uses24HourTime: true)
        let single = HomePageWidgetModel(state: singleState, store: store).slots[2]
        expectEqual(single.name, "Jummah", "single-service Jummah name")
        expectEqual(single.isJummah, true, "single-service Jummah")
        expectEqual(single.time, "14:00", "single Jummah service time")
        expectEqual(single.iqamahs, [], "no extra service line for a single Jummah")

        let noServiceState = resolve([day("2026-06-26", jummah: "")], at: "2026-06-26T12:15:00Z", uses24HourTime: true)
        let noService = HomePageWidgetModel(state: noServiceState, store: store).slots[2]
        expectEqual(noService.isJummah, true, "Friday Dhuhr slot remains Jummah without a service time")
        expectEqual(noService.time, "13:00", "Jummah without a service time displays the Dhuhr adhan")
        expectEqual(noService.iqamahs, [], "Jummah without a service time has no iqamah line")
    }
}

func verifyAfterIsha() {
    withDefaults { suite in
        let store = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        // The spring clock change puts both London midnights on the same UTC day.
        let days = [day("2026-03-29"), day("2026-03-30", fajr: "04:51", fajrIqamah: "05:12")]
        let morning = resolve(days, at: "2026-03-29T03:00:00Z", uses24HourTime: true)
        let sundayFajrFocus = HomePageWidgetModel.focusKey(for: morning)
        expectEqual(morning.prayerId, "fajr", "Sunday morning focus")
        store.select(prayerId: "sunrise", focus: sundayFajrFocus)
        expectEqual(HomePageWidgetModel(state: morning, store: store).selectedIndex, 1, "Sunrise can be selected")

        let beforeCutoff = resolve(days, at: "2026-03-29T20:39:59Z", uses24HourTime: true)
        let sunday = HomePageWidgetModel(state: beforeCutoff, store: store)
        expectEqual(sunday.currentIndex, 5, "Isha remains current before the ten-minute cutoff")
        expectEqual(sunday.slots[0].time, "05:00", "Sunday timetable before cutoff")

        let atCutoff = resolve(days, at: "2026-03-29T20:40:00Z", uses24HourTime: true)
        let monday = HomePageWidgetModel(state: atCutoff, store: store)
        let mondayFajrFocus = HomePageWidgetModel.focusKey(for: atCutoff)
        expectEqual(atCutoff.displayDate, instant("2026-03-29T23:00:00Z"), "Monday London midnight")
        expectEqual(mondayFajrFocus == sundayFajrFocus, false, "Fajr focus uses the London day across the clock change")
        expectEqual(monday.currentIndex, 0, "tomorrow's Fajr is current at the cutoff")
        expectEqual(monday.selectedIndex, 0, "Sunday's Fajr selection expires for Monday's Fajr")
        expectEqual(monday.slots[0].time, "04:51", "tomorrow's Fajr adhan")
        expectEqual(monday.slots[0].iqamahs, ["05:12"], "tomorrow's Fajr iqamah")
        expectEqual(store.selectedPrayerId(focus: mondayFajrFocus), nil, "selection lookup rejects the previous London day")

        let lateTap = "2026-03-29T20:39:59Z"
        store.select(prayerId: "sunrise", snapshot: makeSnapshot(days, at: lateTap), now: instant(lateTap))
        let tapped = HomePageWidgetModel(state: beforeCutoff, store: store)
        expectEqual(tapped.slots[tapped.selectedIndex].id, "sunrise", "tap before rollover is filed under today's Isha")
    }
}

@discardableResult
func expectTimeline(
    snapshot: MasjidlyWidgetSnapshot,
    now: Date,
    dates: [Date],
    context: String
) -> [(date: Date, state: MasjidlyWidgetState)] {
    let entries: [(date: Date, state: MasjidlyWidgetState)] = HomePageWidgetModel.timeline(snapshot: snapshot, now: now)
    expectEqual(entries.map { $0.date }, dates, "\(context) entry dates")
    for entry in entries {
        let expectedState = MasjidlyWidgetResolver.resolve(snapshot: snapshot, now: entry.date, includeTomorrowFajr: false)
        expectEqual(entry.state.kind, expectedState.kind, "\(context) state kind at \(entry.date)")
        // Stale states stamp displayDate with the wall clock on each resolver call.
        if expectedState.kind == .content {
            expectEqual(entry.state, expectedState, "\(context) resolver state at \(entry.date)")
        }
    }
    return entries
}

func verifyDaytimeTimeline() {
    let start = "2026-06-25T11:57:17Z"
    let now = instant(start)
    let noon = instant("2026-06-25T12:00:00Z")
    let snapshot = makeSnapshot([day("2026-06-25", dhuhr: "13:02", dhuhrIqamah: "13:17")], at: start)
    let minutes = [0] + Array(2...17) + Array(stride(from: 20, through: 55, by: 5))
    let entries = expectTimeline(
        snapshot: snapshot, now: now,
        dates: [now] + minutes.map { noon.addingTimeInterval(Double($0) * 60) },
        context: "daytime across Dhuhr"
    )
    let adhan = instant("2026-06-25T12:02:00Z")
    let iqamah = instant("2026-06-25T12:17:00Z")
    expectEqual(entries.first?.state.targetDate, adhan, "Dhuhr adhan is the initial target")
    expectEqual(entries.first { $0.date == adhan }?.state.targetDate, iqamah, "Dhuhr iqamah is the target at adhan")
    expectEqual(entries.first { $0.date == iqamah }?.state.prayerId, "asr", "Asr is current at Dhuhr iqamah")

    let afternoon = instant("2026-06-25T14:00:00Z")
    expectTimeline(
        snapshot: snapshot, now: afternoon,
        dates: (0...12).map { afternoon.addingTimeInterval(Double($0) * 300) },
        context: "daytime with no prayer events"
    )
}

func verifyFourMinuteIqamahTimeline() {
    let start = "2026-06-25T11:59:59Z"
    let now = instant(start)
    let adhan = instant("2026-06-25T12:00:00Z")
    let iqamah = instant("2026-06-25T12:04:00Z")
    let snapshot = makeSnapshot([day("2026-06-25", dhuhrIqamah: "13:04")], at: start)
    let minutes = Array(0...4) + Array(stride(from: 5, through: 55, by: 5))
    let entries = expectTimeline(
        snapshot: snapshot, now: now,
        dates: [now] + minutes.map { adhan.addingTimeInterval(Double($0) * 60) },
        context: "four-minute Dhuhr iqamah countdown"
    )
    for entry in entries where entry.date >= adhan && entry.date < iqamah {
        expectEqual(entry.state.progressStartDate, adhan, "countdown progress starts at Dhuhr adhan")
        expectEqual(entry.state.targetDate, iqamah, "countdown targets Dhuhr iqamah")
    }
    expectEqual(entries.first { $0.date == iqamah }?.state.prayerId, "asr", "Asr is current at the four-minute iqamah")
}

func verifyTimelineHorizon() {
    let start = "2026-06-25T11:01:59Z"
    let now = instant(start)
    let adhan = instant("2026-06-25T12:02:00Z")
    let snapshot = makeSnapshot([day("2026-06-25", dhuhr: "13:02")], at: start)
    let firstTick = instant("2026-06-25T11:05:00Z")
    let ticks = (0...11).map { firstTick.addingTimeInterval(Double($0) * 300) }
    let entries = expectTimeline(
        snapshot: snapshot, now: now, dates: [now] + ticks + [adhan],
        context: "Dhuhr adhan one second beyond the hour"
    )
    expectEqual(entries.last?.state.targetDate, instant("2026-06-25T12:30:00Z"), "the extended timeline advances to Dhuhr iqamah at adhan")

    let fiveMinutesBeyond = instant("2026-06-25T10:57:00Z")
    let eleven = instant("2026-06-25T11:00:00Z")
    expectTimeline(
        snapshot: snapshot, now: fiveMinutesBeyond, dates: [fiveMinutesBeyond, eleven] + ticks + [adhan],
        context: "Dhuhr adhan five minutes beyond the hour"
    )

    let tooFar = fiveMinutesBeyond.addingTimeInterval(-1)
    expectTimeline(
        snapshot: snapshot, now: tooFar, dates: [tooFar, eleven] + ticks.dropLast(),
        context: "Dhuhr adhan more than five minutes beyond the hour"
    )
}

func verifyAfterIshaTimeline() {
    let days = [day("2026-03-29", ishaIqamah: "21:32"), day("2026-03-30", fajr: "04:51", fajrIqamah: "05:12")]
    let start = "2026-03-29T20:29:59Z"
    let snapshot = makeSnapshot(days, at: start, uses24HourTime: true)
    let now = instant(start)
    let firstWholeMinute = instant("2026-03-29T20:30:00Z")
    let iqamah = instant("2026-03-29T20:32:00Z")
    let cutoff = instant("2026-03-29T20:42:00Z")
    let minutes = [0, 2, 5, 10, 12] + Array(stride(from: 15, through: 55, by: 5))
    let entries = expectTimeline(
        snapshot: snapshot, now: now,
        dates: [now] + minutes.map { firstWholeMinute.addingTimeInterval(Double($0) * 60) },
        context: "Isha iqamah and rollover"
    )
    expectEqual(entries.first?.state.targetDate, iqamah, "Isha iqamah is the initial target")
    let atIqamah = entries.first { $0.date == iqamah }
    expectEqual(atIqamah?.state.prayerId, "isha", "Isha remains current at iqamah")
    expectEqual(atIqamah?.state.targetDate, nil, "no target at Isha iqamah")
    let atCutoff = entries.first { $0.date == cutoff }
    expectEqual(atCutoff?.state.prayerId, "fajr", "tomorrow's Fajr becomes current at the cutoff minute")
    expectEqual(atCutoff?.state.targetDate, instant("2026-03-30T03:51:00Z"), "rollover targets tomorrow's Fajr adhan")

    let beforeMidnightTime = "2026-03-29T22:57:17Z"
    let todayOnly = makeSnapshot([days[0]], at: beforeMidnightTime)
    let midnight = instant("2026-03-29T23:00:00Z")
    let beforeMidnight = instant(beforeMidnightTime)
    let midnightEntries = expectTimeline(
        snapshot: todayOnly, now: beforeMidnight,
        dates: [beforeMidnight, midnight],
        context: "missing tomorrow's timetable"
    )
    expectEqual(midnightEntries.first?.state.kind, .content, "today's timetable remains visible before London midnight")
    expectEqual(midnightEntries.last?.state.kind, .stale, "missing tomorrow's data becomes stale at London midnight")
    expectTimeline(snapshot: todayOnly, now: midnight, dates: [midnight], context: "already stale")
}

func verifyStraightAfterMaghribTimeline() {
    let days = [
        day("2026-06-25", maghrib: "19:41", ishaIqamah: "Straight after Maghrib"),
        day("2026-06-26", fajr: "04:51")
    ]
    let start = "2026-06-25T18:50:59Z"
    let now = instant(start)
    let snapshot = makeSnapshot(days, at: start, uses24HourTime: true)
    let cutoff = instant("2026-06-25T18:51:00Z")
    let firstTick = instant("2026-06-25T18:55:00Z")
    let entries = expectTimeline(
        snapshot: snapshot, now: now,
        dates: [now, cutoff] + (0...11).map { firstTick.addingTimeInterval(Double($0) * 300) },
        context: "Straight after Maghrib rollover to Friday"
    )
    expectEqual(entries.first?.state.prayerId, "isha", "Isha is current just before Thursday's cutoff")
    expectEqual(entries.first?.state.iqamahTime, "19:41", "Straight after Maghrib uses the Maghrib adhan")
    expectEqual(entries.first?.state.targetDate, instant("2026-06-25T20:10:00Z"), "Isha adhan is still the target before rollover")
    let firstFajr = entries.first { $0.state.prayerId == "fajr" }
    expectEqual(firstFajr?.date, cutoff, "Friday Fajr first appears at 19:51 London time")
    expectEqual(firstFajr?.state.displayDate, instant("2026-06-25T23:00:00Z"), "rollover shows Friday's timetable")
    expectEqual(firstFajr?.state.targetDate, instant("2026-06-26T03:51:00Z"), "rollover targets Friday's Fajr adhan")

    let horizonStart = cutoff.addingTimeInterval(-3_601)
    let firstHorizonTick = instant("2026-06-25T17:55:00Z")
    let maghribAdhan = instant("2026-06-25T18:41:00Z")
    let fiveMinuteTicks = (0...9).map { firstHorizonTick.addingTimeInterval(Double($0) * 300) }
    let maghribTicks = (0...9).map { maghribAdhan.addingTimeInterval(Double($0) * 60) }
    let horizonEntries = expectTimeline(
        snapshot: snapshot, now: horizonStart,
        dates: [horizonStart] + fiveMinuteTicks + maghribTicks + [cutoff],
        context: "Straight after Maghrib rollover one second beyond the hour"
    )
    let beforeRollover = horizonEntries.dropLast().last?.state
    expectEqual(beforeRollover?.prayerId, "isha", "Isha is current after Maghrib iqamah")
    expectEqual(beforeRollover?.targetDate, instant("2026-06-25T20:10:00Z"), "the cutoff is separate from the Isha countdown target")
    expectEqual(horizonEntries.last?.state.prayerId, "fajr", "Friday Fajr is current at the extended cutoff")
}

func verifyNonClockIshaTimeline() {
    let start = "2026-06-25T22:00:00Z"
    let now = instant(start)
    let snapshot = makeSnapshot([day("2026-06-25", ishaIqamah: "After Maghrib"), day("2026-06-26")], at: start)
    let entries = expectTimeline(
        snapshot: snapshot, now: now,
        dates: (0...12).map { now.addingTimeInterval(Double($0) * 300) },
        context: "After Maghrib Isha iqamah in the hour before London midnight"
    )
    expectEqual(entries.dropLast().last?.state.prayerId, "isha", "Isha is current at the last entry before London midnight")
    expectEqual(entries.first?.state.iqamahDate, nil, "After Maghrib has no clock time")
    expectEqual(entries.first?.state.targetDate, nil, "After Maghrib leaves no countdown target")
    expectEqual(entries.last?.state.prayerId, "fajr", "Friday Fajr is current at London midnight")

    let midnight = instant("2026-06-25T23:00:00Z")
    let horizonStart = midnight.addingTimeInterval(-3_601)
    let horizonEntries = expectTimeline(
        snapshot: snapshot, now: horizonStart,
        dates: [horizonStart] + (0...12).map { now.addingTimeInterval(Double($0) * 300) },
        context: "London midnight one second beyond the hour after a non-clock Isha iqamah"
    )
    let beforeMidnight = horizonEntries.dropLast().last?.state
    expectEqual(beforeMidnight?.prayerId, "isha", "Isha remains current before the extended midnight")
    expectEqual(beforeMidnight?.targetDate, nil, "there is no countdown target leading into midnight")
    expectEqual(horizonEntries.last?.state.prayerId, "fajr", "Friday Fajr is current at the extended midnight")
}

func verifyFormattingAndArabicLetters() {
    withDefaults { suite in
        let store = HomePageWidgetStore(defaults: UserDefaults(suiteName: suite)!)
        let days = [day("2026-06-25")]
        let english = resolve(days, at: "2026-06-25T12:00:00Z", uses24HourTime: true)
        let englishModel = HomePageWidgetModel(state: english, store: store)
        expectEqual(englishModel.slots.map(\.time), ["05:00", "06:10", "13:00", "17:10", "19:45", "21:10"], "24-hour adhan and Sunrise times")
        expectEqual(englishModel.slots.map(\.iqamahs), [["05:20"], [], ["13:30"], ["17:25"], ["19:50"], ["21:30"]], "24-hour iqamah times with no iqamah for Sunrise")
        expectEqual(englishModel.slots[2].isJummah, false, "Thursday Dhuhr flag")

        let arabic = resolve(days, at: "2026-06-25T12:00:00Z", language: .arabic, uses24HourTime: true)
        let arabicModel = HomePageWidgetModel(state: arabic, store: store)
        expectEqual(arabicModel.slots.map(\.name), ["الفجر", "الشروق", "الظهر", "العصر", "المغرب", "العشاء"], "full Arabic names")
        expectEqual(arabicModel.slots.map(\.letter), ["ف", "ش", "ظ", "ع", "م", "ع"], "Arabic letters without the article")
    }
}

verifySelectionAndCountdown()
verifyFriday()
verifyAfterIsha()
verifyDaytimeTimeline()
verifyFourMinuteIqamahTimeline()
verifyTimelineHorizon()
verifyAfterIshaTimeline()
verifyStraightAfterMaghribTimeline()
verifyNonClockIshaTimeline()
verifyFormattingAndArabicLetters()
print("Home widget integration checks passed")
