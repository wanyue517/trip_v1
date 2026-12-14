import SwiftUI

/// TravelPlanCard faithfully aligned with `Qinglv-AI-Chat-V1-Design-Kit` (`09-results.png`, `10-expanded.png`, `UI-SPEC.md`).
/// - Hero card (`planIndex == 1`): full-bleed real travel photograph + 3 metric tiles + route line.
/// - Compact cards (`planIndex >= 2`): crisp typography, arrow route (<=4 stops) or vertical dotted timeline (>=5 stops), zero duplicate photos.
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
        let modes = Set(plan.payload.legs.map { $0.mode.uppercased() })
        if modes.contains("FLIGHT") && (modes.contains("RAIL") || modes.contains("TRAIN")) {
            return "空铁联运"
        }
        switch primaryMode?.uppercased() {
        case "FLIGHT": return "飞机直达"
        case "DRIVE": return "自驾出行"
        case "TRAIN": return "火车卧铺"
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

    private var formattedPrice: String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        let amount = Int(plan.payload.budget.totalMin)
        return formatter.string(from: NSNumber(value: amount)) ?? "\(amount)"
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Hero photo ONLY on the first recommended card (`09-results.png`)
            if isHeroCard {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: plan.payload.themeIllustrationUrl.flatMap { URL(string: $0) }
                )
                .frame(height: 168)
                .frame(maxWidth: .infinity)
                .clipped()
                .allowsHitTesting(false)
            }

            VStack(alignment: .leading, spacing: 14) {
                // Eyebrow + Recommended badge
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
                            .padding(.horizontal, 12)
                            .padding(.vertical, 5)
                            .background(brandSoft)
                            .clipShape(Capsule())
                    } else if let topo = plan.payload.routeTopology {
                        RouteTopologyBadge(topology: topo, label: plan.payload.topologyLabel)
                    }
                }

                // Bold Theme Title
                Text(cardHeadline)
                    .font(.system(size: isHeroCard ? 22 : 20, weight: .bold))
                    .foregroundStyle(inkPrimary)
                    .lineLimit(2)

                // Route Visualization (`09-results.png` & `10-expanded.png`)
                routeVisualization

                // Metrics (`09-results.png` 3-tile grid on hero; clean 1-line summary on compact)
                if isHeroCard {
                    HStack(spacing: 8) {
                        miniMetric(label: "旅行时长", value: "\(plan.payload.totalDays)天\(plan.payload.totalNights)晚")
                        miniMetric(label: "交通耗时", value: "约\(max(1, plan.payload.totalTravelMinutes / 60))小时")
                        miniMetric(label: "出行方式", value: modeDisplayText)
                    }
                } else {
                    Text("\(plan.payload.totalDays)天\(plan.payload.totalNights)晚 · 交通约\(max(1, plan.payload.totalTravelMinutes / 60))小时")
                        .font(.system(size: 14, weight: .regular))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)
                }

                Divider()
                    .background(Color(hex: 0xE3EBE6))

                // Footer: Price + Actions (`10-expanded.png`)
                HStack(alignment: .center, spacing: 6) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(alignment: .firstTextBaseline, spacing: 2) {
                            Text("¥\(formattedPrice)")
                                .font(.system(size: 24, weight: .bold))
                                .monospacedDigit()
                                .foregroundStyle(priceColor)
                            Text("起/人")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(priceColor)
                        }
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)

                        Text("预估费用")
                            .font(.system(size: 12, weight: .regular))
                            .foregroundStyle(inkMuted)
                    }

                    Spacer(minLength: 4)

                    Button(action: onTapDetail) {
                        Text("详情")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(brandDark)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 8)
                            .frame(height: 40)
                            .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)

                    if let onAdjustPlan {
                        Button(action: onAdjustPlan) {
                            Text("调整")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(brandDark)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .padding(.horizontal, 8)
                                .frame(height: 40)
                                .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }

                    Button(action: onSelectPlan) {
                        Text("选定")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 18)
                            .frame(height: 40)
                            .background(brandDark)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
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

    @ViewBuilder
    private var routeVisualization: some View {
        let nodes = plan.payload.nodes
        if nodes.count >= 5 {
            // Vertical dotted timeline (`10-expanded.png` 方案 03)
            verticalTimeline(nodes)
        } else if !isHeroCard {
            // Compact card with <= 4 stops: clean arrow line (`10-expanded.png` 方案 02)
            Text(nodes.map(\.name).joined(separator: " → "))
                .font(.system(size: 15, weight: .medium))
                .foregroundStyle(inkMuted)
                .lineLimit(2)
        } else {
            // Hero card with <= 4 stops: horizontal teal dotted line (`09-results.png` 方案 01)
            horizontalTealRouteLine(nodes)
        }
    }

    private func horizontalTealRouteLine(_ nodes: [PlanNode]) -> some View {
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
                .frame(height: 60)
            }

            HStack(spacing: 0) {
                ForEach(nodes) { node in
                    VStack(spacing: 6) {
                        Text(node.name)
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(inkPrimary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)

                        nodeDot(for: node)

                        Text(nodeSubtitle(for: node))
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(inkMuted)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 60)
        }
    }

    private func verticalTimeline(_ nodes: [PlanNode]) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(nodes.enumerated()), id: \.element.id) { idx, node in
                HStack(alignment: .center, spacing: 12) {
                    VStack(spacing: 0) {
                        Rectangle()
                            .fill(idx == 0 ? Color.clear : Color(hex: 0xC6D6CE))
                            .frame(width: 2, height: 10)
                        nodeDot(for: node)
                        Rectangle()
                            .fill(idx == nodes.count - 1 ? Color.clear : Color(hex: 0xC6D6CE))
                            .frame(width: 2, height: 10)
                    }
                    .frame(width: 14)

                    Text(node.name)
                        .font(.system(size: 15, weight: .bold))
                        .foregroundStyle(inkPrimary)
                        .lineLimit(1)

                    Spacer()

                    Text(nodeSubtitle(for: node))
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)
                }
                .frame(height: 32)
            }
        }
    }

    @ViewBuilder
    private func nodeDot(for node: PlanNode) -> some View {
        let isHollow = node.role == "ORIGIN" || node.role == "RETURN" || node.stayNights == 0
        if isHollow {
            Circle()
                .fill(Color.white)
                .frame(width: 10, height: 10)
                .overlay(Circle().stroke(brandDark, lineWidth: 2.2))
        } else {
            Circle()
                .fill(brandDark)
                .frame(width: 10, height: 10)
        }
    }

    private func nodeSubtitle(for node: PlanNode) -> String {
        if node.role == "ORIGIN" { return "出发" }
        if node.role == "RETURN" { return "返程" }
        if node.stayNights > 0 { return "\(node.stayNights)晚" }
        return "途经 · 换乘"
    }

    private func miniMetric(label: String, value: String) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(inkMuted)
                .lineLimit(1)
            Text(value)
                .font(.system(size: 14, weight: .bold))
                .foregroundStyle(inkPrimary)
                .lineLimit(1)
                .minimumScaleFactor(0.85)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 10)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(Color(hex: 0xF3F6F4))
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
