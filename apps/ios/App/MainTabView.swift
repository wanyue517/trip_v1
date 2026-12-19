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
    @Namespace private var capsuleNS
    @State private var homePath = NavigationPath()
    @State private var chatPath = NavigationPath()
    @State private var tripsPath = NavigationPath()
    @State private var profilePath = NavigationPath()

    private var isAtRootOfActiveTab: Bool {
        switch appState.selectedTab {
        case .home: return homePath.isEmpty
        case .chat: return chatPath.isEmpty
        case .trips: return tripsPath.isEmpty
        case .profile: return profilePath.isEmpty
        }
    }

    public var body: some View {
        @Bindable var state = appState

        // Note: Cross-compiling with xcross iOS 18.5 SDK runs TabView in iOS 18 edge-to-edge compatibility mode
        // even on iOS 26 devices. Hiding the legacy bar and rendering a floating frosted-glass capsule via
        // safeAreaInset delivers Apple's Liquid Glass capsule aesthetic cleanly on iOS 17/18/26 alike.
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
                .toolbar(.hidden, for: .tabBar)
                .navigationDestination(for: AppRoute.self) { route in
                    routeDestination(route, path: $homePath)
                }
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
                .toolbar(.hidden, for: .tabBar)
                .navigationDestination(for: AppRoute.self) { route in
                    routeDestination(route, path: $chatPath)
                }
            }
            .tag(AppTab.chat)

            NavigationStack(path: $tripsPath) {
                TripListView(
                    onOpenTrip: { trip in
                        tripsPath.append(AppRoute.tripDetail(trip))
                    },
                    onStartNewAIPlan: {
                        appState.selectedTab = .chat
                    }
                )
                .toolbar(.hidden, for: .navigationBar)
                .toolbar(.hidden, for: .tabBar)
                .navigationDestination(for: AppRoute.self) { route in
                    routeDestination(route, path: $tripsPath)
                }
            }
            .tag(AppTab.trips)

            NavigationStack(path: $profilePath) {
                ProfileView()
                    .toolbar(.hidden, for: .navigationBar)
                    .toolbar(.hidden, for: .tabBar)
                    .navigationDestination(for: AppRoute.self) { route in
                        routeDestination(route, path: $profilePath)
                    }
            }
            .tag(AppTab.profile)
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            if isAtRootOfActiveTab {
                floatingGlassCapsuleTabBar
                    .padding(.horizontal, 22)
                    .padding(.bottom, 6)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .animation(.spring(response: 0.3, dampingFraction: 0.85), value: isAtRootOfActiveTab)
        .tint(AppColor.primary)
    }

    private var floatingGlassCapsuleTabBar: some View {
        HStack(spacing: 4) {
            ForEach(AppTab.allCases, id: \.self) { tab in
                let active = appState.selectedTab == tab
                Button {
                    withAnimation(.spring(response: 0.28, dampingFraction: 0.8)) {
                        appState.selectedTab = tab
                    }
                } label: {
                    VStack(spacing: 2.5) {
                        Image(systemName: tab.icon)
                            .font(.system(size: 18, weight: active ? .semibold : .regular))
                            .symbolRenderingMode(.hierarchical)
                        Text(tab.title)
                            .font(.system(size: 10, weight: active ? .bold : .medium))
                    }
                    .foregroundStyle(active ? AppColor.primary : AppColor.textSecondary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 50)
                    .background {
                        if active {
                            Capsule()
                                .fill(AppColor.primary.opacity(0.13))
                                .matchedGeometryEffect(id: "activeTabGlassPill", in: capsuleNS)
                        }
                    }
                    .contentShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 6)
        .padding(.vertical, 5)
        .background(.ultraThinMaterial)
        .background(Color.white.opacity(0.42))
        .clipShape(Capsule())
        .overlay(
            Capsule()
                .stroke(
                    LinearGradient(
                        colors: [.white.opacity(0.85), .white.opacity(0.25)],
                        startPoint: .top,
                        endPoint: .bottom
                    ),
                    lineWidth: 1
                )
        )
        .shadow(color: Color.black.opacity(0.12), radius: 18, x: 0, y: 8)
    }

    @ViewBuilder
    private func routeDestination(_ route: AppRoute, path: Binding<NavigationPath>) -> some View {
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
            RouteDetailView(plan: plan) { trip in
                path.wrappedValue.append(AppRoute.tripDetail(trip))
            }
        case .tripDetail(let trip):
            TripDetailView(trip: trip)
        }
    }
}
