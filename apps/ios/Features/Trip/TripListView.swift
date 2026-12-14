import MapKit
import SwiftUI

public struct TripListView: View {
    @Environment(AppState.self) private var appState
    @State private var selectedFilter: String = "ALL"
    @State private var searchText: String = ""
    let onOpenTrip: (TripDetail) -> Void
    let onStartNewAIPlan: () -> Void

    private var filteredTrips: [TripDetail] {
        appState.trips.filter { trip in
            let matchesState = selectedFilter == "ALL" || trip.state.uppercased() == selectedFilter
            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
            let matchesQuery = q.isEmpty
                || trip.title.localizedCaseInsensitiveContains(q)
                || trip.routeSummary.localizedCaseInsensitiveContains(q)
                || (trip.themeName?.localizedCaseInsensitiveContains(q) ?? false)
            return matchesState && matchesQuery
        }
    }

    public var body: some View {
        VStack(spacing: 0) {
            // V2.0 crisp #F4F9FC Header (07_trips.svg)
            HStack(alignment: .firstTextBaseline) {
                Text("我的行程")
                    .font(.system(size: 25, weight: .bold))
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Button(action: onStartNewAIPlan) {
                    Text("＋ 新建")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(AppColor.primary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.top, 12)
            .padding(.bottom, 12)
            .background(Color(hex: 0xF4F9FC))

            ScrollView(showsIndicators: false) {
                VStack(alignment: .leading, spacing: 14) {
                    // Search field (07_trips.svg)
                    HStack(spacing: 8) {
                        Image(systemName: "magnifyingglass")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(AppColor.textSecondary)
                        TextField("搜索旅行名称或目的地", text: $searchText)
                            .font(.system(size: 15, weight: .medium))
                            .foregroundStyle(AppColor.textPrimary)
                        if !searchText.isEmpty {
                            Button { searchText = "" } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.horizontal, 14)
                    .frame(height: 46)
                    .background(Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(AppColor.borderSubtle, lineWidth: 1)
                    )

                    // V2.0 Macaron Multi-Color Filter Chips (07_trips.svg)
                    FlowLayout(spacing: 8) {
                        filterChip(code: "ALL", label: "全部", fg: AppColor.primary, bg: AppColor.primaryContainer)
                        filterChip(code: "READY", label: "待出发", fg: AppColor.secondary, bg: AppColor.secondaryContainer)
                        filterChip(code: "ACTIVE", label: "进行中", fg: AppColor.sunlightOrange, bg: AppColor.warningContainer)
                        filterChip(code: "COMPLETED", label: "已完成", fg: AppColor.onLavenderContainer, bg: AppColor.lavenderContainer)
                    }

                    if filteredTrips.isEmpty {
                        VStack(spacing: 14) {
                            TravelIllustrationView(scene: .river)
                                .frame(height: 112)
                                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                            Text(selectedFilter == "ALL" && searchText.isEmpty ? "还没有旅行计划" : "没有找到匹配的行程")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)

                            AppButton("开始规划", icon: "sparkles", variant: .aiGradient, fullWidth: false) {
                                onStartNewAIPlan()
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(16)
                        .background(Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .stroke(AppColor.borderSubtle, lineWidth: 1)
                        )
                    } else {
                        ForEach(filteredTrips) { trip in
                            illustratedTripCard(trip: trip)
                        }
                    }
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 12)
                .padding(.bottom, 96)
            }
            .background(AppColor.bgPage)
            .refreshable {
                await appState.refreshTrips()
            }
        }
        .background(AppColor.bgPage)
        .task {
            await appState.refreshTrips()
        }
    }

    private func filterChip(code: String, label: String, fg: Color, bg: Color) -> some View {
        let active = selectedFilter == code
        return Button {
            selectedFilter = code
        } label: {
            Text(label)
                .font(.system(size: 13, weight: .semibold))
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .foregroundStyle(active ? .white : fg)
                .padding(.horizontal, 14)
                .frame(height: 34)
                .background(active ? AppColor.primary : bg)
                .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func illustratedTripCard(trip: TripDetail) -> some View {
        let scene = TravelIllustrationScene.resolve(
            themeName: trip.themeName ?? trip.title,
            routeSummary: trip.routeSummary,
            primaryMode: trip.legs.first?.mode
        )
        let statusColor: Color = trip.state == "ACTIVE"
            ? AppColor.sunlightOrange
            : (trip.state == "COMPLETED" ? AppColor.secondary : AppColor.primary)
        let statusCue: String = trip.state == "ACTIVE"
            ? "进行中 · 继续今日行程 ›"
            : (trip.state == "COMPLETED" ? "已完成 · 查看回顾 ›" : "待出发 · 继续准备 ›")

        return Button {
            onOpenTrip(trip)
        } label: {
            HStack(alignment: .center, spacing: 12) {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
                )
                .frame(width: 96, height: 80)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                VStack(alignment: .leading, spacing: 5) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(trip.themeName ?? trip.title)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        if let minB = trip.budgetMin {
                            Text("¥\(Int(minB))起")
                                .font(.system(size: 13, weight: .semibold))
                                .monospacedDigit()
                                .foregroundStyle(AppColor.sunlightOrange)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                    }

                    Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)

                    HStack(spacing: 6) {
                        Text(statusCue)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(statusColor)
                            .lineLimit(1)
                        if let topo = trip.routeTopology, topo == "LOOP" {
                            RouteTopologyBadge(topology: topo)
                        }
                    }
                }
            }
            .padding(10)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: 15, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 15, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }
}

public struct TripDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    @State private var trip: TripDetail
    @State private var cameraPosition: MapCameraPosition = .automatic
    @State private var showEditSheet = false
    @State private var showDeleteConfirm = false

    public init(trip: TripDetail) {
        self._trip = State(initialValue: trip)
    }

    private var coords: [CLLocationCoordinate2D] {
        trip.stops.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                AppCard(padding: 14, style: .elevated) {
                    VStack(alignment: .leading, spacing: 12) {
                        TravelIllustrationView(
                            scene: TravelIllustrationScene.resolve(
                                themeName: trip.themeName ?? trip.title,
                                routeSummary: trip.routeSummary,
                                primaryMode: trip.legs.first?.mode
                            ),
                            remoteURL: trip.themeIllustrationUrl.flatMap { URL(string: $0) }
                        )
                        .frame(height: 118)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                        HStack(alignment: .firstTextBaseline) {
                            Text(trip.themeName ?? trip.title)
                                .font(AppFont.headlineLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            if let minB = trip.budgetMin {
                                Text("¥\(Int(minB))起")
                                    .font(.system(size: 18, weight: .bold))
                                    .monospacedDigit()
                                    .foregroundStyle(AppColor.sunlightOrange)
                            }
                        }

                        Text(trip.routeSummary)
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textSecondary)

                        FlowLayout(spacing: 6) {
                            AppTag(trip.state == "ACTIVE" ? "进行中" : "已确认", tone: trip.state == "ACTIVE" ? .success : .neutral)
                            if let theme = trip.themeName, !theme.isEmpty {
                                TripThemeBanner(themeName: theme, colorHex: trip.themeColorHex)
                            }
                            if let topo = trip.routeTopology, !topo.isEmpty {
                                RouteTopologyBadge(topology: topo)
                            }
                        }

                        Text("\(trip.startDate ?? "灵活日期") · \(trip.totalDays)天")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)

                        NavigationLink {
                            TravelModeView(trip: trip)
                        } label: {
                            HStack {
                                Image(systemName: "figure.walk.motion")
                                Text("开启旅行模式 · 打卡与足迹")
                                    .font(AppFont.labelLg)
                                Spacer()
                                Image(systemName: "chevron.right")
                            }
                            .foregroundStyle(.white)
                            .padding(.horizontal, 16)
                            .frame(height: 44)
                            .background(AppColor.primary)
                            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .padding(.top, 4)

                        HStack(spacing: 8) {
                            ForEach(TripPrepTab.allCases, id: \.self) { tab in
                                NavigationLink {
                                    TripPrepView(trip: trip, initialTab: tab)
                                } label: {
                                    Text(tab.title)
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(AppColor.textPrimary)
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 36)
                                        .background(AppColor.bgSoft)
                                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }

                Map(position: $cameraPosition) {
                    if coords.count >= 2 {
                        MapPolyline(coordinates: coords)
                            .stroke(AppColor.primary, lineWidth: 3.5)
                    }
                    ForEach(trip.stops) { stop in
                        Annotation(stop.displayName, coordinate: CLLocationCoordinate2D(latitude: stop.latitude, longitude: stop.longitude)) {
                            Text("\(stop.seq). \(stop.displayName)")
                                .font(.system(size: 12, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(stop.source == "ai_recommended" ? AppColor.secondary : AppColor.primary)
                                .clipShape(Capsule())
                        }
                    }
                }
                .frame(height: 210)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))

                Text("旅程路线")
                    .font(AppFont.titleLg)
                    .foregroundStyle(AppColor.textPrimary)

                VStack(spacing: 0) {
                    ForEach(Array(trip.stops.enumerated()), id: \.element.id) { idx, stop in
                        let isFirst = idx == 0
                        let isLast = idx == trip.stops.count - 1
                        let nodeStyle: RouteNodeStyle = stop.role == "ORIGIN"
                            ? .origin
                            : (stop.source == "ai_recommended" ? .recommended : .destination)
                        let nextLeg = trip.legs.first(where: { $0.fromNodeKey == stop.nodeKey })

                        RouteTimelineRow(style: nodeStyle, isFirst: isFirst, isLast: isLast, dashedBelow: nextLeg != nil) {
                            VStack(alignment: .leading, spacing: 8) {
                                AppCard(padding: 14) {
                                    VStack(alignment: .leading, spacing: 6) {
                                        HStack {
                                            Text(stop.displayName)
                                                .font(AppFont.titleLg)
                                                .foregroundStyle(AppColor.textPrimary)
                                            if stop.role == "ORIGIN" {
                                                AppTag("出发地", tone: .neutral)
                                            } else if stop.source == "ai_recommended" {
                                                AppTag("顺路推荐", tone: .secondary)
                                            }
                                            Spacer()
                                            if stop.stayNights > 0 {
                                                Text("住 \(stop.stayNights) 晚")
                                                    .font(AppFont.labelMd)
                                                    .foregroundStyle(AppColor.primary)
                                            }
                                        }
                                        if stop.role != "ORIGIN", let highlights = stop.highlights, !highlights.isEmpty {
                                            Text(highlights.joined(separator: " · "))
                                                .font(AppFont.bodySm)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                        HStack(spacing: 8) {
                                            Spacer()
                                            if stop.role != "ORIGIN" {
                                                NavigationLink {
                                                    CityGuideView(trip: trip, stop: stop)
                                                } label: {
                                                    Label("每日攻略", systemImage: "list.bullet.rectangle.portrait")
                                                        .font(AppFont.labelSm)
                                                        .lineLimit(1)
                                                        .fixedSize(horizontal: true, vertical: false)
                                                        .foregroundStyle(AppColor.secondary)
                                                        .padding(.horizontal, 12)
                                                        .frame(height: 32)
                                                        .background(AppColor.secondaryContainer)
                                                        .clipShape(Capsule())
                                                }
                                                .buttonStyle(.plain)
                                            }
                                            let navTarget = trip.navigationTarget(for: stop)
                                            NavigationLink {
                                                InAppNavigationView(
                                                    destinationName: navTarget.name,
                                                    destinationCoordinate: CLLocationCoordinate2D(latitude: navTarget.latitude, longitude: navTarget.longitude),
                                                    subtitle: navTarget.subtitle
                                                )
                                            } label: {
                                                Label(stop.role == "ORIGIN" ? navTarget.name : "导航", systemImage: "location.north.line.fill")
                                                    .font(AppFont.labelSm)
                                                    .lineLimit(1)
                                                    .fixedSize(horizontal: true, vertical: false)
                                                    .foregroundStyle(AppColor.primary)
                                                    .padding(.horizontal, 12)
                                                    .frame(height: 32)
                                                    .background(AppColor.primaryContainer)
                                                    .clipShape(Capsule())
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                }

                                if let leg = nextLeg, !isLast {
                                    VStack(alignment: .leading, spacing: 4) {
                                        HStack(spacing: 6) {
                                            Image(systemName: leg.mode == "FLIGHT" ? "airplane" : "tram.fill")
                                                .font(.system(size: 11, weight: .semibold))
                                                .foregroundStyle(AppColor.primary)
                                            Text("\(leg.fromStation ?? leg.fromName) → \(leg.toStation ?? leg.toName)")
                                                .font(AppFont.labelSm)
                                                .foregroundStyle(AppColor.textSecondary)
                                                .lineLimit(1)
                                            Spacer()
                                            Text("约\(leg.durationMin ?? 90)分")
                                                .font(AppFont.labelSm)
                                                .foregroundStyle(AppColor.textTertiary)
                                            if let minP = leg.priceMin {
                                                Text("¥\(Int(minP))起")
                                                    .font(AppFont.labelSm)
                                                    .foregroundStyle(AppColor.primary)
                                            }
                                        }
                                        if let note = leg.hubNote, !note.isEmpty {
                                            Text(note)
                                                .font(.system(size: 11))
                                                .foregroundStyle(AppColor.textTertiary)
                                                .lineLimit(1)
                                        }
                                    }
                                    .padding(.horizontal, 12)
                                    .padding(.vertical, 7)
                                    .background(AppColor.bgSoft)
                                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
                                }
                            }
                        }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 60)
        }
        .background(AppColor.bgPage)
        .navigationTitle("行程总览")
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .primaryAction) {
                Menu {
                    Button {
                        showEditSheet = true
                    } label: {
                        Label("编辑行程", systemImage: "pencil")
                    }
                    Button(role: .destructive) {
                        showDeleteConfirm = true
                    } label: {
                        Label("删除行程", systemImage: "trash")
                    }
                } label: {
                    Image(systemName: "ellipsis.circle")
                        .foregroundStyle(AppColor.textPrimary)
                }
            }
        }
        .sheet(isPresented: $showEditSheet) {
            EditTripSheet(trip: trip) { updated in
                trip = updated
            }
            .presentationDetents([.medium])
        }
        .alert("删除该行程？", isPresented: $showDeleteConfirm) {
            Button("取消", role: .cancel) {}
            Button("删除", role: .destructive) {
                Task {
                    try? await appState.deleteTrip(tripId: trip.tripId)
                    dismiss()
                }
            }
        }
    }
}

private struct EditTripSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    let trip: TripDetail
    let onSaved: (TripDetail) -> Void

    @State private var title: String = ""
    @State private var startDate: Date = Date()
    @State private var endDate: Date = Calendar.current.date(byAdding: .day, value: 4, to: Date()) ?? Date()
    @State private var isSaving = false
    @State private var errorMsg: String?

    private static let df: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    var body: some View {
        NavigationStack {
            Form {
                Section("基本信息") {
                    TextField("行程名称", text: $title)
                    DatePicker("出发日期", selection: $startDate, displayedComponents: .date)
                    DatePicker("结束日期", selection: $endDate, in: startDate..., displayedComponents: .date)
                }
                if let errorMsg {
                    Text(errorMsg)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.error)
                }
            }
            .navigationTitle("编辑行程")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isSaving ? "保存中…" : "保存") {
                        Task { await save() }
                    }
                    .disabled(isSaving || title.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }
            }
            .onAppear {
                title = trip.title
                if let s = trip.startDate, let parsed = Self.df.date(from: s) {
                    startDate = parsed
                }
                if let e = trip.endDate, let parsed = Self.df.date(from: e) {
                    endDate = max(startDate, parsed)
                }
            }
        }
    }

    private func save() async {
        isSaving = true
        errorMsg = nil
        defer { isSaving = false }
        do {
            let updated = try await appState.updateTripDetails(
                tripId: trip.tripId,
                title: title.trimmingCharacters(in: .whitespacesAndNewlines),
                startDate: Self.df.string(from: startDate),
                endDate: Self.df.string(from: endDate)
            )
            onSaved(updated)
            dismiss()
        } catch {
            errorMsg = error.localizedDescription
        }
    }
}
