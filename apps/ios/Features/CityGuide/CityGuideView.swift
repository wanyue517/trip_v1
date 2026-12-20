import CoreLocation
import MapKit
import SwiftUI

/// Map-First City Guide V3:
/// - Full-screen Apple MapKit canvas with real road-snapped MKDirections polylines,
///   numbered day route pins, optional startPoint home pin, and Top-25 unselected catalog dots.
/// - 3-detent draggable bottom drawer (collapsed ~96pt / half ~47% / expanded ~86%)
///   seamlessly switching between 3 in-sheet modes with zero page jumps:
///     1. `.route`: pure spot timeline (上午/下午/晚间, real inter-stop travel time, in-place traces)
///     2. `.spotDetail`: tapped map pin info + 1-tap add/remove (with cross-day conflict prompt) + spot-specific moments
///     3. `.picker`: Gooh-style 1-tap popular catalog picker + bottom "生成顺路路线" optimizer with future-day replanning
public struct CityGuideView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    @State private var viewModel: CityGuideViewModel

    private enum SheetDetent {
        case collapsed
        case half
        case expanded
    }

    private enum DrawerMode: Equatable {
        case route
        case spotDetail(SpotDetailPayload)
        case picker
    }

    private struct SpotDetailPayload: Equatable {
        let title: String
        let category: String
        let poiType: String
        let durationMin: Int
        let summary: String
        let ticketInfo: String?
        let openHoursStatus: String?
        let bestTimeSlot: String?
        let imageUrl: String?
        let latitude: Double?
        let longitude: Double?
        let existingPlanItemId: String?
    }

    private struct ConflictPrompt: Identifiable {
        let id = UUID()
        let spot: CityCatalogSpot
        let otherDayIndex: Int
        let otherStatus: String
        let forPickerMode: Bool
    }

    @State private var sheetDetent: SheetDetent = .half
    @State private var dragTranslation: CGFloat = 0
    @State private var drawerMode: DrawerMode = .route

    @State private var pickerDraftSpots: [CityCatalogSpot] = []
    @State private var pickerSearchQuery: String = ""
    @State private var pickerSearchTask: Task<Void, Never>?
    @State private var conflictPrompt: ConflictPrompt?

    @State private var showStartPointSheet = false
    @State private var showWishlistImport = false
    @State private var showNearbyRescue = false
    @State private var showCompanionVote = false
    @State private var showZonePoster = false
    @State private var showShareGuideSheet = false
    @State private var showMomentComposer = false
    @State private var momentsRefreshToken = 0
    @State private var actionSheetItem: (item: PlanItem, isFirst: Bool, isLast: Bool)?
    @State private var swapTargetItem: PlanItem?
    @State private var feedbackItem: PlanItem?
    @State private var feedbackType: String = "HOURS_WRONG"
    @State private var feedbackDetail: String = ""
    @State private var targetMapRegion: MKCoordinateRegion?
    @State private var mapRegionRequestId: Int = 0

    public init(trip: TripDetail, stop: CityStopItem) {
        _viewModel = State(initialValue: CityGuideViewModel(trip: trip, stop: stop))
    }

    private var preferTransit: Bool {
        appState.currentUser.preferences.cityTransitPref == "TRANSIT"
    }

    private var currentDaySpots: [PlanItem] {
        guard let day = viewModel.currentDay else { return [] }
        return day.items.filter {
            let t = $0.type.uppercased()
            let p = ($0.poiType ?? "").uppercased()
            return !$0.isNearbyAlt && t != "HOTEL" && t != "TRANSIT" && p != "ANCHOR"
        }
    }

    private var nearbyAltSpots: [PlanItem] {
        guard let day = viewModel.currentDay else { return [] }
        return day.items.filter { $0.isNearbyAlt }
    }

    private var activeRouteSpots: [PlanItem] {
        currentDaySpots.filter { $0.normalizedStatus != "SKIPPED" && $0.normalizedStatus != "POSTPONED" }
    }

    private var unselectedCatalogMapSpots: [CityCatalogSpot] {
        let currentSet = Set(currentDaySpots.map { CityGuideViewModel.normalizeSpotTitle($0.title) })
        return viewModel.catalogSpots
            .filter { $0.latitude != nil && $0.longitude != nil }
            .filter { !currentSet.contains(CityGuideViewModel.normalizeSpotTitle($0.title)) }
            .prefix(25)
            .map { $0 }
    }

    public var body: some View {
        GeometryReader { geo in
            let totalH = geo.size.height
            let safeBottom = geo.safeAreaInsets.bottom
            let sheetMaxH = max(320, totalH * 0.87)
            let baseOffset = offsetYForDetent(sheetDetent, totalHeight: totalH, sheetMaxH: sheetMaxH)
            let maxOffset = max(0, sheetMaxH - 96)
            let liveOffset = min(maxOffset, max(0, baseOffset + dragTranslation))
            let scrollBottomInset = baseOffset + safeBottom + 96
            let drawerShape = UnevenRoundedRectangle(
                topLeadingRadius: 24,
                bottomLeadingRadius: 0,
                bottomTrailingRadius: 0,
                topTrailingRadius: 24,
                style: .continuous
            )

            ZStack(alignment: .bottom) {
                // 1. Full-screen interactive MKMapView with Amap-style continuous accelerating chevrons
                fullScreenMapCanvas
                    .ignoresSafeArea()

                // 2. Floating translucent top bar (Back + City + Chinese Day pills + Optional Start Point + Menu)
                VStack(spacing: 8) {
                    floatingTopBar
                    if let days = viewModel.guide?.days, days.count > 1 {
                        floatingDaySwitcher(days: days)
                    }
                    Spacer()
                }
                .padding(.top, 6)
                .padding(.horizontal, 14)

                // 3. Zero-flicker draggable 3-detent bottom drawer (.global gesture space eliminates feedback oscillation)
                VStack(spacing: 0) {
                    drawerGrabberAndHeader
                        .contentShape(Rectangle())
                        .onTapGesture {
                            withAnimation(.spring(response: 0.32, dampingFraction: 0.86)) {
                                if sheetDetent == .collapsed {
                                    sheetDetent = .half
                                } else if sheetDetent == .half {
                                    sheetDetent = .expanded
                                } else {
                                    sheetDetent = .half
                                }
                                dragTranslation = 0
                            }
                        }
                        .gesture(
                            DragGesture(minimumDistance: 4, coordinateSpace: .global)
                                .onChanged { val in
                                    dragTranslation = val.translation.height
                                }
                                .onEnded { val in
                                    let projectedOffset = baseOffset + val.predictedEndTranslation.height
                                    let target = nearestDetentForOffset(projectedOffset, totalHeight: totalH, sheetMaxH: sheetMaxH)
                                    withAnimation(.spring(response: 0.32, dampingFraction: 0.86)) {
                                        sheetDetent = target
                                        dragTranslation = 0
                                    }
                                }
                        )

                    drawerBodyContent(scrollBottomInset: scrollBottomInset, bottomOffset: baseOffset + safeBottom)
                        .allowsHitTesting(sheetDetent != .collapsed)
                }
                .frame(maxWidth: .infinity)
                .frame(height: sheetMaxH, alignment: .top)
                .background(AppColor.surfaceCard)
                .clipShape(drawerShape)
                .overlay(
                    drawerShape
                        .stroke(AppColor.borderSubtle.opacity(0.65), lineWidth: 0.75)
                )
                .shadow(color: Color.black.opacity(0.14), radius: 18, x: 0, y: -5)
                .offset(y: liveOffset)
                .ignoresSafeArea(edges: .bottom)

                // 4. Compact bottom pending-spot confirmation overlay (only in route mode when due)
                if drawerMode == .route,
                   let promptCtx = viewModel.computePendingPrompt(),
                   !viewModel.isPromptDismissed(windowKey: promptCtx.windowKey) {
                    compactPendingOverlay(ctx: promptCtx)
                        .padding(.horizontal, 14)
                        .padding(.bottom, 12)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .task {
            await viewModel.loadIfNeeded(appState: appState)
            await viewModel.loadCityCatalog(appState: appState)
            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
            fitCameraToCurrentDay()
            syncTodayGeofences()
        }
        .onChange(of: viewModel.selectedDayIndex) { _, _ in
            drawerMode = .route
            Task {
                await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                fitCameraToCurrentDay()
                syncTodayGeofences()
            }
        }
        .alert(item: $conflictPrompt) { conflict in
            let msg: String = conflict.otherStatus == "VISITED"
                ? "「\(conflict.spot.title)」已在第\(conflict.otherDayIndex)天标记去过，仍要加入今天吗？"
                : "「\(conflict.spot.title)」已排在第\(conflict.otherDayIndex)天，移至今天并自动重排后续行程？"
            return Alert(
                title: Text("跨日行程提示"),
                message: Text(msg),
                primaryButton: .default(Text("确认加入")) {
                    handleConfirmedConflict(conflict)
                },
                secondaryButton: .cancel(Text("取消"))
            )
        }
        .sheet(isPresented: $showWishlistImport) {
            WishlistImportSheet(
                hintCity: viewModel.stop.primaryTitle,
                activeTripId: viewModel.trip.tripId,
                activeNodeKey: viewModel.stop.nodeKey,
                onImported: {
                    Task {
                        await viewModel.reloadFromServer(appState: appState)
                        await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        fitCameraToCurrentDay()
                    }
                }
            )
            .environment(appState)
        }
        .sheet(isPresented: $showNearbyRescue) {
            NearbyRescueSheet(
                tripId: viewModel.trip.tripId,
                nodeKey: viewModel.stop.nodeKey,
                cityName: viewModel.stop.primaryTitle,
                fallbackLat: viewModel.currentDay?.zoneCenterLat ?? viewModel.stop.latitude,
                fallbackLng: viewModel.currentDay?.zoneCenterLng ?? viewModel.stop.longitude
            )
            .environment(appState)
            .presentationDetents([.medium, .large])
            .presentationDragIndicator(.visible)
        }
        .sheet(isPresented: $showCompanionVote) {
            CompanionVoteSheet(
                tripId: viewModel.trip.tripId,
                nodeKey: viewModel.stop.nodeKey,
                cityName: viewModel.stop.primaryTitle
            )
            .environment(appState)
        }
        .sheet(isPresented: $showZonePoster) {
            if let guide = viewModel.guide {
                CityZonePosterSheet(guide: guide)
            }
        }
        .sheet(isPresented: $showStartPointSheet) {
            StartPointPickerSheet(
                cityName: viewModel.stop.parentCityName ?? viewModel.stop.primaryTitle,
                currentStartPoint: viewModel.guide?.startPoint
            ) { name, lat, lng in
                Task {
                    await viewModel.setStartPoint(name: name, lat: lat, lng: lng, appState: appState)
                    fitCameraToCurrentDay()
                }
            }
            .presentationDetents([.large])
        }
        .sheet(isPresented: $showShareGuideSheet) {
            ShareComposerSheet(
                title: viewModel.stop.primaryTitle,
                tripId: viewModel.trip.tripId,
                stopNodeKey: viewModel.stop.nodeKey
            )
            .environment(appState)
            .presentationDetents([.height(320)])
        }
        .sheet(isPresented: $showMomentComposer) {
            let pois = (viewModel.guide?.days ?? []).flatMap(\.items).map(\.title)
            let uniquePois = Array(NSOrderedSet(array: pois)) as? [String] ?? pois
            MomentComposerView(
                tripId: viewModel.trip.id,
                cityName: viewModel.stop.primaryTitle,
                availablePois: uniquePois
            ) { _ in
                momentsRefreshToken += 1
                Task { await viewModel.reloadFromServer(appState: appState) }
            }
            .environment(appState)
        }
        .sheet(isPresented: Binding(
            get: { actionSheetItem != nil },
            set: { if !$0 { actionSheetItem = nil } }
        )) {
            if let ctx = actionSheetItem {
                PlanItemActionSheet(
                    item: ctx.item,
                    isFirst: ctx.isFirst,
                    isLast: ctx.isLast,
                    canPostpone: (viewModel.guide?.days.count ?? 0) > viewModel.selectedDayIndex + 1,
                    onUpdateStatus: { newStatus in
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task {
                            await viewModel.updateItemStatus(itemId: id, status: newStatus, appState: appState)
                            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        }
                    },
                    onToggleLock: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task { await viewModel.toggleLock(itemId: id, appState: appState) }
                    },
                    onSwap: {
                        let target = ctx.item
                        actionSheetItem = nil
                        swapTargetItem = target
                    },
                    onPostpone: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task {
                            await viewModel.postponeItem(itemId: id, appState: appState)
                            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        }
                    },
                    onMoveUp: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task {
                            await viewModel.moveItem(itemId: id, direction: -1, appState: appState)
                            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        }
                    },
                    onMoveDown: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task {
                            await viewModel.moveItem(itemId: id, direction: 1, appState: appState)
                            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        }
                    },
                    onFeedback: {
                        let target = ctx.item
                        actionSheetItem = nil
                        feedbackItem = target
                    },
                    onDelete: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task {
                            await viewModel.deleteItem(itemId: id, appState: appState)
                            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        }
                    }
                )
                .compactFormSheet(height: 460, expandable: false)
            }
        }
        .sheet(item: $swapTargetItem) { item in
            SwapPoiSheet(
                cityName: viewModel.stop.primaryTitle,
                currentTitle: item.title,
                apiClient: appState.apiClient
            ) { newTitle, newType, notes, lat, lng, rainy in
                Task {
                    await viewModel.swapItem(
                        itemId: item.itemId,
                        newTitle: newTitle,
                        newType: newType,
                        notes: notes,
                        lat: lat,
                        lng: lng,
                        rainyIndoor: rainy,
                        appState: appState
                    )
                    await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                }
            }
            .presentationDetents([.large])
        }
        .sheet(item: $feedbackItem) { item in
            NavigationStack {
                Form {
                    Section(item.title) {
                        Picker("问题类型", selection: $feedbackType) {
                            Text("已停业").tag("CLOSED")
                            Text("闭馆/时间有误").tag("HOURS_WRONG")
                            Text("踩坑提醒").tag("PITFALL")
                            Text("地址有误").tag("LOCATION_WRONG")
                        }
                        TextField("补充说明（选填）", text: $feedbackDetail)
                    }
                }
                .navigationTitle("信息纠错")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") { feedbackItem = nil }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button("提交") {
                            let target = item
                            let type = feedbackType
                            let detail = feedbackDetail
                            Task {
                                try? await appState.apiClient.submitPoiFeedback(
                                    cityName: viewModel.stop.displayName,
                                    poiTitle: target.title,
                                    feedbackType: type,
                                    detail: detail
                                )
                            }
                            feedbackDetail = ""
                            feedbackItem = nil
                        }
                    }
                }
            }
            .presentationDetents([.medium])
        }
    }

    // MARK: - 1. Full-Screen Interactive Map Canvas (Amap-Style Accelerating Chevron Ribbons)

    private var fullScreenMapCanvas: some View {
        CityGuideMKMapView(
            roadSegments: viewModel.roadSegments,
            startPoint: viewModel.guide?.startPoint,
            routeSpots: activeRouteSpots,
            catalogSpots: unselectedCatalogMapSpots,
            targetRegion: targetMapRegion,
            regionRequestId: mapRegionRequestId,
            onTapStartPoint: {
                showStartPointSheet = true
            },
            onSelectPlanItem: { item in
                openSpotDetailFromPlanItem(item)
            },
            onSelectCatalogSpot: { spot in
                openSpotDetailFromCatalog(spot)
            }
        )
    }

    // MARK: - 2. Floating Top Bar & Day Pills

    private var floatingTopBar: some View {
        HStack(spacing: 8) {
            Button {
                dismiss()
            } label: {
                Image(systemName: "chevron.left")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(AppColor.textPrimary)
                    .frame(width: 38, height: 38)
                    .background(.ultraThinMaterial)
                    .background(Color.white.opacity(0.72))
                    .clipShape(Circle())
                    .shadow(color: .black.opacity(0.1), radius: 6, x: 0, y: 2)
            }
            .buttonStyle(.plain)

            HStack(spacing: 6) {
                Text(viewModel.stop.primaryTitle)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)
                if let days = viewModel.guide?.days, !days.isEmpty {
                    Text("· \(days.count)天")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(AppColor.textSecondary)
                }
            }
            .padding(.horizontal, 12)
            .frame(height: 38)
            .background(.ultraThinMaterial)
            .background(Color.white.opacity(0.72))
            .clipShape(Capsule())
            .shadow(color: .black.opacity(0.08), radius: 6, x: 0, y: 2)

            Spacer()

            // Compact 3-Second Nearby Rescue Capsule
            Button {
                showNearbyRescue = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "bolt.circle.fill")
                        .font(.system(size: 12, weight: .bold))
                    Text("临场")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 11)
                .frame(height: 36)
                .background(AppColor.primaryGradient)
                .clipShape(Capsule())
                .shadow(color: AppColor.shadowPrimary, radius: 6, x: 0, y: 2)
            }
            .buttonStyle(.plain)

            // Compact Optional Start Point Capsule
            Button {
                showStartPointSheet = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: viewModel.guide?.startPoint != nil ? "house.fill" : "mappin.and.ellipse")
                        .font(.system(size: 11, weight: .semibold))
                    Text(viewModel.guide?.startPoint != nil ? "已设出发点" : "出发点")
                        .font(.system(size: 12, weight: .semibold))
                        .lineLimit(1)
                }
                .foregroundStyle(viewModel.guide?.startPoint != nil ? AppColor.primary : AppColor.textPrimary)
                .padding(.horizontal, 10)
                .frame(height: 38)
                .background(.ultraThinMaterial)
                .background(Color.white.opacity(0.75))
                .clipShape(Capsule())
                .shadow(color: .black.opacity(0.08), radius: 6, x: 0, y: 2)
            }
            .buttonStyle(.plain)

            Menu {
                Section("行程节奏") {
                    ForEach([("RELAXED", "轻松"), ("MODERATE", "适中"), ("INTENSIVE", "充实")], id: \.0) { code, label in
                        Button {
                            Task {
                                await viewModel.regenerate(pace: code, appState: appState)
                                await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                                fitCameraToCurrentDay()
                            }
                        } label: {
                            Label(label, systemImage: viewModel.selectedPace == code ? "checkmark" : "slider.horizontal.3")
                        }
                    }
                }
                Button {
                    showStartPointSheet = true
                } label: {
                    Label("设置出发点", systemImage: "house")
                }
                Button {
                    showCompanionVote = true
                } label: {
                    Label("同伴轻投票", systemImage: "hand.thumbsup")
                }
                Button {
                    showZonePoster = true
                } label: {
                    Label("生成片区长图", systemImage: "photo.on.rectangle.angled")
                }
                Button {
                    showShareGuideSheet = true
                } label: {
                    Label("分享城市攻略", systemImage: "square.and.arrow.up")
                }
                Button {
                    showMomentComposer = true
                } label: {
                    Label("发一条动态", systemImage: "camera")
                }
                Button {
                    Task {
                        await viewModel.regenerate(pace: viewModel.selectedPace, appState: appState)
                        await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                        fitCameraToCurrentDay()
                    }
                } label: {
                    Label("重新生成攻略", systemImage: "sparkles")
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(.system(size: 15, weight: .semibold))
                    .foregroundStyle(AppColor.textPrimary)
                    .frame(width: 38, height: 38)
                    .background(.ultraThinMaterial)
                    .background(Color.white.opacity(0.72))
                    .clipShape(Circle())
                    .shadow(color: .black.opacity(0.1), radius: 6, x: 0, y: 2)
            }
        }
    }

    private func floatingDaySwitcher(days: [DayPlan]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 8) {
                ForEach(Array(days.enumerated()), id: \.element.id) { idx, day in
                    let active = idx == viewModel.selectedDayIndex
                    let hasCritical = day.alerts?.contains(where: { $0.severity.uppercased() == "CRITICAL" }) == true
                    let zoneLabel: String = {
                        if let zt = day.zoneTitle, !zt.isEmpty {
                            return "D\(day.dayIndex) · \(zt)"
                        }
                        return "第\(day.dayIndex)天"
                    }()
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) {
                            viewModel.selectedDayIndex = idx
                        }
                    } label: {
                        HStack(spacing: 4) {
                            if hasCritical {
                                Circle()
                                    .fill(active ? Color.white : Color(hex: 0xDC2626))
                                    .frame(width: 6, height: 6)
                            }
                            Text(zoneLabel)
                                .font(.system(size: 12, weight: .bold))
                                .lineLimit(1)
                            if let d = day.localDate, d.count >= 10 {
                                Text(String(d.suffix(5)))
                                    .font(.system(size: 10.5, weight: .medium))
                                    .opacity(active ? 0.9 : 0.68)
                            }
                        }
                        .foregroundStyle(active ? .white : AppColor.textPrimary)
                        .padding(.horizontal, 12)
                        .frame(height: 30)
                        .background(active ? AppColor.primary : Color.white.opacity(0.9))
                        .clipShape(Capsule())
                        .shadow(color: .black.opacity(0.08), radius: 4, x: 0, y: 2)
                    }
                    .buttonStyle(.plain)
                }

                Button {
                    showWishlistImport = true
                } label: {
                    HStack(spacing: 4) {
                        Image(systemName: "plus.circle.fill")
                            .font(.system(size: 11, weight: .bold))
                        Text("贴文案")
                            .font(.system(size: 12, weight: .bold))
                    }
                    .foregroundStyle(AppColor.primary)
                    .padding(.horizontal, 11)
                    .frame(height: 30)
                    .background(Color.white.opacity(0.92))
                    .clipShape(Capsule())
                    .shadow(color: .black.opacity(0.08), radius: 4, x: 0, y: 2)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - 3. Draggable 3-Detent Drawer Header & Content

    private var drawerGrabberAndHeader: some View {
        VStack(spacing: 8) {
            Capsule()
                .fill(AppColor.borderSubtle)
                .frame(width: 38, height: 4.5)
                .padding(.top, 9)

            switch drawerMode {
            case .route:
                HStack(spacing: 10) {
                    VStack(alignment: .leading, spacing: 2) {
                        HStack(spacing: 6) {
                            Text("第\(viewModel.currentDay?.dayIndex ?? 1)天路线")
                                .font(.system(size: 17, weight: .bold))
                                .foregroundStyle(AppColor.textPrimary)
                            Text("\(activeRouteSpots.count) 站")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 7)
                                .padding(.vertical, 2)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                        }
                        if let sp = viewModel.guide?.startPoint {
                            Text("起点 · \(sp.name)")
                                .font(.system(size: 11, weight: .medium))
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer()

                    Button {
                        enterPickerMode()
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "slider.horizontal.3")
                                .font(.system(size: 12, weight: .semibold))
                            Text("调整景点")
                                .font(.system(size: 12, weight: .semibold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .frame(height: 32)
                        .background(AppColor.primary)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Button {
                        showMomentComposer = true
                    } label: {
                        Image(systemName: "camera.fill")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(AppColor.primary)
                            .frame(width: 32, height: 32)
                            .background(AppColor.primaryContainer)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 10)

            case .spotDetail(let payload):
                HStack(spacing: 10) {
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) {
                            drawerMode = .route
                        }
                    } label: {
                        HStack(spacing: 3) {
                            Image(systemName: "chevron.left")
                                .font(.system(size: 12, weight: .bold))
                            Text("路线")
                                .font(.system(size: 12, weight: .semibold))
                        }
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 9)
                        .frame(height: 30)
                        .background(AppColor.primaryContainer)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Text(payload.title)
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                    Spacer()
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 10)

            case .picker:
                HStack(spacing: 10) {
                    Button {
                        withAnimation(.easeOut(duration: 0.2)) {
                            drawerMode = .route
                            sheetDetent = .half
                        }
                    } label: {
                        Text("取消")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .buttonStyle(.plain)

                    Spacer()
                    Text("选择第\(viewModel.currentDay?.dayIndex ?? 1)天景点")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()

                    Text("已选 \(pickerDraftSpots.count)")
                        .font(.system(size: 12, weight: .bold))
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(AppColor.primaryContainer)
                        .clipShape(Capsule())
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 10)
            }

            Divider()
        }
    }

    @ViewBuilder
    private func drawerBodyContent(scrollBottomInset: CGFloat, bottomOffset: CGFloat) -> some View {
        switch drawerMode {
        case .route:
            routeDrawerContent(bottomInset: scrollBottomInset)
        case .spotDetail(let payload):
            spotDetailDrawerContent(payload, bottomInset: scrollBottomInset)
        case .picker:
            pickerDrawerContent(bottomOffset: bottomOffset)
        }
    }

    // MARK: - Drawer Mode A: Route Timeline (Pure Spots + Real Travel Times + Moments)

    private func routeDrawerContent(bottomInset: CGFloat) -> some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 12) {
                if let error = viewModel.errorMessage {
                    HStack(spacing: 6) {
                        Image(systemName: "info.circle.fill").foregroundStyle(AppColor.warning)
                        Text(error).font(AppFont.bodySm).foregroundStyle(AppColor.warning)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(AppColor.warningContainer)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                }

                if let warning = viewModel.guide?.overloadWarning, !warning.isEmpty {
                    HStack(spacing: 6) {
                        Image(systemName: "clock.badge.exclamationmark").foregroundStyle(AppColor.orange)
                        Text(warning).font(.system(size: 12, weight: .medium)).foregroundStyle(AppColor.orange)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(AppColor.orangeContainer)
                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }

                if let promptCtx = viewModel.computePendingPrompt(),
                   viewModel.isPromptDismissed(windowKey: promptCtx.windowKey) {
                    Button {
                        viewModel.reopenPrompt(windowKey: promptCtx.windowKey)
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "clock.badge.questionmark")
                                .font(.system(size: 12, weight: .semibold))
                            Text("\(promptCtx.items.count) 项待确认")
                                .font(AppFont.captionBold)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.system(size: 11, weight: .semibold))
                        }
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 12)
                        .frame(height: 34)
                        .background(AppColor.primaryContainer.opacity(0.65))
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }

                if viewModel.isLoading {
                    HStack(spacing: 10) {
                        ProgressView()
                        Text("正在生成顺路路线…")
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 32)
                } else if currentDaySpots.isEmpty {
                    VStack(spacing: 10) {
                        Text("今天还没有安排景点")
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textSecondary)
                        Button {
                            enterPickerMode()
                        } label: {
                            Label("从热门景点挑选", systemImage: "plus.circle.fill")
                                .font(AppFont.labelMd)
                                .foregroundStyle(.white)
                                .padding(.horizontal, 16)
                                .frame(height: 38)
                                .background(AppColor.primary)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 28)
                } else {
                    if let dayAlerts = viewModel.currentDay?.alerts, !dayAlerts.isEmpty {
                        dayAlertsBanner(dayAlerts)
                    }

                    let hasStartPoint = viewModel.guide?.startPoint?.latitude != nil
                    VStack(spacing: 0) {
                        ForEach(Array(currentDaySpots.enumerated()), id: \.element.id) { idx, item in
                            if let seg = roadSegmentLeadingInto(spotIndex: idx, hasStartPoint: hasStartPoint) {
                                interStopTransitBadge(seg: seg, fromStart: idx == 0 && hasStartPoint)
                            }
                            pureSpotCard(item: item, index: idx, isFirst: idx == 0, isLast: idx == currentDaySpots.count - 1)
                        }
                    }

                    if !nearbyAltSpots.isEmpty {
                        nearbyAlternativesSection(nearbyAltSpots)
                    }
                }

                Divider().padding(.vertical, 4)

                CityMomentsSection(
                    cityName: viewModel.stop.primaryTitle,
                    refreshToken: momentsRefreshToken
                )
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, bottomInset)
        }
    }

    private func dayAlertsBanner(_ alerts: [TripAlertItem]) -> some View {
        VStack(spacing: 8) {
            ForEach(alerts.prefix(2)) { alert in
                let isCrit = alert.severity.uppercased() == "CRITICAL"
                let tint: Color = isCrit ? Color(hex: 0xDC2626) : AppColor.orange
                HStack(spacing: 10) {
                    Image(systemName: isCrit ? "exclamationmark.triangle.fill" : "calendar.badge.clock")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(tint)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(alert.title)
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(tint)
                        if let detail = alert.detail, !detail.isEmpty {
                            Text(detail)
                                .font(.system(size: 11.5, weight: .medium))
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    Spacer(minLength: 6)
                    if alert.canSwapDay == true, let days = viewModel.guide?.days, days.count >= 2,
                       let currentDay = viewModel.currentDay {
                        let targetDay = days.first(where: { $0.dayIndex != currentDay.dayIndex })?.dayIndex ?? 2
                        Button {
                            Task {
                                await viewModel.swapDays(dayA: currentDay.dayIndex, dayB: targetDay, appState: appState)
                                await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                                fitCameraToCurrentDay()
                            }
                        } label: {
                            Text("对调日期")
                                .font(.system(size: 11.5, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 10)
                                .frame(height: 28)
                                .background(tint)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(tint.opacity(0.08))
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
        }
        .padding(.bottom, 6)
    }

    private func nearbyAlternativesSection(_ alts: [PlanItem]) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 6) {
                Image(systemName: "fork.knife.circle.fill")
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(AppColor.primary)
                Text("顺路吃喝与备选")
                    .font(.system(size: 14, weight: .bold))
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Text("\(alts.count) 处")
                    .font(.system(size: 12, weight: .medium))
                    .foregroundStyle(AppColor.textTertiary)
            }
            .padding(.top, 10)

            ForEach(alts) { alt in
                HStack(alignment: .center, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(alt.title)
                                .font(.system(size: 14, weight: .bold))
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                            AppTag(poiTypeDisplayLabel(alt), tone: .neutral)
                        }
                        if let tip = alt.constraints?.pitfallWarning, !tip.isEmpty {
                            Text(tip)
                                .font(.system(size: 11.5, weight: .medium))
                                .foregroundStyle(AppColor.orange)
                                .lineLimit(1)
                        } else if let notes = alt.notes, !notes.isEmpty {
                            Text(notes)
                                .font(.system(size: 11.5))
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                    .onTapGesture {
                        openSpotDetailFromPlanItem(alt)
                    }

                    if let lat = alt.latitude, let lon = alt.longitude {
                        NavigationLink {
                            InAppNavigationView(
                                destinationName: alt.title,
                                destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                                subtitle: viewModel.stop.primaryTitle
                            )
                        } label: {
                            Image(systemName: "location.north.line.fill")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(AppColor.primary)
                                .frame(width: 30, height: 30)
                                .background(AppColor.primaryContainer)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                    }

                    Button {
                        Task {
                            await viewModel.updateItemTier(itemId: alt.itemId, roleTier: "CORE", appState: appState)
                            await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                            fitCameraToCurrentDay()
                        }
                    } label: {
                        Text("加主线")
                            .font(.system(size: 11.5, weight: .bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 10)
                            .frame(height: 30)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(10)
                .background(AppColor.surfaceCard)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .shadow(color: AppColor.shadowCard, radius: 6, x: 0, y: 2)
            }
        }
    }

    private func roadSegmentLeadingInto(spotIndex: Int, hasStartPoint: Bool) -> CachedRoadSegment? {
        let item = currentDaySpots[spotIndex]
        guard item.normalizedStatus != "SKIPPED" && item.normalizedStatus != "POSTPONED" else { return nil }
        guard let activeIdx = activeRouteSpots.firstIndex(where: { $0.id == item.id }) else { return nil }
        let segIdx = hasStartPoint ? activeIdx : (activeIdx - 1)
        guard segIdx >= 0 && segIdx < viewModel.roadSegments.count else { return nil }
        return viewModel.roadSegments[segIdx]
    }

    private func interStopTransitBadge(seg: CachedRoadSegment, fromStart: Bool) -> some View {
        HStack(spacing: 6) {
            Rectangle()
                .fill(AppColor.primary.opacity(0.35))
                .frame(width: 2, height: 22)
                .padding(.leading, 13)
            Image(systemName: seg.modeLabel == "步行" ? "figure.walk" : (seg.modeLabel.contains("地铁") ? "tram.fill" : "car.fill"))
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(AppColor.primary)
            Text(fromStart ? "从出发点 · \(seg.summaryLabel)" : seg.summaryLabel)
                .font(.system(size: 11, weight: .medium))
                .foregroundStyle(AppColor.textSecondary)
            Spacer()
        }
        .padding(.vertical, 2)
    }

    private func pureSpotCard(item: PlanItem, index: Int, isFirst: Bool, isLast: Bool) -> some View {
        let st = item.normalizedStatus
        let isVisited = st == "VISITED"
        let isSkipped = st == "SKIPPED"
        let isPostponed = st == "POSTPONED"
        let isDoneTrace = isVisited || isSkipped || isPostponed
        let thumbScene = TravelIllustrationScene.resolveForPlanItem(
            type: item.type,
            title: item.title,
            cityName: viewModel.stop.displayName
        )

        return AppCard(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .center, spacing: 6) {
                    Text(item.timePeriodLabel)
                        .font(AppFont.captionBold)
                        .foregroundStyle(isDoneTrace ? AppColor.textTertiary : AppColor.primary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background((isDoneTrace ? AppColor.borderSubtle : AppColor.primaryContainer).opacity(0.75))
                        .clipShape(Capsule())

                    AppTag(poiTypeDisplayLabel(item), tone: typeTone(item.type))

                    if let c = item.constraints {
                        if c.closedConflict == true {
                            AppTag("闭馆冲突", icon: "exclamationmark.triangle.fill", tone: .orange)
                        } else if c.reservationRequired == true {
                            let lead = c.bookingLeadDays ?? 0
                            AppTag(lead > 1 ? "提前\(lead)天约" : "需预约", icon: "calendar.badge.clock", tone: .warning)
                        } else if let slot = c.bestTimeSlot?.uppercased(), slot == "NIGHT" || slot == "EVENING" {
                            AppTag("夜景佳", icon: "moon.stars.fill", tone: .lavender)
                        }
                    }

                    if isVisited {
                        AppTag("已去过", icon: "checkmark.circle.fill", tone: .success)
                    } else if isSkipped {
                        AppTag("已跳过", icon: "forward.fill", tone: .neutral)
                    } else if isPostponed {
                        let dst = item.postponedToDay.map { "D\($0)" } ?? "次日"
                        AppTag("已顺延 · \(dst)", icon: "arrow.uturn.right", tone: .secondary)
                    } else if item.locked {
                        AppTag("已锁定", icon: "lock.fill", tone: .warning)
                    }

                    Spacer()

                    Text(item.durationLabel)
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textTertiary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }

                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(item.title)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(isDoneTrace ? AppColor.textSecondary : AppColor.textPrimary)
                            .strikethrough(isVisited, color: AppColor.textTertiary)

                        if let notes = item.notes, !notes.isEmpty {
                            Text(notes)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(2)
                        }

                        if let tip = item.constraints?.pitfallWarning, !tip.isEmpty {
                            HStack(spacing: 4) {
                                Image(systemName: item.constraints?.closedConflict == true ? "exclamationmark.triangle.fill" : "info.circle.fill")
                                    .font(.system(size: 10, weight: .semibold))
                                Text(tip)
                                    .font(.system(size: 11, weight: .medium))
                                    .lineLimit(1)
                            }
                            .foregroundStyle(item.constraints?.closedConflict == true ? Color(hex: 0xDC2626) : AppColor.orange)
                        }

                        if let hours = item.openHoursStatus, !hours.isEmpty {
                            Text([item.ticketInfo, hours].compactMap { $0?.isEmpty == false ? $0 : nil }.joined(separator: " · "))
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.textTertiary)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    if let thumbScene {
                        TravelIllustrationView(
                            scene: thumbScene,
                            remoteURL: item.imageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                        )
                        .frame(width: 84, height: 62)
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture {
                    openSpotDetailFromPlanItem(item)
                }

                HStack(spacing: 8) {
                    if let lat = item.latitude, let lon = item.longitude {
                        NavigationLink {
                            InAppNavigationView(
                                destinationName: item.title,
                                destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                                subtitle: viewModel.stop.primaryTitle
                            )
                        } label: {
                            Label("导航", systemImage: "location.north.line.fill")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 12)
                                .frame(height: 30)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    Spacer()

                    Button {
                        actionSheetItem = (item, isFirst, isLast)
                    } label: {
                        HStack(spacing: 3) {
                            Text("更多")
                                .font(AppFont.captionBold)
                            Image(systemName: "chevron.right")
                                .font(AppFont.micro)
                        }
                        .foregroundStyle(AppColor.textSecondary)
                        .padding(.horizontal, 11)
                        .frame(height: 30)
                        .background(AppColor.bgSoft)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .opacity(isDoneTrace ? 0.62 : 1.0)
        .padding(.vertical, 4)
    }

    // MARK: - Drawer Mode B: Spot Detail + Related User Moments (16番-inspired)

    private func spotDetailDrawerContent(_ payload: SpotDetailPayload, bottomInset: CGFloat) -> some View {
        let inToday = currentDaySpots.first {
            CityGuideViewModel.normalizeSpotTitle($0.title) == CityGuideViewModel.normalizeSpotTitle(payload.title)
                && $0.normalizedStatus != "SKIPPED" && $0.normalizedStatus != "POSTPONED"
        }
        let thumbScene = TravelIllustrationScene.resolveForPlanItem(
            type: payload.category,
            title: payload.title,
            cityName: viewModel.stop.displayName
        ) ?? .journey

        return ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: 14) {
                TravelIllustrationView(
                    scene: thumbScene,
                    remoteURL: payload.imageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                )
                .frame(maxWidth: .infinity)
                .frame(height: 168)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                HStack(spacing: 8) {
                    AppTag(payload.durationMin >= 60 ? "约 \(max(1, payload.durationMin / 60)) 小时" : "\(payload.durationMin) 分钟", icon: "clock", tone: .primary)
                    if let ticket = payload.ticketInfo, !ticket.isEmpty {
                        AppTag(ticket, tone: .neutral)
                    }
                }

                if let hours = payload.openHoursStatus, !hours.isEmpty {
                    HStack(spacing: 6) {
                        Image(systemName: "calendar.badge.clock")
                            .font(.system(size: 12))
                            .foregroundStyle(AppColor.textSecondary)
                        Text(hours)
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                }

                if !payload.summary.isEmpty {
                    Text(payload.summary)
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .fixedSize(horizontal: false, vertical: true)
                }

                HStack(spacing: 10) {
                    if let existing = inToday {
                        Button {
                            Task {
                                await viewModel.deleteItem(itemId: existing.itemId, appState: appState)
                                await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                                drawerMode = .route
                            }
                        } label: {
                            Label("移出第\(viewModel.currentDay?.dayIndex ?? 1)天", systemImage: "minus.circle")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.error)
                                .frame(maxWidth: .infinity)
                                .frame(height: 42)
                                .background(AppColor.errorContainer)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    } else {
                        Button {
                            addSpotFromDetail(payload)
                        } label: {
                            Label("加入第\(viewModel.currentDay?.dayIndex ?? 1)天", systemImage: "plus.circle.fill")
                                .font(AppFont.labelMd)
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 42)
                                .background(AppColor.primary)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    if let lat = payload.latitude, let lng = payload.longitude {
                        NavigationLink {
                            InAppNavigationView(
                                destinationName: payload.title,
                                destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                                subtitle: viewModel.stop.primaryTitle
                            )
                        } label: {
                            Label("导航", systemImage: "location.north.line.fill")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 18)
                                .frame(height: 42)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }

                Divider().padding(.vertical, 2)

                // Real user posts specifically tagged with this scenic spot!
                CityMomentsSection(
                    cityName: viewModel.stop.primaryTitle,
                    poiTitle: payload.title,
                    refreshToken: momentsRefreshToken
                )
            }
            .padding(.horizontal, 16)
            .padding(.top, 12)
            .padding(.bottom, bottomInset)
        }
    }

    // MARK: - Drawer Mode C: Gooh-Style Popular Catalog Picker + Optimize Route CTA

    private func pickerDrawerContent(bottomOffset: CGFloat) -> some View {
        let trimmed = pickerSearchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        let displayList = trimmed.isEmpty ? viewModel.catalogSpots : viewModel.searchCatalogSpots
        let selectedNormSet = Set(pickerDraftSpots.map { CityGuideViewModel.normalizeSpotTitle($0.title) })

        return VStack(spacing: 0) {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(.system(size: 14))
                    .foregroundStyle(AppColor.textSecondary)
                TextField("搜索\(viewModel.stop.primaryTitle)热门景点或小众地点", text: $pickerSearchQuery)
                    .font(AppFont.bodyMd)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onChange(of: pickerSearchQuery) { _, newVal in
                        pickerSearchTask?.cancel()
                        pickerSearchTask = Task {
                            try? await Task.sleep(nanoseconds: 250_000_000)
                            guard !Task.isCancelled else { return }
                            await viewModel.searchCatalog(query: newVal, appState: appState)
                        }
                    }
                if !pickerSearchQuery.isEmpty {
                    Button {
                        pickerSearchQuery = ""
                        viewModel.searchCatalogSpots = []
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(AppColor.textTertiary)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 12)
            .frame(height: 40)
            .background(AppColor.bgSoft)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
            .padding(.horizontal, 16)
            .padding(.vertical, 10)

            ScrollView(showsIndicators: false) {
                LazyVStack(spacing: 8) {
                    if viewModel.isSearchingCatalog {
                        ProgressView().padding(.vertical, 24)
                    } else if displayList.isEmpty {
                        Text("暂无匹配景点")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textTertiary)
                            .padding(.vertical, 24)
                    } else {
                        ForEach(displayList) { spot in
                            let norm = CityGuideViewModel.normalizeSpotTitle(spot.title)
                            let isSelected = selectedNormSet.contains(norm)
                            let otherPlacement = viewModel.existingSpotPlacement(title: spot.title)
                            pickerCatalogRow(spot: spot, isSelected: isSelected, otherPlacement: otherPlacement)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.bottom, 20)
            }

            // Fixed Bottom CTA: Generate Optimal Route + Replan Future Days
            VStack(spacing: 0) {
                Divider()
                Button {
                    submitPickerOptimization()
                } label: {
                    HStack(spacing: 8) {
                        if viewModel.isOptimizingRoute {
                            ProgressView().tint(.white).scaleEffect(0.85)
                        } else {
                            Image(systemName: "sparkles")
                        }
                        Text(viewModel.isOptimizingRoute ? "正在优化顺路路线…" : "生成顺路路线（已选 \(pickerDraftSpots.count) 个）")
                            .font(.system(size: 15, weight: .bold))
                    }
                    .foregroundStyle(.white)
                    .frame(maxWidth: .infinity)
                    .frame(height: 46)
                    .background(pickerDraftSpots.isEmpty ? AppColor.textTertiary : AppColor.primary)
                    .clipShape(Capsule())
                }
                .disabled(pickerDraftSpots.isEmpty || viewModel.isOptimizingRoute)
                .buttonStyle(.plain)
                .padding(.horizontal, 16)
                .padding(.top, 10)
                .padding(.bottom, max(24, bottomOffset + 16))
            }
            .background(AppColor.surfaceCard)
        }
    }

    private func pickerCatalogRow(
        spot: CityCatalogSpot,
        isSelected: Bool,
        otherPlacement: (dayIndex: Int, status: String)?
    ) -> some View {
        let thumbScene = TravelIllustrationScene.resolveForPlanItem(
            type: spot.category ?? "SPOT",
            title: spot.title,
            cityName: viewModel.stop.displayName
        ) ?? .journey

        return HStack(spacing: 10) {
            TravelIllustrationView(
                scene: thumbScene,
                remoteURL: spot.imageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
            .frame(width: 56, height: 48)
            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 5) {
                    Text(spot.title)
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                    if let other = otherPlacement, !isSelected {
                        Text(other.status == "VISITED" ? "D\(other.dayIndex)已去" : "第\(other.dayIndex)天")
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(other.status == "VISITED" ? AppColor.textSecondary : AppColor.orange)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(other.status == "VISITED" ? AppColor.borderSubtle.opacity(0.8) : AppColor.orangeContainer)
                            .clipShape(Capsule())
                    }
                }
                Text("\(spot.durationLabel) · \(spot.summary ?? "")")
                    .font(.system(size: 12))
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            Button {
                togglePickerSpot(spot, isSelected: isSelected, otherPlacement: otherPlacement)
            } label: {
                Image(systemName: isSelected ? "checkmark.circle.fill" : "plus.circle.fill")
                    .font(.system(size: 24))
                    .foregroundStyle(isSelected ? AppColor.emeraldAction : AppColor.primary)
            }
            .buttonStyle(.plain)
        }
        .padding(10)
        .background(isSelected ? AppColor.primaryContainer.opacity(0.32) : AppColor.bgSoft.opacity(0.65))
        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
    }

    // MARK: - Compact Bottom Confirmation Overlay

    @ViewBuilder
    private func compactPendingOverlay(ctx: CityGuideViewModel.PendingPromptContext) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if ctx.items.count == 1, let single = ctx.items.first {
                HStack(spacing: 8) {
                    HStack(spacing: 4) {
                        Text(single.timePeriodLabel)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2)
                            .background(AppColor.primaryContainer)
                            .clipShape(Capsule())
                        Text(single.title)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    pendingActionButtons(item: single, canPostpone: ctx.canPostpone)

                    Button {
                        viewModel.dismissPrompt(windowKey: ctx.windowKey)
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(AppColor.textTertiary)
                            .frame(width: 24, height: 24)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 12)
                .frame(height: 54)
            } else {
                HStack {
                    Text("待确认 · \(ctx.items.count)项")
                        .font(.system(size: 13, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button {
                        viewModel.dismissPrompt(windowKey: ctx.windowKey)
                    } label: {
                        Image(systemName: "xmark")
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(AppColor.textTertiary)
                            .frame(width: 28, height: 28)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, 14)
                .padding(.top, 10)
                .padding(.bottom, 6)

                Divider()

                let maxVisibleRows = min(ctx.items.count, 3)
                ScrollView(showsIndicators: false) {
                    VStack(spacing: 0) {
                        ForEach(Array(ctx.items.enumerated()), id: \.element.id) { idx, item in
                            HStack(spacing: 8) {
                                Text(item.timePeriodLabel)
                                    .font(.system(size: 10, weight: .semibold))
                                    .foregroundStyle(AppColor.primary)
                                    .padding(.horizontal, 5)
                                    .padding(.vertical, 2)
                                    .background(AppColor.primaryContainer)
                                    .clipShape(Capsule())
                                Text(item.title)
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(AppColor.textPrimary)
                                    .lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .leading)

                                pendingActionButtons(item: item, canPostpone: ctx.canPostpone)
                            }
                            .padding(.horizontal, 14)
                            .frame(height: 46)

                            if idx < ctx.items.count - 1 {
                                Divider().padding(.leading, 14)
                            }
                        }
                    }
                }
                .frame(height: CGFloat(maxVisibleRows) * 46 + (maxVisibleRows > 1 ? CGFloat(maxVisibleRows - 1) : 0))
                .padding(.bottom, 4)
            }
        }
        .background(.ultraThinMaterial)
        .background(AppColor.surfaceCard.opacity(0.94))
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(AppColor.borderSubtle.opacity(0.9), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.14), radius: 14, x: 0, y: 6)
    }

    @ViewBuilder
    private func pendingActionButtons(item: PlanItem, canPostpone: Bool) -> some View {
        HStack(spacing: 5) {
            compactStatusPill(title: "已去", fg: AppColor.emeraldAction, bg: AppColor.emeraldAction.opacity(0.14)) {
                Task {
                    await viewModel.updateItemStatus(itemId: item.itemId, status: "VISITED", appState: appState)
                    await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                }
            }
            if canPostpone {
                compactStatusPill(title: "顺延", fg: AppColor.primary, bg: AppColor.primaryContainer) {
                    Task {
                        await viewModel.updateItemStatus(itemId: item.itemId, status: "POSTPONED", appState: appState)
                        await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                    }
                }
            }
            compactStatusPill(title: "跳过", fg: AppColor.textSecondary, bg: AppColor.borderSubtle.opacity(0.75)) {
                Task {
                    await viewModel.updateItemStatus(itemId: item.itemId, status: "SKIPPED", appState: appState)
                    await viewModel.refreshRoadSegments(preferTransit: preferTransit)
                }
            }
        }
    }

    private func compactStatusPill(title: String, fg: Color, bg: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 11, weight: .semibold))
                .foregroundStyle(fg)
                .padding(.horizontal, 8)
                .frame(height: 26)
                .background(bg)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    // MARK: - Actions & Transitions

    private func openSpotDetailFromPlanItem(_ item: PlanItem) {
        let payload = SpotDetailPayload(
            title: item.title,
            category: item.type,
            poiType: item.poiType ?? "SCENIC",
            durationMin: item.durationMin,
            summary: item.notes ?? "",
            ticketInfo: item.ticketInfo,
            openHoursStatus: item.openHoursStatus,
            bestTimeSlot: nil,
            imageUrl: item.imageUrl,
            latitude: item.latitude,
            longitude: item.longitude,
            existingPlanItemId: item.itemId
        )
        focusCameraOn(lat: item.latitude, lng: item.longitude)
        withAnimation(.spring(response: 0.32, dampingFraction: 0.85)) {
            drawerMode = .spotDetail(payload)
            if sheetDetent == .collapsed { sheetDetent = .half }
        }
    }

    private func openSpotDetailFromCatalog(_ spot: CityCatalogSpot) {
        let payload = SpotDetailPayload(
            title: spot.title,
            category: spot.category ?? "SPOT",
            poiType: spot.poiType ?? "SCENIC",
            durationMin: spot.durationMin,
            summary: spot.summary ?? "",
            ticketInfo: spot.ticketInfo,
            openHoursStatus: spot.openHoursStatus,
            bestTimeSlot: spot.bestTimeSlot,
            imageUrl: spot.imageUrl,
            latitude: spot.latitude,
            longitude: spot.longitude,
            existingPlanItemId: nil
        )
        focusCameraOn(lat: spot.latitude, lng: spot.longitude)
        withAnimation(.spring(response: 0.32, dampingFraction: 0.85)) {
            drawerMode = .spotDetail(payload)
            if sheetDetent == .collapsed { sheetDetent = .half }
        }
    }

    private func enterPickerMode() {
        pickerSearchQuery = ""
        viewModel.searchCatalogSpots = []
        pickerDraftSpots = activeRouteSpots.map { item in
            CityCatalogSpot(
                poiId: item.itemId,
                cityName: viewModel.stop.primaryTitle,
                title: item.title,
                category: item.type,
                poiType: item.poiType,
                recommendTier: "AUTO_PLAN",
                baseScore: 90,
                durationMin: item.durationMin,
                summary: item.notes,
                imageUrl: item.imageUrl,
                ticketInfo: item.ticketInfo,
                openHoursStatus: item.openHoursStatus,
                bestTimeSlot: nil,
                latitude: item.latitude,
                longitude: item.longitude
            )
        }
        withAnimation(.spring(response: 0.34, dampingFraction: 0.85)) {
            drawerMode = .picker
            sheetDetent = .expanded
        }
    }

    private func togglePickerSpot(
        _ spot: CityCatalogSpot,
        isSelected: Bool,
        otherPlacement: (dayIndex: Int, status: String)?
    ) {
        let norm = CityGuideViewModel.normalizeSpotTitle(spot.title)
        if isSelected {
            pickerDraftSpots.removeAll { CityGuideViewModel.normalizeSpotTitle($0.title) == norm }
            return
        }
        if let other = otherPlacement {
            conflictPrompt = ConflictPrompt(
                spot: spot,
                otherDayIndex: other.dayIndex,
                otherStatus: other.status,
                forPickerMode: true
            )
            return
        }
        pickerDraftSpots.append(spot)
    }

    private func addSpotFromDetail(_ payload: SpotDetailPayload) {
        let spot = CityCatalogSpot(
            poiId: payload.title,
            cityName: viewModel.stop.primaryTitle,
            title: payload.title,
            category: payload.category,
            poiType: payload.poiType,
            recommendTier: "AUTO_PLAN",
            baseScore: 90,
            durationMin: payload.durationMin,
            summary: payload.summary,
            imageUrl: payload.imageUrl,
            ticketInfo: payload.ticketInfo,
            openHoursStatus: payload.openHoursStatus,
            bestTimeSlot: payload.bestTimeSlot,
            latitude: payload.latitude,
            longitude: payload.longitude
        )
        if let other = viewModel.existingSpotPlacement(title: payload.title) {
            conflictPrompt = ConflictPrompt(
                spot: spot,
                otherDayIndex: other.dayIndex,
                otherStatus: other.status,
                forPickerMode: false
            )
            return
        }
        appendSpotAndOptimize(spot)
    }

    private func handleConfirmedConflict(_ conflict: ConflictPrompt) {
        if conflict.forPickerMode {
            let norm = CityGuideViewModel.normalizeSpotTitle(conflict.spot.title)
            if !pickerDraftSpots.contains(where: { CityGuideViewModel.normalizeSpotTitle($0.title) == norm }) {
                pickerDraftSpots.append(conflict.spot)
            }
        } else {
            appendSpotAndOptimize(conflict.spot)
        }
    }

    private func appendSpotAndOptimize(_ spot: CityCatalogSpot) {
        var combined = activeRouteSpots.map { spotDictFromPlanItem($0) }
        combined.append(spotDictFromCatalog(spot))
        Task {
            let ok = await viewModel.optimizeDaySelection(spots: combined, replanFutureDays: true, appState: appState)
            if ok {
                withAnimation(.easeOut(duration: 0.2)) {
                    drawerMode = .route
                }
                fitCameraToCurrentDay()
            }
        }
    }

    private func submitPickerOptimization() {
        let payload = pickerDraftSpots.map { spotDictFromCatalog($0) }
        Task {
            let ok = await viewModel.optimizeDaySelection(spots: payload, replanFutureDays: true, appState: appState)
            if ok {
                withAnimation(.spring(response: 0.34, dampingFraction: 0.85)) {
                    drawerMode = .route
                    sheetDetent = .half
                }
                fitCameraToCurrentDay()
            }
        }
    }

    private func spotDictFromPlanItem(_ item: PlanItem) -> [String: Any] {
        var d: [String: Any] = [
            "title": item.title,
            "type": item.type,
            "durationMin": item.durationMin
        ]
        if let p = item.poiType { d["poiType"] = p }
        if let n = item.notes { d["notes"] = n }
        if let t = item.ticketInfo { d["ticketInfo"] = t }
        if let h = item.openHoursStatus { d["openHoursStatus"] = h }
        if let lat = item.latitude { d["latitude"] = lat }
        if let lng = item.longitude { d["longitude"] = lng }
        return d
    }

    private func spotDictFromCatalog(_ spot: CityCatalogSpot) -> [String: Any] {
        var d: [String: Any] = [
            "title": spot.title,
            "type": spot.category ?? "SPOT",
            "durationMin": spot.durationMin
        ]
        if let p = spot.poiType { d["poiType"] = p }
        if let s = spot.summary { d["notes"] = s }
        if let t = spot.ticketInfo { d["ticketInfo"] = t }
        if let h = spot.openHoursStatus { d["openHoursStatus"] = h }
        if let b = spot.bestTimeSlot { d["bestTimeSlot"] = b }
        if let lat = spot.latitude { d["latitude"] = lat }
        if let lng = spot.longitude { d["longitude"] = lng }
        return d
    }

    // MARK: - Camera & Geofencing Helpers

    private func fitCameraToCurrentDay() {
        var coords: [CLLocationCoordinate2D] = activeRouteSpots.compactMap {
            guard let lat = $0.latitude, let lng = $0.longitude else { return nil }
            return CLLocationCoordinate2D(latitude: lat, longitude: lng)
        }
        if let sp = viewModel.guide?.startPoint, let lat = sp.latitude, let lng = sp.longitude {
            coords.append(CLLocationCoordinate2D(latitude: lat, longitude: lng))
        }
        if coords.isEmpty {
            coords.append(CLLocationCoordinate2D(latitude: viewModel.stop.latitude, longitude: viewModel.stop.longitude))
        }
        let lats = coords.map(\.latitude)
        let lngs = coords.map(\.longitude)
        let minLat = lats.min() ?? viewModel.stop.latitude
        let maxLat = lats.max() ?? viewModel.stop.latitude
        let minLng = lngs.min() ?? viewModel.stop.longitude
        let maxLng = lngs.max() ?? viewModel.stop.longitude
        let latSpan = max(0.035, (maxLat - minLat) * 1.9)
        let lngSpan = max(0.035, (maxLng - minLng) * 1.6)
        // Offset center slightly south so pins sit comfortably in the upper half above the half-sheet
        let centerLat = (minLat + maxLat) / 2.0 - latSpan * 0.16
        let centerLng = (minLng + maxLng) / 2.0
        targetMapRegion = MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: centerLat, longitude: centerLng),
            span: MKCoordinateSpan(latitudeDelta: latSpan, longitudeDelta: lngSpan)
        )
        mapRegionRequestId += 1
    }

    private func focusCameraOn(lat: Double?, lng: Double?) {
        guard let lat, let lng else { return }
        let span = MKCoordinateSpan(latitudeDelta: 0.025, longitudeDelta: 0.025)
        targetMapRegion = MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: lat - 0.005, longitude: lng),
            span: span
        )
        mapRegionRequestId += 1
    }

    private func offsetYForDetent(_ detent: SheetDetent, totalHeight: CGFloat, sheetMaxH: CGFloat) -> CGFloat {
        switch detent {
        case .expanded: return 0
        case .half: return max(0, sheetMaxH - totalHeight * 0.47)
        case .collapsed: return max(0, sheetMaxH - 96)
        }
    }

    private func nearestDetentForOffset(_ offsetY: CGFloat, totalHeight: CGFloat, sheetMaxH: CGFloat) -> SheetDetent {
        let candidates: [(SheetDetent, CGFloat)] = [
            (.expanded, offsetYForDetent(.expanded, totalHeight: totalHeight, sheetMaxH: sheetMaxH)),
            (.half, offsetYForDetent(.half, totalHeight: totalHeight, sheetMaxH: sheetMaxH)),
            (.collapsed, offsetYForDetent(.collapsed, totalHeight: totalHeight, sheetMaxH: sheetMaxH))
        ]
        return candidates.min(by: { abs($0.1 - offsetY) < abs($1.1 - offsetY) })?.0 ?? .half
    }

    private func syncTodayGeofences() {
        guard let day = viewModel.currentDay else { return }
        DaySpotGeofenceManager.shared.onAutoVisited = { tripId, itemId in
            guard tripId == viewModel.trip.tripId else { return }
            Task {
                await viewModel.updateItemStatus(
                    itemId: itemId,
                    status: "VISITED",
                    visitSource: "AUTO_GEOFENCE",
                    appState: appState
                )
            }
        }
        DaySpotGeofenceManager.shared.syncTodaySpots(tripId: viewModel.trip.tripId, day: day)
        DaySpotGeofenceManager.shared.checkElapsedDwells()
    }

    private func poiTypeDisplayLabel(_ item: PlanItem) -> String {
        switch item.poiType?.uppercased() {
        case "CULTURE": return "人文"
        case "DISTRICT": return "街区"
        case "PARK": return "公园"
        case "FOOD_LANDMARK": return "美食"
        case "LANDMARK": return "地标"
        case "EXPERIENCE": return "体验"
        default: return item.type.uppercased() == "FOOD" ? "美食" : "景点"
        }
    }

    private func typeTone(_ type: String) -> AppTagTone {
        switch type.uppercased() {
        case "FOOD": return .orange
        default: return .primary
        }
    }
}

// MARK: - Optional Start Point Picker Sheet

private struct StartPointPickerSheet: View {
    @Environment(\.dismiss) private var dismiss
    let cityName: String
    let currentStartPoint: CityStartPoint?
    let onSave: (String?, Double?, Double?) -> Void

    @State private var query: String = ""
    @State private var results: [MKMapItem] = []
    @State private var isSearching = false
    @State private var locationManager = LocationManager()

    var body: some View {
        NavigationStack {
            List {
                if let sp = currentStartPoint {
                    Section("当前出发点") {
                        HStack {
                            Label(sp.name, systemImage: "house.fill")
                                .foregroundStyle(AppColor.primary)
                            Spacer()
                            Button("清除", role: .destructive) {
                                onSave(nil, nil, nil)
                                dismiss()
                            }
                            .font(AppFont.labelMd)
                        }
                    }
                }

                Section {
                    Button {
                        locationManager.requestSingleLocation()
                        Task {
                            if locationManager.currentLocation == nil {
                                try? await Task.sleep(nanoseconds: 450_000_000)
                            }
                            if let loc = locationManager.currentLocation {
                                onSave("当前位置", loc.coordinate.latitude, loc.coordinate.longitude)
                                dismiss()
                            }
                        }
                    } label: {
                        Label("使用当前位置作为出发点", systemImage: "location.fill")
                            .foregroundStyle(AppColor.primary)
                    }
                }

                Section("搜索出发地点") {
                    HStack {
                        Image(systemName: "magnifyingglass").foregroundStyle(AppColor.textSecondary)
                        TextField("搜索\(cityName)任意出发地点", text: $query)
                            .onSubmit { searchLocations() }
                    }
                    if isSearching {
                        ProgressView()
                    } else {
                        ForEach(results, id: \.self) { item in
                            Button {
                                let name = item.name ?? query
                                let coord = item.placemark.coordinate
                                onSave(name, coord.latitude, coord.longitude)
                                dismiss()
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(item.name ?? "")
                                        .font(AppFont.labelLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                    if let sub = item.placemark.title {
                                        Text(sub)
                                            .font(AppFont.caption)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .lineLimit(1)
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("设置出发点")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func searchLocations() {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return }
        isSearching = true
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = "\(cityName) \(q)"
        MKLocalSearch(request: req).start { resp, _ in
            isSearching = false
            results = resp?.mapItems ?? []
        }
    }
}

// MARK: - PlanItem Action Sheet (Clean Undo / Reorder / Swap)

private struct PlanItemActionSheet: View {
    @Environment(\.dismiss) private var dismiss
    let item: PlanItem
    let isFirst: Bool
    let isLast: Bool
    let canPostpone: Bool
    let onUpdateStatus: (String) -> Void
    let onToggleLock: () -> Void
    let onSwap: () -> Void
    let onPostpone: () -> Void
    let onMoveUp: () -> Void
    let onMoveDown: () -> Void
    let onFeedback: () -> Void
    let onDelete: () -> Void

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Text("行程项操作")
                    .font(AppFont.navTitle)
                    .foregroundStyle(AppColor.textPrimary)
                HStack {
                    Spacer()
                    Button { dismiss() } label: {
                        Image(systemName: "xmark")
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textSecondary)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, AppSpacing.lg)
            .padding(.top, AppSpacing.lg)
            .padding(.bottom, AppSpacing.sm)

            ScrollView(showsIndicators: false) {
                VStack(spacing: 0) {
                    let st = item.normalizedStatus
                    if st != "VISITED" {
                        actionRow(icon: "checkmark.circle", title: "标记已去过", showChevron: false) {
                            onUpdateStatus("VISITED")
                        }
                        Divider().padding(.leading, 52)
                    }
                    if st != "PENDING" {
                        actionRow(icon: "arrow.uturn.backward.circle", title: "恢复待游玩", showChevron: false) {
                            onUpdateStatus("PENDING")
                        }
                        Divider().padding(.leading, 52)
                    }
                    if st != "SKIPPED" {
                        actionRow(icon: "forward.circle", title: "标记已跳过", showChevron: false) {
                            onUpdateStatus("SKIPPED")
                        }
                        Divider().padding(.leading, 52)
                    }
                    actionRow(icon: item.locked ? "lock.open" : "lock", title: item.locked ? "解锁此行程" : "锁定此行程", showChevron: false, action: onToggleLock)
                    Divider().padding(.leading, 52)
                    actionRow(icon: "arrow.triangle.2.circlepath", title: "替换地点 / 雨天备选", action: onSwap)
                    if canPostpone {
                        Divider().padding(.leading, 52)
                        actionRow(icon: "calendar.badge.clock", title: "顺延到后续", action: onPostpone)
                    }
                    if !isFirst {
                        Divider().padding(.leading, 52)
                        actionRow(icon: "arrow.up", title: "上移一项", action: onMoveUp)
                    }
                    if !isLast {
                        Divider().padding(.leading, 52)
                        actionRow(icon: "arrow.down", title: "下移一项", action: onMoveDown)
                    }
                    Divider().padding(.leading, 52)
                    actionRow(icon: "flag", title: "信息纠错", action: onFeedback)
                    Divider().padding(.top, 4)
                    actionRow(icon: "trash", title: "移除景点", destructive: true, showChevron: false, action: onDelete)
                }
                .padding(.horizontal, AppSpacing.lg)
                .padding(.bottom, AppSpacing.lg)
            }
        }
        .background(AppColor.surfaceCard)
    }

    private func actionRow(icon: String, title: String, destructive: Bool = false, showChevron: Bool = true, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 14) {
                Image(systemName: icon)
                    .font(AppFont.headlineMd)
                    .foregroundStyle(destructive ? AppColor.error : AppColor.textPrimary)
                    .frame(width: 24)
                Text(title)
                    .font(AppFont.cardTitle)
                    .foregroundStyle(destructive ? AppColor.error : AppColor.textPrimary)
                Spacer()
                if showChevron {
                    Image(systemName: "chevron.right")
                        .font(AppFont.captionBold)
                        .foregroundStyle(AppColor.textTertiary)
                }
            }
            .frame(height: 52)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

// MARK: - Swap POI Sheet

private struct SwapPoiSheet: View {
    @Environment(\.dismiss) private var dismiss
    let cityName: String
    let currentTitle: String
    let apiClient: APIClient
    let onSwap: (String?, String?, String?, Double?, Double?, Bool) -> Void

    @State private var query: String = ""
    @State private var catalog: [CityCatalogSpot] = []
    @State private var isLoading = false

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        onSwap(nil, nil, nil, nil, nil, true)
                        dismiss()
                    } label: {
                        Label("换为室内/雨天备选（博物馆/室内地标）", systemImage: "cloud.rain.fill")
                            .foregroundStyle(AppColor.primary)
                    }
                }

                Section("替换为其他景点") {
                    TextField("搜索\(cityName)景点", text: $query)
                        .onChange(of: query) { _, val in
                            Task { await load(q: val) }
                        }
                    if isLoading {
                        ProgressView()
                    } else {
                        ForEach(catalog.filter { $0.title != currentTitle }.prefix(15)) { spot in
                            Button {
                                onSwap(spot.title, spot.category, spot.summary, spot.latitude, spot.longitude, false)
                                dismiss()
                            } label: {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(spot.title)
                                        .font(AppFont.labelLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Text("\(spot.durationLabel) · \(spot.summary ?? "")")
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .lineLimit(1)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("替换地点")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
            }
            .task { await load(q: nil) }
        }
    }

    private func load(q: String?) async {
        isLoading = true
        defer { isLoading = false }
        catalog = (try? await apiClient.fetchCityCatalog(cityName: cityName, query: q, limit: 25)) ?? []
    }
}
