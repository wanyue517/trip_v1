import SwiftUI

public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showCityPicker = false

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    private let quickPresets: [(label: String, prompt: String)] = [
        ("成都 · 重庆 5 天", "想去成都和重庆玩5天，不坐飞机，看大熊猫和吃美食"),
        ("南京 · 苏州 3 天", "想去南京和苏州玩3天，不去杭州，节奏轻松点"),
        ("周末高铁 2 小时圈", "周末想坐高铁2小时内去周边轻松玩2天")
    ]

    public var body: some View {
        ZStack {
            AppColor.bgPage.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: AppSpacing.xl) {
                    topBar
                    aiHeroCard
                    recentTripSection
                    inspirationSection
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, AppSpacing.md)
                .padding(.bottom, 108)
            }
        }
        .sheet(isPresented: $showCityPicker) {
            LiveCitySwitcherSheet(
                currentCity: appState.currentCity,
                isLocating: appState.isLocatingCity,
                onAutoLocate: {
                    Task {
                        await appState.autoLocateCity(force: true)
                    }
                },
                onSelectCity: { city in
                    appState.selectCityManually(city)
                    showCityPicker = false
                }
            )
            .presentationDetents([.medium, .large])
        }
    }

    // Meituan-style clean top bar: live auto-located city on the left, clean greeting on the right
    private var topBar: some View {
        HStack(alignment: .center) {
            Button(action: { showCityPicker = true }) {
                HStack(spacing: 4) {
                    Image(systemName: "location.fill")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                    if appState.isLocatingCity && appState.currentCity.isEmpty {
                        Text("定位中…")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textSecondary)
                    } else {
                        Text(appState.currentCity.isEmpty ? "选择城市" : appState.currentCity)
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)
                    }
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

    // Single primary visual focus on Home: crisp elevated card, zero nested shadows
    private var aiHeroCard: some View {
        AppCard(padding: 18, cornerRadius: AppRadius.xl, style: .elevated) {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 4) {
                    Text("下一站想去哪里？")
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.textPrimary)
                    Text(
                        appState.currentCity.isEmpty
                            ? "说出想法，AI 为你排好顺路城际与每日日程"
                            : "默认从「\(appState.currentCity)」出发，也可在对话中随时更换"
                    )
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                }

                // Clean tonal input entry bar (no stacked shadow)
                Button(action: { onOpenChat(nil) }) {
                    HStack(spacing: 10) {
                        Image(systemName: "mic.fill")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(AppColor.primary)

                        Text("说说想去哪、玩几天，或直接按住说话…")
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textTertiary)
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
                    .frame(height: 48)
                    .background(AppColor.bgSoft)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                }
                .buttonStyle(.plain)

                // Flat quick presets
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(quickPresets, id: \.label) { preset in
                            Button(action: { onOpenChat(preset.prompt) }) {
                                Text(preset.label)
                                    .font(AppFont.labelSm)
                                    .foregroundStyle(AppColor.textSecondary)
                                    .padding(.horizontal, 12)
                                    .frame(height: 30)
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

    @ViewBuilder
    private var recentTripSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack {
                Text("我的行程")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button("全部") {
                    appState.selectedTab = .trips
                }
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.textSecondary)
            }

            if let trip = appState.trips.first {
                AppCard(padding: 16, style: .standard) {
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 4) {
                                Text(trip.title)
                                    .font(AppFont.headlineMd)
                                    .foregroundStyle(AppColor.textPrimary)
                                Text("\(trip.startDate ?? "灵活日期") · 共 \(trip.totalDays) 天")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                            Spacer()
                            VStack(alignment: .trailing, spacing: 4) {
                                if let minB = trip.budgetMin {
                                    Text("¥\(Int(minB))")
                                        .font(AppFont.monoMd)
                                        .foregroundStyle(AppColor.primary)
                                }
                                AppTag(trip.state == "ACTIVE" ? "进行中" : "待出发", tone: trip.state == "ACTIVE" ? .success : .neutral)
                            }
                        }

                        // Quiet tonal route strip
                        HStack(spacing: 6) {
                            Image(systemName: "tram.fill")
                                .font(.system(size: 12))
                                .foregroundStyle(AppColor.textTertiary)
                            Text(trip.routeSummary)
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.system(size: 12, weight: .semibold))
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .padding(.horizontal, 12)
                        .padding(.vertical, 9)
                        .background(AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture { onOpenTrip(trip) }
            } else {
                AppCard(padding: 16, style: .standard) {
                    HStack {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("还没有行程计划")
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text("告诉 AI 你的想法，几秒钟生成可对比的路线方案")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        Spacer()
                        Image(systemName: "plus.circle.fill")
                            .font(.system(size: 24))
                            .foregroundStyle(AppColor.primary)
                    }
                }
                .contentShape(Rectangle())
                .onTapGesture { onOpenChat(nil) }
            }
        }
    }

    private var inspirationSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("快捷入口")
                .font(AppFont.titleLg)
                .foregroundStyle(AppColor.textPrimary)

            HStack(spacing: 12) {
                quickTile(
                    icon: "map.fill",
                    tint: AppColor.secondary,
                    title: "旅行足迹",
                    subtitle: "查看点亮城市"
                ) {
                    appState.selectedTab = .footprints
                }
                quickTile(
                    icon: "sparkles",
                    tint: AppColor.primary,
                    title: "自由问答",
                    subtitle: "天气穿衣随时问"
                ) {
                    onOpenChat(nil)
                }
            }
        }
    }

    private func quickTile(icon: String, tint: Color, title: String, subtitle: String, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            AppCard(padding: 14, style: .standard) {
                HStack(spacing: 10) {
                    Image(systemName: icon)
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(tint)
                        .frame(width: 36, height: 36)
                        .background(tint.opacity(0.1))
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                    VStack(alignment: .leading, spacing: 2) {
                        Text(title)
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Text(subtitle)
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    Spacer(minLength: 0)
                }
            }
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
                        TextField("输入城市名搜索或直接添加…", text: $searchText)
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
                            Text(currentCity.isEmpty ? "当前未定位" : "当前位置：\(currentCity)")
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

                    Text("热门城市")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textSecondary)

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
            .navigationTitle("切换当前城市")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }
}
