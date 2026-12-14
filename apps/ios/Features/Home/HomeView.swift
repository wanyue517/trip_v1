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

    private var greetingPrefix: String {
        let hour = Calendar.current.component(.hour, from: Date())
        if hour < 11 { return "早安" }
        if hour < 18 { return "下午好" }
        return "晚上好"
    }

    private var distinctCityCount: Int {
        let names = appState.trips.flatMap { $0.stops.filter { $0.role != "ORIGIN" }.map(\.displayName) }
        return Set(names).count
    }

    private var displayBanners: [HomeBannerItem] {
        if !banners.isEmpty { return banners }
        return [
            HomeBannerItem(id: -1, title: "江南水乡慢游", subtitle: "南京 · 苏州 · 杭州 4日", imageUrl: nil, gradientStart: "#2865DA", gradientEnd: "#087D68", actionPrompt: "想去南京、苏州、杭州玩4天，节奏轻松"),
            HomeBannerItem(id: -2, title: "晋善晋美 · 山西古建", subtitle: "太原 · 平遥 · 大同 7日", imageUrl: nil, gradientStart: "#B9512A", gradientEnd: "#7251C2", actionPrompt: "从西安去山西玩7天"),
            HomeBannerItem(id: -3, title: "巴蜀烟火慢游", subtitle: "成都 · 乐山 · 重庆 5日", imageUrl: nil, gradientStart: "#087D68", gradientEnd: "#2865DA", actionPrompt: "想去成都和重庆玩5天，看大熊猫和吃美食"),
            HomeBannerItem(id: -4, title: "胶东山海环线", subtitle: "青岛 · 威海 · 烟台 5日", imageUrl: nil, gradientStart: "#2865DA", gradientEnd: "#36B69A", actionPrompt: "想去青岛和威海看海玩5天")
        ]
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            // V2.0 airy pastel AI atmospheric canvas fading cleanly into #FAFBF9
            ZStack(alignment: .top) {
                AppColor.bgPage.ignoresSafeArea()
                VStack(spacing: 0) {
                    AppColor.aiHeroBackground
                        .frame(height: 360)
                    LinearGradient(
                        colors: [Color(hex: 0xE1F8EF).opacity(0.35), AppColor.bgPage],
                        startPoint: .top,
                        endPoint: .bottom
                    )
                    .frame(height: 80)
                }
                .ignoresSafeArea(edges: .top)
            }

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 20) {
                    topBar
                    bannerCarousel
                    heroQuestionSection
                    aiPlanCard

                    // V2.0 Rule: Only show ACTIVE (in-progress) trip on Home
                    if let trip = activeTrip {
                        activeTripSection(trip: trip)
                    }

                    footprintSummarySection
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 10)
                .padding(.bottom, 168)
            }

            // V2.0 docked white pill AI composer with glowing blue-purple mic CTA
            bottomVoicePillBar
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.bottom, 70)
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
        HStack(alignment: .firstTextBaseline) {
            Text("\(greetingPrefix)，\(appState.currentUser.displayName)")
                .font(.system(size: 25, weight: .bold))
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)

            Spacer(minLength: 8)

            Button(action: { showCityPicker = true }) {
                HStack(spacing: 4) {
                    Text(appState.currentCity.isEmpty ? (appState.isLocatingCity ? "定位中" : "选择城市") : "\(appState.currentCity)出发")
                        .font(.system(size: 13, weight: .semibold))
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                    Image(systemName: "chevron.down")
                        .font(.system(size: 11, weight: .semibold))
                }
                .foregroundStyle(AppColor.primary)
                .padding(.vertical, 6)
            }
            .buttonStyle(.plain)
        }
        .padding(.top, 4)
    }

    private var bannerCarousel: some View {
        TabView {
            ForEach(displayBanners) { banner in
                let scene = TravelIllustrationScene.resolve(themeName: banner.title, routeSummary: banner.subtitle)
                let remoteURL = banner.imageUrl.flatMap { $0.isEmpty ? nil : appState.apiClient.absoluteMediaURL($0) }
                Button {
                    onOpenChat(banner.actionPrompt)
                } label: {
                    ZStack(alignment: .topLeading) {
                        TravelIllustrationView(scene: scene, remoteURL: remoteURL)
                            .frame(height: 144)

                        // Bottom gradient for crisp white caption legibility
                        VStack {
                            Spacer()
                            LinearGradient(
                                colors: [.clear, AppColor.textPrimary.opacity(0.55)],
                                startPoint: .top,
                                endPoint: .bottom
                            )
                            .frame(height: 76)
                        }

                        // Top-left crisp white pill badge (02_home.svg)
                        Text("精选灵感")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(AppColor.secondary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Color.white)
                            .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            .padding(12)

                        VStack(alignment: .leading, spacing: 3) {
                            Spacer()
                            Text(banner.title)
                                .font(.system(size: 17, weight: .bold))
                                .foregroundStyle(.white)
                            if let sub = banner.subtitle, !sub.isEmpty {
                                Text(sub)
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(.white.opacity(0.92))
                            }
                        }
                        .padding(14)
                    }
                    .frame(height: 144)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .tabViewStyle(.page(indexDisplayMode: .automatic))
        .frame(height: 152)
    }

    private var heroQuestionSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("下一站，想去哪？")
                .font(.system(size: 26, weight: .bold))
                .foregroundStyle(AppColor.textPrimary)

            FlowLayout(spacing: 8) {
                pastelChip("周末高铁", fg: AppColor.primary, bg: AppColor.primaryContainer) {
                    onOpenChat("周末想坐高铁2小时内去周边轻松玩2天")
                }
                pastelChip("目的地灵感", fg: AppColor.secondary, bg: AppColor.secondaryContainer) {
                    onOpenChat("帮我推荐几个适合近期去的旅行城市")
                }
                pastelChip("亲子漫游", fg: AppColor.sunlightOrange, bg: AppColor.warningContainer) {
                    onOpenChat("想带家人轻松玩4天，节奏舒缓")
                }
                pastelChip("山西古建", fg: AppColor.onLavenderContainer, bg: AppColor.lavenderContainer) {
                    onOpenChat("想去山西玩7天")
                }
            }
        }
    }

    private func pastelChip(_ title: String, fg: Color, bg: Color, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            Text(title)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(fg)
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .padding(.horizontal, 14)
                .frame(height: 34)
                .background(bg)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private var aiPlanCard: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("让 AI 帮你规划")
                .font(AppFont.headlineMd)
                .foregroundStyle(AppColor.textPrimary)

            Button {
                onOpenChat(nil)
            } label: {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) {
                        Image(systemName: "sparkles")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(AppColor.onLavenderContainer)
                        Text("想去哪里，告诉轻旅")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                    }
                    Text("从城市、预算到每天怎么玩。")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)

                    HStack(spacing: 4) {
                        Text("输入旅行想法")
                        Image(systemName: "chevron.right")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(AppColor.onLavenderContainer)
                    .padding(.top, 6)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(AppColor.lavenderContainer)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }

    private func activeTripSection(trip: TripDetail) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("旅行中的你")
                    .font(AppFont.headlineMd)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button {
                    appState.selectedTab = .trips
                } label: {
                    Text("查看行程 ›")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                }
                .buttonStyle(.plain)
            }

            Button {
                onOpenTrip(trip)
            } label: {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(spacing: 8) {
                        Image(systemName: "suitcase.rolling")
                            .font(.system(size: 18, weight: .semibold))
                            .foregroundStyle(AppColor.secondary)
                        Text("\(trip.themeName ?? trip.title) · 旅行中")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                    }

                    Text("\(trip.routeSummary) · 共 \(trip.totalDays) 天")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)

                    HStack(spacing: 4) {
                        Text("继续今日行程")
                        Image(systemName: "chevron.right")
                            .font(.system(size: 12, weight: .semibold))
                    }
                    .font(.system(size: 14, weight: .semibold))
                    .foregroundStyle(AppColor.secondary)
                    .padding(.top, 4)
                }
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(16)
                .background(AppColor.secondaryContainer)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            }
            .buttonStyle(.plain)
        }
    }

    private var footprintSummarySection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("足迹与回忆")
                    .font(AppFont.headlineMd)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button {
                    appState.selectedTab = .footprints
                } label: {
                    Text("查看全部 ›")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                }
                .buttonStyle(.plain)
            }

            Button {
                appState.selectedTab = .footprints
            } label: {
                HStack(spacing: 0) {
                    statColumn(value: "\(distinctCityCount) 城", label: "计划城市")
                    Divider().frame(height: 36)
                    statColumn(value: "\(appState.trips.count) 段", label: "我的行程")
                    Divider().frame(height: 36)
                    statColumn(value: "\(appState.trips.filter { $0.state == "COMPLETED" }.count) 次", label: "已完成")
                }
                .frame(height: 68)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous)
                        .stroke(AppColor.borderSubtle, lineWidth: 1)
                )
            }
            .buttonStyle(.plain)
        }
    }

    private func statColumn(value: String, label: String) -> some View {
        VStack(spacing: 4) {
            Text(value)
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(AppColor.textPrimary)
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(AppColor.textSecondary)
        }
        .frame(maxWidth: .infinity)
    }

    // V2.0 docked white pill voice/text entry bar (02_home.svg)
    private var bottomVoicePillBar: some View {
        Button(action: { onOpenChat(nil) }) {
            HStack(spacing: 12) {
                Text("说说你的旅行想法…")
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)

                Spacer()

                ZStack {
                    Circle()
                        .fill(Color(hex: 0xB5A8F4).opacity(0.45))
                        .frame(width: 48, height: 48)
                    Circle()
                        .fill(AppColor.aiGradient01)
                        .frame(width: 40, height: 40)
                    Image(systemName: "mic.fill")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(.white)
                }
            }
            .padding(.leading, 18)
            .padding(.trailing, 5)
            .frame(height: 54)
            .background(Color.white)
            .clipShape(Capsule())
            .overlay(
                Capsule()
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
            .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 14, x: 0, y: 4)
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
