import SwiftUI

public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    private let route: RoutePresentation
    let planIndex: Int?
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onAdjustPlan: (() -> Void)?
    let onSelectPlan: () -> Void

    @Environment(AppState.self) private var appState
    @State private var showsStations = false

    public init(
        plan: PlanCandidate,
        planIndex: Int? = nil,
        onTapDetail: @escaping () -> Void,
        onRemoveNode: ((String) -> Void)? = nil,
        onAdjustPlan: (() -> Void)? = nil,
        onSelectPlan: @escaping () -> Void
    ) {
        self.plan = plan
        self.route = RoutePresentation(nodes: plan.payload.nodes, legs: plan.payload.legs)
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
        route.segments.first.flatMap { $0?.mode }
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
        case "DRIVE", "CAR", "BUS", "COACH": return .road
        default: return .resolve(themeName: plan.payload.themeName, routeSummary: plan.payload.routeSummary)
        }
    }

    private var orderedLegs: [PlanLeg] {
        route.segments.compactMap { $0 }
    }

    private var budgetLabel: String {
        let budget = plan.payload.budget
        let scope = budget.scope == "PER_PERSON" ? "人均" : (budget.scope == "TOTAL" ? "全团" : "")
        return scope + (budget.complete ? "预估" : "部分费用")
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            TravelIllustrationView(
                scene: scene,
                remoteURL: plan.payload.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
            .frame(height: isHeroCard ? 96 : 82)
            .overlay(alignment: .topLeading) {
                HStack(spacing: AppSpacing.xs) {
                    if isHeroCard { AppVectorIcon(.spark, size: 15) }
                    Text(formattedIndex)
                    if !plan.payload.strategyLabel.isEmpty && plan.payload.strategyLabel != cardHeadline {
                        Text(plan.payload.strategyLabel).lineLimit(1)
                    }
                }
                .font(AppFont.labelSm)
                .foregroundStyle(isHeroCard ? AppColor.onLavenderContainer : AppColor.textPrimary)
                .padding(.horizontal, AppSpacing.md)
                .padding(.vertical, AppSpacing.sm)
                .background(AppColor.surfaceCard, in: Capsule())
                .padding(AppSpacing.md)
            }
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack(alignment: .top, spacing: AppSpacing.sm) {
                    Text(cardHeadline)
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                    Spacer(minLength: 0)
                    if isHeroCard {
                        AppTag("推荐", tone: .secondary)
                    } else if let topology = plan.payload.routeTopology {
                        RouteTopologyBadge(topology: topology, label: plan.payload.topologyLabel)
                    }
                }
                FlowLayout(spacing: AppSpacing.md) {
                    Label("\(plan.payload.totalDays)天\(plan.payload.totalNights)晚", systemImage: "calendar")
                    if let time = RouteDuration.label(plan.payload.totalTravelMinutes) {
                        Label("全程约\(time)", systemImage: "clock")
                    }
                }
                .font(AppFont.labelSm)
                .foregroundStyle(AppColor.textSecondary)

                CurvedCityRouteFlow(route: route)
                    .padding(.vertical, AppSpacing.sm)
                if !orderedLegs.isEmpty {
                    stationDetails
                }
                Divider()
                HStack(alignment: .firstTextBaseline) {
                    Text(budgetLabel).font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
                    Spacer(minLength: AppSpacing.xs)
                    Text("¥\(Int(plan.payload.budget.totalMin).formatted())起")
                        .font(AppFont.priceLg)
                        .foregroundStyle(AppColor.orange)
                        .lineLimit(1)
                        .minimumScaleFactor(0.75)
                }
                HStack(spacing: AppSpacing.sm) {
                    Button(action: onTapDetail) {
                        Text("详情")
                            .frame(maxWidth: .infinity, minHeight: 44)
                            .background(AppColor.primaryContainer, in: RoundedRectangle(cornerRadius: AppRadius.md))
                    }
                    if let onAdjustPlan {
                        Button(action: onAdjustPlan) {
                            Text("调整")
                                .frame(maxWidth: .infinity, minHeight: 44)
                                .background(AppColor.lavenderContainer, in: RoundedRectangle(cornerRadius: AppRadius.md))
                        }
                        .foregroundStyle(AppColor.onLavenderContainer)
                    }
                    Button(action: onSelectPlan) {
                        Text("选定").frame(maxWidth: .infinity, minHeight: 44)
                            .background(AppColor.primary, in: RoundedRectangle(cornerRadius: AppRadius.md))
                            .foregroundStyle(.white)
                    }
                }
                .font(AppFont.labelLg)
                .foregroundStyle(AppColor.primary)
                .buttonStyle(.plain)
            }
            .padding(AppSpacing.lg)
        }
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl))
        .overlay(RoundedRectangle(cornerRadius: AppRadius.xl).stroke(AppColor.borderSubtle))
    }

    private var stationDetails: some View {
        DisclosureGroup(isExpanded: $showsStations) {
            VStack(spacing: AppSpacing.md) {
                ForEach(orderedLegs) { leg in
                    VStack(alignment: .leading, spacing: AppSpacing.xs) {
                        HStack {
                            TransportModeBadge(mode: leg.mode)
                            Spacer()
                            if let time = RouteDuration.label(leg.durationMinutes) {
                                Text(time).font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
                            }
                        }
                        Text("\(leg.fromName) → \(leg.toName)")
                            .font(AppFont.labelMd).foregroundStyle(AppColor.textPrimary)
                        if let stations = RoutePresentation.stationPair(for: leg) {
                            Text(stations)
                                .font(AppFont.bodySm).foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    .accessibilityElement(children: .combine)
                }
            }
            .padding(.vertical, AppSpacing.sm)
        } label: {
            Label("分段交通", systemImage: "list.bullet")
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.primary)
                .frame(minHeight: 44)
        }
        .padding(.horizontal, AppSpacing.md)
        .background(AppColor.bgPage, in: RoundedRectangle(cornerRadius: AppRadius.md))
    }
}
