import MapKit
import SwiftUI

public struct FootprintsView: View {
    @Environment(AppState.self) private var appState
    @State private var summary: FootprintSummary?
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var selectedMode: String = "MAP"

    public init() {}

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                // V2.1 S15 Crisp Header
                HStack(alignment: .firstTextBaseline) {
                    Text("足迹地图")
                        .font(.system(size: 25, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button {
                        Task { await loadFootprints() }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(AppColor.primary)
                            .frame(width: 40, height: 40)
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 10)
                .padding(.bottom, 8)

                ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 16) {
                    // 1. V2.1 Map / Album / Timeline Mode Switcher
                    FlowLayout(spacing: 8) {
                        modeChip(code: "MAP", title: "足迹地图", fg: AppColor.primary, bg: AppColor.primaryContainer)
                        modeChip(code: "ALBUM", title: "旅行相册", fg: AppColor.secondary, bg: AppColor.secondaryContainer)
                        modeChip(code: "TIMELINE", title: "城市记忆", fg: AppColor.sunlightOrange, bg: AppColor.warningContainer)
                    }

                    let data = resolvedSummary

                    // 2. V2.1 Independent 218pt Real Map Slot (dots only, zero fake trajectories)
                    if selectedMode != "ALBUM" {
                        footprintMap(cities: data.cities)
                    }

                    // 3. V2.1 3-Metric Strip
                    statsCard(data: data)

                    if selectedMode == "ALBUM" {
                        albumGridSection(photos: data.recentPhotos)
                    } else {
                        cityMemoryListSection(cities: data.cities)
                        if !data.recentPhotos.isEmpty {
                            albumGridSection(photos: data.recentPhotos)
                        }
                    }
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 12)
                .padding(.bottom, 100)
            }
            .refreshable {
                await loadFootprints()
            }
            }
        }
        .task {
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
                .frame(height: 34)
                .background(active ? AppColor.primary : bg)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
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
                            Text(city.lastVisitedAt ?? "真实到访记录")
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
                Divider().frame(height: 32)
                Spacer()
                statBlock(value: "\(data.confirmedCheckinCount)", label: "确认打卡")
                Spacer()
                Divider().frame(height: 32)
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
