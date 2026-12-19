import SwiftUI
import UIKit

// MARK: - Ticket Stub Card (Flighty-style functional boarding pass card)
public struct TicketStubCard<TopContent: View, BottomContent: View>: View {
    private let topContent: TopContent
    private let bottomContent: BottomContent

    public init(
        @ViewBuilder top: () -> TopContent,
        @ViewBuilder bottom: () -> BottomContent
    ) {
        self.topContent = top()
        self.bottomContent = bottom()
    }

    public var body: some View {
        VStack(spacing: 0) {
            topContent
                .padding(.horizontal, 16)
                .padding(.top, 16)
                .padding(.bottom, 14)

            // Perforation line with left/right semicircular ticket notches
            ZStack {
                TicketDashedLine()
                    .stroke(AppColor.borderSubtle, style: StrokeStyle(lineWidth: 1, dash: [5, 4]))
                    .frame(height: 1)
                    .padding(.horizontal, 14)

                HStack {
                    Circle()
                        .fill(AppColor.bgPage)
                        .frame(width: 16, height: 16)
                        .overlay(
                            Circle()
                                .stroke(AppColor.borderSubtle.opacity(0.85), lineWidth: 0.75)
                        )
                        .offset(x: -8)
                    Spacer()
                    Circle()
                        .fill(AppColor.bgPage)
                        .frame(width: 16, height: 16)
                        .overlay(
                            Circle()
                                .stroke(AppColor.borderSubtle.opacity(0.85), lineWidth: 0.75)
                        )
                        .offset(x: 8)
                }
            }
            .frame(height: 16)

            bottomContent
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, 14)
        }
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                .stroke(AppColor.borderSubtle.opacity(0.85), lineWidth: 0.75)
        )
        .shadow(color: AppColor.textPrimary.opacity(0.045), radius: 10, x: 0, y: 4)
    }
}

private struct TicketDashedLine: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.midY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        return path
    }
}

// MARK: - Route Timeline Rail (continuous vertical thread with semantic node dots)
public enum RouteNodeStyle {
    case origin
    case destination
    case recommended
    case spot
    case food
    case rest

    var color: Color {
        switch self {
        case .origin: return AppColor.textSecondary
        case .destination, .spot: return AppColor.primary
        case .recommended, .rest: return AppColor.secondary
        case .food: return AppColor.sunlightOrange
        }
    }

    var icon: String {
        switch self {
        case .origin: return "circle.inset.filled"
        case .destination: return "mappin.circle.fill"
        case .recommended: return "sparkles"
        case .spot: return "camera.fill"
        case .food: return "fork.knife"
        case .rest: return "cup.and.saucer.fill"
        }
    }
}

public struct RouteTimelineRow<Content: View>: View {
    let style: RouteNodeStyle
    let isFirst: Bool
    let isLast: Bool
    let dashedBelow: Bool
    let content: Content

    public init(
        style: RouteNodeStyle,
        isFirst: Bool,
        isLast: Bool,
        dashedBelow: Bool = false,
        @ViewBuilder content: () -> Content
    ) {
        self.style = style
        self.isFirst = isFirst
        self.isLast = isLast
        self.dashedBelow = dashedBelow
        self.content = content()
    }

    public var body: some View {
        HStack(alignment: .top, spacing: 12) {
            VStack(spacing: 0) {
                Rectangle()
                    .fill(isFirst ? Color.clear : AppColor.borderSubtle)
                    .frame(width: 2, height: 14)

                ZStack {
                    Circle()
                        .fill(style.color.opacity(0.14))
                        .frame(width: 26, height: 26)
                    Image(systemName: style.icon)
                        .font(.system(size: 11, weight: .bold))
                        .foregroundStyle(style.color)
                }

                if !isLast {
                    if dashedBelow {
                        VerticalDashedLine()
                            .stroke(AppColor.borderSubtle, style: StrokeStyle(lineWidth: 2, dash: [4, 3]))
                            .frame(width: 2)
                            .frame(maxHeight: .infinity)
                    } else {
                        Rectangle()
                            .fill(AppColor.borderSubtle)
                            .frame(width: 2)
                            .frame(maxHeight: .infinity)
                    }
                }
            }
            .frame(width: 26)

            content
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(.bottom, isLast ? 0 : 12)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

private struct VerticalDashedLine: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.midX, y: rect.minY))
        path.addLine(to: CGPoint(x: rect.midX, y: rect.maxY))
        return path
    }
}

// MARK: - Passport Stamp Badge (for Footprints visited cities)
public struct PassportStampBadge: View {
    let cityName: String
    let count: Int
    let tiltDegrees: Double

    public init(cityName: String, count: Int, tiltDegrees: Double = -5) {
        self.cityName = cityName
        self.count = count
        self.tiltDegrees = tiltDegrees
    }

    public var body: some View {
        VStack(spacing: 3) {
            Image(systemName: "checkmark.seal.fill")
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(AppColor.secondary)
            Text(cityName)
                .font(.system(size: 15, weight: .bold, design: .rounded))
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
            Text("\(count)次")
                .font(.system(size: 10.5, weight: .semibold, design: .rounded))
                .foregroundStyle(AppColor.secondary)
        }
        .frame(width: 82, height: 82)
        .background(AppColor.secondaryContainer.opacity(0.45))
        .clipShape(Circle())
        .overlay(
            Circle()
                .stroke(AppColor.secondary.opacity(0.55), style: StrokeStyle(lineWidth: 1.5, dash: [4, 2]))
                .padding(3)
        )
        .overlay(
            Circle()
                .stroke(AppColor.secondary.opacity(0.35), lineWidth: 1)
        )
        .rotationEffect(.degrees(tiltDegrees))
    }
}

// MARK: - Pulsing Live Status Dot
public struct PulsingStatusDot: View {
    let color: Color
    @State private var isPulsing = false

    public init(color: Color = AppColor.success) {
        self.color = color
    }

    public var body: some View {
        ZStack {
            Circle()
                .fill(color.opacity(0.28))
                .frame(width: 14, height: 14)
                .scaleEffect(isPulsing ? 1.45 : 0.85)
                .opacity(isPulsing ? 0.0 : 0.8)
                .animation(.easeOut(duration: 1.5).repeatForever(autoreverses: false), value: isPulsing)

            Circle()
                .fill(color)
                .frame(width: 7, height: 7)
        }
        .onAppear { isPulsing = true }
    }
}

// MARK: - Subtle Geometric Flight Arc Ornament
public struct FlightArcDecoration: View {
    let tint: Color

    public init(tint: Color = AppColor.primary) {
        self.tint = tint
    }

    public var body: some View {
        GeometryReader { geo in
            let w = geo.size.width
            let h = geo.size.height
            ZStack {
                Path { path in
                    path.move(to: CGPoint(x: w * 0.05, y: h * 0.82))
                    path.addQuadCurve(
                        to: CGPoint(x: w * 0.92, y: h * 0.24),
                        control: CGPoint(x: w * 0.45, y: -h * 0.12)
                    )
                }
                .stroke(tint.opacity(0.14), style: StrokeStyle(lineWidth: 1.5, dash: [5, 5]))

                Image(systemName: "airplane")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(tint.opacity(0.26))
                    .rotationEffect(.degrees(-22))
                    .position(x: w * 0.88, y: h * 0.27)
            }
        }
        .allowsHitTesting(false)
    }
}

// MARK: - Wrapping FlowLayout (chips wrap as whole units, never splitting text inside a chip)
public struct FlowLayout: Layout {
    public var spacing: CGFloat
    public var lineSpacing: CGFloat

    public init(spacing: CGFloat = 8, lineSpacing: CGFloat = 8) {
        self.spacing = spacing
        self.lineSpacing = lineSpacing
    }

    public func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxWidth = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > 0 && x + size.width > maxWidth {
                x = 0
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
        return CGSize(width: maxWidth.isFinite ? maxWidth : x, height: y + rowHeight)
    }

    public func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        var x = bounds.minX
        var y = bounds.minY
        var rowHeight: CGFloat = 0

        for subview in subviews {
            let size = subview.sizeThatFits(.unspecified)
            if x > bounds.minX && x + size.width > bounds.maxX {
                x = bounds.minX
                y += rowHeight + lineSpacing
                rowHeight = 0
            }
            subview.place(at: CGPoint(x: x, y: y), proposal: ProposedViewSize(size))
            x += size.width + spacing
            rowHeight = max(rowHeight, size.height)
        }
    }
}

// MARK: - Reserved Custom Icon Slot (replaces generic colored-circle SF Symbols; drop in custom asset by name later)
public struct CustomIconSlot: View {
    let assetName: String
    let fallbackSymbol: String

    public init(assetName: String, fallbackSymbol: String) {
        self.assetName = assetName
        self.fallbackSymbol = fallbackSymbol
    }

    public var body: some View {
        Group {
            if UIImage(named: assetName, in: .appAssets, with: nil) != nil {
                Image(assetName, bundle: .appAssets)
                    .resizable()
                    .scaledToFit()
            } else {
                Image(systemName: fallbackSymbol)
                    .font(.system(size: 18, weight: .medium))
                    .foregroundStyle(AppColor.textPrimary)
            }
        }
        .frame(width: 24, height: 24)
    }
}

// MARK: - Transport Mode Visual System (Unique Arrow Connectors & Badges)
public struct TransportModeVisual {
    public let label: String
    public let symbol: String
    public let color: Color
    public let isDashed: Bool

    public static func from(_ mode: String) -> TransportModeVisual {
        switch mode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() {
        case "HSR":
            return .init(label: "高铁", symbol: "train.side.front.car", color: AppColor.primary, isDashed: false)
        case "RAIL":
            return .init(label: "铁路", symbol: "train.side.front.car", color: AppColor.primary, isDashed: false)
        case "FLIGHT":
            return .init(label: "飞机", symbol: "airplane", color: AppColor.onLavenderContainer, isDashed: true)
        case "TRAIN", "SLEEPER":
            return .init(label: "火车", symbol: "tram.fill", color: AppColor.warning, isDashed: true)
        case "BUS", "COACH":
            return .init(label: "大巴", symbol: "bus.fill", color: AppColor.orange, isDashed: false)
        case "DRIVE", "CAR":
            return .init(label: "自驾", symbol: "car.fill", color: AppColor.secondary, isDashed: false)
        case "CHARTER", "CARPOOL":
            return .init(label: "包车/拼车", symbol: "car.2.fill", color: AppColor.secondary, isDashed: false)
        case "FERRY", "SHIP", "CRUISE":
            return .init(label: "轮渡", symbol: "ferry.fill", color: AppColor.primary, isDashed: true)
        case "INTERCITY", "METRO", "SUBWAY":
            return .init(label: "城际/地铁", symbol: "tram.fill.tunnel", color: AppColor.primary, isDashed: false)
        default:
            return .init(label: "待定", symbol: "questionmark.circle", color: AppColor.textSecondary, isDashed: true)
        }
    }
}

public struct TransportConnectorArrow: View {
    public let mode: String

    public init(mode: String) {
        self.mode = mode
    }

    public var body: some View {
        let style = TransportModeVisual.from(mode)
        HStack(spacing: 2) {
            Rectangle()
                .fill(style.color.opacity(0.45))
                .frame(width: 7, height: 1.5)
            Image(systemName: style.symbol)
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(style.color)
            Image(systemName: "chevron.right")
                .font(.system(size: 8, weight: .bold))
                .foregroundStyle(style.color.opacity(0.75))
        }
        .padding(.horizontal, 4)
        .padding(.vertical, 2)
        .background(style.color.opacity(0.1))
        .clipShape(Capsule())
    }
}

public struct TransportModeBadge: View {
    public let mode: String

    public init(mode: String) {
        self.mode = mode
    }

    public var body: some View {
        let style = TransportModeVisual.from(mode)
        HStack(spacing: 4) {
            Image(systemName: style.symbol)
                .font(.system(size: 11, weight: .semibold))
            Text(style.label)
                .font(AppFont.labelSm)
                .lineLimit(1)
        }
        .fixedSize(horizontal: true, vertical: false)
        .foregroundStyle(style.color)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(style.color.opacity(0.12))
        .clipShape(Capsule())
    }
}

// MARK: - Route Topology Badge (LOOP vs OUT_AND_BACK vs OPEN_JAW)
public struct RouteTopologyBadge: View {
    public let topology: String?
    public let label: String?

    public init(topology: String?, label: String? = nil) {
        self.topology = topology
        self.label = label
    }

    public var body: some View {
        let code = (topology ?? "OUT_AND_BACK").uppercased()
        let (icon, text, fg, bg): (String, String, Color, Color) = {
            switch code {
            case "LOOP":
                return ("arrow.triangle.2.circlepath", label ?? "闭环环线", AppColor.secondary, AppColor.secondaryContainer)
            case "OPEN_JAW":
                return ("arrow.right", label ?? "单程顺游", AppColor.onLavenderContainer, AppColor.lavenderContainer)
            default:
                return ("arrow.left.arrow.right", label ?? "直达往返", AppColor.primary, AppColor.primaryContainer)
            }
        }()
        HStack(spacing: 4) {
            Image(systemName: icon)
                .font(.system(size: 11, weight: .semibold))
            Text(text)
                .font(AppFont.labelSm)
                .lineLimit(1)
        }
        .fixedSize(horizontal: true, vertical: false)
        .foregroundStyle(fg)
        .padding(.horizontal, 10)
        .padding(.vertical, 5)
        .background(bg)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
    }
}

// MARK: - Trip Theme Atmosphere Header (V2.0 Light Roaming)
public struct TripThemeBanner: View {
    public let themeName: String?
    public let illustrationUrl: String?
    public let colorHex: String?

    public init(themeName: String?, illustrationUrl: String? = nil, colorHex: String? = nil) {
        self.themeName = themeName
        self.illustrationUrl = illustrationUrl
        self.colorHex = colorHex
    }

    public var body: some View {
        if let name = themeName, !name.isEmpty {
            let accent = Color.fromHexString(colorHex, fallback: AppColor.primary)
            HStack(spacing: 8) {
                if let urlStr = illustrationUrl, let url = URL(string: urlStr) {
                    AsyncImage(url: url) { phase in
                        if let img = phase.image {
                            img.resizable().scaledToFill()
                        } else {
                            Image(systemName: "sparkles")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(accent)
                        }
                    }
                    .frame(width: 24, height: 24)
                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                } else {
                    Image(systemName: "leaf.fill")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(accent)
                }
                Text(name)
                    .font(AppFont.labelSm)
                    .lineLimit(1)
                    .foregroundStyle(accent)
            }
            .fixedSize(horizontal: true, vertical: false)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(accent.opacity(0.11))
            .clipShape(Capsule())
        }
    }
}
