import SwiftUI

public struct AllPlansView: View {
    @Environment(AppState.self) private var appState
    @State private var displayedPlans: [PlanCandidate]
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
                if displayedPlans.count >= 2 {
                    AppCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("方案对比")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)

                            ForEach(displayedPlans) { p in
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(p.payload.strategyLabel)
                                            .font(AppFont.labelLg)
                                            .foregroundStyle(AppColor.textPrimary)
                                        Text("\(p.payload.nodes.count)站 · 换乘\(p.payload.transferCount)次 · 约\(p.payload.totalTravelMinutes / 60)h")
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                    Spacer()
                                    Text("¥\(Int(p.payload.budget.totalMin))起")
                                        .font(AppFont.monoMd)
                                        .foregroundStyle(AppColor.primary)
                                }
                                if p.id != displayedPlans.last?.id { Divider() }
                            }
                        }
                    }
                }

                ForEach(displayedPlans) { plan in
                    PlanCandidateCardView(
                        plan: plan,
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

    private func removeNode(planId: String, nodeKey: String) async {
        guard !appState.useOfflineDemoMode else { return }
        if let updated = try? await appState.apiClient.removeRecommendedNode(planId: planId, nodeKey: nodeKey),
           let idx = displayedPlans.firstIndex(where: { $0.planId == planId }) {
            displayedPlans[idx] = updated
        }
    }
}
