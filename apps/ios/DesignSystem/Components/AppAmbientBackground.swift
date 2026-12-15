import SwiftUI

public struct AppAmbientBackground: View {
    public init() {}

    public var body: some View {
        AppColor.bgPage
            .overlay(alignment: .top) {
                AppColor.aiHeroBackground
                    .opacity(0.64)
                    .frame(height: 240)
                    .mask(LinearGradient(colors: [.black, .clear], startPoint: .top, endPoint: .bottom))
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)
            .accessibilityHidden(true)
    }
}
