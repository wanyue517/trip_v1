import SwiftUI

public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    let planIndex: Int?
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onAdjustPlan: (() -> Void)?
    let onSelectPlan: () -> Void

    private let brandDark = AppColor.primary
    private let brandSoft = AppColor.primaryContainer
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary
    private let priceColor = AppColor.orange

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
        case "FLIGHT": return "飞机"
        case "DRIVE": return "自驾出行"
        case "TRAIN": return "火车"
        case "HSR": return "高铁"
        case "RAIL": return "铁路"
        default: return "旅行路线"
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
        switch primaryMode?.uppercased() {
        case "RAIL", "HSR", "TRAIN": return .train
        case "FLIGHT": return .plane
        case "DRIVE": return .road
        default: return .resolve(themeName: plan.payload.themeName, routeSummary: plan.payload.routeSummary)
        }
    }

    private var travelTime: String {
        let minutes = plan.payload.totalTravelMinutes
        guard minutes > 0 else { return "时间待定" }
        let hours = minutes / 60
        let rest = minutes % 60
        if hours == 0 { return "\(rest)分" }
        return rest == 0 ? "\(hours)小时" : "\(hours)时\(rest)分"
    }

    private var formattedPrice: String {
        let formatter = NumberFormatter()
        formatter.numberStyle = .decimal
        let amount = Int(plan.payload.budget.totalMin)
        return formatter.string(from: NSNumber(value: amount)) ?? "\(amount)"
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TravelIllustrationView(
                scene: scene,
                remoteURL: plan.payload.themeIllustrationUrl.flatMap { URL(string: $0) }
            )
            .frame(height: isHeroCard ? 96 : 82)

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
                CurvedCityRouteFlow(planNodes: plan.payload.nodes)

                // Metrics (`09-results.png` 3-tile grid on hero; clean 1-line summary on compact)
                if isHeroCard {
                    HStack(spacing: 8) {
                        miniMetric(label: "旅行时长", value: "\(plan.payload.totalDays)天\(plan.payload.totalNights)晚")
                        miniMetric(label: "交通耗时", value: travelTime)
                        miniMetric(label: "出行方式", value: modeDisplayText)
                    }
                } else {
                    Text("\(plan.payload.totalDays)天\(plan.payload.totalNights)晚 · 交通 \(travelTime)")
                        .font(.system(size: 14, weight: .regular))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)
                }

                Divider()
                    .background(AppColor.borderSubtle)

                HStack(alignment: .firstTextBaseline) {
                    Text("¥\(formattedPrice)起")
                        .font(AppFont.priceLg)
                        .foregroundStyle(priceColor)
                        .minimumScaleFactor(0.8)
                    Spacer()
                    Text("预估费用").font(AppFont.labelSm).foregroundStyle(inkMuted)
                }

                HStack(spacing: AppSpacing.sm) {
                    Button(action: onTapDetail) {
                        Text("详情")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(brandDark)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 8)
                            .frame(maxWidth: .infinity, minHeight: 44)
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
                                .frame(maxWidth: .infinity, minHeight: 44)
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
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(AppColor.primary)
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
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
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
        .background(AppColor.bgSoft)
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }
}
