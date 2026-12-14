import MapKit
import SwiftUI

public struct RouteDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let plan: PlanCandidate
    let onConfirmed: (TripDetail) -> Void

    @State private var isConfirming = false
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var cityLandmarks: [String: [CityLandmarkItem]] = [:]
    @State private var selectedLandmark: CityLandmarkItem?

    private struct LegSegment: Identifiable {
        let id: String
        let mode: String
        let start: CLLocationCoordinate2D
        let end: CLLocationCoordinate2D
        let isReturnArc: Bool

        var pathCoordinates: [CLLocationCoordinate2D] {
            guard isReturnArc else { return [start, end] }
            // Offset midpoint perpendicularly so outbound & return legs are clearly distinct arcs on the map
            let dLat = end.latitude - start.latitude
            let dLon = end.longitude - start.longitude
            let midLat = (start.latitude + end.latitude) / 2.0 + dLon * 0.14
            let midLon = (start.longitude + end.longitude) / 2.0 - dLat * 0.14
            return [start, CLLocationCoordinate2D(latitude: midLat, longitude: midLon), end]
        }

        var midpoint: CLLocationCoordinate2D {
            if isReturnArc {
                return pathCoordinates[1]
            }
            return CLLocationCoordinate2D(
                latitude: (start.latitude + end.latitude) / 2.0,
                longitude: (start.longitude + end.longitude) / 2.0
            )
        }
    }

    private var legSegments: [LegSegment] {
        let nodeByKey = Dictionary(uniqueKeysWithValues: plan.payload.nodes.map { ($0.key, $0) })
        let legs = plan.payload.legs
        let isTrueOutAndBack = plan.payload.routeTopology == "OUT_AND_BACK"
            || (legs.count == 2 && legs[0].fromKey == legs[1].toKey && legs[0].toKey == legs[1].fromKey)

        return Array(legs.enumerated()).compactMap { idx, leg in
            guard let fromNode = nodeByKey[leg.fromKey], let toNode = nodeByKey[leg.toKey] else { return nil }
            // Always connect city nodes seamlessly on the intercity overview map so air-to-rail transfers
            // never split into disconnected lines or drift to erroneous distant POI coordinates.
            let start = CLLocationCoordinate2D(latitude: fromNode.latitude, longitude: fromNode.longitude)
            let end = CLLocationCoordinate2D(latitude: toNode.latitude, longitude: toNode.longitude)
            return LegSegment(
                id: leg.id,
                mode: leg.mode,
                start: start,
                end: end,
                isReturnArc: isTrueOutAndBack && idx == 1
            )
        }
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: AppSpacing.lg) {
                    summaryHeaderCard
                    interactiveRouteMap
                    cityStopsSection
                    intercityLegsSection
                    budgetCard
                    warningsSection
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, AppSpacing.md)
                .padding(.bottom, 110)
            }

            stickyConfirmBar
        }
        .navigationTitle("路线详情")
        .navigationBarTitleDisplayMode(.inline)
        .toolbarBackground(.hidden, for: .navigationBar)
        .task {
            await loadLandmarks()
        }
        .sheet(item: $selectedLandmark) { landmark in
            LandmarkDetailSheet(landmark: landmark)
                .fitContentSheet(minHeight: 280)
        }
    }

    // MARK: - V2.1 S06 TripHero Header (137pt Banner -> Title -> 3-Metrics)
    private var summaryHeaderCard: some View {
        let heroScene = TravelIllustrationScene.resolve(
            themeName: plan.payload.themeName,
            routeSummary: plan.payload.routeSummary,
            primaryMode: plan.payload.legs.first?.mode
        )
        return VStack(alignment: .leading, spacing: 14) {
            ZStack(alignment: .topLeading) {
                TravelIllustrationView(
                    scene: heroScene,
                    remoteURL: plan.payload.themeIllustrationUrl.flatMap { URL(string: $0) }
                )
                .frame(height: 137)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                FlowLayout(spacing: 6, lineSpacing: 6) {
                    if let theme = plan.payload.themeName, !theme.isEmpty {
                        Text(theme)
                            .font(.system(size: 12, weight: .bold))
                            .foregroundStyle(Color.fromHexString(plan.payload.themeColorHex) ?? AppColor.primary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 5)
                            .background(Color.white.opacity(0.95))
                            .clipShape(Capsule())
                    }
                    if let topo = plan.payload.routeTopology {
                        RouteTopologyBadge(topology: topo, label: plan.payload.topologyLabel)
                    }
                }
                .padding(10)
            }

            VStack(alignment: .leading, spacing: 8) {
                Text(plan.payload.routeSummary)
                    .font(.system(size: 22, weight: .bold))
                    .foregroundStyle(AppColor.textPrimary)

                if !plan.payload.reasonSummary.isEmpty {
                    Text(plan.payload.reasonSummary)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                }

                // 3-metric white bordered strip (S06 spec)
                HStack(spacing: 0) {
                    metricCell(value: "\(plan.payload.totalDays)天\(plan.payload.totalNights)晚", label: "行程天数")
                    Divider().frame(height: 32)
                    metricCell(value: "约\(max(1, plan.payload.totalTravelMinutes / 60))h", label: "城际在途")
                    Divider().frame(height: 32)
                    metricCell(value: "¥\(Int(plan.payload.budget.totalMin))起", label: "参考预算", highlight: true)
                }
                .frame(height: 62)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .stroke(AppColor.borderSubtle, lineWidth: 1)
                )

                CurvedCityRouteFlow(planNodes: plan.payload.nodes)
                    .padding(.vertical, 4)
                    .padding(.horizontal, 8)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(AppColor.borderSubtle, lineWidth: 1)
                    )
            }
        }
    }

    private func metricCell(value: String, label: String, highlight: Bool = false) -> some View {
        VStack(spacing: 3) {
            Text(value)
                .font(.system(size: 16, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(highlight ? AppColor.sunlightOrange : AppColor.textPrimary)
                .lineLimit(1)
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(AppColor.textSecondary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity)
    }

    // MARK: - Map with Per-Leg Transport Mode Styles & Midpoint Icons
    private var interactiveRouteMap: some View {
        VStack(alignment: .leading, spacing: 8) {
            HStack {
                Text("城际路线总览")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                HStack(spacing: 8) {
                    ForEach(Array(Set(plan.payload.legs.map(\.mode))).sorted(), id: \.self) { mode in
                        TransportModeBadge(mode: mode)
                    }
                }
            }

            Map(position: $cameraPosition) {
                ForEach(legSegments) { seg in
                    let style = TransportModeVisual.from(seg.mode)
                    MapPolyline(coordinates: seg.pathCoordinates)
                        .stroke(
                            seg.isReturnArc ? AppColor.secondary : style.color,
                            style: (style.isDashed || seg.isReturnArc)
                                ? StrokeStyle(lineWidth: 3.5, dash: [7, 5])
                                : StrokeStyle(lineWidth: 3.5)
                        )

                    Annotation("", coordinate: seg.midpoint) {
                        Image(systemName: style.symbol)
                            .font(.system(size: 11, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 24, height: 24)
                            .background(style.color)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(.white, lineWidth: 1.5))
                    }
                }

                ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                    Annotation(node.name, coordinate: CLLocationCoordinate2D(latitude: node.latitude, longitude: node.longitude)) {
                        VStack(spacing: 2) {
                            Text("\(idx + 1). \(node.name)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(node.source == "ai_recommended" ? AppColor.secondary : AppColor.primary)
                                .clipShape(Capsule())
                            Circle()
                                .fill(node.source == "ai_recommended" ? AppColor.mintTeal : AppColor.skyBlue)
                                .frame(width: 9, height: 9)
                        }
                    }
                }
            }
            .frame(height: 230)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        }
    }

    // MARK: - City Stops with Rich Landmark Strip
    private var cityStopsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("城市节点与地标")
                .font(AppFont.titleLg)
                .foregroundStyle(AppColor.textPrimary)

            ForEach(Array(plan.payload.nodes.enumerated()), id: \.element.id) { idx, node in
                AppCard(padding: 12) {
                    VStack(alignment: .leading, spacing: 10) {
                        // V2.1 S06 Left-Illustration (92×75) + Right-Text City Row
                        HStack(alignment: .top, spacing: 12) {
                            if node.role == "VISIT" {
                                TravelIllustrationView(scene: TravelIllustrationScene.resolveForCity(node.name))
                                    .frame(width: 92, height: 75)
                                    .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
                            }

                            VStack(alignment: .leading, spacing: 6) {
                                HStack(alignment: .center, spacing: 6) {
                                    Text("\(idx + 1). \(node.name)")
                                        .font(.system(size: 16, weight: .bold))
                                        .foregroundStyle(AppColor.textPrimary)
                                        .lineLimit(1)
                                    if node.role == "ORIGIN" {
                                        AppTag("出发地", tone: .neutral)
                                    } else if node.role == "RETURN" {
                                        AppTag("返程", tone: .neutral)
                                    } else if node.source == "ai_recommended" {
                                        AppTag("顺路推荐", tone: .lavender)
                                    } else {
                                        AppTag("必去", tone: .primary)
                                    }
                                    Spacer(minLength: 4)
                                    if node.stayNights > 0 {
                                        Text("住\(node.stayNights)晚")
                                            .font(AppFont.labelMd)
                                            .foregroundStyle(AppColor.primary)
                                            .lineLimit(1)
                                            .fixedSize(horizontal: true, vertical: false)
                                    }
                                }

                                if let reason = node.recommendationReason {
                                    Text(reason)
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.secondary)
                                        .lineLimit(2)
                                } else if node.role == "VISIT", let highlights = node.highlights, !highlights.isEmpty {
                                    Text(highlights.prefix(3).joined(separator: " · "))
                                        .font(AppFont.bodySm)
                                        .foregroundStyle(AppColor.textSecondary)
                                        .lineLimit(2)
                                }
                            }
                        }

                        if node.role == "VISIT" {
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
                            } else if let highlights = node.highlights, !highlights.isEmpty {
                                FlowLayout(spacing: 6, lineSpacing: 6) {
                                    ForEach(highlights, id: \.self) { h in
                                        Text(h)
                                            .font(AppFont.labelSm)
                                            .lineLimit(1)
                                            .fixedSize(horizontal: true, vertical: false)
                                            .foregroundStyle(AppColor.textSecondary)
                                            .padding(.horizontal, 8)
                                            .padding(.vertical, 4)
                                            .background(AppColor.bgSoft)
                                            .clipShape(Capsule())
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
        VStack(alignment: .leading, spacing: 6) {
            ZStack(alignment: .bottomLeading) {
                if let urlStr = item.imageUrl, let url = URL(string: urlStr) {
                    AsyncImage(url: url) { phase in
                        if let img = phase.image {
                            img.resizable().scaledToFill()
                        } else {
                            landmarkPlaceholder(category: item.category)
                        }
                    }
                } else {
                    landmarkPlaceholder(category: item.category)
                }
            }
            .frame(width: 142, height: 78)
            .clipped()
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))

            Text(item.name)
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
            Text(item.ticketInfo)
                .font(.system(size: 11))
                .foregroundStyle(AppColor.primary)
                .lineLimit(1)
        }
        .frame(width: 142, alignment: .leading)
        .padding(8)
        .background(AppColor.bgSoft)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
    }

    private func landmarkPlaceholder(category: String) -> some View {
        TravelIllustrationView(scene: category == "FOOD" ? .food : .museum)
    }

    // MARK: - Task-Oriented Intercity Transport Legs
    private var intercityLegsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("城际交通分段")
                .font(AppFont.titleLg)
                .foregroundStyle(AppColor.textPrimary)

            ForEach(Array(plan.payload.legs.enumerated()), id: \.element.id) { idx, leg in
                AppCard(padding: 14) {
                    VStack(alignment: .leading, spacing: 8) {
                        HStack(spacing: 8) {
                            Text("第\(idx + 1)段")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.textTertiary)
                            TransportModeBadge(mode: leg.mode)
                            Spacer()
                            if let minP = leg.priceMin {
                                let maxP = leg.priceMax ?? minP
                                Text(maxP > minP ? "¥\(Int(minP))–\(Int(maxP))" : "¥\(Int(minP))起")
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.primary)
                            }
                        }

                        HStack(spacing: 6) {
                            Text(leg.fromStation ?? leg.fromName)
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)
                            TransportConnectorArrow(mode: leg.mode)
                            Text(leg.toStation ?? leg.toName)
                                .font(AppFont.labelLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            Text("约 \(leg.durationMinutes ?? 90) 分")
                                .font(AppFont.labelSm)
                                .foregroundStyle(AppColor.textSecondary)
                        }

                        if let hubNote = leg.hubNote, !hubNote.isEmpty {
                            Text(hubNote)
                                .font(.system(size: 11))
                                .foregroundStyle(AppColor.textTertiary)
                                .lineLimit(2)
                        }
                    }
                }
            }
        }
    }

    private var budgetCard: some View {
        AppCard {
            VStack(alignment: .leading, spacing: 8) {
                Text("预算参考拆分（\(plan.payload.budget.currency)）")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)
                budgetRow("城际交通（含接驳）", min: plan.payload.budget.transportMin, max: plan.payload.budget.transportMax)
                budgetRow("酒店住宿", min: plan.payload.budget.hotelMin, max: plan.payload.budget.hotelMax)
                budgetRow("餐饮与门票", min: plan.payload.budget.foodAndTicketMin, max: plan.payload.budget.foodAndTicketMax)
                Divider()
                budgetRow("合计参考", min: plan.payload.budget.totalMin, max: plan.payload.budget.totalMax, bold: true)
            }
        }
    }

    @ViewBuilder
    private var warningsSection: some View {
        if !plan.payload.warnings.isEmpty {
            VStack(alignment: .leading, spacing: 6) {
                ForEach(plan.payload.warnings, id: \.self) { warning in
                    Label(warning, systemImage: "info.circle")
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                }
            }
        }
    }

    private var stickyConfirmBar: some View {
        VStack(spacing: 0) {
            Divider()
            HStack(spacing: 12) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("参考总预算")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                    Text("¥\(Int(plan.payload.budget.totalMin))–\(Int(plan.payload.budget.totalMax))")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.primary)
                }
                Spacer()
                AppButton("选定这条路线", icon: "checkmark.circle.fill", variant: .primary, isLoading: isConfirming) {
                    isConfirming = true
                    Task {
                        let trip = await appState.confirmTrip(from: plan)
                        isConfirming = false
                        onConfirmed(trip)
                    }
                }
            }
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.vertical, 12)
            .background(Color.white)
        }
    }

    private func budgetRow(_ label: String, min: Double, max: Double, bold: Bool = false) -> some View {
        HStack {
            Text(label)
                .font(bold ? AppFont.labelLg : AppFont.bodySm)
                .foregroundStyle(bold ? AppColor.textPrimary : AppColor.textSecondary)
            Spacer()
            Text("¥\(Int(min)) – ¥\(Int(max))")
                .font(bold ? AppFont.monoMd : AppFont.bodySm)
                .foregroundStyle(bold ? AppColor.primary : AppColor.textPrimary)
        }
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

// MARK: - Amap-style Landmark Detail Sheet
private struct LandmarkDetailSheet: View {
    @Environment(\.dismiss) private var dismiss
    let landmark: CityLandmarkItem

    var body: some View {
        NavigationStack {
            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 16) {
                    if let urlStr = landmark.imageUrl, let url = URL(string: urlStr) {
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

                    VStack(alignment: .leading, spacing: 8) {
                        HStack {
                            Text(landmark.name)
                                .font(AppFont.headlineMd)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            AppTag(landmark.category == "FOOD" ? "美食" : "地标景点", tone: .primary)
                        }
                        Text(landmark.summary)
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textSecondary)
                    }

                    AppCard(padding: 14) {
                        VStack(alignment: .leading, spacing: 10) {
                            infoRow(icon: "ticket.fill", label: "门票参考", value: landmark.ticketInfo)
                            Divider()
                            infoRow(icon: "clock.fill", label: "开放时间", value: landmark.openHours)
                            Divider()
                            infoRow(icon: "hourglass", label: "建议游玩", value: "约 \(landmark.durationMin) 分钟")
                        }
                    }

                    if let lat = landmark.latitude, let lon = landmark.longitude {
                        NavigationLink {
                            InAppNavigationView(
                                destinationName: landmark.name,
                                destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lon),
                                subtitle: landmark.cityName
                            )
                        } label: {
                            Label("导航前往", systemImage: "location.north.line.fill")
                                .font(AppFont.labelLg)
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .frame(height: 46)
                                .background(AppColor.primary)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(AppSpacing.pageMargin)
            }
            .background(AppColor.bgPage)
            .navigationTitle(landmark.cityName)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
        }
    }

    private func infoRow(icon: String, label: String, value: String) -> some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: icon)
                .font(.system(size: 14))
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
