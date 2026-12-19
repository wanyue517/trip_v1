import MapKit
import SwiftUI

/// Refactored Route Detail screen matching `07_路线详情_城市与交通.png`,
/// `07_路线详情_地图与预算补充.png`, and `14_多城市蛇形折返路线.png`.
public struct RouteDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let plan: PlanCandidate
    let onConfirmed: (TripDetail) -> Void

    @State private var isConfirming = false
    @State private var cityLandmarks: [String: [CityLandmarkItem]] = [:]
    @State private var selectedLandmark: CityLandmarkItem?
    @State private var previewCity: RoutePreviewCity?

    private var originCityName: String {
        plan.payload.nodes.first(where: { $0.role == "ORIGIN" })?.primaryTitle ?? appState.currentCity
    }

    private var heroTitle: String {
        if let theme = plan.payload.themeName, !theme.isEmpty {
            return theme
        }
        return plan.payload.strategyLabel.isEmpty ? plan.payload.routeSummary : plan.payload.strategyLabel
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "路线详情", onBack: { dismiss() })

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        heroBannerCard
                        routeOverviewCard
                        PlanRouteMap(plan: plan)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                            .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 4)
                        cityStopsCard
                        intercityLegsCard
                        budgetCard
                        warningsSection
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.xs)
                    .padding(.bottom, 110)
                }
            }

            stickyConfirmBar
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            await loadLandmarks()
        }
        .sheet(item: $selectedLandmark) { landmark in
            LandmarkDetailSheet(landmark: landmark)
                .fitContentSheet(minHeight: 280)
        }
        .sheet(item: $previewCity) { target in
            DestinationDetailView(
                cityName: target.cityName,
                originCity: originCityName,
                showPlanCTA: false,
                onStartPlan: { _ in },
                onOpenTrip: { trip in
                    previewCity = nil
                    onConfirmed(trip)
                }
            )
        }
    }

    // MARK: - Hero Scenic Banner Card

    private var heroBannerCard: some View {
        let heroScene = TravelIllustrationScene.resolve(
            themeName: plan.payload.themeName,
            routeSummary: plan.payload.routeSummary,
            primaryMode: plan.payload.legs.first?.mode
        )
        return ZStack(alignment: .bottomLeading) {
            TravelIllustrationView(
                scene: heroScene,
                remoteURL: plan.payload.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
            .frame(height: 164)
            .frame(maxWidth: .infinity)
            .clipped()

            LinearGradient(
                stops: [
                    .init(color: Color(hex: 0x1E3A5F).opacity(0.86), location: 0.0),
                    .init(color: Color(hex: 0x1E3A5F).opacity(0.55), location: 0.55),
                    .init(color: Color(hex: 0x1E3A5F).opacity(0.18), location: 1.0)
                ],
                startPoint: .leading,
                endPoint: .trailing
            )

            VStack(alignment: .leading, spacing: 8) {
                Text(heroTitle)
                    .font(AppFont.hero)
                    .foregroundStyle(.white)
                    .lineLimit(1)

                Text(plan.payload.routeSummary)
                    .font(AppFont.bodyLg)
                    .foregroundStyle(Color.white.opacity(0.92))
                    .lineLimit(2)

                HStack(spacing: 8) {
                    heroPill(icon: "calendar", text: "\(plan.payload.totalDays)天\(plan.payload.totalNights)晚", fg: AppColor.textPrimary)
                    if !plan.payload.strategyLabel.isEmpty {
                        heroPill(icon: "tram.fill", text: plan.payload.strategyLabel, fg: AppColor.textPrimary)
                    }
                    heroPill(icon: nil, text: "¥\(Int(plan.payload.budget.totalMin).formatted()) 起", fg: AppColor.orange)
                }
                .padding(.top, 4)
            }
            .padding(AppSpacing.lg)
        }
        .frame(height: 164)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 6)
    }

    private func heroPill(icon: String?, text: String, fg: Color) -> some View {
        HStack(spacing: 4) {
            if let icon {
                Image(systemName: icon)
                    .font(AppFont.micro)
            }
            Text(text)
                .font(AppFont.captionBold)
                .lineLimit(1)
        }
        .foregroundStyle(fg)
        .padding(.horizontal, 11)
        .padding(.vertical, 6)
        .background(Color.white.opacity(0.92))
        .clipShape(Capsule())
    }

    // MARK: - Route Overview Serpentine Card

    private var routeOverviewCard: some View {
        AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack(spacing: 8) {
                    Image(systemName: "building.2.crop.circle")
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.primary)
                    Text("路线概览")
                        .font(AppFont.sectionTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    if let totalTime = RouteDuration.label(plan.payload.totalTravelMinutes) {
                        Text("全程约 \(totalTime)")
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                }

                CurvedCityRouteFlow(planNodes: plan.payload.nodes, legs: plan.payload.legs)
                    .padding(.vertical, 4)
            }
        }
    }

    // MARK: - City Stops Card (Grouped inside one clean borderless card)

    private var cityStopsCard: some View {
        let visitNodes = plan.payload.nodes.filter { $0.role == "VISIT" }
        return AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack(spacing: 8) {
                    Image(systemName: "building.columns")
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.primary)
                    Text("城市与停留")
                        .font(AppFont.sectionTitle)
                        .foregroundStyle(AppColor.textPrimary)
                }

                ForEach(Array(visitNodes.enumerated()), id: \.element.id) { idx, node in
                    if idx > 0 {
                        Divider().opacity(0.5)
                    }

                    VStack(alignment: .leading, spacing: 10) {
                        Button {
                            previewCity = RoutePreviewCity(cityName: node.parentCityName ?? node.primaryTitle)
                        } label: {
                            HStack(spacing: 12) {
                                TravelIllustrationView(
                                    scene: TravelIllustrationScene.resolveForCity(node.parentCityName ?? node.primaryTitle),
                                    remoteURL: node.coverImageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                                )
                                    .frame(width: 96, height: 70)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))

                                VStack(alignment: .leading, spacing: 6) {
                                    HStack(spacing: 6) {
                                        Text(node.primaryTitle)
                                            .font(AppFont.titleLg)
                                            .foregroundStyle(AppColor.textPrimary)
                                            .lineLimit(1)
                                        if node.stayNights > 0 {
                                            AppTag("住\(node.stayNights)晚", tone: .secondary)
                                        }
                                        if node.source == "ai_recommended" {
                                            AppTag("顺路", tone: .lavender)
                                        }
                                    }

                                    if let cityLabel = node.anchorCityLabel {
                                        Text(cityLabel)
                                            .font(AppFont.caption)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .lineLimit(1)
                                    }

                                    if let reason = node.recommendationReason, !reason.isEmpty {
                                        Text(reason)
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .lineLimit(2)
                                    } else if let highlights = node.highlights, !highlights.isEmpty {
                                        Text(highlights.prefix(3).joined(separator: "、"))
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .lineLimit(2)
                                    }
                                }

                                Spacer(minLength: 4)

                                Image(systemName: "chevron.right")
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        if let landmarks = cityLandmarks[node.name], !landmarks.isEmpty {
                            ScrollView(.horizontal, showsIndicators: false) {
                                HStack(spacing: 10) {
                                    ForEach(landmarks) { item in
                                        Button {
                                            selectedLandmark = item
                                        } label: {
                                            landmarkMiniCard(item)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private func landmarkMiniCard(_ item: CityLandmarkItem) -> some View {
        VStack(alignment: .leading, spacing: 5) {
            TravelIllustrationView(
                scene: item.category == "FOOD" ? .food : .museum,
                remoteURL: item.imageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
            )
            .frame(width: 132, height: 72)
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))

            Text(item.name)
                .font(AppFont.captionBold)
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
            Text(item.ticketInfo)
                .font(AppFont.micro)
                .foregroundStyle(AppColor.primary)
                .lineLimit(1)
        }
        .frame(width: 132, alignment: .leading)
        .padding(7)
        .background(AppColor.bgSoft)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
    }

    // MARK: - Intercity Transport Legs Card

    private var intercityLegsCard: some View {
        AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack(spacing: 8) {
                    Image(systemName: "tram.fill")
                        .font(AppFont.headlineMd)
                        .foregroundStyle(AppColor.primary)
                    Text("城际交通")
                        .font(AppFont.sectionTitle)
                        .foregroundStyle(AppColor.textPrimary)
                }

                ForEach(Array(plan.payload.legs.enumerated()), id: \.element.id) { idx, leg in
                    if idx > 0 {
                        Divider().opacity(0.5)
                    }
                    let visual = TransportModeVisual.from(leg.mode)
                    HStack(spacing: 12) {
                        VStack(spacing: 3) {
                            TransportArtworkView(mode: leg.mode, width: 42, height: 22)
                            Text(visual.label)
                                .font(AppFont.micro)
                                .foregroundStyle(AppColor.onPrimaryContainer)
                        }
                        .frame(width: 56, height: 50)
                        .background(AppColor.primaryContainer)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                        VStack(alignment: .leading, spacing: 5) {
                            Text("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName)")
                                .font(AppFont.cardTitle)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)

                            if let minP = leg.priceMin {
                                let maxP = leg.priceMax ?? minP
                                Text(maxP > minP ? "¥\(Int(minP))–\(Int(maxP))" : "¥\(Int(minP))起")
                                    .font(AppFont.priceMd)
                                    .foregroundStyle(AppColor.orange)
                            }
                        }

                        Spacer(minLength: 4)

                        if let duration = RouteDuration.label(leg.durationMinutes) {
                            HStack(spacing: 4) {
                                Image(systemName: "clock")
                                    .font(AppFont.micro)
                                Text(duration)
                                    .font(AppFont.captionBold.monospacedDigit())
                            }
                            .foregroundStyle(AppColor.textSecondary)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(AppColor.bgSoft)
                            .clipShape(Capsule())
                        }
                    }
                }
            }
        }
    }

    // MARK: - Budget Breakdown Card

    private var budgetCard: some View {
        AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: 12) {
                Text("预算明细")
                    .font(AppFont.sectionTitle)
                    .foregroundStyle(AppColor.textPrimary)

                budgetDotRow(color: AppColor.skyBlue, label: "城际交通", min: plan.payload.budget.transportMin, max: plan.payload.budget.transportMax)
                budgetDotRow(color: AppColor.mintTeal, label: "酒店住宿", min: plan.payload.budget.hotelMin, max: plan.payload.budget.hotelMax)
                budgetDotRow(color: AppColor.warmSun, label: "餐饮与门票", min: plan.payload.budget.foodAndTicketMin, max: plan.payload.budget.foodAndTicketMax)
            }
        }
    }

    private func budgetDotRow(color: Color, label: String, min: Double, max: Double) -> some View {
        HStack(spacing: 10) {
            Circle()
                .fill(color)
                .frame(width: 10, height: 10)
            Text(label)
                .font(AppFont.bodyLg)
                .foregroundStyle(AppColor.textPrimary)
            Spacer()
            Text("¥\(Int(min).formatted()) – \(Int(max).formatted())")
                .font(AppFont.labelLg.monospacedDigit())
                .foregroundStyle(AppColor.textPrimary)
        }
    }

    @ViewBuilder
    private var warningsSection: some View {
        if !plan.payload.warnings.isEmpty {
            AppCard(padding: 14, cornerRadius: AppRadius.lg, style: .subtle) {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(plan.payload.warnings, id: \.self) { warning in
                        Label(warning, systemImage: "info.circle")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                }
            }
        }
    }

    // MARK: - Sticky Bottom Confirm Bar

    private var stickyConfirmBar: some View {
        HStack(spacing: 14) {
            HStack(spacing: 10) {
                Image(systemName: "wallet.pass")
                    .font(AppFont.headlineMd)
                    .foregroundStyle(AppColor.textSecondary)

                VStack(alignment: .leading, spacing: 2) {
                    Text("参考总预算")
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                    Text("¥\(Int(plan.payload.budget.totalMin).formatted())–\(Int(plan.payload.budget.totalMax).formatted())")
                        .font(AppFont.monoMd)
                        .foregroundStyle(AppColor.orange)
                        .lineLimit(1)
                }
            }

            Spacer(minLength: 4)

            if let existing = appState.confirmedTrip(for: plan) {
                AppButton("查看行程", icon: "arrow.right", variant: .emerald) {
                    onConfirmed(existing)
                }
            } else {
                AppButton("选定这条路线", variant: .primary, isLoading: isConfirming) {
                    isConfirming = true
                    Task {
                        let trip = await appState.confirmTrip(from: plan)
                        isConfirming = false
                        onConfirmed(trip)
                    }
                }
            }
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, 12)
        .padding(.bottom, 16)
        .background(
            AppColor.surfaceCard
                .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: -4)
                .ignoresSafeArea(edges: .bottom)
        )
    }

    private func loadLandmarks() async {
        guard !appState.useOfflineDemoMode else { return }
        let visitCities = Set(plan.payload.nodes.filter { $0.role == "VISIT" }.map(\.name))
        for city in visitCities {
            if let items = try? await appState.apiClient.fetchCityLandmarks(cityName: city), !items.isEmpty {
                cityLandmarks[city] = items
            }
        }
    }
}

// MARK: - Route Preview City Target
private struct RoutePreviewCity: Identifiable {
    let id = UUID()
    let cityName: String
}

// MARK: - Landmark Detail Sheet
private struct LandmarkDetailSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    let landmark: CityLandmarkItem

    var body: some View {
        NavigationStack {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 16) {
                    if let urlStr = landmark.imageUrl, let url = appState.apiClient.absoluteMediaURL(urlStr) {
                        AsyncImage(url: url) { phase in
                            if let img = phase.image {
                                img.resizable().scaledToFill()
                            } else {
                                Color.gray.opacity(0.15)
                            }
                        }
                        .frame(height: 180)
                        .frame(maxWidth: .infinity)
                        .clipped()
                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        Text(landmark.name)
                            .font(AppFont.headlineMd)
                            .foregroundStyle(AppColor.textPrimary)
                        if !landmark.summary.isEmpty {
                            Text(landmark.summary)
                                .font(AppFont.bodyMd)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }

                    AppCard(padding: 14, cornerRadius: AppRadius.lg, style: .subtle) {
                        VStack(alignment: .leading, spacing: 10) {
                            infoRow(icon: "ticket", label: "门票信息", value: landmark.ticketInfo)
                            infoRow(icon: "clock", label: "开放时间", value: landmark.openHours)
                            if landmark.durationMin > 0 {
                                infoRow(icon: "hourglass", label: "建议游玩", value: "约 \(landmark.durationMin) 分钟")
                            }
                        }
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .navigationTitle("地标详情")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func infoRow(icon: String, label: String, value: String) -> some View {
        HStack(alignment: .top, spacing: 8) {
            Image(systemName: icon)
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.primary)
                .frame(width: 20)
            Text(label)
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.textSecondary)
            Spacer()
            Text(value)
                .font(AppFont.bodySm)
                .foregroundStyle(AppColor.textPrimary)
                .multilineTextAlignment(.trailing)
        }
    }
}
