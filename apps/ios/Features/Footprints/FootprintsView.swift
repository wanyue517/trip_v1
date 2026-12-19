import MapKit
import SwiftUI

public struct FootprintsView: View {
    @Environment(AppState.self) private var appState
    @State private var summary: FootprintSummary?
    @State private var cameraPosition: MapCameraPosition = .region(MKCoordinateRegion(
        center: CLLocationCoordinate2D(latitude: 35.8, longitude: 104.2),
        span: MKCoordinateSpan(latitudeDelta: 28, longitudeDelta: 36)
    ))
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
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 11)
                            .frame(height: 30)
                            .background(AppColor.primaryContainer)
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
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 12)
                                .frame(minHeight: 44)
                                .background(AppColor.primaryContainer)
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
            AppSegmentedCapsuleBar(
                selection: $selectedMode,
                items: [
                    .init(id: "MAP", title: "地图", icon: "map.fill"),
                    .init(id: "ALBUM", title: "相册", icon: "photo.on.rectangle"),
                    .init(id: "TIMELINE", title: "时间线", icon: "clock.fill")
                ]
            )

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
                HStack(spacing: 10) {
                    Image(systemName: "sparkles")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(Color(hex: 0xD97706))
                        .frame(width: 34, height: 34)
                        .background(Color(hex: 0xFEF3C7))
                        .clipShape(Circle())
                    Text("暂未点亮城市")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textSecondary)
                    Spacer()
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 14)
                .background(AppColor.surfaceCard)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
                )
            } else {
                ForEach(cities) { city in
                    HStack(alignment: .center, spacing: 11) {
                        TravelIllustrationView(scene: TravelIllustrationScene.resolveForCity(city.cityName))
                            .frame(width: 88, height: 70)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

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
                    .padding(8)
                    .background(AppColor.surfaceCard)
                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                            .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
                    )
                    .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 2)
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
                HStack(spacing: 10) {
                    Image(systemName: "photo.on.rectangle.angled")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                        .frame(width: 34, height: 34)
                        .background(AppColor.primaryContainer)
                        .clipShape(Circle())
                    Text("暂无旅行照片")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textSecondary)
                    Spacer()
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 14)
                .background(AppColor.surfaceCard)
                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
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
        let validCities = cities.filter { $0.latitude != nil && $0.longitude != nil }
        return ZStack(alignment: .topLeading) {
            Map(position: $cameraPosition) {
                if validCities.count >= 2 {
                    ForEach(0..<(validCities.count - 1), id: \.self) { idx in
                        if let lat1 = validCities[idx].latitude, let lon1 = validCities[idx].longitude,
                           let lat2 = validCities[idx + 1].latitude, let lon2 = validCities[idx + 1].longitude {
                            let arc = RoutePolylineCache.curvedArc(
                                from: CLLocationCoordinate2D(latitude: lat1, longitude: lon1),
                                to: CLLocationCoordinate2D(latitude: lat2, longitude: lon2),
                                bend: 0.14,
                                steps: 24
                            )
                            MapPolyline(coordinates: arc)
                                .stroke(
                                    Color(hex: 0xFBBF24).opacity(0.65),
                                    style: StrokeStyle(lineWidth: 2.0, lineCap: .round, dash: [4, 4])
                                )
                        }
                    }
                }

                ForEach(validCities) { city in
                    if let lat = city.latitude, let lon = city.longitude {
                        Annotation("", coordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon)) {
                            VStack(spacing: 3) {
                                ZStack {
                                    // Warm golden illuminated city glow aura on night map
                                    Circle()
                                        .fill(
                                            RadialGradient(
                                                colors: [
                                                    Color(hex: 0xFDE047).opacity(0.70),
                                                    Color(hex: 0xF59E0B).opacity(0.28),
                                                    Color(hex: 0xF59E0B).opacity(0.0)
                                                ],
                                                center: .center,
                                                startRadius: 2,
                                                endRadius: 22
                                            )
                                        )
                                        .frame(width: 44, height: 44)

                                    Circle()
                                        .fill(Color(hex: 0xFEF08A))
                                        .frame(width: 9, height: 9)
                                        .overlay(Circle().stroke(Color(hex: 0xF59E0B), lineWidth: 1.5))
                                        .shadow(color: Color(hex: 0xFBBF24), radius: 5)
                                }

                                Text(city.cityName)
                                    .font(.system(size: 10.5, weight: .bold))
                                    .foregroundStyle(Color(hex: 0xFEF3C7))
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(Color(hex: 0x1E293B).opacity(0.84))
                                    .clipShape(Capsule())
                                    .overlay(
                                        Capsule().stroke(Color(hex: 0xFBBF24).opacity(0.55), lineWidth: 0.75)
                                    )
                            }
                        }
                    }
                }
            }
            .mapStyle(.standard(elevation: .flat, emphasis: .muted, pointsOfInterest: .excludingAll))
            .environment(\.colorScheme, .dark)
            .colorMultiply(Color(red: 0.88, green: 0.92, blue: 1.0))

            // Subtle night-sky ambient vignette around border
            RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                .stroke(Color(hex: 0x334155).opacity(0.7), lineWidth: 1)
                .allowsHitTesting(false)

            // Crisp night-mode status pill
            HStack(spacing: 5) {
                Circle()
                    .fill(Color(hex: 0xFBBF24))
                    .frame(width: 7, height: 7)
                    .shadow(color: Color(hex: 0xFBBF24), radius: 4)
                Text("已点亮 \(cities.count) 城")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(Color(hex: 0xF8FAFC))
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(Color(hex: 0x0F172A).opacity(0.76))
            .clipShape(Capsule())
            .overlay(Capsule().stroke(Color(hex: 0xFBBF24).opacity(0.45), lineWidth: 0.75))
            .padding(10)
        }
        .frame(height: 230)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: Color(hex: 0x0F172A).opacity(0.22), radius: 12, x: 0, y: 5)
        .onChange(of: validCities.count) { _, _ in
            updateFootprintCamera(for: validCities)
        }
        .onAppear {
            updateFootprintCamera(for: validCities)
        }
    }

    private func updateFootprintCamera(for validCities: [FootprintCity]) {
        guard !validCities.isEmpty else {
            cameraPosition = .region(MKCoordinateRegion(
                center: CLLocationCoordinate2D(latitude: 35.8, longitude: 104.2),
                span: MKCoordinateSpan(latitudeDelta: 28, longitudeDelta: 36)
            ))
            return
        }
        let lats = validCities.compactMap(\.latitude)
        let lngs = validCities.compactMap(\.longitude)
        guard let minLat = lats.min(), let maxLat = lats.max(),
              let minLng = lngs.min(), let maxLng = lngs.max() else { return }
        let center = CLLocationCoordinate2D(latitude: (minLat + maxLat) / 2.0, longitude: (minLng + maxLng) / 2.0)
        let latSpan = max(6.0, (maxLat - minLat) * 1.75)
        let lngSpan = max(8.0, (maxLng - minLng) * 1.75)
        cameraPosition = .region(MKCoordinateRegion(
            center: center,
            span: MKCoordinateSpan(latitudeDelta: min(latSpan, 40), longitudeDelta: min(lngSpan, 50))
        ))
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
