import SwiftUI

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
                        FootprintPlaceholderView()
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
        HStack {
            ForEach(AppTab.allCases, id: \.self) { tab in
                let active = appState.selectedTab == tab
                Button(action: { appState.selectedTab = tab }) {
                    VStack(spacing: 4) {
                        Image(systemName: tab.icon)
                            .font(.system(size: 21, weight: active ? .semibold : .regular))
                        Text(tab.title)
                            .font(AppFont.labelSm)
                    }
                    .foregroundStyle(active ? AppColor.primary : AppColor.textSecondary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 52)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 12)
        .padding(.top, 8)
        .padding(.bottom, 10)
        .background(Color.white)
        .overlay(alignment: .top) {
            Divider().background(AppColor.borderSubtle)
        }
        .shadow(color: AppColor.textPrimary.opacity(0.04), radius: 12, x: 0, y: -4)
    }
}
