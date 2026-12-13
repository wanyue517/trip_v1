import MapKit
import SwiftUI

public struct FootprintsView: View {
    @Environment(AppState.self) private var appState
    @State private var summary: FootprintSummary?
    @State private var cameraPosition: MapCameraPosition = .automatic

    public init() {}

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                HStack {
                    Text("我的足迹")
                        .font(AppFont.headlineLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button {
                        Task { await loadFootprints() }
                    } label: {
                        Image(systemName: "arrow.clockwise")
                            .foregroundStyle(AppColor.primary)
                            .frame(width: 36, height: 36)
                            .background(AppColor.primaryContainer)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                }

                let data = resolvedSummary
                statsCard(data: data)
                footprintMap(cities: data.cities)

                if data.cities.isEmpty {
                    AppCard {
                        VStack(spacing: 10) {
                            Image(systemName: "map.circle")
                                .font(.system(size: 36))
                                .foregroundStyle(AppColor.mintTeal)
                            Text("还没有点亮的城市足迹")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 16)
                    }
                } else {
                    Text("已点亮城市")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)

                    ForEach(data.cities) { city in
                        AppCard(padding: 14) {
                            HStack {
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(city.cityName)
                                        .font(AppFont.titleLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Text("已确认到访打卡 \(city.checkinCount) 次")
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                Spacer()
                                AppTag("已点亮", icon: "checkmark.seal.fill", tone: .success)
                            }
                        }
                    }
                }

                if !data.recentPhotos.isEmpty {
                    Text("旅行记忆")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)

                    ForEach(data.recentPhotos) { photo in
                        AppCard(padding: 14) {
                            HStack(spacing: 12) {
                                if let url = appState.apiClient.absoluteMediaURL(photo.fileUrl),
                                   !photo.fileUrl.hasPrefix("local://") {
                                    AsyncImage(url: url) { image in
                                        image.resizable().scaledToFill()
                                    } placeholder: {
                                        ProgressView()
                                    }
                                    .frame(width: 56, height: 56)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                } else {
                                    Image(systemName: "photo.on.rectangle.angled")
                                        .font(.system(size: 22))
                                        .foregroundStyle(AppColor.skyBlue)
                                        .frame(width: 56, height: 56)
                                        .background(AppColor.primaryContainer)
                                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                }
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(photo.caption ?? photo.cityName)
                                        .font(AppFont.labelLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Text(photo.cityName)
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                Spacer()
                            }
                        }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 100)
        }
        .background(AppColor.bgPage)
        .refreshable {
            await loadFootprints()
        }
        .task {
            await loadFootprints()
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
