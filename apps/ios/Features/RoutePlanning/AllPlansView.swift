import SwiftUI

/// Refactored All Plans & Map Comparison screen matching `04_旅行方案列表.png` and `06_全部方案_地图对比.png`.
public struct AllPlansView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var displayedPlans: [PlanCandidate]
    @State private var selectedID: String?
    @State private var selectedFilter: String = "ALL"
    @State private var isCompareMode: Bool = true
    @State private var pendingConflictPlan: PlanCandidate?
    @State private var activeConflictMessage: String?

    let onSelectDetail: (PlanCandidate) -> Void
    let onConfirmed: (TripDetail) -> Void

    public init(
        plans: [PlanCandidate],
        onSelectDetail: @escaping (PlanCandidate) -> Void,
        onConfirmed: @escaping (TripDetail) -> Void
    ) {
        self._displayedPlans = State(initialValue: plans)
        self.onSelectDetail = onSelectDetail
        self.onConfirmed = onConfirmed
    }

    private let filterOptions: [(code: String, label: String)] = [
        ("ALL", "全部"),
        ("ULTRA_BUDGET", "省预算"),
        ("HSR", "高铁"),
        ("MULTI_CITY", "顺路串联"),
        ("MIXED_MODAL", "混合交通"),
        ("FLIGHT", "飞机")
    ]

    private func matches(_ plan: PlanCandidate, filter: String) -> Bool {
        if filter == "ALL" || plan.payload.filterTags?.contains(filter) == true { return true }
        let modes = Set(plan.payload.legs.map { $0.mode.uppercased() })
        switch filter {
        case "MIXED_MODAL": return modes.count > 1
        case "HSR": return modes.contains("HSR") || modes.contains("RAIL")
        case "FLIGHT": return modes.contains("FLIGHT")
        case "MULTI_CITY": return plan.payload.recommendedExtraCityCount > 0 || plan.payload.nodes.count >= 4
        default: return false
        }
    }

    private var availableFilters: [(code: String, label: String)] {
        filterOptions.filter { item in
            item.code == "ALL" || item.code == selectedFilter || displayedPlans.contains { matches($0, filter: item.code) }
        }
    }

    private var filteredPlans: [PlanCandidate] {
        displayedPlans.filter { matches($0, filter: selectedFilter) }
    }

    private var activePlan: PlanCandidate? {
        filteredPlans.first(where: { $0.id == selectedID }) ?? filteredPlans.first
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(
                    title: isCompareMode ? "全部方案" : "旅行方案",
                    onBack: { dismiss() }
                ) {
                    Button {
                        withAnimation(.spring(response: 0.28, dampingFraction: 0.85)) {
                            isCompareMode.toggle()
                        }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: isCompareMode ? "list.bullet.rectangle" : "map")
                                .font(AppFont.captionBold)
                            Text(isCompareMode ? "卡片" : "对比")
                                .font(AppFont.labelMd)
                        }
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 14)
                        .frame(height: 36)
                        .background(AppColor.surfaceCard)
                        .clipShape(Capsule())
                        .shadow(color: AppColor.shadowControl, radius: 8, x: 0, y: 3)
                    }
                    .buttonStyle(.plain)
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        filterRow

                        if isCompareMode {
                            compareContent
                        } else {
                            cardListContent
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.sm)
                    .padding(.bottom, isCompareMode ? 112 : AppSpacing.section)
                }
            }

            if isCompareMode, let current = activePlan {
                stickyCompareBar(for: current)
            }
        }
        .toolbar(.hidden, for: .navigationBar)
    }

    private var filterRow: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(availableFilters, id: \.code) { item in
                    let label = item.code == "ALL" ? "全部 \(displayedPlans.count)" : item.label
                    AppFilterPill(
                        label,
                        isSelected: selectedFilter == item.code,
                        activeTone: isCompareMode ? AppColor.primary : AppColor.secondary
                    ) {
                        selectedFilter = item.code
                    }
                }
            }
            .padding(.vertical, 2)
        }
    }

    @ViewBuilder
    private var compareContent: some View {
        if let current = activePlan {
            PlanRouteMap(plan: current)
                .id(current.id)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 4)

            VStack(spacing: AppSpacing.md) {
                ForEach(filteredPlans) { plan in
                    let isSelected = plan.id == current.id
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            selectedID = plan.id
                        }
                    } label: {
                        AppSelectableCard(isSelected: isSelected, padding: 15, cornerRadius: AppRadius.lg) {
                            HStack(spacing: 12) {
                                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                                    .font(AppFont.headlineMd)
                                    .foregroundStyle(isSelected ? AppColor.primary : AppColor.controlBorder)

                                VStack(alignment: .leading, spacing: 4) {
                                    Text(plan.payload.strategyLabel.isEmpty ? (plan.payload.themeName ?? plan.payload.routeSummary) : plan.payload.strategyLabel)
                                        .font(AppFont.cardTitle)
                                        .foregroundStyle(AppColor.textPrimary)
                                        .lineLimit(1)
                                    Text("\(plan.payload.totalDays)天 · \(RouteDuration.label(plan.payload.totalTravelMinutes) ?? "时间待定")")
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .lineLimit(1)
                                }

                                Spacer(minLength: 4)

                                Text("¥\(Int(plan.payload.budget.totalMin).formatted()) 起")
                                    .font(AppFont.priceMd)
                                    .foregroundStyle(AppColor.orange)
                                    .lineLimit(1)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private var cardListContent: some View {
        GroupedPlanCandidateList(
            allPlans: filteredPlans,
            visiblePlans: filteredPlans,
            onTapDetail: { onSelectDetail($0) },
            onRemoveNode: { planId, nodeKey in
                Task { await removeNode(planId: planId, nodeKey: nodeKey) }
            },
            onSelectPlan: { plan in
                if let existing = appState.confirmedTrip(for: plan) {
                    onConfirmed(existing)
                    return
                }
                Task {
                    let conflict = await appState.checkTripConflict(
                        startDate: plan.payload.startDate,
                        endDate: plan.payload.endDate
                    )
                    if let conflict, conflict.hasConflict {
                        pendingConflictPlan = plan
                        activeConflictMessage = conflict.message ?? "当前已有进行中的行程"
                    } else {
                        let trip = await appState.confirmTrip(from: plan)
                        onConfirmed(trip)
                    }
                }
            }
        )
        .alert("行程冲突", isPresented: Binding(
            get: { pendingConflictPlan != nil },
            set: { if !$0 { pendingConflictPlan = nil; activeConflictMessage = nil } }
        )) {
            Button("切换为新行程") {
                if let plan = pendingConflictPlan {
                    pendingConflictPlan = nil
                    activeConflictMessage = nil
                    Task {
                        let trip = await appState.confirmTrip(from: plan, replaceActiveTrip: true)
                        onConfirmed(trip)
                    }
                }
            }
            Button("仅保存为待出发") {
                if let plan = pendingConflictPlan {
                    pendingConflictPlan = nil
                    activeConflictMessage = nil
                    Task {
                        let trip = await appState.confirmTrip(from: plan, replaceActiveTrip: false)
                        onConfirmed(trip)
                    }
                }
            }
            Button("取消", role: .cancel) {
                pendingConflictPlan = nil
                activeConflictMessage = nil
            }
        } message: {
            Text(activeConflictMessage ?? "当前已有进行中的行程")
        }
    }

    private func stickyCompareBar(for plan: PlanCandidate) -> some View {
        HStack(spacing: 14) {
            VStack(alignment: .leading, spacing: 2) {
                Text("参考总预算")
                    .font(AppFont.caption)
                    .foregroundStyle(AppColor.textSecondary)
                Text("¥\(Int(plan.payload.budget.totalMin).formatted())–\(Int(plan.payload.budget.totalMax).formatted())")
                    .font(AppFont.monoMd)
                    .foregroundStyle(AppColor.primary)
                    .lineLimit(1)
            }

            Spacer(minLength: 4)

            AppButton("查看所选方案详情", icon: "arrow.right", variant: .primary) {
                onSelectDetail(plan)
            }
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, 12)
        .padding(.bottom, 16)
        .background(
            AppColor.surfaceCard
                .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: -4)
                .ignoresSafeArea(edges: .bottom)
        )
    }

    private func removeNode(planId: String, nodeKey: String) async {
        guard !appState.useOfflineDemoMode else { return }
        if let updated = try? await appState.apiClient.removeRecommendedNode(planId: planId, nodeKey: nodeKey),
           let idx = displayedPlans.firstIndex(where: { $0.planId == planId }) {
            displayedPlans[idx] = updated
        }
    }
}
