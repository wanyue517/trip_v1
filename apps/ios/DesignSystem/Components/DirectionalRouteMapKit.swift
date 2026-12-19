import CoreLocation
import MapKit
import SwiftUI
import UIKit

// MARK: - CoreGraphics Amap-Style Continuous Directional Chevron Route Renderer

public enum DirectionalRouteStyleKind: Equatable {
    case cityRoad
    case cityDashed
    case highway
    case rail
    case flight
    case ferry
}

public final class DirectionalRoutePolyline: MKPolyline {
    public var styleKind: DirectionalRouteStyleKind = .cityRoad
    public var ribbonColor: UIColor = UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
    public var casingColor: UIColor = UIColor(red: 0.02, green: 0.47, blue: 0.34, alpha: 1.0)

    public static func make(
        coordinates: [CLLocationCoordinate2D],
        styleKind: DirectionalRouteStyleKind,
        ribbonColor: UIColor,
        casingColor: UIColor
    ) -> DirectionalRoutePolyline {
        var mutable = coordinates
        let line = DirectionalRoutePolyline(coordinates: &mutable, count: mutable.count)
        line.styleKind = styleKind
        line.ribbonColor = ribbonColor
        line.casingColor = casingColor
        return line
    }
}

/// High-performance `MKPolylineRenderer` drawing continuous Amap-style directional chevrons (`»`)
/// tiled evenly in screen-space inside a vibrant route ribbon (120fps, zero annotation overhead).
public final class ChevronRoutePolylineRenderer: MKPolylineRenderer {
    private let routeStyle: DirectionalRouteStyleKind
    private let ribbonColor: UIColor
    private let casingColor: UIColor

    public init(routePolyline: DirectionalRoutePolyline) {
        self.routeStyle = routePolyline.styleKind
        self.ribbonColor = routePolyline.ribbonColor
        self.casingColor = routePolyline.casingColor
        super.init(polyline: routePolyline)
    }

    public override func draw(_ mapRect: MKMapRect, zoomScale: MKZoomScale, in context: CGContext) {
        let count = polyline.pointCount
        guard count >= 2 else { return }

        let invScale = 1.0 / max(zoomScale, 1e-7)
        let rawPoints = polyline.points()

        var cgPoints: [CGPoint] = []
        cgPoints.reserveCapacity(count)
        for i in 0..<count {
            cgPoints.append(self.point(for: rawPoints[i]))
        }

        let mainPath = CGMutablePath()
        mainPath.move(to: cgPoints[0])
        for i in 1..<cgPoints.count {
            mainPath.addLine(to: cgPoints[i])
        }

        context.saveGState()

        switch routeStyle {
        case .cityRoad, .highway, .rail:
            let outerW: CGFloat = (routeStyle == .cityRoad ? 11.0 : 9.4) * invScale
            let innerW: CGFloat = (routeStyle == .cityRoad ? 7.8 : 6.6) * invScale

            // 1. Dark/contrasting outer border casing
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.setLineWidth(outerW)
            context.setStrokeColor(casingColor.cgColor)
            context.addPath(mainPath)
            context.strokePath()

            // 2. Vibrant route ribbon
            context.setLineWidth(innerW)
            context.setStrokeColor(ribbonColor.cgColor)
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
                color: UIColor.white.withAlphaComponent(0.96)
            )

        case .flight:
            // 1. Soft sky-blue glow halo
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.setLineWidth(5.2 * invScale)
            context.setStrokeColor(ribbonColor.withAlphaComponent(0.18).cgColor)
            context.addPath(mainPath)
            context.strokePath()

            // 2. Thin crisp dashed great-circle arc
            context.setLineWidth(2.3 * invScale)
            context.setLineDash(phase: 0, lengths: [6.0 * invScale, 5.0 * invScale])
            context.setStrokeColor(ribbonColor.cgColor)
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
                color: ribbonColor.withAlphaComponent(0.90)
            )

        case .ferry, .cityDashed:
            context.setLineCap(.round)
            context.setLineJoin(.round)
            context.setLineWidth(3.6 * invScale)
            context.setLineDash(phase: 0, lengths: [7.0 * invScale, 5.0 * invScale])
            context.setStrokeColor(ribbonColor.cgColor)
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
                color: ribbonColor.withAlphaComponent(0.92)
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
        color: UIColor
    ) {
        guard points.count >= 2, spacing > 0 else { return }

        var totalLength: CGFloat = 0
        for i in 0..<(points.count - 1) {
            totalLength += hypot(points[i + 1].x - points[i].x, points[i + 1].y - points[i].y)
        }
        guard totalLength > endMargin * 2.0 else { return }

        let chevronPath = CGMutablePath()
        var traveled: CGFloat = 0
        var nextTrigger: CGFloat = max(endMargin, spacing * 0.65)
        let maxTrigger = totalLength - endMargin

        for i in 0..<(points.count - 1) {
            let p0 = points[i]
            let p1 = points[i + 1]
            let dx = p1.x - p0.x
            let dy = p1.y - p0.y
            let segLen = hypot(dx, dy)
            guard segLen > 1e-4 else { continue }

            let tx = dx / segLen
            let ty = dy / segLen
            let nx = -ty
            let ny = tx

            while nextTrigger <= traveled + segLen && nextTrigger <= maxTrigger {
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

                nextTrigger += spacing
            }
            traveled += segLen
        }

        context.setLineCap(.round)
        context.setLineJoin(.round)
        context.setLineWidth(lineWidth)
        context.setStrokeColor(color.cgColor)
        context.addPath(chevronPath)
        context.strokePath()
    }
}

// MARK: - Shared Clean Map Pin Rendering Helper

enum RoutePinImageFactory {
    static func makeCityDotView(
        title: String,
        subtitle: String?,
        dotColor: UIColor,
        isHighlighted: Bool
    ) -> UIView {
        let container = UIStackView()
        container.axis = .vertical
        container.alignment = .center
        container.spacing = 3

        let dotSize: CGFloat = isHighlighted ? 14 : 12
        let dot = UIView()
        dot.backgroundColor = dotColor
        dot.layer.cornerRadius = dotSize / 2
        dot.layer.borderWidth = 2.4
        dot.layer.borderColor = UIColor.white.cgColor
        dot.layer.shadowColor = UIColor.black.cgColor
        dot.layer.shadowOpacity = 0.25
        dot.layer.shadowRadius = 3
        dot.layer.shadowOffset = CGSize(width: 0, height: 1.5)
        dot.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            dot.widthAnchor.constraint(equalToConstant: dotSize),
            dot.heightAnchor.constraint(equalToConstant: dotSize)
        ])
        container.addArrangedSubview(dot)

        let titleLabel = makeHaloLabel(text: title, font: .systemFont(ofSize: 11.5, weight: .bold), color: UIColor(red: 0.10, green: 0.14, blue: 0.20, alpha: 1))
        container.addArrangedSubview(titleLabel)

        if let sub = subtitle, !sub.isEmpty {
            let subLabel = makeHaloLabel(text: sub, font: .systemFont(ofSize: 9.5, weight: .semibold), color: UIColor(red: 0.35, green: 0.42, blue: 0.50, alpha: 1))
            container.addArrangedSubview(subLabel)
        }

        return container
    }

    static func makeSpotPinView(
        title: String,
        status: String,
        isStartPoint: Bool = false
    ) -> UIView {
        let container = UIStackView()
        container.axis = .vertical
        container.alignment = .center
        container.spacing = 3

        let circleSize: CGFloat = isStartPoint ? 28 : 24
        let badge = UIView()
        badge.translatesAutoresizingMaskIntoConstraints = false
        badge.layer.cornerRadius = circleSize / 2
        badge.layer.borderWidth = 2.2
        badge.layer.borderColor = UIColor.white.cgColor
        badge.layer.shadowColor = UIColor.black.cgColor
        badge.layer.shadowOpacity = 0.22
        badge.layer.shadowRadius = 4
        badge.layer.shadowOffset = CGSize(width: 0, height: 2)

        let symbolName: String
        if isStartPoint {
            badge.backgroundColor = UIColor(red: 0.06, green: 0.65, blue: 0.46, alpha: 1.0)
            symbolName = "house.fill"
        } else if status == "VISITED" {
            badge.backgroundColor = UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
            symbolName = "checkmark"
        } else if status == "SKIPPED" || status == "POSTPONED" {
            badge.backgroundColor = UIColor(red: 0.62, green: 0.67, blue: 0.74, alpha: 1.0)
            symbolName = "mappin"
        } else {
            badge.backgroundColor = UIColor(red: 0.15, green: 0.45, blue: 0.92, alpha: 1.0)
            symbolName = "mappin"
        }

        let iconCfg = UIImage.SymbolConfiguration(pointSize: isStartPoint ? 12 : 10, weight: .bold)
        let iconView = UIImageView(image: UIImage(systemName: symbolName, withConfiguration: iconCfg))
        iconView.tintColor = .white
        iconView.translatesAutoresizingMaskIntoConstraints = false
        badge.addSubview(iconView)
        NSLayoutConstraint.activate([
            badge.widthAnchor.constraint(equalToConstant: circleSize),
            badge.heightAnchor.constraint(equalToConstant: circleSize),
            iconView.centerXAnchor.constraint(equalTo: badge.centerXAnchor),
            iconView.centerYAnchor.constraint(equalTo: badge.centerYAnchor)
        ])
        container.addArrangedSubview(badge)

        let pill = UIView()
        pill.backgroundColor = UIColor.white.withAlphaComponent(0.93)
        pill.layer.cornerRadius = 7
        pill.layer.shadowColor = UIColor.black.cgColor
        pill.layer.shadowOpacity = 0.14
        pill.layer.shadowRadius = 3
        pill.layer.shadowOffset = CGSize(width: 0, height: 1)

        let lbl = UILabel()
        lbl.text = title
        lbl.font = .systemFont(ofSize: 10.5, weight: .bold)
        lbl.textColor = (status == "SKIPPED" || status == "POSTPONED")
            ? UIColor(red: 0.48, green: 0.54, blue: 0.62, alpha: 1)
            : UIColor(red: 0.10, green: 0.14, blue: 0.20, alpha: 1)
        lbl.lineBreakMode = .byTruncatingTail
        lbl.translatesAutoresizingMaskIntoConstraints = false
        pill.addSubview(lbl)
        NSLayoutConstraint.activate([
            lbl.leadingAnchor.constraint(equalTo: pill.leadingAnchor, constant: 6),
            lbl.trailingAnchor.constraint(equalTo: pill.trailingAnchor, constant: -6),
            lbl.topAnchor.constraint(equalTo: pill.topAnchor, constant: 2.5),
            lbl.bottomAnchor.constraint(equalTo: pill.bottomAnchor, constant: -2.5),
            lbl.widthAnchor.constraint(lessThanOrEqualToConstant: 112)
        ])
        container.addArrangedSubview(pill)
        return container
    }

    static func makeCatalogDotView(title: String) -> UIView {
        let container = UIStackView()
        container.axis = .vertical
        container.alignment = .center
        container.spacing = 2

        let dot = UIView()
        dot.backgroundColor = UIColor(red: 0.96, green: 0.58, blue: 0.18, alpha: 0.92)
        dot.layer.cornerRadius = 5.5
        dot.layer.borderWidth = 1.6
        dot.layer.borderColor = UIColor.white.cgColor
        dot.layer.shadowColor = UIColor.black.cgColor
        dot.layer.shadowOpacity = 0.18
        dot.layer.shadowRadius = 2
        dot.layer.shadowOffset = CGSize(width: 0, height: 1)
        dot.translatesAutoresizingMaskIntoConstraints = false
        NSLayoutConstraint.activate([
            dot.widthAnchor.constraint(equalToConstant: 11),
            dot.heightAnchor.constraint(equalToConstant: 11)
        ])
        container.addArrangedSubview(dot)

        let lbl = makeHaloLabel(text: title, font: .systemFont(ofSize: 9.5, weight: .semibold), color: UIColor(red: 0.28, green: 0.34, blue: 0.42, alpha: 0.92))
        container.addArrangedSubview(lbl)
        return container
    }

    static func makeModeBadgeView(
        symbol: String,
        bgColor: UIColor,
        rotationDegrees: Double = 0,
        size: CGFloat = 24
    ) -> UIView {
        let circle = UIView(frame: CGRect(x: 0, y: 0, width: size, height: size))
        circle.backgroundColor = bgColor
        circle.layer.cornerRadius = size / 2
        circle.layer.borderWidth = 1.8
        circle.layer.borderColor = UIColor.white.cgColor
        circle.layer.shadowColor = UIColor.black.cgColor
        circle.layer.shadowOpacity = 0.22
        circle.layer.shadowRadius = 4
        circle.layer.shadowOffset = CGSize(width: 0, height: 2)

        let iconCfg = UIImage.SymbolConfiguration(pointSize: size * 0.48, weight: .bold)
        let imgView = UIImageView(image: UIImage(systemName: symbol, withConfiguration: iconCfg))
        imgView.tintColor = .white
        imgView.contentMode = .scaleAspectFit
        imgView.frame = circle.bounds.insetBy(dx: 4, dy: 4)
        if rotationDegrees != 0 {
            imgView.transform = CGAffineTransform(rotationAngle: CGFloat(rotationDegrees * .pi / 180.0))
        }
        circle.addSubview(imgView)
        return circle
    }

    private static func makeHaloLabel(text: String, font: UIFont, color: UIColor) -> UILabel {
        let lbl = UILabel()
        lbl.text = text
        lbl.font = font
        lbl.textColor = color
        lbl.lineBreakMode = .byTruncatingTail
        lbl.layer.shadowColor = UIColor.white.cgColor
        lbl.layer.shadowOpacity = 1.0
        lbl.layer.shadowRadius = 2.0
        lbl.layer.shadowOffset = .zero
        return lbl
    }
}

// MARK: - City Guide MKMapView (Full-Screen Interactive Map with Amap-Style Accelerating Chevron Ribbons)

public final class CityMapPinAnnotation: NSObject, MKAnnotation {
    public enum Kind {
        case startPoint(name: String)
        case routeSpot(item: PlanItem)
        case catalogSpot(spot: CityCatalogSpot)
    }

    public dynamic var coordinate: CLLocationCoordinate2D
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

        // 1. Update polylines only when segment signature changes
        let polySig = roadSegments.map { "\($0.id):\($0.coordinates.count):\($0.isRoadSnapped)" }.joined(separator: "|")
        if context.coordinator.lastPolylineSignature != polySig {
            context.coordinator.lastPolylineSignature = polySig
            mapView.removeOverlays(mapView.overlays)
            let emeraldRibbon = UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
            let emeraldCasing = UIColor(red: 0.02, green: 0.48, blue: 0.34, alpha: 1.0)
            let dashedBlue = UIColor(red: 0.15, green: 0.45, blue: 0.92, alpha: 0.85)
            for seg in roadSegments where seg.coordinates.count >= 2 {
                let poly = DirectionalRoutePolyline.make(
                    coordinates: seg.coordinates,
                    styleKind: seg.isRoadSnapped ? .cityRoad : .cityDashed,
                    ribbonColor: seg.isRoadSnapped ? emeraldRibbon : dashedBlue,
                    casingColor: emeraldCasing
                )
                mapView.addOverlay(poly, level: .aboveRoads)
            }
        }

        // 2. Update annotations only when spot signature changes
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
                    next.append(CityMapPinAnnotation(
                        id: "cat_\(spot.poiId)",
                        coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                        kind: .catalogSpot(spot: spot)
                    ))
                }
            }
            if let sp = startPoint, let lat = sp.latitude, let lng = sp.longitude {
                next.append(CityMapPinAnnotation(
                    id: "sp_\(sp.name)",
                    coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                    kind: .startPoint(name: sp.name)
                ))
            }
            for item in routeSpots {
                if let lat = item.latitude, let lng = item.longitude {
                    next.append(CityMapPinAnnotation(
                        id: "spot_\(item.itemId)",
                        coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                        kind: .routeSpot(item: item)
                    ))
                }
            }
            mapView.addAnnotations(next)
        }

        // 3. Apply explicit camera fit/focus requests without fighting user pan/zoom
        if let region = targetRegion, context.coordinator.lastRegionRequestId != regionRequestId {
            context.coordinator.lastRegionRequestId = regionRequestId
            let animated = context.coordinator.hasInitializedCamera
            context.coordinator.hasInitializedCamera = true
            mapView.setRegion(region, animated: animated)
        }
    }

    public final class Coordinator: NSObject, MKMapViewDelegate {
        var parent: CityGuideMKMapView
        var lastPolylineSignature = ""
        var lastAnnotationSignature = ""
        var lastRegionRequestId = -1
        var hasInitializedCamera = false

        init(parent: CityGuideMKMapView) {
            self.parent = parent
        }

        public func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let route = overlay as? DirectionalRoutePolyline {
                return ChevronRoutePolylineRenderer(routePolyline: route)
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
            view.subviews.forEach { $0.removeFromSuperview() }

            let customContent: UIView
            switch pin.kind {
            case .startPoint(let name):
                customContent = RoutePinImageFactory.makeSpotPinView(title: name, status: "START", isStartPoint: true)
                view.zPriority = .max
                view.displayPriority = .required
            case .routeSpot(let item):
                customContent = RoutePinImageFactory.makeSpotPinView(title: item.title, status: item.normalizedStatus)
                view.zPriority = MKAnnotationViewZPriority(rawValue: 850)
                view.displayPriority = .required
            case .catalogSpot(let spot):
                customContent = RoutePinImageFactory.makeCatalogDotView(title: spot.title)
                view.zPriority = .min
                view.displayPriority = .defaultLow
            }

            customContent.translatesAutoresizingMaskIntoConstraints = false
            view.addSubview(customContent)
            let fitting = customContent.systemLayoutSizeFitting(UIView.layoutFittingCompressedSize)
            view.bounds = CGRect(origin: .zero, size: fitting)
            NSLayoutConstraint.activate([
                customContent.centerXAnchor.constraint(equalTo: view.centerXAnchor),
                customContent.centerYAnchor.constraint(equalTo: view.centerYAnchor)
            ])
            view.centerOffset = CGPoint(x: 0, y: -(fitting.height * 0.25))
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

    public dynamic var coordinate: CLLocationCoordinate2D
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
        let config = MKStandardMapConfiguration(elevationStyle: .flat)
        config.pointOfInterestFilter = .excludingAll
        mapView.preferredConfiguration = config
        return mapView
    }

    public func updateUIView(_ mapView: MKMapView, context: Context) {
        mapView.isScrollEnabled = isInteractive
        mapView.isZoomEnabled = isInteractive

        // Resolve trajectory list
        let resolvedList: [(UnifiedMapSegment, IntercityTrajectory)] = segments.map { seg in
            let traj = trajectories[seg.id] ?? RoutePolylineCache.shared.placeholderIntercityLeg(
                id: seg.id,
                from: seg.start,
                to: seg.end,
                mode: seg.mode,
                isReturnArc: seg.isReturnArc
            )
            return (seg, traj)
        }

        let polySig = resolvedList.map { "\($0.0.id):\($0.1.coordinates.count):\($0.1.isRoadSnapped):\($0.0.mode):\($0.0.isReturnArc)" }.joined(separator: "|")
        if context.coordinator.lastPolylineSignature != polySig {
            context.coordinator.lastPolylineSignature = polySig
            mapView.removeOverlays(mapView.overlays)

            for (seg, traj) in resolvedList where traj.coordinates.count >= 2 {
                let (styleKind, ribbon, casing) = palette(for: seg, kind: traj.kind)
                let poly = DirectionalRoutePolyline.make(
                    coordinates: traj.coordinates,
                    styleKind: styleKind,
                    ribbonColor: ribbon,
                    casingColor: casing
                )
                mapView.addOverlay(poly, level: .aboveRoads)
            }
        }

        let annSig = stops.map { "\($0.id):\($0.latitude),\($0.longitude)" }.joined(separator: ";") + "||" + polySig
        if context.coordinator.lastAnnotationSignature != annSig {
            context.coordinator.lastAnnotationSignature = annSig
            mapView.removeAnnotations(mapView.annotations)

            var anns: [IntercityMapAnnotation] = []
            for (seg, traj) in resolvedList {
                let (_, ribbon, _) = palette(for: seg, kind: traj.kind)
                switch traj.kind {
                case .flight:
                    anns.append(IntercityMapAnnotation(
                        coordinate: traj.midpoint,
                        kind: .modeBadge(symbol: "airplane", color: ribbon, rotationDegrees: traj.midBearingDegrees - 90, size: 26)
                    ))
                case .ferry:
                    anns.append(IntercityMapAnnotation(
                        coordinate: traj.midpoint,
                        kind: .modeBadge(symbol: "ferry.fill", color: ribbon, rotationDegrees: 0, size: 24)
                    ))
                default:
                    // Continuous white chevrons inside the ribbon already show direction cleanly;
                    // show one compact mode emblem at midpoint so rail/drive/bus are unmistakable.
                    let visual = TransportModeVisual.from(seg.mode)
                    anns.append(IntercityMapAnnotation(
                        coordinate: traj.midpoint,
                        kind: .modeBadge(symbol: visual.symbol, color: ribbon, rotationDegrees: 0, size: 22)
                    ))
                }
            }

            for stop in stops {
                anns.append(IntercityMapAnnotation(
                    coordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude),
                    kind: .stop(stop)
                ))
            }
            mapView.addAnnotations(anns)
        }

        let stopsKey = stops.map { "\($0.id):\($0.latitude),\($0.longitude)" }.joined(separator: "|")
        if context.coordinator.lastFittedStopsKey != stopsKey {
            context.coordinator.lastFittedStopsKey = stopsKey
            if let region = Self.fittedRegion(for: stops) {
                mapView.setRegion(region, animated: false)
            }
        }
    }

    private func palette(for seg: UnifiedMapSegment, kind: IntercityTrajectoryKind) -> (DirectionalRouteStyleKind, UIColor, UIColor) {
        let mode = seg.mode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if seg.isReturnArc && kind != .flight && kind != .ferry {
            return (.cityDashed, UIColor(red: 0.06, green: 0.65, blue: 0.46, alpha: 0.90), UIColor.white)
        }
        switch kind {
        case .flight:
            return (.flight, UIColor(red: 0.14, green: 0.60, blue: 0.94, alpha: 1.0), UIColor.white)
        case .ferry:
            return (.ferry, UIColor(red: 0.05, green: 0.65, blue: 0.91, alpha: 1.0), UIColor.white)
        case .drive:
            return (.highway, UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0), UIColor(red: 0.02, green: 0.48, blue: 0.34, alpha: 1.0))
        case .bus:
            return (.highway, UIColor(red: 0.96, green: 0.51, blue: 0.14, alpha: 1.0), UIColor(red: 0.72, green: 0.34, blue: 0.06, alpha: 1.0))
        case .rail:
            if mode == "TRAIN" || mode == "SLEEPER" {
                return (.rail, UIColor(red: 0.85, green: 0.55, blue: 0.10, alpha: 1.0), UIColor(red: 0.58, green: 0.35, blue: 0.04, alpha: 1.0))
            }
            return (.rail, UIColor(red: 0.18, green: 0.46, blue: 0.92, alpha: 1.0), UIColor(red: 0.10, green: 0.28, blue: 0.64, alpha: 1.0))
        }
    }

    private static func fittedRegion(for stops: [UnifiedMapStop]) -> MKCoordinateRegion? {
        let valid = stops.filter { $0.latitude != 0 || $0.longitude != 0 }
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
        var lastPolylineSignature = ""
        var lastAnnotationSignature = ""
        var lastFittedStopsKey = ""

        public func mapView(_ mapView: MKMapView, rendererFor overlay: MKOverlay) -> MKOverlayRenderer {
            if let route = overlay as? DirectionalRoutePolyline {
                return ChevronRoutePolylineRenderer(routePolyline: route)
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
            view.subviews.forEach { $0.removeFromSuperview() }

            switch ann.kind {
            case .stop(let stop):
                let dotColor = stop.isHighlighted
                    ? UIColor(red: 0.06, green: 0.72, blue: 0.51, alpha: 1.0)
                    : UIColor(red: 0.18, green: 0.46, blue: 0.92, alpha: 1.0)
                let content = RoutePinImageFactory.makeCityDotView(
                    title: stop.title,
                    subtitle: stop.subtitle,
                    dotColor: dotColor,
                    isHighlighted: stop.isHighlighted
                )
                content.translatesAutoresizingMaskIntoConstraints = false
                view.addSubview(content)
                let fitting = content.systemLayoutSizeFitting(UIView.layoutFittingCompressedSize)
                view.bounds = CGRect(origin: .zero, size: fitting)
                NSLayoutConstraint.activate([
                    content.centerXAnchor.constraint(equalTo: view.centerXAnchor),
                    content.centerYAnchor.constraint(equalTo: view.centerYAnchor)
                ])
                view.zPriority = .max
                view.displayPriority = .required
                view.centerOffset = CGPoint(x: 0, y: 8)

            case .modeBadge(let symbol, let color, let rotation, let size):
                let badge = RoutePinImageFactory.makeModeBadgeView(symbol: symbol, bgColor: color, rotationDegrees: rotation, size: size)
                view.addSubview(badge)
                view.bounds = badge.bounds
                badge.center = CGPoint(x: view.bounds.midX, y: view.bounds.midY)
                view.zPriority = MKAnnotationViewZPriority(rawValue: 700)
                view.displayPriority = .required
                view.centerOffset = .zero
            }

            return view
        }
    }
}
