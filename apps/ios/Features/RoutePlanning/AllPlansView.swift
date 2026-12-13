import SwiftUI

public struct AllPlansView: View {
    @Environment(AppState.self) private var appState
    let plans: [PlanCandidate]
    let onSelectDetail: (PlanCandidate) -> Void
    let onConfirmed: (TripDetail) -> Void

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                // Quick comparison matrix
                if plans.count >= 2 {
                    AppCard {
                        VStack(alignment: .leading, spacing: 10) {
                            Text("核心指标横向对比")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)

                            ForEach(plans) { p in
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
                                if p.id != plans.last?.id { Divider() }
                            }
                        }
                    }
                }

                ForEach(plans) { plan in
                    PlanCandidateCardView(
                        plan: plan,
                        onTapDetail: { onSelectDetail(plan) },
                        onRemoveNode: nil,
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
        .navigationTitle("全部方案与对比")
        .navigationBarTitleDisplayMode(.inline)
    }
}
