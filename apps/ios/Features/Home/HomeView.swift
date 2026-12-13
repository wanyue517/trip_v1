import SwiftUI

public struct HomeView: View {
    @Environment(AppState.self) private var appState
    @State private var showOriginPicker = false

    let onOpenChat: (String?) -> Void
    let onOpenTrip: (TripDetail) -> Void

    private let quickPresets: [(label: String, prompt: String)] = [
        ("想去成都和重庆", "想去成都和重庆玩，不坐飞机，想看大熊猫和吃美食"),
        ("武汉去成都 5 天", "从武汉出发去成都和重庆玩5天，不坐飞机，预算3000元"),
        ("江浙园林 3 日游", "想去南京和苏州玩3天，不去杭州，节奏轻松点")
    ]

    public var body: some View {
        ZStack {
            AppColor.bgPage.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: AppSpacing.xl) {
                    headerSection
                    aiHeroCard
                    recentTripSection
                    memoriesSection
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, AppSpacing.lg)
                .padding(.bottom, 108)
            }
        }
        .sheet(isPresented: $showOriginPicker) {
            OriginCitySheet(selectedCity: appState.currentUser.preferences.homeCity ?? "武汉") { city in
                appState.currentUser.preferences.homeCity = city
                showOriginPicker = false
            }
            .presentationDetents([.medium])
        }
    }

    private var headerSection: some View {
        HStack(alignment: .center) {
            VStack(alignment: .leading, spacing: 4) {
                Text("早安，\(appState.currentUser.displayName)")
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textSecondary)
                Text("下一站想去哪里")
                    .font(AppFont.headlineMd)
                    .foregroundStyle(AppColor.textPrimary)
            }
            Spacer()
            Button(action: { showOriginPicker = true }) {
                HStack(spacing: 4) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(AppColor.skyBlue)
                    Text("\(appState.currentUser.preferences.homeCity ?? "武汉") · 出发")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                }
                .padding(.horizontal, 14)
                .frame(height: 42)
                .background(Color.white)
                .clipShape(Capsule())
                .shadow(color: AppColor.textPrimary.opacity(0.06), radius: 8, x: 0, y: 3)
            }
            .buttonStyle(.plain)
        }
    }

    private var aiHeroCard: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                HStack(spacing: 6) {
                    Image(systemName: "sparkles")
                        .font(.system(size: 18, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                    Text("轻旅 AI 规划师")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                }
                Spacer()
                Button(action: { onOpenChat(nil) }) {
                    HStack(spacing: 4) {
                        Text("进入对话")
                            .font(AppFont.labelSm)
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .foregroundStyle(AppColor.primary)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(Color.white.opacity(0.92))
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }

            // Tapping the top input bar jumps directly into AI Chat
            Button(action: { onOpenChat(nil) }) {
                HStack(spacing: 10) {
                    Image(systemName: "mic.fill")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(AppColor.skyBlue)

                    Text("想去哪、玩几天、和谁一起…")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textTertiary)
                        .lineLimit(1)

                    Spacer()

                    Image(systemName: "arrow.up")
                        .font(.system(size: 17, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                        .background(AppColor.aiGradient01)
                        .clipShape(Circle())
                }
                .padding(.leading, 16)
                .padding(.trailing, 6)
                .frame(height: 54)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                .shadow(color: AppColor.textPrimary.opacity(0.06), radius: 10, x: 0, y: 4)
            }
            .buttonStyle(.plain)

            // Quick preset chips
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(quickPresets, id: \.label) { preset in
                        Button(action: {
                            onOpenChat(preset.prompt)
                        }) {
                            Text(preset.label)
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textPrimary)
                                .padding(.horizontal, 12)
                                .frame(height: 36)
                                .background(Color.white)
                                .clipShape(Capsule())
                                .shadow(color: AppColor.textPrimary.opacity(0.05), radius: 6, x: 0, y: 2)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .padding(AppSpacing.pageMargin)
        .background(AppColor.aiHeroBackground)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xxl, style: .continuous))
        .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 18, x: 0, y: 8)
    }

    @ViewBuilder
    private var recentTripSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text("最近行程")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button("全部行程") {
                    appState.selectedTab = .trips
                }
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.primary)
            }

            if let trip = appState.trips.first {
                AppCard {
                    VStack(alignment: .leading, spacing: AppSpacing.md) {
                        HStack(alignment: .top) {
                            VStack(alignment: .leading, spacing: 4) {
                                AppTag("待出发 · V\(trip.currentVersion)", icon: "calendar", tone: .primary)
                                Text(trip.title)
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                Text("\(trip.startDate ?? "灵活日期") · \(trip.totalDays)天")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                            Spacer()
                            if let minB = trip.budgetMin {
                                Text("¥\(Int(minB))起")
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.primary)
                            }
                        }

                        // Intercity nodes path strip
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                ForEach(Array(trip.stops.enumerated()), id: \.element.id) { idx, stop in
                                    if idx > 0 {
                                        Image(systemName: "tram.fill")
                                            .font(.system(size: 12))
                                            .foregroundStyle(AppColor.textTertiary)
                                    }
                                    Text(stop.source == "ai_recommended" ? "\(stop.displayName)(顺路)" : stop.displayName)
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(stop.source == "ai_recommended" ? AppColor.secondary : (stop.role == "ORIGIN" ? AppColor.textPrimary : AppColor.primary))
                                }
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 8)
                        }
                        .background(AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                        HStack {
                            Label("结构化路线已锁定", systemImage: "checkmark.circle.fill")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.success)
                            Spacer()
                            AppButton("继续查看", icon: "arrow.right", variant: .primary) {
                                onOpenTrip(trip)
                            }
                        }
                    }
                }
            }
        }
    }

    private var memoriesSection: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text("足迹与回忆")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button("打开足迹地图") {
                    appState.selectedTab = .footprints
                }
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.primary)
            }

            HStack(spacing: 12) {
                AppCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Image(systemName: "map.fill")
                                .font(.system(size: 22))
                                .foregroundStyle(AppColor.skyBlue)
                            Spacer()
                            AppTag("6 城", tone: .primary)
                        }
                        Text("城市足迹")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Text("18 次真实打卡")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }

                AppCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Image(systemName: "photo.on.rectangle.angled")
                                .font(.system(size: 22))
                                .foregroundStyle(AppColor.mintTeal)
                            Spacer()
                            AppTag("24 张", tone: .secondary)
                        }
                        Text("旅行相册")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Text("大理洱海回忆")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
        }
    }
}

private struct OriginCitySheet: View {
    let selectedCity: String
    let onSelect: (String) -> Void

    private let columns = [GridItem(.adaptive(minimum: 84), spacing: 10)]

    var body: some View {
        NavigationStack {
            ScrollView {
                LazyVGrid(columns: columns, spacing: 10) {
                    ForEach(DemoCatalog.cities) { city in
                        Button(action: { onSelect(city.name) }) {
                            Text(city.name)
                                .font(AppFont.labelLg)
                                .foregroundStyle(city.name == selectedCity ? .white : AppColor.textPrimary)
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(city.name == selectedCity ? AppColor.primary : AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .navigationTitle("选择常用出发城市")
            .navigationBarTitleDisplayMode(.inline)
        }
    }
}
