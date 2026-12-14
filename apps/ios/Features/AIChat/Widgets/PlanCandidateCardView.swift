import SwiftUI

/// Redesigned TravelPlanCard following `Qinglv-AI-Chat-V1-Design-Kit` (`09-results.png` & `UI-SPEC.md`).
/// Hero card (planIndex == 1) displays a full-bleed real travel photograph; subsequent cards use a clean compact layout.
public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    let planIndex: Int?
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onAdjustPlan: (() -> Void)?
    let onSelectPlan: () -> Void

    private let brandDark = Color(hex: 0x21796C)
    private let brandSoft = Color(hex: 0xEDF3EF)
    private let inkPrimary = Color(hex: 0x192D35)
    private let inkMuted = Color(hex: 0x63786F)
    private let priceColor = Color(hex: 0xB45F36)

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

    private var isHeroCard: Bool {
        planIndex == 1
    }

    private var primaryMode: String? {
        plan.payload.legs.first?.mode
    }

    private var modeDisplayText: String {
        switch primaryMode?.uppercased() {
        case "FLIGHT": return "直飞航班"
        case "DRIVE": return "自驾出行"
        case "TRAIN": return "普快/卧铺"
        default: return "高铁直达"
        }
    }

    private var formattedIndex: String {
        guard let idx = planIndex else { return "方案" }
        return String(format: "方案 %02d", idx)
    }

    private var cardHeadline: String {
        if let theme = plan.payload.themeName, !theme.isEmpty {
            return theme
        }
        return plan.payload.strategyLabel.isEmpty ? plan.payload.routeSummary : plan.payload.strategyLabel
    }

    private var scene: TravelIllustrationScene {
        TravelIllustrationScene.resolve(
            themeName: plan.payload.themeName,
            routeSummary: plan.payload.routeSummary,
            primaryMode: primaryMode
        )
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Hero photo ONLY on the first recommended card (`UI-SPEC.md` Section 1)
            if isHeroCard {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: plan.payload.themeIllustrationUrl.flatMap { URL(string: $0) }
                )
                .frame(height: 164)
                .frame(maxWidth: .infinity)
                .clipped()
                .allowsHitTesting(false)
            }

            VStack(alignment: .leading, spacing: 12) {
                // Eyebrow + Recommended / Topology pill
                HStack(alignment: .center, spacing: 8) {
                    Text("\(formattedIndex) · \(modeDisplayText)")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(brandDark)
                        .lineLimit(1)

                    Spacer(minLength: 4)

                    if isHeroCard {
                        Text("推荐方案")
                            .font(.system(size: 12, weight: .semibold))
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(brandDark)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(brandSoft)
                            .clipShape(Capsule())
                    } else if let topo = plan.payload.routeTopology {
                        RouteTopologyBadge(topology: topo, label: plan.payload.topologyLabel)
                    }
                }

                // Card Title
                Text(cardHeadline)
                    .font(.system(size: isHeroCard ? 21 : 17, weight: .bold))
                    .foregroundStyle(inkPrimary)
                    .lineLimit(1)

                // Clean Teal Route Line (`09-results.png`)
                tealRouteLine

                // 3-Metric Strip on Hero Card (compact inline summary on secondary cards)
                if isHeroCard {
                    HStack(spacing: 8) {
                        miniMetric(label: "旅行时长", value: "\(plan.payload.totalDays)天\(plan.payload.totalNights)晚")
                        miniMetric(label: "交通耗时", value: "约\(max(1, plan.payload.totalTravelMinutes / 60))小时")
                        miniMetric(label: "出行方式", value: modeDisplayText)
                    }
                } else {
                    Text("\(plan.payload.totalDays)天\(plan.payload.totalNights)晚 · 在途约\(max(1, plan.payload.totalTravelMinutes / 60))小时 · \(plan.payload.reasonSummary)")
                        .font(.system(size: 13))
                        .foregroundStyle(inkMuted)
                        .lineLimit(2)
                }

                Divider().background(Color(hex: 0xE3EBE6))

                // Price + Action Buttons (`#B45F36` price + `#21796C` primary CTA)
                HStack(alignment: .center, spacing: 8) {
                    HStack(alignment: .firstTextBaseline, spacing: 2) {
                        Text("¥\(Int(plan.payload.budget.totalMin))")
                            .font(.system(size: 23, weight: .bold))
                            .monospacedDigit()
                            .foregroundStyle(priceColor)
                        Text("起")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(priceColor)
                    }
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)

                    Spacer(minLength: 4)

                    if let onAdjustPlan {
                        Button(action: onAdjustPlan) {
                            Text("调整")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(brandDark)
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
                            .foregroundStyle(inkPrimary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 12)
                            .frame(height: 38)
                            .background(Color(hex: 0xF3F6F4))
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
                            .background(brandDark)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(16)
        }
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(Color(hex: 0xE3EBE6), lineWidth: 1)
        )
    }

    private func miniMetric(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(label)
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(inkMuted)
                .lineLimit(1)
            Text(value)
                .font(.system(size: 13, weight: .bold))
                .foregroundStyle(inkPrimary)
                .lineLimit(1)
                .minimumScaleFactor(0.85)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(hex: 0xF3F6F4))
        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
    }

    private var tealRouteLine: some View {
        let nodes = plan.payload.nodes
        return Group {
            if nodes.count <= 4 {
                ZStack {
                    if nodes.count >= 2 {
                        Canvas { ctx, size in
                            let step = size.width / CGFloat(nodes.count)
                            let y = size.height * 0.5
                            var p = Path()
                            p.move(to: CGPoint(x: step * 0.5, y: y))
                            p.addLine(to: CGPoint(x: size.width - step * 0.5, y: y))
                            ctx.stroke(p, with: .color(Color(hex: 0xC6D6CE)), style: StrokeStyle(lineWidth: 2, dash: [5, 4]))
                        }
                        .frame(height: 58)
                    }

                    HStack(spacing: 0) {
                        ForEach(nodes) { node in
                            VStack(spacing: 6) {
                                Text(node.name)
                                    .font(.system(size: 14, weight: .bold))
                                    .foregroundStyle(inkPrimary)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.85)

                                if node.role == "ORIGIN" || node.role == "RETURN" {
                                    Circle()
                                        .fill(Color.white)
                                        .frame(width: 10, height: 10)
                                        .overlay(Circle().stroke(brandDark, lineWidth: 2.2))
                                } else {
                                    Circle()
                                        .fill(brandDark)
                                        .frame(width: 10, height: 10)
                                }

                                Text(node.role == "ORIGIN" ? "出发" : (node.role == "RETURN" ? "返程" : (node.stayNights > 0 ? "\(node.stayNights)晚" : "途经")))
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(inkMuted)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity)
                        }
                    }
                    .frame(height: 58)
                }
            } else {
                CurvedCityRouteFlow(planNodes: nodes)
            }
        }
    }
}
