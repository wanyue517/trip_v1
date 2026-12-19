import MapKit
import SwiftUI

public struct CityGuideView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    @State private var viewModel: CityGuideViewModel
    @State private var showAddSheet = false
    @State private var showHotelSheet = false
    @State private var showBookingImportSheet = false
    @State private var showShareGuideSheet = false
    @State private var showMomentComposer = false
    @State private var momentsRefreshToken = 0
    @State private var actionSheetItem: (item: PlanItem, isFirst: Bool, isLast: Bool)?
    @State private var swapTargetItem: PlanItem?
    @State private var feedbackItem: PlanItem?
    @State private var feedbackType: String = "HOURS_WRONG"
    @State private var feedbackDetail: String = ""
    @State private var cameraPosition: MapCameraPosition = .automatic

    public init(trip: TripDetail, stop: CityStopItem) {
        _viewModel = State(initialValue: CityGuideViewModel(trip: trip, stop: stop))
    }

    private var paceLabel: String {
        switch viewModel.selectedPace {
        case "RELAXED": return "轻松"
        case "INTENSIVE": return "充实"
        default: return "适中"
        }
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: viewModel.stop.primaryTitle, onBack: { dismiss() }) {
                    Menu {
                        Section("行程节奏") {
                            ForEach([("RELAXED", "轻松"), ("MODERATE", "适中"), ("INTENSIVE", "充实")], id: \.0) { code, label in
                                Button {
                                    Task { await viewModel.regenerate(pace: code, appState: appState) }
                                } label: {
                                    Label(label, systemImage: viewModel.selectedPace == code ? "checkmark" : "slider.horizontal.3")
                                }
                            }
                        }
                        Button {
                            showShareGuideSheet = true
                        } label: {
                            Label("分享城市攻略", systemImage: "square.and.arrow.up")
                        }
                        Button {
                            showAddSheet = true
                        } label: {
                            Label("添加行程项", systemImage: "plus.circle")
                        }
                        Button {
                            showBookingImportSheet = true
                        } label: {
                            Label("导入车票/酒店", systemImage: "doc.viewfinder")
                        }
                        Button {
                            showHotelSheet = true
                        } label: {
                            Label("我的酒店", systemImage: "bed.double")
                        }
                        Button {
                            Task { await viewModel.regenerate(pace: viewModel.selectedPace, appState: appState) }
                        } label: {
                            Label("重新生成攻略", systemImage: "sparkles")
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
                        headerCard

                        if let error = viewModel.errorMessage {
                            HStack(spacing: 8) {
                                Image(systemName: "info.circle.fill")
                                    .foregroundStyle(AppColor.warning)
                                Text(error)
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.warning)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(AppColor.warningContainer)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        if viewModel.isLoading {
                            AppCard {
                                HStack(spacing: 12) {
                                    ProgressView()
                                    Text("正在生成 \(viewModel.stop.displayName) 每日攻略…")
                                        .font(AppFont.bodyMd)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                .frame(maxWidth: .infinity, alignment: .center)
                                .padding(.vertical, 24)
                            }
                        } else if let guide = viewModel.guide {
                            daySwitcher(days: guide.days)
                            if let day = viewModel.currentDay {
                                dayMapPreview(day: day)
                                timelineSection(day: day)
                            }
                            CityMomentsSection(
                                cityName: viewModel.stop.primaryTitle,
                                refreshToken: momentsRefreshToken
                            )
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.xs)
                    .padding(.bottom, 96)
                }
            }

            // Bottom-Right Floating '+' Moment Composer FAB & Compact Pending Confirmation Overlay
            VStack(spacing: 10) {
                Spacer()
                HStack {
                    Spacer()
                    Button {
                        showMomentComposer = true
                    } label: {
                        Image(systemName: "plus")
                            .font(.system(size: 22, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(width: 52, height: 52)
                            .background(AppColor.primary)
                            .clipShape(Circle())
                            .shadow(color: AppColor.primary.opacity(0.35), radius: 10, x: 0, y: 5)
                    }
                    .buttonStyle(.plain)
                    .padding(.trailing, 20)
                }

                if let promptCtx = viewModel.computePendingPrompt(),
                   !viewModel.isPromptDismissed(windowKey: promptCtx.windowKey) {
                    compactPendingOverlay(ctx: promptCtx)
                        .padding(.horizontal, 14)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .padding(.bottom, 16)
            .animation(.easeOut(duration: 0.22), value: viewModel.guide?.days.count)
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
            let pois = (viewModel.guide?.days ?? [])
                .flatMap(\.items)
                .filter { !isLockedTransitHub($0) && !isHotelTimelineItem($0) }
                .map(\.title)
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
        .toolbar(.hidden, for: .navigationBar)
        .task {
            await viewModel.loadIfNeeded(appState: appState)
            syncTodayGeofences()
        }
        .onChange(of: viewModel.selectedDayIndex) { _, _ in
            syncTodayGeofences()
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
                        Task { await viewModel.updateItemStatus(itemId: id, status: newStatus, appState: appState) }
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
                        Task { await viewModel.postponeItem(itemId: id, appState: appState) }
                    },
                    onMoveUp: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task { await viewModel.moveItem(itemId: id, direction: -1, appState: appState) }
                    },
                    onMoveDown: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task { await viewModel.moveItem(itemId: id, direction: 1, appState: appState) }
                    },
                    onFeedback: {
                        let target = ctx.item
                        actionSheetItem = nil
                        feedbackItem = target
                    },
                    onDelete: {
                        let id = ctx.item.itemId
                        actionSheetItem = nil
                        Task { await viewModel.deleteItem(itemId: id, appState: appState) }
                    }
                )
                .compactFormSheet(height: 440, expandable: false)
            }
        }
        .sheet(isPresented: $showAddSheet) {
            AddPlanItemSheet(
                cityName: viewModel.stop.parentCityName ?? viewModel.stop.primaryTitle,
                apiClient: appState.apiClient,
                existingDayTitles: viewModel.currentDayExistingSpotTitles,
                otherDayTitleMap: viewModel.otherDaysExistingSpotMap
            ) { title, type, startsAt, durationMin, notes, lat, lng in
                Task {
                    await viewModel.addItem(
                        title: title,
                        type: type,
                        startsAt: startsAt,
                        durationMin: durationMin,
                        notes: notes,
                        latitude: lat,
                        longitude: lng,
                        appState: appState
                    )
                }
            }
            .presentationDetents([.large])
        }
        .sheet(isPresented: $showBookingImportSheet) {
            BookingImportView(trip: viewModel.trip) {
                Task { await viewModel.regenerate(pace: viewModel.selectedPace, appState: appState) }
            }
        }
        .sheet(isPresented: $showHotelSheet) {
            SetCustomHotelSheet(cityName: viewModel.stop.displayName) { name, lat, lng in
                Task { await viewModel.setCustomHotel(name: name, lat: lat, lng: lng, appState: appState) }
            }
            .presentationDetents([.large])
        }
        .sheet(item: $swapTargetItem) { item in
            SwapPoiSheet(
                cityName: viewModel.stop.displayName,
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
            .compactFormSheet(height: 300, expandable: false)
        }
    }

    private var headerCard: some View {
        ZStack(alignment: .bottomLeading) {
            TravelIllustrationView(
                scene: TravelIllustrationScene.resolveForCity(viewModel.stop.displayName),
                remoteURL: viewModel.stop.coverImageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
                .frame(height: 148)
                .frame(maxWidth: .infinity)
                .clipped()

            LinearGradient(
                stops: [
                    .init(color: Color(hex: 0x1E3A5F).opacity(0.84), location: 0.0),
                    .init(color: Color(hex: 0x1E3A5F).opacity(0.42), location: 0.58),
                    .init(color: .clear, location: 1.0)
                ],
                startPoint: .leading,
                endPoint: .trailing
            )

            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .firstTextBaseline, spacing: 8) {
                    Text(viewModel.stop.primaryTitle)
                        .font(AppFont.hero)
                        .foregroundStyle(.white)
                    if let cityLabel = viewModel.stop.anchorCityLabel {
                        Text(cityLabel)
                            .font(AppFont.bodySm)
                            .foregroundStyle(Color.white.opacity(0.88))
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(Color.white.opacity(0.18))
                            .clipShape(Capsule())
                    }
                }

                if let highlights = viewModel.stop.highlights, !highlights.isEmpty {
                    Text(highlights.prefix(3).joined(separator: " · "))
                        .font(AppFont.bodySm)
                        .foregroundStyle(Color.white.opacity(0.9))
                        .lineLimit(1)
                }

                HStack(spacing: 8) {
                    Label("停留\(max(1, viewModel.stop.stayNights))天", systemImage: "calendar")
                        .font(AppFont.captionBold)
                        .foregroundStyle(AppColor.onSecondaryContainer)
                        .padding(.horizontal, 11)
                        .padding(.vertical, 6)
                        .background(Color.white.opacity(0.92))
                        .clipShape(Capsule())

                    Menu {
                        ForEach([("RELAXED", "轻松"), ("MODERATE", "适中"), ("INTENSIVE", "充实")], id: \.0) { code, label in
                            Button(label) {
                                Task { await viewModel.regenerate(pace: code, appState: appState) }
                            }
                        }
                    } label: {
                        Label(paceLabel, systemImage: "chart.bar.fill")
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.onPrimaryContainer)
                            .padding(.horizontal, 11)
                            .padding(.vertical, 6)
                            .background(Color.white.opacity(0.92))
                            .clipShape(Capsule())
                    }
                }
                .padding(.top, 2)
            }
            .padding(AppSpacing.lg)
        }
        .frame(height: 148)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 5)
    }

    private func daySwitcher(days: [DayPlan]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 0) {
                ForEach(Array(days.enumerated()), id: \.element.id) { idx, day in
                    let active = viewModel.selectedDayIndex == idx
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            viewModel.selectedDayIndex = idx
                        }
                    } label: {
                        VStack(spacing: 8) {
                            Text("第\(day.dayIndex)天")
                                .font(active ? AppFont.titleLg : AppFont.bodyLg)
                                .foregroundStyle(active ? AppColor.emeraldAction : AppColor.textSecondary)
                                .padding(.horizontal, 24)
                                .padding(.top, 12)

                            Capsule()
                                .fill(active ? AppColor.emeraldAction : .clear)
                                .frame(width: 54, height: 3.5)
                        }
                        .frame(minWidth: days.count <= 2 ? 160 : 108)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 3)
    }

    private func dayMapPreview(day: DayPlan) -> some View {
        let mappableItems = day.items.filter { $0.latitude != nil && $0.longitude != nil }
        let stops: [UnifiedMapStop] = mappableItems.enumerated().map { idx, item in
            UnifiedMapStop(
                id: item.id,
                index: idx + 1,
                title: item.title,
                subtitle: item.type == "HOTEL" ? "住宿" : nil,
                latitude: item.latitude ?? 0,
                longitude: item.longitude ?? 0,
                isHighlighted: item.type == "HOTEL" || item.type == "FOOD"
            )
        }
        var segments: [UnifiedMapSegment] = []
        if mappableItems.count >= 2 {
            for i in 0..<(mappableItems.count - 1) {
                let a = mappableItems[i]
                let b = mappableItems[i + 1]
                if let lat1 = a.latitude, let lon1 = a.longitude, let lat2 = b.latitude, let lon2 = b.longitude {
                    segments.append(UnifiedMapSegment(
                        id: "\(a.id)-\(b.id)",
                        mode: "DRIVE",
                        start: CLLocationCoordinate2D(latitude: lat1, longitude: lon1),
                        end: CLLocationCoordinate2D(latitude: lat2, longitude: lon2)
                    ))
                }
            }
        }
        return UnifiedRouteMapView(
            stops: stops,
            segments: segments,
            height: 185,
            interactive: true,
            allowExpand: true,
            fullScreenTitle: "\(viewModel.stop.primaryTitle) · 第\(day.dayIndex)天地图"
        )
    }

    private func timelineSection(day: DayPlan) -> some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text(day.summary)
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button {
                    showAddSheet = true
                } label: {
                    Label("添加行程项", systemImage: "plus.circle.fill")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.primary)
                }
                .buttonStyle(.plain)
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

            let routeItems = day.items.filter { $0.type.uppercased() != "FOOD" }
            VStack(spacing: 0) {
                ForEach(Array(routeItems.enumerated()), id: \.element.id) { idx, item in
                    let nodeStyle: RouteNodeStyle = item.type == "REST" ? .rest : .spot
                    RouteTimelineRow(style: nodeStyle, isFirst: idx == 0, isLast: idx == routeItems.count - 1) {
                        planItemCard(item: item, isFirst: idx == 0, isLast: idx == routeItems.count - 1)
                    }
                }
            }
        }
    }

    private func isLockedTransitHub(_ item: PlanItem) -> Bool {
        let upper = item.type.uppercased()
        if upper == "TRANSIT" { return true }
        let t = item.title
        let mentionsHub = t.contains("站") || t.contains("机场") || t.contains("枢纽")
        return mentionsHub && (t.hasPrefix("抵达") || t.hasPrefix("到达") || t.hasPrefix("离开") || t.hasPrefix("前往") || t.contains("返程") || t.contains("离城"))
    }

    private func isHotelTimelineItem(_ item: PlanItem) -> Bool {
        let upper = item.type.uppercased()
        if upper == "HOTEL" { return true }
        let t = item.title
        return t.contains("酒店") || t.contains("入住") || t.contains("放行李") || t.contains("住宿")
    }

    private func planItemCard(item: PlanItem, isFirst: Bool, isLast: Bool) -> some View {
        let lockedHub = isLockedTransitHub(item)
        let hotelCard = isHotelTimelineItem(item)
        let itemStatus = item.normalizedStatus
        let isVisited = itemStatus == "VISITED"
        let isSkipped = itemStatus == "SKIPPED"
        let isPostponed = itemStatus == "POSTPONED"
        let isDoneTrace = isVisited || isSkipped || isPostponed
        let showExactClock = lockedHub || hotelCard
        let thumbScene = TravelIllustrationScene.resolveForPlanItem(
            type: item.type,
            title: item.title,
            cityName: viewModel.stop.displayName
        )
        return AppCard(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .center, spacing: 6) {
                    if showExactClock {
                        Text(item.startsAt ?? "待定")
                            .font(AppFont.monoMd)
                            .foregroundStyle(AppColor.primary)
                    } else {
                        Text(item.timePeriodLabel)
                            .font(AppFont.captionBold)
                            .foregroundStyle(isDoneTrace ? AppColor.textTertiary : AppColor.primary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background((isDoneTrace ? AppColor.borderSubtle : AppColor.primaryContainer).opacity(0.75))
                            .clipShape(Capsule())
                    }
                    AppTag(poiTypeDisplayLabel(item), tone: typeTone(item.type))
                    if isVisited {
                        AppTag("已去过", icon: "checkmark.circle.fill", tone: .success)
                    } else if isSkipped {
                        AppTag("已跳过", icon: "forward.fill", tone: .neutral)
                    } else if isPostponed {
                        let dst = item.postponedToDay.map { "D\($0)" } ?? "次日"
                        AppTag("已顺延 · \(dst)", icon: "arrow.uturn.right", tone: .secondary)
                    } else if item.locked || lockedHub {
                        AppTag("已锁定", icon: "lock.fill", tone: .warning)
                    }
                    Spacer()
                    Text(showExactClock ? "\(item.durationMin)分钟" : item.durationLabel)
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textTertiary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }

                if let badges = item.tags, !badges.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 6) {
                            ForEach(badges.prefix(4)) { badge in
                                AppTag(badge.label, tone: badgeTone(badge))
                            }
                        }
                    }
                }

                // V2.1 S21: Left info + Right 88×65 thumbnail for SPOT/FOOD (nil for HOTEL/TRANSPORT)
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 4) {
                        Text("\(item.seq). \(item.title)")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(isDoneTrace ? AppColor.textSecondary : AppColor.textPrimary)
                            .strikethrough(isVisited, color: AppColor.textTertiary)

                        if let notes = item.notes, !notes.isEmpty {
                            Text(notes)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(2)
                        }

                        if let status = item.openHoursStatus, !status.isEmpty {
                            Text("\(item.ticketInfo ?? "") · \(status)")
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
                            .frame(width: 88, height: 65)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    }
                }

                // V2.1 S21: Browse mode shows ONLY 导航 + 更多 (editing separated into Menu)
                HStack(spacing: 10) {
                    if let lat = item.latitude, let lon = item.longitude {
                        NavigationLink {
                            InAppNavigationView(
                                destinationName: item.title,
                                destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                                subtitle: viewModel.stop.displayName
                            )
                        } label: {
                            Label("导航", systemImage: "location.north.line.fill")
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

                    Spacer()

                    if hotelCard {
                        Button {
                            showHotelSheet = true
                        } label: {
                            Label("我的酒店", systemImage: "bed.double")
                                .font(AppFont.captionBold)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 11)
                                .frame(height: 32)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    if !lockedHub {
                        Button {
                            actionSheetItem = (item, isFirst, isLast)
                        } label: {
                            HStack(spacing: 3) {
                                Text("更多")
                                    .font(AppFont.captionBold)
                                Image(systemName: "chevron.right")
                                    .font(AppFont.micro)
                            }
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.textSecondary)
                            .padding(.horizontal, 12)
                            .frame(height: 32)
                            .background(AppColor.bgSoft)
                            .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .opacity(isDoneTrace ? 0.62 : 1.0)
    }

    // MARK: - Compact Bottom Confirmation Floating Bar / Sheet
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
        .background(AppColor.surfaceCard.opacity(0.92))
        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .stroke(AppColor.borderSubtle.opacity(0.9), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.12), radius: 14, x: 0, y: 6)
    }

    @ViewBuilder
    private func pendingActionButtons(item: PlanItem, canPostpone: Bool) -> some View {
        HStack(spacing: 5) {
            compactStatusPill(title: "已去", fg: AppColor.emeraldAction, bg: AppColor.emeraldAction.opacity(0.14)) {
                Task { await viewModel.updateItemStatus(itemId: item.itemId, status: "VISITED", appState: appState) }
            }
            if canPostpone {
                compactStatusPill(title: "顺延", fg: AppColor.primary, bg: AppColor.primaryContainer) {
                    Task { await viewModel.updateItemStatus(itemId: item.itemId, status: "POSTPONED", appState: appState) }
                }
            }
            compactStatusPill(title: "跳过", fg: AppColor.textSecondary, bg: AppColor.borderSubtle.opacity(0.75)) {
                Task { await viewModel.updateItemStatus(itemId: item.itemId, status: "SKIPPED", appState: appState) }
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

    private func hotelZonesSection(zones: [HotelZone]) -> some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            Text("住宿片区建议")
                .font(AppFont.titleLg)
                .foregroundStyle(AppColor.textPrimary)

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 12) {
                    ForEach(zones) { zone in
                        AppCard(padding: 14, style: .standard) {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack {
                                    Text(zone.zoneName)
                                        .font(AppFont.labelLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                        .lineLimit(1)
                                    Spacer()
                                    if zone.recommended {
                                        AppTag("推荐", tone: .success)
                                    }
                                }
                                Text(zone.reason)
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                                    .lineLimit(2)
                                Spacer(minLength: 4)
                                HStack {
                                    Label(zone.transitConvenience, systemImage: "tram.fill")
                                        .font(AppFont.labelSm)
                                        .foregroundStyle(AppColor.textTertiary)
                                        .lineLimit(1)
                                    Spacer()
                                    Text(zone.priceRange)
                                        .font(AppFont.labelSm)
                                        .foregroundStyle(AppColor.primary)
                                }
                            }
                            .frame(width: 240, alignment: .leading)
                        }
                    }
                }
            }
            Button {
                showHotelSheet = true
            } label: {
                AppCard(padding: 15, cornerRadius: AppRadius.xl, style: .standard) {
                    HStack(spacing: 8) {
                        Spacer()
                        Image(systemName: "bed.double")
                            .font(AppFont.headlineMd)
                            .foregroundStyle(AppColor.primary)
                        Text("我的酒店")
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                    }
                }
            }
            .buttonStyle(.plain)
        }
    }

    private func poiTypeDisplayLabel(_ item: PlanItem) -> String {
        if let poiType = item.poiType?.uppercased(), !poiType.isEmpty {
            switch poiType {
            case "SCENIC": return "景区"
            case "CULTURE": return "展馆"
            case "LANDMARK": return "地标"
            case "PARK": return "公园"
            case "DISTRICT": return "街区"
            case "EXPERIENCE": return "体验"
            case "FOOD_LANDMARK": return "美食打卡"
            case "ANCHOR": return item.type.uppercased() == "HOTEL" ? "住宿" : "交通"
            default: break
            }
        }
        return typeLabel(item.type)
    }

    private func badgeTone(_ badge: PlanItemTagBadge) -> AppTagTone {
        if badge.polarity == "NEGATIVE_SOFT" || badge.polarity == "HARD_BLOCK" || badge.color == "rose" {
            return .warning
        }
        if badge.color == "emerald" {
            return .success
        }
        if badge.color == "amber" {
            return .warning
        }
        if badge.color == "sky" {
            return .primary
        }
        return .secondary
    }

    private func typeLabel(_ type: String) -> String {
        switch type.uppercased() {
        case "FOOD": return "餐饮"
        case "REST": return "休闲"
        case "HOTEL": return "住宿"
        default: return "景点"
        }
    }

    private func typeTone(_ type: String) -> AppTagTone {
        switch type.uppercased() {
        case "FOOD": return .warning
        case "REST": return .secondary
        case "HOTEL": return .lavender
        default: return .primary
        }
    }
}

private struct AddPlanCandidate: Identifiable, Hashable {
    let id: String
    let name: String
    let category: String
    let subtitle: String
    let imageUrl: String?
    let durationMin: Int?
    let latitude: Double?
    let longitude: Double?
    let sourceTag: String
}

private struct AddPlanItemSheet: View {
    @Environment(\.dismiss) private var dismiss
    let cityName: String
    let apiClient: APIClient
    let existingDayTitles: Set<String>
    let otherDayTitleMap: [String: Int]
    let onSave: (String, String, String, Int, String?, Double?, Double?) -> Void

    @State private var searchQuery: String = ""
    @State private var cityLandmarks: [CityLandmarkItem] = []
    @State private var searchResults: [AddPlanCandidate] = []
    @State private var isLoadingLandmarks: Bool = true
    @State private var isSearching: Bool = false
    @State private var searchTask: Task<Void, Never>?

    @State private var selectedCandidateId: String?
    @State private var title: String = ""
    @State private var type: String = "SPOT"
    @State private var startsAt: String = "15:30"
    @State private var durationMin: Int = 90
    @State private var notes: String = ""
    @State private var selectedLat: Double?
    @State private var selectedLng: Double?

    private var isTitleDuplicate: Bool {
        let norm = CityGuideViewModel.normalizeSpotTitle(title)
        return !norm.isEmpty && existingDayTitles.contains(norm)
    }

    private var displayedCandidates: [AddPlanCandidate] {
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty {
            return cityLandmarks.map { landmarkToCandidate($0) }
        }
        return searchResults
    }

    var body: some View {
        NavigationStack {
            Form {
                searchSection
                detailsSection
            }
            .navigationTitle("添加行程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("添加") {
                        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !trimmed.isEmpty, !isTitleDuplicate else { return }
                        onSave(trimmed, type, startsAt, durationMin, notes.isEmpty ? nil : notes, selectedLat, selectedLng)
                        dismiss()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || isTitleDuplicate)
                }
            }
            .task {
                defer { isLoadingLandmarks = false }
                if let list = try? await apiClient.fetchCityLandmarks(cityName: cityName) {
                    cityLandmarks = list
                }
            }
            .onChange(of: searchQuery) { _, _ in
                triggerSearch(immediate: false)
            }
            .onDisappear {
                searchTask?.cancel()
            }
        }
    }

    @ViewBuilder
    private var searchSection: some View {
        let trimmedQuery = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        Section("搜索景区 / 地点") {
            HStack(spacing: 8) {
                Image(systemName: "magnifyingglass")
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textSecondary)
                TextField("搜索\(cityName)景区、美食或地点", text: $searchQuery)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
                    .onSubmit { triggerSearch(immediate: true) }
                if !searchQuery.isEmpty {
                    Button {
                        searchQuery = ""
                        searchResults = []
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .foregroundStyle(AppColor.textTertiary)
                    }
                    .buttonStyle(.plain)
                }
            }

            if (trimmedQuery.isEmpty && isLoadingLandmarks) || isSearching {
                HStack(spacing: 8) {
                    ProgressView()
                    Text("搜索中...")
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                }
                .frame(maxWidth: .infinity, alignment: .center)
                .padding(.vertical, 6)
            } else if displayedCandidates.isEmpty {
                if !trimmedQuery.isEmpty {
                    Button {
                        title = trimmedQuery
                        selectedCandidateId = nil
                        selectedLat = nil
                        selectedLng = nil
                    } label: {
                        Label("使用「\(trimmedQuery)」", systemImage: "plus.circle")
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.primary)
                    }
                } else {
                    Text("暂无推荐景区")
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textTertiary)
                }
            } else {
                ForEach(Array(displayedCandidates.prefix(6))) { candidate in
                    candidateRow(candidate)
                }
            }
        }
    }

    @ViewBuilder
    private func candidateRow(_ candidate: AddPlanCandidate) -> some View {
        let normName = CityGuideViewModel.normalizeSpotTitle(candidate.name)
        let alreadyInDay = existingDayTitles.contains(normName)
        let otherDayIndex = otherDayTitleMap[normName]
        let isSelected = selectedCandidateId == candidate.id
        let scene = TravelIllustrationScene.resolveForPlanItem(
            type: candidate.category,
            title: candidate.name,
            cityName: cityName
        ) ?? .journey
        let remoteURL = candidate.imageUrl.flatMap { apiClient.absoluteMediaURL($0) }

        Button {
            guard !alreadyInDay else { return }
            applyCandidate(candidate)
        } label: {
            HStack(spacing: 10) {
                TravelIllustrationView(scene: scene, remoteURL: remoteURL)
                    .frame(width: 52, height: 44)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                    .opacity(alreadyInDay ? 0.55 : 1.0)

                VStack(alignment: .leading, spacing: 3) {
                    HStack(spacing: 6) {
                        Text(candidate.name)
                            .font(AppFont.labelLg)
                            .foregroundStyle(alreadyInDay ? AppColor.textTertiary : AppColor.textPrimary)
                            .lineLimit(1)
                        if alreadyInDay {
                            Text("已添加")
                                .font(AppFont.micro)
                                .foregroundStyle(AppColor.textSecondary)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(AppColor.borderSubtle.opacity(0.7))
                                .clipShape(Capsule())
                        } else if let dIdx = otherDayIndex {
                            Text("第\(dIdx)天")
                                .font(AppFont.micro)
                                .foregroundStyle(AppColor.orange)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(AppColor.orangeContainer)
                                .clipShape(Capsule())
                        } else if !candidate.sourceTag.isEmpty {
                            Text(candidate.sourceTag)
                                .font(AppFont.micro)
                                .foregroundStyle(AppColor.onPrimaryContainer)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                        }
                    }
                    if !candidate.subtitle.isEmpty {
                        Text(candidate.subtitle)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }
                }
                Spacer(minLength: 4)
                Image(systemName: alreadyInDay ? "checkmark.circle.fill" : (isSelected ? "checkmark.circle.fill" : "plus.circle"))
                    .font(.system(size: 18))
                    .foregroundStyle(alreadyInDay ? AppColor.textTertiary : (isSelected ? AppColor.primary : AppColor.textTertiary))
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(alreadyInDay)
    }

    @ViewBuilder
    private var detailsSection: some View {
        Section("行程项信息") {
            HStack(spacing: 8) {
                TextField("地点名称", text: $title)
                    .onChange(of: title) { _, newValue in
                        if let id = selectedCandidateId,
                           let match = displayedCandidates.first(where: { $0.id == id }),
                           match.name != newValue {
                            selectedCandidateId = nil
                            selectedLat = nil
                            selectedLng = nil
                        }
                    }
                if isTitleDuplicate {
                    Text("已添加")
                        .font(AppFont.micro)
                        .foregroundStyle(AppColor.error)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3)
                        .background(AppColor.error.opacity(0.12))
                        .clipShape(Capsule())
                }
            }
            Picker("类型", selection: $type) {
                Text("景点").tag("SPOT")
                Text("餐饮").tag("FOOD")
                Text("休闲").tag("REST")
            }
            .pickerStyle(.segmented)
            TextField("开始时间（如 15:30）", text: $startsAt)
            Stepper("预计时长：\(durationMin) 分钟", value: $durationMin, in: 30...300, step: 30)
            TextField("备注（可选）", text: $notes)
        }
    }

    private func landmarkToCandidate(_ item: CityLandmarkItem) -> AddPlanCandidate {
        let subtitle = [item.ticketInfo, item.summary].filter { !$0.isEmpty }.joined(separator: " · ")
        let tag: String
        switch item.category.uppercased() {
        case "FOOD": tag = "美食"
        case "REST": tag = "休闲"
        default: tag = "景区"
        }
        return AddPlanCandidate(
            id: "lm_\(item.landmarkId)",
            name: item.name,
            category: item.category,
            subtitle: subtitle,
            imageUrl: item.imageUrl,
            durationMin: item.durationMin > 0 ? item.durationMin : nil,
            latitude: item.latitude,
            longitude: item.longitude,
            sourceTag: tag
        )
    }

    private func mapCategoryToItemType(_ raw: String?) -> String {
        let upper = (raw ?? "").uppercased()
        if upper.contains("FOOD") || upper.contains("餐饮") || upper.contains("美食") {
            return "FOOD"
        }
        if upper.contains("REST") || upper.contains("休闲") || upper.contains("茶") || upper.contains("咖啡") {
            return "REST"
        }
        return "SPOT"
    }

    private func applyCandidate(_ candidate: AddPlanCandidate) {
        selectedCandidateId = candidate.id
        title = candidate.name
        type = mapCategoryToItemType(candidate.category)
        selectedLat = candidate.latitude
        selectedLng = candidate.longitude
        if let mins = candidate.durationMin, mins > 0 {
            let rounded = max(30, min(300, ((mins + 15) / 30) * 30))
            durationMin = rounded
        }
        if notes.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty, !candidate.subtitle.isEmpty {
            notes = candidate.subtitle
        }
    }

    private func triggerSearch(immediate: Bool) {
        searchTask?.cancel()
        let q = searchQuery.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else {
            searchResults = []
            isSearching = false
            return
        }

        // Instant local filter from city landmarks while remote search runs
        let localHits = cityLandmarks
            .filter {
                $0.name.localizedCaseInsensitiveContains(q)
                    || $0.summary.localizedCaseInsensitiveContains(q)
                    || $0.category.localizedCaseInsensitiveContains(q)
            }
            .map { landmarkToCandidate($0) }
        searchResults = localHits

        searchTask = Task {
            if !immediate {
                try? await Task.sleep(nanoseconds: 280_000_000)
            }
            guard !Task.isCancelled else { return }
            isSearching = true
            defer { isSearching = false }

            var merged: [AddPlanCandidate] = localHits
            var seenNames = Set(localHits.map { $0.name.lowercased() })

            if let unified = try? await apiClient.unifiedSearchPlaces(query: q, limit: 12), !Task.isCancelled {
                let normalizedCity = cityName.replacingOccurrences(of: "市", with: "")
                let sortedPois = unified.pois.sorted { a, b in
                    let aMatch = a.cityName.contains(normalizedCity) || normalizedCity.contains(a.cityName)
                    let bMatch = b.cityName.contains(normalizedCity) || normalizedCity.contains(b.cityName)
                    if aMatch != bMatch { return aMatch }
                    return false
                }
                for poi in sortedPois {
                    let key = poi.title.lowercased()
                    guard !seenNames.contains(key) else { continue }
                    seenNames.insert(key)
                    let cat = poi.category ?? poi.poiType ?? "SPOT"
                    let sub = [poi.cityName, poi.poiType].compactMap { $0 }.filter { !$0.isEmpty }.joined(separator: " · ")
                    merged.append(
                        AddPlanCandidate(
                            id: "poi_\(poi.poiId)",
                            name: poi.title,
                            category: cat,
                            subtitle: sub,
                            imageUrl: nil,
                            durationMin: nil,
                            latitude: poi.latitude,
                            longitude: poi.longitude,
                            sourceTag: poi.cityName.contains(normalizedCity) ? "本城" : poi.cityName
                        )
                    )
                }
            }

            if merged.count < 4, !Task.isCancelled {
                let req = MKLocalSearch.Request()
                req.naturalLanguageQuery = "\(cityName) \(q)"
                if let resp = try? await MKLocalSearch(request: req).start(), !Task.isCancelled {
                    for (idx, item) in resp.mapItems.prefix(6).enumerated() {
                        guard let name = item.name, !name.isEmpty else { continue }
                        let key = name.lowercased()
                        guard !seenNames.contains(key) else { continue }
                        seenNames.insert(key)
                        let coord = item.placemark.coordinate
                        merged.append(
                            AddPlanCandidate(
                                id: "mk_\(idx)_\(name)",
                                name: name,
                                category: "SPOT",
                                subtitle: item.placemark.title ?? cityName,
                                imageUrl: nil,
                                durationMin: nil,
                                latitude: coord.latitude,
                                longitude: coord.longitude,
                                sourceTag: "地图"
                            )
                        )
                    }
                }
            }

            if !Task.isCancelled {
                searchResults = merged
            }
        }
    }
}

/// Clean bottom action sheet matching `12_行程项操作_抽屉.png`.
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
                    if item.type != "HOTEL" {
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
                    }
                    actionRow(icon: item.locked ? "lock.open" : "lock", title: item.locked ? "解锁此行程" : "锁定此行程", showChevron: false, action: onToggleLock)
                    if item.type != "HOTEL" {
                        Divider().padding(.leading, 52)
                        actionRow(icon: "arrow.triangle.2.circlepath", title: "替换地点 / 雨天备选", action: onSwap)
                        if canPostpone {
                            Divider().padding(.leading, 52)
                            actionRow(icon: "calendar.badge.clock", title: "顺延到明天", action: onPostpone)
                        }
                    }
                    if !isFirst && !item.locked {
                        Divider().padding(.leading, 52)
                        actionRow(icon: "arrow.up", title: "上移一项", action: onMoveUp)
                    }
                    if !isLast && !item.locked {
                        Divider().padding(.leading, 52)
                        actionRow(icon: "arrow.down", title: "下移一项", action: onMoveDown)
                    }
                    Divider().padding(.leading, 52)
                    actionRow(icon: "flag", title: "信息纠错", action: onFeedback)
                    if !item.locked {
                        Divider().padding(.top, 4)
                        actionRow(icon: "trash", title: "移除行程项", destructive: true, showChevron: false, action: onDelete)
                    }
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
            .frame(height: 54)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}

/// Refactored My Hotel search & picker screen matching `13_我的酒店.png`.
private struct SetCustomHotelSheet: View {
    @Environment(\.dismiss) private var dismiss
    let cityName: String
    let onConfirm: (String, Double?, Double?) -> Void

    @State private var query = ""
    @State private var results: [MKMapItem] = []
    @State private var selectedIndex: Int?
    @State private var isSearching = false

    private var selectedItem: MKMapItem? {
        guard let idx = selectedIndex, results.indices.contains(idx) else { return results.first }
        return results[idx]
    }

    var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "我的酒店", onBack: { dismiss() })

                HStack(spacing: 10) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textSecondary)
                        TextField("\(cityName)酒店名称", text: $query)
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textPrimary)
                            .onSubmit { Task { await search() } }
                        if !query.isEmpty {
                            Button {
                                query = ""
                                results = []
                                selectedIndex = nil
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 44)
                    .background(AppColor.surfaceCard)
                    .clipShape(Capsule())
                    .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 3)

                    Button {
                        Task { await search() }
                    } label: {
                        Text("搜索")
                            .font(AppFont.labelLg)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 20)
                            .frame(height: 44)
                            .background(AppColor.primaryGradient)
                            .clipShape(Capsule())
                            .shadow(color: AppColor.shadowPrimary, radius: 8, x: 0, y: 3)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.vertical, AppSpacing.sm)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        if !results.isEmpty {
                            Map {
                                ForEach(Array(results.enumerated()), id: \.offset) { idx, item in
                                    Marker(item.name ?? "酒店", systemImage: "bed.double.fill", coordinate: item.placemark.coordinate)
                                        .tint(idx == (selectedIndex ?? 0) ? AppColor.primary : AppColor.secondary)
                                }
                            }
                            .frame(height: 186)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                            .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 4)
                        }

                        if isSearching {
                            HStack {
                                Spacer()
                                ProgressView()
                                Spacer()
                            }
                            .padding(.vertical, 24)
                        } else if !results.isEmpty {
                            HStack {
                                Text("搜索结果")
                                    .font(AppFont.sectionTitle)
                                    .foregroundStyle(AppColor.textPrimary)
                                Spacer()
                                Text("共 \(results.count) 个结果")
                                    .font(AppFont.caption)
                                    .foregroundStyle(AppColor.textSecondary)
                            }

                            VStack(spacing: AppSpacing.md) {
                                ForEach(Array(results.enumerated()), id: \.offset) { idx, item in
                                    let isSelected = idx == (selectedIndex ?? 0)
                                    Button {
                                        selectedIndex = idx
                                    } label: {
                                        AppSelectableCard(isSelected: isSelected, padding: 12, cornerRadius: AppRadius.xl) {
                                            HStack(spacing: 12) {
                                                TravelIllustrationView(scene: .hotel)
                                                    .frame(width: 78, height: 68)
                                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                                                VStack(alignment: .leading, spacing: 5) {
                                                    Text(item.name ?? "酒店")
                                                        .font(AppFont.cardTitle)
                                                        .foregroundStyle(AppColor.textPrimary)
                                                        .lineLimit(1)
                                                    if let addr = item.placemark.title {
                                                        Text(addr)
                                                            .font(AppFont.caption)
                                                            .foregroundStyle(AppColor.textSecondary)
                                                            .lineLimit(1)
                                                    }
                                                    if isSelected {
                                                        AppTag("已选", icon: "checkmark", tone: .secondary)
                                                    }
                                                }
                                                .frame(maxWidth: .infinity, alignment: .leading)

                                                Image(systemName: isSelected ? "checkmark.circle.fill" : "circle")
                                                    .font(AppFont.headlineMd)
                                                    .foregroundStyle(isSelected ? AppColor.primary : AppColor.controlBorder)
                                            }
                                        }
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.xs)
                    .padding(.bottom, 108)
                }
            }

            if selectedItem != nil || !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                AppButton("设为我的酒店", variant: .primary, fullWidth: true) {
                    if let chosen = selectedItem {
                        let coord = chosen.placemark.coordinate
                        onConfirm(chosen.name ?? query, coord.latitude, coord.longitude)
                    } else {
                        onConfirm(query.trimmingCharacters(in: .whitespacesAndNewlines), nil, nil)
                    }
                    dismiss()
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 10)
                .padding(.bottom, 16)
                .background(
                    LinearGradient(
                        colors: [AppColor.bgPage.opacity(0.0), AppColor.bgPage.opacity(0.96), AppColor.bgPage],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .ignoresSafeArea(edges: .bottom)
                )
            }
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty, !isSearching else { return }
        isSearching = true
        defer { isSearching = false }
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = "\(cityName) \(q)"
        if let resp = try? await MKLocalSearch(request: req).start() {
            guard q == query.trimmingCharacters(in: .whitespacesAndNewlines) else { return }
            results = Array(resp.mapItems.prefix(10))
            selectedIndex = results.isEmpty ? nil : 0
        }
    }
}

private struct SwapPoiSheet: View {
    @Environment(\.dismiss) private var dismiss
    let cityName: String
    let currentTitle: String
    let apiClient: APIClient
    let onPick: (String?, String?, String?, Double?, Double?, Bool) -> Void

    @State private var landmarks: [CityLandmarkItem] = []
    @State private var query = ""
    @State private var loading = true

    private var filtered: [CityLandmarkItem] {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return landmarks.filter { term.isEmpty || $0.name.localizedCaseInsensitiveContains(term)
            || $0.category.localizedCaseInsensitiveContains(term) }
    }

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        onPick(nil, nil, nil, nil, nil, true)
                        dismiss()
                    } label: {
                        Label("雨天室内备选", systemImage: "cloud.rain.fill")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.skyBlue)
                    }
                }

                if loading {
                    ProgressView().frame(maxWidth: .infinity)
                } else if filtered.isEmpty {
                    Text("暂无匹配地点").foregroundStyle(AppColor.textSecondary)
                } else if filtered.contains(where: { $0.latitude != nil && $0.longitude != nil }) {
                    Map {
                        ForEach(filtered) { item in
                            if let lat = item.latitude, let lng = item.longitude {
                                Marker(item.name, coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng))
                                    .tint(AppColor.primary)
                            }
                        }
                    }
                    .id(query)
                    .frame(height: 168)
                    .listRowInsets(EdgeInsets())
                }
                Section(cityName) {
                    ForEach(filtered) { item in
                        Button {
                            onPick(item.name, item.category, item.summary, item.latitude, item.longitude, false)
                            dismiss()
                        } label: {
                            HStack(spacing: AppSpacing.md) {
                                TravelIllustrationView(
                                    scene: .resolveForPlanItem(type: item.category, title: item.name, cityName: cityName) ?? .journey,
                                    remoteURL: item.imageUrl.flatMap { apiClient.absoluteMediaURL($0) }
                                )
                                .frame(width: 72, height: 64)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))
                                VStack(alignment: .leading, spacing: AppSpacing.xs) {
                                    Text(item.name).font(AppFont.labelLg).foregroundStyle(AppColor.textPrimary)
                                    Text([item.ticketInfo, item.summary].filter { !$0.isEmpty }.joined(separator: " · "))
                                        .font(AppFont.labelSm)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .lineLimit(2)
                                }
                            }
                        }
                    }
                }
            }
            .searchable(text: $query, prompt: "搜索地点")
            .navigationTitle("替换 · \(currentTitle)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
            }
            .task {
                defer { loading = false }
                if let list = try? await apiClient.fetchCityLandmarks(cityName: cityName) {
                    landmarks = list
                }
            }
        }
    }
}
