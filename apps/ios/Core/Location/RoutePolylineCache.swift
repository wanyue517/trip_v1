import CoreLocation
import Foundation
import MapKit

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
