import SwiftUI
import PhotosUI

public struct ProfileEditView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var displayName: String = ""
    @State private var bio: String = ""
    @State private var departureHabit: String = "STANDARD"
    @State private var avatarUrl: String?
    @State private var coverUrl: String?

    @State private var avatarPickerItem: PhotosPickerItem?
    @State private var coverPickerItem: PhotosPickerItem?
    @State private var isUploadingAvatar = false
    @State private var isUploadingCover = false
    @State private var isSaving = false
    @State private var errorMessage: String?

    public init() {}

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "编辑资料", onBack: { dismiss() }) {
                    Button {
                        Task { await saveProfile() }
                    } label: {
                        Text(isSaving ? "保存中" : "保存")
                            .font(AppFont.labelMd)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 34)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                    }
                    .disabled(isSaving || isUploadingAvatar || isUploadingCover)
                    .buttonStyle(.plain)
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        if let err = errorMessage {
                            Text(err)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.error)
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(AppColor.errorContainer)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        // Cover Background Picker
                        VStack(alignment: .leading, spacing: 8) {
                            Text("主页背景图")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textSecondary)

                            PhotosPicker(selection: $coverPickerItem, matching: .images) {
                                Color.clear
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 150)
                                    .overlay {
                                        if let raw = coverUrl, !raw.isEmpty,
                                           let url = appState.apiClient.absoluteMediaURL(raw) {
                                            AsyncImage(url: url) { phase in
                                                if let img = phase.image {
                                                    img.resizable().scaledToFill()
                                                } else {
                                                    TravelIllustrationView(scene: .journey)
                                                }
                                            }
                                        } else {
                                            TravelIllustrationView(scene: .journey)
                                        }
                                    }
                                    .clipped()
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                                    .overlay(alignment: .bottomTrailing) {
                                        HStack(spacing: 5) {
                                            if isUploadingCover {
                                                ProgressView().tint(.white).scaleEffect(0.75)
                                            } else {
                                                Image(systemName: "photo")
                                                    .font(.system(size: 12, weight: .semibold))
                                            }
                                            Text(isUploadingCover ? "上传中" : "更换背景")
                                                .font(.system(size: 12, weight: .semibold))
                                        }
                                        .foregroundStyle(.white)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 6)
                                        .background(.black.opacity(0.55))
                                        .clipShape(Capsule())
                                        .padding(10)
                                    }
                            }
                            .buttonStyle(.plain)
                        }

                        // Avatar Picker
                        AppCard(padding: 16) {
                            HStack(spacing: 14) {
                                PhotosPicker(selection: $avatarPickerItem, matching: .images) {
                                    ZStack(alignment: .bottomTrailing) {
                                        Group {
                                            if let raw = avatarUrl, !raw.isEmpty,
                                               let url = appState.apiClient.absoluteMediaURL(raw) {
                                                AsyncImage(url: url) { phase in
                                                    if let img = phase.image {
                                                        img.resizable().scaledToFill()
                                                    } else {
                                                        avatarPlaceholder
                                                    }
                                                }
                                            } else {
                                                avatarPlaceholder
                                            }
                                        }
                                        .frame(width: 68, height: 68)
                                        .clipShape(Circle())

                                        Circle()
                                            .fill(AppColor.primary)
                                            .frame(width: 24, height: 24)
                                            .overlay {
                                                if isUploadingAvatar {
                                                    ProgressView().tint(.white).scaleEffect(0.6)
                                                } else {
                                                    Image(systemName: "camera.fill")
                                                        .font(.system(size: 11))
                                                        .foregroundStyle(.white)
                                                }
                                            }
                                    }
                                }
                                .buttonStyle(.plain)

                                VStack(alignment: .leading, spacing: 4) {
                                    Text("头像")
                                        .font(AppFont.cardTitle)
                                    Text(isUploadingAvatar ? "上传中…" : "点击头像更换")
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textSecondary)
                                }
                                Spacer()
                            }
                        }

                        // Nickname & Bio Fields
                        AppCard(padding: 16) {
                            VStack(alignment: .leading, spacing: 14) {
                                VStack(alignment: .leading, spacing: 6) {
                                    Text("昵称")
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(AppColor.textSecondary)
                                    TextField("输入昵称", text: $displayName)
                                        .font(AppFont.bodyMd)
                                        .padding(10)
                                        .background(AppColor.bgSoft)
                                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                }

                                VStack(alignment: .leading, spacing: 6) {
                                    Text("个性签名")
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(AppColor.textSecondary)
                                    TextField("写一句旅行签名…", text: $bio, axis: .vertical)
                                        .lineLimit(2...4)
                                        .font(AppFont.bodyMd)
                                        .padding(10)
                                        .background(AppColor.bgSoft)
                                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                }

                                VStack(alignment: .leading, spacing: 6) {
                                    Text("出发习惯")
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(AppColor.textSecondary)
                                    Picker("出发习惯", selection: $departureHabit) {
                                        Text("早起 08:00").tag("EARLY")
                                        Text("常规 09:00").tag("STANDARD")
                                        Text("晚起 10:30").tag("LATE")
                                    }
                                    .pickerStyle(.segmented)
                                }
                            }
                        }
                    }
                    .padding(AppSpacing.pageMargin)
                }
            }
        }
        .onAppear {
            displayName = appState.currentUser.displayName
            bio = appState.currentUser.bio ?? ""
            departureHabit = appState.currentUser.departureHabit ?? "STANDARD"
            avatarUrl = appState.currentUser.avatarUrl
            coverUrl = appState.currentUser.coverUrl
        }
        .onChange(of: avatarPickerItem) { _, item in
            guard let item else { return }
            Task { await uploadPickedImage(item: item, isAvatar: true) }
        }
        .onChange(of: coverPickerItem) { _, item in
            guard let item else { return }
            Task { await uploadPickedImage(item: item, isAvatar: false) }
        }
    }

    private var avatarPlaceholder: some View {
        Circle()
            .fill(AppColor.primaryContainer)
            .overlay(
                Text(String((displayName.isEmpty ? "旅" : displayName).prefix(1)))
                    .font(.system(size: 24, weight: .bold))
                    .foregroundStyle(AppColor.primary)
            )
    }

    private func uploadPickedImage(item: PhotosPickerItem, isAvatar: Bool) async {
        if isAvatar { isUploadingAvatar = true } else { isUploadingCover = true }
        errorMessage = nil
        defer {
            if isAvatar {
                isUploadingAvatar = false
                avatarPickerItem = nil
            } else {
                isUploadingCover = false
                coverPickerItem = nil
            }
        }

        do {
            guard let raw = try await item.loadTransferable(type: Data.self),
                  let uiImg = UIImage(data: raw),
                  let jpg = compressProfileImage(uiImg, maxEdge: isAvatar ? 600 : 1440) else {
                errorMessage = "图片读取失败"
                return
            }
            let res = try await appState.apiClient.uploadMediaDirect(
                data: jpg,
                fileName: "\(isAvatar ? "avatar" : "cover")_\(Int(Date().timeIntervalSince1970)).jpg",
                mimeType: "image/jpeg",
                bizScope: "PROFILE"
            )
            if isAvatar {
                avatarUrl = res.publicUrl
            } else {
                coverUrl = res.publicUrl
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func compressProfileImage(_ image: UIImage, maxEdge: CGFloat) -> Data? {
        let origW = image.size.width * image.scale
        let origH = image.size.height * image.scale
        let maxSide = max(origW, origH)
        let targetSize: CGSize
        if maxSide > maxEdge && maxSide > 0 {
            let ratio = maxEdge / maxSide
            targetSize = CGSize(width: max(1, (origW * ratio).rounded()), height: max(1, (origH * ratio).rounded()))
        } else {
            targetSize = CGSize(width: max(1, origW.rounded()), height: max(1, origH.rounded()))
        }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let rendered = renderer.image { _ in image.draw(in: CGRect(origin: .zero, size: targetSize)) }
        return rendered.jpegData(compressionQuality: 0.78)
    }

    private func saveProfile() async {
        isSaving = true
        errorMessage = nil
        defer { isSaving = false }
        do {
            let updated = try await appState.apiClient.updateMyProfile(
                displayName: displayName.trimmingCharacters(in: .whitespacesAndNewlines),
                avatarUrl: avatarUrl,
                coverUrl: coverUrl,
                bio: bio.trimmingCharacters(in: .whitespacesAndNewlines),
                departureHabit: departureHabit
            )
            appState.currentUser = updated
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
