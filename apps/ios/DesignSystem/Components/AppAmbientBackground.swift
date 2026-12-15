import SwiftUI

/// Full-screen airy light-blue gradient backdrop matching all screens in the unified design pack.
public struct AppAmbientBackground: View {
    public init() {}

    public var body: some View {
        ZStack(alignment: .top) {
            LinearGradient(
                stops: [
                    .init(color: Color(hex: 0xE6F1FF), location: 0.0),
                    .init(color: Color(hex: 0xF1F6FE), location: 0.30),
                    .init(color: Color(hex: 0xF5F8FD), location: 1.0)
                ],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            // Soft organic sky glow at top-right
            Circle()
                .fill(Color(hex: 0xC8E1FF).opacity(0.45))
                .frame(width: 320, height: 320)
                .blur(radius: 48)
                .offset(x: 110, y: -120)
        }
        .ignoresSafeArea()
        .allowsHitTesting(false)
        .accessibilityHidden(true)
    }
}
