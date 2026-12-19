import Foundation
import Observation

public enum AppTab: Int, CaseIterable {
    case home = 0
    case chat = 1
    case trips = 2
    case profile = 3

    public var title: String {
        switch self {
        case .home: return "首页"
        case .chat: return "聊天"
        case .trips: return "行程"
        case .profile: return "我的"
        }
    }

    public var icon: String {
        switch self {
        case .home: return "house.fill"
        case .chat: return "bubble.left.and.bubble.right.fill"
        case .trips: return "map.fill"
        case .profile: return "person.fill"
        }
    }
}

@MainActor
@Observable
public final class AppState {
    private static let baseURLKey = "qinglv_server_base_url"
    private static let tokenKey = "qinglv_access_token"
    private static let refreshTokenKey = "qinglv_refresh_token"
    private static let offlineModeKey = "qinglv_offline_demo_mode"
    private static let currentCityKey = "qinglv_current_city"

    public var selectedTab: AppTab = .home
    public var pendingChatPrompt: String? = nil
    public var isLoggedIn: Bool = false
    public var isCheckingSession: Bool = false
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
        userId: "",
        username: "",
        displayName: "旅行者",
        preferences: UserPreference(
            homeCity: nil,
            budgetPref: "MODERATE",
            transportPref: "RAIL_FIRST",
            pacePref: "MODERATE",
            interests: []
        )
    )
    public var trips: [TripDetail] = []
    public var latestConfirmedTrip: TripDetail?
    public var footprintSummary: FootprintSummary?
    public var localCheckins: [CheckinRecord] = []
    public var localPhotos: [TravelPhoto] = []
    public let apiClient: APIClient

    public init() {
        let savedURL = UserDefaults.standard.string(forKey: Self.baseURLKey)
        let resolvedURL = (savedURL != nil && !savedURL!.isEmpty) ? savedURL! : APIClient.defaultBaseURL
        self.serverBaseURL = resolvedURL
        self.useOfflineDemoMode = UserDefaults.standard.bool(forKey: Self.offlineModeKey)
        self.apiClient = APIClient(baseURL: resolvedURL)
        if let savedCity = UserDefaults.standard.string(forKey: Self.currentCityKey), !savedCity.isEmpty {
            self.currentCity = savedCity
        }
        if let savedToken = UserDefaults.standard.string(forKey: Self.tokenKey), !savedToken.isEmpty {
            self.apiClient.accessToken = savedToken
            self.isLoggedIn = true
        }
        if let savedRefresh = UserDefaults.standard.string(forKey: Self.refreshTokenKey), !savedRefresh.isEmpty {
            self.apiClient.refreshToken = savedRefresh
        }
        self.apiClient.onTokenRefreshed = { access, refresh in
            UserDefaults.standard.set(access, forKey: Self.tokenKey)
            UserDefaults.standard.set(refresh, forKey: Self.refreshTokenKey)
        }
        self.apiClient.onSessionExpired = { [weak self] in
            Task { @MainActor in
                self?.clearLocalSession()
            }
        }
    }

    public func bootstrapSession() async {
        // Meituan-style automatic location detection on every app launch
        Task { await autoLocateCity(force: false) }

        guard !useOfflineDemoMode else { return }
        isCheckingSession = true
        connectionError = nil
        defer { isCheckingSession = false }

        capabilities = try? await apiClient.fetchCapabilities()

        let hasAccess = !(apiClient.accessToken ?? "").isEmpty
        let hasRefresh = !(apiClient.refreshToken ?? "").isEmpty
        guard hasAccess || hasRefresh else {
            isLoggedIn = false
            return
        }

        do {
            // Proactively slide the 30-day session window on app launch if refresh token is present
            if !hasAccess && hasRefresh {
                _ = try await apiClient.refreshSessionToken()
            }
            let me = try await apiClient.fetchMe()
            currentUser = me
            isLoggedIn = true
            await refreshTrips()
            await refreshFootprints()
        } catch {
            // Token expired or invalid -> require fresh login (never stay stuck on 401/403)
            if let nsErr = error as NSError?,
               (nsErr.code == 40100 || nsErr.code == 40101 || nsErr.code == 401 || nsErr.code == 403) {
                clearLocalSession()
            } else {
                connectionError = "连接 \(serverBaseURL) 失败：\(error.localizedDescription)"
            }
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
        isLoggedIn = false
        throw NSError(domain: "TripAPI", code: 401, userInfo: [NSLocalizedDescriptionKey: "请先登录后再继续操作"])
    }

    public func login(username: String, password: String) async throws {
        let data = try await apiClient.login(username: username, password: password)
        currentUser = data.user
        isLoggedIn = true
        connectionError = nil
        UserDefaults.standard.set(data.accessToken, forKey: Self.tokenKey)
        UserDefaults.standard.set(data.refreshToken, forKey: Self.refreshTokenKey)
        await refreshTrips()
        await refreshFootprints()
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
        UserDefaults.standard.set(data.refreshToken, forKey: Self.refreshTokenKey)
        await refreshTrips()
        await refreshFootprints()
    }

    public func updateTripDetails(tripId: String, title: String, startDate: String?, endDate: String?) async throws -> TripDetail {
        let updated = try await apiClient.updateTrip(tripId: tripId, title: title, startDate: startDate, endDate: endDate)
        if let idx = trips.firstIndex(where: { $0.tripId == tripId }) {
            trips[idx] = updated
        }
        if latestConfirmedTrip?.tripId == tripId {
            latestConfirmedTrip = updated
        }
        return updated
    }

    public func deleteTrip(tripId: String) async throws {
        if !useOfflineDemoMode {
            try await apiClient.deleteTrip(tripId: tripId)
        }
        trips.removeAll { $0.tripId == tripId }
        if latestConfirmedTrip?.tripId == tripId {
            latestConfirmedTrip = trips.first
        }
    }

    public func updateUserPreferences(
        budgetPref: String,
        transportPref: String,
        pacePref: String,
        schedulePreset: String? = nil,
        dailyStartTime: String? = nil,
        dailyEndTime: String? = nil
    ) async throws {
        let updated = try await apiClient.updatePreferences(
            budgetPref: budgetPref,
            transportPref: transportPref,
            pacePref: pacePref,
            schedulePreset: schedulePreset,
            dailyStartTime: dailyStartTime,
            dailyEndTime: dailyEndTime,
            interests: currentUser.preferences.interests
        )
        currentUser.preferences = updated
    }

    public func logout() async {
        if !useOfflineDemoMode, apiClient.accessToken != nil {
            try? await apiClient.logout()
        }
        clearLocalSession()
    }

    private func clearLocalSession() {
        apiClient.accessToken = nil
        apiClient.refreshToken = nil
        isLoggedIn = false
        trips = []
        latestConfirmedTrip = nil
        footprintSummary = nil
        selectedTab = .home
        UserDefaults.standard.removeObject(forKey: Self.tokenKey)
        UserDefaults.standard.removeObject(forKey: Self.refreshTokenKey)
    }

    public func refreshTrips() async {
        guard !useOfflineDemoMode, isLoggedIn else { return }
        do {
            let remote = try await apiClient.listTrips()
            trips = remote
            latestConfirmedTrip = remote.first
            connectionError = nil
        } catch {
            if let nsErr = error as NSError?, (nsErr.code == 40100 || nsErr.code == 40101 || nsErr.code == 401) {
                clearLocalSession()
                return
            }
            connectionError = "获取行程列表失败：\(error.localizedDescription)"
        }
    }

    public func refreshFootprints() async {
        guard !useOfflineDemoMode, isLoggedIn else { return }
        if let remote = try? await apiClient.fetchFootprints() {
            footprintSummary = remote
        }
    }

    public func upsertTripInMemory(_ updated: TripDetail) {
        if let idx = trips.firstIndex(where: { $0.tripId == updated.tripId }) {
            trips[idx] = updated
        } else {
            trips.insert(updated, at: 0)
        }
        if updated.isOngoing || latestConfirmedTrip?.tripId == updated.tripId {
            latestConfirmedTrip = updated
        }
    }

    public func checkTripConflict(startDate: String?, endDate: String?, excludeTripId: String? = nil) async -> TripConflictItem? {
        if !useOfflineDemoMode {
            if let remote = try? await apiClient.checkTripConflict(startDate: startDate, endDate: endDate, excludeTripId: excludeTripId) {
                return remote
            }
        }
        // Local fallback check
        if let active = trips.first(where: { $0.isOngoing && $0.tripId != excludeTripId }) {
            return TripConflictItem(
                hasConflict: true,
                conflictType: "ACTIVE_TRIP",
                conflictTripId: active.tripId,
                conflictTripTitle: active.title,
                conflictTripState: active.state,
                conflictStartDate: active.startDate,
                conflictEndDate: active.endDate,
                message: "当前有正在进行的行程「\(active.title)」，是否切换为新行程？（原行程将暂停保留）"
            )
        }
        return nil
    }

    public func startTrip(tripId: String, replaceActive: Bool = true) async throws -> TripDetail {
        if !useOfflineDemoMode {
            let updated = try await apiClient.startTrip(tripId: tripId, replaceActive: replaceActive)
            await refreshTrips()
            upsertTripInMemory(updated)
            return updated
        }
        guard let existing = trips.first(where: { $0.tripId == tripId }) else {
            throw NSError(domain: "TripApp", code: 404, userInfo: [NSLocalizedDescriptionKey: "行程不存在"])
        }
        let updated = TripDetail(
            tripId: existing.tripId,
            title: existing.title,
            state: "ACTIVE",
            currentVersion: existing.currentVersion,
            startDate: existing.startDate,
            endDate: existing.endDate,
            totalDays: existing.totalDays,
            budgetMin: existing.budgetMin,
            budgetMax: existing.budgetMax,
            routeSummary: existing.routeSummary,
            themeName: existing.themeName,
            themeIllustrationUrl: existing.themeIllustrationUrl,
            themeColorHex: existing.themeColorHex,
            routeTopology: existing.routeTopology,
            startedAt: ISO8601DateFormatter().string(from: Date()),
            endedAt: nil,
            activeStopId: existing.activeStopId,
            activePhase: "DEPARTING",
            stops: existing.stops,
            legs: existing.legs,
            hotels: existing.hotels
        )
        upsertTripInMemory(updated)
        return updated
    }

    public func pauseTrip(tripId: String) async throws -> TripDetail {
        let updated = try await apiClient.pauseTrip(tripId: tripId)
        upsertTripInMemory(updated)
        return updated
    }

    public func finishTrip(tripId: String) async throws -> TripDetail {
        let updated = try await apiClient.finishTrip(tripId: tripId)
        upsertTripInMemory(updated)
        return updated
    }

    public func updateTripExecution(tripId: String, activePhase: String?, activeStopId: String?) async throws -> TripDetail {
        let updated = try await apiClient.updateTripExecution(tripId: tripId, activePhase: activePhase, activeStopId: activeStopId)
        upsertTripInMemory(updated)
        return updated
    }

    private let confirmedPlanTripsKey = "qinglv.confirmedPlanTrips.v1"

    public func confirmedTrip(for plan: PlanCandidate) -> TripDetail? {
        let map = UserDefaults.standard.dictionary(forKey: confirmedPlanTripsKey) as? [String: String] ?? [:]
        if let mappedTripId = map[plan.planId],
           let exact = trips.first(where: { $0.tripId == mappedTripId }) {
            return exact
        }
        return trips.first(where: {
            $0.totalDays == plan.payload.totalDays
                && $0.routeSummary == plan.payload.routeSummary
                && $0.state != "CANCELLED"
        })
    }

    private func recordConfirmedPlan(planId: String, tripId: String) {
        var map = UserDefaults.standard.dictionary(forKey: confirmedPlanTripsKey) as? [String: String] ?? [:]
        map[planId] = tripId
        UserDefaults.standard.set(map, forKey: confirmedPlanTripsKey)
    }

    public func confirmTrip(from plan: PlanCandidate, customTitle: String? = nil, replaceActiveTrip: Bool = false) async -> TripDetail {
        if !useOfflineDemoMode {
            do {
                try await ensureAuthenticated()
                let remote = try await apiClient.createTrip(planId: plan.planId, title: customTitle, replaceActiveTrip: replaceActiveTrip)
                if replaceActiveTrip {
                    await refreshTrips()
                }
                upsertTripInMemory(remote)
                recordConfirmedPlan(planId: plan.planId, tripId: remote.tripId)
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
                nodeType: n.nodeType,
                parentCityName: n.parentCityName,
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
