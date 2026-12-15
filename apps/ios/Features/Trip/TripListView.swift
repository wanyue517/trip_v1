import MapKit
import SwiftUI

public struct TripListView: View {
    @Environment(AppState.self) private var appState
    @State private var selectedFilter: String = "ALL"
    @State private var searchText: String = ""
    let onOpenTrip: (TripDetail) -> Void
    let onStartNewAIPlan: () -> Void

    private var filteredTrips: [TripDetail] {
        appState.trips.filter { trip in
            let matchesState = selectedFilter == "ALL" || trip.state.uppercased() == selectedFilter
                || (selectedFilter == "ACTIVE" && trip.isOngoing)
            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
            let matchesQuery = q.isEmpty
                || trip.title.localizedCaseInsensitiveContains(q)
                || trip.routeSummary.localizedCaseInsensitiveContains(q)
                || (trip.themeName?.localizedCaseInsensitiveContains(q) ?? false)
            return matchesState && matchesQuery
        }
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                // V2.1 Header
                HStack(alignment: .firstTextBaseline) {
                    Text("我的行程")
                        .font(.system(size: 25, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button(action: onStartNewAIPlan) {
                        Label("新建", systemImage: "plus")
                            .frame(minHeight: 44)
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(AppColor.primary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 12)
                .padding(.bottom, 10)

                ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 14) {
                    // Search field (07_trips.svg)
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(AppColor.textSecondary)
                        TextField("搜索旅行名称或目的地", text: $searchText)
                            .font(.system(size: 15, weight: .medium))
                            .foregroundStyle(AppColor.textPrimary)
                        if !searchText.isEmpty {
                            Button { searchText = "" } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 46)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(AppColor.borderSubtle, lineWidth: 1)
                    )

                    // V2.0 Macaron Multi-Color Filter Chips (07_trips.svg)
                    FlowLayout(spacing: 8) {
                        filterChip(code: "ALL", label: "全部", fg: AppColor.primary, bg: AppColor.primaryContainer)
                        filterChip(code: "READY", label: "待出发", fg: AppColor.secondary, bg: AppColor.secondaryContainer)
                        filterChip(code: "ACTIVE", label: "进行中", fg: AppColor.orange, bg: AppColor.warningContainer)
                        if appState.trips.contains(where: { $0.state.uppercased() == "PAUSED" }) {
                            filterChip(code: "PAUSED", label: "已暂停", fg: AppColor.warning, bg: AppColor.warningContainer)
                        }
                        filterChip(code: "COMPLETED", label: "已完成", fg: AppColor.onLavenderContainer, bg: AppColor.lavenderContainer)
                    }

                    if filteredTrips.isEmpty {
                        VStack(spacing: 14) {
                            TravelIllustrationView(scene: .river)
                                .frame(height: 112)
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                            Text(selectedFilter == "ALL" && searchText.isEmpty ? "还没有旅行计划" : "没有找到匹配的行程")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)

                            AppButton("开始规划", icon: "sparkles", variant: .aiGradient, fullWidth: false) {
                                onStartNewAIPlan()
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(16)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .stroke(AppColor.borderSubtle, lineWidth: 1)
                        )
                    } else {
                        ForEach(filteredTrips) { trip in
                            illustratedTripCard(trip: trip)
                        }
                    }
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 12)
                .padding(.bottom, 24)
            }
            .refreshable {
                await appState.refreshTrips()
            }
            }
        }
        .task {
            await appState.refreshTrips()
        }
    }

    private func filterChip(code: String, label: String, fg: Color, bg: Color) -> some View {
        let active = selectedFilter == code
        return Button {
            selectedFilter = code
        } label: {
            Text(label)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(active ? .white : fg)
                .padding(.horizontal, AppSpacing.md)
                .frame(minHeight: 44)
                .background(active ? AppColor.primary : bg)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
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
        let statusCue: String = trip.state == "PAUSED" ? "已暂停 · 查看行程" : trip.isOngoing
            ? "进行中 · 继续今日行程 ›"
            : (trip.state == "COMPLETED" ? "已完成 · 查看回顾 ›" : "待出发 · 继续准备 ›")

        return Button {
            onOpenTrip(trip)
        } label: {
            HStack(alignment: .center, spacing: 12) {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
                )
                .frame(width: 96, height: 80)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                VStack(alignment: .leading, spacing: 5) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(trip.themeName ?? trip.title)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        if let minB = trip.budgetMin {
                            Text("¥\(Int(minB))起")
                                .font(.system(size: 13, weight: .semibold))
                                .monospacedDigit()
                                .foregroundStyle(AppColor.orange)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                    }

                    Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)

                    HStack(spacing: 6) {
                        Text(statusCue)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(statusColor)
                            .lineLimit(1)
                        if let topo = trip.routeTopology, topo == "LOOP" {
                            RouteTopologyBadge(topology: topo)
                        }
                    }
                }
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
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

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 16) {
                    // 1. S08 Full-Bleed Real Photo TripHero Banner (172pt)
                    ZStack(alignment: .bottomLeading) {
                        TravelIllustrationView(
                            scene: TravelIllustrationScene.resolve(
                                themeName: trip.themeName ?? trip.title,
                                routeSummary: trip.routeSummary,
                                primaryMode: trip.legs.first?.mode
                            ),
                            remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
                        )
                        .frame(height: 172)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                        LinearGradient(
                            colors: [.clear, AppColor.textPrimary.opacity(0.68)],
                            startPoint: .top,
                            endPoint: .bottom
                        )
                        .frame(height: 112)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                        VStack(alignment: .leading, spacing: 6) {
                            FlowLayout(spacing: 6) {
                                Text(trip.isOngoing ? "进行中" : (trip.state == "COMPLETED" ? "已完成" : (trip.state == "PAUSED" ? "已暂停" : "待出发")))
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 4)
                                    .background(trip.isOngoing ? AppColor.secondary : AppColor.primary)
                                    .clipShape(Capsule())

                                if let topo = trip.routeTopology, !topo.isEmpty {
                                    RouteTopologyBadge(topology: topo)
                                }
                            }

                            Text(trip.themeName ?? trip.title)
                                .font(.system(size: 22, weight: .bold))
                                .foregroundStyle(.white)

                            Text("\(trip.startDate ?? "灵活日期") · \(trip.routeSummary)")
                                .font(.system(size: 13, weight: .medium))
                                .foregroundStyle(.white.opacity(0.92))
                                .lineLimit(1)
                        }
                        .padding(16)
                    }

                    // 2. S08 3-Metric Strip
                    HStack(spacing: 0) {
                        overviewMetric(value: "\(trip.totalDays) 天", label: "总天数")
                        Divider().frame(height: 30)
                        overviewMetric(value: "\(trip.stops.filter { $0.role != "ORIGIN" && $0.role != "RETURN" }.count) 城", label: "目的地")
                        Divider().frame(height: 30)
                        overviewMetric(value: trip.budgetMin != nil ? "¥\(Int(trip.budgetMin!))起" : "待估算", label: "参考预算", highlight: true)
                    }
                    .frame(height: 62)
                    .background(Color.white.opacity(0.94))
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(AppColor.borderSubtle, lineWidth: 1)
                    )

                    // 3. S08 4 Quick Action Cards (清单 / 账本 / 共享 / 交通住宿)
                    HStack(spacing: 8) {
                        ForEach(TripPrepTab.allCases, id: \.self) { tab in
                            NavigationLink {
                                TripPrepView(trip: trip, initialTab: tab)
                            } label: {
                                VStack(spacing: 6) {
                                    AppVectorIcon(quickIcon(for: tab), size: 20)
                                        .foregroundStyle(AppColor.primary)
                                    Text(tab.title)
                                        .font(.system(size: 13, weight: .semibold))
                                        .foregroundStyle(AppColor.textPrimary)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.85)
                                }
                                .frame(maxWidth: .infinity)
                                .frame(height: 62)
                                .background(Color.white.opacity(0.94))
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .stroke(AppColor.borderSubtle, lineWidth: 1)
                                )
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    // 4. S08 Independent Map Slot
                    Map(position: $cameraPosition) {
                        if coords.count >= 2 {
                            MapPolyline(coordinates: coords)
                                .stroke(AppColor.primary, lineWidth: 3.5)
                        }
                        ForEach(trip.stops) { stop in
                            Annotation(stop.displayName, coordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude)) {
                                Text("\(stop.seq). \(stop.displayName)")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 8)
                                    .padding(.vertical, 4)
                                    .background(stop.source == "ai_recommended" ? AppColor.secondary : AppColor.primary)
                                    .clipShape(Capsule())
                            }
                        }
                    }
                    .frame(height: 185)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                    Text("旅程时间轴")
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.textPrimary)

                    // 5. S08 Vertical City Timeline with Right 88×65 Real Photo Thumbnails (ORIGIN has no photo)
                    VStack(spacing: 0) {
                        ForEach(Array(trip.stops.enumerated()), id: \.element.id) { idx, stop in
                            let isFirst = idx == 0
                            let isLast = idx == trip.stops.count - 1
                            let nodeStyle: RouteNodeStyle = stop.role == "ORIGIN"
                                ? .origin
                                : (stop.source == "ai_recommended" ? .recommended : .destination)
                            let nextLeg = trip.legs.first(where: { $0.fromNodeKey == stop.nodeKey })

                            RouteTimelineRow(style: nodeStyle, isFirst: isFirst, isLast: isLast, dashedBelow: nextLeg != nil) {
                                VStack(alignment: .leading, spacing: 8) {
                                    AppCard(padding: 12) {
                                        VStack(alignment: .leading, spacing: 8) {
                                            HStack(alignment: .top, spacing: 10) {
                                                VStack(alignment: .leading, spacing: 5) {
                                                    HStack(spacing: 6) {
                                                        Text(stop.displayName)
                                                            .font(.system(size: 16, weight: .bold))
                                                            .foregroundStyle(AppColor.textPrimary)
                                                        if stop.role == "ORIGIN" {
                                                            AppTag("出发地", tone: .neutral)
                                                        } else if stop.role == "RETURN" {
                                                            AppTag("返程", tone: .lavender)
                                                        } else if stop.source == "ai_recommended" {
                                                            AppTag("顺路推荐", tone: .secondary)
                                                        }
                                                        if stop.role != "ORIGIN", stop.role != "RETURN", stop.stayNights > 0 {
                                                            Text("住\(stop.stayNights)晚")
                                                                .font(AppFont.labelSm)
                                                                .foregroundStyle(AppColor.primary)
                                                                .lineLimit(1)
                                                                .fixedSize(horizontal: true, vertical: false)
                                                        }
                                                    }
                                                    if stop.role != "ORIGIN" && stop.role != "RETURN", let highlights = stop.highlights, !highlights.isEmpty {
                                                        Text(highlights.joined(separator: " · "))
                                                            .font(AppFont.bodySm)
                                                            .foregroundStyle(AppColor.textSecondary)
                                                            .lineLimit(2)
                                                    }
                                                }
                                                .frame(maxWidth: .infinity, alignment: .leading)

                                                // S08 Rule: destination stops show 88×65 right photo; ORIGIN never shows attraction photo
                                                if stop.role != "ORIGIN" && stop.role != "RETURN" {
                                                    TravelIllustrationView(scene: TravelIllustrationScene.resolveForCity(stop.displayName))
                                                        .frame(width: 88, height: 65)
                                                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                                                }
                                            }

                                            HStack(spacing: 8) {
                                                Spacer()
                                                if stop.role != "ORIGIN" && stop.role != "RETURN" {
                                                    NavigationLink {
                                                        CityGuideView(trip: trip, stop: stop)
                                                    } label: {
                                                        Label("每日攻略", systemImage: "list.bullet.rectangle.portrait")
                                                            .font(AppFont.labelSm)
                                                            .lineLimit(1)
                                                            .fixedSize(horizontal: true, vertical: false)
                                                            .foregroundStyle(AppColor.secondary)
                                                            .padding(.horizontal, 12)
                                                            .frame(height: 32)
                                                            .background(AppColor.secondaryContainer)
                                                            .clipShape(Capsule())
                                                    }
                                                    .buttonStyle(.plain)
                                                }
                                                let navTarget = trip.navigationTarget(for: stop)
                                                NavigationLink {
                                                    InAppNavigationView(
                                                        destinationName: navTarget.name,
                                                        destinationCoordinate: CLLocationCoordinate2D(latitude: navTarget.latitude, longitude: navTarget.longitude),
                                                        subtitle: navTarget.subtitle
                                                    )
                                                } label: {
                                                    Label(stop.role == "ORIGIN" ? navTarget.name : "导航", systemImage: "location.north.line.fill")
                                                        .font(AppFont.labelSm)
                                                        .lineLimit(1)
                                                        .fixedSize(horizontal: true, vertical: false)
                                                        .foregroundStyle(AppColor.primary)
                                                        .padding(.horizontal, 12)
                                                        .frame(height: 32)
                                                        .background(AppColor.primaryContainer)
                                                        .clipShape(Capsule())
                                                }
                                                .buttonStyle(.plain)
                                            }
                                        }
                                    }

                                if let leg = nextLeg, !isLast {
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 6) {
                                            Image(systemName: leg.mode == "FLIGHT" ? "airplane" : "tram.fill")
                                                .font(.system(size: 11, weight: .semibold))
                                                .foregroundStyle(AppColor.primary)
                                            Text("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName)")
                                                .font(AppFont.labelSm)
                                                .foregroundStyle(AppColor.textSecondary)
                                                .lineLimit(1)
                                            Spacer()
                                            Text(leg.durationMin.map { "约\($0)分" } ?? "时间待定")
                                                .font(AppFont.labelSm)
                                                .foregroundStyle(AppColor.textTertiary)
                                            if let minP = leg.priceMin {
                                                Text("¥\(Int(minP))起")
                                                    .font(AppFont.labelSm)
                                                    .foregroundStyle(AppColor.primary)
                                            }
                                        }
                                        if let note = leg.hubNote, !note.isEmpty {
                                            Text(note)
                                                .font(.system(size: 11))
                                                .foregroundStyle(AppColor.textTertiary)
                                                .lineLimit(1)
                                        }
                                    }
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                                }
                            }
                        }
                    }
                }
            }
                .padding(AppSpacing.pageMargin)
                .padding(.bottom, 104)
            }

            // S08 Mandatory Fixed BottomActionBar ("开启旅行" / "进入旅行导航")
            VStack(spacing: 0) {
                Rectangle()
                    .fill(AppColor.borderSubtle)
                    .frame(height: 0.75)

                if trip.state == "COMPLETED" {
                    AppButton("旅程回顾", icon: "photo.on.rectangle", fullWidth: true) {
                        showRecapSheet = true
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.md)
                } else if trip.isOngoing {
                    NavigationLink {
                        TravelModeView(trip: trip)
                    } label: {
                        HStack(spacing: 8) {
                            Image(systemName: "location.north.line.fill")
                                .font(.system(size: 16, weight: .semibold))
                            Text("进入旅行导航")
                                .font(.system(size: 16, weight: .semibold))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(AppColor.secondary)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, 10)
                    .padding(.bottom, 12)
                    .background(.ultraThinMaterial)
                } else {
                    Button {
                        Task { await handleStartTripTap() }
                    } label: {
                        HStack(spacing: 8) {
                            if isStartingTrip {
                                ProgressView().tint(.white).scaleEffect(0.85)
                            } else {
                                Image(systemName: "figure.walk.motion")
                                    .font(.system(size: 16, weight: .semibold))
                            }
                            Text(trip.state == "PAUSED" ? "恢复旅行" : "开启旅行")
                                .font(.system(size: 16, weight: .semibold))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 50)
                        .background(AppColor.aiGradient01)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                    }
                    .buttonStyle(.plain)
                    .disabled(isStartingTrip)
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, 10)
                    .padding(.bottom, 12)
                    .background(.ultraThinMaterial)
                }
            }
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
        .navigationTitle("行程总览")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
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
                    Image(systemName: "ellipsis.circle")
                        .foregroundStyle(AppColor.textPrimary)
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
