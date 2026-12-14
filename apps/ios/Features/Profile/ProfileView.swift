import SwiftUI

public struct ProfileView: View {
    @Environment(AppState.self) private var appState
    @State private var showPreferenceSheet = false
    @State private var showLogoutConfirm = false
    @State private var showServerConfig = false
    @State private var versionTapCount = 0
    @State private var lastVersionTapAt = Date.distantPast

    public init() {}

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                Text("我的")
                    .font(AppFont.headlineLg)
                    .foregroundStyle(AppColor.textPrimary)

                userHeaderCard
                travelStatsCard
                preferencesCard
                menuCard

                Button {
                    showLogoutConfirm = true
                } label: {
                    Text("退出登录")
                        .font(AppFont.labelLg)
                        .foregroundStyle(AppColor.error)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                                .stroke(AppColor.borderSubtle.opacity(0.85), lineWidth: 0.75)
                        )
                }
                .buttonStyle(.plain)
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 24)
        }
        .background(AppAmbientBackground())
        .refreshable {
            await appState.refreshTrips()
            await appState.refreshFootprints()
        }
        .task {
            await appState.refreshFootprints()
        }
        .sheet(isPresented: $showPreferenceSheet) {
            PreferenceEditorSheet()
                .compactFormSheet(height: 360, expandable: false)
        }
        .sheet(isPresented: $showServerConfig) {
            ServerConfigSheet()
                .compactFormSheet(height: 520)
        }
        .alert("确认退出登录？", isPresented: $showLogoutConfirm) {
            Button("取消", role: .cancel) {}
            Button("退出登录", role: .destructive) {
                Task { await appState.logout() }
            }
        } message: {
            Text("退出后需要重新输入账号密码登录。")
        }
    }

    private var userHeaderCard: some View {
        VStack(alignment: .leading, spacing: 12) {
            // V2.1 S17 Mandatory Travel Identity Hero Banner (illus_journey, 354×137)
            ZStack(alignment: .bottomLeading) {
                TravelIllustrationView(scene: .journey)
                    .frame(height: 137)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                LinearGradient(
                    colors: [.clear, AppColor.textPrimary.opacity(0.50)],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(height: 70)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                HStack(spacing: 12) {
                    Circle()
                        .fill(Color.white)
                        .frame(width: 46, height: 46)
                        .overlay(
                            Text(String((appState.currentUser.displayName.isEmpty ? "旅" : appState.currentUser.displayName).prefix(1)))
                                .font(.system(size: 18, weight: .bold))
                                .foregroundStyle(AppColor.primary)
                        )

                    VStack(alignment: .leading, spacing: 2) {
                        Text(appState.currentUser.displayName.isEmpty ? appState.currentUser.username : appState.currentUser.displayName)
                            .font(.system(size: 18, weight: .bold))
                            .foregroundStyle(.white)
                        HStack(spacing: 6) {
                            if !appState.currentUser.username.isEmpty {
                                Text("@\(appState.currentUser.username)")
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(.white.opacity(0.9))
                            }
                            if !appState.currentCity.isEmpty {
                                Text("· \(appState.currentCity)")
                                    .font(.system(size: 12, weight: .medium))
                                    .foregroundStyle(.white.opacity(0.9))
                            }
                        }
                    }
                    Spacer()
                }
                .padding(14)
            }
        }
    }

    private var travelStatsCard: some View {
        let cityCount = appState.footprintSummary?.visitedCityCount ?? 0
        let checkinCount = appState.footprintSummary?.confirmedCheckinCount ?? 0
        let photoCount = appState.footprintSummary?.photoCount ?? 0

        return AppCard(padding: 16, style: .standard) {
            HStack {
                statCell(value: "\(appState.trips.count)", label: "行程")
                Spacer()
                Divider().frame(height: 28)
                Spacer()
                statCell(value: "\(cityCount)", label: "点亮城市")
                Spacer()
                Divider().frame(height: 28)
                Spacer()
                statCell(value: "\(checkinCount)", label: "打卡")
                Spacer()
                Divider().frame(height: 28)
                Spacer()
                statCell(value: "\(photoCount)", label: "记忆")
            }
        }
    }

    private func statCell(value: String, label: String) -> some View {
        VStack(spacing: 3) {
            Text(value)
                .font(AppFont.monoMd)
                .foregroundStyle(AppColor.textPrimary)
            Text(label)
                .font(AppFont.labelSm)
                .foregroundStyle(AppColor.textSecondary)
        }
    }

    private var preferencesCard: some View {
        let prefs = appState.currentUser.preferences
        return AppCard(padding: 16, style: .standard) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("旅行偏好")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Button("调整") {
                        showPreferenceSheet = true
                    }
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.primary)
                }

                FlowLayout(spacing: 8) {
                    AppTag(transportLabel(prefs.transportPref), icon: "tram.fill", tone: .primary)
                    AppTag(paceLabel(prefs.pacePref), icon: "figure.walk", tone: .secondary)
                    AppTag(budgetLabel(prefs.budgetPref), icon: "yensign.circle", tone: .warning)
                }
            }
        }
    }

    private var menuCard: some View {
        AppCard(padding: 0, style: .standard) {
            VStack(spacing: 0) {
                menuRow(icon: "suitcase.rolling", title: "我的行程", trailing: "\(appState.trips.count) 条") {
                    appState.selectedTab = .trips
                }
                Divider().padding(.leading, 48)
                menuRow(icon: "map", title: "旅行足迹地图", trailing: "已点亮 \(appState.footprintSummary?.visitedCityCount ?? 0) 城") {
                    appState.selectedTab = .footprints
                }
                Divider().padding(.leading, 48)
                menuRow(icon: "slider.horizontal.3", title: "出行偏好设置", trailing: nil) {
                    showPreferenceSheet = true
                }
                Divider().padding(.leading, 48)
                menuRow(icon: "info.circle", title: "关于轻旅 AI", trailing: "v1.0.0") {
                    handleVersionTap()
                }
            }
        }
    }

    private func menuRow(icon: String, title: String, trailing: String?, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(.system(size: 16))
                    .foregroundStyle(AppColor.primary)
                    .frame(width: 24)
                Text(title)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                if let trailing {
                    Text(trailing)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textTertiary)
                }
                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(AppColor.textTertiary)
            }
            .padding(.horizontal, 16)
            .frame(height: 52)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func handleVersionTap() {
        let now = Date()
        if now.timeIntervalSince(lastVersionTapAt) > 2.5 {
            versionTapCount = 1
        } else {
            versionTapCount += 1
        }
        lastVersionTapAt = now
        if versionTapCount >= 5 {
            versionTapCount = 0
            showServerConfig = true
        }
    }

    private func transportLabel(_ code: String?) -> String {
        switch code {
        case "RAIL_FIRST": return "高铁优先"
        case "NO_FLIGHT": return "不坐飞机"
        default: return "交通灵活"
        }
    }

    private func paceLabel(_ code: String?) -> String {
        switch code {
        case "RELAXED": return "轻松慢游"
        case "INTENSIVE": return "充实高效"
        default: return "节奏适中"
        }
    }

    private func budgetLabel(_ code: String?) -> String {
        switch code {
        case "ECONOMY": return "经济省钱"
        case "COMFORT": return "舒适体验"
        default: return "性价比优先"
        }
    }
}

private struct PreferenceEditorSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var transportPref: String = "RAIL_FIRST"
    @State private var pacePref: String = "MODERATE"
    @State private var budgetPref: String = "MODERATE"
    @State private var isSaving = false
    @State private var errorMsg: String?

    var body: some View {
        NavigationStack {
            Form {
                Section("交通方式偏好") {
                    Picker("交通偏好", selection: $transportPref) {
                        Text("高铁优先").tag("RAIL_FIRST")
                        Text("交通灵活").tag("FLEXIBLE")
                        Text("不坐飞机").tag("NO_FLIGHT")
                    }
                    .pickerStyle(.segmented)
                }

                Section("行程节奏") {
                    Picker("游玩节奏", selection: $pacePref) {
                        Text("轻松").tag("RELAXED")
                        Text("适中").tag("MODERATE")
                        Text("充实").tag("INTENSIVE")
                    }
                    .pickerStyle(.segmented)
                }

                Section("预算倾向") {
                    Picker("预算倾向", selection: $budgetPref) {
                        Text("经济").tag("ECONOMY")
                        Text("适中").tag("MODERATE")
                        Text("舒适").tag("COMFORT")
                    }
                    .pickerStyle(.segmented)
                }

                if let errorMsg {
                    Text(errorMsg)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.error)
                }
            }
            .navigationTitle("调整旅行偏好")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isSaving ? "保存中…" : "保存") {
                        Task { await save() }
                    }
                    .disabled(isSaving)
                }
            }
            .onAppear {
                let p = appState.currentUser.preferences
                transportPref = p.transportPref ?? "RAIL_FIRST"
                pacePref = p.pacePref ?? "MODERATE"
                budgetPref = p.budgetPref ?? "MODERATE"
            }
        }
    }

    private func save() async {
        isSaving = true
        errorMsg = nil
        defer { isSaving = false }
        do {
            try await appState.updateUserPreferences(
                budgetPref: budgetPref,
                transportPref: transportPref,
                pacePref: pacePref
            )
            dismiss()
        } catch {
            errorMsg = error.localizedDescription
        }
    }
}
