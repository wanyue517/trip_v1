import SwiftUI

/// Refactored Home screen matching `01_首页.png` (Light Blue Gradient System).
/// Borderless cards, borderless icon buttons, strict AppFont typography, full-tappable AI banner.
public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showCityPicker = false
    @State private var showWishlistImport = false
    @State private var banners: [HomeBannerItem] = []
    @State private var activeChannel: ChannelSheetTarget?
    @State private var activeDestination: DestinationSheetTarget?

    private struct ChannelSheetTarget: Identifiable {
        let id = UUID()
        let type: String
    }

    private struct DestinationSheetTarget: Identifiable {
        let id = UUID()
        let cityName: String
        let comboTitle: String?
    }

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    private var originCityLabel: String {
        appState.currentCity.isEmpty ? "西安" : appState.currentCity
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                topBar
                categoryGridCard
                weekendInspirationSection
                HomeDiscoveryWaterfallSection(onOpenTrip: onOpenTrip)
            }
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.top, AppSpacing.sm)
            .padding(.bottom, AppSpacing.section)
        }
        .background(AppAmbientBackground())
        .foregroundStyle(AppColor.textPrimary)
        .buttonStyle(.plain)
        .task {
            if let remote = try? await appState.apiClient.fetchHomeBanners(), !remote.isEmpty {
                banners = remote
            }
        }
        .sheet(isPresented: $showCityPicker) {
            LiveCitySwitcherSheet(
                currentCity: appState.currentCity,
                isLocating: appState.isLocatingCity,
                onAutoLocate: { Task { await appState.autoLocateCity(force: true) } },
                onSelectCity: { city in
                    appState.selectCityManually(city)
                    showCityPicker = false
                }
            )
            .presentationDetents([.medium, .large])
        }
        .sheet(item: $activeChannel) { target in
            DiscoveryChannelView(
                channelType: target.type,
                originCity: originCityLabel,
                onStartPlan: { prompt in
                    activeChannel = nil
                    onOpenChat(prompt)
                },
                onOpenTrip: { trip in
                    activeChannel = nil
                    onOpenTrip(trip)
                }
            )
            .environment(appState)
        }
        .sheet(isPresented: $showWishlistImport) {
            WishlistImportSheet(hintCity: nil, activeTripId: appState.trips.first(where: { $0.isOngoing })?.tripId)
                .environment(appState)
        }
        .sheet(item: $activeDestination) { target in
            DestinationDetailView(
                cityName: target.cityName,
                comboTitle: target.comboTitle,
                originCity: originCityLabel,
                onStartPlan: { prompt in
                    activeDestination = nil
                    onOpenChat(prompt)
                },
                onOpenTrip: { trip in
                    activeDestination = nil
                    onOpenTrip(trip)
                }
            )
            .environment(appState)
        }
    }

    // MARK: - Top Brand Bar

    private var topBar: some View {
        HStack(spacing: AppSpacing.sm) {
            HStack(spacing: 1) {
                Text("轻旅")
                    .font(AppFont.brand)
                    .foregroundStyle(Color(hex: 0x0F4C81))
                Text(".")
                    .font(AppFont.brand)
                    .foregroundStyle(AppColor.skyBlue)
            }

            Spacer(minLength: AppSpacing.sm)

            Button { showCityPicker = true } label: {
                HStack(spacing: 5) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textPrimary)
                    Text(originCityLabel)
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                    Image(systemName: "chevron.down")
                        .font(AppFont.micro)
                        .foregroundStyle(AppColor.textSecondary)
                }
                .padding(.horizontal, 14)
                .frame(height: 38)
                .background(AppColor.surfaceCard)
                .clipShape(Capsule())
                .shadow(color: AppColor.shadowControl, radius: 8, x: 0, y: 3)
            }
            .buttonStyle(.plain)

            Button {
                showWishlistImport = true
            } label: {
                HStack(spacing: 4) {
                    Image(systemName: "doc.on.clipboard")
                        .font(.system(size: 11, weight: .bold))
                    Text("贴文案")
                        .font(.system(size: 12, weight: .bold))
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 12)
                .frame(height: 36)
                .background(AppColor.primaryGradient)
                .clipShape(Capsule())
                .shadow(color: AppColor.shadowPrimary, radius: 6, x: 0, y: 2)
            }
            .buttonStyle(.plain)
        }
        .padding(.top, 4)
    }

    // MARK: - 4-Icon Quick Category Card (Open-Source 3D Illustrations, Zero Icon Background)

    private var categoryGridCard: some View {
        AppCard(padding: AppSpacing.md, cornerRadius: AppRadius.xl, style: .standard) {
            HStack(spacing: 0) {
                categoryTile("周末游", assetName: "cat_weekend", fallbackSymbol: "tram.fill", channelType: "WEEKEND")
                categoryTile("自驾", assetName: "cat_drive", fallbackSymbol: "car.fill", channelType: "DRIVE")
                categoryTile("寻味", assetName: "cat_food", fallbackSymbol: "fork.knife", channelType: "FOOD")
                categoryTile("自然风光", assetName: "cat_nature", fallbackSymbol: "mountain.2.fill", channelType: "NATURE")
            }
            .padding(.vertical, 4)
        }
    }

    private func categoryTile(_ title: String, assetName: String, fallbackSymbol: String, channelType: String) -> some View {
        Button { activeChannel = ChannelSheetTarget(type: channelType) } label: {
            VStack(spacing: 6) {
                if let uiImg = UIImage(named: assetName, in: .appAssets, with: nil) {
                    Image(uiImage: uiImg)
                        .resizable()
                        .scaledToFit()
                        .frame(width: 54, height: 54)
                } else {
                    Image(systemName: fallbackSymbol)
                        .font(.system(size: 28, weight: .medium))
                        .foregroundStyle(AppColor.primary)
                        .frame(width: 54, height: 54)
                }
                Text(title)
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // MARK: - Weekend Inspiration 2-Column Photo Grid

    private struct InspirationCardData: Identifiable {
        let id: String
        let title: String
        let subtitle: String
        let scene: TravelIllustrationScene
        let remoteURL: URL?
        let prompt: String
    }

    private var inspirationItems: [InspirationCardData] {
        if banners.count >= 2 {
            return banners.prefix(2).map { b in
                InspirationCardData(
                    id: String(b.id),
                    title: b.title,
                    subtitle: b.subtitle ?? "周边精选灵感",
                    scene: .resolve(themeName: b.title, routeSummary: b.subtitle ?? ""),
                    remoteURL: b.imageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) },
                    prompt: b.actionPrompt.isEmpty ? "从\(originCityLabel)出发去\(b.title)玩3天" : b.actionPrompt
                )
            }
        }
        return [
            InspirationCardData(
                id: "local_chongqing",
                title: "重庆",
                subtitle: "山城夜景 · 烟火美食",
                scene: .chongqing,
                remoteURL: nil,
                prompt: "从\(originCityLabel)出发周末去重庆玩3天"
            ),
            InspirationCardData(
                id: "local_shanxi",
                title: "平遥 · 洛阳",
                subtitle: "千年古都 · 文化巡礼",
                scene: .shanxi,
                remoteURL: nil,
                prompt: "从\(originCityLabel)出发去山西平遥和洛阳玩4天"
            )
        ]
    }

    private var weekendInspirationSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            VStack(alignment: .leading, spacing: 4) {
                HStack {
                    Text("周末去哪里")
                        .font(AppFont.sectionTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button {
                        activeChannel = ChannelSheetTarget(type: "WEEKEND")
                    } label: {
                        HStack(spacing: 3) {
                            Text("更多")
                                .font(AppFont.labelMd)
                            Image(systemName: "chevron.right")
                                .font(AppFont.micro)
                        }
                        .foregroundStyle(AppColor.textSecondary)
                    }
                    .buttonStyle(.plain)
                }

                Text("从\(originCityLabel)出发，发现周边旅行灵感")
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
            }

            HStack(spacing: AppSpacing.md) {
                ForEach(inspirationItems) { item in
                    Button {
                        activeDestination = DestinationSheetTarget(
                            cityName: item.title,
                            comboTitle: item.title
                        )
                    } label: {
                        ZStack(alignment: .bottomLeading) {
                            TravelIllustrationView(scene: item.scene, remoteURL: item.remoteURL)
                                .frame(maxWidth: .infinity)
                                .frame(height: 158)
                                .clipped()

                            LinearGradient(
                                colors: [.clear, Color.black.opacity(0.18), Color.black.opacity(0.68)],
                                startPoint: .top,
                                endPoint: .bottom
                            )

                            HStack(alignment: .bottom) {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(item.title)
                                        .font(AppFont.titleLg)
                                        .foregroundStyle(.white)
                                        .lineLimit(1)
                                    Text(item.subtitle)
                                        .font(AppFont.caption)
                                        .foregroundStyle(Color.white.opacity(0.86))
                                        .lineLimit(1)
                                }
                                Spacer(minLength: 4)
                                Image(systemName: "arrow.right")
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(.white)
                                    .frame(width: 28, height: 28)
                                    .background(Color.white.opacity(0.24))
                                    .clipShape(Circle())
                            }
                            .padding(12)
                        }
                        .frame(maxWidth: .infinity)
                        .frame(height: 158)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                        .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 5)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }
}

private struct LiveCitySwitcherSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var searchText: String = ""
    let currentCity: String
    let isLocating: Bool
    let onAutoLocate: () -> Void
    let onSelectCity: (String) -> Void

    @Environment(AppState.self) private var appState
    @State private var filteredCities: [PlaceCandidate] = []
    @State private var isSearching = false
    @State private var searchFailed = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(AppColor.textTertiary)
                        TextField("搜索城市", text: $searchText)
                            .font(AppFont.bodyMd)
                    }
                    .padding(12)
                    .background(AppColor.bgSoft)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                    HStack {
                        HStack(spacing: 6) {
                            Image(systemName: "location.fill")
                                .foregroundStyle(AppColor.secondary)
                            Text(currentCity.isEmpty ? "未定位" : currentCity)
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)
                        }
                        Spacer()
                        Button {
                            onAutoLocate()
                        } label: {
                            HStack(spacing: 4) {
                                if isLocating {
                                    ProgressView().scaleEffect(0.75)
                                } else {
                                    Image(systemName: "arrow.clockwise")
                                }
                                Text(isLocating ? "定位中" : "重新定位")
                            }
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.secondary)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(14)
                    .background(AppColor.secondaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                    if isSearching {
                        ProgressView()
                    } else if searchFailed || (filteredCities.isEmpty && !searchText.isEmpty) {
                        Text(searchFailed ? "城市加载失败" : "未找到城市")
                            .font(AppFont.bodySm).foregroundStyle(AppColor.textSecondary)
                    }
                    LazyVGrid(columns: [GridItem(.adaptive(minimum: 84), spacing: 10)], spacing: 10) {
                        ForEach(filteredCities) { city in
                            let selected = city.name == currentCity
                            Button {
                                onSelectCity(city.name)
                            } label: {
                                Text(city.name)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(selected ? .white : AppColor.textPrimary)
                                    .frame(maxWidth: .infinity)
                                    .frame(minHeight: 44)
                                    .background(selected ? AppColor.secondary : AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .task(id: searchText) {
                let query = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
                filteredCities = []
                searchFailed = false
                isSearching = true
                do {
                    if !query.isEmpty { try await Task.sleep(for: .milliseconds(250)) }
                    let results = try await appState.apiClient.searchPlaces(query: query)
                    try Task.checkCancellation()
                    filteredCities = results
                } catch {
                    guard !Task.isCancelled else { return }
                    searchFailed = true
                }
                isSearching = false
            }
            .navigationTitle("切换出发城市")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }
}
