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

    private static func bearingDegrees(from a: CLLocationCoordinate2D, to b: CLLocationCoordinate2D) -> Double {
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
}

/// In-memory cache for `MKDirections` road polylines between consecutive day spots.
/// Prevents Apple Maps rate limits while delivering real road-snapped polylines & realistic inter-stop travel times.
@MainActor
public final class RoutePolylineCache {
    public static let shared = RoutePolylineCache()

    private var cache: [String: CachedRoadSegment] = [:]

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
}
