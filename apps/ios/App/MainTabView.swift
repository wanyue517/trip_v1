import SwiftUI
import UIKit

public enum AppRoute: Hashable {
    case aiChat(initialPrompt: String?)
    case allPlans([PlanCandidate])
    case routeDetail(PlanCandidate)
    case tripDetail(TripDetail)
}

public struct MainTabView: View {
    @Environment(AppState.self) private var appState
    @State private var path = NavigationPath()

    public var body: some View {
        @Bindable var state = appState

        NavigationStack(path: $path) {
            TabView(selection: $state.selectedTab) {
                HomeView(
                    onOpenChat: { prompt in
                        path.append(AppRoute.aiChat(initialPrompt: prompt))
                    },
                    onOpenTrip: { trip in
                        path.append(AppRoute.tripDetail(trip))
                    }
                )
                .tabItem {
                    Label(AppTab.home.title, systemImage: AppTab.home.icon)
                }
                .tag(AppTab.home)

                TripListView(
                    onOpenTrip: { trip in
                        path.append(AppRoute.tripDetail(trip))
                    },
                    onStartNewAIPlan: {
                        path.append(AppRoute.aiChat(initialPrompt: nil))
                    }
                )
                .tabItem {
                    Label(AppTab.trips.title, systemImage: AppTab.trips.icon)
                }
                .tag(AppTab.trips)

                FootprintsView()
                    .tabItem {
                        Label(AppTab.footprints.title, systemImage: AppTab.footprints.icon)
                    }
                    .tag(AppTab.footprints)

                ProfileView()
                    .tabItem {
                        Label(AppTab.profile.title, systemImage: AppTab.profile.icon)
                    }
                    .tag(AppTab.profile)
            }
            .tint(Color(hex: 0x268578))
            .toolbar(.hidden, for: .navigationBar)
            .navigationDestination(for: AppRoute.self) { route in
                switch route {
                case .aiChat(let initialPrompt):
                    AIChatView(
                        appState: appState,
                        initialPrompt: initialPrompt,
                        onOpenPlanDetail: { plan in
                            path.append(AppRoute.routeDetail(plan))
                        },
                        onOpenAllPlans: { plans in
                            path.append(AppRoute.allPlans(plans))
                        },
                        onPlanConfirmed: { trip in
                            path.append(AppRoute.tripDetail(trip))
                        }
                    )
                case .allPlans(let plans):
                    AllPlansView(
                        plans: plans,
                        onSelectDetail: { plan in
                            path.append(AppRoute.routeDetail(plan))
                        },
                        onConfirmed: { trip in
                            path.append(AppRoute.tripDetail(trip))
                        }
                    )
                case .routeDetail(let plan):
                    RouteDetailView(plan: plan) { trip in
                        path.append(AppRoute.tripDetail(trip))
                    }
                case .tripDetail(let trip):
                    TripDetailView(trip: trip)
                }
            }
        }
    }
}
