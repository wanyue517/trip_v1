import SwiftUI

/// Full-screen atmospheric travel background (occupies 100% of screen height, edge-to-edge).
/// Replaces partial top-only gradient bands with a luminous, full-bleed sky-to-mist-to-ivory canvas.
public struct AppAmbientBackground: View {
    public init() {}

    public var body: some View {
        ZStack {
            LinearGradient(
                stops: [
                    .init(color: Color(hex: 0xD9EEFF), location: 0.00),
                    .init(color: Color(hex: 0xECE7FF), location: 0.34),
                    .init(color: Color(hex: 0xE2F7EE), location: 0.68),
                    .init(color: Color(hex: 0xF4F7F5), location: 1.00)
                ],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )

            // Soft full-bleed ambient light orbs for depth across the entire viewport
            GeometryReader { geo in
                Circle()
                    .fill(Color(hex: 0x9BCBFF).opacity(0.28))
                    .frame(width: geo.size.width * 0.9, height: geo.size.width * 0.9)
                    .blur(radius: 70)
                    .offset(x: -geo.size.width * 0.25, y: -geo.size.height * 0.08)

                Circle()
                    .fill(Color(hex: 0xC4B5FD).opacity(0.24))
                    .frame(width: geo.size.width * 0.85, height: geo.size.width * 0.85)
                    .blur(radius: 75)
                    .offset(x: geo.size.width * 0.35, y: geo.size.height * 0.28)

                Circle()
                    .fill(Color(hex: 0x86EFAC).opacity(0.22))
                    .frame(width: geo.size.width * 0.9, height: geo.size.width * 0.9)
                    .blur(radius: 80)
                    .offset(x: -geo.size.width * 0.15, y: geo.size.height * 0.65)
            }
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
