import CoreLocation
import MapKit
import SwiftUI

/// Navigation-first persistent Travel Execution Mode (V2.5 P0).
/// - Persists ACTIVE / PAUSED / COMPLETED & phase (`DEPARTING` / `ARRIVED_CITY` / `RETURNING`) to backend + AppState.
/// - Focuses strictly on navigation: exact departure hub -> city multi-hotel memory (defaulting to last used) -> city attractions.
/// - Removes manual check-in clutter.
public struct TravelModeView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var trip: TripDetail
    @State private var selectedStopKey: String
    @State private var hotels: [TripCityHotelItem] = []
    @State private var cityGuide: CityGuide?
    @State private var isLoadingAction = false
    @State private var statusBanner: String?

    // Conflict alert when starting while another trip is ACTIVE
    @State private var conflictMessage: String?
    @State private var showConflictAlert = false

    // Multi-hotel manager & search sheet
    @State private var showHotelSheet = false

    // Real ticket booking sheet
    @State private var bookingLeg: TransportLegItem?
    @State private var bookingCarrierNo: String = ""
    @State private var bookingDepartureTime: String = ""
    @State private var bookingActualPrice: String = ""

    // Recap sheet
    @State private var showRecapSheet = false

    private let brandDark = AppColor.secondary
    private let brandSoft = AppColor.secondaryContainer
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    public init(trip: TripDetail) {
        self._trip = State(initialValue: trip)
        let firstDest = trip.stops.first(where: { $0.role != "ORIGIN" && $0.role != "RETURN" })
        self._selectedStopKey = State(initialValue: firstDest?.nodeKey ?? "")
        self._hotels = State(initialValue: trip.hotels ?? [])
    }

    private var destinationStops: [CityStopItem] {
        trip.stops.filter { $0.role != "ORIGIN" && $0.role != "RETURN" }
    }

    private var currentStop: CityStopItem? {
        destinationStops.first(where: { $0.nodeKey == selectedStopKey }) ?? destinationStops.first
    }

    private var currentCityName: String {
        (currentStop?.displayName ?? "").replacingOccurrences(of: "市", with: "")
    }

    private var hotelsForCurrentCity: [TripCityHotelItem] {
        hotels.filter { $0.cityName.replacingOccurrences(of: "市", with: "") == currentCityName }
    }

    /// Defaults to the most recently added or used hotel (`hotels` is ordered by `lastUsedAt` desc).
    private var defaultHotelForCurrentCity: TripCityHotelItem? {
        hotelsForCurrentCity.first(where: { $0.isDefault }) ?? hotelsForCurrentCity.first
    }

    private var currentPhase: String {
        trip.activePhase ?? (trip.isOngoing ? "DEPARTING" : "NOT_STARTED")
    }

    private var activeDepartureLeg: TransportLegItem? {
        if let cur = currentStop, let leg = trip.legs.first(where: { $0.toNodeKey == cur.nodeKey }) {
            return leg
        }
        return trip.legs.first
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 16) {
                executionHeaderCard
                if let stop = currentStop {
                    Map {
                        Marker(stop.displayName, coordinate: CLLocationCoordinate2D(
                            latitude: stop.latitude, longitude: stop.longitude
                        )).tint(AppColor.primary)
                    }
                    .id(stop.nodeKey)
                    .frame(height: 184)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg))
                }

                if let banner = statusBanner {
                    HStack(spacing: 8) {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundStyle(brandDark)
                        Text(banner)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(brandDark)
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(brandSoft)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                // 1. Departure Hub Navigation Card (Always accessible, highlighted in DEPARTING phase)
                if let leg = activeDepartureLeg {
                    departureHubNavCard(leg: leg)
                }

                // 2. City Switcher (if multi-city trip)
                if destinationStops.count > 1 {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(destinationStops) { stop in
                                let active = stop.nodeKey == currentStop?.nodeKey
                                Button {
                                    selectedStopKey = stop.nodeKey
                                    Task { await loadCityGuide(for: stop) }
                                } label: {
                                    Text(stop.displayName)
                                        .font(.system(size: 14, weight: .semibold))
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                        .foregroundStyle(active ? .white : inkPrimary)
                                        .padding(.horizontal, 14)
                                        .frame(height: 36)
                                        .background(active ? brandDark : Color.white)
                                        .clipShape(Capsule())
                                        .overlay(
                                            Capsule().stroke(active ? Color.clear : AppColor.borderSubtle, lineWidth: 1)
                                        )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                // 3. City Spot Navigation
                if let stop = currentStop {
                    cityAttractionNavSection(for: stop)
                }
            }
            .padding(16)
            .padding(.bottom, 48)
        }
        .background(AppColor.bgPage.ignoresSafeArea())
        .navigationTitle("旅行导航")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar(.hidden, for: .tabBar)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    if trip.isOngoing {
                        Button {
                            Task { await pauseCurrentTrip() }
                        } label: {
                            Label("暂停行程", systemImage: "pause.circle")
                        }
                        Button {
                            Task { await finishCurrentTrip() }
                        } label: {
                            Label("结束本次旅行", systemImage: "flag.checkered")
                        }
                    }
                    Button {
                        showRecapSheet = true
                    } label: {
                        Label("旅程回顾", systemImage: "chart.bar.doc.horizontal")
                    }
                } label: {
                    Image(systemName: "ellipsis.circle")
                        .foregroundStyle(inkPrimary)
                }
            }
        }
        .task {
            await syncTripStateOnAppear()
        }
        .alert("切换进行中的行程", isPresented: $showConflictAlert) {
            Button("取消", role: .cancel) {}
            Button("切换并开启") {
                Task { await startCurrentTrip(replaceActive: true) }
            }
        } message: {
            Text(conflictMessage ?? "当前已有进行中的行程，开启新行程将自动暂停原行程。")
        }
        .sheet(isPresented: $showHotelSheet) {
            CityHotelManagerSheet(
                tripId: trip.tripId,
                cityName: currentCityName,
                hotels: hotelsForCurrentCity,
                onAdded: { newHotel in
                    hotels.removeAll { $0.hotelId == newHotel.hotelId }
                    hotels.insert(newHotel, at: 0)
                    showBanner("已保存酒店：\(newHotel.hotelName)")
                    Task { await refreshTripFromServer() }
                },
                onSelectedDefault: { usedHotel in
                    Task { await markHotelUsed(usedHotel) }
                },
                onDeleted: { deletedId in
                    hotels.removeAll { $0.hotelId == deletedId }
                    Task { await refreshTripFromServer() }
                }
            )
            .compactFormSheet(height: 520)
        }
        .sheet(item: $bookingLeg) { leg in
            NavigationStack {
                Form {
                    Section("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName)") {
                        TextField("车次或航班号", text: $bookingCarrierNo)
                        TextField("出发时间", text: $bookingDepartureTime)
                        TextField("实付票价（元）", text: $bookingActualPrice)
                            .keyboardType(.decimalPad)
                    }
                }
                .navigationTitle("录入实际票务")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") { bookingLeg = nil }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("保存") {
                            let targetKey = leg.legKey
                            let carrier = bookingCarrierNo
                            let depTime = bookingDepartureTime
                            let price = Double(bookingActualPrice)
                            bookingLeg = nil
                            Task {
                                if !appState.useOfflineDemoMode {
                                    _ = try? await appState.apiClient.updateLegBooking(
                                        tripId: trip.tripId,
                                        legKey: targetKey,
                                        carrierNo: carrier.isEmpty ? nil : carrier,
                                        actualPrice: price,
                                        departureTime: depTime.isEmpty ? nil : depTime
                                    )
                                    await refreshTripFromServer()
                                    showBanner("已保存票务信息")
                                }
                            }
                        }
                    }
                }
            }
            .compactFormSheet(height: 320)
        }
        .sheet(isPresented: $showRecapSheet) {
            TripRecapSheet(trip: trip)
        }
    }

    // MARK: - Header Status & Persisted Lifecycle Controls
    private var executionHeaderCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack(alignment: .center) {
                VStack(alignment: .leading, spacing: 4) {
                    Text(trip.themeName ?? trip.title)
                        .font(.system(size: 20, weight: .bold))
                        .foregroundStyle(inkPrimary)
                    Text(trip.routeSummary)
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)
                }
                Spacer()
                Text(stateBadgeText)
                    .font(.system(size: 12, weight: .semibold))
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 5)
                    .background(trip.isOngoing ? brandDark : AppColor.textSecondary)
                    .clipShape(Capsule())
            }

            if !trip.isOngoing {
                Button {
                    Task { await attemptStartTrip() }
                } label: {
                    HStack(spacing: 8) {
                        if isLoadingAction {
                            ProgressView().tint(.white).scaleEffect(0.85)
                        } else {
                            Image(systemName: "play.fill")
                                .font(.system(size: 14, weight: .semibold))
                        }
                        Text(trip.state == "PAUSED" ? "恢复本次旅行" : "开启旅行")
                            .font(.system(size: 15, weight: .semibold))
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(brandDark)
                    .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(isLoadingAction)
            } else {
                // Phase progress pills (`DEPARTING` / `ARRIVED_CITY` / `RETURNING`)
                HStack(spacing: 8) {
                    phasePill(code: "DEPARTING", title: "出发去站")
                    phasePill(code: "ARRIVED_CITY", title: "城市游玩")
                    phasePill(code: "RETURNING", title: "返程回家")
                }
            }
        }
        .padding(16)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }

    private func phasePill(code: String, title: String) -> some View {
        let active = currentPhase == code
        return Button {
            Task { await updatePhase(code) }
        } label: {
            Text(title)
                .font(.system(size: 12, weight: .semibold))
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(active ? .white : inkMuted)
                .frame(maxWidth: .infinity)
                .frame(height: 34)
                .background(active ? brandDark : AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    // MARK: - 1. Departure Hub Navigation Card
    private func departureHubNavCard(leg: TransportLegItem) -> some View {
        let stationName = leg.fromStation ?? leg.fromName

        return VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("出发导航", systemImage: TransportModeVisual.from(leg.mode).symbol)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(brandDark)
                Spacer()
                Button {
                    bookingCarrierNo = leg.actualCarrierNo ?? ""
                    bookingDepartureTime = leg.departureTime ?? ""
                    bookingActualPrice = leg.actualPrice != nil ? "\(Int(leg.actualPrice!))" : ""
                    bookingLeg = leg
                } label: {
                    Text(leg.actualCarrierNo?.isEmpty == false ? (leg.actualCarrierNo ?? "票务") : "录入车次/航班")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(brandDark)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(brandSoft)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }

            Text(stationName)
                .font(.system(size: 21, weight: .bold))
                .foregroundStyle(inkPrimary)

            let details: [String?] = [
                "前往 \(leg.toStation ?? leg.toName)",
                leg.durationMin.map { "约\($0)分钟" },
                leg.departureTime
            ]
            Text(details.compactMap { $0 }.joined(separator: " · "))
                .font(.system(size: 13))
                .foregroundStyle(inkMuted)

            if let lat = leg.fromHubLat, let lng = leg.fromHubLng {
                NavigationLink {
                    InAppNavigationView(
                        destinationName: stationName,
                        destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                        subtitle: "\(leg.fromName) → \(leg.toName)"
                    )
                } label: {
                    HStack(spacing: 6) {
                        Image(systemName: "location.north.line.fill")
                            .font(.system(size: 14, weight: .semibold))
                        Text("导航前往 \(stationName)")
                            .font(.system(size: 15, weight: .semibold))
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(brandDark)
                    .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                }
                .buttonStyle(.plain)
            } else {
                Text("位置待补充").font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
            }
        }
        .padding(16)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }

    // MARK: - 2. Multi-Hotel Memory & Default Navigation Card
    private func hotelNavigationCard(for stop: CityStopItem) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Label("\(stop.displayName) · 住宿导航", systemImage: "bed.double.fill")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(brandDark)
                Spacer()
                Button {
                    showHotelSheet = true
                } label: {
                    Text(hotelsForCurrentCity.isEmpty ? "添加酒店" : "切换 / 添加(\(hotelsForCurrentCity.count))")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(brandDark)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(brandSoft)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }

            if let hotel = defaultHotelForCurrentCity {
                VStack(alignment: .leading, spacing: 4) {
                    Text(hotel.hotelName)
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(inkPrimary)
                    if let addr = hotel.address, !addr.isEmpty {
                        Text(addr)
                            .font(.system(size: 13))
                            .foregroundStyle(inkMuted)
                            .lineLimit(2)
                    }
                }

                if let navLat = hotel.latitude, let navLng = hotel.longitude {
                    NavigationLink {
                        InAppNavigationView(
                            destinationName: hotel.hotelName,
                            destinationCoordinate: CLLocationCoordinate2D(latitude: navLat, longitude: navLng),
                            subtitle: hotel.address ?? stop.displayName
                        )
                        .onAppear {
                            Task { await markHotelUsed(hotel) }
                        }
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "location.fill")
                                .font(.system(size: 14, weight: .semibold))
                            Text("导航回酒店")
                                .font(.system(size: 15, weight: .semibold))
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 44)
                        .background(brandDark)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                } else {
                    Text("位置待补充").font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
                }
            } else {
                Button {
                    showHotelSheet = true
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "plus.circle.fill")
                            .font(.system(size: 16))
                            .foregroundStyle(brandDark)
                        Text("添加\(stop.displayName)住宿")
                            .font(.system(size: 14, weight: .medium))
                            .foregroundStyle(inkPrimary)
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(inkMuted)
                    }
                    .padding(14)
                    .background(AppColor.bgSoft)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(16)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }

    // MARK: - 3. City Route Attraction & Transit Navigation (Grouped)
    private func isTransitOrHotelItem(_ item: PlanItem) -> Bool {
        let upperType = item.type.uppercased()
        let upperPoi = (item.poiType ?? "").uppercased()
        if upperType == "HOTEL" || upperPoi == "ANCHOR" {
            return true
        }
        let prefixes = ["抵达 ", "前往 ", "入住 ", "退房出发", "出发 ·", "返回 "]
        return prefixes.contains { item.title.hasPrefix($0) }
    }

    private func deduplicatedNavItems(_ items: [PlanItem]) -> [PlanItem] {
        var seen = Set<String>()
        var result: [PlanItem] = []
        for item in items {
            let key = item.type.uppercased() == "HOTEL"
                ? (item.placeRef?.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty == false ? item.placeRef! : item.title)
                : item.title
            if seen.insert(key).inserted {
                result.append(item)
            }
        }
        return result
    }

    private func cityAttractionNavSection(for stop: CityStopItem) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("\(stop.displayName) · 行程导航")
                    .font(.system(size: 17, weight: .bold))
                    .foregroundStyle(inkPrimary)
                Spacer()
                NavigationLink {
                    CityGuideView(trip: trip, stop: stop)
                } label: {
                    Text("完整攻略")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(brandDark)
                }
                .buttonStyle(.plain)
            }

            if let guide = cityGuide, !guide.days.isEmpty {
                let allItems = guide.days.flatMap(\.items)
                let spotItems = deduplicatedNavItems(allItems.filter { !isTransitOrHotelItem($0) })

                if spotItems.isEmpty {
                    emptyAttractionRow(stop: stop)
                } else {
                    VStack(alignment: .leading, spacing: 10) {
                        Label("景点导航", systemImage: "mappin.and.ellipse")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(inkMuted)

                        ForEach(spotItems) { item in
                            navDestinationRow(item: item, stop: stop, displayTitle: item.title)
                        }
                    }
                }
            } else {
                emptyAttractionRow(stop: stop)
            }
        }
    }

    private func navDestinationRow(item: PlanItem, stop: CityStopItem, displayTitle: String) -> some View {
        HStack(spacing: 12) {
            VStack(alignment: .leading, spacing: 3) {
                Text(displayTitle)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(inkPrimary)
                    .lineLimit(1)
                if let notes = item.notes, !notes.isEmpty {
                    Text(notes)
                        .font(.system(size: 12))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)
                }
            }
            Spacer()
            if let latitude = item.latitude, let longitude = item.longitude {
                NavigationLink {
                    InAppNavigationView(
                        destinationName: displayTitle,
                        destinationCoordinate: CLLocationCoordinate2D(
                            latitude: latitude,
                            longitude: longitude
                        ),
                        subtitle: stop.displayName
                    )
                } label: {
                    Label("导航", systemImage: "location.north.line.fill")
                        .font(.system(size: 13, weight: .semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                        .foregroundStyle(brandDark)
                        .padding(.horizontal, 12)
                        .frame(height: 34)
                        .background(brandSoft)
                        .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            } else {
                Text("位置待补充").font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
            }
        }
        .padding(14)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 14, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }

    private func emptyAttractionRow(stop: CityStopItem) -> some View {
        NavigationLink {
            CityGuideView(trip: trip, stop: stop)
        } label: {
            HStack {
                Text("生成\(stop.displayName)顺路景点路线")
                    .font(.system(size: 14, weight: .medium))
                    .foregroundStyle(inkPrimary)
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(inkMuted)
            }
            .padding(14)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    private var stateBadgeText: String {
        switch trip.state.uppercased() {
        case "ACTIVE", "IN_PROGRESS": return "进行中"
        case "PAUSED": return "已暂停"
        case "COMPLETED": return "已完成"
        default: return "待出发"
        }
    }

    // MARK: - Actions (All Persisted to Backend + AppState)
    private func syncTripStateOnAppear() async {
        await refreshTripFromServer()
        if let stop = currentStop {
            await loadCityGuide(for: stop)
        }
    }

    private func refreshTripFromServer() async {
        guard !appState.useOfflineDemoMode else { return }
        if let fresh = try? await appState.apiClient.getTrip(tripId: trip.tripId) {
            trip = fresh
            hotels = fresh.hotels ?? []
            appState.upsertTripInMemory(fresh)
        } else if let cached = appState.trips.first(where: { $0.tripId == trip.tripId }) {
            trip = cached
            hotels = cached.hotels ?? []
        }
    }

    private func loadCityGuide(for stop: CityStopItem) async {
        guard !appState.useOfflineDemoMode else { return }
        cityGuide = try? await appState.apiClient.getCityGuide(tripId: trip.tripId, nodeKey: stop.nodeKey)
    }

    private func attemptStartTrip() async {
        isLoadingAction = true
        defer { isLoadingAction = false }
        if let conflict = await appState.checkTripConflict(startDate: trip.startDate, endDate: trip.endDate, excludeTripId: trip.tripId),
           conflict.hasConflict {
            conflictMessage = conflict.message
            showConflictAlert = true
            return
        }
        await startCurrentTrip(replaceActive: false)
    }

    private func startCurrentTrip(replaceActive: Bool) async {
        isLoadingAction = true
        defer { isLoadingAction = false }
        if let updated = try? await appState.startTrip(tripId: trip.tripId, replaceActive: replaceActive) {
            trip = updated
            hotels = updated.hotels ?? hotels
            showBanner("旅行已开启，状态已同步保存")
        }
    }

    private func pauseCurrentTrip() async {
        if let updated = try? await appState.pauseTrip(tripId: trip.tripId) {
            trip = updated
            showBanner("已暂停本次行程")
        }
    }

    private func finishCurrentTrip() async {
        if let updated = try? await appState.finishTrip(tripId: trip.tripId) {
            trip = updated
            showBanner("本次旅行已完成")
        }
    }

    private func updatePhase(_ phase: String) async {
        if let updated = try? await appState.updateTripExecution(tripId: trip.tripId, activePhase: phase, activeStopId: nil) {
            trip = updated
        }
    }

    private func markHotelUsed(_ hotel: TripCityHotelItem) async {
        guard !appState.useOfflineDemoMode else { return }
        if let updated = try? await appState.apiClient.markTripHotelUsed(tripId: trip.tripId, hotelId: hotel.hotelId) {
            hotels.removeAll { $0.hotelId == updated.hotelId }
            hotels.insert(updated, at: 0)
        }
    }

    private func showBanner(_ text: String) {
        withAnimation(.easeInOut(duration: 0.2)) {
            statusBanner = text
        }
    }
}

// MARK: - Multi-Hotel Memory & Real-Time Search Sheet
private struct CityHotelManagerSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let tripId: String
    let cityName: String
    let hotels: [TripCityHotelItem]
    let onAdded: (TripCityHotelItem) -> Void
    let onSelectedDefault: (TripCityHotelItem) -> Void
    let onDeleted: (String) -> Void

    @State private var searchQuery = ""
    @State private var searchResults: [MKMapItem] = []
    @State private var isSearching = false
    @State private var isSaving = false
    @State private var searchTask: Task<Void, Never>?

    private let brandDark = AppColor.secondary
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                // Live Hotel Search Box
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(inkMuted)
                    TextField("搜索\(cityName)酒店名称…", text: $searchQuery)
                        .font(.system(size: 15))
                        .submitLabel(.search)
                        .onChange(of: searchQuery) { _, newValue in
                            scheduleSearch(newValue)
                        }
                    if isSearching {
                        ProgressView().scaleEffect(0.75)
                    } else if !searchQuery.isEmpty {
                        Button {
                            searchQuery = ""
                            searchResults = []
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(inkMuted)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 12)
                .frame(height: 44)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.horizontal, 16)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 10) {
                        if !searchQuery.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Text("搜索结果")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(inkMuted)
                                .padding(.horizontal, 16)

                            ForEach(searchResults, id: \.self) { item in
                                Button {
                                    Task { await saveMapItem(item) }
                                } label: {
                                    HStack {
                                        VStack(alignment: .leading, spacing: 3) {
                                            Text(item.name ?? searchQuery)
                                                .font(.system(size: 15, weight: .semibold))
                                                .foregroundStyle(inkPrimary)
                                            if let addr = item.placemark.title {
                                                Text(addr)
                                                    .font(.system(size: 12))
                                                    .foregroundStyle(inkMuted)
                                                    .lineLimit(1)
                                            }
                                        }
                                        Spacer()
                                        Text("添加")
                                            .font(.system(size: 13, weight: .semibold))
                                            .foregroundStyle(brandDark)
                                    }
                                    .padding(12)
                                    .background(Color.white)
                                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                    .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(AppColor.borderSubtle, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                                .disabled(isSaving)
                                .padding(.horizontal, 16)
                            }

                            // Manual entry fallback
                            Button {
                                Task {
                                    await saveHotel(
                                        name: searchQuery.trimmingCharacters(in: .whitespacesAndNewlines),
                                        address: cityName,
                                        lat: nil,
                                        lng: nil
                                    )
                                }
                            } label: {
                                HStack {
                                    Image(systemName: "plus.circle.fill")
                                        .foregroundStyle(brandDark)
                                    Text("直接录入「\(searchQuery.trimmingCharacters(in: .whitespacesAndNewlines))」")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(brandDark)
                                    Spacer()
                                }
                                .padding(12)
                                .background(AppColor.secondaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                            }
                            .buttonStyle(.plain)
                            .disabled(isSaving)
                            .padding(.horizontal, 16)
                        }

                        if !hotels.isEmpty {
                            Text("我的酒店")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(inkMuted)
                                .padding(.horizontal, 16)
                                .padding(.top, 4)

                            ForEach(hotels) { h in
                                HStack(spacing: 10) {
                                    Button {
                                        onSelectedDefault(h)
                                        dismiss()
                                    } label: {
                                        HStack {
                                            VStack(alignment: .leading, spacing: 3) {
                                                HStack(spacing: 6) {
                                                    Text(h.hotelName)
                                                        .font(.system(size: 15, weight: .bold))
                                                        .foregroundStyle(inkPrimary)
                                                    if h.isDefault {
                                                        Text("默认")
                                                            .font(.system(size: 11, weight: .semibold))
                                                            .foregroundStyle(brandDark)
                                                            .padding(.horizontal, 6)
                                                            .padding(.vertical, 2)
                                                            .background(AppColor.secondaryContainer)
                                                            .clipShape(Capsule())
                                                    }
                                                }
                                                if let addr = h.address, !addr.isEmpty {
                                                    Text(addr)
                                                        .font(.system(size: 12))
                                                        .foregroundStyle(inkMuted)
                                                        .lineLimit(1)
                                                }
                                            }
                                            Spacer()
                                        }
                                        .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)

                                    Button(role: .destructive) {
                                        Task {
                                            try? await appState.apiClient.deleteTripHotel(tripId: tripId, hotelId: h.hotelId)
                                            onDeleted(h.hotelId)
                                        }
                                    } label: {
                                        Image(systemName: "trash")
                                            .font(.system(size: 14))
                                            .foregroundStyle(AppColor.error)
                                            .frame(width: 32, height: 32)
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(12)
                                .background(Color.white)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).stroke(AppColor.borderSubtle, lineWidth: 1))
                                .padding(.horizontal, 16)
                            }
                        }
                    }
                    .padding(.vertical, 4)
                }
            }
            .padding(.top, 8)
            .navigationTitle("\(cityName)酒店管理")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func scheduleSearch(_ query: String) {
        searchTask?.cancel()
        let trimmed = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else {
            searchResults = []
            isSearching = false
            return
        }
        searchTask = Task {
            try? await Task.sleep(nanoseconds: 250_000_000)
            guard !Task.isCancelled else { return }
            isSearching = true
            let req = MKLocalSearch.Request()
            req.naturalLanguageQuery = "\(cityName) \(trimmed)"
            if let resp = try? await MKLocalSearch(request: req).start() {
                if !Task.isCancelled {
                    searchResults = Array(resp.mapItems.prefix(6))
                }
            }
            isSearching = false
        }
    }

    private func saveMapItem(_ item: MKMapItem) async {
        let coord = item.placemark.coordinate
        await saveHotel(
            name: item.name ?? searchQuery,
            address: item.placemark.title,
            lat: coord.latitude,
            lng: coord.longitude
        )
    }

    private func saveHotel(name: String, address: String?, lat: Double?, lng: Double?) async {
        guard !name.isEmpty, !isSaving else { return }
        isSaving = true
        defer { isSaving = false }
        if !appState.useOfflineDemoMode {
            if let saved = try? await appState.apiClient.addTripHotel(
                tripId: tripId,
                cityName: cityName,
                hotelName: name,
                address: address,
                latitude: lat,
                longitude: lng,
                setDefault: true
            ) {
                onAdded(saved)
                dismiss()
                return
            }
        }
        let local = TripCityHotelItem(
            hotelId: "hotel_\(Int(Date().timeIntervalSince1970))",
            tripId: tripId,
            cityStopId: nil,
            cityName: cityName,
            hotelName: name,
            address: address,
            latitude: lat,
            longitude: lng,
            checkInDate: nil,
            checkOutDate: nil,
            isDefault: true,
            lastUsedAt: ISO8601DateFormatter().string(from: Date())
        )
        onAdded(local)
        dismiss()
    }
}
