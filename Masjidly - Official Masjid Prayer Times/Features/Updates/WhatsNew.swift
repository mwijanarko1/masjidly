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
                    title: "خريطة المساجد",
                    description: "شاهد المساجد على الخريطة، واعرف أقربها إليك، واعرض أوقاته أو احصل على الاتجاهات.",
                    icon: "map"
                ),
            ]
        case "ur":
            return [
                WhatsNewItem(
                    title: "مساجد کا نقشہ",
                    description: "مساجد کو نقشے پر دیکھیں، اپنے قریب ترین مسجد تلاش کریں، اس کے اوقات دیکھیں یا راستہ معلوم کریں۔",
                    icon: "map"
                ),
            ]
        case "id":
            return [
                WhatsNewItem(
                    title: "Peta masjid",
                    description: "Lihat masjid di peta, temukan yang terdekat, lalu lihat waktunya atau dapatkan petunjuk arah.",
                    icon: "map"
                ),
            ]
        default:
            return [
                WhatsNewItem(
                    title: "Masjid Map",
                    description: "See masjids on a map, find the one closest to you, then view its times or get directions.",
                    icon: "map"
                ),
            ]
        }
    }
}
