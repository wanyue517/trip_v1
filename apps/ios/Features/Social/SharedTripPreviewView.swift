import SwiftUI

// MARK: - Home Discovery Waterfall (Moments + Full Trips + Route Plans + City Guides)

public struct HomeDiscoveryWaterfallSection: View {
    @Environment(AppState.self) private var appState

    let onOpenTrip: (TripDetail) -> Void

    @State private var selectedFilter: String = "ALL"
    @State private var posts: [SocialPostItem] = []
    @State private var isLoading = false
    @State private var selectedMoment: SocialPostItem?
    @State private var selectedShare: SocialPostItem?

    private let filters: [(code: String, label: String)] = [
        ("ALL", "全部"),
        ("MOMENT", "动态"),
        ("TRIP", "行程"),
        ("CITY_GUIDE", "攻略")
    ]

    public init(onOpenTrip: @escaping (TripDetail) -> Void) {
        self.onOpenTrip = onOpenTrip
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text("发现广场")
                    .font(AppFont.sectionTitle)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                if isLoading {
                    ProgressView().scaleEffect(0.8)
                }
            }

            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(filters, id: \.code) { f in
                        let active = selectedFilter == f.code
                        Button {
                            selectedFilter = f.code
                        } label: {
                            Text(f.label)
                                .font(AppFont.captionBold)
                                .foregroundStyle(active ? .white : AppColor.textSecondary)
                                .padding(.horizontal, 14)
                                .frame(height: 30)
                                .background(active ? AppColor.primary : AppColor.surfaceCard)
                                .clipShape(Capsule())
                                .shadow(color: AppColor.shadowControl.opacity(active ? 0.4 : 0.15), radius: 4, x: 0, y: 2)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }

            if !isLoading && posts.isEmpty {
                AppCard(padding: 20) {
                    HStack(spacing: 8) {
                        Image(systemName: "sparkles")
                            .foregroundStyle(AppColor.primary)
                        Text("暂无公开分享")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                    .frame(maxWidth: .infinity, alignment: .center)
                }
            } else {
                let columns = splitColumns(posts)
                HStack(alignment: .top, spacing: 10) {
                    LazyVStack(spacing: 10) {
                        ForEach(columns.left, id: \.post.id) { entry in
                            discoveryCard(post: entry.post, index: entry.index)
                        }
                    }
                    .frame(maxWidth: .infinity)

                    LazyVStack(spacing: 10) {
                        ForEach(columns.right, id: \.post.id) { entry in
                            discoveryCard(post: entry.post, index: entry.index)
                        }
                    }
                    .frame(maxWidth: .infinity)
                }
            }
        }
        .task(id: selectedFilter) {
            await loadFeed()
        }
        .sheet(item: $selectedMoment) { post in
            MomentDetailView(post: post) { updated in
                if let i = posts.firstIndex(where: { $0.id == updated.id }) {
                    posts[i] = updated
                }
            }
            .environment(appState)
        }
        .sheet(item: $selectedShare) { post in
            SharedTripPreviewView(post: post, onUpdate: { updated in
                if let i = posts.firstIndex(where: { $0.id == updated.id }) {
                    posts[i] = updated
                }
            }, onForkedTrip: { newTrip in
                selectedShare = nil
                onOpenTrip(newTrip)
            })
            .environment(appState)
        }
    }

    private struct IndexedPost {
        let index: Int
        let post: SocialPostItem
    }

    private func splitColumns(_ items: [SocialPostItem]) -> (left: [IndexedPost], right: [IndexedPost]) {
        var left: [IndexedPost] = []
        var right: [IndexedPost] = []
        var lh: CGFloat = 0
        var rh: CGFloat = 0
        for (idx, p) in items.enumerated() {
            let h = estimatedHeight(p)
            if lh <= rh {
                left.append(IndexedPost(index: idx, post: p))
                lh += h
            } else {
                right.append(IndexedPost(index: idx, post: p))
                rh += h
            }
        }
        return (left, right)
    }

    private func coverHeight(for post: SocialPostItem) -> CGFloat {
        if let first = post.media.first {
            if let w = first.width, let h = first.height, w > 0, h > 0 {
                let ratio = min(max(CGFloat(h) / CGFloat(w), 0.88), 1.08)
                return (170 * ratio).rounded()
            }
            return first.mediaType == "VIDEO" ? 182 : 164
        }
        if post.isShareCard {
            return post.resolvedPostType == "CITY_GUIDE" ? 152 : 160
        }
        return 0
    }

    private func estimatedHeight(_ post: SocialPostItem) -> CGFloat {
        let mh = coverHeight(for: post)
        let lines = min(3, max(1, Int(ceil(Double(post.content.count) / 14.0))))
        return mh + CGFloat(lines) * 18 + 60
    }

    private func typeBadgeInfo(_ postType: String) -> (label: String, icon: String, color: Color)? {
        switch postType {
        case "TRIP_FULL": return ("完整行程", "map.fill", AppColor.primary)
        case "TRIP_PLAN": return ("路线规划", "point.topleft.down.curvedto.point.bottomright.up", Color(hex: 0x0EA5E9))
        case "CITY_GUIDE": return ("单城攻略", "mappin.and.ellipse", Color(hex: 0x10B981))
        default: return nil
        }
    }

    private func resolvedBottomLabel(for post: SocialPostItem) -> String? {
        switch post.resolvedPostType {
        case "CITY_GUIDE":
            let city = (post.cityName ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return city.isEmpty ? post.summaryTag : city
        case "TRIP_FULL":
            let name = (post.title ?? post.summaryTag ?? "").trimmingCharacters(in: .whitespacesAndNewlines)
            return name.isEmpty ? nil : name
        case "TRIP_PLAN":
            let base = (post.title ?? post.summaryTag ?? "").replacingOccurrences(of: " · 路线规划", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
            return base.isEmpty ? "路线规划" : "\(base) · 路线规划"
        default:
            if let poi = post.poiTitle, !poi.isEmpty { return poi }
            return post.cityName
        }
    }

    private func discoveryCard(post: SocialPostItem, index: Int) -> some View {
        let pType = post.resolvedPostType
        let badge = typeBadgeInfo(pType)
        let coverStr: String? = {
            if let first = post.media.first {
                return first.mediaType == "VIDEO" ? (first.coverUrl ?? first.mediaUrl) : first.mediaUrl
            }
            return post.coverUrl
        }()
        let imgH = coverHeight(for: post)

        return VStack(alignment: .leading, spacing: 0) {
            if imgH > 0 {
                Color.clear
                    .frame(maxWidth: .infinity)
                    .frame(height: imgH)
                    .overlay {
                        if let raw = coverStr, !raw.isEmpty {
                            AsyncImage(url: appState.apiClient.absoluteMediaURL(raw)) { phase in
                                if let img = phase.image {
                                    img.resizable().scaledToFill()
                                } else {
                                    TravelIllustrationView(
                                        scene: .resolve(themeName: post.title ?? post.cityName, routeSummary: post.content)
                                    )
                                }
                            }
                        } else {
                            TravelIllustrationView(
                                scene: .resolve(themeName: post.title ?? post.cityName, routeSummary: post.content)
                            )
                        }
                    }
                    .clipped()
                .overlay(alignment: .topLeading) {
                    if let b = badge {
                        HStack(spacing: 4) {
                            Image(systemName: b.icon)
                                .font(.system(size: 9, weight: .bold))
                            Text(b.label)
                                .font(.system(size: 10, weight: .semibold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3.5)
                        .background(b.color.opacity(0.92))
                        .clipShape(Capsule())
                        .padding(7)
                    }
                }
                .overlay(alignment: .topTrailing) {
                    if let first = post.media.first, first.mediaType == "VIDEO" {
                        Image(systemName: "play.fill")
                            .font(.system(size: 10, weight: .bold))
                            .foregroundStyle(.white)
                            .padding(6)
                            .background(.black.opacity(0.55))
                            .clipShape(Circle())
                            .padding(7)
                    } else if post.media.count > 1 {
                        HStack(spacing: 3) {
                            Image(systemName: "square.on.square")
                                .font(.system(size: 9))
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
                    if let bottomLabel = resolvedBottomLabel(for: post), !bottomLabel.isEmpty {
                        HStack(spacing: 3) {
                            if post.resolvedPostType == "CITY_GUIDE" || !post.isShareCard {
                                Image(systemName: "mappin").font(.system(size: 9))
                            }
                            Text(bottomLabel)
                                .font(.system(size: 10, weight: .semibold))
                                .lineLimit(1)
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 7)
                        .padding(.vertical, 3)
                        .background(.black.opacity(0.55))
                        .clipShape(Capsule())
                        .padding(7)
                    }
                }
            }

            VStack(alignment: .leading, spacing: 8) {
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
            if post.isShareCard {
                selectedShare = post
            } else {
                selectedMoment = post
            }
        }
    }

    private func loadFeed() async {
        isLoading = true
        defer { isLoading = false }
        if let list = try? await appState.apiClient.fetchDiscoverFeed(postType: selectedFilter, limit: 24) {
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

// MARK: - Shared Trip / Route / City-Guide Preview & Fork Flow

public struct SharedTripPreviewView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var post: SocialPostItem
    let onUpdate: (SocialPostItem) -> Void
    let onForkedTrip: (TripDetail) -> Void

    @State private var snapshot: ShareSnapshotData?
    @State private var editedPois: [String] = []
    @State private var editedDays: Int = 2
    @State private var isForking = false
    @State private var errorMessage: String?

    // Origin mismatch prompt & adapted route picker
    @State private var showOriginMismatchSheet = false
    @State private var showAdaptOptionsSheet = false
    @State private var isLoadingOptions = false
    @State private var forkOptions: ForkOptionsResponse?
    @State private var extendDayOnLateArrival = false

    public init(
        post: SocialPostItem,
        onUpdate: @escaping (SocialPostItem) -> Void,
        onForkedTrip: @escaping (TripDetail) -> Void
    ) {
        _post = State(initialValue: post)
        self.onUpdate = onUpdate
        self.onForkedTrip = onForkedTrip
    }

    private var userOriginCity: String {
        let c = appState.currentCity.replacingOccurrences(of: "市", with: "").trimmingCharacters(in: .whitespacesAndNewlines)
        return c.isEmpty ? "西安" : c
    }

    private var shareOriginCity: String {
        let c = (post.originCityName ?? snapshot?.originCity ?? "")
            .replacingOccurrences(of: "市", with: "")
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return c
    }

    private var isCityGuide: Bool {
        post.resolvedPostType == "CITY_GUIDE"
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: headerTitle, onBack: { dismiss() }) {
                    HStack(spacing: 8) {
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
                                .foregroundStyle(post.likedByMe ? AppColor.error : AppColor.textPrimary)
                                .frame(width: 36, height: 36)
                                .background(AppColor.surfaceCard)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)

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
                                .foregroundStyle(post.bookmarkedByMe ? AppColor.warning : AppColor.textPrimary)
                                .frame(width: 36, height: 36)
                                .background(AppColor.surfaceCard)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                    }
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

                        summaryHeaderCard

                        if isCityGuide {
                            cityGuideEditablePreview
                        } else {
                            tripStopsPreview
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.sm)
                }

                // Bottom Action Bar
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(post.summaryTag ?? headerTitle)
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.textPrimary)
                        if !shareOriginCity.isEmpty {
                            Text("原出发地：\(shareOriginCity)")
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    Spacer()
                    Button {
                        handlePrimarySaveTap()
                    } label: {
                        HStack(spacing: 6) {
                            if isForking {
                                ProgressView().tint(.white).scaleEffect(0.8)
                            } else {
                                Image(systemName: isCityGuide ? "sparkles" : "square.and.arrow.down")
                                    .font(.system(size: 14, weight: .semibold))
                            }
                            Text(isCityGuide ? "生成我的行程" : "存为我的行程")
                                .font(AppFont.labelMd)
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 20)
                        .frame(height: 44)
                        .background(AppColor.primary)
                        .clipShape(Capsule())
                    }
                    .disabled(isForking)
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.vertical, 12)
                .background(AppColor.surfaceCard)
                .shadow(color: Color.black.opacity(0.06), radius: 8, x: 0, y: -2)
            }
        }
        .onAppear {
            decodeSnapshot()
        }
        .sheet(isPresented: $showOriginMismatchSheet) {
            originMismatchSheet
                .presentationDetents([.height(240)])
        }
        .sheet(isPresented: $showAdaptOptionsSheet) {
            adaptOptionsSheet
                .presentationDetents([.medium, .large])
        }
    }

    private var headerTitle: String {
        switch post.resolvedPostType {
        case "TRIP_FULL": return "完整行程"
        case "TRIP_PLAN": return "路线方案"
        case "CITY_GUIDE": return "\(snapshot?.cityName ?? post.cityName ?? "城市")攻略"
        default: return "分享详情"
        }
    }

    private var summaryHeaderCard: some View {
        AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 8) {
                    Circle()
                        .fill(AppColor.primaryContainer)
                        .frame(width: 28, height: 28)
                        .overlay(
                            Text(String(post.authorName.prefix(1)))
                                .font(AppFont.captionBold)
                                .foregroundStyle(AppColor.primary)
                        )
                    Text(post.authorName)
                        .font(AppFont.labelMd)
                    Spacer()
                    if let fc = post.forkCount, fc > 0 {
                        AppTag("\(fc)人复用", icon: "doc.on.doc", tone: .neutral)
                    }
                }

                if let title = post.title ?? snapshot?.title, !title.isEmpty {
                    Text(title)
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                }

                if !post.content.isEmpty {
                    Text(post.content)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineSpacing(3)
                }
            }
        }
    }

    @ViewBuilder
    private var tripStopsPreview: some View {
        if let stops = snapshot?.stops, !stops.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text("途经路线")
                    .font(AppFont.labelLg)
                    .foregroundStyle(AppColor.textPrimary)

                ForEach(Array(stops.enumerated()), id: \.offset) { idx, stop in
                    AppCard(padding: 12) {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text("\(idx + 1). \(stop.displayName ?? "")")
                                    .font(AppFont.cardTitle)
                                    .foregroundStyle(AppColor.textPrimary)
                                if let role = stop.role, role == "ORIGIN" || role == "RETURN" {
                                    AppTag(role == "ORIGIN" ? "出发" : "返程", tone: .neutral)
                                } else if let nights = stop.stayNights, nights > 0 {
                                    AppTag("\(nights)晚", tone: .primary)
                                }
                                Spacer()
                            }

                            if let dps = stop.dayPlans, !dps.isEmpty {
                                ForEach(Array(dps.enumerated()), id: \.offset) { _, dp in
                                    VStack(alignment: .leading, spacing: 4) {
                                        Text("Day \(dp.dayIndex ?? 1) \(dp.summary ?? "")")
                                            .font(AppFont.captionBold)
                                            .foregroundStyle(AppColor.primary)
                                        let titles = (dp.items ?? []).compactMap { $0.title }.filter { !$0.isEmpty }
                                        if !titles.isEmpty {
                                            Text(titles.joined(separator: " → "))
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                    }
                                    .padding(8)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    .background(AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                                }
                            } else if let hl = stop.highlights, !hl.isEmpty {
                                Text(hl.joined(separator: " · "))
                                    .font(AppFont.caption)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var cityGuideEditablePreview: some View {
        AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("游玩天数")
                        .font(AppFont.labelMd)
                    Spacer()
                    HStack(spacing: 12) {
                        Button {
                            if editedDays > 1 { editedDays -= 1 }
                        } label: {
                            Image(systemName: "minus.circle.fill")
                                .font(.system(size: 22))
                                .foregroundStyle(editedDays > 1 ? AppColor.primary : AppColor.textTertiary)
                        }
                        .buttonStyle(.plain)

                        Text("\(editedDays) 天")
                            .font(AppFont.cardTitle)
                            .frame(minWidth: 44)

                        Button {
                            if editedDays < 10 { editedDays += 1 }
                        } label: {
                            Image(systemName: "plus.circle.fill")
                                .font(.system(size: 22))
                                .foregroundStyle(AppColor.primary)
                        }
                        .buttonStyle(.plain)
                    }
                }

                if !editedPois.isEmpty {
                    Divider()
                    Text("包含景点（点击可移除）")
                        .font(AppFont.captionBold)
                        .foregroundStyle(AppColor.textSecondary)

                    FlowLayout(spacing: 8) {
                        ForEach(editedPois, id: \.self) { poi in
                            Button {
                                if editedPois.count > 1 {
                                    editedPois.removeAll { $0 == poi }
                                }
                            } label: {
                                HStack(spacing: 4) {
                                    Text(poi)
                                        .font(AppFont.captionBold)
                                    Image(systemName: "xmark")
                                        .font(.system(size: 9, weight: .bold))
                                }
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 6)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
        }

        if let dps = snapshot?.dayPlans, !dps.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                Text("原攻略日程参考")
                    .font(AppFont.labelLg)
                    .foregroundStyle(AppColor.textPrimary)

                ForEach(Array(dps.enumerated()), id: \.offset) { _, dp in
                    AppCard(padding: 12) {
                        VStack(alignment: .leading, spacing: 6) {
                            Text("Day \(dp.dayIndex ?? 1) · \(dp.summary ?? "")")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.primary)
                            ForEach(Array((dp.items ?? []).enumerated()), id: \.offset) { _, it in
                                HStack(spacing: 8) {
                                    Text(it.startsAt ?? "--:--")
                                        .font(AppFont.caption)
                                        .foregroundStyle(AppColor.textTertiary)
                                        .frame(width: 42, alignment: .leading)
                                    Text(it.title ?? "")
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textPrimary)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private var originMismatchSheet: some View {
        VStack(spacing: 16) {
            Text("出发地与当前位置不同")
                .font(AppFont.titleLg)
                .foregroundStyle(AppColor.textPrimary)

            HStack(spacing: 10) {
                AppTag("原出发地：\(shareOriginCity)", tone: .neutral)
                Image(systemName: "arrow.right")
                    .font(.system(size: 12, weight: .bold))
                    .foregroundStyle(AppColor.textTertiary)
                AppTag("当前：\(userOriginCity)", tone: .primary)
            }

            VStack(spacing: 10) {
                AppButton("按\(userOriginCity)调整路线", icon: "sparkles", variant: .primary) {
                    showOriginMismatchSheet = false
                    Task { await loadAdaptOptions() }
                }
                AppButton("直接保存原行程", variant: .secondary) {
                    showOriginMismatchSheet = false
                    Task { await performDirectFork() }
                }
            }
        }
        .padding(20)
    }

    private var adaptOptionsSheet: some View {
        VStack(spacing: 0) {
            HStack {
                Text("选择从\(userOriginCity)出发的方案")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button("关闭") { showAdaptOptionsSheet = false }
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textSecondary)
            }
            .padding(16)

            if isLoadingOptions {
                Spacer()
                ProgressView("正在生成衔接方案…")
                Spacer()
            } else if let resp = forkOptions {
                ScrollView {
                    VStack(spacing: 12) {
                        if resp.options.contains(where: { $0.lateArrivalRisk == true }) {
                            Toggle(isOn: $extendDayOnLateArrival) {
                                Text("长途/晚间抵达时顺延 +1 天")
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(AppColor.textPrimary)
                            }
                            .tint(AppColor.primary)
                            .padding(12)
                            .background(AppColor.surfaceCard)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                            .onChange(of: extendDayOnLateArrival) { _, _ in
                                Task { await loadAdaptOptions() }
                            }
                        }

                        ForEach(resp.options) { opt in
                            AppCard(padding: 14) {
                                VStack(alignment: .leading, spacing: 8) {
                                    HStack {
                                        Text(opt.strategyLabel ?? "方案 \(opt.optionIndex + 1)")
                                            .font(AppFont.cardTitle)
                                            .foregroundStyle(AppColor.textPrimary)
                                        Spacer()
                                        if let days = opt.totalDays {
                                            AppTag("\(days)天", tone: .primary)
                                        }
                                    }

                                    if let hub = opt.firstArrivalHub, !hub.isEmpty {
                                        HStack(spacing: 6) {
                                            Image(systemName: "tram.fill")
                                                .font(.system(size: 11))
                                                .foregroundStyle(AppColor.primary)
                                            Text("首站抵达：\(hub)")
                                                .font(AppFont.bodySm)
                                                .foregroundStyle(AppColor.textSecondary)
                                            if opt.hubChanged == true {
                                                AppTag("已重对齐枢纽", tone: .warning)
                                            }
                                        }
                                    }

                                    HStack {
                                        if let minB = opt.budgetMin, let maxB = opt.budgetMax {
                                            Text("约 ¥\(minB)–\(maxB)")
                                                .font(AppFont.captionBold)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                        Spacer()
                                        Button {
                                            Task { await performAdaptedFork(optionIndex: opt.optionIndex) }
                                        } label: {
                                            Text(isForking ? "保存中…" : "采用此方案")
                                                .font(AppFont.captionBold)
                                                .foregroundStyle(.white)
                                                .padding(.horizontal, 14)
                                                .frame(height: 32)
                                                .background(AppColor.primary)
                                                .clipShape(Capsule())
                                        }
                                        .disabled(isForking)
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.bottom, 20)
                }
            }
        }
        .background(AppAmbientBackground())
    }

    private func decodeSnapshot() {
        guard let raw = post.snapshotJson, let data = raw.data(using: .utf8) else { return }
        if let decoded = try? JSONDecoder().decode(ShareSnapshotData.self, from: data) {
            snapshot = decoded
            editedDays = max(1, decoded.totalDays ?? 2)
            editedPois = decoded.poiSeeds ?? []
        }
    }

    private func handlePrimarySaveTap() {
        errorMessage = nil
        if isCityGuide {
            Task { await loadAdaptOptions() }
            return
        }
        if !shareOriginCity.isEmpty && shareOriginCity != userOriginCity {
            showOriginMismatchSheet = true
        } else {
            Task { await performDirectFork() }
        }
    }

    private func loadAdaptOptions() async {
        showAdaptOptionsSheet = true
        isLoadingOptions = true
        defer { isLoadingOptions = false }
        do {
            forkOptions = try await appState.apiClient.fetchForkOptions(
                postId: post.id,
                originCity: userOriginCity,
                customDays: isCityGuide ? editedDays : nil,
                extendDayOnLateArrival: extendDayOnLateArrival
            )
        } catch {
            errorMessage = error.localizedDescription
            showAdaptOptionsSheet = false
        }
    }

    private func performDirectFork() async {
        isForking = true
        defer { isForking = false }
        do {
            let newTrip = try await appState.apiClient.forkShareToMyTrip(postId: post.id, mode: "DIRECT")
            await appState.refreshTrips()
            onForkedTrip(newTrip)
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func performAdaptedFork(optionIndex: Int) async {
        isForking = true
        defer { isForking = false }
        do {
            let newTrip = try await appState.apiClient.forkShareToMyTrip(
                postId: post.id,
                mode: "ADAPT_ORIGIN",
                originCity: userOriginCity,
                optionIndex: optionIndex,
                customDays: isCityGuide ? editedDays : nil,
                customPois: isCityGuide ? editedPois : nil,
                extendDayOnLateArrival: extendDayOnLateArrival
            )
            await appState.refreshTrips()
            showAdaptOptionsSheet = false
            onForkedTrip(newTrip)
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

// MARK: - Lightweight Share Sheet for Trip Overview & City Guide

public struct ShareComposerSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let title: String
    let tripId: String
    let stopNodeKey: String? // nil = share whole trip; non-nil = share single city guide

    @State private var note = ""
    @State private var visibility = "PUBLIC"
    @State private var isSubmitting = false
    @State private var errorMessage: String?

    public init(title: String, tripId: String, stopNodeKey: String? = nil) {
        self.title = title
        self.tripId = tripId
        self.stopNodeKey = stopNodeKey
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text(stopNodeKey == nil ? "分享行程" : "分享城市攻略")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button("取消") { dismiss() }
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.textSecondary)
            }

            AppTag(title, icon: stopNodeKey == nil ? "map.fill" : "mappin.and.ellipse", tone: .primary)

            if let err = errorMessage {
                Text(err)
                    .font(AppFont.caption)
                    .foregroundStyle(AppColor.error)
            }

            TextField("写一句推荐理由（选填）", text: $note, axis: .vertical)
                .lineLimit(3...5)
                .font(AppFont.bodyMd)
                .padding(12)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

            HStack {
                Text("可见范围")
                    .font(AppFont.labelMd)
                Spacer()
                Picker("", selection: $visibility) {
                    Text("公开").tag("PUBLIC")
                    Text("同行人").tag("TRIP_MEMBERS")
                    Text("仅自己").tag("PRIVATE")
                }
                .pickerStyle(.segmented)
                .frame(width: 190)
            }

            AppButton(isSubmitting ? "分享中…" : "发布到广场", icon: "paperplane.fill", variant: .primary) {
                Task { await submitShare() }
            }
            .disabled(isSubmitting)
        }
        .padding(20)
        .background(AppAmbientBackground())
    }

    private func submitShare() async {
        isSubmitting = true
        errorMessage = nil
        defer { isSubmitting = false }
        do {
            let trimmed = note.trimmingCharacters(in: .whitespacesAndNewlines)
            if let nk = stopNodeKey {
                _ = try await appState.apiClient.shareCityGuide(
                    tripId: tripId,
                    nodeKey: nk,
                    content: trimmed.isEmpty ? nil : trimmed,
                    visibility: visibility
                )
            } else {
                _ = try await appState.apiClient.shareTrip(
                    tripId: tripId,
                    content: trimmed.isEmpty ? nil : trimmed,
                    visibility: visibility
                )
            }
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
