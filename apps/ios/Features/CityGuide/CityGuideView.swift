import MapKit
import SwiftUI

public struct CityGuideView: View {
    @Environment(AppState.self) private var appState
    @State private var viewModel: CityGuideViewModel
    @State private var showAddSheet = false
    @State private var showHotelSheet = false
    @State private var swapTargetItem: PlanItem?
    @State private var feedbackItem: PlanItem?
    @State private var feedbackType: String = "HOURS_WRONG"
    @State private var feedbackDetail: String = ""
    @State private var cameraPosition: MapCameraPosition = .automatic

    public init(trip: TripDetail, stop: CityStopItem) {
        _viewModel = State(initialValue: CityGuideViewModel(trip: trip, stop: stop))
    }

    public var body: some View {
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
                    hotelZonesSection(zones: guide.hotelZones)
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 60)
        }
        .background(AppColor.bgPage)
        .navigationTitle("\(viewModel.stop.displayName) · 城市攻略")
        .navigationBarTitleDisplayMode(.inline)
        .task {
            await viewModel.loadIfNeeded(appState: appState)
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
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showHotelSheet) {
            SetCustomHotelSheet(cityName: viewModel.stop.displayName) { name, lat, lng in
                Task { await viewModel.setCustomHotel(name: name, lat: lat, lng: lng, appState: appState) }
            }
            .presentationDetents([.medium, .large])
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
            .presentationDetents([.medium, .large])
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

    private var headerCard: some View {
        AppCard {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    VStack(alignment: .leading, spacing: 4) {
                        Text(viewModel.stop.displayName)
                            .font(AppFont.headlineMd)
                            .foregroundStyle(AppColor.textPrimary)
                        Text("停留 \(max(1, viewModel.stop.stayNights)) 天")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    Spacer()
                    AppTag(viewModel.stop.province ?? "目的地", tone: .primary)
                }

                FlowLayout(spacing: 8) {
                    ForEach([("RELAXED", "轻松"), ("MODERATE", "适中"), ("INTENSIVE", "充实")], id: \.0) { code, label in
                        Button {
                            Task { await viewModel.regenerate(pace: code, appState: appState) }
                        } label: {
                            Text(label)
                                .font(AppFont.labelMd)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .foregroundStyle(viewModel.selectedPace == code ? .white : AppColor.textSecondary)
                                .padding(.horizontal, 14)
                                .frame(height: 34)
                                .background(viewModel.selectedPace == code ? AppColor.primary : AppColor.bgSoft)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    Button {
                        showHotelSheet = true
                    } label: {
                        Label("我的酒店", systemImage: "bed.double.fill")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.onLavenderContainer)
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .background(AppColor.lavenderContainer)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Button {
                        Task { await viewModel.regenerate(pace: viewModel.selectedPace, appState: appState) }
                    } label: {
                        Label("重新生成", systemImage: "sparkles")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .background(AppColor.primaryContainer)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func daySwitcher(days: [DayPlan]) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 10) {
                ForEach(Array(days.enumerated()), id: \.element.id) { idx, day in
                    Button {
                        viewModel.selectedDayIndex = idx
                    } label: {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("第 \(day.dayIndex) 天")
                                .font(AppFont.labelLg)
                            if let date = day.localDate {
                                Text(date)
                                    .font(AppFont.labelSm)
                                    .opacity(0.85)
                            }
                        }
                        .foregroundStyle(viewModel.selectedDayIndex == idx ? .white : AppColor.textPrimary)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .background(viewModel.selectedDayIndex == idx ? AppColor.primary : AppColor.surfaceCard)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func dayMapPreview(day: DayPlan) -> some View {
        let mappableItems = day.items.filter { $0.latitude != nil && $0.longitude != nil }
        let coords = mappableItems.compactMap { item -> CLLocationCoordinate2D? in
            guard let lat = item.latitude, let lon = item.longitude else { return nil }
            return CLLocationCoordinate2D(latitude: lat, longitude: lon)
        }
        return Map(position: $cameraPosition) {
            if coords.count >= 2 {
                MapPolyline(coordinates: coords)
                    .stroke(AppColor.skyBlue, lineWidth: 3)
            }
            ForEach(mappableItems) { item in
                if let lat = item.latitude, let lon = item.longitude {
                    Annotation(item.title, coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon)) {
                        Group {
                            if item.type == "HOTEL" {
                                Image(systemName: "bed.double.fill")
                                    .font(.system(size: 11, weight: .bold))
                                    .foregroundStyle(.white)
                                    .frame(width: 28, height: 28)
                                    .background(AppColor.onLavenderContainer)
                                    .clipShape(Circle())
                                    .overlay(Circle().stroke(.white, lineWidth: 1.5))
                            } else {
                                Text("\(item.seq)")
                                    .font(.system(size: 12, weight: .bold))
                                    .foregroundStyle(.white)
                                    .frame(width: 26, height: 26)
                                    .background(item.type == "FOOD" ? AppColor.sunlightOrange : (item.type == "REST" ? AppColor.mintTeal : AppColor.primary))
                                    .clipShape(Circle())
                            }
                        }
                    }
                }
            }
        }
        .frame(height: 170)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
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

            VStack(spacing: 0) {
                ForEach(Array(day.items.enumerated()), id: \.element.id) { idx, item in
                    let nodeStyle: RouteNodeStyle = item.type == "FOOD"
                        ? .food
                        : (item.type == "REST" ? .rest : .spot)
                    RouteTimelineRow(style: nodeStyle, isFirst: idx == 0, isLast: idx == day.items.count - 1) {
                        planItemCard(item: item, isFirst: idx == 0, isLast: idx == day.items.count - 1)
                    }
                }
            }
        }
    }

    private func planItemCard(item: PlanItem, isFirst: Bool, isLast: Bool) -> some View {
        AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack(alignment: .center, spacing: 8) {
                    Text(item.startsAt ?? "待定")
                        .font(AppFont.monoMd)
                        .foregroundStyle(AppColor.primary)
                    AppTag(typeLabel(item.type), tone: typeTone(item.type))
                    if item.optionalItem {
                        AppTag("可选", tone: .lavender)
                    }
                    if item.locked {
                        AppTag("已锁定", icon: "lock.fill", tone: .warning)
                    }
                    Spacer()
                    Text("\(item.durationMin) 分钟")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textTertiary)
                }

                Text("\(item.seq). \(item.title)")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)

                if let notes = item.notes, !notes.isEmpty {
                    Text(notes)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                }

                if let status = item.openHoursStatus, !status.isEmpty {
                    Text("\(item.ticketInfo ?? "") · \(status)")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textTertiary)
                }

                Divider()

                HStack(spacing: 12) {
                    Button {
                        Task { await viewModel.toggleLock(itemId: item.itemId, appState: appState) }
                    } label: {
                        Label(item.locked ? "解锁" : "锁定", systemImage: item.locked ? "lock.open" : "lock")
                            .font(AppFont.labelSm)
                            .foregroundStyle(item.locked ? AppColor.warning : AppColor.textSecondary)
                    }
                    .buttonStyle(.plain)

                    Button {
                        Task { await viewModel.moveItem(itemId: item.itemId, direction: -1, appState: appState) }
                    } label: {
                        Image(systemName: "arrow.up.circle")
                            .foregroundStyle(isFirst || item.locked ? AppColor.textTertiary.opacity(0.4) : AppColor.textSecondary)
                    }
                    .disabled(isFirst || item.locked)
                    .buttonStyle(.plain)

                    Button {
                        Task { await viewModel.moveItem(itemId: item.itemId, direction: 1, appState: appState) }
                    } label: {
                        Image(systemName: "arrow.down.circle")
                            .foregroundStyle(isLast || item.locked ? AppColor.textTertiary.opacity(0.4) : AppColor.textSecondary)
                    }
                    .disabled(isLast || item.locked)
                    .buttonStyle(.plain)

                    Button {
                        Task { await viewModel.deleteItem(itemId: item.itemId, appState: appState) }
                    } label: {
                        Image(systemName: "trash")
                            .foregroundStyle(item.locked ? AppColor.textTertiary.opacity(0.4) : AppColor.error)
                    }
                    .disabled(item.locked)
                    .buttonStyle(.plain)

                    if item.type != "HOTEL" {
                        Button {
                            swapTargetItem = item
                        } label: {
                            Image(systemName: "arrow.triangle.2.circlepath")
                                .font(.system(size: 13))
                                .foregroundStyle(AppColor.primary)
                        }
                        .buttonStyle(.plain)

                        if let days = viewModel.guide?.days, viewModel.selectedDayIndex < days.count - 1 {
                            Button {
                                Task { await viewModel.postponeItem(itemId: item.itemId, appState: appState) }
                            } label: {
                                Image(systemName: "arrow.right.to.line")
                                    .font(.system(size: 13))
                                    .foregroundStyle(AppColor.secondary)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    Button {
                        feedbackItem = item
                    } label: {
                        Image(systemName: "flag")
                            .font(.system(size: 13))
                            .foregroundStyle(AppColor.textTertiary)
                    }
                    .buttonStyle(.plain)

                    Spacer()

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
                                .frame(height: 30)
                                .background(AppColor.primaryContainer)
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
        }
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
            .navigationTitle("添加自定义行程项")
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

private struct SetCustomHotelSheet: View {
    @Environment(\.dismiss) private var dismiss
    let cityName: String
    let onConfirm: (String, Double?, Double?) -> Void

    @State private var query = ""
    @State private var results: [MKMapItem] = []
    @State private var isSearching = false

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                HStack(spacing: 8) {
                    TextField("搜索\(cityName)已订酒店名…", text: $query)
                        .textFieldStyle(.roundedBorder)
                        .onSubmit { Task { await search() } }
                    Button("搜索") { Task { await search() } }
                        .buttonStyle(.borderedProminent)
                }
                .padding(.horizontal)

                List {
                    if !query.trimmingCharacters(in: .whitespaces).isEmpty {
                        Button {
                            onConfirm(query.trimmingCharacters(in: .whitespaces), nil, nil)
                            dismiss()
                        } label: {
                            Label("直接使用「\(query)」", systemImage: "bed.double.fill")
                                .foregroundStyle(AppColor.primary)
                        }
                    }
                    ForEach(Array(results.enumerated()), id: \.offset) { _, item in
                        Button {
                            let name = item.name ?? query
                            let coord = item.placemark.coordinate
                            onConfirm(name, coord.latitude, coord.longitude)
                            dismiss()
                        } label: {
                            VStack(alignment: .leading, spacing: 2) {
                                Text(item.name ?? "酒店")
                                    .font(AppFont.labelLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                if let addr = item.placemark.title {
                                    Text(addr)
                                        .font(AppFont.labelSm)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .lineLimit(1)
                                }
                            }
                        }
                    }
                }
                .listStyle(.plain)
            }
            .padding(.top, 12)
            .navigationTitle("设定我的真实酒店")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
            }
        }
    }

    private func search() async {
        let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !q.isEmpty else { return }
        isSearching = true
        defer { isSearching = false }
        let req = MKLocalSearch.Request()
        req.naturalLanguageQuery = "\(cityName) \(q)"
        if let resp = try? await MKLocalSearch(request: req).start() {
            results = Array(resp.mapItems.prefix(10))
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

    var body: some View {
        NavigationStack {
            List {
                Section {
                    Button {
                        onPick(nil, nil, nil, nil, nil, true)
                        dismiss()
                    } label: {
                        Label("雨天室内 Plan B（自动换博物馆/室内馆）", systemImage: "cloud.rain.fill")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.skyBlue)
                    }
                }

                Section("\(cityName)推荐地标替换") {
                    ForEach(landmarks) { item in
                        Button {
                            onPick(item.name, item.category, item.summary, item.latitude, item.longitude, false)
                            dismiss()
                        } label: {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(item.name)
                                    .font(AppFont.labelLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                Text("\(item.ticketInfo) · \(item.summary)")
                                    .font(AppFont.labelSm)
                                    .foregroundStyle(AppColor.textSecondary)
                                    .lineLimit(1)
                            }
                        }
                    }
                }
            }
            .navigationTitle("替换 · \(currentTitle)")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
            }
            .task {
                if let list = try? await apiClient.fetchCityLandmarks(cityName: cityName) {
                    landmarks = list
                }
            }
        }
    }
}
