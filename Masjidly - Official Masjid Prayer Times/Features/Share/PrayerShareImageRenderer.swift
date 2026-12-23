import SwiftUI
import UIKit

enum PrayerShareImageRenderer {
    /// Renders `card` on the current sky as a 1080 px wide PNG.
    @MainActor
    static func pngData(
        for card: PrayerShareCard,
        appearance: HomeDesign.ResolvedTheme,
        locale: Locale,
        fontName: String = "Gill Sans"
    ) -> Data? {
        let isRightToLeft = locale.language.characterDirection == .rightToLeft
        let view = PrayerShareCardView(card: card, appearance: appearance)
            .environment(\.locale, locale)
            .environment(\.layoutDirection, isRightToLeft ? .rightToLeft : .leftToRight)
            .environment(\.appFontName, fontName)
        let renderer = ImageRenderer(content: view)
        renderer.scale = 3
        return renderer.uiImage?.pngData()
    }
}

private struct PrayerShareCardView: View {
    let card: PrayerShareCard
    let appearance: HomeDesign.ResolvedTheme

    @Environment(\.locale) private var locale

    var body: some View {
        VStack(spacing: 12) {
            VStack(spacing: 4) {
                Text(card.mosqueName)
                    .appFont(size: 22, weight: .semibold)
                    .multilineTextAlignment(.center)
                Text(card.gregorianDate)
                    .appFont(size: 15, weight: .medium)
                Text(card.hijriDate)
                    .appFont(size: 13)
                    .opacity(0.65)
            }
            .padding(14)
            .frame(maxWidth: .infinity)
            .shareGlass(in: RoundedRectangle(cornerRadius: 28, style: .continuous))

            VStack(spacing: 10) {
                line(label("prayer"), label("adhan"), label("iqamah"), size: 12)
                    .opacity(0.65)
                ForEach(card.rows) { row in
                    line(row.name, row.adhan, row.iqamah ?? "-", size: 17)
                }
            }
            .padding(18)
            .shareGlass(in: RoundedRectangle(cornerRadius: 32, style: .continuous))

            Text(verbatim: "masjidly.com")
                .appFont(size: 12, weight: .medium)
                .opacity(0.7)
                .padding(.horizontal, 16)
                .padding(.vertical, 7)
                .shareGlass(in: Capsule(style: .continuous))
        }
        .foregroundStyle(appearance.textColor)
        .padding(20)
        .frame(width: 360)
        .background(LinearGradient(gradient: appearance.gradient, startPoint: .top, endPoint: .bottom))
    }

    private func label(_ column: String) -> String {
        LocaleBundle.string(forKey: "timetable.header.\(column)", locale: locale)
    }

    private func line(_ name: String, _ adhan: String, _ iqamah: String, size: CGFloat) -> some View {
        HStack(spacing: 6) {
            Text(name)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(adhan)
                .frame(width: 76)
            Text(iqamah)
                .frame(width: 112)
        }
        .appFont(size: size, weight: .medium)
        .monospacedDigit()
        .lineLimit(1)
        .minimumScaleFactor(0.6)
    }
}

private extension View {
    /// The Liquid Glass look, drawn by hand: `ImageRenderer` does not capture `glassEffect`.
    func shareGlass<S: InsettableShape>(in shape: S) -> some View {
        background {
            shape
                .fill(Color.white.opacity(0.12).shadow(.inner(color: .white.opacity(0.22), radius: 8, y: 2)))
                .shadow(color: .black.opacity(0.25), radius: 10, y: 6)
        }
        .overlay {
            shape.strokeBorder(
                LinearGradient(
                    colors: [.white.opacity(0.55), .white.opacity(0.08), .white.opacity(0.35)],
                    startPoint: .top,
                    endPoint: .bottom
                ),
                lineWidth: 1
            )
        }
    }
}

/// System share sheet for a rendered card.
struct PrayerShareSheet: UIViewControllerRepresentable {
    struct Item: Identifiable {
        let id = UUID()
        let url: URL
    }

    let item: Item

    /// Writes the PNG to a temporary file so receivers get a named image.
    static func item(png: Data) throws -> Item {
        // One folder per share, so a later share never replaces an image a receiver still reads.
        let files = FileManager.default
        let root = files.temporaryDirectory.appendingPathComponent("share", isDirectory: true)
        let folder = root.appendingPathComponent(UUID().uuidString, isDirectory: true)
        try files.createDirectory(at: folder, withIntermediateDirectories: true)
        let url = folder.appendingPathComponent("masjidly-prayer-times.png")
        try png.write(to: url, options: .atomic)
        return Item(url: url)
    }

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: [item.url], applicationActivities: nil)
    }

    func updateUIViewController(_ controller: UIActivityViewController, context: Context) {}
}
