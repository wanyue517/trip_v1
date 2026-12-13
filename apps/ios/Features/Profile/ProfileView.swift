import SwiftUI

public struct FootprintPlaceholderView: View {
    public var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                Text("旅行足迹")
                    .font(AppFont.headlineLg)
                    .foregroundStyle(AppColor.textPrimary)

                AppCard {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack {
                            Image(systemName: "map.fill")
                                .font(.system(size: 28))
                                .foregroundStyle(AppColor.skyBlue)
                            VStack(alignment: .leading) {
                                Text("已点亮 6 座城市")
                                    .font(AppFont.titleLg)
                                Text("18 次真实打卡 · 24 张旅行照片")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        }
                        Text("按排期计划，足迹聚合、EXIF 相册补录与私密打卡将在 Milestone 3 完整接入。")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textTertiary)
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
        }
        .background(AppColor.bgPage)
    }
}

public struct ProfileView: View {
    @Environment(AppState.self) private var appState
    @State private var isTesting = false
    @State private var connectionMessage: String?
    @State private var capabilities: SystemCapabilities?

    public var body: some View {
        @Bindable var state = appState
        ScrollView {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                Text("我的")
                    .font(AppFont.headlineLg)
                    .foregroundStyle(AppColor.textPrimary)

                AppCard {
                    HStack(spacing: 14) {
                        Circle()
                            .fill(AppColor.aiGradient01)
                            .frame(width: 56, height: 56)
                            .overlay(
                                Text(String(state.currentUser.displayName.prefix(1)))
                                    .font(AppFont.headlineMd)
                                    .foregroundStyle(.white)
                            )
                        VStack(alignment: .leading, spacing: 4) {
                            Text(state.currentUser.displayName)
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text("常用出发地：\(state.currentUser.preferences.homeCity ?? "武汉")")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        Spacer()
                    }
                }

                AppCard {
                    VStack(alignment: .leading, spacing: 14) {
                        Text("联调与服务配置")
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)

                        Toggle(isOn: $state.useOfflineDemoMode) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("本地演示智能体模式")
                                    .font(AppFont.bodyLg)
                                Text("关闭后将直连下方 Java 后端与真实大模型 / 高德 API")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        }
                        .tint(AppColor.primary)

                        Divider()

                        VStack(alignment: .leading, spacing: 6) {
                            Text("后端 API 地址（真机请填电脑局域网 IP 或公网域名）")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textSecondary)
                            TextField("http://192.168.1.100:8080", text: $state.serverBaseURL)
                                .font(AppFont.bodySm)
                                .padding(12)
                                .background(AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                        }

                        AppButton("测试连接并登录后端", icon: "antenna.radiowaves.left.and.right", variant: .primary, fullWidth: true, isLoading: isTesting) {
                            Task { await testAndLoginBackend() }
                        }

                        if let cap = capabilities {
                            VStack(alignment: .leading, spacing: 6) {
                                HStack(spacing: 8) {
                                    AppTag(cap.aiLive ? "AI 已接入：\(cap.aiModel)" : "AI 模拟模式", tone: cap.aiLive ? .success : .neutral)
                                    AppTag(cap.mapLive ? "高德已接入" : "内置地图库", tone: cap.mapLive ? .success : .neutral)
                                }
                            }
                        }

                        if let msg = connectionMessage {
                            Text(msg)
                                .font(AppFont.bodySm)
                                .foregroundStyle(msg.contains("成功") ? AppColor.success : AppColor.error)
                        }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 100)
        }
        .background(AppColor.bgPage)
    }

    private func testAndLoginBackend() async {
        isTesting = true
        connectionMessage = nil
        defer { isTesting = false }
        do {
            let cap = try await appState.apiClient.fetchCapabilities()
            capabilities = cap
            let token = try await appState.apiClient.login(username: "linxia", password: "123456")
            appState.currentUser = token.user
            appState.useOfflineDemoMode = false
            connectionMessage = "连接并登录成功（已自动切换为真实后端模式）"
        } catch {
            connectionMessage = "连接失败：请确认后端已启动且地址可从手机访问"
        }
    }
}
