import MapKit
import SwiftUI
import UIKit

public struct TripListView: View {
    @Environment(AppState.self) private var appState
    @State private var showPendingSheet = false
    @State private var showHistorySheet = false
    let onOpenTrip: (TripDetail) -> Void
    let onStartNewAIPlan: () -> Void

    /// Only currently ACTIVE / IN_PROGRESS trips show in the main header section.
    private var ongoingTrips: [TripDetail] {
        appState.trips.filter { $0.isOngoing }
    }

    /// Saved pending / paused trips live in the dedicated "待出发" drawer for 1-tap launch.
    private var pendingTrips: [TripDetail] {
        appState.trips.filter { !$0.isOngoing && ($0.state.uppercased() == "READY" || $0.state.uppercased() == "PAUSED") }
    }

    private var historyTrips: [TripDetail] {
        appState.trips.filter { !$0.isOngoing && $0.state.uppercased() != "READY" && $0.state.uppercased() != "PAUSED" }
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                HStack(alignment: .center, spacing: 8) {
                    Text("行程")
                        .font(.system(size: 25, weight: .bold))
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()

                    Button {
                        showPendingSheet = true
                    } label: {
                        HStack(spacing: 4) {
                            Image(systemName: "suitcase.fill")
                                .font(.system(size: 11, weight: .semibold))
                            Text(pendingTrips.isEmpty ? "待出发" : "待出发(\(pendingTrips.count))")
                                .font(.system(size: 12, weight: .semibold))
                        }
                        .foregroundStyle(pendingTrips.isEmpty ? AppColor.textSecondary : AppColor.primary)
                        .padding(.horizontal, 10)
                        .frame(height: 32)
                        .background(pendingTrips.isEmpty ? AppColor.surfaceCard : AppColor.primaryContainer)
                        .clipShape(Capsule())
                        .shadow(color: AppColor.shadowControl.opacity(0.25), radius: 4, x: 0, y: 2)
                    }
                    .buttonStyle(.plain)

                    if !historyTrips.isEmpty || !appState.trips.isEmpty {
                        Button {
                            showHistorySheet = true
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "clock.arrow.circlepath")
                                    .font(.system(size: 11, weight: .semibold))
                                Text("历史")
                                    .font(.system(size: 12, weight: .semibold))
                            }
                            .foregroundStyle(AppColor.textSecondary)
                            .padding(.horizontal, 10)
                            .frame(height: 32)
                            .background(AppColor.surfaceCard)
                            .clipShape(Capsule())
                            .shadow(color: AppColor.shadowControl.opacity(0.25), radius: 4, x: 0, y: 2)
                        }
                        .buttonStyle(.plain)
                    }

                    Button(action: onStartNewAIPlan) {
                        HStack(spacing: 4) {
                            Image(systemName: "plus")
                                .font(.system(size: 12, weight: .bold))
                            Text("新建")
                                .font(.system(size: 13, weight: .semibold))
                        }
                        .foregroundStyle(.white)
                        .padding(.horizontal, 12)
                        .frame(height: 32)
                        .background(AppColor.primary)
                        .clipShape(Capsule())
                    }
                    .buttonStyle(.plain)
                }
                .padding(.horizontal, AppSpacing.pageMargin)
                .padding(.top, 12)
                .padding(.bottom, 10)

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 20) {
                        // Header Section: Strictly Ongoing Trips Only
                        VStack(alignment: .leading, spacing: 12) {
                            if ongoingTrips.isEmpty {
                                VStack(spacing: 12) {
                                    Text("暂无进行中的行程")
                                        .font(AppFont.titleLg)
                                        .foregroundStyle(AppColor.textPrimary)

                                    HStack(spacing: 10) {
                                        if !pendingTrips.isEmpty {
                                            Button {
                                                showPendingSheet = true
                                            } label: {
                                                HStack(spacing: 5) {
                                                    Image(systemName: "play.fill")
                                                        .font(.system(size: 11, weight: .bold))
                                                    Text("待出发(\(pendingTrips.count))")
                                                        .font(AppFont.labelMd)
                                                }
                                                .foregroundStyle(AppColor.primary)
                                                .padding(.horizontal, 16)
                                                .frame(height: 40)
                                                .background(AppColor.primaryContainer)
                                                .clipShape(Capsule())
                                            }
                                            .buttonStyle(.plain)
                                        }

                                        AppButton("开始规划", icon: "sparkles", variant: .aiGradient, fullWidth: false) {
                                            onStartNewAIPlan()
                                        }
                                    }
                                }
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 18)
                                .padding(.horizontal, 16)
                                .background(AppColor.surfaceCard)
                                .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                                        .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
                                )
                                .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 2)
                            } else {
                                ForEach(ongoingTrips) { trip in
                                    illustratedTripCard(trip: trip)
                                }
                            }
                        }

                        // Merged Footprints Section right below ongoing trips
                        FootprintsView(isEmbedded: true)
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, 8)
                    .padding(.bottom, 28)
                }
                .refreshable {
                    await appState.refreshTrips()
                    await appState.refreshFootprints()
                }
            }
        }
        .task {
            await appState.refreshTrips()
        }
        .sheet(isPresented: $showPendingSheet) {
            PendingTripsSheet(
                trips: pendingTrips,
                hasOngoingTrip: !ongoingTrips.isEmpty,
                onSelect: { trip in
                    showPendingSheet = false
                    onOpenTrip(trip)
                },
                onStarted: { started in
                    showPendingSheet = false
                    onOpenTrip(started)
                }
            )
            .environment(appState)
        }
        .sheet(isPresented: $showHistorySheet) {
            TripHistorySheet(
                trips: appState.trips,
                onSelect: { trip in
                    showHistorySheet = false
                    onOpenTrip(trip)
                }
            )
            .environment(appState)
        }
    }

    private func illustratedTripCard(trip: TripDetail) -> some View {
        let scene = TravelIllustrationScene.resolve(
            themeName: trip.themeName ?? trip.title,
            routeSummary: trip.routeSummary,
            primaryMode: trip.legs.first?.mode
        )
        let statusColor: Color = trip.isOngoing
            ? AppColor.orange
            : (trip.state == "COMPLETED" ? AppColor.secondary : AppColor.primary)
        let statusCue: String = trip.state == "PAUSED" ? "已暂停" : trip.isOngoing
            ? "进行中"
            : (trip.state == "COMPLETED" ? "已完成" : "待出发")

        // Unified tight-padding concentric card: 8pt padding + 12pt 4-corner rounded image + 18pt outer card
        return Button {
            onOpenTrip(trip)
        } label: {
            HStack(alignment: .center, spacing: 11) {
                TravelIllustrationView(
                    scene: scene,
                    remoteURL: trip.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                )
                .frame(width: 96, height: 80)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                VStack(alignment: .leading, spacing: 6) {
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(trip.themeName ?? trip.title)
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        Spacer(minLength: 4)
                        if let minB = trip.budgetMin {
                            Text("¥\(Int(minB))起")
                                .font(.system(size: 12, weight: .semibold))
                                .monospacedDigit()
                                .foregroundStyle(AppColor.orange)
                                .lineLimit(1)
                        }
                    }

                    Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                        .font(.system(size: 13, weight: .medium))
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)

                    HStack(spacing: 6) {
                        Text(statusCue)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(statusColor)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 2.5)
                            .background(statusColor.opacity(0.12))
                            .clipShape(Capsule())
                        if let topo = trip.routeTopology, topo == "LOOP" {
                            RouteTopologyBadge(topology: topo)
                        }
                        Spacer()
                        Image(systemName: "chevron.right")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(AppColor.textTertiary)
                    }

                    if let topAlert = trip.alerts?.first {
                        let isCrit = topAlert.severity.uppercased() == "CRITICAL"
                        HStack(spacing: 5) {
                            Image(systemName: isCrit ? "exclamationmark.triangle.fill" : "calendar.badge.clock")
                                .font(.system(size: 10, weight: .bold))
                            Text(topAlert.title)
                                .font(.system(size: 11, weight: .semibold))
                                .lineLimit(1)
                        }
                        .foregroundStyle(isCrit ? Color(hex: 0xDC2626) : AppColor.orange)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background((isCrit ? Color(hex: 0xDC2626) : AppColor.orange).opacity(0.10))
                        .clipShape(Capsule())
                    }
                }
                .padding(.trailing, 4)
            }
            .padding(8)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
            )
            .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 3)
        }
        .buttonStyle(.plain)
    }
}

private struct PendingTripsSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let trips: [TripDetail]
    let hasOngoingTrip: Bool
    let onSelect: (TripDetail) -> Void
    let onStarted: (TripDetail) -> Void

    @State private var startingTripId: String?
    @State private var conflictTrip: TripDetail?

    var body: some View {
        ZStack {
            AppAmbientBackground()
            VStack(spacing: 0) {
                AppPageHeader(title: "待出发行程", onBack: { dismiss() })

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 12) {
                        if trips.isEmpty {
                            HStack(spacing: 10) {
                                Image(systemName: "suitcase")
                                    .font(.system(size: 16, weight: .semibold))
                                    .foregroundStyle(AppColor.primary)
                                    .frame(width: 34, height: 34)
                                    .background(AppColor.primaryContainer)
                                    .clipShape(Circle())
                                Text("暂无待出发行程")
                                    .font(AppFont.cardTitle)
                                    .foregroundStyle(AppColor.textSecondary)
                                Spacer()
                            }
                            .padding(14)
                            .background(AppColor.surfaceCard)
                            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                        } else {
                            ForEach(trips) { trip in
                                pendingTripRow(trip)
                            }
                        }
                    }
                    .padding(AppSpacing.pageMargin)
                }
            }
        }
        .alert("切换进行中的行程", isPresented: Binding(
            get: { conflictTrip != nil },
            set: { if !$0 { conflictTrip = nil } }
        )) {
            Button("取消", role: .cancel) { conflictTrip = nil }
            Button("切换并出发") {
                if let target = conflictTrip {
                    conflictTrip = nil
                    Task { await launchTrip(target, replaceActive: true) }
                }
            }
        } message: {
            Text("当前已有进行中的行程，出发后原行程将自动暂停保留。")
        }
    }

    private func pendingTripRow(_ trip: TripDetail) -> some View {
        let isPaused = trip.state.uppercased() == "PAUSED"
        return HStack(alignment: .center, spacing: 11) {
            Button { onSelect(trip) } label: {
                HStack(alignment: .center, spacing: 11) {
                    TravelIllustrationView(
                        scene: .resolve(
                            themeName: trip.themeName ?? trip.title,
                            routeSummary: trip.routeSummary,
                            primaryMode: trip.legs.first?.mode
                        ),
                        remoteURL: trip.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                    )
                    .frame(width: 84, height: 70)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    VStack(alignment: .leading, spacing: 5) {
                        HStack(spacing: 6) {
                            Text(trip.themeName ?? trip.title)
                                .font(AppFont.cardTitle)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                            if isPaused {
                                AppTag("已暂停", tone: .warning)
                            }
                        }
                        Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                        if let minB = trip.budgetMin {
                            Text("¥\(Int(minB))起")
                                .font(.system(size: 12, weight: .semibold).monospacedDigit())
                                .foregroundStyle(AppColor.orange)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
                .contentShape(Rectangle())
            }
            .buttonStyle(.plain)

            Button {
                if hasOngoingTrip {
                    conflictTrip = trip
                } else {
                    Task { await launchTrip(trip, replaceActive: false) }
                }
            } label: {
                Group {
                    if startingTripId == trip.tripId {
                        ProgressView().tint(.white).scaleEffect(0.75)
                    } else {
                        Text(isPaused ? "恢复" : "出发")
                            .font(.system(size: 12, weight: .bold))
                    }
                }
                .foregroundStyle(.white)
                .padding(.horizontal, 14)
                .frame(height: 32)
                .background(AppColor.primaryGradient)
                .clipShape(Capsule())
            }
            .buttonStyle(.plain)
            .disabled(startingTripId != nil)
        }
        .padding(8)
        .background(AppColor.surfaceCard)
        .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 18, style: .continuous)
                .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
        )
        .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 2)
    }

    private func launchTrip(_ trip: TripDetail, replaceActive: Bool) async {
        startingTripId = trip.tripId
        defer { startingTripId = nil }
        if let updated = try? await appState.startTrip(tripId: trip.tripId, replaceActive: replaceActive) {
            onStarted(updated)
        }
    }
}

private struct TripHistorySheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    let trips: [TripDetail]
    let onSelect: (TripDetail) -> Void

    @State private var searchText = ""
    @State private var selectedFilter = "ALL"

    private var filtered: [TripDetail] {
        trips.filter { trip in
            let matchesState = selectedFilter == "ALL" || trip.state.uppercased() == selectedFilter
                || (selectedFilter == "ACTIVE" && trip.isOngoing)
            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
            let matchesQ = q.isEmpty || trip.title.localizedCaseInsensitiveContains(q) || trip.routeSummary.localizedCaseInsensitiveContains(q)
            return matchesState && matchesQ
        }
    }

    var body: some View {
        ZStack {
            AppAmbientBackground()
            VStack(spacing: 0) {
                AppPageHeader(title: "历史与全部行程", onBack: { dismiss() })

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 12) {
                        HStack(spacing: 8) {
                            Image(systemName: "magnifyingglass")
                                .foregroundStyle(AppColor.textSecondary)
                            TextField("搜索行程或目的地", text: $searchText)
                                .font(AppFont.bodySm)
                        }
                        .padding(.horizontal, 12)
                        .frame(height: 40)
                        .background(AppColor.surfaceCard)
                        .clipShape(Capsule())

                        FlowLayout(spacing: 8) {
                            ForEach([("ALL", "全部"), ("ACTIVE", "进行中"), ("READY", "待出发"), ("PAUSED", "已暂停"), ("COMPLETED", "已完成")], id: \.0) { code, label in
                                let active = selectedFilter == code
                                Button {
                                    selectedFilter = code
                                } label: {
                                    Text(label)
                                        .font(AppFont.captionBold)
                                        .foregroundStyle(active ? .white : AppColor.textSecondary)
                                        .padding(.horizontal, 12)
                                        .frame(height: 30)
                                        .background(active ? AppColor.primary : AppColor.surfaceCard)
                                        .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }

                        if filtered.isEmpty {
                            AppCard(padding: 20) {
                                Text("暂无匹配行程")
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textTertiary)
                                    .frame(maxWidth: .infinity)
                            }
                        } else {
                            ForEach(filtered) { trip in
                                Button { onSelect(trip) } label: {
                                    HStack(spacing: 11) {
                                        TravelIllustrationView(
                                            scene: .resolve(themeName: trip.themeName ?? trip.title, routeSummary: trip.routeSummary),
                                            remoteURL: trip.themeIllustrationUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                                        )
                                        .frame(width: 84, height: 70)
                                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                                        VStack(alignment: .leading, spacing: 4) {
                                            Text(trip.themeName ?? trip.title)
                                                .font(AppFont.cardTitle)
                                                .foregroundStyle(AppColor.textPrimary)
                                                .lineLimit(1)
                                            Text("\(trip.totalDays)天 · \(trip.routeSummary)")
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                                .lineLimit(1)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.system(size: 12))
                                            .foregroundStyle(AppColor.textTertiary)
                                            .padding(.trailing, 4)
                                    }
                                    .padding(8)
                                    .background(AppColor.surfaceCard)
                                    .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
                                    .overlay(
                                        RoundedRectangle(cornerRadius: 18, style: .continuous)
                                            .stroke(AppColor.borderSubtle.opacity(0.75), lineWidth: 0.75)
                                    )
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(AppSpacing.pageMargin)
                }
            }
        }
    }
}

private struct TripPreviewCityTarget: Identifiable {
    let id = UUID()
    let cityName: String
}

public struct TripDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    /// Non-nil once saved/started (or when opened from an existing trip).
    @State private var trip: TripDetail?
    /// Non-nil when opened directly from an AI candidate route card (preview mode).
    private let previewPlan: PlanCandidate?
    private let onTripCreated: ((TripDetail) -> Void)?

    @State private var showRecapSheet = false
    @State private var showEditSheet = false
    @State private var showEditStopsSheet = false
    @State private var showShareTripSheet = false
    @State private var showDeleteConfirm = false
    @State private var previewCity: TripPreviewCityTarget?
    @State private var isStartingTrip = false
    @State private var isSavingPreview = false
    @State private var showStartConflictAlert = false
    @State private var startConflictMessage: String?

    public init(trip: TripDetail) {
        self._trip = State(initialValue: trip)
        self.previewPlan = nil
        self.onTripCreated = nil
    }

    public init(previewPlan: PlanCandidate, onTripCreated: ((TripDetail) -> Void)? = nil) {
        self._trip = State(initialValue: nil)
        self.previewPlan = previewPlan
        self.onTripCreated = onTripCreated
    }

    private var isPreviewMode: Bool { trip == nil && previewPlan != nil }

    private var displayTitle: String {
        if let trip {
            return trip.themeName ?? trip.title
        }
        if let plan = previewPlan {
            if let theme = plan.payload.themeName, !theme.isEmpty { return theme }
            return plan.payload.strategyLabel.isEmpty ? plan.payload.routeSummary : plan.payload.strategyLabel
        }
        return "行程总览"
    }

    private var displayRouteSummary: String {
        trip?.routeSummary ?? previewPlan?.payload.routeSummary ?? ""
    }

    private var displayTotalDays: Int {
        trip?.totalDays ?? previewPlan?.payload.totalDays ?? 1
    }

    private var displayTotalNights: Int {
        if let trip { return max(1, trip.totalDays - 1) }
        return previewPlan?.payload.totalNights ?? max(1, displayTotalDays - 1)
    }

    private var displayBudgetMin: Double? {
        trip?.budgetMin ?? previewPlan?.payload.budget.totalMin
    }

    private var displayBudgetMax: Double? {
        trip?.budgetMax ?? previewPlan?.payload.budget.totalMax
    }

    private var displayIllustrationURL: URL? {
        let raw = trip?.themeIllustrationUrl ?? previewPlan?.payload.themeIllustrationUrl
        return raw.flatMap { appState.apiClient.absoluteMediaURL($0) }
    }

    private var displayPrimaryMode: String? {
        trip?.legs.first?.mode ?? previewPlan?.payload.legs.first?.mode
    }

    private var displayModes: [String] {
        if let trip {
            return Array(Set(trip.legs.map(\.mode))).sorted()
        }
        if let plan = previewPlan {
            return Array(Set(plan.payload.legs.map(\.mode))).sorted()
        }
        return []
    }

    private var originCityName: String {
        if let trip {
            return trip.stops.first(where: { $0.role == "ORIGIN" })?.primaryTitle ?? appState.currentCity
        }
        return previewPlan?.payload.nodes.first(where: { $0.role == "ORIGIN" })?.primaryTitle ?? appState.currentCity
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "行程总览", onBack: { dismiss() }) {
                    headerTrailingAction
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: AppSpacing.lg) {
                        tripHeroBanner

                        if let savedTrip = trip {
                            tripQuickActions(for: savedTrip)
                                .transition(.opacity.combined(with: .move(edge: .top)))
                        }

                        tripMapSlot

                        Text("旅程时间轴")
                            .font(AppFont.sectionTitle)
                            .foregroundStyle(AppColor.textPrimary)

                        if let savedTrip = trip {
                            savedTimelineSection(for: savedTrip)
                        } else if let plan = previewPlan {
                            previewTimelineSection(for: plan)
                        }

                        if trip == nil, let plan = previewPlan {
                            previewBudgetCard(plan.payload.budget)
                            previewWarningsSection(plan.payload.warnings)
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, AppSpacing.xs)
                    .padding(.bottom, 24)
                }

                bottomActionBar
            }
        }
        .onAppear {
            syncTripFromAppState()
        }
        .onChange(of: appState.trips) { _, _ in
            syncTripFromAppState()
        }
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .sheet(item: $previewCity) { target in
            DestinationDetailView(
                cityName: target.cityName,
                originCity: originCityName,
                showPlanCTA: false,
                onStartPlan: { _ in },
                onOpenTrip: { opened in
                    previewCity = nil
                    withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                        trip = opened
                    }
                }
            )
        }
        .sheet(isPresented: $showRecapSheet) {
            if let trip {
                TripRecapSheet(trip: trip)
            }
        }
        .sheet(isPresented: $showShareTripSheet) {
            if let trip {
                ShareComposerSheet(title: trip.title, tripId: trip.tripId)
                    .environment(appState)
                    .presentationDetents([.height(320)])
            }
        }
        .sheet(isPresented: $showEditSheet) {
            if let currentTrip = trip {
                EditTripSheet(trip: currentTrip) { updated in
                    trip = updated
                }
                .compactFormSheet(height: 340, expandable: false)
            }
        }
        .sheet(isPresented: $showEditStopsSheet) {
            if let currentTrip = trip {
                EditTripStopsSheet(trip: currentTrip) { updated in
                    trip = updated
                    appState.upsertTripInMemory(updated)
                }
                .compactFormSheet(height: 480)
            }
        }
        .alert("切换进行中的行程", isPresented: $showStartConflictAlert) {
            Button("取消", role: .cancel) {}
            if isPreviewMode {
                Button("仅保存为待出发") {
                    Task { await savePreviewPlanOnly() }
                }
            }
            Button("切换并开始") {
                Task { await startOrConfirmAndStart(replaceActive: true) }
            }
        } message: {
            Text(startConflictMessage ?? "当前已有进行中的行程，开启新行程将自动暂停原行程。")
        }
        .alert("删除该行程？", isPresented: $showDeleteConfirm) {
            Button("取消", role: .cancel) {}
            Button("删除", role: .destructive) {
                guard let tripId = trip?.tripId else { return }
                Task {
                    try? await appState.deleteTrip(tripId: tripId)
                    dismiss()
                }
            }
        }
    }

    // MARK: - Header Trailing Action

    @ViewBuilder
    private var headerTrailingAction: some View {
        if let savedTrip = trip {
            Menu {
                Button {
                    showShareTripSheet = true
                } label: {
                    Label("分享行程", systemImage: "square.and.arrow.up")
                }
                Button {
                    showEditSheet = true
                } label: {
                    Label("编辑名称与日期", systemImage: "pencil")
                }
                Button {
                    showEditStopsSheet = true
                } label: {
                    Label("调整城市与顺序", systemImage: "arrow.up.arrow.down")
                }
                if savedTrip.state == "COMPLETED" {
                    Button {
                        Task { await handleStartTripTap() }
                    } label: {
                        Label("重新开启", systemImage: "arrow.clockwise")
                    }
                    .disabled(isStartingTrip)
                }
                if savedTrip.isOngoing {
                    Button {
                        Task {
                            if let updated = try? await appState.pauseTrip(tripId: savedTrip.tripId) {
                                trip = updated
                            }
                        }
                    } label: {
                        Label("暂停行程", systemImage: "pause.circle")
                    }
                    Button {
                        Task {
                            if let updated = try? await appState.finishTrip(tripId: savedTrip.tripId) {
                                trip = updated
                            }
                        }
                    } label: {
                        Label("结束行程", systemImage: "flag.checkered")
                    }
                }
                Button(role: .destructive) {
                    showDeleteConfirm = true
                } label: {
                    Label("删除行程", systemImage: "trash")
                }
            } label: {
                Image(systemName: "ellipsis")
                    .font(AppFont.cardTitle)
                    .foregroundStyle(AppColor.textPrimary)
                    .frame(width: 40, height: 40)
                    .background(AppColor.surfaceCard)
                    .clipShape(Circle())
                    .shadow(color: AppColor.shadowControl, radius: 8, x: 0, y: 3)
            }
        } else if previewPlan != nil {
            Button {
                Task { await savePreviewPlanOnly() }
            } label: {
                HStack(spacing: 4) {
                    if isSavingPreview {
                        ProgressView().scaleEffect(0.75)
                    } else {
                        Image(systemName: "bookmark")
                            .font(.system(size: 13, weight: .semibold))
                        Text("保存")
                            .font(AppFont.labelMd)
                    }
                }
                .foregroundStyle(AppColor.primary)
                .padding(.horizontal, 13)
                .frame(height: 36)
                .background(AppColor.surfaceCard)
                .clipShape(Capsule())
                .shadow(color: AppColor.shadowControl, radius: 8, x: 0, y: 3)
            }
            .buttonStyle(.plain)
            .disabled(isSavingPreview || isStartingTrip)
        }
    }

    // MARK: - Bottom Fixed Action Bar (Hidden Once Ongoing; Hub Navigation Lives Inline on Timeline)

    @ViewBuilder
    private var bottomActionBar: some View {
        let shouldShowBar: Bool = {
            if let savedTrip = trip {
                return !savedTrip.isOngoing
            }
            return previewPlan != nil
        }()

        if shouldShowBar {
            VStack(spacing: 0) {
                if let savedTrip = trip {
                    if savedTrip.state == "COMPLETED" {
                        AppButton("旅程回顾", icon: "photo.on.rectangle", variant: .primary, fullWidth: true) {
                            showRecapSheet = true
                        }
                    } else {
                        AppButton(
                            savedTrip.state == "PAUSED" ? "恢复旅行" : "开始行程",
                            icon: "play.fill",
                            variant: .primary,
                            fullWidth: true,
                            isLoading: isStartingTrip
                        ) {
                            Task { await handleStartTripTap() }
                        }
                    }
                } else if let plan = previewPlan {
                    HStack(spacing: 14) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text("参考预算")
                                .font(AppFont.caption)
                                .foregroundStyle(AppColor.textSecondary)
                            Text("¥\(Int(plan.payload.budget.totalMin).formatted())–\(Int(plan.payload.budget.totalMax).formatted())")
                                .font(AppFont.monoMd)
                                .foregroundStyle(AppColor.orange)
                                .lineLimit(1)
                        }

                        Spacer(minLength: 4)

                        AppButton(
                            "开始行程",
                            icon: "play.fill",
                            variant: .primary,
                            isLoading: isStartingTrip
                        ) {
                            Task { await handleStartTripTap() }
                        }
                        .disabled(isSavingPreview)
                    }
                }
            }
            .padding(.horizontal, AppSpacing.pageMargin)
            .padding(.top, 12)
            .padding(.bottom, 12)
            .background(
                AppColor.surfaceCard
                    .overlay(alignment: .top) {
                        Rectangle()
                            .fill(AppColor.borderSubtle.opacity(0.85))
                            .frame(height: 0.75)
                    }
                    .shadow(color: Color.black.opacity(0.06), radius: 12, x: 0, y: -3)
                    .ignoresSafeArea(edges: .bottom)
            )
        }
    }

    // MARK: - Hero Banner

    @ViewBuilder
    private var tripHeroBanner: some View {
        let stateLabel: String = {
            guard let trip else { return "方案预览" }
            if trip.isOngoing { return "进行中" }
            if trip.state == "COMPLETED" { return "已完成" }
            if trip.state == "PAUSED" { return "已暂停" }
            return "待出发"
        }()
        let stateTone: AppTagTone = (trip?.isOngoing == true) ? .secondary : (trip == nil ? .primary : .secondary)

        ZStack(alignment: .leading) {
            AppColor.surfaceCard

            TravelIllustrationView(
                scene: TravelIllustrationScene.resolve(
                    themeName: displayTitle,
                    routeSummary: displayRouteSummary,
                    primaryMode: displayPrimaryMode
                ),
                remoteURL: displayIllustrationURL
            )
            .frame(height: 154)
            .frame(maxWidth: .infinity)
            .mask(
                LinearGradient(
                    stops: [
                        .init(color: .clear, location: 0.0),
                        .init(color: .clear, location: 0.28),
                        .init(color: .black.opacity(0.75), location: 0.56),
                        .init(color: .black, location: 1.0)
                    ],
                    startPoint: .leading,
                    endPoint: .trailing
                )
            )

            VStack(alignment: .leading, spacing: 7) {
                AppTag(stateLabel, icon: trip == nil ? "sparkles" : "suitcase.fill", tone: stateTone)

                Text(displayTitle)
                    .font(AppFont.hero)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)

                Text(displayRouteSummary)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)

                HStack(spacing: 4) {
                    Text("\(displayTotalDays)天\(displayTotalNights)晚")
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                    if let minB = displayBudgetMin {
                        Text("·")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textTertiary)
                        Text("¥\(Int(minB).formatted())起")
                            .font(AppFont.priceMd)
                            .foregroundStyle(AppColor.orange)
                    }
                }
            }
            .padding(AppSpacing.lg)
        }
        .frame(height: 154)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.shadowCard, radius: 14, x: 0, y: 5)
    }

    // MARK: - Quick Actions (Unlocked After Save / Start)

    @ViewBuilder
    private func tripQuickActions(for savedTrip: TripDetail) -> some View {
        AppCard(padding: 12, cornerRadius: AppRadius.xl, style: .standard) {
            HStack(spacing: 0) {
                ForEach(Array(TripPrepTab.allCases.enumerated()), id: \.element) { idx, tab in
                    if idx > 0 {
                        Rectangle()
                            .fill(AppColor.borderSubtle.opacity(0.6))
                            .frame(width: 1, height: 36)
                    }
                    NavigationLink {
                        TripPrepView(trip: savedTrip, initialTab: tab)
                    } label: {
                        let assetName: String = {
                            switch tab {
                            case .checklist: return "prep_checklist"
                            case .expenses: return "prep_expenses"
                            case .sharing: return "prep_sharing"
                            }
                        }()
                        let fallbackSymbol: String = {
                            switch tab {
                            case .checklist: return "checklist"
                            case .expenses: return "wallet.pass"
                            case .sharing: return "person.2"
                            }
                        }()
                        VStack(spacing: 6) {
                            Group {
                                if let uiImg = UIImage(named: assetName, in: .appAssets, compatibleWith: nil) {
                                    Image(uiImage: uiImg)
                                        .resizable()
                                        .scaledToFit()
                                } else {
                                    Image(systemName: fallbackSymbol)
                                        .font(.system(size: 24, weight: .medium))
                                        .foregroundStyle(AppColor.primary)
                                }
                            }
                            .frame(width: 44, height: 44)

                            Text(tab.title)
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.textPrimary)
                                .lineLimit(1)
                        }
                        .frame(maxWidth: .infinity)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: - Unified Intercity Trajectory Map

    private var unifiedMapStops: [UnifiedMapStop] {
        if let savedTrip = trip {
            return savedTrip.stops.enumerated().map { idx, stop in
                UnifiedMapStop(
                    id: stop.id,
                    index: idx + 1,
                    title: stop.primaryTitle,
                    subtitle: stop.anchorCityLabel,
                    latitude: stop.latitude,
                    longitude: stop.longitude,
                    isHighlighted: stop.role != "ORIGIN" && stop.role != "RETURN"
                )
            }
        }
        if let plan = previewPlan {
            return plan.payload.nodes.enumerated().map { idx, node in
                UnifiedMapStop(
                    id: node.id,
                    index: idx + 1,
                    title: node.primaryTitle,
                    subtitle: node.anchorCityLabel,
                    latitude: node.latitude,
                    longitude: node.longitude,
                    isHighlighted: node.role != "ORIGIN" && node.role != "RETURN"
                )
            }
        }
        return []
    }

    private var unifiedMapSegments: [UnifiedMapSegment] {
        if let savedTrip = trip {
            let stopByKey = Dictionary(savedTrip.stops.map { ($0.nodeKey, $0) }, uniquingKeysWith: { a, _ in a })
            let legs = savedTrip.legs
            let isTrueOutAndBack = legs.count == 2
                && legs[0].fromNodeKey == legs[1].toNodeKey
                && legs[0].toNodeKey == legs[1].fromNodeKey
            return Array(legs.enumerated()).compactMap { idx, leg in
                guard let from = stopByKey[leg.fromNodeKey], let to = stopByKey[leg.toNodeKey] else { return nil }
                return UnifiedMapSegment(
                    id: leg.id,
                    mode: leg.mode,
                    start: CLLocationCoordinate2D(latitude: from.latitude, longitude: from.longitude),
                    end: CLLocationCoordinate2D(latitude: to.latitude, longitude: to.longitude),
                    isReturnArc: isTrueOutAndBack && idx == 1
                )
            }
        }
        if let plan = previewPlan {
            let nodeByKey = Dictionary(plan.payload.nodes.map { ($0.key, $0) }, uniquingKeysWith: { a, _ in a })
            let legs = plan.payload.legs
            let isTrueOutAndBack = plan.payload.routeTopology == "OUT_AND_BACK"
                || (legs.count == 2 && legs[0].fromKey == legs[1].toKey && legs[0].toKey == legs[1].fromKey)
            return Array(legs.enumerated()).compactMap { idx, leg in
                guard let from = nodeByKey[leg.fromKey], let to = nodeByKey[leg.toKey] else { return nil }
                return UnifiedMapSegment(
                    id: leg.id,
                    mode: leg.mode,
                    start: CLLocationCoordinate2D(latitude: from.latitude, longitude: from.longitude),
                    end: CLLocationCoordinate2D(latitude: to.latitude, longitude: to.longitude),
                    isReturnArc: isTrueOutAndBack && idx == 1
                )
            }
        }
        return []
    }

    @ViewBuilder
    private var tripMapSlot: some View {
        AppCard(padding: 14, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 6) {
                    Image(systemName: "map.fill")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.primary)
                    Text("旅程地图")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    HStack(spacing: 5) {
                        ForEach(displayModes.prefix(3), id: \.self) { mode in
                            TransportModeBadge(mode: mode)
                        }
                    }
                }

                UnifiedRouteMapView(
                    stops: unifiedMapStops,
                    segments: unifiedMapSegments,
                    height: 204,
                    interactive: true,
                    allowExpand: true,
                    fullScreenTitle: "\(displayTitle) · 旅程地图"
                )
            }
        }
    }

    // MARK: - Saved Trip Timeline

    @ViewBuilder
    private func savedTimelineSection(for savedTrip: TripDetail) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(savedTrip.stops.enumerated()), id: \.element.id) { idx, stop in
                savedStopTimelineRow(trip: savedTrip, idx: idx, stop: stop)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func savedStopTimelineRow(trip savedTrip: TripDetail, idx: Int, stop: CityStopItem) -> some View {
        let isFirst = idx == 0
        let isLast = idx == savedTrip.stops.count - 1
        let nodeStyle: RouteNodeStyle = stop.role == "ORIGIN"
            ? .origin
            : (stop.source == "ai_recommended" ? .recommended : .destination)
        let nextLeg: TransportLegItem? = isLast ? nil : savedTrip.legs.first {
            $0.fromNodeKey == stop.nodeKey && $0.toNodeKey == savedTrip.stops[idx + 1].nodeKey
        }
        let navTarget = savedTrip.navigationTarget(for: stop)

        RouteTimelineRow(style: nodeStyle, isFirst: isFirst, isLast: isLast, dashedBelow: nextLeg != nil) {
            VStack(alignment: .leading, spacing: 10) {
                if stop.role == "ORIGIN" || stop.role == "RETURN" {
                    let hubMode = nextLeg?.mode ?? savedTrip.legs.last?.mode ?? "HSR"
                    let hubName = nextLeg?.fromStation ?? navTarget.name
                    let isHubTransit = !["DRIVE", "CAR", "CHARTER", "CARPOOL"].contains(hubMode.uppercased())
                    HStack(alignment: .center, spacing: 10) {
                        VStack(alignment: .leading, spacing: 4) {
                            HStack(spacing: 6) {
                                Text(stop.displayName)
                                    .font(AppFont.titleLg)
                                    .foregroundStyle(AppColor.textPrimary)
                                Text(stop.role == "ORIGIN" ? "· 出发地" : "· 返程")
                                    .font(AppFont.bodyMd)
                                    .foregroundStyle(AppColor.textSecondary)
                            }
                            Label(hubName, systemImage: TransportModeVisual.from(hubMode).symbol)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                                .lineLimit(1)
                        }
                        Spacer(minLength: 4)
                        if isHubTransit, (navTarget.latitude != 0 || navTarget.longitude != 0) {
                            hubNavCapsule(
                                name: hubName,
                                subtitle: navTarget.subtitle ?? stop.displayName,
                                lat: navTarget.latitude,
                                lng: navTarget.longitude
                            )
                        }
                    }
                    .padding(.vertical, 2)
                } else {
                    NavigationLink {
                        CityGuideView(trip: savedTrip, stop: stop)
                    } label: {
                        cityStopCardContent(
                            title: stop.primaryTitle,
                            parentCityName: stop.parentCityName,
                            coverImageUrl: stop.coverImageUrl,
                            stayNights: stop.stayNights,
                            isRecommended: stop.source == "ai_recommended",
                            cityLabel: stop.anchorCityLabel,
                            summaryText: stop.highlights?.prefix(3).joined(separator: " · ")
                        )
                    }
                    .buttonStyle(.plain)
                }

                if let leg = nextLeg, !isLast {
                    let departureHubNav: (name: String, subtitle: String, lat: Double, lng: Double)? = {
                        guard stop.role != "ORIGIN",
                              let hub = leg.fromStation, !hub.isEmpty,
                              let lat = leg.fromHubLat, let lng = leg.fromHubLng,
                              (lat != 0 || lng != 0) else { return nil }
                        return (hub, "\(leg.fromName) · 乘车枢纽", lat, lng)
                    }()
                    intercityLegCard(
                        mode: leg.mode,
                        fromLabel: leg.fromStation ?? leg.fromName,
                        toLabel: leg.toStation ?? leg.toName,
                        durationMin: leg.durationMin,
                        priceMin: leg.priceMin,
                        priceMax: leg.priceMax,
                        hubNav: departureHubNav
                    )
                }
            }
        }
    }

    // MARK: - Preview Route Timeline (Before Saving / Starting)

    @ViewBuilder
    private func previewTimelineSection(for plan: PlanCandidate) -> some View {
        let nodes = plan.payload.nodes
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(nodes.enumerated()), id: \.element.id) { idx, node in
                previewStopTimelineRow(plan: plan, idx: idx, node: node)
            }
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }

    @ViewBuilder
    private func previewStopTimelineRow(plan: PlanCandidate, idx: Int, node: PlanNode) -> some View {
        let nodes = plan.payload.nodes
        let isFirst = idx == 0
        let isLast = idx == nodes.count - 1
        let nodeStyle: RouteNodeStyle = node.role == "ORIGIN"
            ? .origin
            : (node.source == "ai_recommended" ? .recommended : .destination)
        let nextLeg: PlanLeg? = isLast ? nil : plan.payload.legs.first {
            $0.fromKey == node.key && $0.toKey == nodes[idx + 1].key
        }

        RouteTimelineRow(style: nodeStyle, isFirst: isFirst, isLast: isLast, dashedBelow: nextLeg != nil) {
            VStack(alignment: .leading, spacing: 10) {
                if node.role == "ORIGIN" || node.role == "RETURN" {
                    VStack(alignment: .leading, spacing: 4) {
                        HStack(spacing: 6) {
                            Text(node.primaryTitle)
                                .font(AppFont.titleLg)
                                .foregroundStyle(AppColor.textPrimary)
                            Text(node.role == "ORIGIN" ? "· 出发地" : "· 返程")
                                .font(AppFont.bodyMd)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                        if let hub = nextLeg?.fromStation ?? (isLast ? plan.payload.legs.last?.toStation : nil) {
                            let hubMode = nextLeg?.mode ?? plan.payload.legs.last?.mode ?? "HSR"
                            Label(hub, systemImage: TransportModeVisual.from(hubMode).symbol)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    .padding(.vertical, 2)
                } else {
                    Button {
                        previewCity = TripPreviewCityTarget(cityName: node.parentCityName ?? node.primaryTitle)
                    } label: {
                        cityStopCardContent(
                            title: node.primaryTitle,
                            parentCityName: node.parentCityName,
                            coverImageUrl: node.coverImageUrl,
                            stayNights: node.stayNights,
                            isRecommended: node.source == "ai_recommended",
                            cityLabel: node.anchorCityLabel,
                            summaryText: node.recommendationReason?.isEmpty == false
                                ? node.recommendationReason
                                : node.highlights?.prefix(3).joined(separator: " · ")
                        )
                    }
                    .buttonStyle(.plain)
                }

                if let leg = nextLeg, !isLast {
                    intercityLegCard(
                        mode: leg.mode,
                        fromLabel: leg.fromStation ?? leg.fromName,
                        toLabel: leg.toStation ?? leg.toName,
                        durationMin: leg.durationMinutes,
                        priceMin: leg.priceMin,
                        priceMax: leg.priceMax
                    )
                }
            }
        }
    }

    // MARK: - Shared Timeline Subcards

    private func cityStopCardContent(
        title: String,
        parentCityName: String?,
        coverImageUrl: String?,
        stayNights: Int,
        isRecommended: Bool,
        cityLabel: String?,
        summaryText: String?
    ) -> some View {
        AppCard(padding: 8, cornerRadius: 18, style: .standard) {
            HStack(alignment: .center, spacing: 11) {
                TravelIllustrationView(
                    scene: TravelIllustrationScene.resolveForCity(parentCityName ?? title),
                    remoteURL: coverImageUrl.flatMap { appState.apiClient.absoluteMediaURL($0) }
                )
                .frame(width: 92, height: 74)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                VStack(alignment: .leading, spacing: 6) {
                    HStack(spacing: 6) {
                        Text(title)
                            .font(AppFont.titleLg)
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        if stayNights > 0 {
                            AppTag("住\(stayNights)晚", tone: .secondary)
                        }
                        if isRecommended {
                            AppTag("顺路", tone: .lavender)
                        }
                    }

                    if let cityLabel, !cityLabel.isEmpty {
                        Text(cityLabel)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(1)
                    }

                    if let summaryText, !summaryText.isEmpty {
                        Text(summaryText)
                            .font(AppFont.caption)
                            .foregroundStyle(AppColor.textSecondary)
                            .lineLimit(2)
                    }
                }
                .frame(maxWidth: .infinity, alignment: .leading)

                Image(systemName: "chevron.right")
                    .font(AppFont.captionBold)
                    .foregroundStyle(AppColor.textTertiary)
            }
        }
    }

    private func hubNavCapsule(name: String, subtitle: String, lat: Double, lng: Double) -> some View {
        NavigationLink {
            InAppNavigationView(
                destinationName: name,
                destinationCoordinate: CLLocationCoordinate2D(latitude: lat, longitude: lng),
                subtitle: subtitle
            )
        } label: {
            HStack(spacing: 3.5) {
                Image(systemName: "location.north.line.fill")
                    .font(.system(size: 10, weight: .bold))
                Text("导航")
                    .font(.system(size: 11.5, weight: .semibold))
            }
            .foregroundStyle(AppColor.primary)
            .padding(.horizontal, 10)
            .frame(height: 26)
            .background(AppColor.primaryContainer)
            .clipShape(Capsule())
        }
        .buttonStyle(.plain)
    }

    private func intercityLegCard(
        mode: String,
        fromLabel: String,
        toLabel: String,
        durationMin: Int?,
        priceMin: Double?,
        priceMax: Double?,
        hubNav: (name: String, subtitle: String, lat: Double, lng: Double)? = nil
    ) -> some View {
        let visual = TransportModeVisual.from(mode)
        return AppCard(padding: 12, cornerRadius: AppRadius.lg, style: .standard) {
            HStack(spacing: 12) {
                TransportArtworkView(mode: mode, width: 52, height: 48)
                    .frame(width: 54, height: 48)

                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 8) {
                        Text(visual.label)
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textPrimary)
                        if let time = RouteDuration.label(durationMin) {
                            Text(time)
                                .font(AppFont.bodySm)
                                .foregroundStyle(AppColor.textSecondary)
                        }
                    }
                    Text("\(fromLabel) → \(toLabel)")
                        .font(AppFont.caption)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                }

                Spacer(minLength: 4)

                VStack(alignment: .trailing, spacing: 5) {
                    if let minP = priceMin {
                        let maxP = priceMax ?? minP
                        Text(maxP > minP ? "¥\(Int(minP))–\(Int(maxP))" : "¥\(Int(minP)) 起")
                            .font(AppFont.priceMd)
                            .foregroundStyle(AppColor.orange)
                            .lineLimit(1)
                    }
                    if let hubNav {
                        hubNavCapsule(
                            name: hubNav.name,
                            subtitle: hubNav.subtitle,
                            lat: hubNav.lat,
                            lng: hubNav.lng
                        )
                    }
                }
            }
        }
    }

    // MARK: - Preview Budget Breakdown & Warnings

    private func previewBudgetCard(_ budget: BudgetBreakdown) -> some View {
        AppCard(padding: AppSpacing.lg, cornerRadius: AppRadius.xl, style: .standard) {
            VStack(alignment: .leading, spacing: 12) {
                Text("预算明细")
                    .font(AppFont.sectionTitle)
                    .foregroundStyle(AppColor.textPrimary)

                budgetDotRow(color: AppColor.skyBlue, label: "城际交通", min: budget.transportMin, max: budget.transportMax)
                budgetDotRow(color: AppColor.mintTeal, label: "住宿参考", min: budget.hotelMin, max: budget.hotelMax)
                budgetDotRow(color: AppColor.warmSun, label: "餐饮与门票", min: budget.foodAndTicketMin, max: budget.foodAndTicketMax)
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
    private func previewWarningsSection(_ warnings: [String]) -> some View {
        if !warnings.isEmpty {
            AppCard(padding: 14, cornerRadius: AppRadius.lg, style: .subtle) {
                VStack(alignment: .leading, spacing: 6) {
                    ForEach(warnings, id: \.self) { warning in
                        Label(warning, systemImage: "info.circle")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                }
            }
        }
    }

    // MARK: - State Sync & Actions

    private func syncTripFromAppState() {
        if let current = trip {
            if let latest = appState.trips.first(where: { $0.tripId == current.tripId }) {
                trip = latest
            }
        } else if let plan = previewPlan, let existing = appState.confirmedTrip(for: plan) {
            trip = existing
        }
    }

    private func savePreviewPlanOnly() async {
        guard trip == nil, let plan = previewPlan, !isSavingPreview else { return }
        isSavingPreview = true
        defer { isSavingPreview = false }
        let created = await appState.confirmTrip(from: plan, replaceActiveTrip: false)
        withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
            trip = created
        }
        onTripCreated?(created)
    }

    private func handleStartTripTap() async {
        isStartingTrip = true
        defer { isStartingTrip = false }

        let startDate = trip?.startDate ?? previewPlan?.payload.startDate
        let endDate = trip?.endDate ?? previewPlan?.payload.endDate
        let excludeId = trip?.tripId

        if let conflict = await appState.checkTripConflict(startDate: startDate, endDate: endDate, excludeTripId: excludeId),
           conflict.hasConflict {
            startConflictMessage = conflict.message
            showStartConflictAlert = true
            return
        }
        await startOrConfirmAndStart(replaceActive: false)
    }

    private func startOrConfirmAndStart(replaceActive: Bool) async {
        isStartingTrip = true
        defer { isStartingTrip = false }

        var targetTrip: TripDetail
        if let existing = trip {
            targetTrip = existing
        } else if let plan = previewPlan {
            let created = await appState.confirmTrip(from: plan, replaceActiveTrip: replaceActive)
            targetTrip = created
            onTripCreated?(created)
        } else {
            return
        }

        if let started = try? await appState.startTrip(tripId: targetTrip.tripId, replaceActive: replaceActive) {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                trip = started
            }
        } else {
            withAnimation(.spring(response: 0.35, dampingFraction: 0.85)) {
                trip = targetTrip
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

private struct EditTripStopsSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let trip: TripDetail
    let onUpdated: (TripDetail) -> Void

    @State private var stops: [CityStopItem]
    @State private var newCityName = ""
    @State private var newCityNights = 2
    @State private var isBusy = false
    @State private var errorMsg: String?

    init(trip: TripDetail, onUpdated: @escaping (TripDetail) -> Void) {
        self.trip = trip
        self.onUpdated = onUpdated
        self._stops = State(initialValue: trip.stops.sorted(by: { $0.seq < $1.seq }))
    }

    var body: some View {
        NavigationStack {
            List {
                Section("添加途经城市") {
                    HStack(spacing: 8) {
                        TextField("输入城市名（如 苏州 / 大理）", text: $newCityName)
                        Stepper("\(newCityNights)晚", value: $newCityNights, in: 1...10)
                            .fixedSize()
                    }
                    Button {
                        Task { await addCity() }
                    } label: {
                        HStack {
                            Spacer()
                            if isBusy {
                                ProgressView().scaleEffect(0.8)
                            } else {
                                Text("添加到行程")
                                    .font(.system(size: 15, weight: .semibold))
                            }
                            Spacer()
                        }
                        .foregroundStyle(AppColor.primary)
                    }
                    .disabled(isBusy || newCityName.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                Section("路线顺序") {
                    ForEach(stops) { stop in
                        HStack {
                            Text(stop.displayName)
                                .font(.system(size: 15, weight: .semibold))
                            Spacer()
                            Text(stop.role == "ORIGIN" ? "出发地" : (stop.role == "RETURN" ? "返程" : "住\(stop.stayNights)晚"))
                                .font(.system(size: 13))
                                .foregroundStyle(.secondary)
                        }
                    }
                    .onMove { from, to in
                        stops.move(fromOffsets: from, toOffset: to)
                        Task { await persistOrder() }
                    }
                    .onDelete { offsets in
                        let targets = offsets.map { stops[$0] }
                        for t in targets where t.role != "ORIGIN" {
                            Task { await deleteCity(t.nodeKey) }
                        }
                    }
                }

                if let errorMsg {
                    Text(errorMsg)
                        .font(.system(size: 13))
                        .foregroundStyle(.red)
                }
            }
            .environment(\.editMode, .constant(.active))
            .navigationTitle("调整城市与顺序")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
        }
    }

    private func addCity() async {
        let city = newCityName.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !city.isEmpty, !isBusy else { return }
        isBusy = true
        errorMsg = nil
        defer { isBusy = false }
        do {
            let updated = try await appState.apiClient.addTripStop(tripId: trip.tripId, cityName: city, stayNights: newCityNights)
            stops = updated.stops.sorted(by: { $0.seq < $1.seq })
            newCityName = ""
            onUpdated(updated)
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func deleteCity(_ nodeKey: String) async {
        guard !isBusy else { return }
        isBusy = true
        errorMsg = nil
        defer { isBusy = false }
        do {
            let updated = try await appState.apiClient.removeTripStop(tripId: trip.tripId, nodeKey: nodeKey)
            stops = updated.stops.sorted(by: { $0.seq < $1.seq })
            onUpdated(updated)
        } catch {
            errorMsg = error.localizedDescription
        }
    }

    private func persistOrder() async {
        let keys = stops.map(\.nodeKey)
        if let updated = try? await appState.apiClient.reorderTripStops(tripId: trip.tripId, nodeKeys: keys) {
            stops = updated.stops.sorted(by: { $0.seq < $1.seq })
            onUpdated(updated)
        }
    }
}
