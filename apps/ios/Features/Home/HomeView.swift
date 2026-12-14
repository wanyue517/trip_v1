import SwiftUI

/// Rebuilt Home Screen faithfully following `Qinglv-Home-V1-Design-Kit` (`home-v1-full.png` & `UI-SPEC.md`),
/// paired with Apple native translucent TabView and a fixed bottom AI composer adopting the kit's `.ai-input` pill.
public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showCityPicker = false
    @State private var banners: [HomeBannerItem] = []

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    // Exact Qinglv Home V1 Design Tokens (`docs/tokens.json` & `styles.css`)
    private let bgCanvas = Color(hex: 0xF8FAF9)
    private let brandTeal = Color(hex: 0x268578)
    private let inkPrimary = Color(hex: 0x192D35)
    private let inkMuted = Color(hex: 0x65757A)
    private let heroPanelBg = Color(hex: 0x243E39)
    private let heroEyebrow = Color(hex: 0xD3E8D9)
    private let heroSubtitle = Color(hex: 0xD6E2DD)
    private let cardBorder = Color(hex: 0xEDF0EE)
    private let linkTeal = Color(hex: 0x54796F)
    private let footprintBg = Color(hex: 0xEDF3EB)
    private let footprintNum = Color(hex: 0x367565)

    private var greetingPrefix: String {
        let hour = Calendar.current.component(.hour, from: Date())
        if hour < 11 { return "早安" }
        if hour < 18 { return "下午好" }
        return "晚上好"
    }

    private var featuredTrip: TripDetail? {
        appState.trips.first(where: { $0.state.uppercased() == "ACTIVE" })
            ?? appState.trips.first
    }

    private var plannedCityCount: Int {
        let visited = appState.footprintSummary?.visitedCityCount ?? 0
        if visited > 0 { return visited }
        let names = appState.trips.flatMap { $0.stops.filter { $0.role != "ORIGIN" }.map(\.displayName) }
        return Set(names).count
    }

    private var displayBanners: [HomeBannerItem] {
        if !banners.isEmpty { return banners }
        return [
            HomeBannerItem(
                id: -1,
                title: "晋善晋美，寻访山西古建",
                subtitle: "太原 · 平遥 · 大同 7日",
                imageUrl: nil,
                gradientStart: "#243E39",
                gradientEnd: "#268578",
                actionPrompt: "从\(appState.currentCity.isEmpty ? "西安" : appState.currentCity)去山西玩7天"
            ),
            HomeBannerItem(
                id: -2,
                title: "山城夜色，漫游巴蜀烟火",
                subtitle: "成都 · 乐山 · 重庆 5日",
                imageUrl: nil,
                gradientStart: "#243E39",
                gradientEnd: "#268578",
                actionPrompt: "想去成都和重庆玩5天，看大熊猫和吃美食"
            ),
            HomeBannerItem(
                id: -3,
                title: "烟雨江南，园林水乡慢游",
                subtitle: "南京 · 苏州 · 杭州 4日",
                imageUrl: nil,
                gradientStart: "#243E39",
                gradientEnd: "#268578",
                actionPrompt: "想去南京、苏州、杭州玩4天，节奏轻松"
            )
        ]
    }

    public var body: some View {
        ZStack {
            bgCanvas.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 24) {
                    // H01 Top Greeting + Departure City Pill
                    topGreetingHeader

                    // H02 Featured Inspiration Hero Card (16:9 Photo + Deep Forest-Teal Panel)
                    featuredHeroCarousel

                    // H03 4-Column Square Inspiration Grid
                    inspirationGridSection

                    // H05 My Journey Card
                    myJourneySection

                    // H06 Travel Footprint Card
                    footprintSection
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 20)
            }
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            // Fixed Bottom AI Input Bar adopting the kit's `.ai-input` style right above native glass TabView
            fixedBottomAiInputBar
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 10)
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
            .compactFormSheet(height: 460)
        }
    }

    // MARK: - H01 Greeting Header
    private var topGreetingHeader: some View {
        HStack(alignment: .center, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text("\(greetingPrefix)，\(appState.currentUser.displayName)")
                    .font(.system(size: 14, weight: .regular))
                    .foregroundStyle(inkMuted)
                    .lineLimit(1)

                Text("下一站，去远方")
                    .font(.system(size: 27, weight: .bold))
                    .tracking(-0.6)
                    .foregroundStyle(inkPrimary)
                    .lineLimit(1)
            }

            Spacer(minLength: 8)

            Button(action: { showCityPicker = true }) {
                HStack(spacing: 5) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(brandTeal)

                    Text(appState.currentCity.isEmpty ? (appState.isLocatingCity ? "定位中" : "选择城市") : appState.currentCity)
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(inkPrimary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)

                    Image(systemName: "chevron.down")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(inkMuted)
                }
                .padding(.horizontal, 12)
                .frame(minHeight: 42)
                .background(Color.white)
                .clipShape(Capsule())
                .overlay(
                    Capsule().stroke(cardBorder, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
        }
        .padding(.top, 4)
    }

    // MARK: - H02 Featured Hero Card (16:9 photo + #243E39 bottom text band)
    private var featuredHeroCarousel: some View {
        let items = displayBanners
        return TabView {
            ForEach(items) { banner in
                Button {
                    onOpenChat(banner.actionPrompt)
                } label: {
                    VStack(spacing: 0) {
                        heroPhoto(for: banner)
                            .frame(height: 198)
                            .frame(maxWidth: .infinity)
                            .clipped()
                            .allowsHitTesting(false)

                        VStack(alignment: .leading, spacing: 5) {
                            Text("本期精选 · 人文之旅")
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(heroEyebrow)
                                .lineLimit(1)

                            Text(banner.title)
                                .font(.system(size: 20, weight: .bold))
                                .tracking(-0.3)
                                .foregroundStyle(.white)
                                .lineLimit(1)

                            HStack(alignment: .center) {
                                Text(banner.subtitle ?? "")
                                    .font(.system(size: 14, weight: .regular))
                                    .foregroundStyle(heroSubtitle)
                                    .lineLimit(1)
                                Spacer()
                                Image(systemName: "arrow.up.right")
                                    .font(.system(size: 16, weight: .semibold))
                                    .foregroundStyle(.white)
                            }
                            .padding(.top, 2)
                        }
                        .padding(.horizontal, 16)
                        .padding(.top, 13)
                        .padding(.bottom, 15)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(heroPanelBg)
                    }
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .contentShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: items.count > 1 ? .automatic : .never))
        .frame(height: 306)
    }

    @ViewBuilder
    private func heroPhoto(for banner: HomeBannerItem) -> some View {
        if let img = banner.imageUrl, !img.isEmpty, let url = appState.apiClient.absoluteMediaURL(img) {
            AsyncImage(url: url) { phase in
                if case .success(let image) = phase {
                    image.resizable().scaledToFill()
                } else {
                    fallbackHeroImage(for: banner)
                }
            }
        } else {
            fallbackHeroImage(for: banner)
        }
    }

    @ViewBuilder
    private func fallbackHeroImage(for banner: HomeBannerItem) -> some View {
        if banner.title.contains("山西") || banner.title.contains("古建") || banner.id == -1 {
            Image("home_hero_pingyao")
                .resizable()
                .scaledToFill()
        } else if banner.title.contains("重庆") || banner.title.contains("巴蜀") {
            Image("home_trip_chongqing")
                .resizable()
                .scaledToFill()
        } else {
            TravelIllustrationView(
                scene: TravelIllustrationScene.resolve(themeName: banner.title, routeSummary: banner.subtitle)
            )
        }
    }

    // MARK: - H03 4-Column Square Inspiration Grid
    private var inspirationGridSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("寻找旅行灵感")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(inkPrimary)
                Spacer()
                Button {
                    onOpenChat("帮我推荐几个近期适合去的旅行目的地")
                } label: {
                    HStack(spacing: 2) {
                        Text("更多")
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(linkTeal)
                }
                .buttonStyle(.plain)
            }

            HStack(spacing: 9) {
                inspirationTile(asset: "home_cat_weekend", title: "周末出逃") {
                    onOpenChat("周末想坐高铁2小时内去周边轻松玩2天")
                }
                inspirationTile(asset: "home_cat_roadtrip", title: "自驾漫游") {
                    onOpenChat("想规划一条风景好的4天自驾环线")
                }
                inspirationTile(asset: "home_cat_destination", title: "目的地") {
                    onOpenChat("想去江南水乡慢游4天")
                }
                inspirationTile(asset: "home_cat_family", title: "亲子时光") {
                    onOpenChat("想带家人亲子轻松玩4天，看海或休闲度假")
                }
            }
        }
    }

    private func inspirationTile(asset: String, title: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            VStack(spacing: 8) {
                GeometryReader { geo in
                    Image(asset)
                        .resizable()
                        .aspectRatio(contentMode: .fill)
                        .frame(width: geo.size.width, height: geo.size.width)
                        .clipped()
                }
                .aspectRatio(1, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                .allowsHitTesting(false)

                Text(title)
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(inkPrimary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    // MARK: - H05 My Journey Section
    private var myJourneySection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("我的旅程")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(inkPrimary)
                Spacer()
                Button {
                    appState.selectedTab = .trips
                } label: {
                    HStack(spacing: 2) {
                        Text("全部行程")
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(linkTeal)
                }
                .buttonStyle(.plain)
            }

            if let trip = featuredTrip {
                Button {
                    onOpenTrip(trip)
                } label: {
                    HStack(spacing: 12) {
                        tripThumbnail(for: trip)
                            .frame(width: 86, height: 86)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .allowsHitTesting(false)

                        VStack(alignment: .leading, spacing: 4) {
                            Text(trip.themeName ?? trip.title)
                                .font(.system(size: 16, weight: .bold))
                                .foregroundStyle(inkPrimary)
                                .lineLimit(1)

                            Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                                .font(.system(size: 13, weight: .regular))
                                .foregroundStyle(inkMuted)
                                .lineLimit(1)

                            Text(trip.state == "ACTIVE" ? "继续今日行程" : "继续规划")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(Color(hex: 0x347C63))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 4)
                                .background(Color(hex: 0xE4F3EB))
                                .clipShape(Capsule())
                                .padding(.top, 3)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        Image(systemName: "chevron.right")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(Color(hex: 0x84918C))
                    }
                    .padding(10)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(cardBorder, lineWidth: 1)
                    )
                    .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(.plain)
            } else {
                Button {
                    onOpenChat(nil)
                } label: {
                    HStack(spacing: 12) {
                        Image("home_trip_chongqing")
                            .resizable()
                            .aspectRatio(contentMode: .fill)
                            .frame(width: 86, height: 86)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .allowsHitTesting(false)

                        VStack(alignment: .leading, spacing: 4) {
                            Text("开启第一段旅程")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundStyle(inkPrimary)
                            Text("告诉轻旅想去哪，生成多套顺路方案")
                                .font(.system(size: 13))
                                .foregroundStyle(inkMuted)
                                .lineLimit(1)
                            Text("立即规划")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(Color(hex: 0x347C63))
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 4)
                                .background(Color(hex: 0xE4F3EB))
                                .clipShape(Capsule())
                                .padding(.top, 3)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)

                        Image(systemName: "chevron.right")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(Color(hex: 0x84918C))
                    }
                    .padding(10)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(cardBorder, lineWidth: 1)
                    )
                }
                .buttonStyle(.plain)
            }
        }
    }

    @ViewBuilder
    private func tripThumbnail(for trip: TripDetail) -> some View {
        if trip.title.contains("重庆") || trip.routeSummary.contains("重庆") {
            Image("home_trip_chongqing")
                .resizable()
                .aspectRatio(contentMode: .fill)
        } else {
            TravelIllustrationView(
                scene: TravelIllustrationScene.resolve(
                    themeName: trip.themeName ?? trip.title,
                    routeSummary: trip.routeSummary,
                    primaryMode: trip.legs.first?.mode
                ),
                remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
            )
        }
    }

    // MARK: - H06 Travel Footprint Card (#EDF3EB soft sage card + right map graphic)
    private var footprintSection: some View {
        VStack(alignment: .leading, spacing: 12) {
            HStack {
                Text("旅行足迹")
                    .font(.system(size: 20, weight: .bold))
                    .foregroundStyle(inkPrimary)
                Spacer()
                Button {
                    appState.selectedTab = .footprints
                } label: {
                    HStack(spacing: 2) {
                        Text("点亮地图")
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .font(.system(size: 13, weight: .medium))
                    .foregroundStyle(linkTeal)
                }
                .buttonStyle(.plain)
            }

            Button {
                appState.selectedTab = .footprints
            } label: {
                HStack(alignment: .center, spacing: 8) {
                    VStack(alignment: .leading, spacing: 5) {
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            Text("\(plannedCityCount)")
                                .font(.system(size: 35, weight: .bold))
                                .monospacedDigit()
                                .foregroundStyle(footprintNum)
                            Text("座城市")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(footprintNum)
                        }

                        Text((appState.footprintSummary?.visitedCityCount ?? 0) > 0 ? "已点亮的城市足迹" : "计划探索的目的地")
                            .font(.system(size: 13, weight: .regular))
                            .foregroundStyle(Color(hex: 0x60766C))
                            .lineLimit(1)

                        Text("每一次出发，都值得记录")
                            .font(.system(size: 12, weight: .medium))
                            .foregroundStyle(Color(hex: 0x447966))
                            .lineLimit(1)
                            .padding(.top, 4)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)

                    Image("home_footprint_map")
                        .resizable()
                        .aspectRatio(contentMode: .fit)
                        .frame(width: 136)
                        .allowsHitTesting(false)
                }
                .padding(15)
                .frame(minHeight: 122)
                .background(footprintBg)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }

    // MARK: - Fixed Bottom AI Input Bar (adopting kit's `.ai-input` pill style above native glass TabView)
    private var fixedBottomAiInputBar: some View {
        Button(action: { onOpenChat(nil) }) {
            HStack(spacing: 10) {
                Text("说说你的旅行想法…")
                    .font(.system(size: 15, weight: .regular))
                    .foregroundStyle(Color(hex: 0x747D88))
                    .lineLimit(1)

                Spacer()

                Image("home_ai_mic")
                    .resizable()
                    .aspectRatio(contentMode: .fit)
                    .frame(width: 46, height: 46)
                    .allowsHitTesting(false)
            }
            .padding(.leading, 18)
            .padding(.trailing, 4)
            .frame(height: 54)
            .background(Color.white)
            .clipShape(Capsule())
            .overlay(
                Capsule()
                    .stroke(Color(hex: 0xE6ECE9), lineWidth: 1)
            )
            .shadow(color: Color(hex: 0x192D35).opacity(0.08), radius: 12, x: 0, y: 4)
            .contentShape(Capsule())
        }
        .buttonStyle(.plain)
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
                                .foregroundStyle(Color(hex: 0x268578))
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
                            .foregroundStyle(Color(hex: 0x268578))
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(14)
                    .background(Color(hex: 0xE4F3EB))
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
                                    .background(selected ? Color(hex: 0x268578) : AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .padding(AppSpacing.pageMargin)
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
