import SwiftUI
import AVKit

public struct CityMomentsSection: View {
    @Environment(AppState.self) private var appState

    let cityName: String
    let refreshToken: Int

    @State private var posts: [SocialPostItem] = []
    @State private var isLoading = false
    @State private var selectedPost: SocialPostItem?

    public init(cityName: String, refreshToken: Int = 0) {
        self.cityName = cityName
        self.refreshToken = refreshToken
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text("\(cityName) · 旅友动态")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                if isLoading {
                    ProgressView().scaleEffect(0.8)
                }
            }

            if !isLoading && posts.isEmpty {
                AppCard(padding: 18) {
                    HStack(spacing: 8) {
                        Image(systemName: "sparkles")
                            .foregroundStyle(AppColor.primary)
                        Text("暂无公开动态")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .center)
                }
            } else {
                LazyVStack(spacing: 12) {
                    ForEach(Array(posts.enumerated()), id: \.element.id) { idx, post in
                        momentCard(post: post, index: idx)
                    }
                }
            }
        }
        .task(id: "\(cityName)-\(refreshToken)") {
            await loadPosts()
        }
        .sheet(item: $selectedPost) { post in
            MomentDetailView(post: post) { updated in
                if let i = posts.firstIndex(where: { $0.id == updated.id }) {
                    posts[i] = updated
                }
            }
            .environment(appState)
        }
    }

    private func momentCard(post: SocialPostItem, index: Int) -> some View {
        AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    Circle()
                        .fill(AppColor.lavenderContainer)
                        .frame(width: 28, height: 28)
                        .overlay(
                            Text(String(post.authorName.prefix(1)))
                                .font(AppFont.captionBold)
                                .foregroundStyle(AppColor.onLavenderContainer)
                        )
                    Text(post.authorName)
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                    if let poi = post.poiTitle, !poi.isEmpty {
                        AppTag(poi, icon: "mappin", tone: .primary)
                    }
                    Spacer()
                }

                if !post.content.isEmpty {
                    Text(post.content)
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(4)
                }

                if !post.media.isEmpty {
                    mediaPreviewGrid(post.media)
                }

                HStack(spacing: 18) {
                    Button {
                        Task { await toggleLike(index: index) }
                    } label: {
                        Label("\(post.likeCount)", systemImage: post.likedByMe ? "heart.fill" : "heart")
                            .font(AppFont.captionBold)
                            .foregroundStyle(post.likedByMe ? AppColor.error : AppColor.textSecondary)
                    }
                    .buttonStyle(.plain)

                    Button {
                        selectedPost = post
                    } label: {
                        Label("\(post.commentCount)", systemImage: "bubble.right")
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .buttonStyle(.plain)

                    Button {
                        Task { await toggleBookmark(index: index) }
                    } label: {
                        Label("\(post.bookmarkCount)", systemImage: post.bookmarkedByMe ? "star.fill" : "star")
                            .font(AppFont.captionBold)
                            .foregroundStyle(post.bookmarkedByMe ? AppColor.warning : AppColor.textSecondary)
                    }
                    .buttonStyle(.plain)

                    Spacer()
                }
            }
            .contentShape(Rectangle())
            .onTapGesture {
                selectedPost = post
            }
        }
    }

    @ViewBuilder
    private func mediaPreviewGrid(_ media: [SocialMediaItem]) -> some View {
        let cols = media.count == 1 ? 1 : (media.count == 2 ? 2 : 3)
        LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 6), count: cols), spacing: 6) {
            ForEach(media.prefix(9)) { item in
                let rawUrl = item.mediaType == "VIDEO" ? (item.coverUrl ?? item.mediaUrl) : item.mediaUrl
                ZStack {
                    AsyncImage(url: appState.apiClient.absoluteMediaURL(rawUrl)) { phase in
                        if let img = phase.image {
                            img.resizable().scaledToFill()
                        } else {
                            AppColor.bgSoft
                        }
                    }
                    .frame(height: cols == 1 ? 180 : 96)
                    .clipped()
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                    if item.mediaType == "VIDEO" {
                        Image(systemName: "play.circle.fill")
                            .font(.system(size: 32))
                            .foregroundStyle(.white.opacity(0.92))
                            .shadow(radius: 4)
                    }
                }
            }
        }
    }

    private func loadPosts() async {
        isLoading = true
        defer { isLoading = false }
        if let list = try? await appState.apiClient.fetchPublicMoments(cityName: cityName, limit: 12) {
            posts = list
        }
    }

    private func toggleLike(index: Int) async {
        guard posts.indices.contains(index) else { return }
        let next = !posts[index].likedByMe
        if let res = try? await appState.apiClient.togglePostLike(postId: posts[index].id, like: next) {
            posts[index].likedByMe = res.active
            posts[index].likeCount = res.count
        }
    }

    private func toggleBookmark(index: Int) async {
        guard posts.indices.contains(index) else { return }
        let next = !posts[index].bookmarkedByMe
        if let res = try? await appState.apiClient.togglePostBookmark(postId: posts[index].id, bookmark: next) {
            posts[index].bookmarkedByMe = res.active
            posts[index].bookmarkCount = res.count
        }
    }
}

public struct MomentDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var post: SocialPostItem
    let onUpdate: (SocialPostItem) -> Void

    @State private var comments: [SocialCommentItem] = []
    @State private var commentInput = ""
    @State private var replyTarget: SocialCommentItem?
    @State private var showReportSheet = false
    @State private var reportFeedback: String?

    public init(post: SocialPostItem, onUpdate: @escaping (SocialPostItem) -> Void) {
        _post = State(initialValue: post)
        self.onUpdate = onUpdate
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: post.poiTitle ?? post.cityName ?? "动态详情", onBack: { dismiss() }) {
                    Menu {
                        Button(role: .destructive) {
                            showReportSheet = true
                        } label: {
                            Label("举报内容", systemImage: "exclamationmark.bubble")
                        }
                    } label: {
                        Image(systemName: "ellipsis")
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textPrimary)
                            .frame(width: 36, height: 36)
                            .background(AppColor.surfaceCard)
                            .clipShape(Circle())
                    }
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.md) {
                        if let fb = reportFeedback {
                            Text(fb)
                                .font(AppFont.captionBold)
                                .foregroundStyle(AppColor.primary)
                                .padding(10)
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .background(AppColor.primaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }

                        if !post.media.isEmpty {
                            mediaCarouselView
                        }

                        AppCard(padding: 14) {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack {
                                    Text(post.authorName)
                                        .font(AppFont.cardTitle)
                                    if let poi = post.poiTitle, !poi.isEmpty {
                                        AppTag(poi, icon: "mappin", tone: .primary)
                                    }
                                    Spacer()
                                }
                                Text(post.content)
                                    .font(AppFont.bodyMd)
                                    .foregroundStyle(AppColor.textPrimary)
                                    .lineSpacing(4)
                            }
                        }

                        // Comments
                        VStack(alignment: .leading, spacing: 10) {
                            Text("评论 (\(comments.count))")
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)

                            ForEach(comments) { c in
                                AppCard(padding: 12) {
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack {
                                            Text(c.authorName)
                                                .font(AppFont.captionBold)
                                                .foregroundStyle(AppColor.textPrimary)
                                            if let replyTo = c.replyToName, !replyTo.isEmpty {
                                                Text("回复 \(replyTo)")
                                                    .font(AppFont.caption)
                                                    .foregroundStyle(AppColor.primary)
                                            }
                                            Spacer()
                                            Button("回复") {
                                                replyTarget = c
                                            }
                                            .font(AppFont.caption)
                                            .foregroundStyle(AppColor.textSecondary)
                                        }
                                        Text(c.content)
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                }
                            }
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.sm)
                }

                // Bottom Interaction & Comment Bar
                VStack(spacing: 6) {
                    if let target = replyTarget {
                        HStack {
                            Text("回复 \(target.authorName)")
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.primary)
                            Spacer()
                            Button("取消") { replyTarget = nil }
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .padding(.horizontal, 14)
                    }
                    HStack(spacing: 10) {
                        TextField("写评论…", text: $commentInput)
                            .font(AppFont.bodySm)
                            .padding(.horizontal, 12)
                            .frame(height: 36)
                            .background(AppColor.bgSoft)
                            .clipShape(Capsule())

                        Button {
                            Task { await sendComment() }
                        } label: {
                            Text("发送")
                                .font(AppFont.captionBold)
                                .foregroundStyle(.white)
                                .padding(.horizontal, 14)
                                .frame(height: 34)
                                .background(commentInput.trimmingCharacters(in: .whitespaces).isEmpty ? AppColor.textTertiary.opacity(0.4) : AppColor.primary)
                                .clipShape(Capsule())
                        }
                        .disabled(commentInput.trimmingCharacters(in: .whitespaces).isEmpty)

                        Button {
                            Task {
                                if let res = try? await appState.apiClient.togglePostLike(postId: post.id, like: !post.likedByMe) {
                                    post.likedByMe = res.active
                                    post.likeCount = res.count
                                    onUpdate(post)
                                }
                            }
                        } label: {
                            Image(systemName: post.likedByMe ? "heart.fill" : "heart")
                                .foregroundStyle(post.likedByMe ? AppColor.error : AppColor.textSecondary)
                        }

                        Button {
                            Task {
                                if let res = try? await appState.apiClient.togglePostBookmark(postId: post.id, bookmark: !post.bookmarkedByMe) {
                                    post.bookmarkedByMe = res.active
                                    post.bookmarkCount = res.count
                                    onUpdate(post)
                                }
                            }
                        } label: {
                            Image(systemName: post.bookmarkedByMe ? "star.fill" : "star")
                                .foregroundStyle(post.bookmarkedByMe ? AppColor.warning : AppColor.textSecondary)
                        }
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 8)
                }
                .background(AppColor.surfaceCard)
            }
        }
        .task {
            comments = (try? await appState.apiClient.fetchPostComments(postId: post.id)) ?? []
        }
        .confirmationDialog("选择举报原因", isPresented: $showReportSheet, titleVisibility: .visible) {
            Button("广告引流") { Task { await report("SPAM_AD") } }
            Button("违规低俗") { Task { await report("INAPPROPRIATE") } }
            Button("虚假误导") { Task { await report("FAKE_INFO") } }
            Button("恶意攻击") { Task { await report("HARASSMENT") } }
            Button("取消", role: .cancel) {}
        }
    }

    private var mediaCarouselView: some View {
        TabView {
            ForEach(post.media) { item in
                mediaSlide(item)
            }
        }
        .frame(height: 264)
        .tabViewStyle(.page(indexDisplayMode: .automatic))
    }

    @ViewBuilder
    private func mediaSlide(_ item: SocialMediaItem) -> some View {
        if item.mediaType == "VIDEO", let url = appState.apiClient.absoluteMediaURL(item.mediaUrl) {
            VideoPlayer(player: AVPlayer(url: url))
                .frame(height: 260)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        } else {
            AsyncImage(url: appState.apiClient.absoluteMediaURL(item.mediaUrl)) { phase in
                if let img = phase.image {
                    img.resizable().scaledToFill()
                } else {
                    AppColor.bgSoft
                }
            }
            .frame(height: 260)
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        }
    }

    private func sendComment() async {
        let text = commentInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty else { return }
        if let created = try? await appState.apiClient.addPostComment(
            postId: post.id,
            content: text,
            rootCommentId: replyTarget?.rootCommentId ?? replyTarget?.id,
            replyToName: replyTarget?.authorName
        ) {
            comments.append(created)
            post.commentCount += 1
            onUpdate(post)
            commentInput = ""
            replyTarget = nil
        }
    }

    private func report(_ reason: String) async {
        if let res = try? await appState.apiClient.submitSocialReport(targetType: "POST", targetId: post.id, reasonCode: reason) {
            reportFeedback = res.message
        }
    }
}
