import SwiftUI

public struct ManualTripCreateView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let onOpenPlanDetail: (PlanCandidate) -> Void
    let onTripCreated: (TripDetail) -> Void

    private enum TimeMode: String, CaseIterable {
        case byDays = "DAYS"
        case byDates = "DATES"
    }

    @State private var originCity: String = ""
    @State private var destinations: [String] = []
    @State private var timeMode: TimeMode = .byDays
    @State private var totalDays: Int = 4
    @State private var startDate: Date = Calendar.current.date(byAdding: .day, value: 3, to: Date()) ?? Date()
    @State private var endDate: Date = Calendar.current.date(byAdding: .day, value: 6, to: Date()) ?? Date()
    @State private var returnMode: String = "ROUND_TRIP"
    @State private var preferredMode: String = "ANY" // ANY, HSR, FLIGHT, DRIVE, TRAIN
    @State private var pace: String = "MODERATE"
    @State private var travelers: Int = 1
    @State private var budgetMax: Int? = nil

    @State private var popularPlaces: [PlaceCandidate] = []
    @State private var showOriginPicker = false
    @State private var showDestinationPicker = false

    @State private var isGenerating = false
    @State private var errorMessage: String?
    @State private var generatedPlans: [PlanCandidate] = []
    @State private var pendingConflictPlan: PlanCandidate?
    @State private var conflictAlertMessage: String?
    @State private var showConflictAlert = false

    private static let df: DateFormatter = {
        let f = DateFormatter()
        f.dateFormat = "yyyy-MM-dd"
        return f
    }()

    private var effectiveDays: Int {
        if timeMode == .byDates {
            let comps = Calendar.current.dateComponents([.day], from: Calendar.current.startOfDay(for: startDate), to: Calendar.current.startOfDay(for: endDate))
            return max(1, (comps.day ?? 0) + 1)
        }
        return totalDays
    }

    private var canGenerate: Bool {
        !originCity.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty && !destinations.isEmpty && !isGenerating
    }

    public init(
        onOpenPlanDetail: @escaping (PlanCandidate) -> Void,
        onTripCreated: @escaping (TripDetail) -> Void
    ) {
        self.onOpenPlanDetail = onOpenPlanDetail
        self.onTripCreated = onTripCreated
    }

    public var body: some View {
        ZStack {
            AppAmbientBackground()

            VStack(spacing: 0) {
                AppPageHeader(title: "手动新建", onBack: { dismiss() }) {
                    if !generatedPlans.isEmpty {
                        Button {
                            withAnimation(.easeOut(duration: 0.22)) {
                                generatedPlans = []
                                errorMessage = nil
                            }
                        } label: {
                            Text("改条件")
                                .font(AppFont.labelMd)
                                .foregroundStyle(AppColor.primary)
                                .padding(.horizontal, 12)
                                .frame(height: 34)
                                .background(AppColor.surfaceCard)
                                .clipShape(Capsule())
                                .shadow(color: AppColor.shadowControl, radius: 6, x: 0, y: 2)
                        }
                        .buttonStyle(.plain)
                    }
                }

                ScrollView(showsIndicators: false) {
                    VStack(alignment: .leading, spacing: 14) {
                        if generatedPlans.isEmpty {
                            routeEndpointsCard
                            timeSelectionCard
                            preferencesCard
                        } else {
                            resultsHeaderBar
                            GroupedPlanCandidateList(
                                allPlans: generatedPlans,
                                visiblePlans: generatedPlans,
                                onTapDetail: { plan in
                                    onOpenPlanDetail(plan)
                                },
                                onRemoveNode: { planId, nodeKey in
                                    Task { await removeRecommendedNode(planId: planId, nodeKey: nodeKey) }
                                },
                                onAdjustPlan: nil,
                                onSelectPlan: { plan in
                                    handleSelectPlan(plan)
                                }
                            )
                        }

                        if let errorMessage, !errorMessage.isEmpty {
                            HStack(spacing: 8) {
                                Image(systemName: "exclamationmark.triangle.fill")
                                    .foregroundStyle(AppColor.warning)
                                Text(errorMessage)
                                    .font(AppFont.bodySm)
                                    .foregroundStyle(AppColor.textPrimary)
                            }
                            .padding(12)
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .background(AppColor.warningContainer)
                            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.top, 8)
                    .padding(.bottom, 24)
                }

                if generatedPlans.isEmpty {
                    bottomGenerateBar
                }
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .toolbar(.hidden, for: .tabBar)
        .task {
            if originCity.isEmpty {
                originCity = appState.currentCity.isEmpty ? "西安" : appState.currentCity
            }
            if popularPlaces.isEmpty, let list = try? await appState.apiClient.searchPlaces(query: "") {
                popularPlaces = list
            }
        }
        .sheet(isPresented: $showOriginPicker) {
            ManualPlacePickerSheet(
                title: "选择出发地",
                popularPlaces: popularPlaces,
                selectedNames: originCity.isEmpty ? [] : [originCity],
                multiSelect: false
            ) { picked in
                if let first = picked.first {
                    originCity = first
                }
            }
            .environment(appState)
            .presentationDetents([.large])
        }
        .sheet(isPresented: $showDestinationPicker) {
            ManualPlacePickerSheet(
                title: "添加目的地",
                popularPlaces: popularPlaces,
                selectedNames: destinations,
                multiSelect: true
            ) { picked in
                destinations = picked
            }
            .environment(appState)
            .presentationDetents([.large])
        }
        .alert("存在冲突的行程", isPresented: $showConflictAlert) {
            Button("取消", role: .cancel) { pendingConflictPlan = nil }
            Button("仅保存为待出发") {
                if let plan = pendingConflictPlan {
                    pendingConflictPlan = nil
                    Task {
                        let created = await appState.confirmTrip(from: plan, replaceActiveTrip: false)
                        onTripCreated(created)
                    }
                }
            }
            Button("切换为新行程") {
                if let plan = pendingConflictPlan {
                    pendingConflictPlan = nil
                    Task {
                        let created = await appState.confirmTrip(from: plan, replaceActiveTrip: true)
                        onTripCreated(created)
                    }
                }
            }
        } message: {
            Text(conflictAlertMessage ?? "当前已有进行中的行程，可先保存为待出发，或切换为新行程。")
        }
    }

    // MARK: - Form Cards

    private var routeEndpointsCard: some View {
        AppCard(padding: 14, cornerRadius: 18, style: .standard) {
            VStack(alignment: .leading, spacing: 14) {
                // Origin
                HStack(spacing: 10) {
                    Text("出发地")
                        .font(AppFont.labelLg)
                        .foregroundStyle(AppColor.textSecondary)
                        .frame(width: 54, alignment: .leading)

                    Button {
                        showOriginPicker = true
                    } label: {
                        HStack(spacing: 6) {
                            Image(systemName: "location.fill")
                                .font(.system(size: 12))
                                .foregroundStyle(AppColor.primary)
                            Text(originCity.isEmpty ? "选择城市" : originCity)
                                .font(AppFont.cardTitle)
                                .foregroundStyle(originCity.isEmpty ? AppColor.textTertiary : AppColor.textPrimary)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.system(size: 11, weight: .semibold))
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .padding(.horizontal, 12)
                        .frame(height: 40)
                        .background(AppColor.bgSoft)
                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }

                Divider().opacity(0.6)

                // Destinations
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text("目的地")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textSecondary)
                        Spacer()
                        Button {
                            showDestinationPicker = true
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "plus")
                                    .font(.system(size: 11, weight: .bold))
                                Text("添加")
                                    .font(AppFont.captionBold)
                            }
                            .foregroundStyle(AppColor.primary)
                            .padding(.horizontal, 10)
                            .frame(height: 28)
                            .background(AppColor.primaryContainer)
                            .clipShape(Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    if !destinations.isEmpty {
                        FlowLayout(spacing: 8, lineSpacing: 8) {
                            ForEach(destinations, id: \.self) { city in
                                HStack(spacing: 5) {
                                    Text(city)
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(.white)
                                    Button {
                                        destinations.removeAll { $0 == city }
                                    } label: {
                                        Image(systemName: "xmark")
                                            .font(.system(size: 9, weight: .bold))
                                            .foregroundStyle(.white.opacity(0.9))
                                    }
                                    .buttonStyle(.plain)
                                }
                                .padding(.horizontal, 11)
                                .frame(height: 32)
                                .background(AppColor.primary)
                                .clipShape(Capsule())
                            }
                        }
                    }

                    // Popular quick destination chips
                    let quickCities = popularPlaces
                        .map(\.name)
                        .filter { $0 != originCity && !destinations.contains($0) }
                        .prefix(8)
                    if !quickCities.isEmpty {
                        FlowLayout(spacing: 7, lineSpacing: 7) {
                            ForEach(Array(quickCities), id: \.self) { city in
                                Button {
                                    if !destinations.contains(city) {
                                        destinations.append(city)
                                    }
                                } label: {
                                    HStack(spacing: 3) {
                                        Image(systemName: "plus")
                                            .font(.system(size: 9, weight: .bold))
                                        Text(city)
                                            .font(AppFont.caption)
                                    }
                                    .foregroundStyle(AppColor.textPrimary)
                                    .padding(.horizontal, 10)
                                    .frame(height: 28)
                                    .background(AppColor.bgSoft)
                                    .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }
        }
    }

    private var timeSelectionCard: some View {
        AppCard(padding: 14, cornerRadius: 18, style: .standard) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("旅行时间")
                        .font(AppFont.labelLg)
                        .foregroundStyle(AppColor.textSecondary)
                    Spacer()
                    HStack(spacing: 4) {
                        ForEach([(TimeMode.byDays, "按天数"), (TimeMode.byDates, "按日期")], id: \.0) { mode, label in
                            let active = timeMode == mode
                            Button {
                                withAnimation(.easeOut(duration: 0.18)) { timeMode = mode }
                            } label: {
                                Text(label)
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(active ? .white : AppColor.textSecondary)
                                    .padding(.horizontal, 10)
                                    .frame(height: 28)
                                    .background(active ? AppColor.primary : AppColor.bgSoft)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                if timeMode == .byDays {
                    FlowLayout(spacing: 8, lineSpacing: 8) {
                        ForEach([2, 3, 4, 5, 7, 10], id: \.self) { d in
                            let active = totalDays == d
                            Button { totalDays = d } label: {
                                Text("\(d)天")
                                    .font(AppFont.labelMd)
                                    .foregroundStyle(active ? .white : AppColor.textPrimary)
                                    .padding(.horizontal, 14)
                                    .frame(height: 34)
                                    .background(active ? AppColor.primary : AppColor.bgSoft)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }

                    HStack {
                        Text("行程天数")
                            .font(AppFont.bodyMd)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        Stepper("\(totalDays) 天", value: $totalDays, in: 1...21)
                            .fixedSize()
                    }
                } else {
                    VStack(spacing: 10) {
                        DatePicker("出发日期", selection: $startDate, in: Date()..., displayedComponents: .date)
                            .font(AppFont.bodyMd)
                            .onChange(of: startDate) { _, newStart in
                                if endDate < newStart {
                                    endDate = Calendar.current.date(byAdding: .day, value: max(1, totalDays - 1), to: newStart) ?? newStart
                                }
                            }
                        DatePicker("返程日期", selection: $endDate, in: startDate..., displayedComponents: .date)
                            .font(AppFont.bodyMd)
                    }
                }

                Divider().opacity(0.6)

                HStack {
                    Text("返程方式")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    HStack(spacing: 6) {
                        ForEach([("ROUND_TRIP", "往返"), ("OPEN_JAW", "单程")], id: \.0) { code, label in
                            let active = returnMode == code
                            Button { returnMode = code } label: {
                                Text(label)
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

    private var preferencesCard: some View {
        AppCard(padding: 14, cornerRadius: 18, style: .standard) {
            VStack(alignment: .leading, spacing: 14) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("交通偏好")
                        .font(AppFont.labelLg)
                        .foregroundStyle(AppColor.textSecondary)
                    FlowLayout(spacing: 8, lineSpacing: 8) {
                        ForEach([("ANY", "智能推荐"), ("HSR", "高铁"), ("FLIGHT", "飞机"), ("DRIVE", "自驾"), ("TRAIN", "火车")], id: \.0) { code, label in
                            let active = preferredMode == code
                            Button { preferredMode = code } label: {
                                Text(label)
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(active ? .white : AppColor.textPrimary)
                                    .padding(.horizontal, 12)
                                    .frame(height: 32)
                                    .background(active ? AppColor.primary : AppColor.bgSoft)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                Divider().opacity(0.6)

                HStack {
                    Text("行程节奏")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    HStack(spacing: 6) {
                        ForEach([("RELAXED", "轻松"), ("MODERATE", "适中"), ("INTENSIVE", "充实")], id: \.0) { code, label in
                            let active = pace == code
                            Button { pace = code } label: {
                                Text(label)
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(active ? .white : AppColor.textSecondary)
                                    .padding(.horizontal, 11)
                                    .frame(height: 30)
                                    .background(active ? AppColor.primary : AppColor.bgSoft)
                                    .clipShape(Capsule())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }

                Divider().opacity(0.6)

                HStack {
                    Text("同行人数")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Stepper("\(travelers) 人", value: $travelers, in: 1...12)
                        .fixedSize()
                }

                Divider().opacity(0.6)

                VStack(alignment: .leading, spacing: 8) {
                    Text("人均预算")
                        .font(AppFont.labelLg)
                        .foregroundStyle(AppColor.textSecondary)
                    FlowLayout(spacing: 8, lineSpacing: 8) {
                        ForEach([(nil as Int?, "不限"), (2000, "¥2000内"), (4000, "¥4000内"), (6000, "¥6000内"), (10000, "¥1万内")], id: \.1) { val, label in
                            let active = budgetMax == val
                            Button { budgetMax = val } label: {
                                Text(label)
                                    .font(AppFont.captionBold)
                                    .foregroundStyle(active ? .white : AppColor.textPrimary)
                                    .padding(.horizontal, 11)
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

    private var resultsHeaderBar: some View {
        HStack(spacing: 8) {
            Text("\(originCity) → \(destinations.joined(separator: " → "))")
                .font(AppFont.cardTitle)
                .foregroundStyle(AppColor.textPrimary)
                .lineLimit(1)
            Spacer()
            Text("\(effectiveDays)天 · \(generatedPlans.count)套方案")
                .font(AppFont.captionBold)
                .foregroundStyle(AppColor.primary)
                .padding(.horizontal, 9)
                .padding(.vertical, 4)
                .background(AppColor.primaryContainer)
                .clipShape(Capsule())
        }
        .padding(.horizontal, 2)
    }

    private var bottomGenerateBar: some View {
        VStack(spacing: 0) {
            AppButton(
                isGenerating ? "正在生成…" : "生成路线方案",
                icon: "sparkles",
                variant: .primary,
                fullWidth: true,
                isLoading: isGenerating,
                isDisabled: !canGenerate
            ) {
                Task { await generatePlans() }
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

    // MARK: - Actions

    private func generatePlans() async {
        let orig = originCity.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !orig.isEmpty, !destinations.isEmpty else { return }
        isGenerating = true
        errorMessage = nil
        defer { isGenerating = false }

        do {
            try await appState.ensureAuthenticated()
            let plans = try await appState.apiClient.generateManualPlans(
                origin: orig,
                destinations: destinations,
                startDate: timeMode == .byDates ? Self.df.string(from: startDate) : nil,
                endDate: timeMode == .byDates ? Self.df.string(from: endDate) : nil,
                days: effectiveDays,
                returnMode: returnMode,
                travelers: travelers,
                budgetMax: budgetMax,
                pace: pace,
                preferredModes: preferredMode == "ANY" ? [] : [preferredMode]
            )
            withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                generatedPlans = plans
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func removeRecommendedNode(planId: String, nodeKey: String) async {
        if let updated = try? await appState.apiClient.removeRecommendedNode(planId: planId, nodeKey: nodeKey),
           let idx = generatedPlans.firstIndex(where: { $0.planId == planId }) {
            generatedPlans[idx] = updated
        }
    }

    private func handleSelectPlan(_ plan: PlanCandidate) {
        if let existing = appState.confirmedTrip(for: plan) {
            onTripCreated(existing)
            return
        }
        Task {
            if let conflict = await appState.checkTripConflict(startDate: plan.payload.startDate, endDate: plan.payload.endDate),
               conflict.hasConflict {
                pendingConflictPlan = plan
                conflictAlertMessage = conflict.message
                showConflictAlert = true
            } else {
                let created = await appState.confirmTrip(from: plan, replaceActiveTrip: false)
                onTripCreated(created)
            }
        }
    }
}

// MARK: - DB-First City / Anchor Picker Sheet

private struct ManualPlacePickerSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let title: String
    let popularPlaces: [PlaceCandidate]
    let multiSelect: Bool
    let onConfirm: ([String]) -> Void

    @State private var query: String = ""
    @State private var searchResults: [PlaceCandidate] = []
    @State private var selected: [String]
    @State private var isSearching = false

    init(
        title: String,
        popularPlaces: [PlaceCandidate],
        selectedNames: [String],
        multiSelect: Bool,
        onConfirm: @escaping ([String]) -> Void
    ) {
        self.title = title
        self.popularPlaces = popularPlaces
        self.multiSelect = multiSelect
        self.onConfirm = onConfirm
        self._selected = State(initialValue: selectedNames)
    }

    private var displayedPlaces: [PlaceCandidate] {
        query.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty ? popularPlaces : searchResults
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(AppColor.textSecondary)
                    TextField("搜索城市或景区", text: $query)
                        .font(AppFont.bodyMd)
                        .textInputAutocapitalization(.never)
                        .autocorrectionDisabled()
                    if !query.isEmpty {
                        Button {
                            query = ""
                            searchResults = []
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal, 12)
                .frame(height: 40)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.horizontal, 16)
                .padding(.vertical, 10)

                List {
                    if isSearching {
                        HStack {
                            Spacer()
                            ProgressView()
                            Spacer()
                        }
                    } else {
                        ForEach(displayedPlaces, id: \.name) { place in
                            let isPicked = selected.contains(place.name)
                            Button {
                                if multiSelect {
                                    if isPicked {
                                        selected.removeAll { $0 == place.name }
                                    } else {
                                        selected.append(place.name)
                                    }
                                } else {
                                    onConfirm([place.name])
                                    dismiss()
                                }
                            } label: {
                                HStack {
                                    VStack(alignment: .leading, spacing: 2) {
                                        Text(place.name)
                                            .font(AppFont.cardTitle)
                                            .foregroundStyle(AppColor.textPrimary)
                                        if !place.province.isEmpty {
                                            Text(place.province)
                                                .font(AppFont.caption)
                                                .foregroundStyle(AppColor.textSecondary)
                                        }
                                    }
                                    Spacer()
                                    if isPicked {
                                        Image(systemName: "checkmark.circle.fill")
                                            .foregroundStyle(AppColor.primary)
                                    }
                                }
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
                .listStyle(.plain)
            }
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                }
                if multiSelect {
                    ToolbarItem(placement: .confirmationAction) {
                        Button("确定(\(selected.count))") {
                            onConfirm(selected)
                            dismiss()
                        }
                        .fontWeight(.semibold)
                    }
                }
            }
            .task(id: query) {
                let q = query.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !q.isEmpty else {
                    searchResults = []
                    return
                }
                try? await Task.sleep(for: .milliseconds(220))
                guard !Task.isCancelled else { return }
                isSearching = true
                defer { isSearching = false }
                if let list = try? await appState.apiClient.searchPlaces(query: q) {
                    searchResults = list
                }
            }
        }
    }
}
