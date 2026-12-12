import Foundation

/// Text content of the shared image: one day at one masjid, formatted like the timetable.
struct PrayerShareCard: Equatable {
    struct Row: Equatable, Identifiable {
        let id: String
        let name: String
        let adhan: String
        let iqamah: String?
    }

    let mosqueName: String
    let gregorianDate: String
    let hijriDate: String
    let rows: [Row]

    static func make(
        mosqueName: String,
        mosqueSlug: String,
        date: Date,
        daily: DailyPrayerTimes,
        iqamah: DailyIqamahTimes?,
        jummahFallback: String,
        uses24Hour: Bool,
        asrPreference: AsrIqamahPreference,
        locale: Locale,
        hijriCalendar: HijriCalendar = .civil
    ) -> PrayerShareCard {
        func clock(_ raw: String) -> String {
            PrayerTimesEngine.formatPrayerTimeForDisplay(raw, uses24Hour: uses24Hour, locale: locale)
        }
        func name(_ canonical: String) -> String {
            PrayerLocalization.displayName(canonicalEnglish: canonical, locale: locale)
        }
        func iqamahClock(_ id: String, adhan: String) -> String? {
            guard let iqamah else { return nil }
            let resolved = id == "asr"
                ? PrayerTimesEngine.selectAsrIqamahTime(iqamah.asr, adhanTime: adhan, preference: asrPreference)
                : PrayerTimesEngine.getDisplayIqamah(
                    prayer: id,
                    adhanTime: adhan,
                    iqamahTimes: iqamah,
                    mosqueSlug: mosqueSlug,
                    date: date,
                    maghribAdhan: daily.maghrib
                )
            let trimmed = resolved.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.isEmpty || trimmed == "-" || trimmed.lowercased() == "no iqamah" { return nil }
            return clock(trimmed)
        }
        func row(_ id: String, _ canonical: String, _ adhan: String) -> Row {
            Row(id: id, name: name(canonical), adhan: clock(adhan), iqamah: iqamahClock(id, adhan: adhan))
        }

        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = PrayerTimesEngine.sheffieldTimeZone

        let dhuhrRows: [Row]
        if calendar.component(.weekday, from: date) == 6 {
            let ownJummah = iqamah?.jummah.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
            let slots = PrayerTimesEngine.splitJummahIqamahTimes(ownJummah.isEmpty ? jummahFallback : ownJummah)
            let label = name("Jummah")
            // A Friday without published slots still shows one Jummah row.
            dhuhrRows = (slots.isEmpty ? [""] : slots).enumerated().map { index, slot in
                let times = slot.split(whereSeparator: \.isWhitespace).prefix(2).map { clock(String($0)) }
                return Row(
                    id: "jummah_\(index)",
                    name: slots.count > 1 ? "\(label) \(index + 1)" : label,
                    adhan: clock(daily.dhuhr),
                    iqamah: times.isEmpty ? nil : times.joined(separator: " · ")
                )
            }
        } else {
            dhuhrRows = [row("dhuhr", "Dhuhr", daily.dhuhr)]
        }

        let gregorian = DateFormatter()
        gregorian.locale = locale
        gregorian.timeZone = calendar.timeZone
        gregorian.dateFormat = "EEEE, d MMMM"

        let hijri = DateFormatter()
        hijri.calendar = Calendar(identifier: hijriCalendar.identifier)
        hijri.locale = locale
        hijri.timeZone = calendar.timeZone
        hijri.dateFormat = "d MMMM yyyy"

        return PrayerShareCard(
            mosqueName: mosqueName,
            gregorianDate: gregorian.string(from: date),
            hijriDate: hijri.string(from: date),
            rows: [
                row("fajr", "Fajr", daily.fajr),
                Row(id: "sunrise", name: name("Sunrise"), adhan: clock(daily.sunrise), iqamah: nil),
            ] + dhuhrRows + [
                row("asr", "Asr", daily.asr),
                row("maghrib", "Maghrib", daily.maghrib),
                row("isha", "Isha", daily.isha),
            ]
        )
    }
}
