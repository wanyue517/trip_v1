import Foundation

public struct RemoteAgentBlock: Decodable {
    public let blockId: String
    public let blockType: String
    public let payload: [String: JSONValue]
}

public struct RemoteAgentMessage: Decodable {
    public let messageId: String
    public let conversationId: String
    public let role: String
    public let content: String
    public let blocks: [RemoteAgentBlock]

    enum CodingKeys: String, CodingKey {
        case messageId, conversationId, role, content, blocks
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.messageId = try c.decode(String.self, forKey: .messageId)
        self.conversationId = try c.decode(String.self, forKey: .conversationId)
        self.role = try c.decode(String.self, forKey: .role)
        self.content = (try? c.decodeIfPresent(String.self, forKey: .content)) ?? ""
        self.blocks = (try? c.decodeIfPresent([RemoteAgentBlock].self, forKey: .blocks)) ?? []
    }
}

public struct RemoteSendMessageResponse: Decodable {
    public let userMessage: RemoteAgentMessage
    public let assistantMessage: RemoteAgentMessage
    public let activeJobId: String?
}

public struct RemotePlanningJob: Decodable {
    public let jobId: String
    public let state: String
    public let stage: String
    public let lastSeq: Int
    public let candidateIds: [String]?
    public let errorMessage: String?
}

public enum JSONValue: Codable {
    case string(String)
    case number(Double)
    case bool(Bool)
    case object([String: JSONValue])
    case array([JSONValue])
    case null

    public init(from decoder: Decoder) throws {
        let container = try decoder.singleValueContainer()
        if container.decodeNil() {
            self = .null
        } else if let b = try? container.decode(Bool.self) {
            self = .bool(b)
        } else if let d = try? container.decode(Double.self) {
            self = .number(d)
        } else if let s = try? container.decode(String.self) {
            self = .string(s)
        } else if let a = try? container.decode([JSONValue].self) {
            self = .array(a)
        } else if let o = try? container.decode([String: JSONValue].self) {
            self = .object(o)
        } else {
            self = .null
        }
    }

    public func encode(to encoder: Encoder) throws {
        var container = encoder.singleValueContainer()
        switch self {
        case .string(let s): try container.encode(s)
        case .number(let n): try container.encode(n)
        case .bool(let b): try container.encode(b)
        case .array(let a): try container.encode(a)
        case .object(let o): try container.encode(o)
        case .null: try container.encodeNil()
        }
    }

    public var stringValue: String? {
        if case .string(let s) = self { return s }
        return nil
    }

    public var boolValue: Bool? {
        if case .bool(let b) = self { return b }
        return nil
    }

    public var intValue: Int? {
        if case .number(let n) = self { return Int(n) }
        return nil
    }

    public func decode<T: Decodable>(_ type: T.Type) -> T? {
        guard let data = try? JSONEncoder().encode(self) else { return nil }
        return try? JSONDecoder().decode(type, from: data)
    }
}

public struct SystemCapabilities: Decodable {
    public let service: String
    public let aiProvider: String
    public let aiModel: String
    public let aiLive: Bool
    public let mapProvider: String
    public let mapLive: Bool
}

public final class APIClient {
    public static let defaultBaseURL = "https://trip.prixz.fun"

    private let session: URLSession = {
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 180
        config.timeoutIntervalForResource = 240
        return URLSession(configuration: config)
    }()

    public var baseURL: String {
        didSet {
            let trimmed = baseURL.trimmingCharacters(in: .whitespacesAndNewlines)
            if trimmed.hasSuffix("/") {
                baseURL = String(trimmed.dropLast())
            }
        }
    }
    public var accessToken: String?
    public var refreshToken: String?
    public var onTokenRefreshed: ((String, String) -> Void)?
    public var onSessionExpired: (() -> Void)?
    private var activeRefreshTask: Task<AuthTokenData, Error>?

    public init(baseURL: String = APIClient.defaultBaseURL) {
        self.baseURL = baseURL.hasSuffix("/") ? String(baseURL.dropLast()) : baseURL
    }

    public func fetchCapabilities() async throws -> SystemCapabilities {
        try await request(path: "/api/v1/system/capabilities", method: "GET", requiresAuth: false)
    }

    public func login(username: String, password: String) async throws -> AuthTokenData {
        let body: [String: Any] = ["username": username, "password": password]
        let data: AuthTokenData = try await request(path: "/api/v1/auth/login", method: "POST", body: body, requiresAuth: false)
        self.accessToken = data.accessToken
        self.refreshToken = data.refreshToken
        return data
    }

    public func register(username: String, password: String, displayName: String, inviteCode: String) async throws -> AuthTokenData {
        let body: [String: Any] = [
            "username": username,
            "password": password,
            "displayName": displayName,
            "inviteCode": inviteCode
        ]
        let data: AuthTokenData = try await request(path: "/api/v1/auth/register", method: "POST", body: body, requiresAuth: false)
        self.accessToken = data.accessToken
        self.refreshToken = data.refreshToken
        return data
    }

    public func refreshSessionToken() async throws -> AuthTokenData {
        // Single-flight coalescing: concurrent 401s share one refresh request so token rotation never races
        if let existing = activeRefreshTask {
            return try await existing.value
        }
        guard let rt = refreshToken, !rt.isEmpty else {
            notifySessionExpired()
            throw NSError(domain: "TripAPI", code: 40101, userInfo: [NSLocalizedDescriptionKey: "登录已过期，请重新登录"])
        }
        let task = Task<AuthTokenData, Error> {
            let data: AuthTokenData = try await self.request(
                path: "/api/v1/auth/token/refresh",
                method: "POST",
                body: ["refreshToken": rt],
                requiresAuth: false,
                allowRefresh: false
            )
            self.accessToken = data.accessToken
            self.refreshToken = data.refreshToken
            self.onTokenRefreshed?(data.accessToken, data.refreshToken)
            return data
        }
        activeRefreshTask = task
        defer { activeRefreshTask = nil }
        do {
            return try await task.value
        } catch {
            if let nsErr = error as NSError?,
               nsErr.code == 401 || nsErr.code == 40100 || nsErr.code == 40101 {
                notifySessionExpired()
            }
            throw error
        }
    }

    private func notifySessionExpired() {
        self.accessToken = nil
        self.refreshToken = nil
        let cb = self.onSessionExpired
        Task { @MainActor in
            cb?()
        }
    }

    public func logout() async throws {
        try await requestVoid(path: "/api/v1/auth/logout", method: "POST")
    }

    public func fetchMe() async throws -> UserProfile {
        try await request(path: "/api/v1/users/me", method: "GET")
    }

    public func updatePreferences(
        budgetPref: String?,
        transportPref: String?,
        pacePref: String?,
        schedulePreset: String? = nil,
        dailyStartTime: String? = nil,
        dailyEndTime: String? = nil,
        interests: [String]?
    ) async throws -> UserPreference {
        var body: [String: Any] = [:]
        if let budgetPref { body["budgetPref"] = budgetPref }
        if let transportPref { body["transportPref"] = transportPref }
        if let pacePref { body["pacePref"] = pacePref }
        if let schedulePreset { body["schedulePreset"] = schedulePreset }
        if let dailyStartTime { body["dailyStartTime"] = dailyStartTime }
        if let dailyEndTime { body["dailyEndTime"] = dailyEndTime }
        if let interests { body["interests"] = interests }
        return try await request(path: "/api/v1/users/me/preferences", method: "PATCH", body: body)
    }

    public func recordTransitSignal(mode: String) async {
        let _: UserPreference? = try? await request(
            path: "/api/v1/users/me/preferences/transit-signal",
            method: "POST",
            body: ["mode": mode]
        )
    }

    public func fetchCityCatalog(cityName: String, query: String? = nil, limit: Int = 40) async throws -> [CityCatalogSpot] {
        var q = "cityName=\(cityName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cityName)&limit=\(limit)"
        if let kw = query?.trimmingCharacters(in: .whitespacesAndNewlines), !kw.isEmpty {
            q += "&q=\(kw.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? kw)"
        }
        return try await request(path: "/api/v1/places/city-catalog?\(q)", method: "GET")
    }

    public func searchPlaces(query: String) async throws -> [PlaceCandidate] {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        if term.isEmpty {
            return try await request(path: "/api/v1/places/popular", method: "GET")
        }
        let allowed = CharacterSet.urlQueryAllowed.subtracting(CharacterSet(charactersIn: "&=+#?"))
        let encoded = term.addingPercentEncoding(withAllowedCharacters: allowed) ?? ""
        return try await request(path: "/api/v1/places/search?keyword=\(encoded)", method: "GET")
    }

    public func reverseGeocode(latitude: Double, longitude: Double) async throws -> PlaceCandidate {
        try await request(
            path: "/api/v1/places/reverse",
            method: "POST",
            body: ["latitude": latitude, "longitude": longitude]
        )
    }

    public func createConversation(title: String = "轻旅规划对话") async throws -> ConversationItem {
        try await request(path: "/api/v1/ai/conversations", method: "POST", body: ["title": title])
    }

    public func listConversations() async throws -> [ConversationItem] {
        try await request(path: "/api/v1/ai/conversations", method: "GET")
    }

    public func listMessages(conversationId: String) async throws -> [RemoteAgentMessage] {
        try await request(path: "/api/v1/ai/conversations/\(conversationId)/messages", method: "GET")
    }

    public func sendMessage(
        conversationId: String,
        content: String?,
        widgetResponse: [String: Any]?,
        currentCity: String? = nil
    ) async throws -> RemoteSendMessageResponse {
        var body: [String: Any] = [:]
        if let content { body["content"] = content }
        if let widgetResponse { body["widgetResponse"] = widgetResponse }
        if let currentCity, !currentCity.isEmpty { body["currentCity"] = currentCity }
        return try await request(path: "/api/v1/ai/conversations/\(conversationId)/messages", method: "POST", body: body)
    }

    /// Streams typed SSE events (`status`, `text_delta`, `block`, `done`) from `/messages/stream`
    /// so text replies render progressively token-by-token while structured UI cards arrive cleanly.
    public func streamMessage(
        conversationId: String,
        content: String?,
        widgetResponse: [String: Any]?,
        currentCity: String? = nil,
        onStatus: @escaping @Sendable (String) async -> Void,
        onTextDelta: @escaping @Sendable (String) async -> Void,
        onBlock: @escaping @Sendable (RemoteAgentBlock) async -> Void
    ) async throws -> RemoteSendMessageResponse {
        guard let url = URL(string: baseURL + "/api/v1/ai/conversations/\(conversationId)/messages/stream") else {
            throw URLError(.badURL)
        }
        var body: [String: Any] = [:]
        if let content { body["content"] = content }
        if let widgetResponse { body["widgetResponse"] = widgetResponse }
        if let currentCity, !currentCity.isEmpty { body["currentCity"] = currentCity }

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 180
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        req.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        if let token = accessToken, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = try JSONSerialization.data(withJSONObject: body)

        let (bytes, response) = try await session.bytes(for: req)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }

        let decoder = JSONDecoder()
        var currentEvent = "message"
        var dataLines: [String] = []
        var finalResponse: RemoteSendMessageResponse?

        func dispatchFrame(_ eventName: String, _ raw: String) async throws {
            guard let data = raw.data(using: .utf8) else { return }
            switch eventName {
            case "status":
                if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   let txt = obj["text"] as? String {
                    await onStatus(txt)
                }
            case "text_delta":
                if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   let delta = obj["delta"] as? String, !delta.isEmpty {
                    await onTextDelta(delta)
                }
            case "block":
                if let blk = try? decoder.decode(RemoteAgentBlock.self, from: data) {
                    await onBlock(blk)
                }
            case "done":
                if let doneResp = try? decoder.decode(RemoteSendMessageResponse.self, from: data) {
                    finalResponse = doneResp
                }
            case "error":
                if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   let msg = obj["message"] as? String {
                    throw NSError(domain: "QingLvStream", code: 500, userInfo: [NSLocalizedDescriptionKey: msg])
                }
                throw URLError(.badServerResponse)
            default:
                break
            }
        }

        for try await line in bytes.lines {
            if line.hasPrefix("event:") {
                currentEvent = String(line.dropFirst(6)).trimmingCharacters(in: .whitespaces)
            } else if line.hasPrefix("data:") {
                // Dispatch immediately on every `data:` line!
                // Note: URLSession.AsyncBytes.lines skips blank lines on iOS 17/18, so waiting for `line.isEmpty`
                // buffers all frames until stream EOF and breaks live token streaming.
                let raw = String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces)
                if !raw.isEmpty {
                    try await dispatchFrame(currentEvent, raw)
                }
                currentEvent = "message"
            }
        }
        if let finalResponse {
            return finalResponse
        }
        throw URLError(.cannotParseResponse)
    }

    /// Re-attaches to an in-flight background generation (returns nil if server already finished/idle).
    public func resumeGenerationStream(
        conversationId: String,
        onStatus: @escaping @Sendable (String) async -> Void,
        onTextDelta: @escaping @Sendable (String) async -> Void,
        onBlock: @escaping @Sendable (RemoteAgentBlock) async -> Void
    ) async throws -> RemoteSendMessageResponse? {
        guard let url = URL(string: baseURL + "/api/v1/ai/conversations/\(conversationId)/generation/stream") else {
            throw URLError(.badURL)
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.timeoutInterval = 180
        req.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        if let token = accessToken, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        let (bytes, response) = try await session.bytes(for: req)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            return nil
        }

        let decoder = JSONDecoder()
        var currentEvent = "message"
        var dataLines: [String] = []
        var finalResponse: RemoteSendMessageResponse?
        var isIdle = false

        func dispatchFrame(_ eventName: String, _ raw: String) async {
            guard let data = raw.data(using: .utf8) else { return }
            switch eventName {
            case "idle", "cancelled":
                isIdle = true
            case "status":
                if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   let txt = obj["text"] as? String {
                    await onStatus(txt)
                }
            case "text_delta":
                if let obj = try? JSONSerialization.jsonObject(with: data) as? [String: Any],
                   let delta = obj["delta"] as? String, !delta.isEmpty {
                    await onTextDelta(delta)
                }
            case "block":
                if let blk = try? decoder.decode(RemoteAgentBlock.self, from: data) {
                    await onBlock(blk)
                }
            case "done":
                if let doneResp = try? decoder.decode(RemoteSendMessageResponse.self, from: data) {
                    finalResponse = doneResp
                }
            default:
                break
            }
        }

        for try await line in bytes.lines {
            if line.hasPrefix("event:") {
                currentEvent = String(line.dropFirst(6)).trimmingCharacters(in: .whitespaces)
            } else if line.hasPrefix("data:") {
                let raw = String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces)
                if !raw.isEmpty {
                    await dispatchFrame(currentEvent, raw)
                }
                currentEvent = "message"
                if isIdle { break }
            }
        }
        return finalResponse
    }

    /// Explicitly interrupts an active backend AI generation and optional planning job.
    public func cancelGeneration(conversationId: String, activeJobId: String? = nil) async {
        guard let url = URL(string: baseURL + "/api/v1/ai/conversations/\(conversationId)/generation/cancel") else { return }
        var body: [String: Any] = [:]
        if let activeJobId, !activeJobId.isEmpty {
            body["activeJobId"] = activeJobId
        }
        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 10
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token = accessToken, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        _ = try? await session.data(for: req)
    }

    /// Fire-and-forget silent client error telemetry -> unified Admin Error Monitor (`sys_error_log`).
    public func reportClientError(
        module: String,
        errorCode: String,
        message: String,
        requestPath: String? = nil,
        conversationId: String? = nil,
        stackTrace: String? = nil
    ) {
        guard let url = URL(string: baseURL + "/api/v1/telemetry/client-errors") else { return }
        let version = Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "1.0"
        let osVer = ProcessInfo.processInfo.operatingSystemVersionString
        var body: [String: Any] = [
            "source": "IOS_APP",
            "level": "ERROR",
            "module": module,
            "errorCode": errorCode,
            "message": message,
            "clientInfo": "iOS \(osVer) · App v\(version)"
        ]
        if let requestPath { body["requestPath"] = requestPath }
        if let conversationId { body["conversationId"] = conversationId }
        if let stackTrace { body["stackTrace"] = stackTrace }

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.timeoutInterval = 8
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token = accessToken, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = try? JSONSerialization.data(withJSONObject: body)
        Task.detached(priority: .utility) { [session = self.session, req] in
            _ = try? await session.data(for: req)
        }
    }

    public func getJob(jobId: String) async throws -> RemotePlanningJob {
        try await request(path: "/api/v1/planning/jobs/\(jobId)", method: "GET")
    }

    public func unifiedSearchPlaces(query: String, limit: Int = 16) async throws -> UnifiedPlaceSearchResponse {
        let q = query.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? query
        return try await request(path: "/api/v1/places/unified-search?q=\(q)&limit=\(limit)", method: "GET", requiresAuth: false)
    }

    /// Streams live SSE events from `/api/v1/planning/jobs/{jobId}/events` for real-time stage progression.
    public func streamPlanningJobEvents(
        jobId: String,
        onEvent: @escaping @Sendable (String, [String: Any]) async -> Void
    ) async throws {
        guard let url = URL(string: baseURL + "/api/v1/planning/jobs/\(jobId)/events") else {
            throw URLError(.badURL)
        }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.setValue("text/event-stream", forHTTPHeaderField: "Accept")
        if let token = accessToken, !token.isEmpty {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        let (bytes, response) = try await session.bytes(for: req)
        guard let http = response as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
            throw URLError(.badServerResponse)
        }
        var currentEvent = "message"
        var dataLines: [String] = []
        for try await line in bytes.lines {
            if line.hasPrefix("event:") {
                currentEvent = String(line.dropFirst(6)).trimmingCharacters(in: .whitespaces)
            } else if line.hasPrefix("data:") {
                let raw = String(line.dropFirst(5)).trimmingCharacters(in: .whitespaces)
                if let d = raw.data(using: .utf8),
                   let obj = try? JSONSerialization.jsonObject(with: d) as? [String: Any] {
                    await onEvent(currentEvent, obj)
                }
                currentEvent = "message"
            }
        }
    }

    public func listPlans(jobId: String) async throws -> [PlanCandidate] {
        try await request(path: "/api/v1/planning/jobs/\(jobId)/plans", method: "GET")
    }

    public func generateManualPlans(
        origin: String,
        destinations: [String],
        startDate: String? = nil,
        endDate: String? = nil,
        days: Int? = nil,
        returnMode: String = "ROUND_TRIP",
        travelers: Int = 1,
        budgetMax: Int? = nil,
        pace: String = "MODERATE",
        preferredModes: [String] = []
    ) async throws -> [PlanCandidate] {
        var body: [String: Any] = [
            "origin": origin,
            "destinations": destinations,
            "returnMode": returnMode,
            "travelers": travelers,
            "pace": pace
        ]
        if let startDate, !startDate.isEmpty { body["startDate"] = startDate }
        if let endDate, !endDate.isEmpty { body["endDate"] = endDate }
        if let days, days > 0 { body["days"] = days }
        if let budgetMax, budgetMax > 0 { body["budgetMax"] = budgetMax }
        if !preferredModes.isEmpty { body["preferredModes"] = preferredModes }
        return try await request(path: "/api/v1/planning/manual-generate", method: "POST", body: body)
    }

    public func removeRecommendedNode(planId: String, nodeKey: String) async throws -> PlanCandidate {
        try await request(path: "/api/v1/plans/\(planId)/remove-node", method: "POST", body: ["nodeKey": nodeKey])
    }

    public func checkTripConflict(startDate: String?, endDate: String?, excludeTripId: String? = nil) async throws -> TripConflictItem {
        var parts: [String] = []
        if let startDate, !startDate.isEmpty { parts.append("startDate=\(startDate)") }
        if let endDate, !endDate.isEmpty { parts.append("endDate=\(endDate)") }
        if let excludeTripId, !excludeTripId.isEmpty { parts.append("excludeTripId=\(excludeTripId)") }
        let query = parts.isEmpty ? "" : "?" + parts.joined(separator: "&")
        return try await request(path: "/api/v1/trips/conflict-check\(query)", method: "GET")
    }

    public func createTrip(planId: String, title: String?, replaceActiveTrip: Bool = false) async throws -> TripDetail {
        var body: [String: Any] = ["planId": planId, "replaceActiveTrip": replaceActiveTrip]
        if let title { body["title"] = title }
        return try await request(
            path: "/api/v1/trips",
            method: "POST",
            body: body,
            extraHeaders: ["Idempotency-Key": "ios_\(planId)_\(Int(Date().timeIntervalSince1970))"]
        )
    }

    public func getTrip(tripId: String) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)", method: "GET")
    }

    public func startTrip(tripId: String, replaceActive: Bool = false) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)/start?replaceActive=\(replaceActive ? "true" : "false")", method: "POST")
    }

    public func pauseTrip(tripId: String) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)/pause", method: "POST")
    }

    public func finishTrip(tripId: String) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)/finish", method: "POST")
    }

    public func updateTripExecution(tripId: String, activePhase: String?, activeStopId: String?) async throws -> TripDetail {
        var body: [String: Any] = [:]
        if let activePhase { body["activePhase"] = activePhase }
        if let activeStopId { body["activeStopId"] = activeStopId }
        return try await request(path: "/api/v1/trips/\(tripId)/execution", method: "PATCH", body: body)
    }

    public func reorderTripStops(tripId: String, nodeKeys: [String]) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)/stops/reorder", method: "PUT", body: ["nodeKeys": nodeKeys])
    }

    public func addTripStop(tripId: String, cityName: String, province: String? = nil, stayNights: Int = 2, latitude: Double? = nil, longitude: Double? = nil) async throws -> TripDetail {
        var body: [String: Any] = ["cityName": cityName, "stayNights": stayNights]
        if let province { body["province"] = province }
        if let latitude { body["latitude"] = latitude }
        if let longitude { body["longitude"] = longitude }
        return try await request(path: "/api/v1/trips/\(tripId)/stops", method: "POST", body: body)
    }

    public func removeTripStop(tripId: String, nodeKey: String) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)/stops/\(nodeKey)", method: "DELETE")
    }

    public func listTrips() async throws -> [TripDetail] {
        try await request(path: "/api/v1/trips", method: "GET")
    }

    public func getCityGuide(tripId: String, nodeKey: String) async throws -> CityGuide {
        try await request(path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/guide", method: "GET")
    }

    public func generateCityGuide(tripId: String, nodeKey: String, pace: String = "MODERATE") async throws -> CityGuide {
        try await request(
            path: "/api/v1/trips/\(tripId)/cities/generate",
            method: "POST",
            body: ["nodeKey": nodeKey, "pace": pace]
        )
    }

    public func addPlanItem(
        tripId: String,
        dayPlanId: String,
        title: String,
        type: String,
        startsAt: String,
        durationMin: Int,
        notes: String?,
        latitude: Double? = nil,
        longitude: Double? = nil
    ) async throws -> PlanItem {
        var body: [String: Any] = [
            "title": title,
            "type": type,
            "startsAt": startsAt,
            "durationMin": durationMin
        ]
        if let notes, !notes.isEmpty { body["notes"] = notes }
        if let latitude { body["latitude"] = latitude }
        if let longitude { body["longitude"] = longitude }
        return try await request(path: "/api/v1/trips/\(tripId)/days/\(dayPlanId)/items", method: "POST", body: body)
    }

    public func deletePlanItem(tripId: String, itemId: String) async throws {
        try await requestVoid(path: "/api/v1/trips/\(tripId)/items/\(itemId)", method: "DELETE")
    }

    public func togglePlanItemLock(tripId: String, itemId: String) async throws -> PlanItem {
        try await request(path: "/api/v1/trips/\(tripId)/items/\(itemId)/lock", method: "PATCH")
    }

    public func reorderPlanItems(tripId: String, dayPlanId: String, itemIds: [String]) async throws -> DayPlan {
        try await request(
            path: "/api/v1/trips/\(tripId)/days/\(dayPlanId)/items/reorder",
            method: "PUT",
            body: ["itemIds": itemIds]
        )
    }

    public func updateTripState(tripId: String, state: String) async throws -> TripDetail {
        try await request(path: "/api/v1/trips/\(tripId)", method: "PATCH", body: ["state": state])
    }

    public func updateTrip(tripId: String, title: String?, startDate: String?, endDate: String?) async throws -> TripDetail {
        var body: [String: Any] = [:]
        if let title, !title.isEmpty { body["title"] = title }
        if let startDate, !startDate.isEmpty { body["startDate"] = startDate }
        if let endDate, !endDate.isEmpty { body["endDate"] = endDate }
        return try await request(path: "/api/v1/trips/\(tripId)", method: "PATCH", body: body)
    }

    public func deleteTrip(tripId: String) async throws {
        try await requestVoid(path: "/api/v1/trips/\(tripId)", method: "DELETE")
    }

    public func createCheckin(
        tripId: String,
        nodeKey: String,
        cityCode: String?,
        cityName: String,
        placeName: String,
        source: String,
        latitude: Double?,
        longitude: Double?,
        note: String?,
        confirmImmediately: Bool
    ) async throws -> CheckinRecord {
        var body: [String: Any] = [
            "nodeKey": nodeKey,
            "cityName": cityName,
            "placeName": placeName,
            "source": source,
            "confirmImmediately": confirmImmediately
        ]
        if let cityCode { body["cityCode"] = cityCode }
        if let latitude { body["latitude"] = latitude }
        if let longitude { body["longitude"] = longitude }
        if let note, !note.isEmpty { body["note"] = note }
        return try await request(path: "/api/v1/trips/\(tripId)/checkins", method: "POST", body: body)
    }

    public func listTripCheckins(tripId: String) async throws -> [CheckinRecord] {
        try await request(path: "/api/v1/trips/\(tripId)/checkins", method: "GET")
    }

    public func confirmCheckin(checkinId: String) async throws -> CheckinRecord {
        try await request(path: "/api/v1/checkins/\(checkinId)/confirm", method: "PATCH")
    }

    public func revokeCheckin(checkinId: String) async throws -> CheckinRecord {
        try await request(path: "/api/v1/checkins/\(checkinId)/revoke", method: "PATCH")
    }

    public func addTravelPhoto(
        tripId: String,
        checkinId: String?,
        cityName: String,
        fileUrl: String,
        caption: String?
    ) async throws -> TravelPhoto {
        var body: [String: Any] = [
            "cityName": cityName,
            "fileUrl": fileUrl
        ]
        if let checkinId, let cid = Int64(checkinId) { body["checkinId"] = cid }
        if let caption, !caption.isEmpty { body["caption"] = caption }
        return try await request(path: "/api/v1/trips/\(tripId)/photos", method: "POST", body: body)
    }

    public func listTripPhotos(tripId: String) async throws -> [TravelPhoto] {
        try await request(path: "/api/v1/trips/\(tripId)/photos", method: "GET")
    }

    public func fetchFootprints() async throws -> FootprintSummary {
        try await request(path: "/api/v1/footprints", method: "GET")
    }

    public func recordAutoVisit(
        cityName: String,
        placeName: String?,
        latitude: Double,
        longitude: Double,
        dwellMinutes: Int,
        tripId: String? = nil
    ) async throws -> CheckinRecord? {
        var body: [String: Any] = [
            "cityName": cityName,
            "latitude": latitude,
            "longitude": longitude,
            "dwellMinutes": dwellMinutes
        ]
        if let placeName, !placeName.isEmpty { body["placeName"] = placeName }
        if let tripId, let tid = Int64(tripId) { body["tripId"] = tid }
        return try await request(path: "/api/v1/memories/auto-visits", method: "POST", body: body)
    }

    public func addManualFootprint(
        cityName: String,
        placeName: String?,
        latitude: Double?,
        longitude: Double?,
        note: String? = nil
    ) async throws -> CheckinRecord {
        var body: [String: Any] = ["cityName": cityName]
        if let placeName, !placeName.isEmpty { body["placeName"] = placeName }
        if let latitude { body["latitude"] = latitude }
        if let longitude { body["longitude"] = longitude }
        if let note, !note.isEmpty { body["note"] = note }
        return try await request(path: "/api/v1/memories/corrections/add", method: "POST", body: body)
    }

    public func dismissFootprint(checkinId: String) async throws -> CheckinRecord {
        try await request(path: "/api/v1/memories/checkins/\(checkinId)/dismiss", method: "PATCH")
    }

    public func uploadMedia(imageData: Data) async throws -> MediaUploadResult {
        let b64 = imageData.base64EncodedString()
        return try await request(path: "/api/v1/media/upload", method: "POST", body: ["base64Data": b64])
    }

    public func absoluteMediaURL(_ path: String) -> URL? {
        if path.hasPrefix("http://") || path.hasPrefix("https://") {
            return URL(string: path)
        }
        return URL(string: baseURL + path)
    }

    // MARK: - P1 Checklist, Expenses & Sharing
    public func listChecklist(tripId: String) async throws -> [ChecklistItem] {
        try await request(path: "/api/v1/trips/\(tripId)/checklist", method: "GET")
    }

    public func addChecklistItem(tripId: String, title: String, category: String) async throws -> ChecklistItem {
        try await request(path: "/api/v1/trips/\(tripId)/checklist", method: "POST", body: ["title": title, "category": category])
    }

    public func toggleChecklistItem(tripId: String, itemId: String) async throws -> ChecklistItem {
        try await request(path: "/api/v1/trips/\(tripId)/checklist/\(itemId)/toggle", method: "PATCH")
    }

    public func deleteChecklistItem(tripId: String, itemId: String) async throws {
        try await requestVoid(path: "/api/v1/trips/\(tripId)/checklist/\(itemId)", method: "DELETE")
    }

    public func getExpenses(tripId: String) async throws -> ExpenseSummary {
        try await request(path: "/api/v1/trips/\(tripId)/expenses", method: "GET")
    }

    public func addExpense(tripId: String, title: String, category: String, amount: Double, note: String?) async throws -> ExpenseItem {
        var body: [String: Any] = ["title": title, "category": category, "amount": amount]
        if let note, !note.isEmpty { body["note"] = note }
        return try await request(path: "/api/v1/trips/\(tripId)/expenses", method: "POST", body: body)
    }

    public func deleteExpense(tripId: String, expenseId: String) async throws {
        try await requestVoid(path: "/api/v1/trips/\(tripId)/expenses/\(expenseId)", method: "DELETE")
    }

    public func listShares(tripId: String) async throws -> [TripShare] {
        try await request(path: "/api/v1/trips/\(tripId)/shares", method: "GET")
    }

    public func createShare(tripId: String, role: String = "EDITOR") async throws -> TripShare {
        try await request(path: "/api/v1/trips/\(tripId)/shares", method: "POST", body: ["role": role])
    }

    public func joinShare(token: String) async throws -> TripShare {
        try await request(path: "/api/v1/shares/\(token)/join", method: "POST")
    }

    public func deleteShare(tripId: String, shareId: String) async throws {
        try await requestVoid(path: "/api/v1/trips/\(tripId)/shares/\(shareId)", method: "DELETE")
    }

    public func fetchHomeBanners() async throws -> [HomeBannerItem] {
        try await request(path: "/api/v1/app/banners", method: "GET", requiresAuth: false)
    }

    public func fetchCityLandmarks(cityName: String) async throws -> [CityLandmarkItem] {
        let q = cityName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cityName
        return try await request(path: "/api/v1/places/landmarks?cityName=\(q)", method: "GET", requiresAuth: false)
    }

    public func swapPlanItem(tripId: String, itemId: String, newTitle: String? = nil, newType: String? = nil, notes: String? = nil, latitude: Double? = nil, longitude: Double? = nil, rainyIndoor: Bool = false) async throws -> PlanItem {
        var body: [String: Any] = ["rainyIndoor": rainyIndoor]
        if let t = newTitle { body["newTitle"] = t }
        if let tp = newType { body["newType"] = tp }
        if let n = notes { body["notes"] = n }
        if let lat = latitude { body["latitude"] = lat }
        if let lng = longitude { body["longitude"] = lng }
        return try await request(path: "/api/v1/trips/\(tripId)/items/\(itemId)/swap", method: "POST", body: body)
    }

    public func updatePlanItemStatus(
        tripId: String,
        itemId: String,
        status: String,
        visitSource: String = "MANUAL"
    ) async throws -> CityGuide {
        try await request(
            path: "/api/v1/trips/\(tripId)/items/\(itemId)/status",
            method: "PATCH",
            body: ["status": status, "visitSource": visitSource]
        )
    }

    public func updatePlanItemTier(
        tripId: String,
        itemId: String,
        roleTier: String
    ) async throws -> CityGuide {
        try await request(
            path: "/api/v1/trips/\(tripId)/items/\(itemId)/tier",
            method: "PATCH",
            body: ["roleTier": roleTier]
        )
    }

    public func swapCityGuideDays(
        tripId: String,
        nodeKey: String,
        dayA: Int,
        dayB: Int
    ) async throws -> CityGuide {
        try await request(
            path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/days/swap",
            method: "POST",
            body: ["dayA": dayA, "dayB": dayB]
        )
    }

    // MARK: - V3.0 Wishlist & 3-Second Nearby Rescue

    public func parseWishlistText(
        rawText: String,
        hintCity: String? = nil,
        activeTripId: String? = nil
    ) async throws -> WishlistParseResult {
        var body: [String: Any] = ["rawText": rawText]
        if let hintCity, !hintCity.isEmpty { body["hintCity"] = hintCity }
        if let activeTripId, !activeTripId.isEmpty { body["activeTripId"] = activeTripId }
        return try await request(path: "/api/v1/wishlist/parse-text", method: "POST", body: body)
    }

    public func batchSaveWishlist(
        spots: [ParsedWishlistSpot],
        sourcePlatform: String = "TEXT",
        importTripId: String? = nil,
        importNodeKey: String? = nil
    ) async throws -> [WishlistItem] {
        let spotDicts: [[String: Any]] = spots.map { s in
            var d: [String: Any] = [
                "title": s.title,
                "cityName": s.cityName,
                "category": s.category,
                "latitude": s.latitude,
                "longitude": s.longitude
            ]
            if let addr = s.address { d["address"] = addr }
            if let note = s.note { d["note"] = note }
            if let kbId = s.matchedKbPoiId { d["matchedKbPoiId"] = kbId }
            return d
        }
        var body: [String: Any] = [
            "spots": spotDicts,
            "sourcePlatform": sourcePlatform
        ]
        if let importTripId, !importTripId.isEmpty { body["importTripId"] = importTripId }
        if let importNodeKey, !importNodeKey.isEmpty { body["importNodeKey"] = importNodeKey }
        return try await request(path: "/api/v1/wishlist/batch-save", method: "POST", body: body)
    }

    public func listWishlist(cityName: String? = nil) async throws -> [WishlistItem] {
        var path = "/api/v1/wishlist"
        if let cityName, !cityName.isEmpty,
           let encoded = cityName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            path += "?cityName=\(encoded)"
        }
        return try await request(path: path, method: "GET")
    }

    public func deleteWishlistItem(id: String) async throws {
        try await requestVoid(path: "/api/v1/wishlist/\(id)", method: "DELETE")
    }

    public func importWishlistToCity(tripId: String, nodeKey: String, wishlistIds: [String]) async throws -> CityGuide {
        try await request(
            path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/import-wishlist",
            method: "POST",
            body: ["wishlistIds": wishlistIds]
        )
    }

    public func fetchNearbyRescue(
        tripId: String,
        nodeKey: String,
        lat: Double?,
        lng: Double?,
        mode: String
    ) async throws -> [NearbyRescueSpot] {
        var qs = ["mode=\(mode)"]
        if let lat { qs.append("lat=\(lat)") }
        if let lng { qs.append("lng=\(lng)") }
        return try await request(
            path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/nearby-rescue?\(qs.joined(separator: "&"))",
            method: "GET"
        )
    }

    // MARK: - V3.0 Companion Lightweight Voting

    public func createVoteSession(tripId: String, nodeKey: String) async throws -> TripVoteSummary {
        try await request(path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/vote-sessions", method: "POST", body: [:])
    }

    public func fetchLatestVoteSession(tripId: String, nodeKey: String) async throws -> TripVoteSummary {
        try await request(path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/vote-sessions/latest", method: "GET")
    }

    public func absolutePublicURLString(_ relativePath: String) -> String {
        if relativePath.hasPrefix("http://") || relativePath.hasPrefix("https://") {
            return relativePath
        }
        return baseURL + (relativePath.hasPrefix("/") ? relativePath : "/\(relativePath)")
    }

    public func setStartPoint(
        tripId: String,
        nodeKey: String,
        name: String?,
        latitude: Double?,
        longitude: Double?
    ) async throws -> CityGuide {
        var body: [String: Any] = [:]
        if let name, !name.isEmpty { body["name"] = name }
        if let latitude { body["latitude"] = latitude }
        if let longitude { body["longitude"] = longitude }
        return try await request(
            path: "/api/v1/trips/\(tripId)/cities/\(nodeKey)/start-point",
            method: "PUT",
            body: body
        )
    }

    public func optimizeDaySelection(
        tripId: String,
        dayPlanId: String,
        spots: [[String: Any]],
        replanFutureDays: Bool = true
    ) async throws -> CityGuide {
        try await request(
            path: "/api/v1/trips/\(tripId)/days/\(dayPlanId)/optimize-selection",
            method: "POST",
            body: [
                "spots": spots,
                "replanFutureDays": replanFutureDays
            ]
        )
    }

    public func fetchAaSettlement(tripId: String) async throws -> AaSettlementItem {
        try await request(path: "/api/v1/trips/\(tripId)/expenses/settlement", method: "GET")
    }

    public func fetchTripRecap(tripId: String) async throws -> TripRecapItem {
        try await request(path: "/api/v1/trips/\(tripId)/recap", method: "GET")
    }

    public func submitPoiFeedback(cityName: String, poiTitle: String, feedbackType: String, detail: String?) async throws {
        var body: [String: Any] = [
            "cityName": cityName,
            "poiTitle": poiTitle,
            "feedbackType": feedbackType
        ]
        if let detail, !detail.isEmpty { body["detail"] = detail }
        let _: [String: JSONValue] = try await request(path: "/api/v1/kb/feedback", method: "POST", body: body)
    }

    private func requestVoid(path: String, method: String, body: [String: Any]? = nil, allowRefresh: Bool = true) async throws {
        guard let url = URL(string: baseURL + path) else { throw URLError(.badURL) }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 180
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if let token = accessToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        if let body {
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }
        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw URLError(.badServerResponse)
        }
        if http.statusCode == 401 && allowRefresh {
            if refreshToken != nil {
                _ = try await refreshSessionToken()
                try await requestVoid(path: path, method: method, body: body, allowRefresh: false)
                return
            } else {
                notifySessionExpired()
                throw NSError(domain: "TripAPI", code: 40101, userInfo: [NSLocalizedDescriptionKey: "登录已过期，请重新登录"])
            }
        }
        guard (200..<300).contains(http.statusCode) else {
            if http.statusCode == 401 {
                notifySessionExpired()
            }
            if let errEnv = try? JSONDecoder().decode(APIResponse<String?>.self, from: data), !errEnv.message.isEmpty {
                throw NSError(domain: "TripAPI", code: errEnv.code, userInfo: [NSLocalizedDescriptionKey: errEnv.message])
            }
            throw NSError(domain: "TripAPI", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: "服务返回状态码 HTTP \(http.statusCode)"])
        }
        let envelope = try JSONDecoder().decode(APIResponse<String?>.self, from: data)
        guard envelope.code == 0 else {
            throw NSError(domain: "TripAPI", code: envelope.code, userInfo: [NSLocalizedDescriptionKey: envelope.message])
        }
    }

    func request<T: Decodable>(
        path: String,
        method: String,
        body: [String: Any]? = nil,
        requiresAuth: Bool = true,
        extraHeaders: [String: String] = [:],
        allowRefresh: Bool = true
    ) async throws -> T {
        guard let url = URL(string: baseURL + path) else {
            throw URLError(.badURL)
        }
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.timeoutInterval = 180
        req.setValue("application/json", forHTTPHeaderField: "Content-Type")
        if requiresAuth, let token = accessToken {
            req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
        }
        for (k, v) in extraHeaders {
            req.setValue(v, forHTTPHeaderField: k)
        }
        if let body {
            req.httpBody = try JSONSerialization.data(withJSONObject: body)
        }

        let (data, response) = try await session.data(for: req)
        guard let http = response as? HTTPURLResponse else {
            throw URLError(.badServerResponse)
        }
        if http.statusCode == 401 && requiresAuth && allowRefresh {
            if refreshToken != nil {
                _ = try await refreshSessionToken()
                return try await request(
                    path: path,
                    method: method,
                    body: body,
                    requiresAuth: requiresAuth,
                    extraHeaders: extraHeaders,
                    allowRefresh: false
                )
            } else {
                notifySessionExpired()
                throw NSError(domain: "TripAPI", code: 40101, userInfo: [NSLocalizedDescriptionKey: "登录已过期，请重新登录"])
            }
        }
        if !(200..<300).contains(http.statusCode) {
            if http.statusCode == 401 && requiresAuth {
                notifySessionExpired()
            }
            if let errEnv = try? JSONDecoder().decode(APIResponse<String?>.self, from: data), !errEnv.message.isEmpty {
                throw NSError(domain: "TripAPI", code: errEnv.code, userInfo: [NSLocalizedDescriptionKey: errEnv.message])
            }
            throw NSError(domain: "TripAPI", code: http.statusCode, userInfo: [NSLocalizedDescriptionKey: "服务返回状态码 HTTP \(http.statusCode)"])
        }
        let envelope = try JSONDecoder().decode(APIResponse<T>.self, from: data)
        guard envelope.code == 0, let payload = envelope.data else {
            throw NSError(domain: "TripAPI", code: envelope.code, userInfo: [NSLocalizedDescriptionKey: envelope.message])
        }
        return payload
    }

    public static func mapRemoteBlocks(_ blocks: [RemoteAgentBlock]) -> [AgentBlockItem] {
        blocks.compactMap { block in
            switch block.blockType {
            case "TEXT":
                let text = block.payload["text"]?.stringValue ?? ""
                return AgentBlockItem(id: block.blockId, blockType: block.blockType, content: .text(text))
            case "INTENT_SUMMARY":
                let title = block.payload["title"]?.stringValue ?? "已理解你的旅行条件"
                let badge = block.payload["statusBadge"]?.stringValue ?? "已核实参考"
                let chips = block.payload["chips"]?.decode([IntentChip].self) ?? []
                return AgentBlockItem(id: block.blockId, blockType: block.blockType,
                                      content: .intentSummary(title: title, statusBadge: badge, chips: chips))
            case "WIDGET_LOCATION_PICKER":
                let field = block.payload["field"]?.stringValue ?? "origin"
                let title = block.payload["title"]?.stringValue ?? "选择城市"
                let subtitle = block.payload["subtitle"]?.stringValue ?? "在地图上点选或下方快捷选择"
                let multi = block.payload["multiSelect"]?.boolValue ?? false
                let allowLoc = block.payload["allowCurrentLocation"]?.boolValue ?? false
                let cities = block.payload["cities"]?.decode([PlaceCandidate].self) ?? []
                return AgentBlockItem(id: block.blockId, blockType: block.blockType,
                                      content: .locationPicker(field: field, title: title, subtitle: subtitle,
                                                               multiSelect: multi, allowCurrentLocation: allowLoc, cities: cities))
            case "WIDGET_DATE_PICKER":
                let field = block.payload["field"]?.stringValue ?? "dateRange"
                let title = block.payload["title"]?.stringValue ?? "选择出行日期与天数"
                let subtitle = block.payload["subtitle"]?.stringValue ?? "可选择日期区间或快捷天数"
                let start = block.payload["defaultStartDate"]?.stringValue ?? "2026-12-18"
                let presets = block.payload["quickPresets"]?.decode([DatePreset].self) ?? [
                    DatePreset(label: "周末 2 天", days: 2),
                    DatePreset(label: "小长假 3 天", days: 3),
                    DatePreset(label: "经典 5 天", days: 5),
                    DatePreset(label: "深度 7 天", days: 7)
                ]
                return AgentBlockItem(id: block.blockId, blockType: block.blockType,
                                      content: .datePicker(field: field, title: title, subtitle: subtitle,
                                                           defaultStartDate: start, presets: presets))
            case "PLANNING_PROGRESS":
                let jobId = block.payload["jobId"]?.stringValue ?? ""
                let stage = block.payload["stage"]?.stringValue ?? "PARSE_INTENT"
                let msg = block.payload["message"]?.stringValue ?? "正在规划…"
                let stages = block.payload["stages"]?.decode([PlanningStageItem].self) ?? []
                return AgentBlockItem(id: block.blockId, blockType: block.blockType,
                                      content: .planningProgress(jobId: jobId, stage: stage, message: msg, stages: stages))
            case "REGION_RECOMMEND_LIST":
                let region = block.payload["region"]?.stringValue ?? ""
                let days = block.payload["days"]?.intValue ?? 5
                let origin = block.payload["origin"]?.stringValue
                let combos = block.payload["combos"]?.decode([RegionComboOption].self) ?? []
                return AgentBlockItem(id: block.blockId, blockType: block.blockType,
                                      content: .regionRecommendList(region: region, days: days, origin: origin, combos: combos))
            case "PLAN_CANDIDATE_LIST":
                let jobId = block.payload["jobId"]?.stringValue ?? ""
                let summary = block.payload["summary"]?.stringValue ?? "为你生成了以下推荐方案："
                let plans = block.payload["plans"]?.decode([PlanCandidate].self) ?? []
                return AgentBlockItem(id: block.blockId, blockType: block.blockType,
                                      content: .planCandidateList(jobId: jobId, summary: summary, plans: plans))
            case "FOLLOWUP_SUGGESTIONS":
                let suggestions = block.payload["suggestions"]?.decode([FollowupSuggestion].self) ?? []
                return AgentBlockItem(id: block.blockId, blockType: block.blockType, content: .followupSuggestions(suggestions))
            default:
                return nil
            }
        }
    }
}

public enum DemoCatalog {
    public static let cities: [PlaceCandidate] = [
        PlaceCandidate(cityCode: "420100", name: "武汉", province: "湖北省", region: "华中", latitude: 30.5928, longitude: 114.3055, crs: "GCJ-02", highlights: ["黄鹤楼", "东湖绿道"], tags: ["美食", "历史"]),
        PlaceCandidate(cityCode: "510100", name: "成都", province: "四川省", region: "西南", latitude: 30.5728, longitude: 104.0668, crs: "GCJ-02", highlights: ["大熊猫基地", "人民公园茶馆"], tags: ["美食", "大熊猫"]),
        PlaceCandidate(cityCode: "500100", name: "重庆", province: "重庆市", region: "西南", latitude: 29.5630, longitude: 106.5516, crs: "GCJ-02", highlights: ["洪崖洞", "李子坝轻轨"], tags: ["美食", "夜景"]),
        PlaceCandidate(cityCode: "511100", name: "乐山", province: "四川省", region: "西南", latitude: 29.5521, longitude: 103.7656, crs: "GCJ-02", highlights: ["乐山大佛", "张公桥美食"], tags: ["顺路推荐", "美食"]),
        PlaceCandidate(cityCode: "610100", name: "西安", province: "陕西省", region: "西北", latitude: 34.3416, longitude: 108.9398, crs: "GCJ-02", highlights: ["兵马俑", "大唐不夜城"], tags: ["历史", "美食"]),
        PlaceCandidate(cityCode: "320100", name: "南京", province: "江苏省", region: "华东", latitude: 32.0603, longitude: 118.7969, crs: "GCJ-02", highlights: ["中山陵", "夫子庙"], tags: ["历史", "人文"]),
        PlaceCandidate(cityCode: "320500", name: "苏州", province: "江苏省", region: "华东", latitude: 31.2989, longitude: 120.5853, crs: "GCJ-02", highlights: ["拙政园", "平江路"], tags: ["园林", "轻松"]),
        PlaceCandidate(cityCode: "330100", name: "杭州", province: "浙江省", region: "华东", latitude: 30.2741, longitude: 120.1551, crs: "GCJ-02", highlights: ["西湖", "灵隐寺"], tags: ["自然", "轻松"]),
        PlaceCandidate(cityCode: "310100", name: "上海", province: "上海市", region: "华东", latitude: 31.2304, longitude: 121.4737, crs: "GCJ-02", highlights: ["外滩", "武康路"], tags: ["都市", "摄影"]),
        PlaceCandidate(cityCode: "110100", name: "北京", province: "北京市", region: "华北", latitude: 39.9042, longitude: 116.4074, crs: "GCJ-02", highlights: ["故宫", "颐和园"], tags: ["历史", "人文"]),
        PlaceCandidate(cityCode: "532900", name: "大理", province: "云南省", region: "西南", latitude: 25.6065, longitude: 100.2676, crs: "GCJ-02", highlights: ["洱海", "大理古城"], tags: ["自然", "治愈"]),
        PlaceCandidate(cityCode: "350200", name: "厦门", province: "福建省", region: "华东", latitude: 24.4798, longitude: 118.0894, crs: "GCJ-02", highlights: ["鼓浪屿", "环岛路"], tags: ["海滨", "轻松"])
    ]
}
