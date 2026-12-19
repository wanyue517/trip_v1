import SwiftUI
import AVKit

public struct CityMomentsSection: View {
    @Environment(AppState.self) private var appState

    let cityName: String
    let poiTitle: String?
    let refreshToken: Int

    @State private var posts: [SocialPostItem] = []
    @State private var isLoading = false
    @State private var selectedPost: SocialPostItem?

    public init(cityName: String, poiTitle: String? = nil, refreshToken: Int = 0) {
        self.cityName = cityName
        self.poiTitle = poiTitle
        self.refreshToken = refreshToken
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text(poiTitleIsPresent ? "相关动态" : "\(cityName) · 旅友动态")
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
                let columns = splitWaterfallColumns(posts)
                HStack(alignment: .top, spacing: 10) {
                    LazyVStack(spacing: 10) {
                        ForEach(columns.left, id: \.post.id) { entry in
                            waterfallCard(post: entry.post, index: entry.index)
                        }
                    }
                    .frame(maxWidth: .infinity)

                    LazyVStack(spacing: 10) {
                        ForEach(columns.right, id: \.post.id) { entry in
                            waterfallCard(post: entry.post, index: entry.index)
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .task(id: "\(cityName)-\(poiTitle ?? "")-\(refreshToken)") {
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

    private struct IndexedPost {
        let index: Int
        let post: SocialPostItem
    }

    private func splitWaterfallColumns(_ items: [SocialPostItem]) -> (left: [IndexedPost], right: [IndexedPost]) {
        var left: [IndexedPost] = []
        var right: [IndexedPost] = []
        var leftHeight: CGFloat = 0
        var rightHeight: CGFloat = 0

        for (idx, post) in items.enumerated() {
            let est = estimatedCardHeight(post)
            if leftHeight <= rightHeight {
                left.append(IndexedPost(index: idx, post: post))
                leftHeight += est
            } else {
                right.append(IndexedPost(index: idx, post: post))
                rightHeight += est
            }
        }
        return (left, right)
    }

    private func coverHeight(for post: SocialPostItem) -> CGFloat {
        guard let first = post.media.first else { return 0 }
        if let w = first.width, let h = first.height, w > 0, h > 0 {
            let ratio = CGFloat(h) / CGFloat(w)
            let clamped = min(max(ratio, 0.88), 1.08)
            return (170 * clamped).rounded()
        }
        return first.mediaType == "VIDEO" ? 182 : 164
    }

    private func estimatedCardHeight(_ post: SocialPostItem) -> CGFloat {
        let mediaH = coverHeight(for: post)
        let textLines = min(3, max(1, Int(ceil(Double(post.content.count) / 14.0))))
        let textH: CGFloat = post.content.isEmpty ? 0 : CGFloat(textLines) * 18 + 10
        return mediaH + textH + 54
    }

    private func waterfallCard(post: SocialPostItem, index: Int) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            if let cover = post.media.first {
                let rawUrl = cover.mediaType == "VIDEO" ? (cover.coverUrl ?? cover.mediaUrl) : cover.mediaUrl
                let imgH = coverHeight(for: post)

                Color.clear
                    .frame(maxWidth: .infinity)
                    .frame(height: imgH)
                    .overlay {
                        AsyncImage(url: appState.apiClient.absoluteMediaURL(rawUrl)) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFill()
                            } else {
                                AppColor.bgSoft
                                    .overlay(
                                        Image(systemName: cover.mediaType == "VIDEO" ? "video" : "photo")
                                            .font(.system(size: 20))
                                            .foregroundStyle(AppColor.textTertiary)
                                    )
                            }
                        }
                    }
                    .clipped()
                .overlay(alignment: .topTrailing) {
                    if cover.mediaType == "VIDEO" {
                        HStack(spacing: 3) {
                            Image(systemName: "play.fill")
                                .font(.system(size: 9, weight: .bold))
                            if let sec = cover.durationSec, sec > 0 {
                                Text(formatDuration(sec))
                                    .font(.system(size: 10, weight: .semibold))
                            }
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3)
                        .background(.black.opacity(0.55))
                        .clipShape(Capsule())
                        .padding(7)
                    } else if post.media.count > 1 {
                        HStack(spacing: 3) {
                            Image(systemName: "square.on.square")
                                .font(.system(size: 9, weight: .semibold))
                            Text("\(post.media.count)")
                                .font(.system(size: 10, weight: .semibold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 3)
                        .background(.black.opacity(0.5))
                        .clipShape(Capsule())
                        .padding(7)
                    }
                }
                .overlay(alignment: .bottomLeading) {
                    if let poi = post.poiTitle, !poi.isEmpty {
                        HStack(spacing: 3) {
                            Image(systemName: "mappin")
                                .font(.system(size: 9, weight: .semibold))
                            Text(poi)
                                .font(.system(size: 10, weight: .medium))
                                .lineLimit(1)
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3)
                        .background(.black.opacity(0.48))
                        .clipShape(Capsule())
                        .padding(7)
                    }
                }
            }

            VStack(alignment: .leading, spacing: 8) {
                if post.media.isEmpty, let poi = post.poiTitle, !poi.isEmpty {
                    AppTag(poi, icon: "mappin", tone: .primary)
                }

                if !post.content.isEmpty {
                    Text(post.content)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(3)
                        .truncationMode(.tail)
                        .lineSpacing(2)
                        .multilineTextAlignment(.leading)
                }

                HStack(spacing: 6) {
                    Circle()
                        .fill(AppColor.lavenderContainer)
                        .frame(width: 18, height: 18)
                        .overlay(
                            Text(String(post.authorName.prefix(1)))
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(AppColor.onLavenderContainer)
                        )

                    Text(post.authorName)
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)

                    Spacer(minLength: 4)

                    Button {
                        Task { await toggleLike(index: index) }
                    } label: {
                        HStack(spacing: 3) {
                            Image(systemName: post.likedByMe ? "heart.fill" : "heart")
                                .font(.system(size: 11))
                            Text("\(post.likeCount)")
                                .font(.system(size: 11, weight: .medium))
                        }
                        .foregroundStyle(post.likedByMe ? AppColor.error : AppColor.textTertiary)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(10)
        }
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                .stroke(AppColor.borderSubtle.opacity(0.8), lineWidth: 0.75)
        )
        .shadow(color: Color.black.opacity(0.04), radius: 6, x: 0, y: 2)
        .contentShape(Rectangle())
        .onTapGesture {
            selectedPost = post
        }
    }

    private func formatDuration(_ sec: Int) -> String {
        let m = sec / 60
        let s = sec % 60
        return String(format: "%d:%02d", m, s)
    }

    private var poiTitleIsPresent: Bool {
        guard let p = poiTitle else { return false }
        return !p.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty
    }

    private func loadPosts() async {
        isLoading = true
        defer { isLoading = false }
        if let list = try? await appState.apiClient.fetchPublicMoments(
            cityName: cityName,
            poiTitle: poiTitleIsPresent ? poiTitle : nil,
            limit: 20
        ) {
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
}

public struct MomentDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var post: SocialPostItem
    let onUpdate: (SocialPostItem) -> Void

    @State private var comments: [SocialCommentItem] = []
    @State private var expandedThreads: Set<String> = []
    @State private var commentInput = ""
    @State private var replyTarget: SocialCommentItem?
    @State private var showReportSheet = false
    @State private var reportFeedback: String?

    public init(post: SocialPostItem, onUpdate: @escaping (SocialPostItem) -> Void) {
        _post = State(initialValue: post)
        self.onUpdate = onUpdate
    }

    private struct CommentThread: Identifiable {
        let parent: SocialCommentItem
        let replies: [SocialCommentItem]
        var id: String { parent.id }
    }

    private var commentThreads: [CommentThread] {
        var parents: [SocialCommentItem] = []
        var childrenByRoot: [String: [SocialCommentItem]] = [:]
        var parentIds = Set<String>()

        for c in comments {
            if let rootId = c.rootCommentId, !rootId.isEmpty, rootId != c.id {
                childrenByRoot[rootId, default: []].append(c)
            } else {
                parents.append(c)
                parentIds.insert(c.id)
            }
        }

        var threads = parents.map { p in
            CommentThread(parent: p, replies: childrenByRoot[p.id] ?? [])
        }

        // Preserve any orphan replies whose parent was removed
        for (rootId, orphans) in childrenByRoot where !parentIds.contains(rootId) {
            for o in orphans {
                threads.append(CommentThread(parent: o, replies: []))
            }
        }
        return threads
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
                                HStack(spacing: 8) {
                                    Circle()
                                        .fill(AppColor.lavenderContainer)
                                        .frame(width: 30, height: 30)
                                        .overlay(
                                            Text(String(post.authorName.prefix(1)))
                                                .font(AppFont.captionBold)
                                                .foregroundStyle(AppColor.onLavenderContainer)
                                        )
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

                        // Parent -> Child Threaded Comments
                        VStack(alignment: .leading, spacing: 10) {
                            Text("评论 (\(comments.count))")
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)

                            if commentThreads.isEmpty {
                                AppCard(padding: 16) {
                                    Text("暂无评论")
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textTertiary)
                                        .frame(maxWidth: .infinity, alignment: .center)
                                }
                            } else {
                                ForEach(commentThreads) { thread in
                                    commentThreadCard(thread)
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
                            Text("回复 @\(target.authorName)")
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
                        TextField(replyTarget == nil ? "写评论…" : "回复 \(replyTarget!.authorName)…", text: $commentInput)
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

    private func commentThreadCard(_ thread: CommentThread) -> some View {
        let parent = thread.parent
        let isExpanded = expandedThreads.contains(parent.id)
        let visibleReplies = isExpanded ? thread.replies : Array(thread.replies.prefix(2))

        return AppCard(padding: 12) {
            VStack(alignment: .leading, spacing: 10) {
                // Parent Comment (Level 1)
                HStack(alignment: .top, spacing: 10) {
                    Circle()
                        .fill(AppColor.primaryContainer)
                        .frame(width: 30, height: 30)
                        .overlay(
                            Text(String(parent.authorName.prefix(1)))
                                .font(AppFont.captionBold)
                                .foregroundStyle(AppColor.primary)
                        )

                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(parent.authorName)
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            Button("回复") {
                                replyTarget = parent
                            }
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.primary)
                            .buttonStyle(.plain)
                        }

                        Text(parent.content)
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textPrimary)
                            .lineSpacing(3)

                        if !thread.replies.isEmpty {
                            Text("\(thread.replies.count) 条回复")
                                .font(.system(size: 11))
                                .foregroundStyle(AppColor.textTertiary)
                        }
                    }
                }

                // Child Replies (Level 2 Nested Container)
                if !thread.replies.isEmpty {
                    HStack(alignment: .top, spacing: 0) {
                        RoundedRectangle(cornerRadius: 1.5)
                            .fill(AppColor.primary.opacity(0.32))
                            .frame(width: 2.5)
                            .padding(.vertical, 2)

                        VStack(alignment: .leading, spacing: 10) {
                            ForEach(visibleReplies) { reply in
                                childReplyRow(reply, parentAuthor: parent.authorName)
                            }

                            if thread.replies.count > 2 {
                                Button {
                                    if isExpanded {
                                        expandedThreads.remove(parent.id)
                                    } else {
                                        expandedThreads.insert(parent.id)
                                    }
                                } label: {
                                    HStack(spacing: 4) {
                                        Text(isExpanded ? "收起回复" : "展开全部 \(thread.replies.count) 条回复")
                                            .font(AppFont.captionBold)
                                        Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                                            .font(.system(size: 10, weight: .semibold))
                                    }
                                    .foregroundStyle(AppColor.primary)
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.leading, 10)
                    }
                    .padding(10)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(AppColor.bgSoft.opacity(0.85))
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                    .padding(.leading, 36)
                }
            }
        }
    }

    private func childReplyRow(_ reply: SocialCommentItem, parentAuthor: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Circle()
                .fill(AppColor.lavenderContainer)
                .frame(width: 22, height: 22)
                .overlay(
                    Text(String(reply.authorName.prefix(1)))
                        .font(.system(size: 10, weight: .bold))
                        .foregroundStyle(AppColor.onLavenderContainer)
                )

            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 4) {
                    Text(reply.authorName)
                        .font(AppFont.captionBold)
                        .foregroundStyle(AppColor.textPrimary)

                    if let replyTo = reply.replyToName, !replyTo.isEmpty, replyTo != parentAuthor {
                        Image(systemName: "arrowtriangle.right.fill")
                            .font(.system(size: 7))
                            .foregroundStyle(AppColor.textTertiary)
                        Text(replyTo)
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.textSecondary)
                    }

                    Spacer()

                    Button("回复") {
                        replyTarget = reply
                    }
                    .font(.system(size: 11))
                    .foregroundStyle(AppColor.textTertiary)
                    .buttonStyle(.plain)
                }

                Text(reply.content)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineSpacing(2)
            }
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
        let rootId: String? = {
            guard let target = replyTarget else { return nil }
            if let existingRoot = target.rootCommentId, !existingRoot.isEmpty {
                return existingRoot
            }
            return target.id
        }()
        if let created = try? await appState.apiClient.addPostComment(
            postId: post.id,
            content: text,
            rootCommentId: rootId,
            replyToName: replyTarget?.authorName
        ) {
            comments.append(created)
            if let rId = rootId {
                expandedThreads.insert(rId)
            }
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
