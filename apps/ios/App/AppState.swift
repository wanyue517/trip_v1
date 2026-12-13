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
    public var selectedTab: AppTab = .home
    public var isLoggedIn: Bool = true // Demo-ready out of the box on iOS unsigned IPA
    public var useOfflineDemoMode: Bool = true
    public var serverBaseURL: String = "http://127.0.0.1:8080" {
        didSet { apiClient.baseURL = serverBaseURL }
    }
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
        self.apiClient = APIClient(baseURL: "http://127.0.0.1:8080")
        self.trips = [Self.sampleTrip()]
    }

    public func confirmTrip(from plan: PlanCandidate, customTitle: String? = nil) async -> TripDetail {
        if !useOfflineDemoMode {
            do {
                let remote = try await apiClient.createTrip(planId: plan.planId, title: customTitle)
                trips.insert(remote, at: 0)
                latestConfirmedTrip = remote
                return remote
            } catch {
                // Fall back seamlessly if server is unreachable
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

    private static func sampleTrip() -> TripDetail {
        TripDetail(
            tripId: "trip_sample_01",
            title: "川渝初冬漫游",
            state: "READY",
            currentVersion: 1,
            startDate: "2026-12-18",
            endDate: "2026-12-22",
            totalDays: 5,
            budgetMin: 2480,
            budgetMax: 2960,
            routeSummary: "武汉 → 成都 → 乐山 → 重庆",
            stops: [
                CityStopItem(nodeKey: "n1", seq: 1, cityCode: "420100", displayName: "武汉", province: "湖北省", role: "ORIGIN", source: "user_intent", required: true, stayNights: 0, latitude: 30.5928, longitude: 114.3055, crs: "GCJ-02", highlights: ["出发地"]),
                CityStopItem(nodeKey: "n2", seq: 2, cityCode: "510100", displayName: "成都", province: "四川省", role: "VISIT", source: "user_intent", required: true, stayNights: 2, latitude: 30.5728, longitude: 104.0668, crs: "GCJ-02", highlights: ["大熊猫繁育研究基地", "人民公园茶馆"]),
                CityStopItem(nodeKey: "n3", seq: 3, cityCode: "511100", displayName: "乐山", province: "四川省", role: "VISIT", source: "ai_recommended", required: false, stayNights: 1, latitude: 29.5521, longitude: 103.7656, crs: "GCJ-02", highlights: ["乐山大佛", "张公桥跷脚牛肉"]),
                CityStopItem(nodeKey: "n4", seq: 4, cityCode: "500100", displayName: "重庆", province: "重庆市", role: "VISIT", source: "user_intent", required: true, stayNights: 1, latitude: 29.5630, longitude: 106.5516, crs: "GCJ-02", highlights: ["洪崖洞夜景", "李子坝轻轨"])
            ],
            legs: [
                TransportLegItem(legKey: "l1", fromNodeKey: "n1", toNodeKey: "n2", fromName: "武汉", toName: "成都", mode: "RAIL", fromStation: "汉口站", toStation: "成都东站", durationMin: 465, priceMin: 432, priceMax: 498, verification: "VERIFIED_REFERENCE", geometryType: "SCHEMATIC"),
                TransportLegItem(legKey: "l2", fromNodeKey: "n2", toNodeKey: "n3", fromName: "成都", toName: "乐山", mode: "RAIL", fromStation: "成都东站", toStation: "乐山站", durationMin: 50, priceMin: 54, priceMax: 68, verification: "VERIFIED_REFERENCE", geometryType: "SCHEMATIC"),
                TransportLegItem(legKey: "l3", fromNodeKey: "n3", toNodeKey: "n4", fromName: "乐山", toName: "重庆", mode: "RAIL", fromStation: "乐山站", toStation: "重庆西站", durationMin: 125, priceMin: 148, priceMax: 182, verification: "VERIFIED_REFERENCE", geometryType: "SCHEMATIC")
            ]
        )
    }
}
