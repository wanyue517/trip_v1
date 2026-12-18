import SwiftUI
import PhotosUI
import AVFoundation

struct DraftMediaAttachment: Identifiable {
    let id = UUID()
    let isVideo: Bool
    let previewImage: UIImage
    let uploadData: Data
    let coverData: Data?
    let fileName: String
    let mimeType: String
    let width: Int
    let height: Int
    let durationSec: Int?
}

public struct MomentComposerView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let tripId: String?
    let cityName: String
    let availablePois: [String]
    let onPublished: (SocialPostItem) -> Void

    @State private var contentText = ""
    @State private var selectedPoi: String? = nil
    @State private var visibility: String = "PUBLIC"
    @State private var pickerItems: [PhotosPickerItem] = []
    @State private var attachments: [DraftMediaAttachment] = []
    @State private var isProcessingMedia = false
    @State private var isSubmitting = false
    @State private var errorMessage: String?

    public init(tripId: String?, cityName: String, availablePois: [String], onPublished: @escaping (SocialPostItem) -> Void) {
        self.tripId = tripId
        self.cityName = cityName
        self.availablePois = availablePois
        self.onPublished = onPublished
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "发布动态", onBack: { dismiss() }) {
                    Button {
                        Task { await publish() }
                    } label: {
                        Text(isSubmitting ? "发布中" : "发布")
                            .font(AppFont.labelMd)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 34)
                            .background(canPublish ? AppColor.primary : AppColor.textTertiary.opacity(0.4))
                            .clipShape(Capsule())
                    }
                    .disabled(!canPublish || isSubmitting || isProcessingMedia)
                    .buttonStyle(.plain)
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.md) {
                        if let err = errorMessage {
                            Text(err)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.error)
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(AppColor.errorContainer)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        AppCard(padding: 14) {
                            TextEditor(text: $contentText)
                                .frame(minHeight: 120)
                                .font(AppFont.bodyMd)
                                .scrollContentBackground(.hidden)
                                .overlay(alignment: .topLeading) {
                                    if contentText.isEmpty {
                                        Text("记录此刻的游玩体验…")
                                            .font(AppFont.bodyMd)
                                            .foregroundStyle(AppColor.textTertiary)
                                            .padding(.top, 8)
                                            .padding(.leading, 5)
                                            .allowsHitTesting(false)
                                    }
                                }
                        }

                        // Media Picker Grid
                        AppCard(padding: 14) {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack {
                                    Text("图片 / 视频")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.textPrimary)
                                    Spacer()
                                    if isProcessingMedia {
                                        ProgressView().scaleEffect(0.8)
                                    }
                                    PhotosPicker(
                                        selection: $pickerItems,
                                        maxSelectionCount: 9,
                                        matching: .any(of: [.images, .videos])
                                    ) {
                                        Label("添加媒体", systemImage: "photo.on.rectangle.angled")
                                            .font(AppFont.captionBold)
                                            .foregroundStyle(AppColor.primary)
                                    }
                                }

                                if !attachments.isEmpty {
                                    LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 8), count: 3), spacing: 8) {
                                        ForEach(attachments) { item in
                                            ZStack(alignment: .topTrailing) {
                                                Image(uiImage: item.previewImage)
                                                    .resizable()
                                                    .scaledToFill()
                                                    .frame(height: 92)
                                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                                    .overlay(alignment: .bottomLeading) {
                                                        if item.isVideo {
                                                            Image(systemName: "video.fill")
                                                                .font(.system(size: 11))
                                                                .foregroundStyle(.white)
                                                                .padding(4)
                                                                .background(.black.opacity(0.55))
                                                                .clipShape(Circle())
                                                                .padding(5)
                                                        }
                                                    }

                                                Button {
                                                    attachments.removeAll { $0.id == item.id }
                                                } label: {
                                                    Image(systemName: "xmark.circle.fill")
                                                        .font(.system(size: 18))
                                                        .foregroundStyle(.white, .black.opacity(0.6))
                                                }
                                                .padding(4)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Trip POI Tag Selector
                        if !availablePois.isEmpty {
                            AppCard(padding: 14) {
                                VStack(alignment: .leading, spacing: 10) {
                                    Label("标记景点 · \(cityName)", systemImage: "mappin.and.ellipse")
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.textPrimary)

                                    ScrollView(.horizontal, showsIndicators: false) {
                                        HStack(spacing: 8) {
                                            ForEach(availablePois, id: \.self) { poi in
                                                let active = selectedPoi == poi
                                                Button {
                                                    selectedPoi = active ? nil : poi
                                                } label: {
                                                    Text(poi)
                                                        .font(AppFont.captionBold)
                                                        .foregroundStyle(active ? .white : AppColor.textSecondary)
                                                        .padding(.horizontal, 12)
                                                        .frame(height: 30)
                                                        .background(active ? AppColor.primary : AppColor.bgSoft)
                                                        .clipShape(Capsule())
                                                }
                                                .buttonStyle(.plain)
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        // Visibility Picker
                        AppCard(padding: 14) {
                            HStack {
                                Label("可见范围", systemImage: "eye")
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(AppColor.textPrimary)
                                Spacer()
                                Picker("", selection: $visibility) {
                                    Text("公开").tag("PUBLIC")
                                    Text("同行人").tag("TRIP_MEMBERS")
                                    Text("仅自己").tag("PRIVATE")
                                }
                                .pickerStyle(.segmented)
                                .frame(width: 196)
                            }
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.sm)
                }
            }
        }
        .onChange(of: pickerItems) { _, newItems in
            guard !newItems.isEmpty else { return }
            Task { await loadPickerItems(newItems) }
        }
    }

    private var canPublish: Bool {
        !contentText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty || !attachments.isEmpty
    }

    private func loadPickerItems(_ items: [PhotosPickerItem]) async {
        isProcessingMedia = true
        errorMessage = nil
        defer {
            isProcessingMedia = false
            pickerItems = []
        }

        let limits = (try? await appState.apiClient.fetchStorageLimits())
            ?? StorageLimits(providerType: "LOCAL_DISK", directUploadEnabled: true, maxImageMb: 10, maxVideoMb: 40, maxVideoSec: 60)

        for item in items {
            if attachments.count >= 9 { break }
            if item.supportedContentTypes.contains(where: { $0.conforms(to: .movie) }) {
                if let data = try? await item.loadTransferable(type: Data.self) {
                    if let videoDraft = await compressAndBuildVideo(rawData: data, maxMb: limits.maxVideoMb, maxSec: limits.maxVideoSec) {
                        attachments = [videoDraft]
                        break
                    }
                }
            } else if let data = try? await item.loadTransferable(type: Data.self),
                      let uiImg = UIImage(data: data),
                      let compressed = compressImage(uiImg, maxEdge: 1600, maxBytes: min(limits.maxImageMb * 1024 * 1024, 1_500_000)) {
                attachments.append(DraftMediaAttachment(
                    isVideo: false,
                    previewImage: compressed.preview,
                    uploadData: compressed.data,
                    coverData: nil,
                    fileName: "img_\(Int(Date().timeIntervalSince1970))_\(attachments.count).jpg",
                    mimeType: "image/jpeg",
                    width: compressed.pixelWidth,
                    height: compressed.pixelHeight,
                    durationSec: nil
                ))
            }
        }
    }

    private func compressImage(
        _ image: UIImage,
        maxEdge: CGFloat,
        maxBytes: Int = 1_500_000
    ) -> (data: Data, preview: UIImage, pixelWidth: Int, pixelHeight: Int)? {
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
        let rendered = renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }

        for quality in [CGFloat(0.76), 0.62, 0.48] {
            if let jpg = rendered.jpegData(compressionQuality: quality), jpg.count <= maxBytes {
                return (jpg, rendered, Int(targetSize.width), Int(targetSize.height))
            }
        }
        guard let fallback = rendered.jpegData(compressionQuality: 0.42) else { return nil }
        return (fallback, rendered, Int(targetSize.width), Int(targetSize.height))
    }

    private func compressAndBuildVideo(rawData: Data, maxMb: Int, maxSec: Int) async -> DraftMediaAttachment? {
        let tmpIn = FileManager.default.temporaryDirectory.appendingPathComponent("in_\(UUID().uuidString).mp4")
        let tmpOut = FileManager.default.temporaryDirectory.appendingPathComponent("out_\(UUID().uuidString).mp4")
        let tmpOutMedium = FileManager.default.temporaryDirectory.appendingPathComponent("out_m_\(UUID().uuidString).mp4")
        defer {
            try? FileManager.default.removeItem(at: tmpIn)
            try? FileManager.default.removeItem(at: tmpOut)
            try? FileManager.default.removeItem(at: tmpOutMedium)
        }
        do {
            try rawData.write(to: tmpIn)
            let asset = AVURLAsset(url: tmpIn)
            let duration = try await asset.load(.duration)
            let sec = Int(CMTimeGetSeconds(duration))
            if sec > maxSec {
                errorMessage = "视频不能超过 \(maxSec) 秒"
                return nil
            }

            // Extract cover thumbnail (1x pixel scale, lightweight JPEG)
            let generator = AVAssetImageGenerator(asset: asset)
            generator.appliesPreferredTrackTransform = true
            let cgImg = try generator.copyCGImage(at: .zero, actualTime: nil)
            let coverUi = UIImage(cgImage: cgImg)
            let coverResult = compressImage(coverUi, maxEdge: 1080, maxBytes: 400_000)

            // Primary compression: 720p H.264 MP4 optimized for streaming
            let maxBytes = maxMb * 1024 * 1024
            var finalData = rawData
            if let exporter = AVAssetExportSession(asset: asset, presetName: AVAssetExportPreset1280x720) {
                exporter.outputURL = tmpOut
                exporter.outputFileType = .mp4
                exporter.shouldOptimizeForNetworkUse = true
                await exporter.export()
                if exporter.status == .completed, let exported = try? Data(contentsOf: tmpOut) {
                    finalData = exported
                }
            }
            // Secondary fallback compression if still over budget
            if finalData.count > maxBytes,
               let exporter = AVAssetExportSession(asset: asset, presetName: AVAssetExportPresetMediumQuality) {
                exporter.outputURL = tmpOutMedium
                exporter.outputFileType = .mp4
                exporter.shouldOptimizeForNetworkUse = true
                await exporter.export()
                if exporter.status == .completed, let exported = try? Data(contentsOf: tmpOutMedium) {
                    finalData = exported
                }
            }
            if finalData.count > maxBytes {
                errorMessage = "压缩后视频仍超过 \(maxMb) MB"
                return nil
            }

            return DraftMediaAttachment(
                isVideo: true,
                previewImage: coverResult?.preview ?? coverUi,
                uploadData: finalData,
                coverData: coverResult?.data,
                fileName: "vid_\(Int(Date().timeIntervalSince1970)).mp4",
                mimeType: "video/mp4",
                width: coverResult?.pixelWidth ?? Int(coverUi.size.width),
                height: coverResult?.pixelHeight ?? Int(coverUi.size.height),
                durationSec: max(1, sec)
            )
        } catch {
            errorMessage = "视频处理失败"
            return nil
        }
    }

    private func publish() async {
        isSubmitting = true
        errorMessage = nil
        defer { isSubmitting = false }

        do {
            var uploaded: [UploadedMediaPayload] = []
            for att in attachments {
                let mainRes = try await appState.apiClient.uploadMediaDirect(
                    data: att.uploadData,
                    fileName: att.fileName,
                    mimeType: att.mimeType,
                    bizScope: "SOCIAL",
                    width: att.width,
                    height: att.height,
                    durationSec: att.durationSec
                )
                var coverUrl: String? = nil
                if let cData = att.coverData {
                    let cRes = try await appState.apiClient.uploadMediaDirect(
                        data: cData,
                        fileName: "cover_\(Int(Date().timeIntervalSince1970)).jpg",
                        mimeType: "image/jpeg",
                        bizScope: "SOCIAL"
                    )
                    coverUrl = cRes.publicUrl
                }
                uploaded.append(UploadedMediaPayload(
                    assetId: mainRes.assetId,
                    mediaType: att.isVideo ? "VIDEO" : "IMAGE",
                    mediaUrl: mainRes.publicUrl,
                    coverUrl: coverUrl,
                    width: att.width,
                    height: att.height,
                    durationSec: att.durationSec
                ))
            }

            let created = try await appState.apiClient.createSocialPost(
                tripId: tripId,
                cityName: cityName,
                poiTitle: selectedPoi,
                title: nil,
                content: contentText.trimmingCharacters(in: .whitespacesAndNewlines),
                visibility: visibility,
                media: uploaded
            )
            onPublished(created)
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
