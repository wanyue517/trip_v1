import Foundation

/// Persistent on-disk offline cache for confirmed trips and city daily guides.
/// Guarantees 0ms instant open even after app restart in tunnels, mountains, or offline flights.
public final class OfflineTripStore {
    public static let shared = OfflineTripStore()

    private let fm = FileManager.default
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private var baseDir: URL {
        let dir = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
            .appendingPathComponent("TripOfflineCache", isDirectory: true)
        if !fm.fileExists(atPath: dir.path) {
            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        }
        return dir
    }

    public func saveCityGuide(_ guide: CityGuide) {
        let file = baseDir.appendingPathComponent("guide_\(guide.tripId)_\(guide.nodeKey).json")
        if let data = try? encoder.encode(guide) {
            try? data.write(to: file, options: .atomic)
        }
    }

    public func loadCityGuide(tripId: String, nodeKey: String) -> CityGuide? {
        let file = baseDir.appendingPathComponent("guide_\(tripId)_\(nodeKey).json")
        guard let data = try? Data(contentsOf: file) else { return nil }
        return try? decoder.decode(CityGuide.self, from: data)
    }

    public func saveTrips(_ trips: [TripDetail]) {
        let file = baseDir.appendingPathComponent("trips_list.json")
        if let data = try? encoder.encode(trips) {
            try? data.write(to: file, options: .atomic)
        }
    }

    public func loadTrips() -> [TripDetail] {
        let file = baseDir.appendingPathComponent("trips_list.json")
        guard let data = try? Data(contentsOf: file),
              let trips = try? decoder.decode([TripDetail].self, from: data) else {
            return []
        }
        return trips
    }
}
