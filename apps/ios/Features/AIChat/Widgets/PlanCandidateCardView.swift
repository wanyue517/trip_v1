import SwiftUI

public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onSelectPlan: () -> Void

    private var recommendedNode: PlanNode? {
        plan.payload.nodes.first(where: { $0.source == "ai_recommended" })
    }

    public var body: some View {
        TicketStubCard {
            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .firstTextBaseline, spacing: 10) {
                    Text(plan.payload.title)
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(2)
                    Spacer()
                    Text("¥\(Int(plan.payload.budget.totalMin))")
                        .font(AppFont.monoMd)
                        .foregroundStyle(AppColor.primary)
                }

                HStack(spacing: 6) {
                    AppTag(
                        plan.payload.strategyLabel,
                        tone: plan.strategy == "EN_ROUTE_DEPTH" ? .secondary : .primary
                    )
                    Text("\(plan.payload.totalDays)天 · \(plan.payload.paceLabel)")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                    if plan.payload.recommendedExtraCityCount > 0 {
                        Text("· 含顺路推荐")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.secondary)
                    }
                }

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                            if idx > 0 {
                                Image(systemName: "arrow.right")
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            let suffix = node.stayNights > 0 ? " \(node.stayNights)晚" : ""
                            Text("\(node.name)\(suffix)")
                                .font(AppFont.labelSm)
                                .foregroundStyle(
                                    node.source == "ai_recommended" ? AppColor.secondary :
                                        (node.role == "ORIGIN" ? AppColor.textSecondary : AppColor.textPrimary)
                                )
                        }
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                }
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
            }
        } bottom: {
            VStack(alignment: .leading, spacing: 10) {
                Text(plan.payload.reasonSummary)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(2)

                HStack(spacing: 10) {
                    if let rec = recommendedNode, let onRemoveNode {
                        Button(action: { onRemoveNode(rec.key) }) {
                            Text("移除\(rec.name)")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        .buttonStyle(.plain)
                    }

                    Spacer()

                    Button(action: onTapDetail) {
                        Text("详情")
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textPrimary)
                            .padding(.horizontal, 14)
                            .frame(height: 36)
                            .background(AppColor.bgSoft)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                    }
                    .buttonStyle(.plain)

                    Button(action: onSelectPlan) {
                        Text("选定方案")
                            .font(AppFont.labelMd)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 36)
                            .background(AppColor.primary)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            onTapDetail()
        }
    }
}
