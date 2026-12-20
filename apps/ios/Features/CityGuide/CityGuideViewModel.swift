import CoreLocation
import Foundation
import Observation

@MainActor
@Observable
public final class CityGuideViewModel {
    private static var guideCache: [String: CityGuide] = [:]

    public let trip: TripDetail
    public let stop: CityStopItem

    private var cacheKey: String { "\(trip.tripId)_\(stop.nodeKey)" }

    public var guide: CityGuide?
    public var selectedDayIndex: Int = 0
    public var selectedPace: String = "MODERATE"
    public var isLoading: Bool = false
    public var isOptimizingRoute: Bool = false
    public var errorMessage: String?
    public var catalogSpots: [CityCatalogSpot] = []
    public var searchCatalogSpots: [CityCatalogSpot] = []
    public var isSearchingCatalog: Bool = false
    public var roadSegments: [CachedRoadSegment] = []

    public init(trip: TripDetail, stop: CityStopItem) {
        self.trip = trip
        self.stop = stop
    }

    public var currentDay: DayPlan? {
        guard let days = guide?.days, !days.isEmpty else { return nil }
        let safeIdx = min(max(0, selectedDayIndex), days.count - 1)
        return days[safeIdx]
    }

    public func loadIfNeeded(appState: AppState) async {
        if guide != nil { return }
        if let cached = Self.guideCache[cacheKey], cached.generated {
            guide = cached
            return
        }
        // Offline-First: load persisted disk cache immediately so weak-signal/tunnels open in 0ms
        if let diskCached = OfflineTripStore.shared.loadCityGuide(tripId: trip.tripId, nodeKey: stop.nodeKey), diskCached.generated {
            guide = diskCached
            Self.guideCache[cacheKey] = diskCached
            return
        }
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                let fetched = try await appState.apiClient.getCityGuide(tripId: trip.tripId, nodeKey: stop.nodeKey)
                if fetched.generated {
                    guide = fetched
                    Self.guideCache[cacheKey] = fetched
                    OfflineTripStore.shared.saveCityGuide(fetched)
                    return
                }
                let generated = try await appState.apiClient.generateCityGuide(
                    tripId: trip.tripId,
                    nodeKey: stop.nodeKey,
                    pace: selectedPace
                )
                guide = generated
                Self.guideCache[cacheKey] = generated
                OfflineTripStore.shared.saveCityGuide(generated)
                return
            } catch {
                errorMessage = "加载失败：\(error.localizedDescription)"
            }
        }
        guide = buildLocalGuide(pace: selectedPace)
    }

    public func regenerate(pace: String, appState: AppState) async {
        selectedPace = pace
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }

        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                let regenerated = try await appState.apiClient.generateCityGuide(
                    tripId: trip.tripId,
                    nodeKey: stop.nodeKey,
                    pace: pace
                )
                guide = regenerated
                Self.guideCache[cacheKey] = regenerated
                OfflineTripStore.shared.saveCityGuide(regenerated)
                selectedDayIndex = 0
                return
            } catch {
                errorMessage = "重新生成失败：\(error.localizedDescription)"
            }
        }
        guide = buildLocalGuide(pace: pace)
        selectedDayIndex = 0
    }

    public func loadCityCatalog(appState: AppState) async {
        guard catalogSpots.isEmpty, !appState.useOfflineDemoMode else { return }
        let city = stop.parentCityName ?? stop.primaryTitle
        do {
            try await appState.ensureAuthenticated()
            catalogSpots = try await appState.apiClient.fetchCityCatalog(cityName: city, query: nil, limit: 40)
        } catch {
            // Non-blocking: catalog enriches map pins & picker
        }
    }

    public func searchCatalog(query: String, appState: AppState) async {
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty, !appState.useOfflineDemoMode else {
            searchCatalogSpots = []
            isSearchingCatalog = false
            return
        }
        isSearchingCatalog = true
        defer { isSearchingCatalog = false }
        let city = stop.parentCityName ?? stop.primaryTitle
        do {
            try await appState.ensureAuthenticated()
            searchCatalogSpots = try await appState.apiClient.fetchCityCatalog(cityName: city, query: trimmed, limit: 30)
        } catch {
            searchCatalogSpots = []
        }
    }

    public func setStartPoint(name: String?, lat: Double?, lng: Double?, appState: AppState) async {
        isLoading = true
        errorMessage = nil
        defer { isLoading = false }
        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                let updated = try await appState.apiClient.setStartPoint(
                    tripId: trip.tripId,
                    nodeKey: stop.nodeKey,
                    name: name,
                    latitude: lat,
                    longitude: lng
                )
                guide = updated
                Self.guideCache[cacheKey] = updated
                OfflineTripStore.shared.saveCityGuide(updated)
                await refreshRoadSegments(preferTransit: appState.currentUser.preferences.cityTransitPref == "TRANSIT")
            } catch {
                errorMessage = error.localizedDescription
            }
        }
    }

    public func optimizeDaySelection(
        spots: [[String: Any]],
        replanFutureDays: Bool = true,
        appState: AppState
    ) async -> Bool {
        guard let day = currentDay else { return false }
        isOptimizingRoute = true
        errorMessage = nil
        defer { isOptimizingRoute = false }
        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                let updated = try await appState.apiClient.optimizeDaySelection(
                    tripId: trip.tripId,
                    dayPlanId: day.dayPlanId,
                    spots: spots,
                    replanFutureDays: replanFutureDays
                )
                guide = updated
                Self.guideCache[cacheKey] = updated
                OfflineTripStore.shared.saveCityGuide(updated)
                await refreshRoadSegments(preferTransit: appState.currentUser.preferences.cityTransitPref == "TRANSIT")
                return true
            } catch {
                errorMessage = error.localizedDescription
                return false
            }
        }
        return false
    }

    public func refreshRoadSegments(preferTransit: Bool) async {
        guard let day = currentDay else {
            roadSegments = []
            return
        }
        let routePoints: [CLLocationCoordinate2D] = {
            var pts: [CLLocationCoordinate2D] = []
            if let sp = guide?.startPoint, let lat = sp.latitude, let lng = sp.longitude {
                pts.append(CLLocationCoordinate2D(latitude: lat, longitude: lng))
            }
            for item in day.items
            where !item.isNearbyAlt
                && item.normalizedStatus != "SKIPPED"
                && item.normalizedStatus != "POSTPONED"
                && item.type.uppercased() != "HOTEL"
                && item.type.uppercased() != "TRANSIT"
                && item.poiType?.uppercased() != "ANCHOR" {
                if let lat = item.latitude, let lng = item.longitude {
                    pts.append(CLLocationCoordinate2D(latitude: lat, longitude: lng))
                }
            }
            return pts
        }()
        guard routePoints.count >= 2 else {
            roadSegments = []
            return
        }
        var results: [CachedRoadSegment] = []
        for i in 0..<(routePoints.count - 1) {
            let seg = await RoutePolylineCache.shared.resolveLeg(
                from: routePoints[i],
                to: routePoints[i + 1],
                preferTransitLabel: preferTransit
            )
            results.append(seg)
        }
        roadSegments = results
    }

    /// Returns (dayIndex, status) if the given spot already exists on another day in this city.
    public func existingSpotPlacement(title: String) -> (dayIndex: Int, status: String)? {
        guard let days = guide?.days else { return nil }
        let norm = Self.normalizeSpotTitle(title)
        for (idx, d) in days.enumerated() where idx != selectedDayIndex {
            for item in d.items {
                if Self.normalizeSpotTitle(item.title) == norm,
                   item.normalizedStatus != "SKIPPED" && item.normalizedStatus != "POSTPONED" {
                    return (d.dayIndex, item.normalizedStatus)
                }
            }
        }
        return nil
    }

    public func swapItem(
        itemId: String,
        newTitle: String? = nil,
        newType: String? = nil,
        notes: String? = nil,
        lat: Double? = nil,
        lng: Double? = nil,
        rainyIndoor: Bool = false,
        appState: AppState
    ) async {
        guard var current = guide, selectedDayIndex < current.days.count else { return }
        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                let updated = try await appState.apiClient.swapPlanItem(
                    tripId: trip.tripId,
                    itemId: itemId,
                    newTitle: newTitle,
                    newType: newType,
                    notes: notes,
                    latitude: lat,
                    longitude: lng,
                    rainyIndoor: rainyIndoor
                )
                if let idx = current.days[selectedDayIndex].items.firstIndex(where: { $0.itemId == itemId }) {
                    current.days[selectedDayIndex].items[idx] = updated
                    guide = current
                    Self.guideCache[cacheKey] = current
                    OfflineTripStore.shared.saveCityGuide(current)
                }
            } catch {
                errorMessage = error.localizedDescription
            }
        }
    }

    public func postponeItem(itemId: String, appState: AppState) async {
        await updateItemStatus(itemId: itemId, status: "POSTPONED", visitSource: "MANUAL", appState: appState)
    }

    public func updateItemStatus(
        itemId: String,
        status: String,
        visitSource: String = "MANUAL",
        appState: AppState
    ) async {
        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                let updated = try await appState.apiClient.updatePlanItemStatus(
                    tripId: trip.tripId,
                    itemId: itemId,
                    status: status,
                    visitSource: visitSource
                )
                guide = updated
                Self.guideCache[cacheKey] = updated
                OfflineTripStore.shared.saveCityGuide(updated)
            } catch {
                errorMessage = error.localizedDescription
            }
            return
        }
        // Offline demo fallback
        if var current = guide, selectedDayIndex < current.days.count,
           let idx = current.days[selectedDayIndex].items.firstIndex(where: { $0.itemId == itemId }) {
            current.days[selectedDayIndex].items[idx].status = status
            if status == "VISITED" { current.days[selectedDayIndex].items[idx].locked = true }
            guide = current
        }
    }

    public func reloadFromServer(appState: AppState) async {
        guard !appState.useOfflineDemoMode else { return }
        do {
            try await appState.ensureAuthenticated()
            let fetched = try await appState.apiClient.getCityGuide(tripId: trip.tripId, nodeKey: stop.nodeKey)
            if fetched.generated {
                guide = fetched
                Self.guideCache[cacheKey] = fetched
                OfflineTripStore.shared.saveCityGuide(fetched)
            }
        } catch {
            // Silent background refresh
        }
    }

    // MARK: - Time-Aware Pending Spot Confirmation Window
    public var isPromptSheetExpanded: Bool = true
    public var dismissedPromptKeys: Set<String> = []

    private static let isoDayFormatter: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        f.locale = Locale(identifier: "en_US_POSIX")
        return f
    }()

    public struct PendingPromptContext {
        public let dayIndex: Int
        public let windowKey: String
        public let canPostpone: Bool
        public let items: [PlanItem]
    }

    public func computePendingPrompt(now: Date = Date()) -> PendingPromptContext? {
        guard let days = guide?.days, !days.isEmpty else { return nil }
        let tripStatus = trip.state.uppercased()
        if tripStatus == "COMPLETED" || tripStatus == "ARCHIVED" || tripStatus == "CANCELLED" {
            return nil
        }
        let cal = Calendar.current
        let todayStr = Self.isoDayFormatter.string(from: now)
        let yesterdayStr = cal.date(byAdding: .day, value: -1, to: now).map { Self.isoDayFormatter.string(from: $0) }
        let hour = cal.component(.hour, from: now)
        let minute = cal.component(.minute, from: now)
        let minsOfDay = hour * 60 + minute

        let safeIdx = min(max(0, selectedDayIndex), days.count - 1)
        let day = days[safeIdx]
        guard let dayDate = day.localDate, !dayDate.isEmpty else { return nil }

        let visitablePending = day.items.filter { item in
            let upper = item.type.uppercased()
            let poi = (item.poiType ?? "").uppercased()
            guard upper != "HOTEL" && upper != "TRANSIT" && poi != "ANCHOR" else { return false }
            let t = item.title
            if (t.contains("站") || t.contains("机场") || t.contains("枢纽"))
                && (t.hasPrefix("抵达") || t.hasPrefix("前往") || t.hasPrefix("离开")) {
                return false
            }
            if t.contains("酒店") || t.contains("入住") || t.contains("住宿") || t.contains("退房出发") {
                return false
            }
            return item.normalizedStatus == "PENDING"
        }
        guard !visitablePending.isEmpty else { return nil }

        let canPostpone = safeIdx + 1 < days.count
        if dayDate == todayStr {
            if minsOfDay >= 20 * 60 + 30 {
                let key = "\(trip.tripId)_\(stop.nodeKey)_d\(day.dayIndex)_evening"
                return PendingPromptContext(dayIndex: day.dayIndex, windowKey: key, canPostpone: canPostpone, items: visitablePending)
            }
            if minsOfDay >= 14 * 60 + 30 {
                let morningOnly = visitablePending.filter { $0.timePeriodLabel == "上午" }
                if !morningOnly.isEmpty {
                    let key = "\(trip.tripId)_\(stop.nodeKey)_d\(day.dayIndex)_afternoon"
                    return PendingPromptContext(dayIndex: day.dayIndex, windowKey: key, canPostpone: canPostpone, items: morningOnly)
                }
            }
        } else if let yStr = yesterdayStr, dayDate == yStr {
            let key = "\(trip.tripId)_\(stop.nodeKey)_d\(day.dayIndex)_nextday"
            return PendingPromptContext(dayIndex: day.dayIndex, windowKey: key, canPostpone: canPostpone, items: visitablePending)
        }
        return nil
    }

    public func isPromptDismissed(windowKey: String) -> Bool {
        if dismissedPromptKeys.contains(windowKey) { return true }
        return UserDefaults.standard.bool(forKey: "prompt_dismissed_\(windowKey)")
    }

    public func dismissPrompt(windowKey: String) {
        dismissedPromptKeys.insert(windowKey)
        UserDefaults.standard.set(true, forKey: "prompt_dismissed_\(windowKey)")
        isPromptSheetExpanded = false
    }

    public func reopenPrompt(windowKey: String) {
        dismissedPromptKeys.remove(windowKey)
        UserDefaults.standard.removeObject(forKey: "prompt_dismissed_\(windowKey)")
        isPromptSheetExpanded = true
    }

    public static func normalizeSpotTitle(_ raw: String) -> String {
        raw.trimmingCharacters(in: .whitespacesAndNewlines)
            .replacingOccurrences(of: "（", with: "(")
            .replacingOccurrences(of: "）", with: ")")
            .components(separatedBy: .whitespacesAndNewlines)
            .joined()
            .lowercased()
    }

    public var currentDayExistingSpotTitles: Set<String> {
        guard let day = currentDay else { return [] }
        return Set(day.items
            .filter { $0.type.uppercased() != "HOTEL" && ($0.poiType?.uppercased() != "ANCHOR") }
            .map { Self.normalizeSpotTitle($0.title) })
    }

    public var otherDaysExistingSpotMap: [String: Int] {
        guard let days = guide?.days else { return [:] }
        var map: [String: Int] = [:]
        for (idx, d) in days.enumerated() where idx != selectedDayIndex {
            for item in d.items where item.type.uppercased() != "HOTEL" && (item.poiType?.uppercased() != "ANCHOR") {
                map[Self.normalizeSpotTitle(item.title)] = d.dayIndex
            }
        }
        return map
    }

    public func addItem(
        title: String,
        type: String,
        startsAt: String,
        durationMin: Int,
        notes: String?,
        latitude: Double? = nil,
        longitude: Double? = nil,
        appState: AppState
    ) async {
        guard var current = guide, selectedDayIndex < current.days.count else { return }
        let day = current.days[selectedDayIndex]
        if currentDayExistingSpotTitles.contains(Self.normalizeSpotTitle(title)) {
            errorMessage = "当日行程已包含该地点"
            return
        }
        errorMessage = nil

        if !appState.useOfflineDemoMode {
            do {
                let created = try await appState.apiClient.addPlanItem(
                    tripId: trip.tripId,
                    dayPlanId: day.dayPlanId,
                    title: title,
                    type: type,
                    startsAt: startsAt,
                    durationMin: durationMin,
                    notes: notes,
                    latitude: latitude,
                    longitude: longitude
                )
                // Re-fetch guide so client matches exact boundary-safe server ordering (always between hub/hotel anchors)
                if let refreshed = try? await appState.apiClient.getCityGuide(tripId: trip.tripId, nodeKey: stop.nodeKey) {
                    guide = refreshed
                    Self.guideCache[cacheKey] = refreshed
                    OfflineTripStore.shared.saveCityGuide(refreshed)
                } else {
                    let insertIdx = min(max(0, created.seq - 1), current.days[selectedDayIndex].items.count)
                    current.days[selectedDayIndex].items.insert(created, at: insertIdx)
                    for i in current.days[selectedDayIndex].items.indices {
                        current.days[selectedDayIndex].items[i].seq = i + 1
                    }
                    guide = current
                    Self.guideCache[cacheKey] = current
                    OfflineTripStore.shared.saveCityGuide(current)
                }
                return
            } catch {
                errorMessage = error.localizedDescription
                return
            }
        }

        let newId = "local_\(Int(Date().timeIntervalSince1970 * 1000))"
        let nextSeq = (day.items.last?.seq ?? 0) + 1
        let item = PlanItem(
            itemId: newId,
            itemKey: "it_\(newId)",
            seq: nextSeq,
            type: type,
            title: title,
            placeRef: stop.displayName,
            startsAt: startsAt,
            endsAt: nil,
            durationMin: durationMin,
            ticketInfo: "自定义行程项",
            openHoursStatus: "开放时间待核实",
            notes: notes,
            latitude: latitude ?? stop.latitude,
            longitude: longitude ?? stop.longitude,
            locked: false,
            optionalItem: false
        )
        current.days[selectedDayIndex].items.append(item)
        guide = current
    }

    public func toggleLock(itemId: String, appState: AppState) async {
        guard var current = guide, selectedDayIndex < current.days.count else { return }
        errorMessage = nil

        if !appState.useOfflineDemoMode {
            do {
                let updated = try await appState.apiClient.togglePlanItemLock(tripId: trip.tripId, itemId: itemId)
                if let idx = current.days[selectedDayIndex].items.firstIndex(where: { $0.itemId == itemId }) {
                    current.days[selectedDayIndex].items[idx] = updated
                    guide = current
                    Self.guideCache[cacheKey] = current
                    OfflineTripStore.shared.saveCityGuide(current)
                }
                return
            } catch {
                errorMessage = error.localizedDescription
                return
            }
        }

        if let idx = current.days[selectedDayIndex].items.firstIndex(where: { $0.itemId == itemId }) {
            current.days[selectedDayIndex].items[idx].locked.toggle()
            guide = current
            Self.guideCache[cacheKey] = current
            OfflineTripStore.shared.saveCityGuide(current)
        }
    }

    public func deleteItem(itemId: String, appState: AppState) async {
        guard var current = guide, selectedDayIndex < current.days.count else { return }
        guard let idx = current.days[selectedDayIndex].items.firstIndex(where: { $0.itemId == itemId }) else { return }
        if current.days[selectedDayIndex].items[idx].locked {
            errorMessage = "已锁定行程项不可删除，请先解锁"
            return
        }
        errorMessage = nil

        if !appState.useOfflineDemoMode {
            do {
                try await appState.apiClient.deletePlanItem(tripId: trip.tripId, itemId: itemId)
            } catch {
                errorMessage = error.localizedDescription
                return
            }
        }

        current.days[selectedDayIndex].items.remove(at: idx)
        for i in current.days[selectedDayIndex].items.indices {
            current.days[selectedDayIndex].items[i].seq = i + 1
        }
        guide = current
        Self.guideCache[cacheKey] = current
        OfflineTripStore.shared.saveCityGuide(current)
    }

    public func moveItem(itemId: String, direction: Int, appState: AppState) async {
        guard var current = guide, selectedDayIndex < current.days.count else { return }
        var items = current.days[selectedDayIndex].items
        guard let idx = items.firstIndex(where: { $0.itemId == itemId }) else { return }
        let targetIdx = idx + direction
        guard targetIdx >= 0, targetIdx < items.count else { return }
        if items[idx].locked || items[targetIdx].locked {
            errorMessage = "已锁定行程项不可调整顺序，请先解锁"
            return
        }
        errorMessage = nil
        items.swapAt(idx, targetIdx)
        for i in items.indices {
            items[i].seq = i + 1
        }

        if !appState.useOfflineDemoMode {
            do {
                let updatedDay = try await appState.apiClient.reorderPlanItems(
                    tripId: trip.tripId,
                    dayPlanId: current.days[selectedDayIndex].dayPlanId,
                    itemIds: items.map(\.itemId)
                )
                current.days[selectedDayIndex] = updatedDay
                guide = current
                Self.guideCache[cacheKey] = current
                OfflineTripStore.shared.saveCityGuide(current)
                return
            } catch {
                errorMessage = error.localizedDescription
                return
            }
        }

        current.days[selectedDayIndex].items = items
        guide = current
        Self.guideCache[cacheKey] = current
        OfflineTripStore.shared.saveCityGuide(current)
    }

    public func updateItemTier(itemId: String, roleTier: String, appState: AppState) async {
        errorMessage = nil
        if !appState.useOfflineDemoMode {
            do {
                let updated = try await appState.apiClient.updatePlanItemTier(
                    tripId: trip.tripId,
                    itemId: itemId,
                    roleTier: roleTier
                )
                guide = updated
                Self.guideCache[cacheKey] = updated
                OfflineTripStore.shared.saveCityGuide(updated)
                return
            } catch {
                errorMessage = error.localizedDescription
                return
            }
        }
        guard var current = guide, selectedDayIndex < current.days.count,
              let idx = current.days[selectedDayIndex].items.firstIndex(where: { $0.itemId == itemId }) else { return }
        current.days[selectedDayIndex].items[idx].roleTier = roleTier
        guide = current
        Self.guideCache[cacheKey] = current
        OfflineTripStore.shared.saveCityGuide(current)
    }

    public func swapDays(dayA: Int, dayB: Int, appState: AppState) async {
        errorMessage = nil
        if !appState.useOfflineDemoMode {
            do {
                let updated = try await appState.apiClient.swapCityGuideDays(
                    tripId: trip.tripId,
                    nodeKey: stop.nodeKey,
                    dayA: dayA,
                    dayB: dayB
                )
                guide = updated
                Self.guideCache[cacheKey] = updated
                OfflineTripStore.shared.saveCityGuide(updated)
            } catch {
                errorMessage = error.localizedDescription
            }
        }
    }

    private func buildLocalGuide(pace: String) -> CityGuide {
        let dayCount = max(1, stop.stayNights)
        let spotsPerDay = pace == "RELAXED" ? 1 : (pace == "INTENSIVE" ? 3 : 2)
        let rawHighlights = (stop.highlights ?? []).filter { !$0.isEmpty }
        let spots = rawHighlights.isEmpty ? ["\(stop.displayName)城区漫步"] : rawHighlights
        let slots = ["09:30", "14:00", "16:30"]

        var days: [DayPlan] = []
        var cursor = 0
        for d in 0..<dayCount {
            let dayId = "local_day_\(stop.nodeKey)_\(d + 1)"
            var items: [PlanItem] = []
            var seq = 1
            for s in 0..<spotsPerDay {
                let name = spots[cursor % spots.count]
                cursor += 1
                let latOffset = Double(s) * 0.008 - 0.004
                let lonOffset = Double(d) * 0.006
                items.append(PlanItem(
                    itemId: "\(dayId)_it_\(seq)",
                    itemKey: "it_\(d)_\(seq)",
                    seq: seq,
                    type: "SPOT",
                    title: name,
                    placeRef: stop.displayName,
                    startsAt: slots[s],
                    endsAt: nil,
                    durationMin: 120,
                    ticketInfo: "票价待核实",
                    openHoursStatus: "开放时间待核实，出发前请查看官方渠道",
                    notes: nil,
                    latitude: stop.latitude + latOffset,
                    longitude: stop.longitude + lonOffset,
                    locked: false,
                    optionalItem: false
                ))
                seq += 1
            }

            days.append(DayPlan(
                dayPlanId: dayId,
                dayIndex: d + 1,
                localDate: nil,
                summary: "\(stop.displayName) 第\(d + 1)天",
                availableFrom: pace == "RELAXED" ? "10:00" : "09:00",
                availableTo: "21:00",
                items: items
            ))
        }

        let zones = [
            HotelZone(
                zoneId: "zone_hub_\(stop.nodeKey)",
                zoneName: "交通枢纽周边",
                reason: "到离站点方便，适合到达日与离开日",
                priceRange: "参考价待查询",
                transitConvenience: "地铁/公交便利",
                recommended: true
            ),
            HotelZone(
                zoneId: "zone_core_\(stop.nodeKey)",
                zoneName: "核心景区周边",
                reason: "步行或短途可达主要游玩点",
                priceRange: "参考价待查询",
                transitConvenience: "视景区位置而定",
                recommended: false
            )
        ]

        return CityGuide(
            tripId: trip.tripId,
            nodeKey: stop.nodeKey,
            cityName: stop.displayName,
            province: stop.province,
            stayNights: dayCount,
            generated: true,
            days: days,
            hotelZones: zones
        )
    }
}
