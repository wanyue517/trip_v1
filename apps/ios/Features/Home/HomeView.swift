import SwiftUI

public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showCityPicker = false
    @State private var draft = ""
    @FocusState private var composing: Bool
    @State private var banners: [HomeBannerItem] = []

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    private var greetingPrefix: String {
        let hour = Calendar.current.component(.hour, from: Date())
        if hour < 11 { return "早安" }
        if hour < 18 { return "下午好" }
        return "晚上好"
    }

    private var activeTrip: TripDetail? {
        appState.trips.first { $0.isOngoing }
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                HStack {
                    Text(appState.currentUser.displayName.isEmpty ? greetingPrefix : "\(greetingPrefix)，\(appState.currentUser.displayName)")
                        .font(AppFont.headlineMd)
                        .lineLimit(1)
                    Spacer(minLength: AppSpacing.sm)
                    Button { showCityPicker = true } label: {
                        HStack(spacing: AppSpacing.xs) {
                            AppVectorIcon(.pin, size: 16)
                            Text(appState.currentCity.isEmpty ? "出发地" : appState.currentCity)
                                .lineLimit(1)
                            Image(systemName: "chevron.down").font(.caption)
                        }
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.secondary)
                        .padding(.horizontal, AppSpacing.md)
                        .frame(minHeight: 44)
                        .background(AppColor.secondaryContainer, in: Capsule())
                    }
                }

                inspiration
                VStack(alignment: .leading, spacing: AppSpacing.md) {
                    Text("下一站，想去哪？").font(AppFont.headlineLg)
                    HStack(alignment: .top, spacing: AppSpacing.sm) {
                        idea("周末高铁", .train, AppColor.primary, AppColor.primaryContainer, "周末想坐高铁去周边玩两天")
                        idea("自驾漫游", .car, AppColor.secondary, AppColor.secondaryContainer, "想规划一条风景好的四天自驾环线")
                        idea("美食之旅", .food, AppColor.orange, AppColor.orangeContainer, "想去尝尝当地特色美食")
                        idea("亲子时光", .camera, AppColor.onLavenderContainer, AppColor.lavenderContainer, "带孩子去哪里度假好？")
                    }
                }
                Button { onOpenChat(nil) } label: {
                    HStack(spacing: AppSpacing.md) {
                        AppVectorIcon(.spark, size: 24)
                            .frame(width: 44, height: 44)
                            .background(AppColor.surfaceCard, in: Circle())
                        Text("轻旅 AI").font(AppFont.headlineMd)
                        Spacer(minLength: 0)
                        HStack(spacing: AppSpacing.xs) {
                            Text("规划旅行").font(AppFont.labelMd)
                            Image(systemName: "arrow.up.right").font(AppFont.labelSm)
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, AppSpacing.md)
                        .frame(minHeight: 44)
                        .background(AppColor.aiGradient01, in: Capsule())
                    }
                    .padding(AppSpacing.lg)
                    .foregroundStyle(AppColor.onLavenderContainer)
                    .background(AppColor.aiHeroBackground, in: RoundedRectangle(cornerRadius: AppRadius.xl))
                }
                if let trip = activeTrip {
                    Button { onOpenTrip(trip) } label: {
                        HStack(spacing: AppSpacing.md) {
                            TravelIllustrationView(
                                scene: .resolve(themeName: trip.themeName, routeSummary: trip.routeSummary),
                                remoteURL: trip.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                            )
                            .frame(width: 76, height: 72)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))
                            VStack(alignment: .leading, spacing: AppSpacing.xs) {
                                Text("进行中").foregroundStyle(AppColor.secondary).font(AppFont.labelSm)
                                Text(trip.themeName ?? trip.title).font(AppFont.titleLg).lineLimit(1)
                                Text(trip.routeSummary).font(AppFont.bodySm).lineLimit(2)
                            }
                            Spacer(minLength: 0)
                            Image(systemName: "chevron.right").foregroundStyle(AppColor.secondary)
                        }
                        .padding(AppSpacing.md)
                        .background(AppColor.secondaryContainer, in: RoundedRectangle(cornerRadius: AppRadius.lg))
                    }
                }
                Button { appState.selectedTab = .footprints } label: {
                    AppCard {
                        VStack(spacing: AppSpacing.md) {
                            HStack {
                                Text("旅行足迹").font(AppFont.titleLg)
                                Spacer()
                                Image(systemName: "chevron.right").foregroundStyle(AppColor.textSecondary)
                            }
                            HStack {
                                metric("城市", appState.footprintSummary?.visitedCityCount, AppColor.primary)
                                metric("打卡", appState.footprintSummary?.confirmedCheckinCount, AppColor.secondary)
                                metric("照片", appState.footprintSummary?.photoCount, AppColor.orange)
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.vertical, AppSpacing.md)
        }
        .background(AppAmbientBackground())
        .foregroundStyle(AppColor.textPrimary)
        .buttonStyle(.plain)
        .safeAreaInset(edge: .bottom, spacing: 0) {
            composer
        }
        .scrollDismissesKeyboard(.interactively)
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

    @ViewBuilder private var inspiration: some View {
        if banners.count > 1 {
            TabView {
                ForEach(banners) { banner in poster(banner) }
            }
            .tabViewStyle(.page(indexDisplayMode: .always))
            .frame(height: 168)
        } else {
            poster(banners.first)
        }
    }

    private func poster(_ banner: HomeBannerItem?) -> some View {
        Button { onOpenChat(banner?.actionPrompt ?? "最近适合去哪里旅行？") } label: {
            TravelIllustrationView(
                scene: .jiangnan,
                remoteURL: banner?.imageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
            .frame(height: 168)
            .overlay(alignment: .topLeading) {
                Text("精选灵感").font(AppFont.labelSm)
                    .padding(.horizontal, AppSpacing.md).padding(.vertical, AppSpacing.xs)
                    .background(AppColor.surfaceCard, in: Capsule()).padding(AppSpacing.md)
            }
            .overlay(alignment: .bottomLeading) {
                VStack(alignment: .leading, spacing: AppSpacing.xs) {
                    Text(banner?.title ?? "去看看，路上的风景").font(AppFont.headlineMd).lineLimit(2)
                    if let subtitle = banner?.subtitle, !subtitle.isEmpty {
                        Text(subtitle).font(AppFont.bodySm).lineLimit(1)
                    }
                }
                .foregroundStyle(.white)
                .padding(.horizontal, AppSpacing.lg)
                .padding(.top, AppSpacing.xl)
                .padding(.bottom, banners.count > 1 ? 32 : AppSpacing.md)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(LinearGradient(colors: [.clear, AppColor.textPrimary.opacity(0.84), AppColor.textPrimary.opacity(0.9)], startPoint: .top, endPoint: .bottom))
            }
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl))
            .contentShape(Rectangle())
        }
    }

    private func idea(_ title: String, _ icon: AppIconName, _ tint: Color, _ fill: Color, _ prompt: String) -> some View {
        Button { onOpenChat(prompt) } label: {
            VStack(spacing: AppSpacing.sm) {
                AppVectorIcon(icon, size: 24)
                    .foregroundStyle(tint)
                    .frame(width: 48, height: 48)
                    .background(fill, in: Circle())
                Text(title).font(AppFont.labelSm).lineLimit(1).minimumScaleFactor(0.9)
            }
            .frame(maxWidth: .infinity)
            .contentShape(Rectangle())
        }
    }

    private var composer: some View {
        let empty = draft.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
        return HStack(spacing: AppSpacing.sm) {
            TextField("想去哪里，玩几天？", text: $draft)
                .font(AppFont.bodyMd)
                .foregroundStyle(AppColor.textPrimary)
                .focused($composing)
                .submitLabel(.send)
                .onSubmit { if !empty { submitIdea() } }
            Button(action: submitIdea) {
                if empty {
                    VoiceGlow()
                } else {
                    Image(systemName: "arrow.up")
                        .font(AppFont.titleLg)
                        .foregroundStyle(.white)
                        .frame(width: 44, height: 44)
                        .background(AppColor.aiGradient01, in: Circle())
                }
            }
            .buttonStyle(.plain)
            .accessibilityLabel(empty ? "打开语音会话" : "发送")
        }
        .padding(.leading, AppSpacing.lg)
        .padding(6)
        .background(AppColor.surfaceCard, in: Capsule())
        .overlay(Capsule().stroke(composing ? AppColor.primary : AppColor.borderSubtle))
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.vertical, AppSpacing.sm)
        .background(AppColor.bgPage)
    }

    private func submitIdea() {
        let text = draft.trimmingCharacters(in: .whitespacesAndNewlines)
        composing = false
        draft = ""
        onOpenChat(text.isEmpty ? nil : text)
    }

    private func metric(_ title: String, _ value: Int?, _ color: Color) -> some View {
        VStack(spacing: AppSpacing.xs) {
            Text(value.map { String($0) } ?? "—").font(AppFont.monoMd).foregroundStyle(color)
            Text(title).font(AppFont.labelSm).foregroundStyle(AppColor.textSecondary)
        }
        .frame(maxWidth: .infinity)
        .accessibilityElement(children: .combine)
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
