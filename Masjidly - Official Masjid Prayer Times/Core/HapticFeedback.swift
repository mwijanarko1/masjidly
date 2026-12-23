import SwiftUI
import UIKit

enum HapticFeedback {
    private static let generator = UIImpactFeedbackGenerator(style: .light)

    /// Wakes the Taptic Engine ahead of `buttonTap()`, so the tap has no start-up delay.
    static func prepare() {
        generator.prepare()
    }

    static func buttonTap() {
        generator.impactOccurred()
    }
}

/// Unstyled button with a light tap when the action fires, on release. Dragging off cancels both.
struct HapticPlainButtonStyle: PrimitiveButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        Button(role: configuration.role) {
            HapticFeedback.buttonTap()
            // Next main-actor turn, so opening a heavy screen such as Settings cannot hold up the tap.
            Task { @MainActor in configuration.trigger() }
        } label: {
            configuration.label
        }
        .buttonStyle(UnstyledButtonStyle())
    }
}

private struct UnstyledButtonStyle: ButtonStyle {
    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .onChange(of: configuration.isPressed) { _, isPressed in
                if isPressed { HapticFeedback.prepare() }
            }
    }
}

extension PrimitiveButtonStyle where Self == HapticPlainButtonStyle {
    static var hapticPlain: HapticPlainButtonStyle { HapticPlainButtonStyle() }
}
