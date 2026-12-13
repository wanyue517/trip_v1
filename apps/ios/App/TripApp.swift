import SwiftUI

@main
public struct TripApp: App {
    @State private var appState = AppState()

    public init() {}

    public var body: some Scene {
        WindowGroup {
            Group {
                if appState.isLoggedIn {
                    MainTabView()
                } else {
                    AuthView()
                }
            }
            .animation(.easeInOut(duration: 0.2), value: appState.isLoggedIn)
            .environment(appState)
            .preferredColorScheme(.light)
            .task {
                await appState.bootstrapSession()
            }
        }
    }
}
