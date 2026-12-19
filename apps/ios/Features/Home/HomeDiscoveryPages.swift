import SwiftUI

// MARK: - Dedicated Channel Discovery Page (周末游 / 自驾 / 寻味 / 自然风光)

public struct DiscoveryChannelView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let channelType: String
    let originCity: String
    let onStartPlan: (String) -> Void
    let onOpenTrip: (TripDetail) -> Void

    @State private var data: ChannelDiscoveryResponse?
    @State private var isLoading = false
    @State private var selectedDest: DestinationNavTarget?

    public struct DestinationNavTarget: Identifiable, Hashable {
        public let id = UUID()
        public let cityName: String
        public let comboTitle: String?
    }

    public init(
        channelType: String,
        originCity: String,
        onStartPlan: @escaping (String) -> Void,
        onOpenTrip: @escaping (TripDetail) -> Void
    ) {
        self.channelType = channelType
        self.originCity = originCity
        self.onStartPlan = onStartPlan
        self.onOpenTrip = onOpenTrip
    }

    private var defaultTitle: String {
        switch channelType.uppercased() {
        case "DRIVE": return "周边自驾"
        case "FOOD": return "寻味中国"
        case "NATURE": return "自然风光"
        default: return "周末游"
        }
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: data?.title ?? defaultTitle, onBack: { dismiss() }) {
                    AppTag(originCity, icon: "mappin.and.ellipse", tone: .primary)
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        if let sub = data?.subtitle, !sub.isEmpty {
                            Text(sub)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }

                        if isLoading && data == nil {
                            HStack {
                                Spacer()
                                ProgressView()
                                    .padding(.vertical, 40)
                                Spacer()
                            }
                        } else if let resp = data {
                            // Curated DB-grounded channel cards
                            VStack(spacing: 12) {
                                ForEach(resp.items) { item in
                                    channelItemCard(item)
                                }
                            }

                            // Related Moments / Trips / City Guides Waterfall
                            if !resp.relatedPosts.isEmpty {
                                VStack(alignment: .leading, spacing: AppSpacing.md) {
                                    Text("相关动态与路线")
                                        .font(AppFont.sectionTitle)
                                        .foregroundStyle(AppColor.textPrimary)

                                    RelatedPostsWaterfallGrid(
                                        initialPosts: resp.relatedPosts,
                                        onOpenTrip: { trip in
                                            dismiss()
                                            onOpenTrip(trip)
                                        }
                                    )
                                }
                                .padding(.top, 6)
                            }
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.sm)
                }
            }
        }
        .task {
            isLoading = true
            defer { isLoading = false }
            data = try? await appState.apiClient.fetchChannelDiscovery(type: channelType, originCity: originCity)
        }
        .sheet(item: $selectedDest) { target in
            DestinationDetailView(
                cityName: target.cityName,
                comboTitle: target.comboTitle,
                originCity: originCity,
                onStartPlan: { prompt in
                    selectedDest = nil
                    dismiss()
                    onStartPlan(prompt)
                },
                onOpenTrip: { trip in
                    selectedDest = nil
                    dismiss()
                    onOpenTrip(trip)
                }
            )
            .environment(appState)
        }
    }

    private func channelItemCard(_ item: ChannelDiscoveryItem) -> some View {
        AppCard(padding: 12, cornerRadius: AppRadius.xl, style: .standard) {
            HStack(spacing: 12) {
                ZStack(alignment: .topLeading) {
                    if let raw = item.coverUrl, !raw.isEmpty {
                        AsyncImage(url: appState.apiClient.absoluteMediaURL(raw)) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFill()
                            } else {
                                TravelIllustrationView(scene: .resolve(themeName: item.title, routeSummary: item.cityName))
                            }
                        }
                    } else {
                        TravelIllustrationView(scene: .resolve(themeName: item.title, routeSummary: item.cityName))
                    }
                }
                .frame(width: 96, height: 86)
                .clipped()
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                .overlay(alignment: .topLeading) {
                    if let badge = item.badge, !badge.isEmpty {
                        Text(badge)
                            .font(.system(size: 9, weight: .bold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 6)
                            .padding(.vertical, 2.5)
                            .background(AppColor.primary.opacity(0.92))
                            .clipShape(Capsule())
                            .padding(5)
                    }
                }

                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: 6) {
                        Text(item.title)
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        Spacer()
                    }

                    if let sub = item.subtitle, !sub.isEmpty {
                        Text(sub)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }

                    if let tags = item.tags, !tags.isEmpty {
                        Text(tags.prefix(3).joined(separator: " · "))
                            .font(.system(size: 11))
                            .foregroundStyle(AppColor.textTertiary)
                            .lineLimit(1)
                    }

                    HStack {
                        Spacer()
                        Button {
                            dismiss()
                            onStartPlan(item.actionPrompt)
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "sparkles")
                                    .font(.system(size: 10, weight: .semibold))
                                Text("去规划")
                                    .font(AppFont.captionBold)
                            }
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 10)
                            .frame(height: 26)
                            .background(AppColor.primaryContainer)
                            .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .contentShape(Rectangle())
            .onTapGesture {
                selectedDest = DestinationNavTarget(
                    cityName: item.cityName,
                    comboTitle: item.itemType == "DRIVE_LOOP" ? item.title : nil
                )
            }
        }
    }
}

// MARK: - Dedicated Destination / City Detail Page

public struct DestinationDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let cityName: String
    let comboTitle: String?
    let originCity: String
    let onStartPlan: (String) -> Void
    let onOpenTrip: (TripDetail) -> Void

    @State private var detail: DestinationDetailResponse?
    @State private var isLoading = false

    public init(
        cityName: String,
        comboTitle: String? = nil,
        originCity: String,
        onStartPlan: @escaping (String) -> Void,
        onOpenTrip: @escaping (TripDetail) -> Void
    ) {
        self.cityName = cityName
        self.comboTitle = comboTitle
        self.originCity = originCity
        self.onStartPlan = onStartPlan
        self.onOpenTrip = onOpenTrip
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: detail?.displayTitle ?? comboTitle ?? cityName, onBack: { dismiss() }) {
                    if let prov = detail?.province, !prov.isEmpty {
                        AppTag(prov, tone: .neutral)
                    }
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        heroCard

                        if isLoading && detail == nil {
                            HStack {
                                Spacer()
                                ProgressView().padding(.vertical, 32)
                                Spacer()
                            }
                        } else if let d = detail {
                            // Cost & Travel Info Strip
                            if d.costProfile != nil || d.railTimeHint != nil || d.recommendedDays != nil {
                                HStack(spacing: 8) {
                                    if let rail = d.railTimeHint {
                                        infoPill(icon: "tram.fill", text: rail)
                                    }
                                    if let days = d.recommendedDays {
                                        infoPill(icon: "calendar", text: "建议 \(days)")
                                    }
                                    if let hotelMin = d.costProfile?.hotelMin, let hotelMax = d.costProfile?.hotelMax {
                                        infoPill(icon: "bed.double.fill", text: "¥\(hotelMin)–\(hotelMax)/晚")
                                    }
                                }
                            }

                            if let intro = d.intro, !intro.isEmpty {
                                AppCard(padding: 14) {
                                    Text(intro)
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .lineSpacing(4)
                                }
                            }

                            // Top POIs from DB
                            if !d.topPois.isEmpty {
                                VStack(alignment: .leading, spacing: 10) {
                                    Text("必去亮点")
                                        .font(AppFont.titleLg)
                                        .foregroundStyle(AppColor.textPrimary)

                                    ScrollView(.horizontal, showsIndicators: false) {
                                        HStack(spacing: 10) {
                                            ForEach(d.topPois) { poi in
                                                poiHighlightCard(poi)
                                            }
                                        }
                                    }
                                }
                            }

                            // Related Moments / Shared Trips / City Guides Waterfall
                            VStack(alignment: .leading, spacing: AppSpacing.md) {
                                Text("\(d.cityName) · 旅友动态与路线")
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)

                                if d.relatedPosts.isEmpty {
                                    AppCard(padding: 18) {
                                        Text("暂无相关动态")
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textTertiary)
                                            .frame(maxWidth: .infinity, alignment: .center)
                                    }
                                } else {
                                    RelatedPostsWaterfallGrid(
                                        initialPosts: d.relatedPosts,
                                        onOpenTrip: { trip in
                                            dismiss()
                                            onOpenTrip(trip)
                                        }
                                    )
                                }
                            }
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.sm)
                }

                // Bottom Primary Action Bar
                HStack(spacing: 12) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(detail?.displayTitle ?? comboTitle ?? cityName)
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.textPrimary)
                        if let km = detail?.distanceKm {
                            Text("距\(originCity)约 \(km)km")
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    Spacer()
                    Button {
                        let prompt = detail?.actionPrompt ?? "从\(originCity)出发去\(comboTitle ?? cityName)玩3天"
                        dismiss()
                        onStartPlan(prompt)
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "sparkles")
                                .font(.system(size: 14, weight: .semibold))
                            Text("生成我的旅行计划")
                                .font(AppFont.labelMd)
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 20)
                        .frame(height: 44)
                        .background(AppColor.primary)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.vertical, 12)
                .background(AppColor.surfaceCard)
                .shadow(color: Color.black.opacity(0.06), radius: 8, x: 0, y: -2)
            }
        }
        .task {
            isLoading = true
            defer { isLoading = false }
            detail = try? await appState.apiClient.fetchDestinationDetail(
                cityName: cityName,
                originCity: originCity,
                comboTitle: comboTitle
            )
        }
    }

    private var heroCard: some View {
        ZStack(alignment: .bottomLeading) {
            if let raw = detail?.coverUrl, !raw.isEmpty {
                AsyncImage(url: appState.apiClient.absoluteMediaURL(raw)) { phase in
                    if let img = phase.image {
                        img.resizable().scaledToFill()
                    } else {
                        TravelIllustrationView(scene: .resolve(themeName: comboTitle ?? cityName, routeSummary: cityName))
                    }
                }
            } else {
                TravelIllustrationView(scene: .resolve(themeName: comboTitle ?? cityName, routeSummary: cityName))
            }

            LinearGradient(
                colors: [.clear, Color.black.opacity(0.2), Color.black.opacity(0.7)],
                startPoint: .top,
                endPoint: .bottom
            )

            VStack(alignment: .leading, spacing: 4) {
                Text(detail?.displayTitle ?? comboTitle ?? cityName)
                    .font(AppFont.hero)
                    .foregroundStyle(.white)
                if let prov = detail?.province, !prov.isEmpty {
                    Text(prov)
                        .font(AppFont.bodySm)
                        .foregroundStyle(Color.white.opacity(0.86))
                }
            }
            .padding(16)
        }
        .frame(maxWidth: .infinity)
        .frame(height: 176)
        .clipped()
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xxl, style: .continuous))
    }

    private func infoPill(icon: String, text: String) -> some View {
        HStack(spacing: 4) {
            Image(systemName: icon)
                .font(.system(size: 11))
                .foregroundStyle(AppColor.primary)
            Text(text)
                .font(AppFont.captionBold)
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 6)
        .background(AppColor.surfaceCard)
        .clipShape(Capsule())
    }

    private func poiHighlightCard(_ poi: DestinationPoiItem) -> some View {
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .topLeading) {
                if let raw = poi.imageUrl, !raw.isEmpty {
                    AsyncImage(url: appState.apiClient.absoluteMediaURL(raw)) { phase in
                        if let img = phase.image {
                            img.resizable().scaledToFill()
                        } else {
                            AppColor.bgSoft
                        }
                    }
                } else {
                    TravelIllustrationView(scene: .resolve(themeName: poi.title, routeSummary: cityName))
                }
            }
            .frame(width: 146, height: 92)
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
            .overlay(alignment: .topLeading) {
                if poi.scenicLevel == "5A" {
                    Text("5A")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 6)
                        .padding(.vertical, 2)
                        .background(Color(hex: 0x10B981))
                        .clipShape(Capsule())
                        .padding(6)
                }
            }

            Text(poi.title)
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)

            if let t = poi.ticketInfo, !t.isEmpty {
                Text(t)
                    .font(.system(size: 10))
                    .foregroundStyle(AppColor.textTertiary)
                    .lineLimit(1)
            }
        }
        .frame(width: 146)
        .padding(8)
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
    }
}

// MARK: - Reusable 2-Column Staggered Waterfall for Related Posts

public struct RelatedPostsWaterfallGrid: View {
    @Environment(AppState.self) private var appState

    @State private var posts: [SocialPostItem]
    let onOpenTrip: (TripDetail) -> Void

    @State private var selectedMoment: SocialPostItem?
    @State private var selectedShare: SocialPostItem?

    public init(initialPosts: [SocialPostItem], onOpenTrip: @escaping (TripDetail) -> Void) {
        _posts = State(initialValue: initialPosts)
        self.onOpenTrip = onOpenTrip
    }

    public var body: some View {
        let cols = splitColumns(posts)
        HStack(alignment: .top, spacing: 10) {
            LazyVStack(spacing: 10) {
                ForEach(cols.left, id: \.id) { post in
                    card(post)
                }
            }
            .frame(maxWidth: .infinity)

            LazyVStack(spacing: 10) {
                ForEach(cols.right, id: \.id) { post in
                    card(post)
                }
            }
            .frame(maxWidth: .infinity)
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

    private func splitColumns(_ items: [SocialPostItem]) -> (left: [SocialPostItem], right: [SocialPostItem]) {
        var left: [SocialPostItem] = []
        var right: [SocialPostItem] = []
        for (idx, p) in items.enumerated() {
            if idx % 2 == 0 { left.append(p) } else { right.append(p) }
        }
        return (left, right)
    }

    private func badgeLabel(_ type: String) -> String? {
        switch type {
        case "TRIP_FULL": return "完整行程"
        case "TRIP_PLAN": return "路线方案"
        case "CITY_GUIDE": return "单城攻略"
        default: return nil
        }
    }

    private func card(_ post: SocialPostItem) -> some View {
        let coverRaw: String? = {
            if let first = post.media.first {
                return first.mediaType == "VIDEO" ? (first.coverUrl ?? first.mediaUrl) : first.mediaUrl
            }
            return post.coverUrl
        }()
        let hasCover = (coverRaw != nil && !(coverRaw ?? "").isEmpty) || post.isShareCard

        return VStack(alignment: .leading, spacing: 0) {
            if hasCover {
                Color.clear
                    .frame(maxWidth: .infinity)
                    .frame(height: post.isShareCard ? 156 : 172)
                    .overlay {
                        if let raw = coverRaw, !raw.isEmpty {
                            AsyncImage(url: appState.apiClient.absoluteMediaURL(raw)) { phase in
                                if let img = phase.image {
                                    img.resizable().scaledToFill()
                                } else {
                                    TravelIllustrationView(scene: .resolve(themeName: post.title ?? post.cityName, routeSummary: post.content))
                                }
                            }
                        } else {
                            TravelIllustrationView(scene: .resolve(themeName: post.title ?? post.cityName, routeSummary: post.content))
                        }
                    }
                    .clipped()
                .overlay(alignment: .topLeading) {
                    if let lbl = badgeLabel(post.resolvedPostType) {
                        Text(lbl)
                            .font(.system(size: 10, weight: .semibold))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(AppColor.primary.opacity(0.9))
                            .clipShape(Capsule())
                            .padding(7)
                    }
                }
            }

            VStack(alignment: .leading, spacing: 7) {
                if !post.content.isEmpty {
                    Text(post.content)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(3)
                        .truncationMode(.tail)
                }

                HStack(spacing: 5) {
                    Text(post.authorName)
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                    Spacer()
                    Image(systemName: post.likedByMe ? "heart.fill" : "heart")
                        .font(.system(size: 11))
                        .foregroundStyle(post.likedByMe ? AppColor.error : AppColor.textTertiary)
                    Text("\(post.likeCount)")
                        .font(.system(size: 11))
                        .foregroundStyle(AppColor.textTertiary)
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
        .contentShape(Rectangle())
        .onTapGesture {
            if post.isShareCard {
                selectedShare = post
            } else {
                selectedMoment = post
            }
        }
    }
}
