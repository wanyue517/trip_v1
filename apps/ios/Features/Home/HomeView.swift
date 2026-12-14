import SwiftUI

public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showCityPicker = false
    @State private var banners: [HomeBannerItem] = []

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    private var activeTrip: TripDetail? {
        appState.trips.first(where: { $0.state.uppercased() == "ACTIVE" })
    }

    private var displayBanners: [HomeBannerItem] {
        if !banners.isEmpty { return banners }
        return [
            HomeBannerItem(id: -1, title: "晋善晋美 · 山西古建", subtitle: "太原 · 平遥 · 大同 7日", imageUrl: nil, gradientStart: "#1D63ED", gradientEnd: "#0D7A68", actionPrompt: "从西安去山西玩7天"),
            HomeBannerItem(id: -2, title: "川渝冬日漫游", subtitle: "成都 · 乐山 · 重庆 5日", imageUrl: nil, gradientStart: "#2563EB", gradientEnd: "#7C3AED", actionPrompt: "想去成都和重庆玩5天，看大熊猫和吃美食"),
            HomeBannerItem(id: -3, title: "江南园林慢游", subtitle: "南京 · 苏州 · 杭州 4日", imageUrl: nil, gradientStart: "#0D7A68", gradientEnd: "#1D63ED", actionPrompt: "想去南京和苏州玩4天，节奏轻松")
        ]
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            // Bold atmospheric top-to-bottom ambient background
            ZStack(alignment: .top) {
                AppColor.bgPage.ignoresSafeArea()
                AppColor.aiHeroBackground
                    .frame(height: 360)
                    .ignoresSafeArea(edges: .top)

                FlightArcDecoration(tint: AppColor.primary)
                    .frame(height: 160)
                    .padding(.top, 18)
            }

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 18) {
                    topBar
                    bannerCarousel
                    topQuickActions

                    // Only show ACTIVE (in-progress) trip on Home; all trips live in Trips tab & Profile
                    if let trip = activeTrip {
                        activeTripCard(trip: trip)
                    }
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 8)
                .padding(.bottom, 220)
            }

            // Amap-style bottom docked "下一站去哪玩" entry card right above the floating TabBar
            bottomAmapStyleEntry
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.bottom, 76)
        }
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

    private var topBar: some View {
        HStack(alignment: .center) {
            Button(action: { showCityPicker = true }) {
                HStack(spacing: 4) {
                    Image(systemName: "location.fill")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                    Text(appState.currentCity.isEmpty ? (appState.isLocatingCity ? "定位中" : "选择城市") : appState.currentCity)
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(AppColor.textSecondary)
                }
            }
            .buttonStyle(.plain)

            Spacer()

            Text("Hi，\(appState.currentUser.displayName)")
                .font(AppFont.bodySm)
                .foregroundStyle(AppColor.textSecondary)
        }
        .padding(.vertical, 4)
    }

    private var bannerCarousel: some View {
        TabView {
            ForEach(displayBanners) { banner in
                Button {
                    onOpenChat(banner.actionPrompt)
                } label: {
                    ZStack(alignment: .bottomLeading) {
                        if let img = banner.imageUrl, !img.isEmpty, let url = appState.apiClient.absoluteMediaURL(img) {
                            AsyncImage(url: url) { image in
                                image.resizable().scaledToFill()
                            } placeholder: {
                                bannerGradient(banner)
                            }
                        } else {
                            bannerGradient(banner)
                        }

                        FlightArcDecoration(tint: .white)
                            .frame(height: 110)

                        LinearGradient(
                            colors: [.clear, Color.black.opacity(0.45)],
                            startPoint: .top,
                            endPoint: .bottom
                        )

                        VStack(alignment: .leading, spacing: 4) {
                            Text(banner.title)
                                .font(AppFont.headlineMd)
                                .foregroundStyle(.white)
                            if let sub = banner.subtitle, !sub.isEmpty {
                                Text(sub)
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(.white.opacity(0.9))
                            }
                        }
                        .padding(18)
                    }
                    .frame(height: 152)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .automatic))
        .frame(height: 162)
    }

    private func bannerGradient(_ b: HomeBannerItem) -> some View {
        LinearGradient(
            colors: [
                Color(hex: parseHex(b.gradientStart) ?? 0x1D63ED),
                Color(hex: parseHex(b.gradientEnd) ?? 0x0D7A68)
            ],
            startPoint: .topLeading,
            endPoint: .bottomTrailing
        )
    }

    // Compact top quick actions with reserved CustomIconSlot (no colored-circle generic icon filler)
    private var topQuickActions: some View {
        HStack(spacing: 12) {
            quickActionButton(asset: "icon_ai_plan", symbol: "sparkles", label: "AI 规划") {
                onOpenChat(nil)
            }
            quickActionButton(asset: "icon_weekend", symbol: "tram", label: "周边2日") {
                onOpenChat("周末想坐高铁2小时内去周边轻松玩2天")
            }
            quickActionButton(asset: "icon_trips", symbol: "suitcase", label: "行程") {
                appState.selectedTab = .trips
            }
            quickActionButton(asset: "icon_footprints", symbol: "map", label: "足迹") {
                appState.selectedTab = .footprints
            }
        }
        .padding(.vertical, 10)
        .padding(.horizontal, 12)
        .background(.ultraThinMaterial)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                .stroke(Color.white.opacity(0.7), lineWidth: 0.75)
        )
    }

    private func quickActionButton(asset: String, symbol: String, label: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 5) {
                CustomIconSlot(assetName: asset, fallbackSymbol: symbol)
                Text(label)
                    .font(AppFont.labelSm)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)
            }
            .frame(maxWidth: .infinity)
        }
        .buttonStyle(.plain)
    }

    private func activeTripCard(trip: TripDetail) -> some View {
        TicketStubCard {
            HStack(alignment: .top) {
                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        PulsingStatusDot(color: AppColor.success)
                        Text(trip.title)
                            .font(AppFont.headlineMd)
                            .foregroundStyle(AppColor.textPrimary)
                    }
                    if let theme = trip.themeName, !theme.isEmpty {
                        FlowLayout(spacing: 6) {
                            TripThemeBanner(themeName: theme, colorHex: trip.themeColorHex)
                            if let topo = trip.routeTopology, !topo.isEmpty {
                                RouteTopologyBadge(topology: topo)
                            }
                        }
                    }
                    Text("\(trip.startDate ?? "") · 共 \(trip.totalDays) 天")
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                }
                Spacer()
                AppTag("进行中", tone: .success)
            }
        } bottom: {
            HStack(spacing: 6) {
                Image(systemName: "tram.fill")
                    .font(.system(size: 12))
                    .foregroundStyle(AppColor.primary)
                Text(trip.routeSummary)
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)
                Spacer()
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(AppColor.textTertiary)
            }
        }
        .contentShape(Rectangle())
        .onTapGesture { onOpenTrip(trip) }
    }

    // Amap-style bottom docked search/voice card
    private var bottomAmapStyleEntry: some View {
        AppCard(padding: 14, cornerRadius: AppRadius.xl, style: .elevated) {
            VStack(alignment: .leading, spacing: 10) {
                Button(action: { onOpenChat(nil) }) {
                    HStack(spacing: 10) {
                        Image(systemName: "mic.fill")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(AppColor.primary)

                        Text("下一站想去哪？")
                            .font(AppFont.bodyLg)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)

                        Spacer()

                        Image(systemName: "arrow.up")
                            .font(.system(size: 15, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 34, height: 34)
                            .background(AppColor.primary)
                            .clipShape(Circle())
                    }
                    .padding(.leading, 14)
                    .padding(.trailing, 6)
                    .frame(height: 46)
                    .background(AppColor.bgSoft)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                }
                .buttonStyle(.plain)

                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(["山西 7 日", "川渝 5 日", "江浙沪 4 日", "周末周边"], id: \.self) { label in
                            Button {
                                onOpenChat("想去\(label)玩")
                            } label: {
                                Text(label)
                                    .font(AppFont.labelSm)
                                    .foregroundStyle(AppColor.textSecondary)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .padding(.horizontal, 11)
                                    .frame(height: 28)
                                    .background(AppColor.bgSoft)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }
    }

    private func parseHex(_ raw: String?) -> UInt32? {
        guard let raw else { return nil }
        let clean = raw.trimmingCharacters(in: .whitespacesAndNewlines).replacingOccurrences(of: "#", with: "")
        return UInt32(clean, radix: 16)
    }
}

private struct LiveCitySwitcherSheet: View {
    @Environment(\.dismiss) private var dismiss
    @State private var searchText: String = ""
    let currentCity: String
    let isLocating: Bool
    let onAutoLocate: () -> Void
    let onSelectCity: (String) -> Void

    private var filteredCities: [PlaceCandidate] {
        let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
        if q.isEmpty { return DemoCatalog.cities }
        return DemoCatalog.cities.filter { $0.name.contains(q) || $0.province.contains(q) }
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .foregroundStyle(AppColor.textTertiary)
                        TextField("搜索城市", text: $searchText)
                            .font(AppFont.bodyMd)
                            .onSubmit {
                                let trimmed = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
                                if !trimmed.isEmpty { onSelectCity(trimmed) }
                            }
                    }
                    .padding(12)
                    .background(AppColor.bgSoft)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                    HStack {
                        HStack(spacing: 6) {
                            Image(systemName: "location.fill")
                                .foregroundStyle(AppColor.primary)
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
                            .foregroundStyle(AppColor.primary)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(14)
                    .background(AppColor.primaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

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
                                    .frame(height: 38)
                                    .background(selected ? AppColor.primary : AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .navigationTitle("切换城市")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }
}
