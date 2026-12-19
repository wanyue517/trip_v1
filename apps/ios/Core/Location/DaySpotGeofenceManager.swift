import CoreLocation
import Foundation

/// Low-power native iOS Geofencing manager for today's planned itinerary spots.
/// Registers at most 5 `CLCircularRegion` fences (300m radius) for today's PENDING spots.
/// Records enter timestamps and triggers `onAutoVisited(tripId, itemId)` once dwell >= 25 minutes.
@MainActor
public final class DaySpotGeofenceManager: NSObject, @preconcurrency CLLocationManagerDelegate {
    public static let shared = DaySpotGeofenceManager()

    private let manager = CLLocationManager()
    private let regionPrefix = "ql_spot_"
    private let minDwellSeconds: TimeInterval = 25 * 60
    private var enterTimestamps: [String: Date] = [:]
    private var activeTripId: String?

    public var onAutoVisited: ((String, String) -> Void)?

    private override init() {
        super.init()
        manager.delegate = self
    }

    /// Registers low-power circular geofences for today's PENDING spots (max 5).
    public func syncTodaySpots(tripId: String, day: DayPlan) {
        guard CLLocationManager.isMonitoringAvailable(for: CLCircularRegion.self) else { return }
        let auth = manager.authorizationStatus
        guard auth == .authorizedAlways || auth == .authorizedWhenInUse else { return }

        let todayStr: String = {
            let f = DateFormatter()
            f.dateFormat = "yyyy-MM-dd"
            f.locale = Locale(identifier: "en_US_POSIX")
            return f.string(from: Date())
        }()
        guard day.localDate == todayStr else {
            clearSpotRegions()
            return
        }

        activeTripId = tripId
        clearSpotRegions()

        let pendingSpots = day.items.filter { item in
            item.normalizedStatus == "PENDING"
                && item.type.uppercased() != "HOTEL"
                && item.type.uppercased() != "TRANSIT"
                && (item.poiType?.uppercased() != "ANCHOR")
                && item.latitude != nil
                && item.longitude != nil
        }.prefix(5)

        for spot in pendingSpots {
            guard let lat = spot.latitude, let lng = spot.longitude else { continue }
            let identifier = "\(regionPrefix)\(tripId)|\(spot.itemId)"
            let region = CLCircularRegion(
                center: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                radius: 300,
                identifier: identifier
            )
            region.notifyOnEntry = true
            region.notifyOnExit = true
            manager.startMonitoring(for: region)
            manager.requestState(for: region)
        }
    }

    /// Evaluates whether any currently-entered spot has already passed the 25-minute dwell threshold.
    public func checkElapsedDwells() {
        let now = Date()
        for (identifier, enteredAt) in enterTimestamps {
            if now.timeIntervalSince(enteredAt) >= minDwellSeconds {
                fireVisitedIfValid(identifier: identifier)
            }
        }
    }

    public func clearSpotRegions() {
        for region in manager.monitoredRegions where region.identifier.hasPrefix(regionPrefix) {
            manager.stopMonitoring(for: region)
        }
    }

    private func fireVisitedIfValid(identifier: String) {
        guard identifier.hasPrefix(regionPrefix) else { return }
        let payload = String(identifier.dropFirst(regionPrefix.count))
        let parts = payload.split(separator: "|", maxSplits: 1)
        guard parts.count == 2 else { return }
        let tripId = String(parts[0])
        let itemId = String(parts[1])
        enterTimestamps.removeValue(forKey: identifier)
        onAutoVisited?(tripId, itemId)
    }

    // MARK: - CLLocationManagerDelegate

    public func locationManager(_ manager: CLLocationManager, didEnterRegion region: CLRegion) {
        guard region.identifier.hasPrefix(regionPrefix) else { return }
        if enterTimestamps[region.identifier] == nil {
            enterTimestamps[region.identifier] = Date()
        }
    }

    public func locationManager(_ manager: CLLocationManager, didDetermineState state: CLRegionState, for region: CLRegion) {
        guard region.identifier.hasPrefix(regionPrefix) else { return }
        if state == .inside {
            if let entered = enterTimestamps[region.identifier] {
                if Date().timeIntervalSince(entered) >= minDwellSeconds {
                    fireVisitedIfValid(identifier: region.identifier)
                }
            } else {
                enterTimestamps[region.identifier] = Date()
            }
        }
    }

    public func locationManager(_ manager: CLLocationManager, didExitRegion region: CLRegion) {
        guard region.identifier.hasPrefix(regionPrefix) else { return }
        if let entered = enterTimestamps[region.identifier],
           Date().timeIntervalSince(entered) >= minDwellSeconds {
            fireVisitedIfValid(identifier: region.identifier)
        } else {
            enterTimestamps.removeValue(forKey: region.identifier)
        }
    }
}
