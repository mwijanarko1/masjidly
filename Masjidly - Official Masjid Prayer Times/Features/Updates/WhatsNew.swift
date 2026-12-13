import Foundation

struct WhatsNewItem: Identifiable {
    let id = UUID()
    let title: String
    let description: String
    let icon: String // SF Symbol name
}

struct WhatsNew {
    static let currentVersion = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0.0"
    static let currentBuild = Bundle.main.infoDictionary?["CFBundleVersion"] as? String ?? "1"

    static var fullVersionString: String {
        "\(currentVersion) (\(currentBuild))"
    }

    static var latestUpdates: [WhatsNewItem] { localizedUpdates(locale: Locale(identifier: "en")) }

    static func localizedUpdates(locale: Locale) -> [WhatsNewItem] {
        let code = locale.language.languageCode?.identifier ?? String(locale.identifier.prefix(2))
        switch code {
        case "ar":
            return [
                WhatsNewItem(
                    title: "مشاركة أوقات الصلاة",
                    description: "شارك صورة لأوقات الأذان والإقامة في اليوم المعروض مع أصدقائك وعائلتك.",
                    icon: "square.and.arrow.up"
                ),
                WhatsNewItem(
                    title: "إصلاح الأخطاء",
                    description: "إصلاحات وتحسينات طفيفة.",
                    icon: "ladybug"
                ),
            ]
        case "ur":
            return [
                WhatsNewItem(
                    title: "نماز کے اوقات شیئر کریں",
                    description: "دکھائے گئے دن کے اذان اور اقامت کے اوقات کی تصویر دوستوں اور اہل خانہ کے ساتھ شیئر کریں۔",
                    icon: "square.and.arrow.up"
                ),
                WhatsNewItem(
                    title: "بگ فکسز",
                    description: "معمولی بگ فکسز اور بہتری۔",
                    icon: "ladybug"
                ),
            ]
        case "id":
            return [
                WhatsNewItem(
                    title: "Bagikan waktu salat",
                    description: "Bagikan gambar waktu azan dan iqamah pada hari yang ditampilkan kepada teman dan keluarga.",
                    icon: "square.and.arrow.up"
                ),
                WhatsNewItem(
                    title: "Perbaikan bug",
                    description: "Perbaikan bug dan peningkatan kecil.",
                    icon: "ladybug"
                ),
            ]
        default:
            return [
                WhatsNewItem(
                    title: "Share Prayer Times",
                    description: "Share an image of the displayed day's adhan and iqamah times with friends and family.",
                    icon: "square.and.arrow.up"
                ),
                WhatsNewItem(
                    title: "Bug Fixes",
                    description: "Minor bug fixes and improvements.",
                    icon: "ladybug"
                ),
            ]
        }
    }
}
