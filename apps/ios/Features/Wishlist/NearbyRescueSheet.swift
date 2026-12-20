import SwiftUI
import CoreLocation

/// V3.0 3-Second In-Trip Contextual Rescue Sheet:
/// Instant nearby FOOD / INDOOR / NEXT spot lookup without breaking the trip.
public struct NearbyRescueSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    public let tripId: String
    public let nodeKey: String
    public let cityName: String
    public let fallbackLat: Double
    public let fallbackLng: Double

    @State private var locationManager = LocationManager()
    @State private var selectedMode: String = "FOOD"
    @State private var spots: [NearbyRescueSpot] = []
    @State private var isLoading = false

    private let modes: [(code: String, label: String, icon: String)] = [
        ("FOOD", "附近吃啥", "fork.knife"),
        ("INDOOR", "室内备选", "building.columns"),
        ("NEXT", "下一站", "location.north.line")
    ]

    public init(tripId: String, nodeKey: String, cityName: String, fallbackLat: Double, fallbackLng: Double) {
        self.tripId = tripId
        self.nodeKey = nodeKey
        self.cityName = cityName
        self.fallbackLat = fallbackLat
        self.fallbackLng = fallbackLng
    }

    public var body: some View {
        NavigationStack {
            ZStack {
                AppAmbientBackground()

                VStack(spacing: 12) {
                    // 3-Mode capsule switcher
                    HStack(spacing: 8) {
                        ForEach(modes, id: \.code) { m in
                            let active = selectedMode == m.code
                            Button {
                                selectedMode = m.code
                                Task { await loadRescue() }
                            } label: {
                                HStack(spacing: 5) {
                                    Image(systemName: m.icon)
                                        .font(.system(size: 12, weight: .bold))
                                    Text(m.label)
                                        .font(.system(size: 13, weight: .bold))
                                }
                                .foregroundStyle(active ? .white : AppColor.textPrimary)
                                .frame(maxWidth: .infinity)
                                .frame(height: 38)
                                .background(active ? AppColor.primaryGradient : LinearGradient(colors: [AppColor.surfaceCard, AppColor.surfaceCard], startPoint: .leading, endPoint: .trailing))
                                .clipShape(Capsule())
                                .shadow(color: active ? AppColor.shadowPrimary : AppColor.shadowCard, radius: 6, x: 0, y: 2)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.top, 8)

                    ScrollView(showsIndicators: false) {
                        if isLoading {
                            ProgressView().padding(.top, 40)
                        } else if spots.isEmpty {
                            Text("附近暂无推荐")
                                .font(AppFont.bodyMd)
                                .foregroundStyle(AppColor.textSecondary)
                                .padding(.top, 48)
                        } else {
                            LazyVStack(spacing: 10) {
                                ForEach(spots) { spot in
                                    HStack(spacing: 10) {
                                        VStack(alignment: .leading, spacing: 4) {
                                            HStack(spacing: 6) {
                                                Text(spot.title)
                                                    .font(.system(size: 15, weight: .bold))
                                                    .foregroundStyle(AppColor.textPrimary)
                                                    .lineLimit(1)
                                                if spot.source == "WISHLIST" {
                                                    AppTag("心愿", tone: .warning)
                                                }
                                            }
                                            HStack(spacing: 6) {
                                                if let km = spot.distanceKm {
                                                    Text(km < 1.0 ? "\(Int(km * 1000))m" : String(format: "%.1fkm", km))
                                                        .font(.system(size: 12, weight: .bold))
                                                        .foregroundStyle(AppColor.primary)
                                                }
                                                if let sum = spot.summary, !sum.isEmpty {
                                                    Text(sum)
                                                        .font(.system(size: 12))
                                                        .foregroundStyle(AppColor.textSecondary)
                                                        .lineLimit(1)
                                                }
                                            }
                                        }
                                        Spacer()

                                        NavigationLink {
                                            InAppNavigationView(
                                                destinationName: spot.title,
                                                destinationCoordinate: CLLocationCoordinate2D(latitude: spot.latitude, longitude: spot.longitude),
                                                subtitle: cityName
                                            )
                                        } label: {
                                            Label("导航", systemImage: "location.north.line.fill")
                                                .font(.system(size: 12, weight: .bold))
                                                .foregroundStyle(.white)
                                                .padding(.horizontal, 12)
                                                .frame(height: 32)
                                                .background(AppColor.primary)
                                                .clipShape(Capsule())
                                        }
                                        .buttonStyle(.plain)
                                    }
                                    .padding(12)
                                    .background(AppColor.surfaceCard)
                                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                    .shadow(color: AppColor.shadowCard, radius: 6, x: 0, y: 2)
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.bottom, 24)
                        }
                    }
                }
            }
            .navigationTitle("临场锦囊")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task {
                locationManager.requestSingleLocation()
                try? await Task.sleep(nanoseconds: 300_000_000)
                await loadRescue()
            }
        }
    }

    private func loadRescue() async {
        isLoading = true
        defer { isLoading = false }
        let lat = locationManager.currentLocation?.coordinate.latitude ?? fallbackLat
        let lng = locationManager.currentLocation?.coordinate.longitude ?? fallbackLng
        do {
            try await appState.ensureAuthenticated()
            spots = try await appState.apiClient.fetchNearbyRescue(
                tripId: tripId,
                nodeKey: nodeKey,
                lat: lat,
                lng: lng,
                mode: selectedMode
            )
        } catch {
            spots = []
        }
    }
}
