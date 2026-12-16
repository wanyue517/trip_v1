import SwiftUI

/// Clean Single-Row City Route Flow:
/// - <= 3 stops: fits full width cleanly on one horizontal row.
/// - >= 4 stops: smooth single-row horizontal scroll with subtle trailing fade (zero multi-row U-turn misalignment).
/// - Borderless, background-free city nodes with theme-mapped landmark icons and crisp lightweight stay labels.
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

    /// 9 unified city-theme landmark symbols mapped automatically by city/theme traits (zero per-city manual logo burden).
    private func cityIcon(for name: String, role: String) -> (symbol: String, color: Color) {
        if name.contains("成都") {
            return ("pawprint.fill", Color(hex: 0x0F172A))
        }
        if name.contains("哈尔滨") || name.contains("长春") || name.contains("沈阳") || name.contains("阿勒泰") || name.contains("漠河") {
            return ("snowflake", Color(hex: 0x0284C7))
        }
        if name.contains("敦煌") || name.contains("吐鲁番") || name.contains("嘉峪关") || name.contains("银川") || name.contains("张掖") {
            return ("sun.horizon.fill", Color(hex: 0xEA580C))
        }
        if name.contains("苏州") || name.contains("杭州") || name.contains("绍兴") || name.contains("扬州") || name.contains("乌镇") {
            return ("leaf.fill", Color(hex: 0x0D9488))
        }
        if name.contains("海") || name.contains("三亚") || name.contains("青岛") || name.contains("威海") || name.contains("厦门") || name.contains("大连") || name.contains("烟台") || name.contains("泉州") {
            return ("water.waves", Color(hex: 0x0284C7))
        }
        if name.contains("西安") || name.contains("北京") || name.contains("南京") || name.contains("洛阳") || name.contains("平遥") || name.contains("大同") || name.contains("太原") || name.contains("临汾") || name.contains("开封") {
            return ("building.columns.fill", Color(hex: 0xB45309))
        }
        if name.contains("桂林") || name.contains("汉中") || name.contains("大理") || name.contains("丽江") || name.contains("拉萨") || name.contains("香格里拉") || name.contains("张家界") || name.contains("西宁") {
            return ("mountain.2.fill", Color(hex: 0x0D9488))
        }
        if name.contains("重庆") || name.contains("上海") || name.contains("深圳") || name.contains("广州") || name.contains("武汉") || name.contains("长沙") {
            return ("building.2.fill", Color(hex: 0x2563EB))
        }
        if role == "ORIGIN" { return ("location.fill", AppColor.primary) }
        if role == "RETURN" { return ("house.fill", AppColor.primary) }
        return ("mappin.circle.fill", AppColor.secondary)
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
                                legTrack(leg: leg, fixedWidth: 74)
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
        let icon = cityIcon(for: node.name, role: node.role)

        return VStack(spacing: 4) {
            Image(systemName: icon.symbol)
                .font(.system(size: 18, weight: .semibold))
                .foregroundStyle(icon.color)
                .frame(height: 22)

            Text(node.name)
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
                .minimumScaleFactor(0.85)

            Text(stayLabel(node))
                .font(AppFont.micro)
                .foregroundStyle(stayColor(node))
                .lineLimit(1)
        }
        .frame(width: fixedWidth ? 56 : nil)
        .frame(minWidth: 52)
        .padding(.vertical, 4)
        .accessibilityElement(children: .combine)
    }

    private func legTrack(leg: PlanLeg?, fixedWidth: CGFloat?) -> some View {
        let mode = leg?.mode ?? "HSR"
        let isFlight = mode.uppercased().contains("FLIGHT") || mode.uppercased().contains("AIR")
        let duration = RouteDuration.label(leg?.durationMinutes) ?? TransportModeVisual.from(mode).label

        return VStack(spacing: 4) {
            ZStack {
                if isFlight {
                    LineShape()
                        .stroke(AppColor.primary.opacity(0.42), style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [5, 4]))
                        .frame(height: 2)
                } else {
                    Capsule()
                        .fill(
                            LinearGradient(
                                colors: [AppColor.primary.opacity(0.24), AppColor.skyBlue.opacity(0.55), AppColor.primary.opacity(0.24)],
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                        )
                        .frame(height: 2.5)
                }

                TransportArtworkView(mode: mode, width: 48, height: 24, flipped: false)
                    .offset(y: -4)
            }
            .frame(height: 26)

            Text(duration)
                .font(AppFont.micro.monospacedDigit())
                .foregroundStyle(AppColor.textSecondary)
                .lineLimit(1)
        }
        .frame(width: fixedWidth)
        .frame(maxWidth: fixedWidth == nil ? .infinity : nil)
        .padding(.horizontal, 2)
        .padding(.bottom, 12)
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
