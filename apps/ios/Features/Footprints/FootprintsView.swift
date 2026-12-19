import MapKit
import SwiftUI

public struct FootprintsView: View {
    @Environment(AppState.self) private var appState
    @State private var summary: FootprintSummary?
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var selectedMode: String = "MAP"
    @State private var showAddManualSheet = false
    @State private var dismissingId: String?

    let isEmbedded: Bool

    public init(isEmbedded: Bool = false) {
        self.isEmbedded = isEmbedded
    }

    public var body: some View {
        Group {
            if isEmbedded {
                VStack(alignment: .leading, spacing: 14) {
                    HStack(alignment: .center) {
                        Text("旅行足迹")
                            .font(AppFont.sectionTitle)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        Button {
                            showAddManualSheet = true
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "plus")
                                    .font(.system(size: 12, weight: .bold))
                                Text("补录")
                                    .font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundStyle(AppColor.secondary)
                            .padding(.horizontal, 11)
                            .frame(height: 30)
                            .background(AppColor.secondaryContainer)
                            .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                    footprintContent
                }
            } else {
                ZStack {
                    AppAmbientBackground()

                    VStack(spacing: 0) {
                        HStack(alignment: .firstTextBaseline) {
                            Text("旅行足迹")
                                .font(.system(size: 25, weight: .bold))
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            Button {
                                showAddManualSheet = true
                            } label: {
                                HStack(spacing: 4) {
                                    Image(systemName: "plus")
                                        .font(.system(size: 13, weight: .bold))
                                    Text("补录")
                                        .font(.system(size: 13, weight: .semibold))
                                }
                                .foregroundStyle(AppColor.secondary)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 44)
                                .background(AppColor.secondaryContainer)
                                .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)

                            Button {
                                Task { await loadFootprints() }
                            } label: {
                                Image(systemName: "arrow.clockwise")
                                    .accessibilityLabel("刷新足迹")
                                    .font(.system(size: 16, weight: .semibold))
                                    .foregroundStyle(AppColor.primary)
                                    .frame(width: 44, height: 44)
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(.horizontal, AppSpacing.pageMargin)
                        .padding(.top, 10)
                        .padding(.bottom, 8)

                        ScrollView(showsIndicators: false) {
                            footprintContent
                                .padding(.horizontal, AppSpacing.pageMargin)
                                .padding(.top, 12)
                                .padding(.bottom, 24)
                        }
                        .refreshable {
                            await loadFootprints()
                        }
                    }
                }
            }
        }
        .task {
            PassiveVisitTracker.shared.startIfAuthorized(appState: appState)
            await loadFootprints()
        }
        .sheet(isPresented: $showAddManualSheet) {
            AddManualFootprintSheet {
                Task { await loadFootprints() }
            }
            .compactFormSheet(height: 440)
        }
    }

    private var footprintContent: some View {
        VStack(alignment: .leading, spacing: 16) {
            FlowLayout(spacing: 8) {
                modeChip(code: "MAP", title: "地图", fg: AppColor.primary, bg: AppColor.primaryContainer)
                modeChip(code: "ALBUM", title: "相册", fg: AppColor.secondary, bg: AppColor.secondaryContainer)
                modeChip(code: "TIMELINE", title: "时间线", fg: AppColor.orange, bg: AppColor.warningContainer)
            }

            let data = resolvedSummary

            if selectedMode == "MAP" {
                footprintMap(cities: data.cities)
            }

            statsCard(data: data)

            if selectedMode == "ALBUM" {
                albumGridSection(photos: data.recentPhotos)
            } else if selectedMode == "TIMELINE" {
                if data.recentCheckins.isEmpty {
                    ContentUnavailableView("暂无打卡", systemImage: "mappin.and.ellipse")
                } else {
                    visitCorrectionListSection(records: data.recentCheckins)
                }
            } else {
                cityMemoryListSection(cities: data.cities)
                if !data.recentCheckins.isEmpty {
                    visitCorrectionListSection(records: data.recentCheckins)
                }
                if !data.recentPhotos.isEmpty {
                    albumGridSection(photos: data.recentPhotos)
                }
            }
        }
    }

    private func visitCorrectionListSection(records: [CheckinRecord]) -> some View {
        let ordered = records.sorted { ($0.confirmedAt ?? "") > ($1.confirmedAt ?? "") }
        return VStack(alignment: .leading, spacing: 0) {
            Text("最近打卡")
                .font(AppFont.headlineMd)
                .foregroundStyle(AppColor.textPrimary)
                .padding(.bottom, AppSpacing.md)

            ForEach(Array(ordered.enumerated()), id: \.element.id) { index, rec in
                RouteTimelineRow(style: .spot, isFirst: index == 0, isLast: index == ordered.count - 1) {
                    HStack(spacing: 12) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(rec.placeName)
                                    .font(.system(size: 15, weight: .bold))
                                    .foregroundStyle(AppColor.textPrimary)
                                    .lineLimit(1)
                                Text(rec.cityName)
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(AppColor.secondary)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(AppColor.secondaryContainer)
                                    .clipShape(Capsule())
                            }
                            let sourceText = rec.source == "AUTO_VISIT"
                                ? (rec.dwellMinutes.map { "停留 \($0) 分钟" } ?? "自动识别")
                                : "手动补录"
                            if let date = rec.confirmedAt {
                                Text(String(date.prefix(10))).font(AppFont.labelSm).foregroundStyle(AppColor.secondary)
                            }
                            Text(sourceText)
                                .font(.system(size: 12))
                                .foregroundStyle(AppColor.textSecondary)
                        }

                        Spacer()

                        Button {
                            Task { await dismissRecord(rec.checkinId) }
                        } label: {
                            Text(dismissingId == rec.checkinId ? "移除中…" : "我没去过")
                                .font(.system(size: 12, weight: .semibold))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .foregroundStyle(AppColor.error)
                                .padding(.horizontal, 10)
                                .frame(minHeight: 44)
                                .background(AppColor.errorContainer)
                                .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                        .disabled(dismissingId == rec.checkinId)
                    }
                    .padding(12)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(AppColor.borderSubtle, lineWidth: 1)
                    )
                    .padding(.bottom, AppSpacing.sm)
                }
            }
        }
    }

    private func dismissRecord(_ checkinId: String) async {
        dismissingId = checkinId
        defer { dismissingId = nil }
        if !appState.useOfflineDemoMode {
            _ = try? await appState.apiClient.dismissFootprint(checkinId: checkinId)
            await loadFootprints()
        }
    }

    private func modeChip(code: String, title: String, fg: Color, bg: Color) -> some View {
        let active = selectedMode == code
        return Button {
            selectedMode = code
        } label: {
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(active ? .white : fg)
                .padding(.horizontal, 14)
                .frame(minHeight: 44)
                .background(active ? AppColor.primary : bg)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityAddTraits(active ? .isSelected : [])
    }

    private func cityMemoryListSection(cities: [FootprintCity]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("点亮城市")
                .font(AppFont.headlineMd)
                .foregroundStyle(AppColor.textPrimary)

            if cities.isEmpty {
                VStack(spacing: 12) {
                    TravelIllustrationView(scene: .jiangnan)
                        .frame(height: 112)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    Text("还没有点亮的城市足迹")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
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
                // V2.1 S15 Left-Illustration (92×75) + Right-Text City Memory Cards
                ForEach(cities) { city in
                    HStack(alignment: .center, spacing: 12) {
                        TravelIllustrationView(scene: TravelIllustrationScene.resolveForCity(city.cityName))
                            .frame(width: 92, height: 75)
                            .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))

                        VStack(alignment: .leading, spacing: 5) {
                            HStack(spacing: 6) {
                                Text(city.cityName)
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundStyle(AppColor.textPrimary)
                                AppTag("已打卡 \(city.checkinCount) 次", tone: .success)
                            }
                            Text(city.lastVisitedAt ?? city.cityName)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 4)
                    }
                    .padding(10)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 15, style: .continuous)
                            .stroke(AppColor.borderSubtle, lineWidth: 1)
                    )
                }
            }
        }
    }

    private func albumGridSection(photos: [TravelPhoto]) -> some View {
        VStack(alignment: .leading, spacing: 12) {
            Text("旅行相册")
                .font(AppFont.headlineMd)
                .foregroundStyle(AppColor.textPrimary)

            if photos.isEmpty {
                VStack(spacing: 10) {
                    TravelIllustrationView(scene: .panda)
                        .frame(height: 104)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    Text("还没有旅行照片")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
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
                LazyVGrid(columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)], spacing: 10) {
                    ForEach(photos) { photo in
                        VStack(alignment: .leading, spacing: 6) {
                            TravelIllustrationView(
                                scene: TravelIllustrationScene.resolveForCity(photo.cityName),
                                remoteURL: (!photo.fileUrl.hasPrefix("local://")) ? appState.apiClient.absoluteMediaURL(photo.fileUrl) : nil
                            )
                            .frame(height: 112)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                            Text(photo.caption ?? photo.cityName)
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                            Text(photo.cityName)
                                .font(.system(size: 12))
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                        .padding(8)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                .stroke(AppColor.borderSubtle, lineWidth: 1)
                        )
                    }
                }
            }
        }
    }

    private var resolvedSummary: FootprintSummary {
        if let summary { return summary }
        let confirmed = appState.localCheckins.filter { $0.status == "CONFIRMED" }
        var grouped: [String: [CheckinRecord]] = [:]
        for item in confirmed {
            grouped[item.cityName, default: []].append(item)
        }
        let cities = grouped.map { cityName, records in
            FootprintCity(
                cityCode: records.first?.cityCode,
                cityName: cityName,
                checkinCount: records.count,
                latitude: records.first?.latitude,
                longitude: records.first?.longitude,
                lastVisitedAt: records.first?.confirmedAt
            )
        }
        return FootprintSummary(
            visitedCityCount: cities.count,
            confirmedCheckinCount: confirmed.count,
            photoCount: appState.localPhotos.count,
            cities: cities,
            recentCheckins: confirmed,
            recentPhotos: appState.localPhotos
        )
    }

    private func statsCard(data: FootprintSummary) -> some View {
        AppCard {
            HStack {
                statBlock(value: "\(data.visitedCityCount)", label: "点亮城市")
                Spacer()
                Divider().frame(minHeight: 44)
                Spacer()
                statBlock(value: "\(data.confirmedCheckinCount)", label: "确认打卡")
                Spacer()
                Divider().frame(minHeight: 44)
                Spacer()
                statBlock(value: "\(data.photoCount)", label: "记忆瞬间")
            }
        }
    }

    private func statBlock(value: String, label: String) -> some View {
        VStack(spacing: 4) {
            Text(value)
                .font(AppFont.headlineMd)
                .foregroundStyle(AppColor.primary)
            Text(label)
                .font(AppFont.labelSm)
                .foregroundStyle(AppColor.textSecondary)
        }
    }

    private func footprintMap(cities: [FootprintCity]) -> some View {
        Map(position: $cameraPosition) {
            ForEach(cities) { city in
                if let lat = city.latitude, let lon = city.longitude {
                    Annotation(city.cityName, coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon)) {
                        HStack(spacing: 4) {
                            Image(systemName: "checkmark.seal.fill")
                                .font(.system(size: 11))
                            Text(city.cityName)
                                .font(.system(size: 12, weight: .bold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(AppColor.success)
                        .clipShape(Capsule())
                    }
                }
            }
        }
        .frame(height: 220)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
    }

    private func loadFootprints() async {
        if !appState.useOfflineDemoMode {
            if let remote = try? await appState.apiClient.fetchFootprints() {
                summary = remote
                appState.footprintSummary = remote
            }
        } else {
            summary = nil
        }
    }
}

private struct AddManualFootprintSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let onAdded: () -> Void

    @State private var query = ""
    @State private var searchResults: [MKMapItem] = []
    @State private var isSearching = false
    @State private var isSaving = false
    @State private var saveFailed = false
    @State private var searchTask: Task<Void, Never>?

    private let brandDark = AppColor.secondary

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(.secondary)
                    TextField("搜索去过的城市或景点…", text: $query)
                        .font(.system(size: 15))
                        .onChange(of: query) { _, val in
                            scheduleSearch(val)
                        }
                    if isSearching {
                        ProgressView().scaleEffect(0.75)
                    }
                }
                .padding(.horizontal, 12)
                .frame(height: 44)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.horizontal, 16)

                ScrollView(showsIndicators: false) {
                    VStack(spacing: 8) {
                        ForEach(searchResults, id: \.self) { item in
                            Button {
                                Task { await saveItem(item) }
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(item.name ?? query)
                                            .font(.system(size: 15, weight: .semibold))
                                            .foregroundStyle(AppColor.textPrimary)
                                        if let title = item.placemark.title {
                                            Text(title)
                                                .font(.system(size: 12))
                                                .foregroundStyle(AppColor.textSecondary)
                                                .lineLimit(1)
                                        }
                                    }
                                    Spacer()
                                    Text("补录")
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
                        }

                        if !query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                            Button {
                                let clean = query.trimmingCharacters(in: .whitespacesAndNewlines)
                                Task { await saveDirect(city: clean, place: clean, lat: nil, lng: nil) }
                            } label: {
                                HStack {
                                    Image(systemName: "plus.circle.fill")
                                        .foregroundStyle(brandDark)
                                    Text("补录「\(query.trimmingCharacters(in: .whitespacesAndNewlines))」")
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
                        }
                    }
                    .padding(.horizontal, 16)
                }
            }
            .padding(.top, 8)
            .alert("补录失败", isPresented: $saveFailed) {
                Button("好", role: .cancel) {}
            }
            .navigationTitle("补录足迹")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func scheduleSearch(_ text: String) {
        searchTask?.cancel()
        searchResults = []
        let trimmed = text.trimmingCharacters(in: .whitespacesAndNewlines)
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
            req.naturalLanguageQuery = trimmed
            if let resp = try? await MKLocalSearch(request: req).start(), !Task.isCancelled {
                searchResults = Array(resp.mapItems.prefix(6))
            }
            if !Task.isCancelled { isSearching = false }
        }
    }

    private func saveItem(_ item: MKMapItem) async {
        let city = (item.placemark.locality ?? item.placemark.administrativeArea ?? item.name ?? query)
            .replacingOccurrences(of: "市", with: "")
        let coord = item.placemark.coordinate
        await saveDirect(city: city, place: item.name ?? city, lat: coord.latitude, lng: coord.longitude)
    }

    private func saveDirect(city: String, place: String, lat: Double?, lng: Double?) async {
        guard !city.isEmpty, !isSaving else { return }
        isSaving = true
        defer { isSaving = false }
        guard !appState.useOfflineDemoMode else {
            saveFailed = true
            return
        }
        do {
            _ = try await appState.apiClient.addManualFootprint(
                cityName: city,
                placeName: place,
                latitude: lat,
                longitude: lng
            )
        } catch {
            saveFailed = true
            return
        }
        onAdded()
        dismiss()
    }
}
