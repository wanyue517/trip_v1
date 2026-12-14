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
            ZStack(alignment: .bottom) {
                Group {
                    switch state.selectedTab {
                    case .home:
                        HomeView(
                            onOpenChat: { prompt in
                                path.append(AppRoute.aiChat(initialPrompt: prompt))
                            },
                            onOpenTrip: { trip in
                                path.append(AppRoute.tripDetail(trip))
                            }
                        )
                    case .trips:
                        TripListView(
                            onOpenTrip: { trip in
                                path.append(AppRoute.tripDetail(trip))
                            },
                            onStartNewAIPlan: {
                                path.append(AppRoute.aiChat(initialPrompt: nil))
                            }
                        )
                    case .footprints:
                        FootprintsView()
                    case .profile:
                        ProfileView()
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                customTabBar
            }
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

    private var customTabBar: some View {
        VStack(spacing: 0) {
            Rectangle()
                .fill(AppColor.borderSubtle)
                .frame(height: 0.75)

            HStack(spacing: 0) {
                ForEach(AppTab.allCases, id: \.self) { tab in
                    let active = appState.selectedTab == tab
                    Button {
                        if appState.selectedTab != tab {
                            UIImpactFeedbackGenerator(style: .light).impactOccurred()
                            withAnimation(.easeInOut(duration: 0.18)) {
                                appState.selectedTab = tab
                            }
                        }
                    } label: {
                        VStack(spacing: 4) {
                            Image(systemName: tab.icon)
                                .font(.system(size: 21, weight: active ? .semibold : .regular))
                            Text(tab.title)
                                .font(.system(size: 12, weight: active ? .semibold : .medium))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                        .foregroundStyle(active ? AppColor.primary : AppColor.textSecondary)
                        .frame(maxWidth: .infinity)
                        .frame(height: 56)
                    }
                    .buttonStyle(.plain)
                }
            }
            .background(Color.white)
        }
        .background(Color.white.ignoresSafeArea(edges: .bottom))
    }
}
