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

    private var primaryMode: String? {
        plan.payload.legs.first?.mode
    }

    private var bannerTitle: String {
        if let theme = plan.payload.themeName, !theme.isEmpty {
            return theme
        }
        switch primaryMode?.uppercased() {
        case "FLIGHT": return "直飞省时"
        case "DRIVE": return "自驾漫游"
        default: return "高铁漫游"
        }
    }

    private var scene: TravelIllustrationScene {
        TravelIllustrationScene.resolve(
            themeName: plan.payload.themeName,
            routeSummary: plan.payload.routeSummary,
            primaryMode: primaryMode
        )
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

    private func dotColor(for idx: Int, role: String) -> Color {
        if role == "ORIGIN" { return Color(hex: 0x3478F6) }
        if role == "RETURN" { return Color(hex: 0x9B79DB) }
        let palette: [Color] = [
            Color(hex: 0x28A48F),
            Color(hex: 0xE59C57),
            Color(hex: 0x9B79DB),
            Color(hex: 0x3478F6)
        ]
        return palette[(max(0, idx - 1)) % palette.count]
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            // 1. V2.0 Top Travel Illustration Banner (03_ai_chat.svg)
            ZStack(alignment: .topLeading) {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: plan.payload.themeIllustrationUrl.flatMap { URL(string: $0) }
                )
                .frame(height: 86)
                .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))

                HStack(spacing: 6) {
                    Text(bannerTitle)
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(Color.fromHexString(plan.payload.themeColorHex) ?? AppColor.primary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 5)
                        .background(Color.white.opacity(0.96))
                        .clipShape(Capsule())

                    Spacer()

                    if let idx = planIndex {
                        Text("方案\(idx)")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(AppColor.textPrimary.opacity(0.68))
                            .clipShape(Capsule())
                    }
                }
                .padding(8)
            }

            // 2. V2.1 Mandatory Curved CityRouteFlow (cubic Bezier alternating +-10 curve)
            CurvedCityRouteFlow(planNodes: plan.payload.nodes)

            // 3. Topology + Duration + Concise Tags (FlowLayout: zero overflow)
            FlowLayout(spacing: 6, lineSpacing: 6) {
                if let topo = plan.payload.routeTopology {
                    RouteTopologyBadge(topology: topo, label: plan.payload.topologyLabel)
                }
                if let tag = conciseTag {
                    AppTag(
                        tag,
                        tone: plan.strategy == "EN_ROUTE_DEPTH" || plan.strategy == "REGIONAL_LOOP" ? .secondary : .primary
                    )
                }
                Text("\(plan.payload.totalDays)天 · 约\(max(1, plan.payload.totalTravelMinutes / 60))h")
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .padding(.vertical, 4)
            }

            if !plan.payload.reasonSummary.isEmpty {
                Text(plan.payload.reasonSummary)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(2)
            }

            // 4. V2.0 Price + Action Footer (warm orange price + blue-purple CTA)
            HStack(alignment: .center, spacing: 8) {
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text("¥\(Int(plan.payload.budget.totalMin))")
                        .font(.system(size: 22, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(AppColor.sunlightOrange)
                    Text("起")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.sunlightOrange)
                }
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)

                Spacer(minLength: 4)

                if let onAdjustPlan {
                    Button(action: onAdjustPlan) {
                        Text("调整")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(AppColor.primary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 10)
                            .frame(height: 38)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }

                Button(action: onTapDetail) {
                    Text("详情")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 12)
                        .frame(height: 38)
                        .background(AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                Button(action: onSelectPlan) {
                    Text("选定")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(.white)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 16)
                        .frame(height: 38)
                        .background(AppColor.aiGradient01)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                        .contentShape(Rectangle())
                }
                .buttonStyle(.plain)
            }
        }
        .padding(12)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 17, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 17, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }
}
