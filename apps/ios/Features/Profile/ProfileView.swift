import SwiftUI

public struct ProfileView: View {
    @Environment(AppState.self) private var appState
    @State private var username: String = "linxia"
    @State private var password: String = "123456"
    @State private var displayName: String = ""
    @State private var inviteCode: String = "QINGLV2026"
    @State private var isRegisterMode = false
    @State private var isTesting = false
    @State private var connectionMessage: String?

    public init() {}

    public var body: some View {
        @Bindable var state = appState
        ScrollView(showsIndicators: false) {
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
                            HStack(spacing: 6) {
                                Text(state.currentUser.displayName)
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                AppTag(state.isLoggedIn ? "已登录" : "未登录", tone: state.isLoggedIn ? .success : .warning)
                            }
                            Text("账号：\(state.currentUser.username) · 当前定位：\(state.currentCity.isEmpty ? "自动定位中" : state.currentCity)")
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        Spacer()
                    }
                }

                AppCard {
                    VStack(alignment: .leading, spacing: 14) {
                        HStack {
                            Text("后端服务与三方能力")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            if let cap = state.capabilities {
                                AppTag(cap.aiLive ? "真实 AI" : "规则兜底", tone: cap.aiLive ? .success : .neutral)
                            }
                        }

                        VStack(alignment: .leading, spacing: 6) {
                            Text("后端基础 API 地址")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textSecondary)
                            TextField("https://trip.prixz.fun", text: $state.serverBaseURL)
                                .font(AppFont.bodySm)
                                .padding(12)
                                .background(AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                        }

                        if let cap = state.capabilities {
                            HStack(spacing: 8) {
                                AppTag(cap.aiLive ? "模型：\(cap.aiModel)" : "AI 模拟模式", tone: cap.aiLive ? .success : .neutral)
                                AppTag(cap.mapLive ? "高德已接入" : "内置地图库", tone: cap.mapLive ? .success : .neutral)
                            }
                        }

                        Toggle(isOn: $state.useOfflineDemoMode) {
                            VStack(alignment: .leading, spacing: 2) {
                                Text("离线演示模式（仅无网调试）")
                                    .font(AppFont.bodyMd)
                                Text("默认关闭，直连真实后端与大模型 API")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        }
                        .tint(AppColor.primary)

                        Divider()

                        Picker("模式", selection: $isRegisterMode) {
                            Text("账号登录").tag(false)
                            Text("邀请码注册").tag(true)
                        }
                        .pickerStyle(.segmented)

                        VStack(spacing: 10) {
                            TextField("用户名", text: $username)
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                                .padding(12)
                                .background(AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                            SecureField("密码", text: $password)
                                .padding(12)
                                .background(AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                            if isRegisterMode {
                                TextField("昵称", text: $displayName)
                                    .padding(12)
                                    .background(AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                TextField("邀请码", text: $inviteCode)
                                    .textInputAutocapitalization(.characters)
                                    .autocorrectionDisabled()
                                    .padding(12)
                                    .background(AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                            }
                        }

                        AppButton(
                            isRegisterMode ? "注册并连接后端" : "测试连接并登录后端",
                            icon: "antenna.radiowaves.left.and.right",
                            variant: .primary,
                            fullWidth: true,
                            isLoading: isTesting
                        ) {
                            Task { await connectAndAuthenticate() }
                        }

                        if state.isLoggedIn {
                            AppButton("退出当前账号", variant: .secondary, fullWidth: true) {
                                state.logout()
                                connectionMessage = "已退出登录"
                            }
                        }

                        if let msg = connectionMessage ?? state.connectionError {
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

    private func connectAndAuthenticate() async {
        isTesting = true
        connectionMessage = nil
        defer { isTesting = false }
        do {
            appState.useOfflineDemoMode = false
            let cap = try await appState.apiClient.fetchCapabilities()
            appState.capabilities = cap
            if isRegisterMode {
                let nick = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
                try await appState.register(
                    username: username.trimmingCharacters(in: .whitespacesAndNewlines),
                    password: password,
                    displayName: nick.isEmpty ? username : nick,
                    inviteCode: inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)
                )
                connectionMessage = "注册并连接成功（\(appState.serverBaseURL)）"
            } else {
                try await appState.login(
                    username: username.trimmingCharacters(in: .whitespacesAndNewlines),
                    password: password
                )
                connectionMessage = "连接并登录成功（\(appState.serverBaseURL)）"
            }
        } catch {
            connectionMessage = "连接失败：\(error.localizedDescription)"
        }
    }
}
