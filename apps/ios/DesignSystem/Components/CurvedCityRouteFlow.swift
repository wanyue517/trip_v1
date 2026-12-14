import SwiftUI

/// V2.1 Mandatory Curved CityRouteFlow (`LAYOUT_GUIDE.md` Rule 3, S03 / S04 / S22).
/// Renders cubic Bezier dashed arcs (#A8C9E6, 2pt, dash [5,4], alternating +-10pt control points)
/// connecting colored circular stops (r = 5.5pt) with city names above and role/nights below.
/// Automatically chunks into clean rows when > 4 cities so no mandatory city is ever truncated.
public struct CurvedCityRouteFlow: View {
    public struct NodeItem: Identifiable, Sendable {
        public let id: String
        public let name: String
        public let subtitle: String
        public let role: String

        public init(id: String, name: String, subtitle: String, role: String) {
            self.id = id
            self.name = name
            self.subtitle = subtitle
            self.role = role
        }
    }

    public let nodes: [NodeItem]

    public init(nodes: [NodeItem]) {
        self.nodes = nodes
    }

    public init(planNodes: [PlanNode]) {
        self.nodes = planNodes.map { node in
            let sub: String
            if node.role == "ORIGIN" {
                sub = "出发"
            } else if node.role == "RETURN" {
                sub = "返程"
            } else if node.stayNights > 0 {
                sub = "\(node.stayNights)晚"
            } else {
                sub = "途经"
            }
            return NodeItem(id: node.id, name: node.name, subtitle: sub, role: node.role)
        }
    }

    private var rows: [[(offset: Int, element: NodeItem)]] {
        let indexed = Array(nodes.enumerated())
        guard indexed.count > 4 else { return [indexed] }
        return stride(from: 0, to: indexed.count, by: 4).map { start in
            Array(indexed[start..<min(start + 4, indexed.count)])
        }
    }

    private func dotColor(for globalIndex: Int, role: String) -> Color {
        if role == "ORIGIN" { return Color(hex: 0x3478F6) }
        if role == "RETURN" { return Color(hex: 0x7251C2) }
        let palette: [Color] = [
            Color(hex: 0x28A48F),
            Color(hex: 0xE59C57),
            Color(hex: 0x9B79DB),
            Color(hex: 0x3478F6)
        ]
        return palette[max(0, globalIndex - 1) % palette.count]
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            ForEach(Array(rows.enumerated()), id: \.offset) { _, row in
                curvedRow(row)
            }
        }
    }

    private func curvedRow(_ row: [(offset: Int, element: NodeItem)]) -> some View {
        let count = row.count
        return ZStack {
            // Exact V2.1 cubic Bezier dashed curve between adjacent node centers
            if count >= 2 {
                Canvas { ctx, size in
                    let step = size.width / CGFloat(count)
                    let y = size.height * 0.5
                    var path = Path()
                    for i in 0..<(count - 1) {
                        let x0 = step * (CGFloat(i) + 0.5)
                        let x1 = step * (CGFloat(i + 1) + 0.5)
                        let d = x1 - x0
                        let sign: CGFloat = (i % 2 == 0) ? -1.0 : 1.0
                        if i == 0 {
                            path.move(to: CGPoint(x: x0, y: y))
                        }
                        path.addCurve(
                            to: CGPoint(x: x1, y: y),
                            control1: CGPoint(x: x0 + d / 3.0, y: y + 10.0 * sign),
                            control2: CGPoint(x: x0 + 2.0 * d / 3.0, y: y - 10.0 * sign)
                        )
                    }
                    ctx.stroke(
                        path,
                        with: .color(Color(hex: 0xA8C9E6)),
                        style: StrokeStyle(lineWidth: 2.0, lineCap: .round, dash: [5, 4])
                    )
                }
                .frame(height: 62)
            }

            HStack(spacing: 0) {
                ForEach(row, id: \.element.id) { globalIndex, item in
                    VStack(spacing: 6) {
                        Text(item.name)
                            .font(.system(size: 14, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)

                        Circle()
                            .fill(dotColor(for: globalIndex, role: item.role))
                            .frame(width: 11, height: 11)
                            .overlay(Circle().stroke(Color.white, lineWidth: 2))

                        Text(item.subtitle)
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity)
                }
            }
            .frame(height: 62)
        }
    }
}
