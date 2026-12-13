import SwiftUI

@main
public struct TripApp: App {
    @State private var appState = AppState()

    public init() {}

    public var body: some Scene {
        WindowGroup {
            MainTabView()
                .environment(appState)
                .preferredColorScheme(.light)
                .task {
                    await appState.bootstrapSession()
                }
        }
    }
}
