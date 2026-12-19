import CoreLocation
import Foundation
import MapKit

/// Directional navigation arrow placed along a road polyline (no numeric 1/2 labels).
public struct RouteDirectionArrow: Identifiable {
    public let id: String
    public let coordinate: CLLocationCoordinate2D
    public let bearingDegrees: Double
}

/// Cached real-road route segment computed via Apple MapKit (`MKDirections`).
public struct CachedRoadSegment: Identifiable {
    public let id: String
    public let coordinates: [CLLocationCoordinate2D]
    public let distanceMeters: Double
    public let expectedTravelMinutes: Int
    public let modeLabel: String // "步行" or "驾车"
    public let isRoadSnapped: Bool

    public var summaryLabel: String {
        let kmStr = distanceMeters >= 1000
            ? String(format: "%.1fkm", distanceMeters / 1000.0)
            : "\(Int(distanceMeters.rounded()))m"
        return "\(modeLabel)约 \(max(1, expectedTravelMinutes)) 分钟 · \(kmStr)"
    }

    /// Computes 1–2 accurately rotated navigation arrows placed along the polyline arc-length.
    public var directionArrows: [RouteDirectionArrow] {
        guard coordinates.count >= 2 else { return [] }
        let fractions: [Double] = distanceMeters >= 2500 ? [0.35, 0.68] : [0.5]
        var segLengths: [Double] = []
        var totalLen = 0.0
        for i in 0..<(coordinates.count - 1) {
            let a = CLLocation(latitude: coordinates[i].latitude, longitude: coordinates[i].longitude)
            let b = CLLocation(latitude: coordinates[i + 1].latitude, longitude: coordinates[i + 1].longitude)
            let d = max(0.01, a.distance(from: b))
            segLengths.append(d)
            totalLen += d
        }
        guard totalLen > 1.0 else { return [] }

        var arrows: [RouteDirectionArrow] = []
        for (idx, frac) in fractions.enumerated() {
            let target = totalLen * frac
            var acc = 0.0
            for i in 0..<segLengths.count {
                let d = segLengths[i]
                if acc + d >= target || i == segLengths.count - 1 {
                    let ratio = min(1.0, max(0.0, (target - acc) / d))
                    let p1 = coordinates[i]
                    let p2 = coordinates[i + 1]
                    let lat = p1.latitude + (p2.latitude - p1.latitude) * ratio
                    let lon = p1.longitude + (p2.longitude - p1.longitude) * ratio
                    let bearing = Self.bearingDegrees(from: p1, to: p2)
                    arrows.append(RouteDirectionArrow(
                        id: "\(id)_arr_\(idx)",
                        coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                        bearingDegrees: bearing
                    ))
                    break
                }
                acc += d
            }
        }
        return arrows
    }

    public static func bearingDegrees(from a: CLLocationCoordinate2D, to b: CLLocationCoordinate2D) -> Double {
        let lat1 = a.latitude * .pi / 180.0
        let lon1 = a.longitude * .pi / 180.0
        let lat2 = b.latitude * .pi / 180.0
        let lon2 = b.longitude * .pi / 180.0
        let dLon = lon2 - lon1
        let y = sin(dLon) * cos(lat2)
        let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        let deg = atan2(y, x) * 180.0 / .pi
        return (deg + 360.0).truncatingRemainder(dividingBy: 360.0)
    }

    public static func computeDirectionArrows(
        idPrefix: String,
        coordinates: [CLLocationCoordinate2D],
        fractions: [Double]
    ) -> [RouteDirectionArrow] {
        guard coordinates.count >= 2 else { return [] }
        var segLengths: [Double] = []
        var totalLen = 0.0
        for i in 0..<(coordinates.count - 1) {
            let a = CLLocation(latitude: coordinates[i].latitude, longitude: coordinates[i].longitude)
            let b = CLLocation(latitude: coordinates[i + 1].latitude, longitude: coordinates[i + 1].longitude)
            let d = max(0.01, a.distance(from: b))
            segLengths.append(d)
            totalLen += d
        }
        guard totalLen > 1.0 else { return [] }

        var arrows: [RouteDirectionArrow] = []
        for (idx, frac) in fractions.enumerated() {
            let target = totalLen * frac
            var acc = 0.0
            for i in 0..<segLengths.count {
                let d = segLengths[i]
                if acc + d >= target || i == segLengths.count - 1 {
                    let ratio = min(1.0, max(0.0, (target - acc) / d))
                    let p1 = coordinates[i]
                    let p2 = coordinates[i + 1]
                    let lat = p1.latitude + (p2.latitude - p1.latitude) * ratio
                    let lon = p1.longitude + (p2.longitude - p1.longitude) * ratio
                    let bearing = Self.bearingDegrees(from: p1, to: p2)
                    arrows.append(RouteDirectionArrow(
                        id: "\(idPrefix)_arr_\(idx)",
                        coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                        bearingDegrees: bearing
                    ))
                    break
                }
                acc += d
            }
        }
        return arrows
    }
}

/// Visual trajectory category for intercity legs on overview maps.
public enum IntercityTrajectoryKind: String, Sendable {
    case flight
    case ferry
    case rail
    case drive
    case bus

    public static func from(mode: String) -> IntercityTrajectoryKind {
        switch mode.trimmingCharacters(in: .whitespacesAndNewlines).uppercased() {
        case "FLIGHT":
            return .flight
        case "FERRY", "SHIP", "CRUISE":
            return .ferry
        case "DRIVE", "CAR", "CHARTER", "CARPOOL":
            return .drive
        case "BUS", "COACH":
            return .bus
        case "HSR", "RAIL", "TRAIN", "SLEEPER", "INTERCITY", "METRO", "SUBWAY":
            return .rail
        default:
            return .rail
        }
    }
}

/// Resolved intercity trajectory (real highway/corridor polyline or smooth curved flight/ferry arc).
public struct IntercityTrajectory: Identifiable {
    public let id: String
    public let kind: IntercityTrajectoryKind
    public let coordinates: [CLLocationCoordinate2D]
    public let midpoint: CLLocationCoordinate2D
    public let midBearingDegrees: Double
    public let directionArrows: [RouteDirectionArrow]
    public let isRoadSnapped: Bool
}

/// In-memory cache for `MKDirections` road polylines between consecutive day spots & intercity legs.
/// Prevents Apple Maps rate limits while delivering real road-snapped polylines & realistic inter-stop travel times.
@MainActor
public final class RoutePolylineCache {
    public static let shared = RoutePolylineCache()

    private var cache: [String: CachedRoadSegment] = [:]
    private var intercityCache: [String: IntercityTrajectory] = [:]

    private init() {}

    public func resolveLeg(
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        preferTransitLabel: Bool = false
    ) async -> CachedRoadSegment {
        let straightMeters = CLLocation(latitude: from.latitude, longitude: from.longitude)
            .distance(from: CLLocation(latitude: to.latitude, longitude: to.longitude))
        let isWalk = straightMeters <= 1500
        let modeTag = isWalk ? "WALK" : "DRIVE"
        let key = String(format: "%.4f,%.4f->%.4f,%.4f|%@", from.latitude, from.longitude, to.latitude, to.longitude, modeTag)

        if let hit = cache[key] {
            return adjustForTransitPreference(hit, preferTransitLabel: preferTransitLabel)
        }

        let req = MKDirections.Request()
        req.source = MKMapItem(placemark: MKPlacemark(coordinate: from))
        req.destination = MKMapItem(placemark: MKPlacemark(coordinate: to))
        req.transportType = isWalk ? .walking : .automobile
        req.requestsAlternateRoutes = false

        do {
            let resp = try await MKDirections(request: req).calculate()
            if let route = resp.routes.first {
                let coords = extractCoordinates(from: route.polyline)
                let seg = CachedRoadSegment(
                    id: key,
                    coordinates: coords.count >= 2 ? coords : [from, to],
                    distanceMeters: route.distance,
                    expectedTravelMinutes: max(1, Int((route.expectedTravelTime / 60.0).rounded())),
                    modeLabel: isWalk ? "步行" : "驾车",
                    isRoadSnapped: coords.count >= 2
                )
                cache[key] = seg
                return adjustForTransitPreference(seg, preferTransitLabel: preferTransitLabel)
            }
        } catch {
            // Graceful fallback to straight/curved line when offline or cross-sea
        }

        let estMin = isWalk
            ? max(3, Int((straightMeters / 75.0).rounded()))
            : max(8, Int((straightMeters / 450.0).rounded()))
        let fallback = CachedRoadSegment(
            id: key,
            coordinates: [from, to],
            distanceMeters: straightMeters,
            expectedTravelMinutes: estMin,
            modeLabel: isWalk ? "步行" : "驾车",
            isRoadSnapped: false
        )
        cache[key] = fallback
        return adjustForTransitPreference(fallback, preferTransitLabel: preferTransitLabel)
    }

    private func adjustForTransitPreference(_ seg: CachedRoadSegment, preferTransitLabel: Bool) -> CachedRoadSegment {
        guard preferTransitLabel && seg.modeLabel != "步行" else { return seg }
        // Implicitly learned transit preference: estimate metro/bus duration (~1.35x road + 6m walk)
        let transitMin = Int((Double(seg.expectedTravelMinutes) * 1.35).rounded()) + 6
        return CachedRoadSegment(
            id: seg.id,
            coordinates: seg.coordinates,
            distanceMeters: seg.distanceMeters,
            expectedTravelMinutes: transitMin,
            modeLabel: "公交/地铁",
            isRoadSnapped: seg.isRoadSnapped
        )
    }

    private func extractCoordinates(from polyline: MKPolyline) -> [CLLocationCoordinate2D] {
        let count = polyline.pointCount
        guard count > 0 else { return [] }
        var coords = Array(repeating: CLLocationCoordinate2D(), count: count)
        polyline.getCoordinates(&coords, range: NSRange(location: 0, length: count))
        return coords
    }

    // MARK: - Intercity Trajectories (Flight Arc / Ferry Arc / Real Highway & Rail Corridor)

    /// Synchronously returns an already-cached trajectory (or immediate final arc for flight/ferry).
    /// Returns nil for uncached ground legs so callers can batch-resolve without placeholder jumping.
    public func cachedIntercityLeg(
        id: String,
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        mode: String,
        isReturnArc: Bool = false
    ) -> IntercityTrajectory? {
        let kind = IntercityTrajectoryKind.from(mode: mode)
        let key = intercityKey(from: from, to: to, kind: kind, isReturnArc: isReturnArc)
        if let hit = intercityCache[key] {
            return IntercityTrajectory(
                id: id,
                kind: hit.kind,
                coordinates: hit.coordinates,
                midpoint: hit.midpoint,
                midBearingDegrees: hit.midBearingDegrees,
                directionArrows: reindexArrows(hit.directionArrows, idPrefix: id),
                isRoadSnapped: hit.isRoadSnapped
            )
        }
        if kind == .flight || kind == .ferry {
            let bend: Double = (kind == .flight ? 0.18 : 0.14) * (isReturnArc ? -1.0 : 1.0)
            let arc = buildArcTrajectory(id: id, kind: kind, from: from, to: to, bend: bend)
            intercityCache[key] = arc
            return arc
        }
        return nil
    }

    /// Returns an immediate smooth curved trajectory (final for flight/ferry/return-arc, instant placeholder for road/rail).
    public func placeholderIntercityLeg(
        id: String,
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        mode: String,
        isReturnArc: Bool = false
    ) -> IntercityTrajectory {
        let kind = IntercityTrajectoryKind.from(mode: mode)
        let key = intercityKey(from: from, to: to, kind: kind, isReturnArc: isReturnArc)
        if let hit = intercityCache[key] {
            return IntercityTrajectory(
                id: id,
                kind: hit.kind,
                coordinates: hit.coordinates,
                midpoint: hit.midpoint,
                midBearingDegrees: hit.midBearingDegrees,
                directionArrows: reindexArrows(hit.directionArrows, idPrefix: id),
                isRoadSnapped: hit.isRoadSnapped
            )
        }
        let bend: Double
        switch kind {
        case .flight: bend = isReturnArc ? -0.18 : 0.18
        case .ferry:  bend = isReturnArc ? -0.14 : 0.14
        default:      bend = isReturnArc ? -0.15 : 0.08
        }
        return buildArcTrajectory(id: id, kind: kind, from: from, to: to, bend: bend)
    }

    /// Resolves real intercity highway/rail corridor via `MKDirections(.automobile)` (cached),
    /// or smooth great-circle style arc for `FLIGHT` / `FERRY` / return-leg separation.
    public func resolveIntercityLeg(
        id: String,
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        mode: String,
        isReturnArc: Bool = false
    ) async -> IntercityTrajectory {
        let kind = IntercityTrajectoryKind.from(mode: mode)
        let key = intercityKey(from: from, to: to, kind: kind, isReturnArc: isReturnArc)

        if let hit = intercityCache[key] {
            return IntercityTrajectory(
                id: id,
                kind: hit.kind,
                coordinates: hit.coordinates,
                midpoint: hit.midpoint,
                midBearingDegrees: hit.midBearingDegrees,
                directionArrows: reindexArrows(hit.directionArrows, idPrefix: id),
                isRoadSnapped: hit.isRoadSnapped
            )
        }

        // Flights, ferries, and mirrored return legs render as crisp smooth curved arcs
        if kind == .flight || kind == .ferry || isReturnArc {
            let bend: Double = (kind == .flight ? 0.18 : 0.15) * (isReturnArc ? -1.0 : 1.0)
            let arc = buildArcTrajectory(id: id, kind: kind, from: from, to: to, bend: bend)
            intercityCache[key] = arc
            return arc
        }

        // Land legs (DRIVE / HSR / RAIL / TRAIN / BUS): fetch real highway/intercity corridor via Apple Maps
        let req = MKDirections.Request()
        req.source = MKMapItem(placemark: MKPlacemark(coordinate: from))
        req.destination = MKMapItem(placemark: MKPlacemark(coordinate: to))
        req.transportType = .automobile
        req.requestsAlternateRoutes = false

        do {
            let resp = try await MKDirections(request: req).calculate()
            if let route = resp.routes.first {
                let rawCoords = extractCoordinates(from: route.polyline)
                if rawCoords.count >= 2 {
                    let sampled = downsample(rawCoords, maxPoints: 180)
                    let midIdx = sampled.count / 2
                    let prevIdx = max(0, midIdx - 1)
                    let nextIdx = min(sampled.count - 1, midIdx + 1)
                    let midBearing = CachedRoadSegment.bearingDegrees(from: sampled[prevIdx], to: sampled[nextIdx])
                    let fractions: [Double] = route.distance >= 120_000 ? [0.28, 0.72] : [0.35]
                    let arrows = CachedRoadSegment.computeDirectionArrows(
                        idPrefix: id,
                        coordinates: sampled,
                        fractions: fractions
                    )
                    let resolved = IntercityTrajectory(
                        id: id,
                        kind: kind,
                        coordinates: sampled,
                        midpoint: sampled[midIdx],
                        midBearingDegrees: midBearing,
                        directionArrows: arrows,
                        isRoadSnapped: true
                    )
                    intercityCache[key] = resolved
                    return resolved
                }
            }
        } catch {
            // Cross-sea / offline fallback to smooth curved arc
        }

        let fallback = buildArcTrajectory(id: id, kind: kind, from: from, to: to, bend: 0.11)
        intercityCache[key] = fallback
        return fallback
    }

    private func intercityKey(
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        kind: IntercityTrajectoryKind,
        isReturnArc: Bool
    ) -> String {
        String(
            format: "%.3f,%.3f->%.3f,%.3f|%@|%d",
            from.latitude, from.longitude,
            to.latitude, to.longitude,
            kind.rawValue, isReturnArc ? 1 : 0
        )
    }

    private func buildArcTrajectory(
        id: String,
        kind: IntercityTrajectoryKind,
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        bend: Double,
        steps: Int = 36
    ) -> IntercityTrajectory {
        let coords = Self.curvedArc(from: from, to: to, bend: bend, steps: steps)
        let midIdx = coords.count / 2
        let prevIdx = max(0, midIdx - 1)
        let nextIdx = min(coords.count - 1, midIdx + 1)
        let midBearing = CachedRoadSegment.bearingDegrees(from: coords[prevIdx], to: coords[nextIdx])
        let arrows: [RouteDirectionArrow]
        if kind == .flight || kind == .ferry {
            arrows = []
        } else {
            arrows = CachedRoadSegment.computeDirectionArrows(idPrefix: id, coordinates: coords, fractions: [0.3, 0.7])
        }
        return IntercityTrajectory(
            id: id,
            kind: kind,
            coordinates: coords,
            midpoint: coords[midIdx],
            midBearingDegrees: midBearing,
            directionArrows: arrows,
            isRoadSnapped: false
        )
    }

    private func reindexArrows(_ arrows: [RouteDirectionArrow], idPrefix: String) -> [RouteDirectionArrow] {
        arrows.enumerated().map { idx, a in
            RouteDirectionArrow(id: "\(idPrefix)_arr_\(idx)", coordinate: a.coordinate, bearingDegrees: a.bearingDegrees)
        }
    }

    private func downsample(_ coords: [CLLocationCoordinate2D], maxPoints: Int) -> [CLLocationCoordinate2D] {
        guard coords.count > maxPoints, maxPoints >= 2 else { return coords }
        var result: [CLLocationCoordinate2D] = []
        result.reserveCapacity(maxPoints)
        let step = Double(coords.count - 1) / Double(maxPoints - 1)
        for i in 0..<maxPoints {
            let idx = min(coords.count - 1, Int((Double(i) * step).rounded()))
            result.append(coords[idx])
        }
        return result
    }

    /// Smooth quadratic Bezier arc in Mercator-aspect-compensated lat/lon coordinates.
    public static func curvedArc(
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        bend: Double,
        steps: Int = 36
    ) -> [CLLocationCoordinate2D] {
        let count = max(8, steps)
        let avgLatRad = ((from.latitude + to.latitude) * 0.5) * .pi / 180.0
        let cosLat = max(0.25, cos(avgLatRad))

        // Work in aspect-corrected Euclidean deltas so arc bends symmetrically visually
        let dx = (to.longitude - from.longitude) * cosLat
        let dy = to.latitude - from.latitude
        let ctrlX = (from.longitude + to.longitude) * 0.5 + (-dy * bend) / cosLat
        let ctrlY = (from.latitude + to.latitude) * 0.5 + (dx * bend)

        var points: [CLLocationCoordinate2D] = []
        points.reserveCapacity(count + 1)
        for i in 0...count {
            let t = Double(i) / Double(count)
            let mt = 1.0 - t
            let lat = mt * mt * from.latitude + 2.0 * mt * t * ctrlY + t * t * to.latitude
            let lon = mt * mt * from.longitude + 2.0 * mt * t * ctrlX + t * t * to.longitude
            points.append(CLLocationCoordinate2D(latitude: lat, longitude: lon))
        }
        return points
    }
}
