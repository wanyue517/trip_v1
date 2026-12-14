import CoreLocation
import PhotosUI
import SwiftUI
import UIKit

public struct TravelModeView: View {
    @Environment(AppState.self) private var appState
    let trip: TripDetail

    @State private var tripState: String
    @State private var checkins: [CheckinRecord] = []
    @State private var photos: [TravelPhoto] = []
    @State private var locationManager = LocationManager()
    @State private var statusBanner: String?
    @State private var activePhotoCity: String?
    @State private var photoCaption: String = ""
    @State private var selectedPhotoItem: PhotosPickerItem?
    @State private var selectedPhotoData: Data?
    @State private var isUploadingPhoto = false
    @State private var showPhotoSheet = false
    @State private var bookingLeg: TransportLegItem?
    @State private var bookingCarrierNo: String = ""
    @State private var bookingDepartureTime: String = ""
    @State private var bookingActualPrice: String = ""
    @State private var showRecapSheet = false
    @State private var tripRecap: TripRecapItem?

    public init(trip: TripDetail) {
        self.trip = trip
        _tripState = State(initialValue: trip.state)
    }

    private var destinationStops: [CityStopItem] {
        trip.stops.filter { $0.role != "ORIGIN" }
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                executionHeaderCard

                if let banner = statusBanner {
                    HStack(spacing: 8) {
                        Image(systemName: "checkmark.circle.fill")
                            .foregroundStyle(AppColor.success)
                        Text(banner)
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.success)
                    }
                    .padding(12)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(AppColor.successContainer)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                }

                if let firstLeg = trip.legs.first {
                    nextActionCard(leg: firstLeg)
                }

                Text("站点到访与打卡")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)

                ForEach(destinationStops) { stop in
                    stopExecutionCard(stop: stop)
                }

                if !checkins.isEmpty {
                    Text("本次行程打卡记录")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)

                    ForEach(checkins) { rec in
                        checkinRow(rec: rec)
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 60)
        }
        .background(AppAmbientBackground())
        .navigationTitle("旅行执行模式")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button {
                    showRecapSheet = true
                    Task {
                        if !appState.useOfflineDemoMode {
                            tripRecap = try? await appState.apiClient.fetchTripRecap(tripId: trip.tripId)
                        }
                    }
                } label: {
                    Label("战报", systemImage: "chart.bar.doc.horizontal")
                        .font(AppFont.labelMd)
                }
            }
        }
        .sheet(item: $bookingLeg) { leg in
            NavigationStack {
                Form {
                    Section("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName)") {
                        TextField("车次/航班号（如 G828 / MU2163）", text: $bookingCarrierNo)
                        TextField("出发时间（如 08:45）", text: $bookingDepartureTime)
                        TextField("实付票价（元）", text: $bookingActualPrice)
                            .keyboardType(.decimalPad)
                    }
                }
                .navigationTitle("录入真实票务")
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
                            Task {
                                try? await appState.apiClient.updateLegBooking(
                                    tripId: trip.tripId,
                                    legKey: targetKey,
                                    carrierNo: carrier,
                                    actualPrice: price,
                                    departureTime: depTime
                                )
                            }
                            statusBanner = "已保存真实票务信息"
                            bookingLeg = nil
                        }
                    }
                }
            }
            .compactFormSheet(height: 310, expandable: false)
        }
        .sheet(isPresented: $showRecapSheet) {
            TripRecapSheet(trip: trip, recap: tripRecap, checkinsCount: checkins.filter { $0.status == "CONFIRMED" }.count, photosCount: photos.count)
                .fitContentSheet(minHeight: 300)
        }
        .task {
            await loadData()
        }
        .sheet(isPresented: $showPhotoSheet) {
            NavigationStack {
                Form {
                    Section(activePhotoCity ?? "照片") {
                        PhotosPicker(selection: $selectedPhotoItem, matching: .images) {
                            HStack(spacing: 10) {
                                Image(systemName: "photo.on.rectangle.angled")
                                    .foregroundStyle(AppColor.primary)
                                Text(selectedPhotoData == nil ? "从相册选择照片" : "重新选择照片")
                                    .foregroundStyle(AppColor.textPrimary)
                            }
                        }
                        .onChange(of: selectedPhotoItem) { _, newItem in
                            Task {
                                if let raw = try? await newItem?.loadTransferable(type: Data.self),
                                   let uiImg = UIImage(data: raw),
                                   let jpeg = uiImg.jpegData(compressionQuality: 0.72) {
                                    selectedPhotoData = jpeg
                                }
                            }
                        }

                        if let data = selectedPhotoData, let img = UIImage(data: data) {
                            Image(uiImage: img)
                                .resizable()
                                .scaledToFill()
                                .frame(height: 180)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        TextField("备注（选填）", text: $photoCaption)
                    }
                }
                .navigationTitle("记录照片")
                .navigationBarTitleDisplayMode(.inline)
                .toolbar {
                    ToolbarItem(placement: .cancellationAction) {
                        Button("取消") {
                            selectedPhotoItem = nil
                            selectedPhotoData = nil
                            showPhotoSheet = false
                        }
                    }
                    ToolbarItem(placement: .confirmationAction) {
                        Button(isUploadingPhoto ? "上传中…" : "保存") {
                            let city = activePhotoCity ?? destinationStops.first?.displayName ?? "旅途"
                            let cap = photoCaption.trimmingCharacters(in: .whitespacesAndNewlines)
                            let data = selectedPhotoData
                            Task {
                                await addPhoto(cityName: city, caption: cap.isEmpty ? city : cap, imageData: data)
                                photoCaption = ""
                                selectedPhotoItem = nil
                                selectedPhotoData = nil
                                showPhotoSheet = false
                            }
                        }
                        .disabled(isUploadingPhoto)
                    }
                }
            }
            .compactFormSheet(height: 360)
        }
    }

    private var executionHeaderCard: some View {
        let totalStops = max(1, destinationStops.count)
        let confirmedStopCount = destinationStops.filter { stop in
            checkins.contains { $0.nodeKey == stop.nodeKey && $0.status == "CONFIRMED" }
        }.count
        let progress = Double(confirmedStopCount) / Double(totalStops)

        return AppCard(padding: 16, style: .elevated) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    HStack(spacing: 6) {
                        if tripState == "ACTIVE" {
                            PulsingStatusDot(color: AppColor.success)
                        }
                        AppTag(stateDisplayText(tripState), icon: "figure.walk.motion", tone: tripState == "ACTIVE" ? .success : .primary)
                    }
                    Spacer()
                    Text("\(confirmedStopCount) / \(totalStops) 站已打卡")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                }

                Text(trip.title)
                    .font(AppFont.headlineMd)
                    .foregroundStyle(AppColor.textPrimary)

                if trip.themeName != nil || trip.routeTopology != nil {
                    FlowLayout(spacing: 6) {
                        if let theme = trip.themeName, !theme.isEmpty {
                            TripThemeBanner(themeName: theme, colorHex: trip.themeColorHex)
                        }
                        if let topo = trip.routeTopology, !topo.isEmpty {
                            RouteTopologyBadge(topology: topo)
                        }
                    }
                }

                // Thin functional progress rail
                GeometryReader { geo in
                    ZStack(alignment: .leading) {
                        Capsule()
                            .fill(AppColor.bgSoft)
                            .frame(height: 6)
                        Capsule()
                            .fill(AppColor.primary)
                            .frame(width: max(8, geo.size.width * progress), height: 6)
                    }
                }
                .frame(height: 6)

                HStack(spacing: 10) {
                    if tripState != "ACTIVE" {
                        AppButton("开始旅行", icon: "play.fill", variant: .primary) {
                            Task { await updateState("ACTIVE") }
                        }
                    } else {
                        AppButton("暂停", icon: "pause.fill", variant: .secondary) {
                            Task { await updateState("PAUSED") }
                        }
                        AppButton("完成旅行", icon: "flag.checkered", variant: .aiGradient) {
                            Task { await updateState("COMPLETED") }
                        }
                    }
                }
            }
        }
    }

    private func nextActionCard(leg: TransportLegItem) -> some View {
        let hubName = leg.fromStation ?? leg.fromName
        let lat = leg.fromHubLat ?? trip.stops.first?.latitude ?? 34.3416
        let lng = leg.fromHubLng ?? trip.stops.first?.longitude ?? 108.9398
        return AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    AppTag("下一步", icon: "bolt.fill", tone: .primary)
                    TransportModeBadge(mode: leg.mode)
                    if let carrier = leg.actualCarrierNo, !carrier.isEmpty {
                        AppTag(carrier, tone: .success)
                    }
                    Spacer()
                    if let dep = leg.departureTime, !dep.isEmpty {
                        Text(dep)
                            .font(AppFont.monoMd)
                            .foregroundStyle(AppColor.primary)
                    }
                }

                Text("前往 \(hubName) → \(leg.toStation ?? leg.toName)")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)

                FlowLayout(spacing: 8) {
                    NavigationLink {
                        InAppNavigationView(
                            destinationName: hubName,
                            destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                            subtitle: "出发枢纽"
                        )
                    } label: {
                        Label("导航去出发站", systemImage: "location.north.line.fill")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 14)
                            .frame(height: 34)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Button {
                        bookingCarrierNo = leg.actualCarrierNo ?? ""
                        bookingDepartureTime = leg.departureTime ?? ""
                        bookingActualPrice = leg.actualPrice.map { String(Int($0)) } ?? ""
                        bookingLeg = leg
                    } label: {
                        Label("录车次/票价", systemImage: "ticket")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.textPrimary)
                            .padding(.horizontal, 14)
                            .frame(height: 34)
                            .background(AppColor.bgSoft)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func stopExecutionCard(stop: CityStopItem) -> some View {
        let confirmed = checkins.contains { $0.nodeKey == stop.nodeKey && $0.status == "CONFIRMED" }
        return AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack {
                    Text(stop.displayName)
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                    if confirmed {
                        AppTag("已点亮足迹", icon: "checkmark.seal.fill", tone: .success)
                    }
                    Spacer()
                    Text("住 \(max(1, stop.stayNights)) 晚")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                }

                FlowLayout(spacing: 8) {
                    Button {
                        Task { await triggerCheckin(stop: stop, useGps: true) }
                    } label: {
                        Label("定位打卡", systemImage: "location.fill")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Button {
                        Task { await triggerCheckin(stop: stop, useGps: false) }
                    } label: {
                        Label("手动打卡", systemImage: "hand.tap.fill")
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

                    Button {
                        activePhotoCity = stop.displayName
                        showPhotoSheet = true
                    } label: {
                        Label("记一张", systemImage: "camera.fill")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.secondary)
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .background(AppColor.secondaryContainer)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    let navTarget = trip.navigationTarget(for: stop)
                    NavigationLink {
                        InAppNavigationView(
                            destinationName: navTarget.name,
                            destinationCoordinate: CLLocationCoordinate2D(latitude: navTarget.latitude, longitude: navTarget.longitude),
                            subtitle: navTarget.subtitle
                        )
                    } label: {
                        Label("导航", systemImage: "location.north.line.fill")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 12)
                            .frame(height: 34)
                            .background(AppColor.bgSoft)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func checkinRow(rec: CheckinRecord) -> some View {
        AppCard(padding: 12) {
            HStack {
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(rec.placeName)
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                        AppTag(
                            rec.status == "CONFIRMED" ? "已确认" : (rec.status == "REVOKED" ? "已撤销" : "待确认"),
                            tone: rec.status == "CONFIRMED" ? .success : (rec.status == "REVOKED" ? .neutral : .warning)
                        )
                    }
                    Text("\(rec.cityName) · \(rec.source == "FOREGROUND_GPS" ? "前台定位" : "手动打卡")")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                }
                Spacer()
                if rec.status == "PENDING_CONFIRMATION" {
                    Button("确认") {
                        Task { await confirm(rec.checkinId) }
                    }
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.success)
                    .buttonStyle(.plain)
                } else if rec.status == "CONFIRMED" {
                    Button("撤销") {
                        Task { await revoke(rec.checkinId) }
                    }
                    .font(AppFont.labelSm)
                    .foregroundStyle(AppColor.error)
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func loadData() async {
        if !appState.useOfflineDemoMode {
            if let remote = try? await appState.apiClient.listTripCheckins(tripId: trip.tripId) {
                checkins = remote
            }
            if let remotePhotos = try? await appState.apiClient.listTripPhotos(tripId: trip.tripId) {
                photos = remotePhotos
            }
            return
        }
        checkins = appState.localCheckins.filter { $0.tripId == trip.tripId }
        photos = appState.localPhotos.filter { $0.tripId == trip.tripId }
    }

    private func updateState(_ newState: String) async {
        tripState = newState
        if !appState.useOfflineDemoMode {
            _ = try? await appState.apiClient.updateTripState(tripId: trip.tripId, state: newState)
        }
        statusBanner = "行程状态已更新为「\(stateDisplayText(newState))」"
    }

    private func triggerCheckin(stop: CityStopItem, useGps: Bool) async {
        var lat = stop.latitude
        var lon = stop.longitude
        if useGps {
            _ = await locationManager.detectCurrentCity()
            if let loc = locationManager.currentLocation {
                lat = loc.coordinate.latitude
                lon = loc.coordinate.longitude
            }
        }
        let source = useGps ? "FOREGROUND_GPS" : "MANUAL"
        if !appState.useOfflineDemoMode {
            if let created = try? await appState.apiClient.createCheckin(
                tripId: trip.tripId,
                nodeKey: stop.nodeKey,
                cityCode: stop.cityCode,
                cityName: stop.displayName,
                placeName: stop.displayName,
                source: source,
                latitude: lat,
                longitude: lon,
                note: nil,
                confirmImmediately: true
            ) {
                checkins.insert(created, at: 0)
                statusBanner = "已在 \(stop.displayName) 完成打卡并点亮足迹"
                return
            }
        }
        let rec = CheckinRecord(
            checkinId: "ck_\(Int(Date().timeIntervalSince1970 * 1000))",
            tripId: trip.tripId,
            nodeKey: stop.nodeKey,
            cityCode: stop.cityCode,
            cityName: stop.displayName,
            planItemId: nil,
            placeName: stop.displayName,
            status: "CONFIRMED",
            source: source,
            latitude: lat,
            longitude: lon,
            accuracyM: useGps ? 20.0 : nil,
            note: nil,
            arrivedAt: ISO8601DateFormatter().string(from: Date()),
            confirmedAt: ISO8601DateFormatter().string(from: Date())
        )
        checkins.insert(rec, at: 0)
        appState.localCheckins.insert(rec, at: 0)
        statusBanner = "已在 \(stop.displayName) 完成打卡并点亮足迹"
    }

    private func confirm(_ checkinId: String) async {
        if !appState.useOfflineDemoMode, let updated = try? await appState.apiClient.confirmCheckin(checkinId: checkinId) {
            if let idx = checkins.firstIndex(where: { $0.checkinId == checkinId }) { checkins[idx] = updated }
            return
        }
        if let idx = checkins.firstIndex(where: { $0.checkinId == checkinId }) {
            checkins[idx].status = "CONFIRMED"
        }
        if let idx = appState.localCheckins.firstIndex(where: { $0.checkinId == checkinId }) {
            appState.localCheckins[idx].status = "CONFIRMED"
        }
    }

    private func revoke(_ checkinId: String) async {
        if !appState.useOfflineDemoMode, let updated = try? await appState.apiClient.revokeCheckin(checkinId: checkinId) {
            if let idx = checkins.firstIndex(where: { $0.checkinId == checkinId }) { checkins[idx] = updated }
            statusBanner = "已撤销该次打卡，足迹地图将同步更新"
            return
        }
        if let idx = checkins.firstIndex(where: { $0.checkinId == checkinId }) {
            checkins[idx].status = "REVOKED"
        }
        if let idx = appState.localCheckins.firstIndex(where: { $0.checkinId == checkinId }) {
            appState.localCheckins[idx].status = "REVOKED"
        }
        statusBanner = "已撤销该次打卡，足迹地图将同步更新"
    }

    private func addPhoto(cityName: String, caption: String, imageData: Data?) async {
        isUploadingPhoto = true
        defer { isUploadingPhoto = false }

        var finalUrl = "local://memory/\(UUID().uuidString)"
        if !appState.useOfflineDemoMode {
            if let imageData, let uploaded = try? await appState.apiClient.uploadMedia(imageData: imageData) {
                finalUrl = uploaded.url
            }
            if let created = try? await appState.apiClient.addTravelPhoto(
                tripId: trip.tripId,
                checkinId: checkins.first?.checkinId,
                cityName: cityName,
                fileUrl: finalUrl,
                caption: caption
            ) {
                photos.insert(created, at: 0)
                statusBanner = "已保存 \(cityName) 照片"
                return
            }
        }
        let local = TravelPhoto(
            photoId: "ph_\(Int(Date().timeIntervalSince1970 * 1000))",
            tripId: trip.tripId,
            checkinId: checkins.first?.checkinId,
            cityName: cityName,
            fileUrl: finalUrl,
            thumbnailUrl: nil,
            caption: caption,
            latitude: nil,
            longitude: nil,
            createdAt: ISO8601DateFormatter().string(from: Date())
        )
        photos.insert(local, at: 0)
        appState.localPhotos.insert(local, at: 0)
        statusBanner = "已保存 \(cityName) 照片"
    }

    private func stateDisplayText(_ state: String) -> String {
        switch state.uppercased() {
        case "ACTIVE": return "旅行进行中"
        case "PAUSED": return "已暂停"
        case "COMPLETED": return "已完成"
        default: return "待出发"
        }
    }
}

private struct TripRecapSheet: View {
    @Environment(\.dismiss) private var dismiss
    let trip: TripDetail
    let recap: TripRecapItem?
    let checkinsCount: Int
    let photosCount: Int

    var body: some View {
        NavigationStack {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 16) {
                    VStack(alignment: .leading, spacing: 8) {
                        Text(trip.title)
                            .font(AppFont.headlineLg)
                            .foregroundStyle(.white)
                        Text(trip.routeSummary)
                            .font(AppFont.bodySm)
                            .foregroundStyle(.white.opacity(0.9))

                        HStack(spacing: 16) {
                            statPill(value: "\(trip.totalDays)天", label: "总天数")
                            statPill(value: "\(trip.stops.filter { $0.role == "VISIT" }.count)城", label: "目的地")
                            statPill(value: "\(checkinsCount)", label: "足迹")
                            statPill(value: "\(photosCount)", label: "照片")
                        }
                        .padding(.top, 8)
                    }
                    .padding(18)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(
                        LinearGradient(
                            colors: [AppColor.primary, AppColor.mintTeal],
                            startPoint: .topLeading,
                            endPoint: .bottomTrailing
                        )
                    )
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                    if let r = recap {
                        AppCard(padding: 16) {
                            VStack(alignment: .leading, spacing: 10) {
                                Text("预算 vs 实际花费")
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text("实际总支出")
                                            .font(AppFont.labelSm)
                                            .foregroundStyle(AppColor.textSecondary)
                                        Text("¥\(Int(r.totalSpent))")
                                            .font(AppFont.headlineMd)
                                            .foregroundStyle(AppColor.primary)
                                    }
                                    Spacer()
                                    if let maxB = r.budgetMax, maxB > 0 {
                                        VStack(alignment: .trailing, spacing: 2) {
                                            Text(r.budgetSaved >= 0 ? "低于预算" : "超出预算")
                                                .font(AppFont.labelSm)
                                                .foregroundStyle(AppColor.textSecondary)
                                            Text("¥\(Int(abs(r.budgetSaved)))")
                                                .font(AppFont.titleLg)
                                                .foregroundStyle(r.budgetSaved >= 0 ? AppColor.success : AppColor.error)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .background(AppColor.bgPage)
            .navigationTitle("旅程战报")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func statPill(value: String, label: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            Text(value)
                .font(AppFont.titleLg)
                .foregroundStyle(.white)
            Text(label)
                .font(.system(size: 11))
                .foregroundStyle(.white.opacity(0.8))
        }
    }
}
