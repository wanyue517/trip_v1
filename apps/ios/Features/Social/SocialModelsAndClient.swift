import Foundation

// MARK: - Storage & Social Models

public struct StorageLimits: Codable, Sendable {
    public let providerType: String
    public let directUploadEnabled: Bool
    public let maxImageMb: Int
    public let maxVideoMb: Int
    public let maxVideoSec: Int
}

public struct StorageUploadGrant: Codable, Sendable {
    public let assetId: String
    public let providerType: String
    public let uploadMethod: String
    public let uploadUrl: String
    public let publicUrl: String
    public let headers: [String: String]?
    public let expiresInSeconds: Int?
}

public struct LocalUploadResult: Codable, Sendable {
    public let assetId: String
    public let publicUrl: String
    public let mediaType: String
}

public struct SocialMediaItem: Codable, Identifiable, Hashable, Sendable {
    public let id: String
    public let mediaType: String
    public let mediaUrl: String
    public let coverUrl: String?
    public let width: Int?
    public let height: Int?
    public let durationSec: Int?
}

public struct SocialPostItem: Codable, Identifiable, Hashable, Sendable {
    public let id: String
    public let postType: String?
    public let authorId: String
    public let authorName: String
    public let tripId: String?
    public let refStopNodeKey: String?
    public let originCityName: String?
    public let coverUrl: String?
    public let summaryTag: String?
    public let snapshotJson: String?
    public var forkCount: Int?
    public let cityId: String?
    public let cityName: String?
    public let poiId: String?
    public let poiTitle: String?
    public let title: String?
    public let content: String
    public let mediaType: String
    public let visibility: String
    public var likeCount: Int
    public var commentCount: Int
    public var bookmarkCount: Int
    public let status: String
    public var likedByMe: Bool
    public var bookmarkedByMe: Bool
    public let media: [SocialMediaItem]
    public let createdAt: String?

    public var resolvedPostType: String {
        let t = (postType ?? "MOMENT").uppercased()
        return t.isEmpty ? "MOMENT" : t
    }

    public var isShareCard: Bool {
        resolvedPostType != "MOMENT"
    }
}

public struct ShareSnapshotItem: Codable, Hashable, Sendable {
    public let type: String?
    public let poiType: String?
    public let title: String?
    public let startsAt: String?
    public let endsAt: String?
    public let durationMin: Int?
}

public struct ShareSnapshotDayPlan: Codable, Hashable, Sendable {
    public let dayIndex: Int?
    public let summary: String?
    public let items: [ShareSnapshotItem]?
}

public struct ShareSnapshotStop: Codable, Hashable, Sendable {
    public let nodeKey: String?
    public let displayName: String?
    public let role: String?
    public let stayNights: Int?
    public let highlights: [String]?
    public let dayPlans: [ShareSnapshotDayPlan]?
}

public struct ShareSnapshotLeg: Codable, Hashable, Sendable {
    public let fromName: String?
    public let toName: String?
    public let mode: String?
    public let fromStation: String?
    public let toStation: String?
    public let durationMin: Int?
}

public struct ShareSnapshotData: Codable, Hashable, Sendable {
    public let postType: String?
    public let title: String?
    public let cityName: String?
    public let originCity: String?
    public let totalDays: Int?
    public let arrivalHub: String?
    public let departureHub: String?
    public let poiSeeds: [String]?
    public let stops: [ShareSnapshotStop]?
    public let legs: [ShareSnapshotLeg]?
    public let dayPlans: [ShareSnapshotDayPlan]?
}

public struct ForkRouteOption: Codable, Identifiable, Hashable, Sendable {
    public var id: Int { optionIndex }
    public let optionIndex: Int
    public let strategyLabel: String?
    public let title: String?
    public let totalDays: Int?
    public let budgetMin: Int?
    public let budgetMax: Int?
    public let firstArrivalHub: String?
    public let firstArrivalMode: String?
    public let firstLegDurationMin: Int?
    public let origFirstHub: String?
    public let hubChanged: Bool?
    public let lateArrivalRisk: Bool?
}

public struct ForkOptionsResponse: Codable, Sendable {
    public let postId: String
    public let postType: String
    public let originCity: String
    public let originalOriginCity: String?
    public let baseDays: Int
    public let effectiveDays: Int
    public let options: [ForkRouteOption]
}

public struct ChannelDiscoveryItem: Codable, Identifiable, Hashable, Sendable {
    public let id: String
    public let itemType: String
    public let cityName: String
    public let province: String?
    public let poiTitle: String?
    public let title: String
    public let subtitle: String?
    public let badge: String?
    public let distanceKm: Int?
    public let coverUrl: String?
    public let tags: [String]?
    public let actionPrompt: String
}

public struct ChannelDiscoveryResponse: Codable, Sendable {
    public let channelType: String
    public let title: String
    public let subtitle: String
    public let originCity: String
    public let items: [ChannelDiscoveryItem]
    public let relatedPosts: [SocialPostItem]
}

public struct DestinationCostProfile: Codable, Sendable {
    public let hotelMin: Int?
    public let hotelMax: Int?
    public let diningMin: Int?
    public let diningMax: Int?
}

public struct DestinationPoiItem: Codable, Identifiable, Hashable, Sendable {
    public let id: String
    public let title: String
    public let category: String?
    public let poiType: String?
    public let scenicLevel: String?
    public let summary: String?
    public let imageUrl: String?
    public let ticketInfo: String?
    public let openTimeRange: String?
}

public struct DestinationDetailResponse: Codable, Sendable {
    public let cityName: String
    public let displayTitle: String
    public let province: String?
    public let intro: String?
    public let coverUrl: String?
    public let galleryImages: [String]?
    public let distanceKm: Int?
    public let railTimeHint: String?
    public let recommendedDays: String?
    public let costProfile: DestinationCostProfile?
    public let topPois: [DestinationPoiItem]
    public let relatedPosts: [SocialPostItem]
    public let actionPrompt: String
}

public struct SocialCommentItem: Codable, Identifiable, Hashable, Sendable {
    public let id: String
    public let postId: String
    public let authorId: String
    public let authorName: String
    public let rootCommentId: String?
    public let replyToName: String?
    public let content: String
    public let likeCount: Int
    public let createdAt: String?
}

public struct SocialInteractionResult: Codable, Sendable {
    public let active: Bool
    public let count: Int
}

public struct SocialReportResult: Codable, Sendable {
    public let reported: Bool
    public let autoHidden: Bool
    public let message: String
}

public struct UploadedMediaPayload: Encodable, Sendable {
    public let assetId: String?
    public let mediaType: String
    public let mediaUrl: String
    public let coverUrl: String?
    public let width: Int?
    public let height: Int?
    public let durationSec: Int?
}

// MARK: - APIClient Social & Direct Upload Extensions

private struct UploadGrantBody: Encodable {
    let fileName: String
    let mimeType: String
    let sizeBytes: Int
    let bizScope: String
    let width: Int?
    let height: Int?
    let durationSec: Int?
}

private struct CreatePostBody: Encodable {
    let tripId: String?
    let cityName: String?
    let poiTitle: String?
    let title: String?
    let content: String
    let visibility: String
    let media: [UploadedMediaPayload]
}

private struct CreateCommentBody: Encodable {
    let content: String
    let rootCommentId: String?
    let replyToName: String?
}

private struct CreateReportBody: Encodable {
    let targetType: String
    let targetId: String
    let reasonCode: String
    let reasonDetail: String?
}

extension APIClient {
    public func fetchStorageLimits() async throws -> StorageLimits {
        try await request(path: "/api/v1/storage/limits", method: "GET")
    }

    public func uploadMediaDirect(
        data: Data,
        fileName: String,
        mimeType: String,
        bizScope: String = "SOCIAL",
        width: Int? = nil,
        height: Int? = nil,
        durationSec: Int? = nil
    ) async throws -> (assetId: String, publicUrl: String) {
        var grantBody: [String: Any] = [
            "fileName": fileName,
            "mimeType": mimeType,
            "sizeBytes": data.count,
            "bizScope": bizScope
        ]
        if let width { grantBody["width"] = width }
        if let height { grantBody["height"] = height }
        if let durationSec { grantBody["durationSec"] = durationSec }

        let grant: StorageUploadGrant = try await request(
            path: "/api/v1/storage/upload-grant",
            method: "POST",
            body: grantBody
        )

        if grant.uploadMethod.uppercased() == "PUT", let url = URL(string: grant.uploadUrl) {
            var putReq = URLRequest(url: url)
            putReq.httpMethod = "PUT"
            putReq.setValue(mimeType, forHTTPHeaderField: "Content-Type")
            grant.headers?.forEach { putReq.setValue($1, forHTTPHeaderField: $0) }
            putReq.httpBody = data
            let (putData, resp) = try await URLSession.shared.data(for: putReq)
            guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                let code = (resp as? HTTPURLResponse)?.statusCode ?? 500
                let bodyText = String(data: putData.prefix(300), encoding: .utf8) ?? ""
                let msg = "直传存储失败（HTTP \(code)）"
                reportClientError(
                    module: "STORAGE_UPLOAD",
                    errorCode: "DIRECT_PUT_HTTP_\(code)",
                    message: "\(msg) file=\(fileName) size=\(data.count) \(bodyText)",
                    requestPath: grant.uploadUrl
                )
                throw NSError(domain: "TripAPI", code: code, userInfo: [NSLocalizedDescriptionKey: msg])
            }
            return (grant.assetId, grant.publicUrl)
        } else {
            guard let url = absoluteMediaURL(grant.uploadUrl) else {
                throw URLError(.badURL)
            }
            let boundary = "Boundary-\(UUID().uuidString)"
            var req = URLRequest(url: url)
            req.httpMethod = "POST"
            req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
            if let token = accessToken {
                req.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization")
            }
            var body = Data()
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"file\"; filename=\"\(fileName)\"\r\n".data(using: .utf8)!)
            body.append("Content-Type: \(mimeType)\r\n\r\n".data(using: .utf8)!)
            body.append(data)
            body.append("\r\n--\(boundary)--\r\n".data(using: .utf8)!)
            req.httpBody = body

            let (respData, resp) = try await URLSession.shared.data(for: req)
            guard let http = resp as? HTTPURLResponse, (200..<300).contains(http.statusCode) else {
                let code = (resp as? HTTPURLResponse)?.statusCode ?? 500
                let parsedMsg = (try? JSONDecoder().decode(APIResponse<String?>.self, from: respData))?.message
                let msg = (parsedMsg?.isEmpty == false) ? parsedMsg! : "文件上传失败（HTTP \(code)）"
                reportClientError(
                    module: "STORAGE_UPLOAD",
                    errorCode: "LOCAL_UPLOAD_HTTP_\(code)",
                    message: "\(msg) file=\(fileName) size=\(data.count)",
                    requestPath: grant.uploadUrl
                )
                throw NSError(domain: "TripAPI", code: code, userInfo: [NSLocalizedDescriptionKey: msg])
            }
            let envelope = try JSONDecoder().decode(APIResponse<LocalUploadResult>.self, from: respData)
            guard envelope.code == 0, let res = envelope.data else {
                reportClientError(
                    module: "STORAGE_UPLOAD",
                    errorCode: "LOCAL_UPLOAD_BIZ_\(envelope.code)",
                    message: "\(envelope.message) file=\(fileName) size=\(data.count)",
                    requestPath: grant.uploadUrl
                )
                throw NSError(domain: "TripAPI", code: envelope.code, userInfo: [NSLocalizedDescriptionKey: envelope.message])
            }
            return (res.assetId, res.publicUrl)
        }
    }

    public func createSocialPost(
        tripId: String?,
        cityName: String?,
        poiTitle: String?,
        title: String?,
        content: String,
        visibility: String,
        media: [UploadedMediaPayload]
    ) async throws -> SocialPostItem {
        let mediaArr: [[String: Any]] = media.map { m in
            var d: [String: Any] = ["mediaType": m.mediaType, "mediaUrl": m.mediaUrl]
            if let a = m.assetId { d["assetId"] = a }
            if let c = m.coverUrl { d["coverUrl"] = c }
            if let w = m.width { d["width"] = w }
            if let h = m.height { d["height"] = h }
            if let s = m.durationSec { d["durationSec"] = s }
            return d
        }
        var postBody: [String: Any] = [
            "content": content,
            "visibility": visibility,
            "media": mediaArr
        ]
        if let tripId { postBody["tripId"] = tripId }
        if let cityName { postBody["cityName"] = cityName }
        if let poiTitle { postBody["poiTitle"] = poiTitle }
        if let title { postBody["title"] = title }

        return try await request(path: "/api/v1/social/posts", method: "POST", body: postBody)
    }

    public func fetchPublicMoments(
        cityName: String,
        poiTitle: String? = nil,
        cursorId: String? = nil,
        limit: Int = 10
    ) async throws -> [SocialPostItem] {
        var parts = ["limit=\(limit)"]
        if let encCity = cityName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            parts.append("cityName=\(encCity)")
        }
        if let poi = poiTitle, !poi.isEmpty,
           let encPoi = poi.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            parts.append("poiTitle=\(encPoi)")
        }
        if let c = cursorId, !c.isEmpty {
            parts.append("cursorId=\(c)")
        }
        return try await request(path: "/api/v1/social/posts/public?\(parts.joined(separator: "&"))", method: "GET")
    }

    public func togglePostLike(postId: String, like: Bool) async throws -> SocialInteractionResult {
        try await request(path: "/api/v1/social/posts/\(postId)/like", method: like ? "POST" : "DELETE")
    }

    public func togglePostBookmark(postId: String, bookmark: Bool) async throws -> SocialInteractionResult {
        try await request(path: "/api/v1/social/posts/\(postId)/bookmark", method: bookmark ? "POST" : "DELETE")
    }

    public func fetchPostComments(postId: String) async throws -> [SocialCommentItem] {
        try await request(path: "/api/v1/social/posts/\(postId)/comments", method: "GET")
    }

    public func addPostComment(postId: String, content: String, rootCommentId: String? = nil, replyToName: String? = nil) async throws -> SocialCommentItem {
        var body: [String: Any] = ["content": content]
        if let rootCommentId { body["rootCommentId"] = rootCommentId }
        if let replyToName { body["replyToName"] = replyToName }
        return try await request(path: "/api/v1/social/posts/\(postId)/comments", method: "POST", body: body)
    }

    public func submitSocialReport(targetType: String, targetId: String, reasonCode: String, reasonDetail: String? = nil) async throws -> SocialReportResult {
        var body: [String: Any] = [
            "targetType": targetType,
            "targetId": targetId,
            "reasonCode": reasonCode
        ]
        if let reasonDetail { body["reasonDetail"] = reasonDetail }
        return try await request(path: "/api/v1/social/reports", method: "POST", body: body)
    }

    // MARK: - Home Discovery Waterfall & Trip/CityGuide Sharing + Forking

    public func fetchDiscoverFeed(
        postType: String = "ALL",
        cursorId: String? = nil,
        limit: Int = 20
    ) async throws -> [SocialPostItem] {
        var parts = ["limit=\(limit)"]
        if !postType.isEmpty, postType != "ALL" {
            parts.append("postType=\(postType)")
        }
        if let c = cursorId, !c.isEmpty {
            parts.append("cursorId=\(c)")
        }
        return try await request(path: "/api/v1/social/feed/discover?\(parts.joined(separator: "&"))", method: "GET")
    }

    public func shareTrip(tripId: String, content: String?, visibility: String = "PUBLIC") async throws -> SocialPostItem {
        var body: [String: Any] = ["visibility": visibility]
        if let content, !content.isEmpty { body["content"] = content }
        return try await request(path: "/api/v1/social/shares/trip/\(tripId)", method: "POST", body: body)
    }

    public func shareCityGuide(tripId: String, nodeKey: String, content: String?, visibility: String = "PUBLIC") async throws -> SocialPostItem {
        var body: [String: Any] = [
            "tripId": tripId,
            "nodeKey": nodeKey,
            "visibility": visibility
        ]
        if let content, !content.isEmpty { body["content"] = content }
        return try await request(path: "/api/v1/social/shares/city-guide", method: "POST", body: body)
    }

    public func fetchForkOptions(
        postId: String,
        originCity: String,
        customDays: Int? = nil,
        extendDayOnLateArrival: Bool = false
    ) async throws -> ForkOptionsResponse {
        var body: [String: Any] = [
            "originCity": originCity,
            "extendDayOnLateArrival": extendDayOnLateArrival
        ]
        if let customDays { body["customDays"] = customDays }
        return try await request(path: "/api/v1/social/shares/\(postId)/fork-options", method: "POST", body: body)
    }

    public func forkShareToMyTrip(
        postId: String,
        mode: String,
        originCity: String? = nil,
        optionIndex: Int = 0,
        customDays: Int? = nil,
        customPois: [String]? = nil,
        extendDayOnLateArrival: Bool = false
    ) async throws -> TripDetail {
        var body: [String: Any] = [
            "mode": mode,
            "optionIndex": optionIndex,
            "extendDayOnLateArrival": extendDayOnLateArrival
        ]
        if let originCity, !originCity.isEmpty { body["originCity"] = originCity }
        if let customDays { body["customDays"] = customDays }
        if let customPois, !customPois.isEmpty { body["customPois"] = customPois }
        return try await request(path: "/api/v1/social/shares/\(postId)/fork", method: "POST", body: body)
    }

    // MARK: - Home Discovery Channels & Destination Detail

    public func fetchChannelDiscovery(type: String, originCity: String) async throws -> ChannelDiscoveryResponse {
        let encOrigin = originCity.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? originCity
        return try await request(path: "/api/v1/discover/channel?type=\(type)&originCity=\(encOrigin)", method: "GET")
    }

    public func fetchDestinationDetail(cityName: String, originCity: String, comboTitle: String? = nil) async throws -> DestinationDetailResponse {
        let encCity = cityName.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? cityName
        let encOrigin = originCity.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) ?? originCity
        var path = "/api/v1/discover/destination?cityName=\(encCity)&originCity=\(encOrigin)"
        if let combo = comboTitle, !combo.isEmpty,
           let encCombo = combo.addingPercentEncoding(withAllowedCharacters: .urlQueryAllowed) {
            path += "&comboTitle=\(encCombo)"
        }
        return try await request(path: path, method: "GET")
    }

    // MARK: - User Profile Update (Avatar / Cover / Nickname / Bio)

    public func updateMyProfile(
        displayName: String? = nil,
        avatarUrl: String? = nil,
        coverUrl: String? = nil,
        bio: String? = nil,
        departureHabit: String? = nil
    ) async throws -> UserProfile {
        var body: [String: Any] = [:]
        if let displayName { body["displayName"] = displayName }
        if let avatarUrl { body["avatarUrl"] = avatarUrl }
        if let coverUrl { body["coverUrl"] = coverUrl }
        if let bio { body["bio"] = bio }
        if let departureHabit { body["departureHabit"] = departureHabit }
        return try await request(path: "/api/v1/users/me/profile", method: "PATCH", body: body)
    }
}
