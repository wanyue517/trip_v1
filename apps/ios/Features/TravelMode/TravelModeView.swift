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
        .background(AppColor.bgPage)
        .navigationTitle("旅行执行模式")
        .navigationBarTitleDisplayMode(.inline)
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
            .presentationDetents([.medium, .large])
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

                HStack(spacing: 8) {
                    Button {
                        Task { await triggerCheckin(stop: stop, useGps: true) }
                    } label: {
                        Label("定位打卡", systemImage: "location.fill")
                            .font(AppFont.labelSm)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 12)
                            .frame(height: 32)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Button {
                        Task { await triggerCheckin(stop: stop, useGps: false) }
                    } label: {
                        Label("手动打卡", systemImage: "hand.tap.fill")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 12)
                            .frame(height: 32)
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
                            .foregroundStyle(AppColor.secondary)
                            .padding(.horizontal, 10)
                            .frame(height: 32)
                            .background(AppColor.secondaryContainer)
                            .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)

                    Spacer()

                    let navTarget = trip.navigationTarget(for: stop)
                    NavigationLink {
                        InAppNavigationView(
                            destinationName: navTarget.name,
                            destinationCoordinate: CLLocationCoordinate2D(latitude: navTarget.latitude, longitude: navTarget.longitude),
                            subtitle: navTarget.subtitle
                        )
                    } label: {
                        Image(systemName: "location.north.line.fill")
                            .foregroundStyle(AppColor.primary)
                            .frame(width: 32, height: 32)
                            .background(AppColor.bgSoft)
                            .clipShape(Circle())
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
