import SwiftUI

struct SearchablePickerOption: Identifiable, Equatable, Hashable {
    let id: String
    let label: String
}

/// Compact glass-select dropdown panel: search + scrollable options under a picker row.
struct SearchableDropdownPanel: View {
    let options: [SearchablePickerOption]
    let selectedId: String
    let timeTheme: HomeDesign.TimeTheme
    var searchPlaceholder: String = "Search…"
    var autoFocusSearch: Bool = false
    let onSelect: (String) -> Void

    @State private var query = ""
    @FocusState private var searchFocused: Bool

    private var filtered: [SearchablePickerOption] {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines).lowercased()
        guard !q.isEmpty else { return options }
        return options.filter {
            $0.label.lowercased().contains(q) || $0.id.lowercased().contains(q)
        }
    }

    /// Fixed height so the option list cannot collapse inside nested ScrollViews/cards.
    private var listHeight: CGFloat {
        let rowHeight: CGFloat = 46
        let count = max(filtered.count, 1)
        return min(268, CGFloat(count) * rowHeight - 2)
    }

    var body: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .appFont(size: 15, weight: .medium)
                    .foregroundStyle(timeTheme.textColor.opacity(0.55))

                TextField(searchPlaceholder, text: $query)
                    .appFont(size: 16, weight: .regular)
                    .foregroundStyle(timeTheme.textColor)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .focused($searchFocused)
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(Capsule().fill(timeTheme.textColor.opacity(0.10)))

            ScrollView {
                LazyVStack(spacing: 2) {
                    if filtered.isEmpty {
                        Text("No matches.")
                            .appFont(size: 15, weight: .regular)
                            .foregroundStyle(timeTheme.textColor.opacity(0.55))
                            .frame(maxWidth: .infinity, minHeight: 44)
                    } else {
                        ForEach(filtered) { option in
                            optionRow(option)
                        }
                    }
                }
            }
            .frame(height: listHeight)
        }
        .padding(8)
        .modifier(DropdownPanelBackground(shape: panelShape, textColor: timeTheme.textColor, chrome: dropdownChrome, usesLightForeground: timeTheme.usesLightForeground))
        .onAppear {
            guard autoFocusSearch else { return }
            DispatchQueue.main.async {
                searchFocused = true
            }
        }
    }

    private var panelShape: RoundedRectangle {
        RoundedRectangle(cornerRadius: 30, style: .continuous)
    }

    private func optionRow(_ option: SearchablePickerOption) -> some View {
        let isSelected = option.id == selectedId
        return Button {
            onSelect(option.id)
        } label: {
            HStack(spacing: 8) {
                Text(option.label)
                    .appFont(size: 16, weight: isSelected ? .semibold : .regular)
                    .foregroundStyle(timeTheme.textColor)
                    .multilineTextAlignment(.leading)
                    .frame(maxWidth: .infinity, alignment: .leading)

                if isSelected {
                    Image(systemName: "checkmark")
                        .appFont(size: 14, weight: .bold)
                        .foregroundStyle(timeTheme.textColor)
                }
            }
            .padding(.horizontal, 14)
            .frame(minHeight: 44)
            .background(Capsule().fill(timeTheme.textColor.opacity(isSelected ? 0.16 : 0)))
            .contentShape(Capsule())
        }
        .buttonStyle(.hapticPlain)
        .accessibilityAddTraits(isSelected ? .isSelected : [])
    }

    private var dropdownChrome: some View {
        let shape = panelShape
        return ZStack {
            shape.fill(.ultraThinMaterial)
            if timeTheme.usesLightForeground {
                shape.fill(
                    LinearGradient(
                        colors: [Color.white.opacity(0.10), Color.white.opacity(0.03)],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    )
                )
            } else {
                shape.fill(
                    LinearGradient(
                        colors: [Color.white.opacity(0.92), Color.white.opacity(0.78)],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                )
            }
        }
    }
}

/// Liquid Glass on iOS 26 and later, the material card on earlier systems.
private struct DropdownPanelBackground<Chrome: View>: ViewModifier {
    let shape: RoundedRectangle
    let textColor: Color
    let chrome: Chrome
    let usesLightForeground: Bool

    func body(content: Content) -> some View {
        if #available(iOS 26.0, *) {
            content.glassEffect(.regular, in: shape)
        } else {
            content
                .background { chrome }
                .clipShape(shape)
                .overlay {
                    shape.strokeBorder(textColor.opacity(usesLightForeground ? 0.18 : 0.12), lineWidth: 1)
                }
                .shadow(color: .black.opacity(usesLightForeground ? 0.28 : 0.12), radius: 16, y: 8)
        }
    }
}

/// Label + value row with an inline searchable dropdown panel.
struct SearchablePickerField: View {
    /// Callers open and close with this too, so the panel and the rows around it move together.
    static let expandAnimation = Animation.smooth(duration: 0.3)

    let title: String
    let value: String
    let options: [SearchablePickerOption]
    let selectedId: String
    let timeTheme: HomeDesign.TimeTheme
    var searchPlaceholder: String = "Search…"
    var titleFontSize: CGFloat = 17
    var valueFontSize: CGFloat = 17
    var minRowHeight: CGFloat = 44
    var horizontalPadding: CGFloat = 0
    var multilineValue: Bool = false
    let isOpen: Bool
    let onToggle: () -> Void
    let onSelect: (String) -> Void

    var body: some View {
        VStack(spacing: 0) {
            Button(action: onToggle) {
                HStack(alignment: .center, spacing: 12) {
                    Text(title)
                        .appFont(size: titleFontSize, weight: .regular)
                        .foregroundStyle(timeTheme.textColor)
                        .lineLimit(1)
                        .layoutPriority(1)
                        .fixedSize(horizontal: true, vertical: false)

                    Spacer(minLength: 12)

                    HStack(alignment: .center, spacing: 6) {
                        Text(value)
                            .appFont(size: valueFontSize, weight: .regular)
                            .foregroundStyle(timeTheme.textColor)
                            .lineLimit(multilineValue ? nil : 1)
                            .truncationMode(.tail)
                            .fixedSize(horizontal: false, vertical: multilineValue)
                            .multilineTextAlignment(.trailing)
                            .frame(maxWidth: .infinity, alignment: .trailing)

                        Image(systemName: "chevron.down")
                            .appFont(size: 13, weight: .semibold)
                            .foregroundStyle(timeTheme.textColor.opacity(0.7))
                            .rotationEffect(.degrees(isOpen ? 180 : 0))
                    }
                    .frame(maxWidth: .infinity, alignment: .trailing)
                }
                .frame(maxWidth: .infinity, minHeight: minRowHeight, alignment: .center)
                .padding(.horizontal, horizontalPadding)
                .contentShape(Rectangle())
            }
            .buttonStyle(.hapticPlain)

            // Masked at the row's edge, so the panel unrolls from under the row and never covers it.
            VStack(spacing: 0) {
                if isOpen {
                    SearchableDropdownPanel(
                        options: options,
                        selectedId: selectedId,
                        timeTheme: timeTheme,
                        searchPlaceholder: searchPlaceholder,
                        onSelect: onSelect
                    )
                    .padding(.horizontal, max(horizontalPadding, 8))
                    .padding(.top, 8)
                    .transition(.move(edge: .top).combined(with: .opacity))
                }
            }
            .frame(maxWidth: .infinity)
            .mask { fadedTopEdgeMask }
        }
        .animation(Self.expandAnimation, value: isOpen)
    }

    /// Hides what rises above the panel's area. The short fade keeps the glass shadow from ending in a hard line,
    /// and the negative padding leaves that shadow whole on the other sides.
    private var fadedTopEdgeMask: some View {
        VStack(spacing: 0) {
            LinearGradient(colors: [.clear, .black], startPoint: .top, endPoint: .bottom)
                .frame(height: 8)
            Color.black
        }
        .padding([.horizontal, .bottom], -48)
    }
}
