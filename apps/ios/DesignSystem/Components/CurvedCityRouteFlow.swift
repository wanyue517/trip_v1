import SwiftUI

/// Serpentine City Route Flow matching `03_AI对话及推荐方案`, `04_旅行方案列表`,
/// `07_路线详情_城市与交通`, and `14_多城市蛇形折返路线`.
/// - Up to 3 cities per row; odd rows flow right-to-left with horizontally flipped 3D transport PNGs.
/// - Natural semicircular U-turn curve connects adjacent rows and ALWAYS displays cross-row mode + duration.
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

    private func stayColors(_ node: PlanNode) -> (fg: Color, bg: Color) {
        switch node.role {
        case "ORIGIN":
            return (AppColor.onPrimaryContainer, AppColor.primaryContainer)
        case "RETURN":
            return (AppColor.onPrimaryContainer, AppColor.primaryContainer)
        default:
            return (AppColor.onSecondaryContainer, AppColor.secondaryContainer)
        }
    }

    private func cityIcon(for name: String, role: String) -> (symbol: String, color: Color, bg: Color) {
        if name.contains("成都") { return ("pawprint.fill", Color(hex: 0x0F172A), Color(hex: 0xECFDF5)) }
        if name.contains("重庆") { return ("building.2.fill", Color(hex: 0x3B82F6), Color(hex: 0xEFF6FF)) }
        if name.contains("西安") || name.contains("北京") || name.contains("南京") || name.contains("洛阳") || name.contains("平遥") {
            return ("building.columns.fill", Color(hex: 0xB45309), Color(hex: 0xF8FAFC))
        }
        if name.contains("海") || name.contains("三亚") || name.contains("青岛") || name.contains("威海") || name.contains("厦门") || name.contains("大连") {
            return ("water.waves", Color(hex: 0x0284C7), Color(hex: 0xF0F9FF))
        }
        if name.contains("桂林") || name.contains("汉中") || name.contains("大理") || name.contains("丽江") {
            return ("mountain.2.fill", Color(hex: 0x0D9488), Color(hex: 0xECFDF5))
        }
        if role == "ORIGIN" { return ("location.fill", AppColor.primary, AppColor.primaryContainer) }
        return ("mappin.circle.fill", AppColor.secondary, AppColor.secondaryContainer)
    }

    private var rows: [[Int]] {
        guard !planNodes.isEmpty else { return [] }
        let chunkSize = 3
        var result: [[Int]] = []
        var idx = 0
        while idx < planNodes.count {
            let end = min(idx + chunkSize, planNodes.count)
            result.append(Array(idx..<end))
            idx = end
        }
        return result
    }

    public var body: some View {
        VStack(spacing: 0) {
            ForEach(Array(rows.enumerated()), id: \.offset) { rowIdx, indices in
                let isReversed = rowIdx % 2 == 1
                let displayIndices = isReversed ? Array(indices.reversed()) : indices

                serpentineRow(displayIndices: displayIndices, isReversed: isReversed)

                // If there is a next row, draw the natural U-turn bridge WITH transport mode & duration
                if rowIdx + 1 < rows.count, let lastOfRow = indices.last {
                    let crossLeg = lastOfRow < route.segments.count ? route.segments[lastOfRow] : nil
                    let alignRight = !isReversed // row 0 ends on right -> U-turn on right; row 1 ends on left -> U-turn on left
                    crossRowBridge(leg: crossLeg, onRight: alignRight)
                }
            }
        }
        .frame(maxWidth: .infinity)
    }

    @ViewBuilder
    private func serpentineRow(displayIndices: [Int], isReversed: Bool) -> some View {
        HStack(alignment: .center, spacing: 0) {
            ForEach(Array(displayIndices.enumerated()), id: \.element) { pos, nodeIndex in
                cityTile(at: nodeIndex)

                if pos + 1 < displayIndices.count {
                    let nextNodeIndex = displayIndices[pos + 1]
                    let segIndex = min(nodeIndex, nextNodeIndex)
                    let leg = segIndex < route.segments.count ? route.segments[segIndex] : nil
                    legTrack(leg: leg, flipped: isReversed)
                }
            }
        }
    }

    private func cityTile(at index: Int) -> some View {
        let node = planNodes[index]
        let icon = cityIcon(for: node.name, role: node.role)
        let badge = stayColors(node)

        return VStack(spacing: 6) {
            VStack(spacing: 4) {
                Image(systemName: icon.symbol)
                    .font(AppFont.cardTitle)
                    .foregroundStyle(icon.color)
                    .frame(height: 20)
                Text(node.name)
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
            }
            .frame(minWidth: 58, maxWidth: 68)
            .padding(.vertical, 9)
            .padding(.horizontal, 6)
            .background(icon.bg)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

            Text(stayLabel(node))
                .font(AppFont.micro)
                .foregroundStyle(badge.fg)
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(badge.bg)
                .clipShape(Capsule())
        }
        .accessibilityElement(children: .combine)
    }

    private func legTrack(leg: PlanLeg?, flipped: Bool) -> some View {
        let mode = leg?.mode ?? "HSR"
        let isFlight = mode.uppercased().contains("FLIGHT") || mode.uppercased().contains("AIR")
        let duration = RouteDuration.label(leg?.durationMinutes) ?? TransportModeVisual.from(mode).label

        return VStack(spacing: 5) {
            ZStack {
                // Horizontal track line
                if isFlight {
                    LineShape()
                        .stroke(AppColor.primary.opacity(0.42), style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [5, 4]))
                        .frame(height: 2)
                } else {
                    Capsule()
                        .fill(
                            LinearGradient(
                                colors: [AppColor.primary.opacity(0.28), AppColor.skyBlue.opacity(0.55), AppColor.primary.opacity(0.28)],
                                startPoint: .leading,
                                endPoint: .trailing
                            )
                        )
                        .frame(height: 3)
                }

                TransportArtworkView(mode: mode, width: 54, height: 26, flipped: flipped)
                    .offset(y: -4)
            }
            .frame(height: 28)

            Text(duration)
                .font(AppFont.micro.monospacedDigit())
                .foregroundStyle(AppColor.textSecondary)
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(AppColor.bgSoft)
                .clipShape(Capsule())
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 2)
        .padding(.bottom, 16)
    }

    private func crossRowBridge(leg: PlanLeg?, onRight: Bool) -> some View {
        let mode = leg?.mode ?? "HSR"
        let visual = TransportModeVisual.from(mode)
        let duration = RouteDuration.label(leg?.durationMinutes)

        return HStack {
            if onRight { Spacer() }

            HStack(spacing: 6) {
                if !onRight {
                    UturnArcShape(onRight: false)
                        .stroke(AppColor.skyBlue.opacity(0.55), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                        .frame(width: 24, height: 34)
                }

                HStack(spacing: 5) {
                    TransportArtworkView(mode: mode, width: 32, height: 18, flipped: !onRight)
                    Text(!duration.nullOrEmpty ? "\(visual.label) \(duration!)" : visual.label)
                        .font(AppFont.micro.monospacedDigit())
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                }
                .padding(.horizontal, 10)
                .padding(.vertical, 5)
                .background(AppColor.bgSoft)
                .clipShape(Capsule())

                if onRight {
                    UturnArcShape(onRight: true)
                        .stroke(AppColor.skyBlue.opacity(0.55), style: StrokeStyle(lineWidth: 3, lineCap: .round))
                        .frame(width: 24, height: 34)
                }
            }
            .padding(.horizontal, 18)

            if !onRight { Spacer() }
        }
        .padding(.vertical, 2)
    }
}

private extension Optional where Wrapped == String {
    var nullOrEmpty: Bool {
        guard let self else { return true }
        return self.isEmpty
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

private struct UturnArcShape: Shape {
    let onRight: Bool
    func path(in rect: CGRect) -> Path {
        var p = Path()
        if onRight {
            p.move(to: CGPoint(x: 2, y: 2))
            p.addCurve(
                to: CGPoint(x: 2, y: rect.height - 2),
                control1: CGPoint(x: rect.width, y: 2),
                control2: CGPoint(x: rect.width, y: rect.height - 2)
            )
        } else {
            p.move(to: CGPoint(x: rect.width - 2, y: 2))
            p.addCurve(
                to: CGPoint(x: rect.width - 2, y: rect.height - 2),
                control1: CGPoint(x: 0, y: 2),
                control2: CGPoint(x: 0, y: rect.height - 2)
            )
        }
        return p
    }
}
