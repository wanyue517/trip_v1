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
        HStack(spacing: 4) {
            ForEach(AppTab.allCases, id: \.self) { tab in
                let active = appState.selectedTab == tab
                Button {
                    if appState.selectedTab != tab {
                        UIImpactFeedbackGenerator(style: .light).impactOccurred()
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.82)) {
                            appState.selectedTab = tab
                        }
                    }
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: tab.icon)
                            .font(.system(size: 19, weight: active ? .semibold : .regular))
                        Text(tab.title)
                            .font(.system(size: 11, weight: active ? .semibold : .medium))
                    }
                    .foregroundStyle(active ? AppColor.primary : AppColor.textSecondary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 50)
                    .background(
                        active ? AppColor.primaryContainer.opacity(0.85) : Color.clear
                    )
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(6)
        .background(.ultraThinMaterial)
        .clipShape(Capsule())
        .overlay(
            Capsule()
                .stroke(Color.white.opacity(0.7), lineWidth: 0.75)
        )
        .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 16, x: 0, y: 6)
        .padding(.horizontal, 18)
        .padding(.bottom, 8)
    }
}
