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
        AppCard {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                // Header: strategy tag + title + budget
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 6) {
                        HStack(spacing: 6) {
                            AppTag(
                                plan.payload.strategyLabel,
                                tone: plan.strategy == "EN_ROUTE_DEPTH" ? .secondary : .primary
                            )
                            if plan.payload.recommendedExtraCityCount > 0 {
                                AppTag("含 \(plan.payload.recommendedExtraCityCount) 处顺路推荐", tone: .lavender)
                            }
                        }
                        Text(plan.payload.title)
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)
                    }
                    Spacer()
                    VStack(alignment: .trailing, spacing: 2) {
                        Text("¥\(Int(plan.payload.budget.totalMin))")
                            .font(AppFont.monoMd)
                            .foregroundStyle(AppColor.primary)
                        Text("\(plan.payload.totalDays)天 · \(plan.payload.paceLabel)")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textTertiary)
                    }
                }

                // Route stop strip
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                            if idx > 0 {
                                Image(systemName: "tram.fill")
                                    .font(.system(size: 12))
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            let suffix = node.stayNights > 0 ? "(\(node.source == "ai_recommended" ? "顺路" : "")\(node.stayNights)晚)" : ""
                            Text("\(node.name)\(suffix)")
                                .font(AppFont.labelMd)
                                .foregroundStyle(
                                    node.source == "ai_recommended" ? AppColor.secondary :
                                        (node.role == "ORIGIN" ? AppColor.textPrimary : AppColor.primary)
                                )
                        }
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                }
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                Text(plan.payload.reasonSummary)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(3)

                Divider()

                HStack(spacing: 8) {
                    if let rec = recommendedNode, let onRemoveNode {
                        Button(action: { onRemoveNode(rec.key) }) {
                            Text("移除\(rec.name)")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textSecondary)
                                .padding(.horizontal, 10)
                                .frame(height: 38)
                        }
                        .buttonStyle(.plain)
                    } else {
                        Button(action: onTapDetail) {
                            Text("查看详情")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 10)
                                .frame(height: 38)
                        }
                        .buttonStyle(.plain)
                    }

                    Spacer()

                    AppButton("详情", variant: .secondary) {
                        onTapDetail()
                    }

                    AppButton("选定路线", variant: .primary) {
                        onSelectPlan()
                    }
                }
            }
        }
        .contentShape(Rectangle())
        .onTapGesture {
            onTapDetail()
        }
    }
}
