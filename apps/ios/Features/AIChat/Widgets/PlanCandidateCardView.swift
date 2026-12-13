import SwiftUI

public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    let planIndex: Int?
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onAdjustPlan: (() -> Void)?
    let onSelectPlan: () -> Void

    public init(
        plan: PlanCandidate,
        planIndex: Int? = nil,
        onTapDetail: @escaping () -> Void,
        onRemoveNode: ((String) -> Void)? = nil,
        onAdjustPlan: (() -> Void)? = nil,
        onSelectPlan: @escaping () -> Void
    ) {
        self.plan = plan
        self.planIndex = planIndex
        self.onTapDetail = onTapDetail
        self.onRemoveNode = onRemoveNode
        self.onAdjustPlan = onAdjustPlan
        self.onSelectPlan = onSelectPlan
    }

    private var conciseTag: String? {
        let raw = plan.payload.strategyLabel
            .replacingOccurrences(of: "省时", with: "")
            .replacingOccurrences(of: "卧铺", with: "")
            .replacingOccurrences(of: "深度", with: "")
            .replacingOccurrences(of: "方案", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        if raw.isEmpty || raw == "效率" || raw == "标准" {
            return nil
        }
        return raw
    }

    private func legMode(between prevKey: String, and nextKey: String, fallbackIndex: Int) -> String {
        if let matched = plan.payload.legs.first(where: { $0.fromKey == prevKey && $0.toKey == nextKey }) {
            return matched.mode
        }
        if fallbackIndex >= 0, fallbackIndex < plan.payload.legs.count {
            return plan.payload.legs[fallbackIndex].mode
        }
        return "RAIL"
    }

    public var body: some View {
        TicketStubCard {
            VStack(alignment: .leading, spacing: 10) {
                // TOPMOST & MOST PROMINENT: Visual route chain with transport-mode arrows + price
                HStack(alignment: .center, spacing: 8) {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                                if idx > 0 {
                                    let prev = plan.payload.nodes[idx - 1]
                                    let mode = legMode(between: prev.key, and: node.key, fallbackIndex: idx - 1)
                                    TransportConnectorArrow(mode: mode)
                                }
                                let suffix = node.stayNights > 0 ? " \(node.stayNights)晚" : ""
                                Text("\(node.name)\(suffix)")
                                    .font(AppFont.titleLg)
                                    .lineLimit(1)
                                    .foregroundStyle(
                                        node.source == "ai_recommended" ? AppColor.secondary :
                                            (node.role == "ORIGIN" || node.role == "RETURN" ? AppColor.textSecondary : AppColor.textPrimary)
                                    )
                            }
                        }
                        .padding(.vertical, 2)
                    }
                    Text("¥\(Int(plan.payload.budget.totalMin))")
                        .font(AppFont.monoMd)
                        .foregroundStyle(AppColor.primary)
                        .fixedSize(horizontal: true, vertical: false)
                }

                // Second row: plan index, concise highlight tag, total days & duration
                HStack(spacing: 8) {
                    if let idx = planIndex {
                        Text("方案\(idx)")
                            .font(AppFont.labelSm)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                    }
                    if let tag = conciseTag {
                        AppTag(
                            tag,
                            tone: plan.strategy == "EN_ROUTE_DEPTH" || plan.strategy == "REGIONAL_LOOP" ? .secondary : .primary
                        )
                    }
                    Text("\(plan.payload.totalDays)天 · 约\(max(1, plan.payload.totalTravelMinutes / 60))h")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                    Spacer()
                }
            }
        } bottom: {
            VStack(alignment: .leading, spacing: 10) {
                Text(plan.payload.reasonSummary)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(2)

                HStack(spacing: 10) {
                    if let onAdjustPlan {
                        Button(action: onAdjustPlan) {
                            Label("调整", systemImage: "slider.horizontal.3")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 10)
                                .frame(height: 34)
                                .background(AppColor.primaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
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
