import SwiftUI

/// Refactored Plan Candidate Card matching `03_AI对话及推荐方案.png` and `04_旅行方案列表.png`.
/// Borderless white card with top-right scenic fade, strategy badge, 3D serpentine route flow,
/// coral-orange price, and clean capsule action buttons.
public struct PlanCandidateCardView: View {
    let plan: PlanCandidate
    private let route: RoutePresentation
    let planIndex: Int?
    let onTapDetail: () -> Void
    let onRemoveNode: ((String) -> Void)?
    let onAdjustPlan: (() -> Void)?
    let onSelectPlan: () -> Void

    @Environment(AppState.self) private var appState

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

    private var scene: TravelIllustrationScene {
        .resolve(themeName: plan.payload.themeName, routeSummary: plan.payload.routeSummary)
    }

    private var priceSuffix: String {
        plan.payload.budget.scope == "PER_PERSON" ? "起/人" : "起"
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Top Header with right-side scenic photo softly fading into pure white
            ZStack(alignment: .topTrailing) {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: plan.payload.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                )
                .frame(height: 112)
                .frame(maxWidth: .infinity)
                .mask(
                    LinearGradient(
                        stops: [
                            .init(color: .clear, location: 0.0),
                            .init(color: .clear, location: 0.28),
                            .init(color: .black.opacity(0.65), location: 0.56),
                            .init(color: .black, location: 1.0)
                        ],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                )
                .mask(
                    LinearGradient(
                        stops: [
                            .init(color: .black, location: 0.0),
                            .init(color: .black.opacity(0.85), location: 0.65),
                            .init(color: .clear, location: 1.0)
                        ],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                )
                .allowsHitTesting(false)

                VStack(alignment: .leading, spacing: 7) {
                    let badge = badgeStyle
                    HStack(spacing: 5) {
                        Image(systemName: badge.icon)
                            .font(AppFont.micro)
                        Text(badge.text)
                            .font(AppFont.captionBold)
                            .lineLimit(1)
                    }
                    .foregroundStyle(badge.fg)
                    .padding(.horizontal, 11)
                    .padding(.vertical, 5)
                    .background(badge.bg)
                    .clipShape(Capsule())

                    Text(cardHeadline)
                        .font(AppFont.headlineLg)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)

                    Text(subtitleLine)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.top, AppSpacing.lg)
                .padding(.horizontal, AppSpacing.lg)
                .padding(.bottom, AppSpacing.sm)
            }

            // Serpentine 3D Transport City Route Flow
            CurvedCityRouteFlow(route: route)
                .padding(.horizontal, AppSpacing.md)
                .padding(.vertical, AppSpacing.sm)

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
                        .padding(.horizontal, 15)
                        .frame(height: 38)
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
                        .padding(.horizontal, isConfirmed ? 16 : 20)
                        .frame(height: 38)
                        .background(isConfirmed ? AppColor.emeraldGradient : AppColor.primaryGradient)
                        .clipShape(Capsule())
                        .shadow(color: isConfirmed ? AppColor.shadowEmerald : AppColor.shadowPrimary, radius: 8, x: 0, y: 3)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, AppSpacing.lg)
            .padding(.top, AppSpacing.xs)
            .padding(.bottom, AppSpacing.lg)
        }
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 5)
    }
}
