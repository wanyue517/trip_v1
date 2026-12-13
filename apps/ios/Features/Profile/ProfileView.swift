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
                                Text("无需部署后端即可体验完整语音/地图选址/日期/推荐卡片链路")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        }
                        .tint(AppColor.primary)

                        Divider()

                        VStack(alignment: .leading, spacing: 6) {
                            Text("后端 API 地址")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textSecondary)
                            TextField("http://127.0.0.1:8080", text: $state.serverBaseURL)
                                .font(AppFont.bodySm)
                                .padding(12)
                                .background(AppColor.bgSoft)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                .textInputAutocapitalization(.never)
                                .autocorrectionDisabled()
                        }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 100)
        }
        .background(AppColor.bgPage)
    }
}
