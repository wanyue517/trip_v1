import CoreLocation
import Foundation

/// Low-power passive visit monitor powered by Apple's native `CLVisit` API.
/// Automatically detects meaningful stays (>= 25 minutes) in the background without continuous GPS drain
/// and silently syncs them to `/api/v1/memories/auto-visits` so users never have to manually check in.
@MainActor
public final class PassiveVisitTracker: NSObject, CLLocationManagerDelegate {
    public static let shared = PassiveVisitTracker()

    private let manager = CLLocationManager()
    private let geocoder = CLGeocoder()
    private weak var appState: AppState?
    private var isMonitoring = false

    private override init() {
        super.init()
        manager.delegate = self
    }

    public func startIfAuthorized(appState: AppState) {
        self.appState = appState
        let status = manager.authorizationStatus
        if status == .authorizedAlways || status == .authorizedWhenInUse {
            if !isMonitoring {
                manager.startMonitoringVisits()
                isMonitoring = true
            }
        }
    }

    nonisolated public func locationManager(_ manager: CLLocationManager, didVisit visit: CLVisit) {
        let arrival = visit.arrivalDate
        let departure = visit.departureDate
        guard arrival != .distantPast, departure != .distantFuture else { return }
        let dwellMinutes = Int(departure.timeIntervalSince(arrival) / 60.0)
        guard dwellMinutes >= 25 else { return }

        let coord = visit.coordinate
        Task { @MainActor in
            await self.reportVisit(coordinate: coord, dwellMinutes: dwellMinutes)
        }
    }

    private func reportVisit(coordinate: CLLocationCoordinate2D, dwellMinutes: Int) async {
        guard let appState, appState.isLoggedIn, !appState.useOfflineDemoMode else { return }
        let loc = CLLocation(latitude: coordinate.latitude, longitude: coordinate.longitude)
        guard let placemarks = try? await geocoder.reverseGeocodeLocation(loc),
              let pm = placemarks.first else {
            return
        }
        let city = (pm.locality ?? pm.administrativeArea ?? "").replacingOccurrences(of: "市", with: "")
        guard !city.isEmpty else { return }
        let placeName = pm.name ?? city
        let activeTripId = appState.trips.first(where: { $0.isOngoing })?.tripId

        _ = try? await appState.apiClient.recordAutoVisit(
            cityName: city,
            placeName: placeName,
            latitude: coordinate.latitude,
            longitude: coordinate.longitude,
            dwellMinutes: dwellMinutes,
            tripId: activeTripId
        )
        await appState.refreshFootprints()
    }
}
