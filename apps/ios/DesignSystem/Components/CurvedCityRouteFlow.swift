import SwiftUI

/// Each row contains whole legs. The last arrival is the next row's departure.
public struct CurvedCityRouteFlow: View {
    private let route: RoutePresentation
    private var planNodes: [PlanNode] { route.nodes }
    @Environment(\.dynamicTypeSize) private var typeSize

    public init(planNodes: [PlanNode], legs: [PlanLeg]) {
        route = RoutePresentation(nodes: planNodes, legs: legs)
    }

    init(route: RoutePresentation) {
        self.route = route
    }

    private func subtitle(_ node: PlanNode) -> String {
        switch node.role {
        case "ORIGIN": return "出发"
        case "RETURN": return "返程"
        default: return node.stayNights > 0 ? "\(node.stayNights)晚" : "途经"
        }
    }

    public var body: some View {
        VStack(spacing: AppSpacing.md) {
            if planNodes.count == 1 {
                city(at: 0, compact: false)
            }
            ForEach(route.rowStarts, id: \.self) { start in
                if start > 0 { Divider() }
                if start + 2 < planNodes.count {
                    if typeSize.isAccessibilitySize {
                        separateRows(start)
                    } else {
                        ViewThatFits(in: .horizontal) {
                            row(start, count: 2)
                            separateRows(start)
                        }
                    }
                } else {
                    row(start, count: 1)
                }
            }
        }
        .frame(maxWidth: .infinity)
    }

    private func separateRows(_ start: Int) -> some View {
        VStack(spacing: AppSpacing.md) {
            row(start, count: 1)
            Divider()
            row(start + 1, count: 1)
        }
    }

    private func row(_ start: Int, count: Int) -> some View {
        HStack(alignment: .routeAxis, spacing: 0) {
            city(at: start, compact: count == 2)
            ForEach(start..<(start + count), id: \.self) { index in
                connector(route.segments[index])
                city(at: index + 1, compact: count == 2)
            }
        }
        .backgroundPreferenceValue(RoutePins.self) { pins in
            GeometryReader { proxy in
                let points = pins.map { proxy[$0] }
                Path { path in
                    for (i, pair) in zip(points, points.dropFirst()).enumerated() {
                        let (a, b) = pair
                        let dx = (b.x - a.x) / 3
                        let offset: CGFloat = i.isMultiple(of: 2) ? -10 : 10
                        path.move(to: a)
                        path.addCurve(to: b,
                                      control1: CGPoint(x: a.x + dx, y: a.y + offset),
                                      control2: CGPoint(x: b.x - dx, y: b.y - offset))
                    }
                }
                .stroke(AppColor.primary.opacity(0.38), style: StrokeStyle(lineWidth: 2, lineCap: .round, dash: [5, 4]))
            }
            .allowsHitTesting(false)
        }
        .accessibilityElement(children: .combine)
    }

    private func city(at index: Int, compact: Bool) -> some View {
        let node = planNodes[index]
        let color = node.role == "ORIGIN" ? AppColor.primary :
            (node.role == "RETURN" ? AppColor.onLavenderContainer : AppColor.secondary)
        return VStack(spacing: AppSpacing.xs) {
            Text(node.name)
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(AppColor.textPrimary)
                .multilineTextAlignment(.center)
                .fixedSize(horizontal: compact, vertical: true)
                .frame(minHeight: 24)
            Circle()
                .fill(color)
                .frame(width: 11, height: 11)
                .overlay(Circle().stroke(AppColor.surfaceCard, lineWidth: 2))
                .padding(4)
                .background(color.opacity(0.14), in: Circle())
                .alignmentGuide(.routeAxis) { $0[VerticalAlignment.center] }
                .anchorPreference(key: RoutePins.self, value: .center) { [$0] }
            Text(subtitle(node)).font(AppFont.labelSm).foregroundStyle(color)
        }
        .frame(minWidth: compact ? 48 : 0, maxWidth: .infinity)
        .accessibilityElement(children: .combine)
    }

    private func connector(_ leg: PlanLeg?) -> some View {
        let style = TransportModeVisual.from(leg?.mode ?? "")
        return VStack(spacing: AppSpacing.xs) {
            HStack(spacing: AppSpacing.xs) {
                Image(systemName: style.symbol).accessibilityHidden(true)
                Text(style.label)
            }
            .font(AppFont.labelSm)
            .padding(.horizontal, AppSpacing.sm)
            .frame(minHeight: 24)
            .background(style.color.opacity(0.09), in: Capsule())
            Image(systemName: "arrow.right.circle.fill")
                .font(.system(size: 17, weight: .semibold))
                .background(AppColor.surfaceCard, in: Circle())
                .frame(height: 19)
                .alignmentGuide(.routeAxis) { $0[VerticalAlignment.center] }
                .accessibilityHidden(true)
            Text(RouteDuration.label(leg?.durationMinutes) ?? "—")
                .font(AppFont.caption.monospacedDigit())
                .foregroundStyle(AppColor.textSecondary)
        }
        .foregroundStyle(style.color)
        .fixedSize()
        .padding(.horizontal, AppSpacing.xs)
        .accessibilityElement(children: .combine)
    }
}

private extension VerticalAlignment {
    struct RouteAxis: AlignmentID {
        static func defaultValue(in context: ViewDimensions) -> CGFloat { context[VerticalAlignment.center] }
    }
    static let routeAxis = VerticalAlignment(RouteAxis.self)
}

private struct RoutePins: PreferenceKey {
    static let defaultValue: [Anchor<CGPoint>] = []
    static func reduce(value: inout [Anchor<CGPoint>], nextValue: () -> [Anchor<CGPoint>]) {
        value.append(contentsOf: nextValue())
    }
}
