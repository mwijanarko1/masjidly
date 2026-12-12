import SwiftUI

/// Compact modal listing dated old to new prayer time differences after a mosque updates its timetable.
struct TimetableChangeModalView: View {
    let mosqueName: String
    let changes: [TimetableChange]
    let timeTheme: HomeDesign.TimeTheme
    let uses24Hour: Bool
    let locale: Locale
    let onDismiss: () -> Void

    private var copy: TimetableChangeModalCopy { TimetableChangeModalCopy(locale: locale) }
    private var groups: [TimetableChangeGroup] { TimetableChangeDetector.groups(for: changes) }

    var body: some View {
        OnboardingTutorialChrome.card(timeTheme: timeTheme) {
            VStack(spacing: 16) {
                VStack(spacing: 6) {
                    Text(copy.title)
                        .appFont(size: 22, weight: .bold)
                        .foregroundStyle(timeTheme.textColor)
                        .multilineTextAlignment(.center)

                    Text(mosqueName)
                        .appFont(size: 14, weight: .medium)
                        .foregroundStyle(timeTheme.textColor.opacity(0.7))
                        .multilineTextAlignment(.center)
                }
                .padding(.top, 4)
                .accessibilityElement(children: .combine)
                .accessibilityAddTraits(.isHeader)

                ViewThatFits(in: .vertical) {
                    groupList
                    ScrollView {
                        groupList
                            .padding(.vertical, 2)
                    }
                    .contentMargins(.trailing, 12, for: .scrollContent)
                    .scrollIndicators(.visible)
                }

                Button {
                    HapticFeedback.buttonTap()
                    onDismiss()
                } label: {
                    Text(copy.gotIt)
                        .onboardingPrimaryCapsule()
                }
                .buttonStyle(.hapticPlain)
                .accessibilityIdentifier("TimetableChange.GotIt")
            }
            .padding(20)
        }
        .preferredColorScheme(timeTheme.usesLightForeground ? .dark : .light)
        .accessibilityElement(children: .contain)
        .accessibilityAddTraits(.isModal)
        .accessibilityAction(.escape, onDismiss)
        .accessibilityIdentifier("TimetableChange.Modal")
    }

    private var groupList: some View {
        VStack(alignment: .leading, spacing: 14) {
            ForEach(Array(groups.enumerated()), id: \.element.id) { index, group in
                if index > 0 {
                    Rectangle()
                        .fill(timeTheme.textColor.opacity(0.12))
                        .frame(height: 1)
                }
                VStack(alignment: .leading, spacing: 8) {
                    Text(dateTitle(for: group))
                        .appFont(size: 15, weight: .semibold)
                        .foregroundStyle(timeTheme.textColor)
                    ForEach(group.changes) { change in
                        changeRow(change)
                    }
                }
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    private func changeRow(_ change: TimetableChange) -> some View {
        let label = rowLabel(change)
        let oldText = displayTime(change.oldTime)
        let newText = displayTime(change.newTime)
        return ViewThatFits(in: .horizontal) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Text(label)
                    .appFont(size: 14, weight: .regular)
                    .foregroundStyle(timeTheme.textColor.opacity(0.78))
                Spacer(minLength: 8)
                timesView(old: oldText, new: newText)
            }
            VStack(alignment: .leading, spacing: 2) {
                Text(label)
                    .appFont(size: 14, weight: .regular)
                    .foregroundStyle(timeTheme.textColor.opacity(0.78))
                timesView(old: oldText, new: newText)
            }
        }
        .accessibilityElement(children: .ignore)
        .accessibilityLabel("\(label), \(copy.range(oldText, newText))")
    }

    private func timesView(old: String, new: String) -> some View {
        HStack(spacing: 6) {
            Text(old)
                .appFont(size: 14, weight: .regular)
                .strikethrough(true, color: timeTheme.textColor.opacity(0.5))
                .foregroundStyle(timeTheme.textColor.opacity(0.66))
            Image(systemName: "arrow.forward")
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(timeTheme.textColor.opacity(0.66))
                .accessibilityHidden(true)
            Text(new)
                .appFont(size: 15, weight: .bold)
                .foregroundStyle(timeTheme.textColor)
        }
    }

    private func rowLabel(_ change: TimetableChange) -> String {
        let prayer = PrayerLocalization.displayName(canonicalEnglish: change.prayer.canonicalEnglish, locale: locale)
        return "\(prayer) (\(change.kind == .adhan ? copy.adhan : copy.iqamah))"
    }

    private func displayTime(_ raw: String) -> String {
        raw.components(separatedBy: ", ")
            .map { PrayerTimesEngine.formatPrayerTimeForDisplay($0, uses24Hour: uses24Hour, locale: locale) }
            .joined(separator: ", ")
    }

    private func dateTitle(for group: TimetableChangeGroup) -> String {
        if group.startDate == group.endDate {
            return formatDate(group.startDate, template: "EEEdMMM")
        }
        return copy.range(formatDate(group.startDate, template: "EEEdMMM"), formatDate(group.endDate, template: "EEEdMMM"))
    }

    private func formatDate(_ iso: String, template: String) -> String {
        let p = iso.split(separator: "-").compactMap { Int($0) }
        guard p.count == 3 else { return iso }
        let f = DateFormatter()
        f.locale = locale
        f.timeZone = TimeZone(secondsFromGMT: 0)
        f.setLocalizedDateFormatFromTemplate(template)
        return f.string(from: PrayerTimesEngine.sheffieldNoonUTC(year: p[0], month: p[1], day: p[2]))
    }
}

private struct TimetableChangeModalCopy {
    let title: String
    let adhan: String
    let iqamah: String
    let gotIt: String
    private let rangeFormat: String

    init(locale: Locale) {
        let code = locale.language.languageCode?.identifier ?? String(locale.identifier.prefix(2))
        switch code {
        case "ar":
            title = "تم تحديث الجدول"
            adhan = "الأذان"
            iqamah = "الإقامة"
            gotIt = "حسنًا"
            rangeFormat = "%1$@ إلى %2$@"
        case "ur":
            title = "ٹائم ٹیبل اپ ڈیٹ ہو گیا"
            adhan = "اذان"
            iqamah = "اقامت"
            gotIt = "ٹھیک ہے"
            rangeFormat = "%1$@ سے %2$@ تک"
        case "id":
            title = "Jadwal diperbarui"
            adhan = "Azan"
            iqamah = "Iqamah"
            gotIt = "Mengerti"
            rangeFormat = "%1$@ sampai %2$@"
        default:
            title = "Timetable updated"
            adhan = "Adhan"
            iqamah = "Iqamah"
            gotIt = "Got it"
            rangeFormat = "%1$@ to %2$@"
        }
    }

    func range(_ from: String, _ to: String) -> String {
        String(format: rangeFormat, from, to)
    }
}

#Preview {
    TimetableChangeModalView(
        mosqueName: "Muslim Welfare House",
        changes: [
            TimetableChange(date: "2026-11-12", prayer: .isha, kind: .iqamah, oldTime: "20:15", newTime: "19:30"),
            TimetableChange(date: "2026-11-13", prayer: .isha, kind: .iqamah, oldTime: "20:15", newTime: "19:30"),
            TimetableChange(date: "2026-11-13", prayer: .fajr, kind: .adhan, oldTime: "05:04", newTime: "05:06"),
        ],
        timeTheme: .fajr,
        uses24Hour: false,
        locale: Locale(identifier: "en"),
        onDismiss: {}
    )
    .padding()
}
