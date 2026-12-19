import CoreLocation
import MapKit
import SwiftUI
import UIKit

// MARK: - CoreGraphics Amap-Style Continuous Directional Chevron Route Renderer

public enum DirectionalRouteStyleKind: Equatable, Sendable {
    case cityRoad
    case cityDashed
    case highway
    case rail
    case flight
    case ferry
}

/// Pure value-type style descriptor associated with a plain `MKPolyline` via `ObjectIdentifier`.
public struct RouteOverlayStyle {
    public let styleKind: DirectionalRouteStyleKind
    public let ribbonColor: UIColor
    public let casingColor: UIColor
    /// Screen-space perpendicular lane offset (points, right-hand side of travel direction).
    /// Non-zero for round-trip corridors so outbound & return render as crisp parallel twin lanes without overlapping.
    public let laneOffsetPts: CGFloat

    public init(
        styleKind: DirectionalRouteStyleKind,
        ribbonColor: UIColor,
        casingColor: UIColor,
        laneOffsetPts: CGFloat = 0
    ) {
        self.styleKind = styleKind
        self.ribbonColor = ribbonColor
        self.casingColor = casingColor
        self.laneOffsetPts = laneOffsetPts
    }
}

private func isValidCoordinate(_ c: CLLocationCoordinate2D) -> Bool {
    c.latitude.isFinite
        && c.longitude.isFinite
        && abs(c.latitude) <= 90.0
        && abs(c.longitude) <= 180.0
}

private func sanitizeRegion(_ region: MKCoordinateRegion) -> MKCoordinateRegion? {
    guard isValidCoordinate(region.center),
          region.span.latitudeDelta.isFinite,
          region.span.longitudeDelta.isFinite,
          region.span.latitudeDelta > 0,
          region.span.longitudeDelta > 0 else {
        return nil
    }
    let clampedLat = min(85.0, max(-85.0, region.center.latitude))
    let clampedLng = min(180.0, max(-180.0, region.center.longitude))
    let latDelta = min(120.0, max(0.004, region.span.latitudeDelta))
    let lngDelta = min(160.0, max(0.004, region.span.longitudeDelta))
    return MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: clampedLat, longitude: clampedLng),
        span: MKCoordinateSpan(latitudeDelta: latDelta, longitudeDelta: lngDelta)
    )
}

/// High-performance `MKOverlayRenderer` (subclasses `MKOverlayRenderer` directly—NOT `MKPolylineRenderer`—
/// so `super.init(overlay:)` calls the true `NS_DESIGNATED_INITIALIZER` with zero Obj-C dynamic init traps,
/// and MapKit always runs our CoreGraphics `draw(_:zoomScale:in:)` for crisp Amap-style chevrons on iOS 17–27).
public final class ChevronRouteOverlayRenderer: MKOverlayRenderer {
    private let routePolyline: MKPolyline?
    private let routeStyle: DirectionalRouteStyleKind
    private let laneOffsetPts: CGFloat
    private let ribbonCGColor: CGColor
    private let casingCGColor: CGColor
    private let flightGlowCGColor: CGColor
    private let flightChevronCGColor: CGColor
    private let dashedChevronCGColor: CGColor
    private let whiteChevronCGColor: CGColor

    public init(polyline: MKPolyline, style: RouteOverlayStyle) {
        self.routePolyline = polyline
        self.routeStyle = style.styleKind
        self.laneOffsetPts = style.laneOffsetPts
        self.ribbonCGColor = style.ribbonColor.cgColor
        self.casingCGColor = style.casingColor.cgColor
        self.flightGlowCGColor = style.ribbonColor.withAlphaComponent(0.18).cgColor
        self.flightChevronCGColor = style.ribbonColor.withAlphaComponent(0.90).cgColor
        self.dashedChevronCGColor = style.ribbonColor.withAlphaComponent(0.92).cgColor
        self.whiteChevronCGColor = UIColor.white.withAlphaComponent(0.96).cgColor
        super.init(overlay: polyline)
    }

    public override init(overlay: any MKOverlay) {
        let fallbackRibbon = UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
        let fallbackCasing = UIColor(red: 0.02, green: 0.48, blue: 0.34, alpha: 1.0)
        self.routePolyline = overlay as? MKPolyline
        self.routeStyle = .cityRoad
        self.laneOffsetPts = 0
        self.ribbonCGColor = fallbackRibbon.cgColor
        self.casingCGColor = fallbackCasing.cgColor
        self.flightGlowCGColor = fallbackRibbon.withAlphaComponent(0.18).cgColor
        self.flightChevronCGColor = fallbackRibbon.withAlphaComponent(0.90).cgColor
        self.dashedChevronCGColor = fallbackRibbon.withAlphaComponent(0.92).cgColor
        self.whiteChevronCGColor = UIColor.white.withAlphaComponent(0.96).cgColor
        super.init(overlay: overlay)
    }

    public override func draw(_ mapRect: MKMapRect, zoomScale: MKZoomScale, in context: CGContext) {
        guard let polyline = routePolyline else { return }
        let count = polyline.pointCount
        guard count >= 2, zoomScale.isFinite, zoomScale > 1e-7 else { return }

        let invScale = 1.0 / zoomScale
        guard invScale.isFinite else { return }

        let rawPoints = polyline.points()
        var basePoints: [CGPoint] = []
        basePoints.reserveCapacity(count)
        for i in 0..<count {
            let pt = self.point(for: rawPoints[i])
            if pt.x.isFinite && pt.y.isFinite {
                basePoints.append(pt)
            }
        }
        guard basePoints.count >= 2 else { return }

        let cgPoints: [CGPoint] = (laneOffsetPts != 0)
            ? applyTwinLaneOffset(to: basePoints, offset: laneOffsetPts * invScale)
            : basePoints

        let mainPath = CGMutablePath()
        mainPath.move(to: cgPoints[0])
        for i in 1..<cgPoints.count {
            mainPath.addLine(to: cgPoints[i])
        }

        context.saveGState()

        switch routeStyle {
        case .cityRoad, .highway, .rail:
            let isTwinLane = laneOffsetPts != 0
            let outerW: CGFloat = (routeStyle == .cityRoad ? 11.0 : (isTwinLane ? 7.6 : 9.4)) * invScale
            let innerW: CGFloat = (routeStyle == .cityRoad ? 7.8 : (isTwinLane ? 5.4 : 6.6)) * invScale

            // 1. Contrasting outer border casing
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.setLineWidth(outerW)
            context.setStrokeColor(casingCGColor)
            context.addPath(mainPath)
            context.strokePath()

            // 2. Vibrant route ribbon
            context.setLineWidth(innerW)
            context.setStrokeColor(ribbonCGColor)
            context.addPath(mainPath)
            context.strokePath()

            // 3. Continuous Amap-style white forward chevrons along the ribbon
            let spacing: CGFloat = (routeStyle == .cityRoad ? 22.0 : 25.0) * invScale
            let armLen: CGFloat = (routeStyle == .cityRoad ? 3.2 : 2.7) * invScale
            let wingHalf: CGFloat = (routeStyle == .cityRoad ? 2.6 : 2.2) * invScale
            let chevronLineW: CGFloat = (routeStyle == .cityRoad ? 1.85 : 1.55) * invScale
            let margin: CGFloat = 14.0 * invScale

            drawChevrons(
                along: cgPoints,
                in: context,
                spacing: spacing,
                armLen: armLen,
                wingHalf: wingHalf,
                lineWidth: chevronLineW,
                endMargin: margin,
                color: whiteChevronCGColor
            )

        case .flight:
            // 1. Soft sky-blue glow halo
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.setLineWidth(5.2 * invScale)
            context.setStrokeColor(flightGlowCGColor)
            context.addPath(mainPath)
            context.strokePath()

            // 2. Thin crisp dashed great-circle arc
            context.setLineWidth(2.3 * invScale)
            context.setLineDash(phase: 0, lengths: [6.0 * invScale, 5.0 * invScale])
            context.setStrokeColor(ribbonCGColor)
            context.addPath(mainPath)
            context.strokePath()

            // 3. Subtle forward chevrons along the flight arc
            context.setLineDash(phase: 0, lengths: [])
            drawChevrons(
                along: cgPoints,
                in: context,
                spacing: 46.0 * invScale,
                armLen: 3.4 * invScale,
                wingHalf: 2.8 * invScale,
                lineWidth: 1.7 * invScale,
                endMargin: 22.0 * invScale,
                color: flightChevronCGColor
            )

        case .ferry, .cityDashed:
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.setLineWidth(3.6 * invScale)
            context.setLineDash(phase: 0, lengths: [7.0 * invScale, 5.0 * invScale])
            context.setStrokeColor(ribbonCGColor)
            context.addPath(mainPath)
            context.strokePath()

            context.setLineDash(phase: 0, lengths: [])
            drawChevrons(
                along: cgPoints,
                in: context,
                spacing: 32.0 * invScale,
                armLen: 3.0 * invScale,
                wingHalf: 2.5 * invScale,
                lineWidth: 1.65 * invScale,
                endMargin: 16.0 * invScale,
                color: dashedChevronCGColor
            )
        }

        context.restoreGState()
    }

    private func drawChevrons(
        along points: [CGPoint],
        in context: CGContext,
        spacing: CGFloat,
        armLen: CGFloat,
        wingHalf: CGFloat,
        lineWidth: CGFloat,
        endMargin: CGFloat,
        color: CGColor
    ) {
        guard points.count >= 2, spacing.isFinite, spacing > 1e-4 else { return }

        var totalLength: CGFloat = 0
        for i in 0..<(points.count - 1) {
            totalLength += hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
        }
        guard totalLength.isFinite, totalLength > endMargin * 2.0 else { return }

        let effectiveSpacing = max(spacing, (totalLength - endMargin * 2.0) / 400.0)
        let chevronPath = CGMutablePath()
        var traveled: CGFloat = 0
        var nextTrigger: CGFloat = max(endMargin, effectiveSpacing * 0.65)
        let maxTrigger = totalLength - endMargin
        var drawnCount = 0

        for i in 0..<(points.count - 1) {
            if drawnCount >= 450 { break }
            let p0 = points[i]
            let p1 = points[i + 1]
            let dx = p1.x - p0.x
            let dy = p1.y - p0.y
            let segLen = hypot(dx, dy)
            guard segLen.isFinite, segLen > 1e-4 else { continue }

            let tx = dx / segLen
            let ty = dy / segLen
            let nx = -ty
            let ny = tx

            while nextTrigger <= traveled + segLen && nextTrigger <= maxTrigger && drawnCount < 450 {
                let localDist = nextTrigger - traveled
                let cx = p0.x + tx * localDist
                let cy = p0.y + ty * localDist

                let tipX = cx + tx * (armLen * 0.55)
                let tipY = cy + ty * (armLen * 0.55)
                let baseX = cx - tx * (armLen * 0.65)
                let baseY = cy - ty * (armLen * 0.65)

                let leftPt = CGPoint(x: baseX + nx * wingHalf, y: baseY + ny * wingHalf)
                let tipPt = CGPoint(x: tipX, y: tipY)
                let rightPt = CGPoint(x: baseX - nx * wingHalf, y: baseY - ny * wingHalf)

                chevronPath.move(to: leftPt)
                chevronPath.addLine(to: tipPt)
                chevronPath.addLine(to: rightPt)

                nextTrigger += effectiveSpacing
                drawnCount += 1
            }
            traveled += segLen
        }

        guard drawnCount > 0 else { return }
        context.setLineCap(.round)
        context.setLineJoin(.round)
        context.setLineWidth(lineWidth)
        context.setStrokeColor(color)
        context.addPath(chevronPath)
        context.strokePath()
    }

    /// Shifts polyline vertices smoothly onto a parallel right-hand lane (`+offset`) with tapered entry/exit
    /// so overlapping outbound & return corridors render cleanly side-by-side without covering each other.
    private func applyTwinLaneOffset(to pts: [CGPoint], offset: CGFloat) -> [CGPoint] {
        let n = pts.count
        guard n >= 2, offset.isFinite else { return pts }

        var cumDist: [CGFloat] = Array(repeating: 0, count: n)
        for i in 1..<n {
            cumDist[i] = cumDist[i - 1] + hypot(pts[i].x - pts[i - 1].x, pts[i].y - pts[i - 1].y)
        }
        let total = cumDist[n - 1]
        guard total > 1e-4 else { return pts }

        let taperDist = total * 0.12
        var result: [CGPoint] = []
        result.reserveCapacity(n)

        for i in 0..<n {
            if i == 0 || i == n - 1 {
                result.append(pts[i])
                continue
            }
            let d = cumDist[i]
            let rampIn = taperDist > 0 ? min(1.0, d / taperDist) : 1.0
            let rampOut = taperDist > 0 ? min(1.0, (total - d) / taperDist) : 1.0
            let taper = sin(min(rampIn, rampOut) * (.pi / 2.0))

            let prev = pts[i - 1]
            let curr = pts[i]
            let next = pts[i + 1]
            let dx1 = curr.x - prev.x
            let dy1 = curr.y - prev.y
            let len1 = hypot(dx1, dy1)
            let dx2 = next.x - curr.x
            let dy2 = next.y - curr.y
            let len2 = hypot(dx2, dy2)

            var nx: CGFloat = 0
            var ny: CGFloat = 0
            if len1 > 1e-4 && len2 > 1e-4 {
                // Right-hand normal of each segment in screen space (Y-down): (-dy, dx)
                let n1x = -dy1 / len1
                let n1y = dx1 / len1
                let n2x = -dy2 / len2
                let n2y = dx2 / len2
                let avgX = n1x + n2x
                let avgY = n1y + n2y
                let avgLen = hypot(avgX, avgY)
                if avgLen > 1e-3 {
                    nx = avgX / avgLen
                    ny = avgY / avgLen
                } else {
                    nx = n1x
                    ny = n1y
                }
            } else if len1 > 1e-4 {
                nx = -dy1 / len1
                ny = dx1 / len1
            } else if len2 > 1e-4 {
                nx = -dy2 / len2
                ny = dx2 / len2
            }

            let shift = offset * taper
            result.append(CGPoint(x: curr.x + nx * shift, y: curr.y + ny * shift))
        }
        return result
    }
}

// MARK: - Crisp Retina Image-Based Pin Factory (Zero Auto Layout Inside MKMapView)

enum RoutePinImageFactory {
    /// Renders an opaque white floating city callout pill ABOVE the colored coordinate dot,
    /// cleanly masking any underlying Apple Maps basemap city label so names never double-overlap.
    static func renderCityDotImage(
        title: String,
        subtitle: String?,
        dotColor: UIColor,
        isHighlighted: Bool
    ) -> UIImage {
        let dotSize: CGFloat = isHighlighted ? 12 : 11
        let titleFont = UIFont.systemFont(ofSize: 11.5, weight: .bold)
        let subFont = UIFont.systemFont(ofSize: 9.0, weight: .medium)
        let titleColor = UIColor(red: 0.10, green: 0.14, blue: 0.22, alpha: 1)
        let subColor = UIColor(red: 0.42, green: 0.48, blue: 0.56, alpha: 1)

        let titleSize = (title as NSString).size(withAttributes: [.font: titleFont])
        let subText = (subtitle ?? "").isEmpty ? nil : subtitle
        let subSize = (subText as NSString?)?.size(withAttributes: [.font: subFont]) ?? .zero

        let pillPadH: CGFloat = 9
        let pillPadV: CGFloat = 4
        let textBlockW = min(108, max(titleSize.width, subSize.width))
        let pillW = textBlockW + pillPadH * 2
        let pillH = titleSize.height + (subText != nil ? (1 + subSize.height) : 0) + pillPadV * 2
        let gap: CGFloat = 4
        let shadowPad: CGFloat = 5
        let width = max(dotSize + shadowPad * 2, pillW + shadowPad * 2)
        let height = shadowPad + pillH + gap + dotSize + shadowPad

        let renderer = UIGraphicsImageRenderer(size: CGSize(width: ceil(width), height: ceil(height)))
        return renderer.image { ctx in
            let cg = ctx.cgContext

            // 1. Opaque crisp white pill floating above the dot (completely masks basemap text underneath)
            let pillRect = CGRect(x: (width - pillW) / 2, y: shadowPad, width: pillW, height: pillH)
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 2), blur: 5, color: UIColor.black.withAlphaComponent(0.16).cgColor)
            UIColor.white.setFill()
            UIBezierPath(roundedRect: pillRect, cornerRadius: pillH / 2).fill()
            cg.restoreGState()

            dotColor.withAlphaComponent(0.28).setStroke()
            let pillBorder = UIBezierPath(roundedRect: pillRect, cornerRadius: pillH / 2)
            pillBorder.lineWidth = 1.0
            pillBorder.stroke()

            let para = NSMutableParagraphStyle()
            para.alignment = .center
            para.lineBreakMode = .byTruncatingTail

            let tRect = CGRect(x: pillRect.minX + pillPadH, y: pillRect.minY + pillPadV, width: textBlockW, height: titleSize.height)
            (title as NSString).draw(in: tRect, withAttributes: [
                .font: titleFont,
                .foregroundColor: titleColor,
                .paragraphStyle: para
            ])

            if let subText {
                let sRect = CGRect(x: pillRect.minX + pillPadH, y: tRect.maxY + 1, width: textBlockW, height: subSize.height)
                (subText as NSString).draw(in: sRect, withAttributes: [
                    .font: subFont,
                    .foregroundColor: subColor,
                    .paragraphStyle: para
                ])
            }

            // 2. Coordinate anchor dot at bottom center
            let dotRect = CGRect(x: (width - dotSize) / 2, y: pillRect.maxY + gap, width: dotSize, height: dotSize)
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 1.5), blur: 3, color: UIColor.black.withAlphaComponent(0.26).cgColor)
            UIColor.white.setFill()
            UIBezierPath(ovalIn: dotRect).fill()
            cg.restoreGState()

            dotColor.setFill()
            UIBezierPath(ovalIn: dotRect.insetBy(dx: 2.1, dy: 2.1)).fill()
        }
    }

    static func renderSpotPinImage(
        title: String,
        status: String,
        isStartPoint: Bool = false
    ) -> UIImage {
        let circleSize: CGFloat = isStartPoint ? 28 : 24
        let badgeColor: UIColor
        let symbolName: String
        if isStartPoint {
            badgeColor = UIColor(red: 0.06, green: 0.65, blue: 0.46, alpha: 1.0)
            symbolName = "house.fill"
        } else if status == "VISITED" {
            badgeColor = UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
            symbolName = "checkmark"
        } else if status == "SKIPPED" || status == "POSTPONED" {
            badgeColor = UIColor(red: 0.62, green: 0.67, blue: 0.74, alpha: 1.0)
            symbolName = "mappin"
        } else {
            badgeColor = UIColor(red: 0.15, green: 0.45, blue: 0.92, alpha: 1.0)
            symbolName = "mappin"
        }

        let titleFont = UIFont.systemFont(ofSize: 10.5, weight: .bold)
        let titleColor = (status == "SKIPPED" || status == "POSTPONED")
            ? UIColor(red: 0.48, green: 0.54, blue: 0.62, alpha: 1)
            : UIColor(red: 0.10, green: 0.14, blue: 0.20, alpha: 1)

        let rawTitleSize = (title as NSString).size(withAttributes: [.font: titleFont])
        let textW = min(108, rawTitleSize.width)
        let pillW = textW + 12
        let pillH = rawTitleSize.height + 5
        let pad: CGFloat = 5
        let width = max(circleSize + pad * 2, pillW + pad * 2)
        let height = pad + circleSize + 4 + pillH + pad

        let renderer = UIGraphicsImageRenderer(size: CGSize(width: ceil(width), height: ceil(height)))
        return renderer.image { ctx in
            let cg = ctx.cgContext

            let circleRect = CGRect(x: (width - circleSize) / 2, y: pad, width: circleSize, height: circleSize)
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 2), blur: 4, color: UIColor.black.withAlphaComponent(0.24).cgColor)
            UIColor.white.setFill()
            UIBezierPath(ovalIn: circleRect).fill()
            cg.restoreGState()

            badgeColor.setFill()
            UIBezierPath(ovalIn: circleRect.insetBy(dx: 2.2, dy: 2.2)).fill()

            let iconCfg = UIImage.SymbolConfiguration(pointSize: isStartPoint ? 11.5 : 10, weight: .bold)
            if let sym = UIImage(systemName: symbolName, withConfiguration: iconCfg)?.withTintColor(.white, renderingMode: .alwaysOriginal) {
                let s = sym.size
                let symRect = CGRect(
                    x: circleRect.midX - s.width / 2,
                    y: circleRect.midY - s.height / 2,
                    width: s.width,
                    height: s.height
                )
                sym.draw(in: symRect)
            }

            // Crisp rounded title pill
            let pillRect = CGRect(x: (width - pillW) / 2, y: circleRect.maxY + 4, width: pillW, height: pillH)
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 3, color: UIColor.black.withAlphaComponent(0.14).cgColor)
            UIColor.white.withAlphaComponent(0.95).setFill()
            UIBezierPath(roundedRect: pillRect, cornerRadius: 7).fill()
            cg.restoreGState()

            let para = NSMutableParagraphStyle()
            para.alignment = .center
            para.lineBreakMode = .byTruncatingTail
            let tRect = CGRect(x: pillRect.minX + 6, y: pillRect.minY + 2.5, width: textW, height: rawTitleSize.height)
            (title as NSString).draw(in: tRect, withAttributes: [
                .font: titleFont,
                .foregroundColor: titleColor,
                .paragraphStyle: para
            ])
        }
    }

    static func renderCatalogDotImage(title: String) -> UIImage {
        let dotSize: CGFloat = 11
        let font = UIFont.systemFont(ofSize: 9.5, weight: .semibold)
        let textColor = UIColor(red: 0.28, green: 0.34, blue: 0.42, alpha: 0.92)
        let rawSize = (title as NSString).size(withAttributes: [.font: font])
        let textW = min(84, rawSize.width)
        let pad: CGFloat = 4
        let width = max(dotSize + pad * 2, textW + pad * 2)
        let height = pad + dotSize + 2 + rawSize.height + pad

        let renderer = UIGraphicsImageRenderer(size: CGSize(width: ceil(width), height: ceil(height)))
        return renderer.image { ctx in
            let cg = ctx.cgContext
            let dotRect = CGRect(x: (width - dotSize) / 2, y: pad, width: dotSize, height: dotSize)
            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 1), blur: 2, color: UIColor.black.withAlphaComponent(0.20).cgColor)
            UIColor.white.setFill()
            UIBezierPath(ovalIn: dotRect).fill()
            cg.restoreGState()

            UIColor(red: 0.96, green: 0.58, blue: 0.18, alpha: 0.95).setFill()
            UIBezierPath(ovalIn: dotRect.insetBy(dx: 1.7, dy: 1.7)).fill()

            let tRect = CGRect(x: (width - textW) / 2, y: dotRect.maxY + 2, width: textW, height: rawSize.height)
            drawHaloText(title, in: tRect, font: font, color: textColor)
        }
    }

    static func renderModeBadgeImage(
        symbol: String,
        bgColor: UIColor,
        rotationDegrees: Double = 0,
        size: CGFloat = 24
    ) -> UIImage {
        let pad: CGFloat = 4
        let total = size + pad * 2
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: total, height: total))
        return renderer.image { ctx in
            let cg = ctx.cgContext
            let circleRect = CGRect(x: pad, y: pad, width: size, height: size)

            cg.saveGState()
            cg.setShadow(offset: CGSize(width: 0, height: 1.5), blur: 3.5, color: UIColor.black.withAlphaComponent(0.24).cgColor)
            UIColor.white.setFill()
            UIBezierPath(ovalIn: circleRect).fill()
            cg.restoreGState()

            bgColor.setFill()
            UIBezierPath(ovalIn: circleRect.insetBy(dx: 1.8, dy: 1.8)).fill()

            let iconCfg = UIImage.SymbolConfiguration(pointSize: size * 0.46, weight: .bold)
            if let sym = UIImage(systemName: symbol, withConfiguration: iconCfg)?.withTintColor(.white, renderingMode: .alwaysOriginal) {
                cg.saveGState()
                cg.translateBy(x: circleRect.midX, y: circleRect.midY)
                if rotationDegrees.isFinite && rotationDegrees != 0 {
                    cg.rotate(by: CGFloat(rotationDegrees * .pi / 180.0))
                }
                let s = sym.size
                sym.draw(in: CGRect(x: -s.width / 2, y: -s.height / 2, width: s.width, height: s.height))
                cg.restoreGState()
            }
        }
    }

    private static func drawHaloText(_ text: String, in rect: CGRect, font: UIFont, color: UIColor) {
        let para = NSMutableParagraphStyle()
        para.alignment = .center
        para.lineBreakMode = .byTruncatingTail
        let ns = text as NSString
        ns.draw(in: rect, withAttributes: [
            .font: font,
            .strokeColor: UIColor.white,
            .strokeWidth: -3.2,
            .foregroundColor: color,
            .paragraphStyle: para
        ])
        ns.draw(in: rect, withAttributes: [
            .font: font,
            .foregroundColor: color,
            .paragraphStyle: para
        ])
    }
}

// MARK: - City Guide MKMapView (Full-Screen Interactive Map with Amap-Style Accelerating Chevron Ribbons)

public final class CityMapPinAnnotation: NSObject, MKAnnotation {
    public enum Kind {
        case startPoint(name: String)
        case routeSpot(item: PlanItem)
        case catalogSpot(spot: CityCatalogSpot)
    }

    @objc public dynamic var coordinate: CLLocationCoordinate2D
    public let kind: Kind
    public let pinId: String

    public init(id: String, coordinate: CLLocationCoordinate2D, kind: Kind) {
        self.pinId = id
        self.coordinate = coordinate
        self.kind = kind
        super.init()
    }
}

public struct CityGuideMKMapView: UIViewRepresentable {
    public let roadSegments: [CachedRoadSegment]
    public let startPoint: CityStartPoint?
    public let routeSpots: [PlanItem]
    public let catalogSpots: [CityCatalogSpot]
    public let targetRegion: MKCoordinateRegion?
    public let regionRequestId: Int
    public let onTapStartPoint: () -> Void
    public let onSelectPlanItem: (PlanItem) -> Void
    public let onSelectCatalogSpot: (CityCatalogSpot) -> Void

    public func makeCoordinator() -> Coordinator {
        Coordinator(parent: self)
    }

    public func makeUIView(context: Context) -> MKMapView {
        let mapView = MKMapView(frame: .zero)
        mapView.delegate = context.coordinator
        mapView.showsUserLocation = true
        mapView.showsCompass = true
        mapView.showsScale = false
        let config = MKStandardMapConfiguration(elevationStyle: .flat)
        config.pointOfInterestFilter = .excludingAll
        mapView.preferredConfiguration = config
        return mapView
    }

    public func updateUIView(_ mapView: MKMapView, context: Context) {
        context.coordinator.parent = self

        let polySig = roadSegments.map { "\($0.id):\($0.coordinates.count):\($0.isRoadSnapped)" }.joined(separator: "|")
        if context.coordinator.lastPolylineSignature != polySig {
            context.coordinator.lastPolylineSignature = polySig
            mapView.removeOverlays(mapView.overlays)
            context.coordinator.overlayStyles.removeAll()

            let emeraldRibbon = UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
            let emeraldCasing = UIColor(red: 0.02, green: 0.48, blue: 0.34, alpha: 1.0)
            let dashedBlue = UIColor(red: 0.15, green: 0.45, blue: 0.92, alpha: 0.85)

            for seg in roadSegments {
                var validCoords = seg.coordinates.filter(isValidCoordinate)
                guard validCoords.count >= 2 else { continue }
                let poly = MKPolyline(coordinates: &validCoords, count: validCoords.count)
                let style = RouteOverlayStyle(
                    styleKind: seg.isRoadSnapped ? .cityRoad : .cityDashed,
                    ribbonColor: seg.isRoadSnapped ? emeraldRibbon : dashedBlue,
                    casingColor: emeraldCasing
                )
                context.coordinator.overlayStyles[ObjectIdentifier(poly)] = style
                mapView.addOverlay(poly, level: .aboveRoads)
            }
        }

        let spSig = startPoint.map { "\($0.name):\($0.latitude ?? 0),\($0.longitude ?? 0)" } ?? ""
        let routeSig = routeSpots.map { "\($0.itemId):\($0.normalizedStatus):\($0.latitude ?? 0),\($0.longitude ?? 0)" }.joined(separator: ";")
        let catSig = catalogSpots.map { "\($0.poiId):\($0.latitude ?? 0),\($0.longitude ?? 0)" }.joined(separator: ";")
        let annSig = "\(spSig)|\(routeSig)|\(catSig)"

        if context.coordinator.lastAnnotationSignature != annSig {
            context.coordinator.lastAnnotationSignature = annSig
            let existing = mapView.annotations.filter { !($0 is MKUserLocation) }
            mapView.removeAnnotations(existing)

            var next: [CityMapPinAnnotation] = []
            for spot in catalogSpots {
                if let lat = spot.latitude, let lng = spot.longitude {
                    let coord = CLLocationCoordinate2D(latitude: lat, longitude: lng)
                    if isValidCoordinate(coord) {
                        next.append(CityMapPinAnnotation(
                            id: "cat_\(spot.poiId)",
                            coordinate: coord,
                            kind: .catalogSpot(spot: spot)
                        ))
                    }
                }
            }
            if let sp = startPoint, let lat = sp.latitude, let lng = sp.longitude {
                let coord = CLLocationCoordinate2D(latitude: lat, longitude: lng)
                if isValidCoordinate(coord) {
                    next.append(CityMapPinAnnotation(
                        id: "sp_\(sp.name)",
                        coordinate: coord,
                        kind: .startPoint(name: sp.name)
                    ))
                }
            }
            for item in routeSpots {
                if let lat = item.latitude, let lng = item.longitude {
                    let coord = CLLocationCoordinate2D(latitude: lat, longitude: lng)
                    if isValidCoordinate(coord) {
                        next.append(CityMapPinAnnotation(
                            id: "spot_\(item.itemId)",
                            coordinate: coord,
                            kind: .routeSpot(item: item)
                        ))
                    }
                }
            }
            mapView.addAnnotations(next)
        }

        if let rawRegion = targetRegion,
           context.coordinator.lastRegionRequestId != regionRequestId,
           let safeRegion = sanitizeRegion(rawRegion) {
            context.coordinator.lastRegionRequestId = regionRequestId
            let animated = context.coordinator.hasInitializedCamera
            context.coordinator.hasInitializedCamera = true
            mapView.setRegion(safeRegion, animated: animated)
        }
    }

    public final class Coordinator: NSObject, MKMapViewDelegate {
        var parent: CityGuideMKMapView
        var overlayStyles: [ObjectIdentifier: RouteOverlayStyle] = [:]
        var lastPolylineSignature = ""
        var lastAnnotationSignature = ""
        var lastRegionRequestId = -1
        var hasInitializedCamera = false

        init(parent: CityGuideMKMapView) {
            self.parent = parent
            super.init()
        }

        public func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let poly = overlay as? MKPolyline,
               let style = overlayStyles[ObjectIdentifier(poly)] {
                return ChevronRouteOverlayRenderer(polyline: poly, style: style)
            }
            return MKOverlayRenderer(overlay: overlay)
        }

        public func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            guard let pin = annotation as? CityMapPinAnnotation else { return nil }
            let reuseId = "CityPinView"
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: reuseId)
                ?? MKAnnotationView(annotation: pin, reuseIdentifier: reuseId)
            view.annotation = pin
            view.canShowCallout = false

            let img: UIImage
            switch pin.kind {
            case .startPoint(let name):
                img = RoutePinImageFactory.renderSpotPinImage(title: name, status: "START", isStartPoint: true)
                view.zPriority = .max
                view.displayPriority = .required
            case .routeSpot(let item):
                img = RoutePinImageFactory.renderSpotPinImage(title: item.title, status: item.normalizedStatus)
                view.zPriority = MKAnnotationViewZPriority(rawValue: 850)
                view.displayPriority = .required
            case .catalogSpot(let spot):
                img = RoutePinImageFactory.renderCatalogDotImage(title: spot.title)
                view.zPriority = .min
                view.displayPriority = .defaultLow
            }

            view.image = img
            view.centerOffset = CGPoint(x: 0, y: img.size.height * 0.22)
            return view
        }

        public func mapView(_ mapView: MKMapView, didSelect view: MKAnnotationView) {
            guard let pin = view.annotation as? CityMapPinAnnotation else { return }
            mapView.deselectAnnotation(pin, animated: false)
            switch pin.kind {
            case .startPoint:
                parent.onTapStartPoint()
            case .routeSpot(let item):
                parent.onSelectPlanItem(item)
            case .catalogSpot(let spot):
                parent.onSelectCatalogSpot(spot)
            }
        }
    }
}

// MARK: - Intercity MKMapView (UnifiedRouteMapView Backend with Amap-Style Chevrons + Flight Arc)

public final class IntercityMapAnnotation: NSObject, MKAnnotation {
    public enum Kind {
        case stop(UnifiedMapStop)
        case modeBadge(symbol: String, color: UIColor, rotationDegrees: Double, size: CGFloat)
    }

    @objc public dynamic var coordinate: CLLocationCoordinate2D
    public let kind: Kind

    public init(coordinate: CLLocationCoordinate2D, kind: Kind) {
        self.coordinate = coordinate
        self.kind = kind
        super.init()
    }
}

public struct IntercityMKMapView: UIViewRepresentable {
    public let stops: [UnifiedMapStop]
    public let segments: [UnifiedMapSegment]
    public let trajectories: [String: IntercityTrajectory]
    public let isInteractive: Bool

    public func makeCoordinator() -> Coordinator {
        Coordinator()
    }

    public func makeUIView(context: Context) -> MKMapView {
        let mapView = MKMapView(frame: .zero)
        mapView.delegate = context.coordinator
        mapView.isScrollEnabled = isInteractive
        mapView.isZoomEnabled = isInteractive
        mapView.isRotateEnabled = false
        mapView.isPitchEnabled = false
        let config = MKStandardMapConfiguration(elevationStyle: .flat, emphasisStyle: .muted)
        config.pointOfInterestFilter = .excludingAll
        mapView.preferredConfiguration = config
        return mapView
    }

    public func updateUIView(_ mapView: MKMapView, context: Context) {
        mapView.isScrollEnabled = isInteractive
        mapView.isZoomEnabled = isInteractive

        // 1. Mount deduplicated city stop pins ONCE per stop set (never flicker when polylines finish resolving!)
        let stopsKey = stops.map { "\($0.id):\($0.title):\($0.latitude),\($0.longitude)" }.joined(separator: "|")
        if context.coordinator.lastStopsSignature != stopsKey {
            context.coordinator.lastStopsSignature = stopsKey
            let existingStops = mapView.annotations.compactMap { $0 as? IntercityMapAnnotation }.filter {
                if case .stop = $0.kind { return true }
                return false
            }
            mapView.removeAnnotations(existingStops)

            var uniqueStops: [UnifiedMapStop] = []
            for stop in stops {
                let coord = CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude)
                guard isValidCoordinate(coord) && (stop.latitude != 0 || stop.longitude != 0) else { continue }
                let normTitle = stop.title.trimmingCharacters(in: .whitespacesAndNewlines)
                if let existingIdx = uniqueStops.firstIndex(where: { existing in
                    existing.title.trimmingCharacters(in: .whitespacesAndNewlines) == normTitle
                        || (abs(existing.latitude - stop.latitude) < 0.01 && abs(existing.longitude - stop.longitude) < 0.01)
                }) {
                    if stop.isHighlighted && !uniqueStops[existingIdx].isHighlighted {
                        uniqueStops[existingIdx] = stop
                    }
                } else {
                    uniqueStops.append(stop)
                }
            }
            let stopAnns = uniqueStops.map { stop in
                IntercityMapAnnotation(
                    coordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude),
                    kind: .stop(stop)
                )
            }
            mapView.addAnnotations(stopAnns)

            if let region = Self.fittedRegion(for: uniqueStops), let safe = sanitizeRegion(region) {
                mapView.setRegion(safe, animated: false)
            }
        }

        // 2. Render ONLY resolved trajectories atomically (zero placeholder->real road jumping!)
        let resolvedList: [(UnifiedMapSegment, IntercityTrajectory)] = segments.compactMap { seg in
            guard isValidCoordinate(seg.start), isValidCoordinate(seg.end),
                  let traj = trajectories[seg.id] else { return nil }
            return (seg, traj)
        }

        let polySig = resolvedList.map { "\($0.0.id):\($0.1.coordinates.count):\($0.1.isRoadSnapped):\($0.0.mode):\($0.0.isReturnArc)" }.joined(separator: "|")
        if context.coordinator.lastPolylineSignature != polySig {
            context.coordinator.lastPolylineSignature = polySig
            mapView.removeOverlays(mapView.overlays)
            context.coordinator.overlayStyles.removeAll()

            let existingBadges = mapView.annotations.compactMap { $0 as? IntercityMapAnnotation }.filter {
                if case .modeBadge = $0.kind { return true }
                return false
            }
            mapView.removeAnnotations(existingBadges)

            var badgeAnns: [IntercityMapAnnotation] = []
            for (idx, pair) in resolvedList.enumerated() {
                let (seg, traj) = pair
                var validCoords = traj.coordinates.filter(isValidCoordinate)
                guard validCoords.count >= 2 else { continue }

                // Detect opposing ground leg pair (A->B and B->A) so BOTH render cleanly as side-by-side parallel twin lanes!
                let isGround = (traj.kind != .flight && traj.kind != .ferry)
                let hasOppositeGroundLeg = isGround && resolvedList.contains { otherSeg, otherTraj in
                    otherSeg.id != seg.id
                        && otherTraj.kind != .flight && otherTraj.kind != .ferry
                        && abs(otherSeg.start.latitude - seg.end.latitude) < 0.05
                        && abs(otherSeg.start.longitude - seg.end.longitude) < 0.05
                        && abs(otherSeg.end.latitude - seg.start.latitude) < 0.05
                        && abs(otherSeg.end.longitude - seg.start.longitude) < 0.05
                }
                let isSecondOfPair = hasOppositeGroundLeg && (seg.isReturnArc || idx > 0)
                let (styleKind, ribbon, casing) = palette(for: seg, kind: traj.kind, isReturnTwinLane: isSecondOfPair)
                let laneOffset: CGFloat = hasOppositeGroundLeg ? 4.2 : 0.0

                let poly = MKPolyline(coordinates: &validCoords, count: validCoords.count)
                context.coordinator.overlayStyles[ObjectIdentifier(poly)] = RouteOverlayStyle(
                    styleKind: styleKind,
                    ribbonColor: ribbon,
                    casingColor: casing,
                    laneOffsetPts: laneOffset
                )
                mapView.addOverlay(poly, level: .aboveRoads)

                // Stagger mode badge positions on twin lanes (38% vs 62%) so outbound & return badges never overlap
                let badgeCoord: CLLocationCoordinate2D = {
                    if hasOppositeGroundLeg && validCoords.count >= 4 {
                        let frac = isSecondOfPair ? 0.62 : 0.38
                        let targetIdx = min(validCoords.count - 1, max(0, Int(Double(validCoords.count - 1) * frac)))
                        return validCoords[targetIdx]
                    }
                    return traj.midpoint
                }()

                if isValidCoordinate(badgeCoord) {
                    switch traj.kind {
                    case .flight:
                        badgeAnns.append(IntercityMapAnnotation(
                            coordinate: badgeCoord,
                            kind: .modeBadge(symbol: "airplane", color: ribbon, rotationDegrees: traj.midBearingDegrees - 90, size: 26)
                        ))
                    case .ferry:
                        badgeAnns.append(IntercityMapAnnotation(
                            coordinate: badgeCoord,
                            kind: .modeBadge(symbol: "ferry.fill", color: ribbon, rotationDegrees: 0, size: 24)
                        ))
                    default:
                        let visual = TransportModeVisual.from(seg.mode)
                        badgeAnns.append(IntercityMapAnnotation(
                            coordinate: badgeCoord,
                            kind: .modeBadge(symbol: visual.symbol, color: ribbon, rotationDegrees: 0, size: 21)
                        ))
                    }
                }
            }
            mapView.addAnnotations(badgeAnns)
        }
    }

    private func palette(for seg: UnifiedMapSegment, kind: IntercityTrajectoryKind, isReturnTwinLane: Bool = false) -> (DirectionalRouteStyleKind, UIColor, UIColor) {
        let mode = seg.mode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        switch kind {
        case .flight:
            return (.flight, UIColor(red: 0.14, green: 0.60, blue: 0.94, alpha: 1.0), UIColor.white)
        case .ferry:
            return (.ferry, UIColor(red: 0.05, green: 0.65, blue: 0.91, alpha: 1.0), UIColor.white)
        case .drive:
            if isReturnTwinLane {
                return (.highway, UIColor(red: 0.05, green: 0.58, blue: 0.62, alpha: 1.0), UIColor(red: 0.02, green: 0.36, blue: 0.40, alpha: 1.0))
            }
            return (.highway, UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0), UIColor(red: 0.02, green: 0.48, blue: 0.34, alpha: 1.0))
        case .bus:
            return (.highway, UIColor(red: 0.96, green: 0.51, blue: 0.14, alpha: 1.0), UIColor(red: 0.72, green: 0.34, blue: 0.06, alpha: 1.0))
        case .rail:
            if mode == "TRAIN" || mode == "SLEEPER" {
                if isReturnTwinLane {
                    return (.rail, UIColor(red: 0.93, green: 0.66, blue: 0.16, alpha: 1.0), UIColor(red: 0.62, green: 0.40, blue: 0.06, alpha: 1.0))
                }
                return (.rail, UIColor(red: 0.85, green: 0.52, blue: 0.08, alpha: 1.0), UIColor(red: 0.56, green: 0.32, blue: 0.04, alpha: 1.0))
            }
            if isReturnTwinLane {
                return (.rail, UIColor(red: 0.14, green: 0.64, blue: 0.92, alpha: 1.0), UIColor(red: 0.07, green: 0.40, blue: 0.64, alpha: 1.0))
            }
            return (.rail, UIColor(red: 0.18, green: 0.46, blue: 0.92, alpha: 1.0), UIColor(red: 0.10, green: 0.28, blue: 0.64, alpha: 1.0))
        }
    }

    private static func fittedRegion(for stops: [UnifiedMapStop]) -> MKCoordinateRegion? {
        let valid = stops.filter {
            isValidCoordinate(CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude))
                && ($0.latitude != 0 || $0.longitude != 0)
        }
        guard !valid.isEmpty else { return nil }
        if valid.count == 1, let only = valid.first {
            return MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: only.latitude, longitude: only.longitude),
                span: MKCoordinateSpan(latitudeDelta: 0.45, longitudeDelta: 0.45)
            )
        }
        let lats = valid.map(\.latitude)
        let lngs = valid.map(\.longitude)
        let minLat = lats.min() ?? 0
        let maxLat = lats.max() ?? 0
        let minLng = lngs.min() ?? 0
        let maxLng = lngs.max() ?? 0
        let center = CLLocationCoordinate2D(latitude: (minLat + maxLat) / 2.0, longitude: (minLng + maxLng) / 2.0)
        let latSpan = max((maxLat - minLat) * 1.55, 0.35)
        let lngSpan = max((maxLng - minLng) * 1.55, 0.35)
        return MKCoordinateRegion(
            center: center,
            span: MKCoordinateSpan(latitudeDelta: min(latSpan, 60), longitudeDelta: min(lngSpan, 60))
        )
    }

    public final class Coordinator: NSObject, MKMapViewDelegate {
        var overlayStyles: [ObjectIdentifier: RouteOverlayStyle] = [:]
        var lastPolylineSignature = ""
        var lastStopsSignature = ""

        public override init() {
            super.init()
        }

        public func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let poly = overlay as? MKPolyline,
               let style = overlayStyles[ObjectIdentifier(poly)] {
                return ChevronRouteOverlayRenderer(polyline: poly, style: style)
            }
            return MKOverlayRenderer(overlay: overlay)
        }

        public func mapView(_ mapView: MKMapView, viewFor annotation: MKAnnotation) -> MKAnnotationView? {
            guard let ann = annotation as? IntercityMapAnnotation else { return nil }
            let reuseId = "IntercityPinView"
            let view = mapView.dequeueReusableAnnotationView(withIdentifier: reuseId)
                ?? MKAnnotationView(annotation: ann, reuseIdentifier: reuseId)
            view.annotation = ann
            view.canShowCallout = false

            switch ann.kind {
            case .stop(let stop):
                let dotColor = stop.isHighlighted
                    ? UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
                    : UIColor(red: 0.18, green: 0.46, blue: 0.92, alpha: 1.0)
                let img = RoutePinImageFactory.renderCityDotImage(
                    title: stop.title,
                    subtitle: stop.subtitle,
                    dotColor: dotColor,
                    isHighlighted: stop.isHighlighted
                )
                view.image = img
                // Anchor coordinate dead-on the bottom dot so the opaque white pill floats cleanly ABOVE basemap city labels
                view.centerOffset = CGPoint(x: 0, y: -(img.size.height / 2.0 - 11.0))
                view.zPriority = .max
                view.displayPriority = .required

            case .modeBadge(let symbol, let color, let rotation, let size):
                let img = RoutePinImageFactory.renderModeBadgeImage(
                    symbol: symbol,
                    bgColor: color,
                    rotationDegrees: rotation,
                    size: size
                )
                view.image = img
                view.centerOffset = .zero
                view.zPriority = MKAnnotationViewZPriority(rawValue: 700)
                view.displayPriority = .required
            }

            return view
        }
    }
}
