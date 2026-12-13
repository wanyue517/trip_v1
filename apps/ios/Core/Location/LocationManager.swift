import CoreLocation
import Foundation
import Observation

@MainActor
@Observable
public final class LocationManager: NSObject, CLLocationManagerDelegate {
    public var currentLocation: CLLocation?
    public var currentCityName: String?
    public var isLocating = false
    public var errorMessage: String?

    private let manager = CLLocationManager()
    private let geocoder = CLGeocoder()
    private var cityContinuation: CheckedContinuation<String?, Never>?

    public override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    public func requestSingleLocation() {
        errorMessage = nil
        isLocating = true
        let status = manager.authorizationStatus
        if status == .notDetermined {
            manager.requestWhenInUseAuthorization()
        } else if status == .authorizedWhenInUse || status == .authorizedAlways {
            manager.requestLocation()
        } else {
            isLocating = false
            errorMessage = "未获得定位权限，请在系统设置中允许访问位置或手动选城"
        }
    }

    public func detectCurrentCity() async -> String? {
        errorMessage = nil
        isLocating = true
        let status = manager.authorizationStatus
        if status == .denied || status == .restricted {
            isLocating = false
            errorMessage = "未获得定位权限，可直接在地图上点选城市"
            return nil
        }
        return await withCheckedContinuation { continuation in
            self.cityContinuation = continuation
            if status == .notDetermined {
                manager.requestWhenInUseAuthorization()
            } else {
                manager.requestLocation()
            }
        }
    }

    nonisolated public func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor in
            if status == .authorizedWhenInUse || status == .authorizedAlways {
                if self.isLocating {
                    self.manager.requestLocation()
                }
            } else if status == .denied || status == .restricted {
                self.isLocating = false
                self.errorMessage = "未获得定位权限，已切换为手动模式"
                self.cityContinuation?.resume(returning: nil)
                self.cityContinuation = nil
            }
        }
    }

    nonisolated public func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let latest = locations.last else { return }
        Task { @MainActor in
            self.currentLocation = latest
            let placemarks = try? await self.geocoder.reverseGeocodeLocation(latest)
            let rawCity = placemarks?.first?.locality ?? placemarks?.first?.administrativeArea
            let cleanCity = rawCity?.replacingOccurrences(of: "市", with: "")
            self.currentCityName = cleanCity
            self.isLocating = false
            self.cityContinuation?.resume(returning: cleanCity)
            self.cityContinuation = nil
        }
    }

    nonisolated public func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        Task { @MainActor in
            self.isLocating = false
            self.errorMessage = "暂时无法获取当前位置，请手动选择"
            self.cityContinuation?.resume(returning: nil)
            self.cityContinuation = nil
        }
    }
}
