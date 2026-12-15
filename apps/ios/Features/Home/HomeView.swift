import SwiftUI

/// Refactored Home screen matching `01_首页.png` (Light Blue Gradient System).
/// Borderless cards, borderless icon buttons, strict AppFont typography, full-tappable AI banner.
public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showCityPicker = false
    @State private var banners: [HomeBannerItem] = []

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    private var featuredTrip: TripDetail? {
        appState.trips.first(where: { $0.isOngoing }) ?? appState.trips.first
    }

    private var originCityLabel: String {
        appState.currentCity.isEmpty ? "西安" : appState.currentCity
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                topBar
                aiHeroBanner
                categoryGridCard
                weekendInspirationSection
                myTripsSection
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

            AppCircleIconButton(systemName: "bell", size: 38) {
                appState.selectedTab = .trips
            }
        }
        .padding(.top, 4)
    }

    // MARK: - Full-Tappable AI Hero Banner (No duplicate input box on Home)

    private var aiHeroBanner: some View {
        Button { onOpenChat(nil) } label: {
            ZStack(alignment: .bottomTrailing) {
                AppColor.homeBannerGradient

                // Subtle layered mountain waves + compass & paperplane visual
                VStack {
                    Spacer()
                    Ellipse()
                        .fill(Color(hex: 0x93C5FD).opacity(0.32))
                        .frame(width: 260, height: 110)
                        .offset(x: 70, y: 46)
                }

                ZStack {
                    Circle()
                        .fill(
                            LinearGradient(
                                colors: [Color(hex: 0x60A5FA).opacity(0.28), Color(hex: 0x2563EB).opacity(0.18)],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                        )
                        .frame(width: 108, height: 108)
                        .offset(x: -14, y: 12)

                    Image(systemName: "safari.fill")
                        .font(.system(size: 74, weight: .light))
                        .foregroundStyle(
                            LinearGradient(
                                colors: [Color(hex: 0x60A5FA), Color(hex: 0x2563EB)],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                        )
                        .shadow(color: AppColor.shadowPrimary, radius: 14, x: 0, y: 8)
                        .offset(x: -16, y: 12)

                    Image(systemName: "paperplane.fill")
                        .font(.system(size: 28, weight: .medium))
                        .foregroundStyle(Color.white.opacity(0.92))
                        .shadow(color: AppColor.shadowPrimary, radius: 8, x: 0, y: 4)
                        .offset(x: 42, y: -46)
                }
                .padding(.trailing, 14)
                .padding(.bottom, 10)
                .allowsHitTesting(false)

                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 5) {
                        Image(systemName: "sparkle")
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.softLavender)
                        Text("轻旅 AI")
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.onPrimaryContainer)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 6)
                    .background(Color.white.opacity(0.88))
                    .clipShape(Capsule())

                    Text("想去哪，就出发。")
                        .font(AppFont.hero)
                        .foregroundStyle(AppColor.textPrimary)
                        .padding(.top, 2)

                    Text("你的专属旅行规划师")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)

                    HStack(spacing: 4) {
                        Text("聊聊旅行计划")
                            .font(AppFont.labelLg)
                        Image(systemName: "chevron.right")
                            .font(AppFont.captionBold)
                    }
                    .foregroundStyle(AppColor.primary)
                    .padding(.top, 6)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(AppSpacing.xl)
            }
            .frame(minHeight: 178)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xxl, style: .continuous))
            .shadow(color: AppColor.shadowPrimary.opacity(0.55), radius: 18, x: 0, y: 8)
            .contentShape(RoundedRectangle(cornerRadius: AppRadius.xxl, style: .continuous))
        }
        .buttonStyle(.plain)
    }

    // MARK: - 4-Icon Quick Category Card (Borderless)

    private var categoryGridCard: some View {
        AppCard(padding: AppSpacing.md, cornerRadius: AppRadius.xl, style: .standard) {
            HStack(spacing: 0) {
                categoryTile("周末游", symbol: "tram.fill", prompt: "周末从\(originCityLabel)出发坐高铁去哪里玩两天？")
                categoryTile("自驾", symbol: "car.fill", prompt: "从\(originCityLabel)出发规划一条风景好的四天自驾环线")
                categoryTile("寻味", symbol: "fork.knife", prompt: "从\(originCityLabel)出发去哪座城市吃地道美食？")
                categoryTile("自然风光", symbol: "mountain.2.fill", prompt: "从\(originCityLabel)出发推荐自然风光绝美的旅行路线")
            }
            .padding(.vertical, 4)
        }
    }

    private func categoryTile(_ title: String, symbol: String, prompt: String) -> some View {
        Button { onOpenChat(prompt) } label: {
            VStack(spacing: 8) {
                AppIconTile(
                    systemName: symbol,
                    tint: AppColor.primary,
                    background: AppColor.primaryContainer,
                    size: 46,
                    cornerRadius: 14
                )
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
                        onOpenChat("从\(originCityLabel)出发，有哪些适合周末两三天的周边城市推荐？")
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
                    Button { onOpenChat(item.prompt) } label: {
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

    // MARK: - My Trips Horizontal Card (Borderless)

    private var myTripsSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text("我的旅行")
                    .font(AppFont.sectionTitle)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button {
                    appState.selectedTab = .trips
                } label: {
                    HStack(spacing: 3) {
                        Text("全部行程")
                            .font(AppFont.labelMd)
                        Image(systemName: "chevron.right")
                            .font(AppFont.micro)
                    }
                    .foregroundStyle(AppColor.textSecondary)
                }
                .buttonStyle(.plain)
            }

            if let trip = featuredTrip {
                Button { onOpenTrip(trip) } label: {
                    AppCard(padding: 12, cornerRadius: AppRadius.xl, style: .standard) {
                        HStack(spacing: 14) {
                            TravelIllustrationView(
                                scene: .resolve(themeName: trip.themeName, routeSummary: trip.routeSummary),
                                remoteURL: trip.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                            )
                            .frame(width: 96, height: 78)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                            VStack(alignment: .leading, spacing: 6) {
                                Text(trip.themeName ?? trip.title)
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                    .lineLimit(1)

                                Text("\(trip.routeSummary) · \(trip.totalDays)天\(max(1, trip.totalDays - 1))晚")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                                    .lineLimit(1)

                                AppTag(
                                    trip.isOngoing ? "进行中" : "待出发",
                                    icon: trip.isOngoing ? "figure.walk" : "calendar",
                                    tone: .secondary
                                )
                            }

                            Spacer(minLength: 4)

                            Image(systemName: "chevron.right")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textTertiary)
                        }
                    }
                }
                .buttonStyle(.plain)
            } else {
                Button { onOpenChat(nil) } label: {
                    AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
                        HStack(spacing: 14) {
                            AppIconTile(
                                systemName: "suitcase.rolling.fill",
                                tint: AppColor.primary,
                                background: AppColor.primaryContainer,
                                size: 48,
                                cornerRadius: 14
                            )
                            VStack(alignment: .leading, spacing: 4) {
                                Text("开启第一趟轻旅")
                                    .font(AppFont.cardTitle)
                                    .foregroundStyle(AppColor.textPrimary)
                                Text("和轻旅 AI 聊聊目的地与天数")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textTertiary)
                        }
                    }
                }
                .buttonStyle(.plain)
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
