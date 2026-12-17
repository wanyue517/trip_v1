import SwiftUI

/// Clean Single-Row City Route Flow:
/// - Crisp bold black city names (no per-city decorative icons above names).
/// - Clean horizontal connector line with a centered transport-mode SF Symbol icon (no heavy custom track artwork).
/// - <= 3 stops fit full width; >= 4 stops scroll smoothly in a single horizontal row.
public struct CurvedCityRouteFlow: View {
    private let route: RoutePresentation
    private var planNodes: [PlanNode] { route.nodes }

    public init(planNodes: [PlanNode], legs: [PlanLeg]) {
        route = RoutePresentation(nodes: planNodes, legs: legs)
    }

    init(route: RoutePresentation) {
        self.route = route
    }

    private func stayLabel(_ node: PlanNode) -> String {
        switch node.role {
        case "ORIGIN": return "出发"
        case "RETURN": return "返回"
        default: return node.stayNights > 0 ? "住\(node.stayNights)晚" : "途经"
        }
    }

    private func stayColor(_ node: PlanNode) -> Color {
        switch node.role {
        case "ORIGIN", "RETURN":
            return AppColor.primary
        default:
            return AppColor.textSecondary
        }
    }

    public var body: some View {
        Group {
            if planNodes.count <= 3 {
                HStack(alignment: .center, spacing: 0) {
                    ForEach(Array(planNodes.indices), id: \.self) { index in
                        cityTile(at: index, fixedWidth: false)
                        if index + 1 < planNodes.count {
                            let leg = index < route.segments.count ? route.segments[index] : nil
                            legTrack(leg: leg, fixedWidth: nil)
                        }
                    }
                }
                .frame(maxWidth: .infinity)
            } else {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(alignment: .center, spacing: 2) {
                        ForEach(Array(planNodes.indices), id: \.self) { index in
                            cityTile(at: index, fixedWidth: true)
                            if index + 1 < planNodes.count {
                                let leg = index < route.segments.count ? route.segments[index] : nil
                                legTrack(leg: leg, fixedWidth: 68)
                            }
                        }
                    }
                    .padding(.trailing, 18)
                }
                .overlay(alignment: .trailing) {
                    LinearGradient(
                        colors: [AppColor.surfaceCard.opacity(0), AppColor.surfaceCard.opacity(0.92)],
                        startPoint: .leading,
                        endPoint: .trailing
                    )
                    .frame(width: 24)
                    .allowsHitTesting(false)
                }
            }
        }
    }

    private func cityTile(at index: Int, fixedWidth: Bool) -> some View {
        let node = planNodes[index]

        return VStack(spacing: 3) {
            Text(node.primaryTitle)
                .font(.system(size: 16, weight: .bold))
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
                .minimumScaleFactor(0.78)

            if let cityLabel = node.anchorCityLabel {
                Text(cityLabel)
                    .font(.system(size: 10, weight: .medium))
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }

            Text(stayLabel(node))
                .font(AppFont.micro)
                .foregroundStyle(stayColor(node))
                .lineLimit(1)
        }
        .frame(minWidth: fixedWidth ? 56 : 48)
        .padding(.vertical, 6)
        .accessibilityElement(children: .combine)
    }

    private func legTrack(leg: PlanLeg?, fixedWidth: CGFloat?) -> some View {
        let mode = leg?.mode ?? "HSR"
        let visual = TransportModeVisual.from(mode)
        let isFlight = mode.uppercased().contains("FLIGHT") || mode.uppercased().contains("AIR")
        let duration = RouteDuration.label(leg?.durationMinutes) ?? visual.label

        return VStack(spacing: 4) {
            ZStack {
                if isFlight {
                    LineShape()
                        .stroke(AppColor.textTertiary.opacity(0.55), style: StrokeStyle(lineWidth: 1.5, lineCap: .round, dash: [4, 4]))
                        .frame(height: 1.5)
                } else {
                    LineShape()
                        .stroke(AppColor.textTertiary.opacity(0.45), style: StrokeStyle(lineWidth: 1.5, lineCap: .round))
                        .frame(height: 1.5)
                }

                Image(systemName: visual.symbol)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(visual.color)
                    .padding(.horizontal, 5)
                    .background(AppColor.surfaceCard)
            }
            .frame(height: 20)

            Text(duration)
                .font(AppFont.micro.monospacedDigit())
                .foregroundStyle(AppColor.textSecondary)
                .lineLimit(1)
        }
        .frame(width: fixedWidth)
        .frame(maxWidth: fixedWidth == nil ? .infinity : nil)
        .padding(.horizontal, 4)
        .padding(.bottom, 6)
    }
}

private struct LineShape: Shape {
    func path(in rect: CGRect) -> Path {
        var p = Path()
        p.move(to: CGPoint(x: 0, y: rect.midY))
        p.addLine(to: CGPoint(x: rect.width, y: rect.midY))
        return p
    }
}
