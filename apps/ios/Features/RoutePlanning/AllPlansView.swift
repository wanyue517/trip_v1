import SwiftUI

public struct AllPlansView: View {
    @Environment(AppState.self) private var appState
    @State private var displayedPlans: [PlanCandidate]
    @State private var selectedID: String?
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

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                if let current = displayedPlans.first(where: { $0.id == selectedID }) ?? displayedPlans.first {
                    PlanRouteMap(plan: current).id(current.id)
                    if displayedPlans.count > 1 {
                        comparison
                    }
                }
                ForEach(displayedPlans) { plan in
                    PlanCandidateCardView(
                        plan: plan,
                        planIndex: displayedPlans.firstIndex(where: { $0.id == plan.id }).map { $0 + 1 },
                        onTapDetail: { onSelectDetail(plan) },
                        onRemoveNode: { nodeKey in
                            Task { await removeNode(planId: plan.planId, nodeKey: nodeKey) }
                        },
                        onSelectPlan: {
                            Task {
                                let trip = await appState.confirmTrip(from: plan)
                                onConfirmed(trip)
                            }
                        }
                    )
                }
            }
            .padding(AppSpacing.pageMargin)
        }
        .background(AppColor.bgPage)
        .navigationTitle("全部方案")
        .navigationBarTitleDisplayMode(.inline)
    }

    private var comparison: some View {
        VStack(alignment: .leading, spacing: AppSpacing.sm) {
            Text("方案对比").font(AppFont.titleLg)
            ForEach(displayedPlans) { plan in
                let selected = plan.id == (selectedID ?? displayedPlans.first?.id)
                Button {
                    selectedID = plan.id
                } label: {
                    HStack(spacing: AppSpacing.sm) {
                        Image(systemName: selected ? "checkmark.circle.fill" : "circle")
                            .foregroundStyle(selected ? AppColor.primary : AppColor.controlBorder)
                        VStack(alignment: .leading, spacing: AppSpacing.xs) {
                            Text(plan.payload.strategyLabel).font(AppFont.labelLg)
                            Text("\(plan.payload.totalDays)天 · 换乘\(plan.payload.transferCount)次 · \(RouteDuration.label(plan.payload.totalTravelMinutes) ?? "时间待定")")
                                .font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
                        }
                        Spacer(minLength: 0)
                        Text("¥\(Int(plan.payload.budget.totalMin))起")
                            .font(AppFont.labelLg).foregroundStyle(AppColor.orange)
                    }
                    .padding(AppSpacing.md)
                    .background(selected ? AppColor.primaryContainer : AppColor.surfaceCard,
                                in: RoundedRectangle(cornerRadius: AppRadius.md))
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(selected ? .isSelected : [])
            }
        }
        .foregroundStyle(AppColor.textPrimary)
    }

    private func removeNode(planId: String, nodeKey: String) async {
        guard !appState.useOfflineDemoMode else { return }
        if let updated = try? await appState.apiClient.removeRecommendedNode(planId: planId, nodeKey: nodeKey),
           let idx = displayedPlans.firstIndex(where: { $0.planId == planId }) {
            displayedPlans[idx] = updated
        }
    }
}
