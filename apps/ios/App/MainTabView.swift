import SwiftUI
import UIKit

public enum AppRoute: Hashable {
    case aiChat(initialPrompt: String?)
    case allPlans([PlanCandidate])
    case routeDetail(PlanCandidate)
    case tripDetail(TripDetail)
    case manualTripCreate
}

public struct MainTabView: View {
    @Environment(AppState.self) private var appState
    @State private var homePath = NavigationPath()
    @State private var chatPath = NavigationPath()
    @State private var tripsPath = NavigationPath()
    @State private var profilePath = NavigationPath()

    public var body: some View {
        @Bindable var state = appState

        // Linked against iOS 27.1 SDK: native TabView automatically renders Apple's
        // authentic Liquid Glass floating capsule tab bar on iOS 26 / iOS 27 devices.
        TabView(selection: $state.selectedTab) {
            NavigationStack(path: $homePath) {
                HomeView(
                    onOpenChat: { prompt in
                        if let prompt, !prompt.isEmpty {
                            appState.pendingChatPrompt = prompt
                        }
                        appState.selectedTab = .chat
                    },
                    onOpenTrip: { trip in
                        homePath.append(AppRoute.tripDetail(trip))
                    }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    routeDestination(route, path: $homePath)
                }
            }
            .tabItem {
                Label(AppTab.home.title, systemImage: AppTab.home.icon)
            }
            .tag(AppTab.home)

            NavigationStack(path: $chatPath) {
                AIChatView(
                    appState: appState,
                    initialPrompt: nil,
                    isRootTab: true,
                    onOpenPlanDetail: { plan in
                        chatPath.append(AppRoute.routeDetail(plan))
                    },
                    onOpenAllPlans: { plans in
                        chatPath.append(AppRoute.allPlans(plans))
                    },
                    onPlanConfirmed: { trip in
                        chatPath.append(AppRoute.tripDetail(trip))
                    }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    routeDestination(route, path: $chatPath)
                }
            }
            .tabItem {
                Label(AppTab.chat.title, systemImage: AppTab.chat.icon)
            }
            .tag(AppTab.chat)

            NavigationStack(path: $tripsPath) {
                TripListView(
                    onOpenTrip: { trip in
                        tripsPath.append(AppRoute.tripDetail(trip))
                    },
                    onStartNewAIPlan: {
                        tripsPath.append(AppRoute.manualTripCreate)
                    }
                )
                .toolbar(.hidden, for: .navigationBar)
                .navigationDestination(for: AppRoute.self) { route in
                    routeDestination(route, path: $tripsPath)
                }
            }
            .tabItem {
                Label(AppTab.trips.title, systemImage: AppTab.trips.icon)
            }
            .tag(AppTab.trips)

            NavigationStack(path: $profilePath) {
                ProfileView()
                    .toolbar(.hidden, for: .navigationBar)
                    .navigationDestination(for: AppRoute.self) { route in
                        routeDestination(route, path: $profilePath)
                    }
            }
            .tabItem {
                Label(AppTab.profile.title, systemImage: AppTab.profile.icon)
            }
            .tag(AppTab.profile)
        }
        .tint(AppColor.primary)
    }

    @ViewBuilder
    private func routeDestination(_ route: AppRoute, path: Binding<NavigationPath>) -> some View {
        Group {
            switch route {
            case .aiChat(let initialPrompt):
                AIChatView(
                    appState: appState,
                    initialPrompt: initialPrompt,
                    onOpenPlanDetail: { plan in
                        path.wrappedValue.append(AppRoute.routeDetail(plan))
                    },
                    onOpenAllPlans: { plans in
                        path.wrappedValue.append(AppRoute.allPlans(plans))
                    },
                    onPlanConfirmed: { trip in
                        path.wrappedValue.append(AppRoute.tripDetail(trip))
                    }
                )
            case .allPlans(let plans):
                AllPlansView(
                    plans: plans,
                    onSelectDetail: { plan in
                        path.wrappedValue.append(AppRoute.routeDetail(plan))
                    },
                    onConfirmed: { trip in
                        path.wrappedValue.append(AppRoute.tripDetail(trip))
                    }
                )
            case .routeDetail(let plan):
                TripDetailView(previewPlan: plan)
            case .tripDetail(let trip):
                TripDetailView(trip: trip)
            case .manualTripCreate:
                ManualTripCreateView(
                    onOpenPlanDetail: { plan in
                        path.wrappedValue.append(AppRoute.routeDetail(plan))
                    },
                    onTripCreated: { trip in
                        path.wrappedValue.append(AppRoute.tripDetail(trip))
                    }
                )
            }
        }
        .toolbar(.hidden, for: .tabBar)
    }
}
