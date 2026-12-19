import MapKit
import SwiftUI

public struct TripListView: View {
    @Environment(AppState.self) private var appState
    @State private var showHistorySheet = false
    let onOpenTrip: (TripDetail) -> Void
    let onStartNewAIPlan: () -> Void

    private var activeTrips: [TripDetail] {
        appState.trips.filter { $0.isOngoing || $0.state.uppercased() == "READY" }
    }

    private var historyTrips: [TripDetail] {
        appState.trips.filter { !($0.isOngoing || $0.state.uppercased() == "READY") }
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                HStack(alignment: .center, spacing: 10) {
                    Text("行程")
                        .font(.system(size: 25, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()

                    if !historyTrips.isEmpty || !appState.trips.isEmpty {
                        Button {
                            showHistorySheet = true
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "clock.arrow.circlepath")
                                    .font(.system(size: 12, weight: .semibold))
                                Text("历史行程(\(historyTrips.count))")
                                    .font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundStyle(AppColor.textSecondary)
                            .padding(.horizontal, 11)
                            .frame(height: 32)
                            .background(AppColor.surfaceCard)
                            .clipShape(Capsule())
                            .shadow(color: AppColor.shadowControl.opacity(0.3), radius: 4, x: 0, y: 2)
                        }
                        .buttonStyle(.plain)
                    }

                    Button(action: onStartNewAIPlan) {
                        HStack(spacing: 4) {
                            Image(systemName: "plus")
                                .font(.system(size: 12, weight: .bold))
                            Text("新建")
                                .font(.system(size: 13, weight: .semibold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .frame(height: 32)
                        .background(AppColor.primary)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 12)
                .padding(.bottom, 10)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 20) {
                        // Active / Upcoming Trips Section (typically 1-2)
                        VStack(alignment: .leading, spacing: 12) {
                            if activeTrips.isEmpty {
                                VStack(spacing: 12) {
                                    TravelIllustrationView(scene: .river)
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 112)
                                        .clipped()

                                    VStack(spacing: 10) {
                                        Text("暂无进行中的行程")
                                            .font(AppFont.titleLg)
                                            .foregroundStyle(AppColor.textPrimary)

                                        AppButton("开始规划", icon: "sparkles", variant: .aiGradient, fullWidth: false) {
                                            onStartNewAIPlan()
                                        }
                                    }
                                    .padding(.bottom, 14)
                                }
                                .frame(maxWidth: .infinity)
                                .background(AppColor.surfaceCard)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                                .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 3)
                            } else {
                                ForEach(activeTrips) { trip in
                                    illustratedTripCard(trip: trip)
                                }
                            }
                        }

                        // Merged Footprints Section right below active trips
                        FootprintsView(isEmbedded: true)
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, 8)
                    .padding(.bottom, 28)
                }
                .refreshable {
                    await appState.refreshTrips()
                    await appState.refreshFootprints()
                }
            }
        }
        .task {
            await appState.refreshTrips()
        }
        .sheet(isPresented: $showHistorySheet) {
            TripHistorySheet(
                trips: appState.trips,
                onSelect: { trip in
                    showHistorySheet = false
                    onOpenTrip(trip)
                }
            )
            .environment(appState)
        }
    }

    private func illustratedTripCard(trip: TripDetail) -> some View {
        let scene = TravelIllustrationScene.resolve(
            themeName: trip.themeName ?? trip.title,
            routeSummary: trip.routeSummary,
            primaryMode: trip.legs.first?.mode
        )
        let statusColor: Color = trip.isOngoing
            ? AppColor.orange
            : (trip.state == "COMPLETED" ? AppColor.secondary : AppColor.primary)
        let statusCue: String = trip.state == "PAUSED" ? "已暂停" : trip.isOngoing
            ? "进行中"
            : (trip.state == "COMPLETED" ? "已完成" : "待出发")

        // Edge-to-edge full-bleed left cover image (zero ugly white border around image)
        return Button {
            onOpenTrip(trip)
        } label: {
            HStack(alignment: .center, spacing: 12) {
                Color.clear
                    .frame(width: 108, height: 96)
                    .overlay {
                        TravelIllustrationView(
                            scene: scene,
                            remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
                        )
                    }
                    .clipped()

                VStack(alignment: .leading, spacing: 6) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(trip.themeName ?? trip.title)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        if let minB = trip.budgetMin {
                            Text("¥\(Int(minB))起")
                                .font(.system(size: 12, weight: .semibold))
                                .monospacedDigit()
                                .foregroundStyle(AppColor.orange)
                                .lineLimit(1)
                        }
                    }

                    Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)

                    HStack(spacing: 6) {
                        Text(statusCue)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(statusColor)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2.5)
                            .background(statusColor.opacity(0.12))
                            .clipShape(Capsule())
                        if let topo = trip.routeTopology, topo == "LOOP" {
                            RouteTopologyBadge(topology: topo)
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(AppColor.textTertiary)
                    }
                }
                .padding(.vertical, 10)
                .padding(.trailing, 12)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                    .stroke(AppColor.borderSubtle.opacity(0.7), lineWidth: 0.75)
            )
            .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 3)
        }
        .buttonStyle(.plain)
    }
}

private struct TripHistorySheet: View {
    @Environment(\.dismiss) private var dismiss
    let trips: [TripDetail]
    let onSelect: (TripDetail) -> Void

    @State private var searchText = ""
    @State private var selectedFilter = "ALL"

    private var filtered: [TripDetail] {
        trips.filter { trip in
            let matchesState = selectedFilter == "ALL" || trip.state.uppercased() == selectedFilter
                || (selectedFilter == "ACTIVE" && trip.isOngoing)
            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
            let matchesQ = q.isEmpty || trip.title.localizedCaseInsensitiveContains(q) || trip.routeSummary.localizedCaseInsensitiveContains(q)
            return matchesState && matchesQ
        }
    }

    var body: some View {
        ZStack {
            AppAmbientBackground()
            VStack(spacing: 0) {
                AppPageHeader(title: "历史与全部行程", onBack: { dismiss() })

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(spacing: 8) {
                            Image(systemName: "magnifyingglass")
                                .foregroundStyle(AppColor.textSecondary)
                            TextField("搜索行程或目的地", text: $searchText)
                                .font(AppFont.bodySm)
                        }
                        .padding(.horizontal, 12)
                        .frame(height: 40)
                        .background(AppColor.surfaceCard)
                        .clipShape(Capsule())

                        FlowLayout(spacing: 8) {
                            ForEach([("ALL", "全部"), ("ACTIVE", "进行中"), ("READY", "待出发"), ("PAUSED", "已暂停"), ("COMPLETED", "已完成")], id: \.0) { code, label in
                                let active = selectedFilter == code
                                Button {
                                    selectedFilter = code
                                } label: {
                                    Text(label)
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(active ? .white : AppColor.textSecondary)
                                        .padding(.horizontal, 12)
                                        .frame(height: 30)
                                        .background(active ? AppColor.primary : AppColor.surfaceCard)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if filtered.isEmpty {
                            AppCard(padding: 20) {
                                Text("暂无匹配行程")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textTertiary)
                                    .frame(maxWidth: .infinity)
                            }
                        } else {
                            ForEach(filtered) { trip in
                                Button { onSelect(trip) } label: {
                                    HStack(spacing: 12) {
                                        Color.clear
                                            .frame(width: 86, height: 76)
                                            .overlay {
                                                TravelIllustrationView(
                                                    scene: .resolve(themeName: trip.themeName ?? trip.title, routeSummary: trip.routeSummary),
                                                    remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
                                                )
                                            }
                                            .clipped()

                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(trip.themeName ?? trip.title)
                                                .font(AppFont.cardTitle)
                                                .foregroundStyle(AppColor.textPrimary)
                                                .lineLimit(1)
                                            Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.system(size: 12))
                                            .foregroundStyle(AppColor.textTertiary)
                                            .padding(.trailing, 12)
                                    }
                                    .background(AppColor.surfaceCard)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(AppSpacing.pageMargin)
                }
            }
        }
    }
}

public struct TripDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    @State private var trip: TripDetail
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var showRecapSheet = false
    @State private var showEditSheet = false
    @State private var showEditStopsSheet = false
    @State private var showBookingImportSheet = false
    @State private var showShareTripSheet = false
    @State private var showDeleteConfirm = false
    @State private var navigateToTravelMode = false
    @State private var isStartingTrip = false
    @State private var showStartConflictAlert = false
    @State private var startConflictMessage: String?

    public init(trip: TripDetail) {
        self._trip = State(initialValue: trip)
    }

    private var coords: [CLLocationCoordinate2D] {
        trip.stops.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "行程总览", onBack: { dismiss() }) {
                    Menu {
                        Button {
                            showShareTripSheet = true
                        } label: {
                            Label("分享行程", systemImage: "square.and.arrow.up")
                        }
                        Button {
                            showBookingImportSheet = true
                        } label: {
                            Label("导入车票/酒店", systemImage: "doc.viewfinder")
                        }
                        Button {
                            showEditSheet = true
                        } label: {
                            Label("编辑名称与日期", systemImage: "pencil")
                        }
                        Button {
                            showEditStopsSheet = true
                        } label: {
                            Label("调整城市与顺序", systemImage: "arrow.up.arrow.down")
                        }
                        if trip.state == "COMPLETED" {
                            Button {
                                Task { await handleStartTripTap() }
                            } label: {
                                Label("重新开启", systemImage: "arrow.clockwise")
                            }
                            .disabled(isStartingTrip)
                        }
                        if trip.isOngoing {
                            Button {
                                Task {
                                    if let updated = try? await appState.pauseTrip(tripId: trip.tripId) {
                                        trip = updated
                                    }
                                }
                            } label: {
                                Label("暂停行程", systemImage: "pause.circle")
                            }
                        }
                        Button(role: .destructive) {
                            showDeleteConfirm = true
                        } label: {
                            Label("删除行程", systemImage: "trash")
                        }
                    } label: {
                        Image(systemName: "ellipsis")
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textPrimary)
                            .frame(width: 40, height: 40)
                            .background(AppColor.surfaceCard)
                            .clipShape(Circle())
                            .shadow(color: AppColor.shadowControl, radius: 8, x: 0, y: 3)
                    }
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        tripHeroBanner
                        tripQuickActions
                        tripMapSlot

                        Text("旅程时间轴")
                            .font(AppFont.sectionTitle)
                            .foregroundStyle(AppColor.textPrimary)

                        tripTimelineSection
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.xs)
                    .padding(.bottom, 108)
                }
            }

            // Fixed BottomActionBar ("开启旅行" emerald CTA matching 08_行程总览.png)
            VStack(spacing: 0) {
                if trip.state == "COMPLETED" {
                    AppButton("旅程回顾", icon: "photo.on.rectangle", variant: .primary, fullWidth: true) {
                        showRecapSheet = true
                    }
                } else if trip.isOngoing {
                    NavigationLink {
                        TravelModeView(trip: trip)
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "location.north.line.fill")
                                .font(AppFont.labelLg)
                            Text("进入旅行导航")
                                .font(AppFont.labelLg)
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(AppColor.emeraldGradient)
                        .clipShape(Capsule())
                        .shadow(color: AppColor.shadowEmerald, radius: 12, x: 0, y: 5)
                    }
                    .buttonStyle(.plain)
                } else {
                    AppButton(
                        trip.state == "PAUSED" ? "恢复旅行" : "开启旅行",
                        variant: .emerald,
                        fullWidth: true,
                        isLoading: isStartingTrip
                    ) {
                        Task { await handleStartTripTap() }
                    }
                }
            }
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.top, 10)
            .padding(.bottom, 16)
            .background(
                LinearGradient(
                    colors: [AppColor.bgPage.opacity(0.0), AppColor.bgPage.opacity(0.95), AppColor.bgPage],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .ignoresSafeArea(edges: .bottom)
            )
        }
        .navigationDestination(isPresented: $navigateToTravelMode) {
            TravelModeView(trip: trip)
        }
        .onAppear {
            syncTripFromAppState()
        }
        .onChange(of: appState.trips) { _, _ in
            syncTripFromAppState()
        }
        .sheet(isPresented: $showRecapSheet) {
            TripRecapSheet(trip: trip)
        }
        .toolbar(.hidden, for: .navigationBar)
        .sheet(isPresented: $showShareTripSheet) {
            ShareComposerSheet(title: trip.title, tripId: trip.tripId)
                .environment(appState)
                .presentationDetents([.height(320)])
        }
        .sheet(isPresented: $showBookingImportSheet) {
            BookingImportView(trip: trip) {
                Task {
                    await appState.refreshTrips()
                    if let updated = appState.trips.first(where: { $0.tripId == trip.tripId }) {
                        trip = updated
                    }
                }
            }
        }
        .sheet(isPresented: $showEditSheet) {
            EditTripSheet(trip: trip) { updated in
                trip = updated
            }
            .compactFormSheet(height: 340, expandable: false)
        }
        .sheet(isPresented: $showEditStopsSheet) {
            EditTripStopsSheet(trip: trip) { updated in
                trip = updated
                appState.upsertTripInMemory(updated)
            }
            .compactFormSheet(height: 480)
        }
        .alert("切换进行中的行程", isPresented: $showStartConflictAlert) {
            Button("取消", role: .cancel) {}
            Button("切换并开启") {
                Task { await startAndEnterTravelMode(replaceActive: true) }
            }
        } message: {
            Text(startConflictMessage ?? "当前已有进行中的行程，开启新行程将自动暂停原行程。")
        }
        .alert("删除该行程？", isPresented: $showDeleteConfirm) {
            Button("取消", role: .cancel) {}
            Button("删除", role: .destructive) {
                Task {
                    try? await appState.deleteTrip(tripId: trip.tripId)
                    dismiss()
                }
            }
        }
    }

    @ViewBuilder
    private var tripHeroBanner: some View {
        let stateLabel = trip.isOngoing ? "进行中" : (trip.state == "COMPLETED" ? "已完成" : (trip.state == "PAUSED" ? "已暂停" : "待出发"))
        ZStack(alignment: .leading) {
            AppColor.surfaceCard

            TravelIllustrationView(
                scene: TravelIllustrationScene.resolve(
                    themeName: trip.themeName ?? trip.title,
                    routeSummary: trip.routeSummary,
                    primaryMode: trip.legs.first?.mode
                ),
                remoteURL: trip.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
            .frame(height: 154)
            .frame(maxWidth: .infinity)
            .mask(
                LinearGradient(
                    stops: [
                        .init(color: .clear, location: 0.0),
                        .init(color: .clear, location: 0.28),
                        .init(color: .black.opacity(0.75), location: 0.56),
                        .init(color: .black, location: 1.0)
                    ],
                    startPoint: .leading,
                    endPoint: .trailing
                )
            )

            VStack(alignment: .leading, spacing: 7) {
                AppTag(stateLabel, icon: "suitcase.fill", tone: .secondary)

                Text(trip.themeName ?? trip.title)
                    .font(AppFont.hero)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)

                Text(trip.routeSummary)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)

                HStack(spacing: 4) {
                    Text("\(trip.totalDays)天\(max(1, trip.totalDays - 1))晚")
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                    if let minB = trip.budgetMin {
                        Text("·")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textTertiary)
                        Text("¥\(Int(minB).formatted())起")
                            .font(AppFont.priceMd)
                            .foregroundStyle(AppColor.orange)
                    }
                }
            }
            .padding(AppSpacing.lg)
        }
        .frame(height: 154)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 5)
    }

    @ViewBuilder
    private var tripQuickActions: some View {
        AppCard(padding: 12, cornerRadius: AppRadius.xl, style: .standard) {
            HStack(spacing: 0) {
                ForEach(Array(TripPrepTab.allCases.enumerated()), id: \.element) { idx, tab in
                    if idx > 0 {
                        Rectangle()
                            .fill(AppColor.borderSubtle.opacity(0.6))
                            .frame(width: 1, height: 36)
                    }
                    NavigationLink {
                        TripPrepView(trip: trip, initialTab: tab)
                    } label: {
                        VStack(spacing: 7) {
                            AppIconTile(
                                systemName: tab == .checklist ? "checklist" : (tab == .expenses ? "wallet.pass" : "person.2"),
                                tint: AppColor.primary,
                                background: AppColor.primaryContainer,
                                size: 42,
                                cornerRadius: 13
                            )
                            Text(tab.title)
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    @ViewBuilder
    private var tripMapSlot: some View {
        AppCard(padding: 14, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 6) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    Text("旅程地图")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Image(systemName: "chevron.right")
                        .font(AppFont.captionBold)
                        .foregroundStyle(AppColor.textTertiary)
                }

                let unifiedStops = trip.stops.enumerated().map { idx, stop in
                    UnifiedMapStop(
                        id: stop.id,
                        index: idx + 1,
                        title: stop.primaryTitle,
                        subtitle: stop.anchorCityLabel,
                        latitude: stop.latitude,
                        longitude: stop.longitude,
                        isHighlighted: stop.role != "ORIGIN" && stop.role != "RETURN"
                    )
                }
                let stopByKey = Dictionary(trip.stops.map { ($0.nodeKey, $0) }, uniquingKeysWith: { a, _ in a })
                let unifiedSegments: [UnifiedMapSegment] = trip.legs.compactMap { leg in
                    guard let from = stopByKey[leg.fromNodeKey], let to = stopByKey[leg.toNodeKey] else { return nil }
                    return UnifiedMapSegment(
                        id: leg.id,
                        mode: leg.mode,
                        start: CLLocationCoordinate2D(latitude: from.latitude, longitude: from.longitude),
                        end: CLLocationCoordinate2D(latitude: to.latitude, longitude: to.longitude),
                        isReturnArc: false
                    )
                }
                UnifiedRouteMapView(
                    stops: unifiedStops,
                    segments: unifiedSegments,
                    height: 185,
                    interactive: true,
                    allowExpand: true,
                    fullScreenTitle: "\(trip.title) · 旅程地图"
                )
            }
        }
    }

    @ViewBuilder
    private var tripTimelineSection: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(trip.stops.enumerated()), id: \.element.id) { idx, stop in
                stopTimelineRow(idx: idx, stop: stop)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func stopTimelineRow(idx: Int, stop: CityStopItem) -> some View {
        let isFirst = idx == 0
        let isLast = idx == trip.stops.count - 1
        let nodeStyle: RouteNodeStyle = stop.role == "ORIGIN"
            ? .origin
            : (stop.source == "ai_recommended" ? .recommended : .destination)
        let nextLeg: TransportLegItem? = isLast ? nil : trip.legs.first {
            $0.fromNodeKey == stop.nodeKey && $0.toNodeKey == trip.stops[idx + 1].nodeKey
        }
        let navTarget = trip.navigationTarget(for: stop)

        RouteTimelineRow(style: nodeStyle, isFirst: isFirst, isLast: isLast, dashedBelow: nextLeg != nil) {
            VStack(alignment: .leading, spacing: 10) {
                if stop.role == "ORIGIN" || stop.role == "RETURN" {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(stop.displayName)
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text(stop.role == "ORIGIN" ? "· 出发地" : "· 返程")
                                .font(AppFont.bodyMd)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        Label(nextLeg?.fromStation ?? navTarget.name, systemImage: "tram.fill")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .padding(.vertical, 2)
                } else {
                    NavigationLink {
                        CityGuideView(trip: trip, stop: stop)
                    } label: {
                        AppCard(padding: 12, cornerRadius: AppRadius.xl, style: .standard) {
                            HStack(alignment: .center, spacing: 12) {
                                TravelIllustrationView(
                                    scene: TravelIllustrationScene.resolveForCity(stop.parentCityName ?? stop.primaryTitle),
                                    remoteURL: stop.coverImageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                                )
                                    .frame(width: 92, height: 74)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                                VStack(alignment: .leading, spacing: 6) {
                                    HStack(spacing: 6) {
                                        Text(stop.primaryTitle)
                                            .font(AppFont.titleLg)
                                            .foregroundStyle(AppColor.textPrimary)
                                            .lineLimit(1)
                                        if stop.stayNights > 0 {
                                            AppTag("住\(stop.stayNights)晚", tone: .secondary)
                                        }
                                    }

                                    if let cityLabel = stop.anchorCityLabel {
                                        Text(cityLabel)
                                            .font(AppFont.caption)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .lineLimit(1)
                                    }

                                    if let highlights = stop.highlights, !highlights.isEmpty {
                                        Text(highlights.prefix(3).joined(separator: " · "))
                                            .font(AppFont.caption)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .lineLimit(2)
                                    }
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)

                                Image(systemName: "chevron.right")
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                        }
                    }
                    .buttonStyle(.plain)
                }

                if let leg = nextLeg, !isLast {
                    let visual = TransportModeVisual.from(leg.mode)
                    AppCard(padding: 12, cornerRadius: AppRadius.lg, style: .standard) {
                        HStack(spacing: 12) {
                            TransportArtworkView(mode: leg.mode, width: 52, height: 28)
                                .frame(width: 58, height: 42)
                                .background(AppColor.primaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))

                            VStack(alignment: .leading, spacing: 4) {
                                HStack(spacing: 8) {
                                    Text(visual.label)
                                        .font(AppFont.cardTitle)
                                        .foregroundStyle(AppColor.textPrimary)
                                    if let time = RouteDuration.label(leg.durationMin) {
                                        Text(time)
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                }
                                Text("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName)")
                                    .font(AppFont.caption)
                                    .foregroundStyle(AppColor.textSecondary)
                                    .lineLimit(1)
                            }

                            Spacer(minLength: 4)

                            if let minP = leg.priceMin {
                                Text("¥\(Int(minP)) 起")
                                    .font(AppFont.priceMd)
                                    .foregroundStyle(AppColor.orange)
                                    .lineLimit(1)
                            }
                        }
                    }
                }
            }
        }
    }

    private func syncTripFromAppState() {
        if let latest = appState.trips.first(where: { $0.tripId == trip.tripId }) {
            trip = latest
        }
    }

    private func handleStartTripTap() async {
        isStartingTrip = true
        defer { isStartingTrip = false }
        if let conflict = await appState.checkTripConflict(startDate: trip.startDate, endDate: trip.endDate, excludeTripId: trip.tripId),
           conflict.hasConflict {
            startConflictMessage = conflict.message
            showStartConflictAlert = true
            return
        }
        await startAndEnterTravelMode(replaceActive: false)
    }

    private func startAndEnterTravelMode(replaceActive: Bool) async {
        isStartingTrip = true
        defer { isStartingTrip = false }
        if let updated = try? await appState.startTrip(tripId: trip.tripId, replaceActive: replaceActive) {
            trip = updated
            navigateToTravelMode = true
        }
    }

    private func overviewMetric(value: String, label: String, highlight: Bool = false) -> some View {
        VStack(spacing: 3) {
            Text(value)
                .font(.system(size: 16, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(highlight ? AppColor.orange : AppColor.textPrimary)
                .lineLimit(1)
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(AppColor.textSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
    }

    private func quickIcon(for tab: TripPrepTab) -> AppIconName {
        switch tab {
        case .checklist: return .list
        case .expenses: return .wallet
        case .sharing: return .share
        }
    }
}

private struct EditTripSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    let trip: TripDetail
    let onSaved: (TripDetail) -> Void

    @State private var title: String = ""
    @State private var startDate: Date = Date()
    @State private var endDate: Date = Calendar.current.date(byAdding: .day, value: 4, to: Date()) ?? Date()
    @State private var isSaving = false
    @State private var errorMsg: String?

    private static let df: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    var body: some View {
        NavigationStack {
            Form {
                Section("基本信息") {
                    TextField("行程名称", text: $title)
                    DatePicker("出发日期", selection: $startDate, displayedComponents: .date)
                    DatePicker("结束日期", selection: $endDate, in: startDate..., displayedComponents: .date)
                }
                if let errorMsg {
                    Text(errorMsg)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.error)
                }
            }
            .navigationTitle("编辑行程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isSaving ? "保存中…" : "保存") {
                        Task { await save() }
                    }
                    .disabled(isSaving || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                title = trip.title
                if let s = trip.startDate, let parsed = Self.df.date(from: s) {
                    startDate = parsed
                }
                if let e = trip.endDate, let parsed = Self.df.date(from: e) {
                    endDate = max(startDate, parsed)
                }
            }
        }
    }

    private func save() async {
        isSaving = true
        errorMsg = nil
        defer { isSaving = false }
        do {
            let updated = try await appState.updateTripDetails(
                tripId: trip.tripId,
                title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                startDate: Self.df.string(from: startDate),
                endDate: Self.df.string(from: endDate)
            )
            onSaved(updated)
            dismiss()
        } catch {
            errorMsg = error.localizedDescription
        }
    }
}

private struct EditTripStopsSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let trip: TripDetail
    let onUpdated: (TripDetail) -> Void

    @State private var stops: [CityStopItem]
    @State private var newCityName = ""
    @State private var newCityNights = 2
    @State private var isBusy = false
    @State private var errorMsg: String?

    init(trip: TripDetail, onUpdated: @escaping (TripDetail) -> Void) {
        self.trip = trip
        self.onUpdated = onUpdated
        self._stops = State(initialValue: trip.stops.sorted(by: { $0.seq < $1.seq }))
    }

    var body: some View {
        NavigationStack {
            List {
                Section("添加途经城市") {
                    HStack(spacing: 8) {
                        TextField("输入城市名（如 苏州 / 大理）", text: $newCityName)
                        Stepper("\(newCityNights)晚", value: $newCityNights, in: 1...10)
                            .fixedSize()
                    }
                    Button {
                        Task { await addCity() }
                    } label: {
                        HStack {
                            Spacer()
                            if isBusy {
                                ProgressView().scaleEffect(0.8)
                            } else {
                                Text("添加到行程")
                                    .font(.system(size: 15, weight: .semibold))
                            }
                            Spacer()
                        }
                        .foregroundStyle(AppColor.secondary)
                    }
                    .disabled(isBusy || newCityName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                Section("当前路线顺序（拖拽调整 / 左滑删除）") {
                    ForEach(stops) { stop in
                        HStack {
                            Text(stop.displayName)
                                .font(.system(size: 15, weight: .semibold))
                            Spacer()
                            Text(stop.role == "ORIGIN" ? "出发地" : (stop.role == "RETURN" ? "返程" : "住\(stop.stayNights)晚"))
                                .font(.system(size: 13))
                                .foregroundStyle(.secondary)
                        }
                    }
                    .onMove { from, to in
                        stops.move(fromOffsets: from, toOffset: to)
                        Task { await persistOrder() }
                    }
                    .onDelete { offsets in
                        let targets = offsets.map { stops[$0] }
                        for t in targets where t.role != "ORIGIN" {
                            Task { await deleteCity(t.nodeKey) }
                        }
                    }
                }

                if let errorMsg {
                    Text(errorMsg)
                        .font(.system(size: 13))
                        .foregroundStyle(.red)
                }
            }
            .environment(\.editMode, .constant(.active))
            .navigationTitle("调整城市与顺序")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
    }

    private func addCity() async {
        let city = newCityName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !city.isEmpty, !isBusy else { return }
        isBusy = true
        errorMsg = nil
        defer { isBusy = false }
        do {
            let updated = try await appState.apiClient.addTripStop(tripId: trip.tripId, cityName: city, stayNights: newCityNights)
            stops = updated.stops.sorted(by: { $0.seq < $1.seq })
            newCityName = ""
            onUpdated(updated)
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func deleteCity(_ nodeKey: String) async {
        guard !isBusy else { return }
        isBusy = true
        errorMsg = nil
        defer { isBusy = false }
        do {
            let updated = try await appState.apiClient.removeTripStop(tripId: trip.tripId, nodeKey: nodeKey)
            stops = updated.stops.sorted(by: { $0.seq < $1.seq })
            onUpdated(updated)
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func persistOrder() async {
        let keys = stops.map(\.nodeKey)
        if let updated = try? await appState.apiClient.reorderTripStops(tripId: trip.tripId, nodeKeys: keys) {
            stops = updated.stops.sorted(by: { $0.seq < $1.seq })
            onUpdated(updated)
        }
    }
}
