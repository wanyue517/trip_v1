import Foundation
import Observation

public enum AppTab: Int, CaseIterable {
    case home = 0
    case trips = 1
    case footprints = 2
    case profile = 3

    public var title: String {
        switch self {
        case .home: return "首页"
        case .trips: return "行程"
        case .footprints: return "足迹"
        case .profile: return "我的"
        }
    }

    public var icon: String {
        switch self {
        case .home: return "safari.fill"
        case .trips: return "suitcase.rolling.fill"
        case .footprints: return "map.fill"
        case .profile: return "person.fill"
        }
    }
}

@MainActor
@Observable
public final class AppState {
    private static let baseURLKey = "qinglv_server_base_url"
    private static let tokenKey = "qinglv_access_token"
    private static let offlineModeKey = "qinglv_offline_demo_mode"
    private static let currentCityKey = "qinglv_current_city"

    public var selectedTab: AppTab = .home
    public var isLoggedIn: Bool = false
    public var currentCity: String = ""
    public var isLocatingCity: Bool = false
    public var isCityManuallySelected: Bool = false
    private let locationManager = LocationManager()
    public var useOfflineDemoMode: Bool {
        didSet { UserDefaults.standard.set(useOfflineDemoMode, forKey: Self.offlineModeKey) }
    }
    public var serverBaseURL: String {
        didSet {
            apiClient.baseURL = serverBaseURL
            UserDefaults.standard.set(serverBaseURL, forKey: Self.baseURLKey)
        }
    }
    public var capabilities: SystemCapabilities?
    public var connectionError: String?
    public var isConnecting: Bool = false

    public var currentUser = UserProfile(
        userId: "1001",
        username: "linxia",
        displayName: "林夏",
        preferences: UserPreference(
            homeCity: "武汉",
            budgetPref: "MODERATE",
            transportPref: "RAIL_FIRST",
            pacePref: "RELAXED",
            interests: ["美食", "大熊猫", "自然"]
        )
    )
    public var trips: [TripDetail] = []
    public var latestConfirmedTrip: TripDetail?
    public var localCheckins: [CheckinRecord] = []
    public var localPhotos: [TravelPhoto] = []
    public let apiClient: APIClient

    public init() {
        let savedURL = UserDefaults.standard.string(forKey: Self.baseURLKey)
        let resolvedURL = (savedURL != nil && !savedURL!.isEmpty) ? savedURL! : APIClient.defaultBaseURL
        self.serverBaseURL = resolvedURL
        self.useOfflineDemoMode = UserDefaults.standard.bool(forKey: Self.offlineModeKey) // defaults to false (real backend)
        self.apiClient = APIClient(baseURL: resolvedURL)
        if let savedCity = UserDefaults.standard.string(forKey: Self.currentCityKey), !savedCity.isEmpty {
            self.currentCity = savedCity
        }
        if let savedToken = UserDefaults.standard.string(forKey: Self.tokenKey), !savedToken.isEmpty {
            self.apiClient.accessToken = savedToken
            self.isLoggedIn = true
        }
    }

    public func bootstrapSession() async {
        // Meituan-style automatic location detection on every app launch
        Task { await autoLocateCity(force: false) }

        guard !useOfflineDemoMode else { return }
        isConnecting = true
        connectionError = nil
        defer { isConnecting = false }

        do {
            capabilities = try await apiClient.fetchCapabilities()
            try await ensureAuthenticated()
            await refreshTrips()
        } catch {
            connectionError = "连接 \(serverBaseURL) 失败：\(error.localizedDescription)"
        }
    }

    public func autoLocateCity(force: Bool = false) async {
        if isCityManuallySelected && !force { return }
        isLocatingCity = true
        defer { isLocatingCity = false }
        if let detected = await locationManager.detectCurrentCity(), !detected.isEmpty {
            currentCity = detected
            isCityManuallySelected = false
            UserDefaults.standard.set(detected, forKey: Self.currentCityKey)
        }
    }

    public func selectCityManually(_ city: String) {
        let cleaned = city.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "市", with: "")
        guard !cleaned.isEmpty else { return }
        currentCity = cleaned
        isCityManuallySelected = true
        UserDefaults.standard.set(cleaned, forKey: Self.currentCityKey)
    }

    public func ensureAuthenticated() async throws {
        if let token = apiClient.accessToken, !token.isEmpty {
            isLoggedIn = true
            return
        }
        try await login(username: "linxia", password: "123456")
    }

    public func login(username: String, password: String) async throws {
        let data = try await apiClient.login(username: username, password: password)
        currentUser = data.user
        isLoggedIn = true
        connectionError = nil
        UserDefaults.standard.set(data.accessToken, forKey: Self.tokenKey)
        await refreshTrips()
    }

    public func register(username: String, password: String, displayName: String, inviteCode: String) async throws {
        let data = try await apiClient.register(
            username: username,
            password: password,
            displayName: displayName,
            inviteCode: inviteCode
        )
        currentUser = data.user
        isLoggedIn = true
        connectionError = nil
        UserDefaults.standard.set(data.accessToken, forKey: Self.tokenKey)
        await refreshTrips()
    }

    public func logout() {
        apiClient.accessToken = nil
        isLoggedIn = false
        trips = []
        UserDefaults.standard.removeObject(forKey: Self.tokenKey)
    }

    public func refreshTrips() async {
        guard !useOfflineDemoMode else { return }
        do {
            try await ensureAuthenticated()
            let remote = try await apiClient.listTrips()
            trips = remote
            latestConfirmedTrip = remote.first
            connectionError = nil
        } catch {
            // If saved token expired, retry once with fresh login
            if let nsErr = error as NSError?, (nsErr.code == 40100 || nsErr.code == 40101 || nsErr.code == 401) {
                apiClient.accessToken = nil
                UserDefaults.standard.removeObject(forKey: Self.tokenKey)
                if (try? await login(username: currentUser.username, password: "123456")) != nil {
                    if let retried = try? await apiClient.listTrips() {
                        trips = retried
                        latestConfirmedTrip = retried.first
                        return
                    }
                }
            }
            connectionError = "获取行程列表失败：\(error.localizedDescription)"
        }
    }

    public func confirmTrip(from plan: PlanCandidate, customTitle: String? = nil) async -> TripDetail {
        if !useOfflineDemoMode {
            do {
                try await ensureAuthenticated()
                let remote = try await apiClient.createTrip(planId: plan.planId, title: customTitle)
                trips.insert(remote, at: 0)
                latestConfirmedTrip = remote
                connectionError = nil
                return remote
            } catch {
                connectionError = "创建正式行程失败：\(error.localizedDescription)"
            }
        }
        let stops = plan.payload.nodes.enumerated().map { idx, n in
            CityStopItem(
                nodeKey: n.key,
                seq: idx + 1,
                cityCode: n.cityCode,
                displayName: n.name,
                province: n.province,
                role: n.role,
                source: n.source,
                required: n.required,
                stayNights: n.stayNights,
                latitude: n.latitude,
                longitude: n.longitude,
                crs: n.crs,
                highlights: n.highlights
            )
        }
        let legs = plan.payload.legs.map { l in
            TransportLegItem(
                legKey: l.key,
                fromNodeKey: l.fromKey,
                toNodeKey: l.toKey,
                fromName: l.fromName,
                toName: l.toName,
                mode: l.mode,
                fromStation: l.fromStation,
                toStation: l.toStation,
                durationMin: l.durationMinutes,
                priceMin: l.priceMin,
                priceMax: l.priceMax,
                verification: l.verification,
                geometryType: l.geometryType
            )
        }
        let trip = TripDetail(
            tripId: "trip_\(Int(Date().timeIntervalSince1970))",
            title: customTitle ?? plan.payload.title,
            state: "READY",
            currentVersion: 1,
            startDate: plan.payload.startDate ?? "2026-12-18",
            endDate: plan.payload.endDate ?? "2026-12-22",
            totalDays: plan.payload.totalDays,
            budgetMin: plan.payload.budget.totalMin,
            budgetMax: plan.payload.budget.totalMax,
            routeSummary: plan.payload.routeSummary,
            stops: stops,
            legs: legs
        )
        trips.insert(trip, at: 0)
        latestConfirmedTrip = trip
        return trip
    }
}
