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

            // Bottom-Right Floating '+' Moment Composer FAB
            VStack {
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
                    .padding(.bottom, 22)
                }
            }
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
            }
            .environment(appState)
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            await viewModel.loadIfNeeded(appState: appState)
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
            AddPlanItemSheet { title, type, startsAt, durationMin, notes in
                Task {
                    await viewModel.addItem(
                        title: title,
                        type: type,
                        startsAt: startsAt,
                        durationMin: durationMin,
                        notes: notes,
                        appState: appState
                    )
                }
            }
            .compactFormSheet(height: 400)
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
        let thumbScene = TravelIllustrationScene.resolveForPlanItem(
            type: item.type,
            title: item.title,
            cityName: viewModel.stop.displayName
        )
        return AppCard(padding: 12) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .center, spacing: 6) {
                    Text(item.startsAt ?? "待定")
                        .font(AppFont.monoMd)
                        .foregroundStyle(AppColor.primary)
                    AppTag(poiTypeDisplayLabel(item), tone: typeTone(item.type))
                    if item.locked || lockedHub {
                        AppTag("已锁定", icon: "lock.fill", tone: .warning)
                    }
                    Spacer()
                    Text("\(item.durationMin)分钟")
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
                            .foregroundStyle(AppColor.textPrimary)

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

private struct AddPlanItemSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var title: String = ""
    @State private var type: String = "SPOT"
    @State private var startsAt: String = "15:30"
    @State private var durationMin: Int = 90
    @State private var notes: String = ""

    let onSave: (String, String, String, Int, String?) -> Void

    var body: some View {
        NavigationStack {
            Form {
                Section("行程项信息") {
                    TextField("地点或活动名称（如：人民公园喝茶）", text: $title)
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
            .navigationTitle("添加行程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("添加") {
                        let trimmed = title.trimmingCharacters(in: .whitespacesAndNewlines)
                        guard !trimmed.isEmpty else { return }
                        onSave(trimmed, type, startsAt, durationMin, notes.isEmpty ? nil : notes)
                        dismiss()
                    }
                    .disabled(title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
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
