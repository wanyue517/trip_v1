import SwiftUI

public struct AuthView: View {
    @Environment(AppState.self) private var appState

    @State private var isRegisterMode = false
    @State private var username: String = ""
    @State private var password: String = ""
    @State private var confirmPassword: String = ""
    @State private var displayName: String = ""
    @State private var inviteCode: String = ""
    @State private var showPassword = false
    @State private var isSubmitting = false
    @State private var errorMessage: String?

    // Secret 5-tap trigger on logo or title to open ServerConfigSheet
    @State private var secretTapCount = 0
    @State private var lastSecretTapAt = Date.distantPast
    @State private var showServerConfig = false

    public init() {}

    public var body: some View {
        ZStack {
            AppColor.bgPage.ignoresSafeArea()

            ScrollView(showsIndicators: false) {
                VStack(spacing: 28) {
                    brandHeader
                        .padding(.top, 44)

                    formCard
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.bottom, 40)
            }
        }
        .sheet(isPresented: $showServerConfig) {
            ServerConfigSheet()
                .presentationDetents([.medium, .large])
        }
    }

    private var brandHeader: some View {
        ZStack {
            FlightArcDecoration(tint: AppColor.primary)
                .frame(height: 110)

            VStack(spacing: 12) {
                Image(systemName: "airplane.departure")
                    .font(.system(size: 30, weight: .semibold))
                    .foregroundStyle(.white)
                    .frame(width: 68, height: 68)
                    .background(AppColor.primary)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
                    .shadow(color: AppColor.primary.opacity(0.22), radius: 12, x: 0, y: 6)
                    .contentShape(Rectangle())
                    .onTapGesture { handleSecretTap() }

                Text("轻旅 AI")
                    .font(AppFont.headlineLg)
                    .foregroundStyle(AppColor.textPrimary)
                    .contentShape(Rectangle())
                    .onTapGesture { handleSecretTap() }
            }
        }
    }

    private var formCard: some View {
        AppCard(padding: 20, cornerRadius: AppRadius.xl, style: .elevated) {
            VStack(alignment: .leading, spacing: 16) {
                Picker("认证模式", selection: $isRegisterMode) {
                    Text("账号登录").tag(false)
                    Text("邀请码注册").tag(true)
                }
                .pickerStyle(.segmented)
                .onChange(of: isRegisterMode) { _, _ in
                    errorMessage = nil
                }

                VStack(spacing: 12) {
                    inputRow(icon: "person", placeholder: "请输入用户名") {
                        TextField("请输入用户名", text: $username)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }

                    inputRow(icon: "lock", placeholder: "请输入密码") {
                        HStack {
                            if showPassword {
                                TextField("请输入密码", text: $password)
                                    .textInputAutocapitalization(.never)
                                    .autocorrectionDisabled()
                            } else {
                                SecureField("请输入密码", text: $password)
                            }
                            Button {
                                showPassword.toggle()
                            } label: {
                                Image(systemName: showPassword ? "eye.slash" : "eye")
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    if isRegisterMode {
                        inputRow(icon: "lock.rotation", placeholder: "请再次输入密码") {
                            SecureField("请再次输入密码", text: $confirmPassword)
                        }

                        inputRow(icon: "face.smiling", placeholder: "昵称（选填）") {
                            TextField("昵称（选填）", text: $displayName)
                        }

                        inputRow(icon: "ticket", placeholder: "请输入邀请码") {
                            TextField("请输入邀请码", text: $inviteCode)
                                .textInputAutocapitalization(.characters)
                                .autocorrectionDisabled()
                        }
                    }
                }

                if let errorMessage {
                    HStack(spacing: 6) {
                        Image(systemName: "exclamationmark.circle.fill")
                            .foregroundStyle(AppColor.error)
                        Text(errorMessage)
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.error)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(AppColor.errorContainer)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                }

                AppButton(
                    isRegisterMode ? "注册并进入" : "登录",
                    variant: .primary,
                    fullWidth: true,
                    isLoading: isSubmitting
                ) {
                    Task { await submitAuth() }
                }
                .padding(.top, 4)
            }
        }
    }

    private func inputRow<Content: View>(icon: String, placeholder: String, @ViewBuilder field: () -> Content) -> some View {
        HStack(spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 15))
                .foregroundStyle(AppColor.textTertiary)
                .frame(width: 20)
            field()
                .font(AppFont.bodyMd)
                .foregroundStyle(AppColor.textPrimary)
        }
        .padding(.horizontal, 14)
        .frame(height: 48)
        .background(AppColor.bgSoft)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
    }

    private func handleSecretTap() {
        let now = Date()
        if now.timeIntervalSince(lastSecretTapAt) > 2.5 {
            secretTapCount = 1
        } else {
            secretTapCount += 1
        }
        lastSecretTapAt = now

        if secretTapCount >= 5 {
            secretTapCount = 0
            showServerConfig = true
        }
    }

    private func submitAuth() async {
        let user = username.trimmingCharacters(in: .whitespacesAndNewlines)
        let pwd = password
        guard !user.isEmpty else {
            errorMessage = "请输入用户名"
            return
        }
        guard pwd.count >= 6 else {
            errorMessage = "密码长度至少为 6 位"
            return
        }

        if isRegisterMode {
            guard pwd == confirmPassword else {
                errorMessage = "两次输入的密码不一致"
                return
            }
            let code = inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)
            guard !code.isEmpty else {
                errorMessage = "请输入邀请码"
                return
            }
        }

        isSubmitting = true
        errorMessage = nil
        defer { isSubmitting = false }

        do {
            appState.useOfflineDemoMode = false
            if isRegisterMode {
                let nick = displayName.trimmingCharacters(in: .whitespacesAndNewlines)
                try await appState.register(
                    username: user,
                    password: pwd,
                    displayName: nick.isEmpty ? user : nick,
                    inviteCode: inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)
                )
            } else {
                try await appState.login(username: user, password: pwd)
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

/// Hidden developer / environment configuration sheet opened via 5 rapid taps on logo or title.
public struct ServerConfigSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var draftURL: String = ""
    private enum ServerEnvPreset: String, CaseIterable, Identifiable {
        case production = "PRODUCTION"
        case localLan = "LOCAL_LAN"
        case custom = "CUSTOM"

        var id: String { rawValue }

        var title: String {
            switch self {
            case .production: return "线上正式环境"
            case .localLan: return "本地调试环境（局域网）"
            case .custom: return "自定义地址"
            }
        }

        var presetURL: String? {
            switch self {
            case .production: return APIClient.defaultBaseURL
            case .localLan: return "http://192.168.0.101:8080"
            case .custom: return nil
            }
        }
    }

    @State private var selectedPreset: ServerEnvPreset = .production
    @State private var isProbing = false
    @State private var probeMessage: String?

    public init() {}

    public var body: some View {
        @Bindable var state = appState
        NavigationStack {
            Form {
                Section("环境选择") {
                    ForEach(ServerEnvPreset.allCases) { preset in
                        Button {
                            selectedPreset = preset
                            if let url = preset.presetURL {
                                draftURL = url
                                appState.serverBaseURL = url
                                probeMessage = nil
                            }
                        } label: {
                            HStack(spacing: 10) {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(preset.title)
                                        .font(AppFont.bodyMd)
                                        .foregroundStyle(AppColor.textPrimary)
                                    if let url = preset.presetURL {
                                        Text(url)
                                            .font(AppFont.labelSm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                }
                                Spacer()
                                if selectedPreset == preset {
                                    Image(systemName: "checkmark.circle.fill")
                                        .font(.system(size: 18))
                                        .foregroundStyle(AppColor.primary)
                                } else {
                                    Image(systemName: "circle")
                                        .font(.system(size: 18))
                                        .foregroundStyle(AppColor.textTertiary)
                                }
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)
                    }
                }

                Section("当前服务地址") {
                    TextField("https://trip.prixz.fun", text: $draftURL)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                        .keyboardType(.URL)
                        .onChange(of: draftURL) { _, newValue in
                            let cleaned = newValue.trimmingCharacters(in: .whitespacesAndNewlines)
                            if cleaned == ServerEnvPreset.production.presetURL {
                                selectedPreset = .production
                            } else if cleaned == ServerEnvPreset.localLan.presetURL {
                                selectedPreset = .localLan
                            } else {
                                selectedPreset = .custom
                            }
                        }
                }

                Section("服务探测") {
                    Button {
                        Task { await probeServer() }
                    } label: {
                        HStack {
                            Text("测试连接并检测 AI / 地图能力")
                            Spacer()
                            if isProbing { ProgressView() }
                        }
                    }

                    if let cap = state.capabilities {
                        HStack {
                            Text("大模型状态")
                            Spacer()
                            AppTag(cap.aiLive ? cap.aiModel : "规则模式", tone: cap.aiLive ? .success : .neutral)
                        }
                        HStack {
                            Text("高德地图")
                            Spacer()
                            AppTag(cap.mapLive ? "已接入" : "内置库", tone: cap.mapLive ? .success : .neutral)
                        }
                    }

                    if let probeMessage {
                        Text(probeMessage)
                            .font(AppFont.bodySm)
                            .foregroundStyle(probeMessage.contains("正常") ? AppColor.success : AppColor.error)
                    }
                }

                Section("调试选项") {
                    Toggle("离线演示模式（无后端调试）", isOn: $state.useOfflineDemoMode)
                    if state.useOfflineDemoMode {
                        Button("跳过登录进入演示界面") {
                            state.isLoggedIn = true
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle("环境与 API 配置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("保存") {
                        let cleaned = draftURL.trimmingCharacters(in: .whitespacesAndNewlines)
                        if !cleaned.isEmpty {
                            appState.serverBaseURL = cleaned
                        }
                        dismiss()
                    }
                }
            }
            .onAppear {
                draftURL = appState.serverBaseURL
                if draftURL == ServerEnvPreset.production.presetURL {
                    selectedPreset = .production
                } else if draftURL == ServerEnvPreset.localLan.presetURL {
                    selectedPreset = .localLan
                } else {
                    selectedPreset = .custom
                }
            }
        }
    }

    private func probeServer() async {
        let cleaned = draftURL.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleaned.isEmpty {
            appState.serverBaseURL = cleaned
        }
        isProbing = true
        probeMessage = nil
        defer { isProbing = false }
        do {
            let cap = try await appState.apiClient.fetchCapabilities()
            appState.capabilities = cap
            probeMessage = "连接正常（\(appState.serverBaseURL)）"
        } catch {
            probeMessage = "连接失败：\(error.localizedDescription)"
        }
    }
}
