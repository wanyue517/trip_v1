import SwiftUI

/// Groups candidate plans by shared theme title (e.g. "川渝双城记", "跨城漫游")
/// so identical titles appear ONCE as a section header instead of repeating on every card.
public struct PlanThemeGroup: Identifiable {
    public let id: String
    public let title: String
    public let plans: [PlanCandidate]

    public static func group(_ plans: [PlanCandidate]) -> [PlanThemeGroup] {
        var order: [String] = []
        var bucket: [String: [PlanCandidate]] = [:]
        for plan in plans {
            let key: String
            if let theme = plan.payload.themeName?.trimmingCharacters(in: .whitespacesAndNewlines), !theme.isEmpty {
                key = theme
            } else {
                key = "精选路线"
            }
            if bucket[key] == nil {
                order.append(key)
                bucket[key] = []
            }
            bucket[key]?.append(plan)
        }
        return order.map { key in
            PlanThemeGroup(id: key, title: key, plans: bucket[key] ?? [])
        }
    }
}

/// Reusable grouped plan list: renders one clean theme title header per group,
/// followed by compact borderless plan cards underneath.
public struct GroupedPlanCandidateList: View {
    let allPlans: [PlanCandidate]
    let visiblePlans: [PlanCandidate]
    let onTapDetail: (PlanCandidate) -> Void
    let onRemoveNode: ((String, String) -> Void)?
    let onAdjustPlan: ((Int, PlanCandidate) -> Void)?
    let onSelectPlan: (PlanCandidate) -> Void

    public init(
        allPlans: [PlanCandidate],
        visiblePlans: [PlanCandidate],
        onTapDetail: @escaping (PlanCandidate) -> Void,
        onRemoveNode: ((String, String) -> Void)? = nil,
        onAdjustPlan: ((Int, PlanCandidate) -> Void)? = nil,
        onSelectPlan: @escaping (PlanCandidate) -> Void
    ) {
        self.allPlans = allPlans
        self.visiblePlans = visiblePlans
        self.onTapDetail = onTapDetail
        self.onRemoveNode = onRemoveNode
        self.onAdjustPlan = onAdjustPlan
        self.onSelectPlan = onSelectPlan
    }

    private var groups: [PlanThemeGroup] {
        PlanThemeGroup.group(visiblePlans)
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: AppSpacing.lg) {
            ForEach(groups) { group in
                VStack(alignment: .leading, spacing: AppSpacing.md) {
                    // Shared group header (shown once per theme)
                    HStack(alignment: .firstTextBaseline, spacing: 8) {
                        Text(group.title)
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)

                        Spacer(minLength: 4)

                        if group.plans.count > 1 {
                            Text("\(group.plans.count) 套方案")
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    .padding(.horizontal, 4)

                    VStack(spacing: AppSpacing.md) {
                        ForEach(Array(group.plans.enumerated()), id: \.element.id) { idx, plan in
                            let globalIndex = (allPlans.firstIndex(where: { $0.id == plan.id }) ?? idx) + 1
                            PlanCandidateCardView(
                                plan: plan,
                                planIndex: globalIndex,
                                showThemeHeader: false,
                                onTapDetail: { onTapDetail(plan) },
                                onRemoveNode: onRemoveNode.map { cb in { nodeKey in cb(plan.planId, nodeKey) } },
                                onAdjustPlan: onAdjustPlan.map { cb in { cb(globalIndex, plan) } },
                                onSelectPlan: { onSelectPlan(plan) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/// Clean borderless Plan Candidate Card.
/// - Grouped mode (`showThemeHeader == false`): compact single-row strategy badge + duration header,
///   single-row horizontal city route flow, and crisp price + action buttons footer.
/// - Standalone mode (`showThemeHeader == true`): includes theme title above the route flow.
public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    private let route: RoutePresentation
    let planIndex: Int?
    let showThemeHeader: Bool
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onAdjustPlan: (() -> Void)?
    let onSelectPlan: () -> Void

    @Environment(AppState.self) private var appState

    public init(
        plan: PlanCandidate,
        planIndex: Int? = nil,
        showThemeHeader: Bool = true,
        onTapDetail: @escaping () -> Void,
        onRemoveNode: ((String) -> Void)? = nil,
        onAdjustPlan: (() -> Void)? = nil,
        onSelectPlan: @escaping () -> Void
    ) {
        self.plan = plan
        self.route = RoutePresentation(nodes: plan.payload.nodes, legs: plan.payload.legs)
        self.planIndex = planIndex
        self.showThemeHeader = showThemeHeader
        self.onTapDetail = onTapDetail
        self.onRemoveNode = onRemoveNode
        self.onAdjustPlan = onAdjustPlan
        self.onSelectPlan = onSelectPlan
    }

    private var isHeroCard: Bool {
        planIndex == 1
    }

    private var cardHeadline: String {
        if let theme = plan.payload.themeName, !theme.isEmpty {
            return theme
        }
        return plan.payload.strategyLabel.isEmpty ? plan.payload.routeSummary : plan.payload.strategyLabel
    }

    private var badgeStyle: (text: String, icon: String, fg: Color, bg: Color) {
        if isHeroCard {
            return ("综合推荐", "crown.fill", .white, AppColor.primary)
        }
        let label = plan.payload.strategyLabel.isEmpty ? "精选路线" : plan.payload.strategyLabel
        if label.contains("省") || label.contains("卧铺") || label.contains("预算") {
            return (label, "leaf.fill", AppColor.onSecondaryContainer, AppColor.secondaryContainer)
        }
        if label.contains("串联") || label.contains("顺路") || label.contains("环线") {
            return (label, "link", AppColor.warning, AppColor.warningContainer)
        }
        if label.contains("直飞") || label.contains("快") {
            return (label, "airplane", AppColor.onPrimaryContainer, AppColor.primaryContainer)
        }
        return (label, "sparkles", AppColor.onPrimaryContainer, AppColor.primaryContainer)
    }

    private var subtitleLine: String {
        let days = "\(plan.payload.totalDays)天\(plan.payload.totalNights)晚"
        if let time = RouteDuration.label(plan.payload.totalTravelMinutes) {
            return "\(days) · 全程约\(time)"
        }
        if !plan.payload.strategyLabel.isEmpty && plan.payload.strategyLabel != cardHeadline {
            return "\(days) · \(plan.payload.strategyLabel)"
        }
        return days
    }

    private var priceSuffix: String {
        plan.payload.budget.scope == "PER_PERSON" ? "起/人" : "起"
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            // Compact Top Header: Strategy Badge + Duration (no repeated giant theme banner!)
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .center, spacing: 8) {
                    let badge = badgeStyle
                    HStack(spacing: 4) {
                        Image(systemName: badge.icon)
                            .font(AppFont.micro)
                        Text(badge.text)
                            .font(AppFont.captionBold)
                            .lineLimit(1)
                    }
                    .foregroundStyle(badge.fg)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 4)
                    .background(badge.bg)
                    .clipShape(Capsule())

                    Spacer(minLength: 4)

                    Text(subtitleLine)
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                }

                if showThemeHeader {
                    Text(cardHeadline)
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                }
            }

            // Clean Single-Row City Route Flow
            CurvedCityRouteFlow(route: route)

            // Subtle divider separating route flow from bottom CTA bar
            Rectangle()
                .fill(AppColor.borderSubtle.opacity(0.6))
                .frame(height: 0.5)

            // Bottom Price + Action Capsule Buttons
            HStack(alignment: .center, spacing: 8) {
                HStack(alignment: .firstTextBaseline, spacing: 2) {
                    Text("¥\(Int(plan.payload.budget.totalMin).formatted())")
                        .font(AppFont.priceLg)
                        .foregroundStyle(AppColor.orange)
                        .lineLimit(1)
                        .minimumScaleFactor(0.78)
                    Text(priceSuffix)
                        .font(AppFont.captionBold)
                        .foregroundStyle(AppColor.orange)
                        .lineLimit(1)
                }

                Spacer(minLength: 4)

                Button(action: onTapDetail) {
                    Text("查看详情")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.onPrimaryContainer)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, 14)
                        .frame(height: 36)
                        .background(AppColor.primaryContainer)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)

                let isConfirmed = appState.confirmedTrip(for: plan) != nil
                Button(action: onSelectPlan) {
                    Text(isConfirmed ? "查看行程" : "选定")
                        .font(AppFont.labelMd)
                        .foregroundStyle(.white)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .padding(.horizontal, isConfirmed ? 15 : 18)
                        .frame(height: 36)
                        .background(isConfirmed ? AppColor.emeraldGradient : AppColor.primaryGradient)
                        .clipShape(Capsule())
                        .shadow(color: isConfirmed ? AppColor.shadowEmerald : AppColor.shadowPrimary, radius: 6, x: 0, y: 3)
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, AppSpacing.lg)
        .padding(.vertical, 14)
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 6)
    }
}
