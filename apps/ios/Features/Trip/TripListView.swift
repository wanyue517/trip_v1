import MapKit
import SwiftUI

public struct TripListView: View {
    @Environment(AppState.self) private var appState
    @State private var selectedFilter: String = "ALL"
    let onOpenTrip: (TripDetail) -> Void
    let onStartNewAIPlan: () -> Void

    private var filteredTrips: [TripDetail] {
        if selectedFilter == "ALL" { return appState.trips }
        return appState.trips.filter { $0.state.uppercased() == selectedFilter }
    }

    public var body: some View {
        ScrollView(showsIndicators: false) {
            VStack(alignment: .leading, spacing: AppSpacing.lg) {
                HStack {
                    Text("我的行程")
                        .font(AppFont.headlineLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    AppButton("新建计划", icon: "plus", variant: .primary) {
                        onStartNewAIPlan()
                    }
                }

                // Clean filter bar across trip states
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach([("ALL", "全部"), ("ACTIVE", "进行中"), ("READY", "待出发"), ("COMPLETED", "已完成")], id: \.0) { code, label in
                            let active = selectedFilter == code
                            Button {
                                selectedFilter = code
                            } label: {
                                Text(label)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(active ? .white : AppColor.textSecondary)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .padding(.horizontal, 14)
                                    .frame(height: 34)
                                    .background(active ? AppColor.primary : Color.white)
                                    .clipShape(Capsule())
                                    .overlay(
                                        Capsule().stroke(active ? Color.clear : AppColor.borderSubtle, lineWidth: 0.75)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if filteredTrips.isEmpty {
                    AppCard(padding: 20, style: .standard) {
                        VStack(spacing: 12) {
                            Image(systemName: "suitcase.rolling")
                                .font(.system(size: 32))
                                .foregroundStyle(AppColor.textTertiary)
                            Text(selectedFilter == "ALL" ? "还没有旅行计划" : "该状态下暂无行程")
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            AppButton("去生成旅行计划", variant: .primary) {
                                onStartNewAIPlan()
                            }
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 12)
                    }
                } else {
                    ForEach(filteredTrips) { trip in
                        TicketStubCard {
                            VStack(alignment: .leading, spacing: 8) {
                                HStack(alignment: .firstTextBaseline) {
                                    HStack(spacing: 6) {
                                        if trip.state == "ACTIVE" {
                                            PulsingStatusDot(color: AppColor.success)
                                        }
                                        Text(trip.title)
                                            .font(AppFont.headlineMd)
                                            .foregroundStyle(AppColor.textPrimary)
                                    }
                                    Spacer()
                                    if let minB = trip.budgetMin {
                                        Text("¥\(Int(minB))起")
                                            .font(AppFont.monoMd)
                                            .foregroundStyle(AppColor.primary)
                                    }
                                }

                                FlowLayout(spacing: 6) {
                                    AppTag(
                                        trip.state == "ACTIVE" ? "进行中" : (trip.state == "COMPLETED" ? "已完成" : "待出发"),
                                        tone: trip.state == "ACTIVE" ? .success : .neutral
                                    )
                                    if let theme = trip.themeName, !theme.isEmpty {
                                        TripThemeBanner(themeName: theme, colorHex: trip.themeColorHex)
                                    }
                                    if let topo = trip.routeTopology, !topo.isEmpty {
                                        RouteTopologyBadge(topology: topo)
                                    }
                                }

                                Text("\(trip.startDate ?? "灵活日期") · 共 \(trip.totalDays) 天")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                        } bottom: {
                            HStack(spacing: 6) {
                                Image(systemName: "tram.fill")
                                    .font(.system(size: 11))
                                    .foregroundStyle(AppColor.primary)
                                Text(trip.routeSummary)
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(AppColor.textPrimary)
                                    .lineLimit(1)
                                Spacer()
                                Image(systemName: "chevron.right")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(AppColor.textTertiary)
                            }
                        }
                        .contentShape(Rectangle())
                        .onTapGesture { onOpenTrip(trip) }
                    }
                }
            }
            .padding(AppSpacing.pageMargin)
            .padding(.bottom, 108)
        }
        .background(AppColor.bgPage)
        .refreshable {
            await appState.refreshTrips()
        }
        .task {
            await appState.refreshTrips()
        }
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
                AppCard(padding: 16, style: .elevated) {
                    VStack(alignment: .leading, spacing: 10) {
                        HStack(alignment: .firstTextBaseline) {
                            Text(trip.title)
                                .font(AppFont.headlineLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Spacer()
                            if let minB = trip.budgetMin {
                                Text("¥\(Int(minB))起")
                                    .font(AppFont.monoMd)
                                    .foregroundStyle(AppColor.primary)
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
