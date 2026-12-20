import Foundation

// MARK: - API Envelope
public struct APIResponse<T: Decodable>: Decodable {
    public let code: Int
    public let message: String
    public let requestId: String?
    public let data: T?
}

// MARK: - Auth & User
public struct AuthTokenData: Decodable {
    public let accessToken: String
    public let refreshToken: String
    public let expiresInSeconds: Int
    public let user: UserProfile
}

public struct UserProfile: Codable, Identifiable {
    public var id: String { userId }
    public let userId: String
    public let username: String
    public var displayName: String
    public var avatarUrl: String?
    public var coverUrl: String?
    public var bio: String?
    public var departureHabit: String?
    public var preferences: UserPreference
}

public struct UserPreference: Codable {
    public var homeCity: String?
    public var budgetPref: String?
    public var transportPref: String?
    public var pacePref: String?
    public var schedulePreset: String?
    public var dailyStartTime: String?
    public var dailyEndTime: String?
    public var cityTransitPref: String?
    public var interests: [String]?
}

// MARK: - Places
public struct PlaceCandidate: Codable, Identifiable, Hashable {
    public var id: String { cityCode }
    public let cityCode: String
    public let name: String
    public let province: String
    public let region: String?
    public let latitude: Double
    public let longitude: Double
    public let crs: String?
    public let highlights: [String]?
    public let tags: [String]?
}

// MARK: - Travel Intent & Agent Structured Messages
public struct TravelIntent: Codable {
    public var origin: String?
    public var originCode: String?
    public var mustVisit: [String]
    public var excluded: [String]
    public var startDate: String?
    public var endDate: String?
    public var days: Int?
    public var returnMode: String
    public var travelers: Int
    public var travelersAssumed: Bool
    public var budgetMax: Double?
    public var forbiddenModes: [String]
    public var pace: String
    public var interests: [String]
    public var missingFields: [String]
    public var assumptions: [String]
}

public struct ConversationItem: Codable, Identifiable {
    public var id: String { conversationId }
    public let conversationId: String
    public let title: String
    public let routePreview: String?
}

public struct IntentChip: Codable, Identifiable {
    public var id: String { key + label }
    public let key: String
    public let label: String
    public let tone: String
    public let removable: Bool
}

public struct DatePreset: Codable, Identifiable {
    public var id: String { label }
    public let label: String
    public let days: Int
}

public struct FollowupSuggestion: Codable, Identifiable {
    public var id: String { label }
    public let label: String
    public let prompt: String
}

public struct PlanningStageItem: Codable, Identifiable {
    public var id: String { code }
    public let code: String
    public let label: String
}

public struct RegionComboOption: Codable, Identifiable {
    public let id: String
    public let title: String
    public let tag: String
    public let cities: [String]
    public let days: Int
    public let reason: String
}

public struct HomeBannerItem: Codable, Identifiable {
    public let id: Int64
    public let title: String
    public let subtitle: String?
    public let imageUrl: String?
    public let gradientStart: String?
    public let gradientEnd: String?
    public let actionPrompt: String
}

public struct CityLandmarkItem: Codable, Identifiable {
    public var id: String { landmarkId }
    public let landmarkId: String
    public let cityName: String
    public let name: String
    public let category: String
    public let summary: String
    public let imageUrl: String?
    public let ticketInfo: String
    public let openHours: String
    public let durationMin: Int
    public let latitude: Double?
    public let longitude: Double?
    public let source: String
}

public struct AaSettlementItem: Codable {
    public let totalSpent: Double
    public let memberCount: Int
    public let perPerson: Double
    public let transfers: [AaTransferItem]
}

public struct AaTransferItem: Codable, Identifiable {
    public var id: String { "\(fromUser)_\(toUser)_\(amount)" }
    public let fromUser: String
    public let toUser: String
    public let amount: Double
}

public struct TripRecapItem: Codable {
    public let tripId: String
    public let title: String
    public let totalDays: Int
    public let budgetMin: Double?
    public let budgetMax: Double?
    public let totalSpent: Double
    public let budgetSaved: Double
    public let expenseCount: Int
    public let byCategory: [String: Double]
}

public struct UnifiedPlaceSearchResponse: Codable {
    public let query: String
    public let source: String
    public let provinces: [UnifiedProvinceResult]
    public let cities: [UnifiedCityResult]
    public let pois: [UnifiedPoiResult]
}

public struct UnifiedProvinceResult: Codable, Identifiable {
    public var id: String { province }
    public let province: String
    public let cityCount: Int
    public let cities: [UnifiedCityResult]
}

public struct UnifiedCityResult: Codable, Identifiable {
    public var id: String { cityCode ?? cityName }
    public let cityCode: String?
    public let cityName: String
    public let province: String?
    public let region: String?
    public let latitude: Double?
    public let longitude: Double?
    public let popularScore: Int?
    public let intro: String?
}

public struct UnifiedPoiResult: Codable, Identifiable {
    public var id: String { poiId }
    public let poiId: String
    public let title: String
    public let anchorName: String?
    public let cityName: String
    public let province: String?
    public let category: String?
    public let poiType: String?
    public let routeAnchor: Bool
    public let selectValue: String
    public let latitude: Double?
    public let longitude: Double?
}

public enum AgentBlockContent: Equatable {
    case text(String)
    case intentSummary(title: String, statusBadge: String, chips: [IntentChip])
    case locationPicker(field: String, title: String, subtitle: String, multiSelect: Bool, allowCurrentLocation: Bool, cities: [PlaceCandidate])
    case datePicker(field: String, title: String, subtitle: String, defaultStartDate: String, presets: [DatePreset])
    case regionRecommendList(region: String, days: Int, origin: String?, combos: [RegionComboOption])
    case planningProgress(jobId: String, stage: String, message: String, stages: [PlanningStageItem])
    case planCandidateList(jobId: String, summary: String, plans: [PlanCandidate])
    case followupSuggestions([FollowupSuggestion])
    case errorStatus(icon: String, title: String, subtitle: String, canRetry: Bool)

    public static func == (lhs: AgentBlockContent, rhs: AgentBlockContent) -> Bool {
        switch (lhs, rhs) {
        case (.text(let a), .text(let b)): return a == b
        case (.planningProgress(let j1, let s1, _, _), .planningProgress(let j2, let s2, _, _)):
            return j1 == j2 && s1 == s2
        case (.planCandidateList(let j1, _, let p1), .planCandidateList(let j2, _, let p2)):
            return j1 == j2 && p1.count == p2.count
        default: return false
        }
    }
}

public struct AgentBlockItem: Identifiable {
    public let id: String
    public let blockType: String
    public let content: AgentBlockContent

    public init(id: String = UUID().uuidString, blockType: String, content: AgentBlockContent) {
        self.id = id
        self.blockType = blockType
        self.content = content
    }
}

public struct AgentMessageItem: Identifiable {
    public let id: String
    public let role: String // USER, ASSISTANT
    public let content: String
    public var blocks: [AgentBlockItem]
    public let createdAt: Date

    public init(id: String = UUID().uuidString, role: String, content: String, blocks: [AgentBlockItem], createdAt: Date = Date()) {
        self.id = id
        self.role = role
        self.content = content
        self.blocks = blocks
        self.createdAt = createdAt
    }
}

// MARK: - Plan Candidates
public struct PlanCandidate: Codable, Identifiable, Hashable {
    public var id: String { planId }
    public let planId: String
    public let jobId: String
    public let strategy: String
    public let validationState: String
    public let state: String
    public let payload: PlanPayload

    public static func == (lhs: PlanCandidate, rhs: PlanCandidate) -> Bool {
        lhs.planId == rhs.planId && lhs.payload.routeSummary == rhs.payload.routeSummary
    }

    public func hash(into hasher: inout Hasher) {
        hasher.combine(planId)
    }
}

public struct PlanPayload: Codable {
    public let schemaVersion: Int
    public let intentVersion: Int
    public let strategy: String
    public let strategyLabel: String
    public let title: String
    public let routeSummary: String
    public let reasonSummary: String
    public let tripMode: String
    public let totalDays: Int
    public let totalNights: Int
    public let totalTravelMinutes: Int
    public let transferCount: Int
    public let paceLabel: String
    public let startDate: String?
    public let endDate: String?
    public let recommendedExtraCityCount: Int
    public let score: Double
    public let nodes: [PlanNode]
    public let legs: [PlanLeg]
    public let budget: BudgetBreakdown
    public let warnings: [String]
    public let filterTags: [String]?
    public let routeTopology: String?
    public let topologyLabel: String?
    public let themeName: String?
    public let themeIllustrationUrl: String?
    public let themeColorHex: String?
    public let verificationLabel: String

    public init(
        schemaVersion: Int,
        intentVersion: Int,
        strategy: String,
        strategyLabel: String,
        title: String,
        routeSummary: String,
        reasonSummary: String,
        tripMode: String,
        totalDays: Int,
        totalNights: Int,
        totalTravelMinutes: Int,
        transferCount: Int,
        paceLabel: String,
        startDate: String?,
        endDate: String?,
        recommendedExtraCityCount: Int,
        score: Double,
        nodes: [PlanNode],
        legs: [PlanLeg],
        budget: BudgetBreakdown,
        warnings: [String],
        filterTags: [String]? = nil,
        routeTopology: String? = nil,
        topologyLabel: String? = nil,
        themeName: String? = nil,
        themeIllustrationUrl: String? = nil,
        themeColorHex: String? = nil,
        verificationLabel: String
    ) {
        self.schemaVersion = schemaVersion
        self.intentVersion = intentVersion
        self.strategy = strategy
        self.strategyLabel = strategyLabel
        self.title = title
        self.routeSummary = routeSummary
        self.reasonSummary = reasonSummary
        self.tripMode = tripMode
        self.totalDays = totalDays
        self.totalNights = totalNights
        self.totalTravelMinutes = totalTravelMinutes
        self.transferCount = transferCount
        self.paceLabel = paceLabel
        self.startDate = startDate
        self.endDate = endDate
        self.recommendedExtraCityCount = recommendedExtraCityCount
        self.score = score
        self.nodes = nodes
        self.legs = legs
        self.budget = budget
        self.warnings = warnings
        self.filterTags = filterTags
        self.routeTopology = routeTopology
        self.topologyLabel = topologyLabel
        self.themeName = themeName
        self.themeIllustrationUrl = themeIllustrationUrl
        self.themeColorHex = themeColorHex
        self.verificationLabel = verificationLabel
    }
}

public struct PlanNode: Codable, Identifiable {
    public var id: String { key }
    public let key: String
    public let cityCode: String
    public let name: String
    public let nodeType: String?
    public let parentCityName: String?
    public let province: String
    public let role: String
    public let source: String
    public let required: Bool
    public let stayNights: Int
    public let latitude: Double
    public let longitude: Double
    public let crs: String
    public let highlights: [String]?
    public let recommendationReason: String?
    public let detourMinutes: Int?
    public let detourBudgetDelta: Int?
    public let coverImageUrl: String?

    public init(
        key: String,
        cityCode: String,
        name: String,
        nodeType: String? = nil,
        parentCityName: String? = nil,
        province: String,
        role: String,
        source: String,
        required: Bool,
        stayNights: Int,
        latitude: Double,
        longitude: Double,
        crs: String,
        highlights: [String]?,
        recommendationReason: String?,
        detourMinutes: Int?,
        detourBudgetDelta: Int?,
        coverImageUrl: String?
    ) {
        self.key = key
        self.cityCode = cityCode
        self.name = name
        self.nodeType = nodeType
        self.parentCityName = parentCityName
        self.province = province
        self.role = role
        self.source = source
        self.required = required
        self.stayNights = stayNights
        self.latitude = latitude
        self.longitude = longitude
        self.crs = crs
        self.highlights = highlights
        self.recommendationReason = recommendationReason
        self.detourMinutes = detourMinutes
        self.detourBudgetDelta = detourBudgetDelta
        self.coverImageUrl = coverImageUrl
    }

    /// Clean stop title without redundant trailing "(parentCity)" when parentCityName is provided.
    public var primaryTitle: String {
        StopLabelFormatter.cleanTitle(name, parentCity: parentCityName)
    }

    /// Subtitle shown for SCENIC_ANCHOR stops (e.g. "临汾" for "小西天", "湖北·恩施" for "恩施大峡谷").
    public var anchorCityLabel: String? {
        StopLabelFormatter.anchorCityLabel(title: name, nodeType: nodeType, parentCity: parentCityName, province: province)
    }
}

enum StopLabelFormatter {
    static func cleanTitle(_ raw: String, parentCity: String?) -> String {
        let trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let parent = parentCity?.trimmingCharacters(in: .whitespacesAndNewlines), !parent.isEmpty else {
            return trimmed
        }
        for (open, close) in [("(", ")"), ("（", "）")] {
            let suffix = "\(open)\(parent)\(close)"
            if trimmed.hasSuffix(suffix) {
                let stripped = String(trimmed.dropLast(suffix.count)).trimmingCharacters(in: .whitespacesAndNewlines)
                if !stripped.isEmpty { return stripped }
            }
        }
        return trimmed
    }

    /// Subtitle shown below a stop:
    /// - SCENIC_ANCHOR: "陕西·渭南" / "湖北·恩施" / "山西·临汾" (or "北京" when province == city).
    /// - CITY: "陕西" / "湖北" (nil for municipalities/SARs where province == city).
    static func anchorCityLabel(title: String, nodeType: String?, parentCity: String?, province: String?) -> String? {
        let cleanParent = parentCity?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let rawProv = province?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""
        let cleanProv = (rawProv.isEmpty || rawProv == "中国") ? "" : rawProv
        let stripped = cleanTitle(title, parentCity: cleanParent.isEmpty ? nil : cleanParent)
        let isAnchor = nodeType?.uppercased() == "SCENIC_ANCHOR"
            || (!cleanParent.isEmpty && stripped != cleanParent)

        if isAnchor {
            guard !cleanParent.isEmpty else { return cleanProv.isEmpty ? nil : cleanProv }
            if !cleanProv.isEmpty && cleanProv != cleanParent {
                return "\(cleanProv)·\(cleanParent)"
            }
            return cleanParent
        } else {
            let cityName = cleanParent.isEmpty ? stripped : cleanParent
            guard !cleanProv.isEmpty && cleanProv != cityName else { return nil }
            return cleanProv
        }
    }
}

public struct PlanLeg: Codable, Identifiable {
    public var id: String { key }
    public let key: String
    public let fromKey: String
    public let toKey: String
    public let fromName: String
    public let toName: String
    public let mode: String
    public let fromStation: String?
    public let toStation: String?
    public let fromHubLat: Double?
    public let fromHubLng: Double?
    public let toHubLat: Double?
    public let toHubLng: Double?
    public let fromAccessMin: Int?
    public let fromAccessCost: Double?
    public let toAccessMin: Int?
    public let toAccessCost: Double?
    public let hubNote: String?
    public let durationMinutes: Int?
    public let transferBufferMinutes: Int?
    public let priceMin: Double?
    public let priceMax: Double?
    public let verification: String
    public let geometryType: String

    public init(
        key: String,
        fromKey: String,
        toKey: String,
        fromName: String,
        toName: String,
        mode: String,
        fromStation: String? = nil,
        toStation: String? = nil,
        fromHubLat: Double? = nil,
        fromHubLng: Double? = nil,
        toHubLat: Double? = nil,
        toHubLng: Double? = nil,
        fromAccessMin: Int? = nil,
        fromAccessCost: Double? = nil,
        toAccessMin: Int? = nil,
        toAccessCost: Double? = nil,
        hubNote: String? = nil,
        durationMinutes: Int? = nil,
        transferBufferMinutes: Int? = nil,
        priceMin: Double? = nil,
        priceMax: Double? = nil,
        verification: String,
        geometryType: String
    ) {
        self.key = key
        self.fromKey = fromKey
        self.toKey = toKey
        self.fromName = fromName
        self.toName = toName
        self.mode = mode
        self.fromStation = fromStation
        self.toStation = toStation
        self.fromHubLat = fromHubLat
        self.fromHubLng = fromHubLng
        self.toHubLat = toHubLat
        self.toHubLng = toHubLng
        self.fromAccessMin = fromAccessMin
        self.fromAccessCost = fromAccessCost
        self.toAccessMin = toAccessMin
        self.toAccessCost = toAccessCost
        self.hubNote = hubNote
        self.durationMinutes = durationMinutes
        self.transferBufferMinutes = transferBufferMinutes
        self.priceMin = priceMin
        self.priceMax = priceMax
        self.verification = verification
        self.geometryType = geometryType
    }
}

public struct BudgetBreakdown: Codable {
    public let currency: String
    public let scope: String
    public let transportMin: Double
    public let transportMax: Double
    public let hotelMin: Double
    public let hotelMax: Double
    public let foodAndTicketMin: Double
    public let foodAndTicketMax: Double
    public let totalMin: Double
    public let totalMax: Double
    public let complete: Bool
}

// MARK: - Confirmed Formal Trip
public struct TripDetail: Codable, Identifiable, Hashable {
    public var id: String { tripId }
    public let tripId: String
    public let title: String
    public let state: String
    public let currentVersion: Int
    public let startDate: String?
    public let endDate: String?
    public let totalDays: Int
    public let budgetMin: Double?
    public let budgetMax: Double?
    public let routeSummary: String
    public let themeName: String?
    public let themeIllustrationUrl: String?
    public let themeColorHex: String?
    public let routeTopology: String?
    public let startedAt: String?
    public let endedAt: String?
    public let activeStopId: String?
    public let activePhase: String?
    public let stops: [CityStopItem]
    public let legs: [TransportLegItem]
    public let hotels: [TripCityHotelItem]?
    public let alerts: [TripAlertItem]?

    public var isOngoing: Bool {
        state == "ACTIVE" || state == "IN_PROGRESS"
    }

    public init(
        tripId: String,
        title: String,
        state: String,
        currentVersion: Int,
        startDate: String?,
        endDate: String?,
        totalDays: Int,
        budgetMin: Double?,
        budgetMax: Double?,
        routeSummary: String,
        themeName: String? = nil,
        themeIllustrationUrl: String? = nil,
        themeColorHex: String? = nil,
        routeTopology: String? = nil,
        startedAt: String? = nil,
        endedAt: String? = nil,
        activeStopId: String? = nil,
        activePhase: String? = nil,
        stops: [CityStopItem],
        legs: [TransportLegItem],
        hotels: [TripCityHotelItem]? = nil,
        alerts: [TripAlertItem]? = nil
    ) {
        self.tripId = tripId
        self.title = title
        self.state = state
        self.currentVersion = currentVersion
        self.startDate = startDate
        self.endDate = endDate
        self.totalDays = totalDays
        self.budgetMin = budgetMin
        self.budgetMax = budgetMax
        self.routeSummary = routeSummary
        self.themeName = themeName
        self.themeIllustrationUrl = themeIllustrationUrl
        self.themeColorHex = themeColorHex
        self.routeTopology = routeTopology
        self.startedAt = startedAt
        self.endedAt = endedAt
        self.activeStopId = activeStopId
        self.activePhase = activePhase
        self.stops = stops
        self.legs = legs
        self.hotels = hotels
        self.alerts = alerts
    }

    public static func == (lhs: TripDetail, rhs: TripDetail) -> Bool {
        lhs.tripId == rhs.tripId
            && lhs.currentVersion == rhs.currentVersion
            && lhs.state == rhs.state
            && lhs.title == rhs.title
            && lhs.startDate == rhs.startDate
            && lhs.endDate == rhs.endDate
            && lhs.totalDays == rhs.totalDays
            && lhs.routeSummary == rhs.routeSummary
            && lhs.stops.count == rhs.stops.count
            && lhs.legs.count == rhs.legs.count
    }

    public func hash(into hasher: inout Hasher) {
        hasher.combine(tripId)
    }
}

public struct TripCityHotelItem: Codable, Identifiable, Hashable {
    public var id: String { hotelId }
    public let hotelId: String
    public let tripId: String?
    public let cityStopId: String?
    public let cityName: String
    public let hotelName: String
    public let address: String?
    public let latitude: Double?
    public let longitude: Double?
    public let checkInDate: String?
    public let checkOutDate: String?
    public let isDefault: Bool
    public let lastUsedAt: String?
}

public struct TripConflictItem: Codable {
    public let hasConflict: Bool
    public let conflictType: String
    public let conflictTripId: String?
    public let conflictTripTitle: String?
    public let conflictTripState: String?
    public let conflictStartDate: String?
    public let conflictEndDate: String?
    public let message: String?
}

public struct CityStopItem: Codable, Identifiable {
    public var id: String { nodeKey }
    public let nodeKey: String
    public let seq: Int
    public let cityCode: String
    public let displayName: String
    public let nodeType: String?
    public let parentCityName: String?
    public let province: String?
    public let role: String
    public let source: String
    public let required: Bool
    public let stayNights: Int
    public let latitude: Double
    public let longitude: Double
    public let crs: String
    public let highlights: [String]?
    public let customHotelName: String?
    public let customHotelLat: Double?
    public let customHotelLng: Double?
    public let coverImageUrl: String?

    public init(
        nodeKey: String,
        seq: Int,
        cityCode: String,
        displayName: String,
        nodeType: String? = nil,
        parentCityName: String? = nil,
        province: String?,
        role: String,
        source: String,
        required: Bool,
        stayNights: Int,
        latitude: Double,
        longitude: Double,
        crs: String,
        highlights: [String]?,
        customHotelName: String? = nil,
        customHotelLat: Double? = nil,
        customHotelLng: Double? = nil,
        coverImageUrl: String? = nil
    ) {
        self.nodeKey = nodeKey
        self.seq = seq
        self.cityCode = cityCode
        self.displayName = displayName
        self.nodeType = nodeType
        self.parentCityName = parentCityName
        self.province = province
        self.role = role
        self.source = source
        self.required = required
        self.stayNights = stayNights
        self.latitude = latitude
        self.longitude = longitude
        self.crs = crs
        self.highlights = highlights
        self.customHotelName = customHotelName
        self.customHotelLat = customHotelLat
        self.customHotelLng = customHotelLng
        self.coverImageUrl = coverImageUrl
    }

    /// Clean stop title without redundant trailing "(parentCity)" when parentCityName is provided.
    public var primaryTitle: String {
        StopLabelFormatter.cleanTitle(displayName, parentCity: parentCityName)
    }

    /// Subtitle shown for SCENIC_ANCHOR stops (e.g. "临汾" for "小西天", "湖北·恩施" for "恩施大峡谷").
    public var anchorCityLabel: String? {
        StopLabelFormatter.anchorCityLabel(title: displayName, nodeType: nodeType, parentCity: parentCityName, province: province)
    }
}

public struct TransportLegItem: Codable, Identifiable {
    public var id: String { legKey }
    public let legKey: String
    public let fromNodeKey: String
    public let toNodeKey: String
    public let fromName: String
    public let toName: String
    public let mode: String
    public let fromStation: String?
    public let toStation: String?
    public let fromHubLat: Double?
    public let fromHubLng: Double?
    public let toHubLat: Double?
    public let toHubLng: Double?
    public let fromAccessMin: Int?
    public let fromAccessCost: Double?
    public let toAccessMin: Int?
    public let toAccessCost: Double?
    public let hubNote: String?
    public let actualCarrierNo: String?
    public let actualPrice: Double?
    public let departureTime: String?
    public let durationMin: Int?
    public let priceMin: Double?
    public let priceMax: Double?
    public let verification: String
    public let geometryType: String

    public init(
        legKey: String,
        fromNodeKey: String,
        toNodeKey: String,
        fromName: String,
        toName: String,
        mode: String,
        fromStation: String? = nil,
        toStation: String? = nil,
        fromHubLat: Double? = nil,
        fromHubLng: Double? = nil,
        toHubLat: Double? = nil,
        toHubLng: Double? = nil,
        fromAccessMin: Int? = nil,
        fromAccessCost: Double? = nil,
        toAccessMin: Int? = nil,
        toAccessCost: Double? = nil,
        hubNote: String? = nil,
        actualCarrierNo: String? = nil,
        actualPrice: Double? = nil,
        departureTime: String? = nil,
        durationMin: Int? = nil,
        priceMin: Double? = nil,
        priceMax: Double? = nil,
        verification: String,
        geometryType: String
    ) {
        self.legKey = legKey
        self.fromNodeKey = fromNodeKey
        self.toNodeKey = toNodeKey
        self.fromName = fromName
        self.toName = toName
        self.mode = mode
        self.fromStation = fromStation
        self.toStation = toStation
        self.fromHubLat = fromHubLat
        self.fromHubLng = fromHubLng
        self.toHubLat = toHubLat
        self.toHubLng = toHubLng
        self.fromAccessMin = fromAccessMin
        self.fromAccessCost = fromAccessCost
        self.toAccessMin = toAccessMin
        self.toAccessCost = toAccessCost
        self.hubNote = hubNote
        self.actualCarrierNo = actualCarrierNo
        self.actualPrice = actualPrice
        self.departureTime = departureTime
        self.durationMin = durationMin
        self.priceMin = priceMin
        self.priceMax = priceMax
        self.verification = verification
        self.geometryType = geometryType
    }
}

public struct NavigationTarget {
    public let name: String
    public let subtitle: String?
    public let latitude: Double
    public let longitude: Double
}

public extension TripDetail {
    func navigationTarget(for stop: CityStopItem) -> NavigationTarget {
        if stop.role == "ORIGIN",
           let outLeg = legs.first(where: { $0.fromNodeKey == stop.nodeKey }),
           let hub = outLeg.fromStation, !hub.isEmpty,
           let lat = outLeg.fromHubLat, let lng = outLeg.fromHubLng {
            let sub = outLeg.fromAccessMin.map { "出发枢纽 · 市内约\($0)分" } ?? "出发枢纽"
            return NavigationTarget(name: hub, subtitle: sub, latitude: lat, longitude: lng)
        }
        if let inLeg = legs.first(where: { $0.toNodeKey == stop.nodeKey }),
           let hub = inLeg.toStation, !hub.isEmpty,
           let lat = inLeg.toHubLat, let lng = inLeg.toHubLng {
            let sub = inLeg.toAccessMin.map { "到达枢纽 · 进城约\($0)分" } ?? "到达枢纽"
            return NavigationTarget(name: hub, subtitle: sub, latitude: lat, longitude: lng)
        }
        return NavigationTarget(name: stop.displayName, subtitle: stop.province, latitude: stop.latitude, longitude: stop.longitude)
    }
}

// MARK: - City Guide (Phase B / V3 Map-First)
public struct CityStartPoint: Codable, Hashable {
    public let name: String
    public let latitude: Double?
    public let longitude: Double?

    public init(name: String, latitude: Double?, longitude: Double?) {
        self.name = name
        self.latitude = latitude
        self.longitude = longitude
    }
}

public struct CityCatalogSpot: Codable, Identifiable, Hashable {
    public var id: String { poiId }
    public let poiId: String
    public let cityName: String?
    public let title: String
    public let category: String?
    public let poiType: String?
    public let recommendTier: String?
    public let baseScore: Double
    public let durationMin: Int
    public let summary: String?
    public let imageUrl: String?
    public let ticketInfo: String?
    public let openHoursStatus: String?
    public let bestTimeSlot: String?
    public let latitude: Double?
    public let longitude: Double?

    public var durationLabel: String {
        if durationMin >= 60 {
            let hours = Double(durationMin) / 60.0
            if abs(hours - hours.rounded()) < 0.1 {
                return "约 \(Int(hours.rounded())) 小时"
            }
            return String(format: "约 %.1f 小时", hours)
        }
        return "\(max(15, durationMin)) 分钟"
    }
}

public struct TripAlertItem: Codable, Hashable, Identifiable {
    public var id: String { "\(alertType)_\(nodeKey ?? "")_\(dayIndex ?? 0)_\(itemTitle ?? title)" }
    public let severity: String // CRITICAL, WARNING, INFO
    public let alertType: String // CLOSED_CONFLICT, RESERVATION_DUE, NIGHT_TIP, PITFALL
    public let title: String
    public let detail: String?
    public let nodeKey: String?
    public let cityName: String?
    public let dayIndex: Int?
    public let itemTitle: String?
    public let canSwapDay: Bool?
}

public struct WishlistItem: Codable, Identifiable, Hashable {
    public let id: String
    public let cityName: String
    public let title: String
    public let category: String
    public let address: String?
    public let latitude: Double
    public let longitude: Double
    public let sourcePlatform: String?
    public let sourceExcerpt: String?
    public let status: String
    public let createdAt: String?
}

public struct ParsedWishlistSpot: Codable, Identifiable, Hashable {
    public var id: String { "\(cityName)_\(title)" }
    public let title: String
    public let cityName: String
    public let category: String
    public let address: String?
    public let latitude: Double
    public let longitude: Double
    public let note: String?
    public let matchedKbPoiId: Int64?
    public let nearestZoneTitle: String?
    public let nearestDayIndex: Int?
    public let distanceKm: Double?
    public let grounded: Bool
}

public struct WishlistParseResult: Codable {
    public let detectedCity: String?
    public let matchedTripId: String?
    public let matchedNodeKey: String?
    public let spots: [ParsedWishlistSpot]
}

public struct NearbyRescueSpot: Codable, Identifiable, Hashable {
    public let id: String
    public let title: String
    public let category: String
    public let summary: String?
    public let openHoursStatus: String?
    public let ticketInfo: String?
    public let latitude: Double
    public let longitude: Double
    public let distanceKm: Double?
    public let source: String
    public let existingItemId: String?
}

public struct TripVoteSummary: Codable {
    public let sessionId: String
    public let token: String
    public let sharePath: String
    public let tripId: String
    public let cityNodeKey: String
    public let cityName: String
    public let title: String
    public let totalVoters: Int
    public let items: [VoteItemTally]
    public let suggestions: [VoteSuggestionItem]
}

public struct VoteItemTally: Codable, Identifiable, Hashable {
    public var id: String { "\(zoneTitle)_\(title)" }
    public let title: String
    public let zoneTitle: String
    public let roleTier: String
    public let upCount: Int
    public let downCount: Int
    public let upVoters: [String]
}

public struct VoteSuggestionItem: Codable, Identifiable, Hashable {
    public var id: String { "\(voterNickname)_\(itemTitle)" }
    public let voterNickname: String
    public let itemTitle: String
    public let note: String?
}

public struct PlanItemConstraint: Codable, Hashable {
    public let reservationRequired: Bool?
    public let bookingLeadDays: Int?
    public let bookingDifficulty: String?
    public let bookingChannel: String?
    public let closedWeekdays: String?
    public let closedConflict: Bool?
    public let bestTimeSlot: String?
    public let pitfallWarning: String?
}

public struct CityGuide: Codable, Identifiable {
    public var id: String { "\(tripId)_\(nodeKey)" }
    public let tripId: String
    public let nodeKey: String
    public let cityName: String
    public let province: String?
    public let stayNights: Int
    public let generated: Bool
    public var startPoint: CityStartPoint?
    public var overloadWarning: String?
    public var alerts: [TripAlertItem]?
    public var days: [DayPlan]
    public var hotelZones: [HotelZone]

    public init(
        tripId: String,
        nodeKey: String,
        cityName: String,
        province: String?,
        stayNights: Int,
        generated: Bool,
        startPoint: CityStartPoint? = nil,
        overloadWarning: String? = nil,
        alerts: [TripAlertItem]? = nil,
        days: [DayPlan],
        hotelZones: [HotelZone]
    ) {
        self.tripId = tripId
        self.nodeKey = nodeKey
        self.cityName = cityName
        self.province = province
        self.stayNights = stayNights
        self.generated = generated
        self.startPoint = startPoint
        self.overloadWarning = overloadWarning
        self.alerts = alerts
        self.days = days
        self.hotelZones = hotelZones
    }
}

public struct DayPlan: Codable, Identifiable {
    public var id: String { dayPlanId }
    public let dayPlanId: String
    public let dayIndex: Int
    public let localDate: String?
    public let summary: String
    public let zoneTitle: String?
    public let zoneSubtitle: String?
    public let zoneCenterLat: Double?
    public let zoneCenterLng: Double?
    public let availableFrom: String?
    public let availableTo: String?
    public var alerts: [TripAlertItem]?
    public var items: [PlanItem]

    public init(
        dayPlanId: String,
        dayIndex: Int,
        localDate: String?,
        summary: String,
        zoneTitle: String? = nil,
        zoneSubtitle: String? = nil,
        zoneCenterLat: Double? = nil,
        zoneCenterLng: Double? = nil,
        availableFrom: String?,
        availableTo: String?,
        alerts: [TripAlertItem]? = nil,
        items: [PlanItem]
    ) {
        self.dayPlanId = dayPlanId
        self.dayIndex = dayIndex
        self.localDate = localDate
        self.summary = summary
        self.zoneTitle = zoneTitle
        self.zoneSubtitle = zoneSubtitle
        self.zoneCenterLat = zoneCenterLat
        self.zoneCenterLng = zoneCenterLng
        self.availableFrom = availableFrom
        self.availableTo = availableTo
        self.alerts = alerts
        self.items = items
    }
}

public struct PlanItemTagBadge: Codable, Hashable, Identifiable {
    public var id: String { "\(code)_\(label)" }
    public let code: String
    public let label: String
    public let color: String?
    public let polarity: String?
}

public struct PlanItem: Codable, Identifiable {
    public var id: String { itemId }
    public let itemId: String
    public let itemKey: String
    public var seq: Int
    public let type: String // SPOT, FOOD, REST, HOTEL
    public let poiType: String? // SCENIC, CULTURE, LANDMARK, PARK, DISTRICT, EXPERIENCE, FOOD_LANDMARK, ANCHOR
    public let title: String
    public let placeRef: String?
    public let startsAt: String?
    public let endsAt: String?
    public let durationMin: Int
    public let ticketInfo: String?
    public let openHoursStatus: String?
    public let notes: String?
    public let tags: [PlanItemTagBadge]?
    public let latitude: Double?
    public let longitude: Double?
    public var locked: Bool
    public let optionalItem: Bool
    public var roleTier: String?
    public let sourceType: String?
    public let constraints: PlanItemConstraint?
    public var status: String?
    public var visitedAt: String?
    public var visitSource: String?
    public var postponedToDay: Int?
    public let imageUrl: String?

    public var isNearbyAlt: Bool {
        (roleTier ?? "CORE").uppercased() == "NEARBY_ALT"
    }

    public var normalizedStatus: String {
        let raw = (status ?? "PENDING").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        return raw.isEmpty ? "PENDING" : raw
    }

    public var startMinutesOfDay: Int? {
        guard let s = startsAt, s.contains(":") else { return nil }
        let parts = s.split(separator: ":")
        guard parts.count >= 2, let hh = Int(parts[0]), let mm = Int(parts[1]) else { return nil }
        return hh * 60 + mm
    }

    public var timePeriodLabel: String {
        guard let mins = startMinutesOfDay else { return "全天" }
        if mins < 12 * 60 + 30 { return "上午" }
        if mins < 17 * 60 + 30 { return "下午" }
        return "晚间"
    }

    public var durationLabel: String {
        if durationMin >= 60 {
            let hours = Double(durationMin) / 60.0
            if abs(hours - hours.rounded()) < 0.1 {
                return "约 \(Int(hours.rounded())) 小时"
            }
            return String(format: "约 %.1f 小时", hours)
        }
        return "\(max(15, durationMin)) 分钟"
    }

    public init(
        itemId: String,
        itemKey: String,
        seq: Int,
        type: String,
        poiType: String? = nil,
        title: String,
        placeRef: String? = nil,
        startsAt: String? = nil,
        endsAt: String? = nil,
        durationMin: Int,
        ticketInfo: String? = nil,
        openHoursStatus: String? = nil,
        notes: String? = nil,
        tags: [PlanItemTagBadge]? = nil,
        latitude: Double? = nil,
        longitude: Double? = nil,
        locked: Bool,
        optionalItem: Bool,
        roleTier: String? = "CORE",
        sourceType: String? = "SYSTEM",
        constraints: PlanItemConstraint? = nil,
        status: String? = "PENDING",
        visitedAt: String? = nil,
        visitSource: String? = nil,
        postponedToDay: Int? = nil,
        imageUrl: String? = nil
    ) {
        self.itemId = itemId
        self.itemKey = itemKey
        self.seq = seq
        self.type = type
        self.poiType = poiType
        self.title = title
        self.placeRef = placeRef
        self.startsAt = startsAt
        self.endsAt = endsAt
        self.durationMin = durationMin
        self.ticketInfo = ticketInfo
        self.openHoursStatus = openHoursStatus
        self.notes = notes
        self.tags = tags
        self.latitude = latitude
        self.longitude = longitude
        self.locked = locked
        self.optionalItem = optionalItem
        self.roleTier = roleTier
        self.sourceType = sourceType
        self.constraints = constraints
        self.status = status
        self.visitedAt = visitedAt
        self.visitSource = visitSource
        self.postponedToDay = postponedToDay
        self.imageUrl = imageUrl
    }
}

public struct HotelZone: Codable, Identifiable {
    public var id: String { zoneId }
    public let zoneId: String
    public let zoneName: String
    public let reason: String
    public let priceRange: String
    public let transitConvenience: String
    public let recommended: Bool
}

// MARK: - Travel Execution, Check-ins, Photos & Footprints (Phase C)
public struct CheckinRecord: Codable, Identifiable {
    public var id: String { checkinId }
    public let checkinId: String
    public let tripId: String?
    public let nodeKey: String?
    public let cityCode: String?
    public let cityName: String
    public let planItemId: String?
    public let placeName: String
    public var status: String // PENDING_CONFIRMATION, CONFIRMED, REVOKED
    public let source: String // AUTO_VISIT, MANUAL_ADD, FOREGROUND_GPS, MANUAL
    public let dwellMinutes: Int?
    public let latitude: Double?
    public let longitude: Double?
    public let accuracyM: Double?
    public let note: String?
    public let arrivedAt: String?
    public var confirmedAt: String?
}

public struct TravelPhoto: Codable, Identifiable {
    public var id: String { photoId }
    public let photoId: String
    public let tripId: String
    public let checkinId: String?
    public let cityName: String
    public let fileUrl: String
    public let thumbnailUrl: String?
    public let caption: String?
    public let latitude: Double?
    public let longitude: Double?
    public let createdAt: String?
}

public struct FootprintCity: Codable, Identifiable {
    public var id: String { cityName }
    public let cityCode: String?
    public let cityName: String
    public let checkinCount: Int
    public let latitude: Double?
    public let longitude: Double?
    public let lastVisitedAt: String?
}

public struct FootprintSummary: Codable {
    public let visitedCityCount: Int
    public let confirmedCheckinCount: Int
    public let photoCount: Int
    public let cities: [FootprintCity]
    public let recentCheckins: [CheckinRecord]
    public let recentPhotos: [TravelPhoto]
}

// MARK: - P1 Checklist, Expenses, Sharing & Media
public struct ChecklistItem: Codable, Identifiable {
    public var id: String { itemId }
    public let itemId: String
    public let tripId: String
    public let category: String
    public let title: String
    public var checked: Bool
    public let sortOrder: Int
}

public struct ExpenseItem: Codable, Identifiable {
    public var id: String { expenseId }
    public let expenseId: String
    public let tripId: String
    public let category: String
    public let title: String
    public let amount: Double
    public let currency: String
    public let note: String?
    public let spentAt: String?
}

public struct ExpenseSummary: Codable {
    public let totalSpent: Double
    public let budgetMax: Double?
    public let byCategory: [String: Double]
    public let items: [ExpenseItem]
}

public struct TripShare: Codable, Identifiable {
    public var id: String { shareId }
    public let shareId: String
    public let tripId: String
    public let role: String
    public let inviteToken: String
    public let memberName: String?
    public let joined: Bool
    public let joinedAt: String?
}

public struct MediaUploadResult: Codable {
    public let fileName: String
    public let url: String
}
