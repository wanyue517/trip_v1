import SwiftUI

public struct AIChatView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var vm: AIChatViewModel
    @State private var speechManager = SpeechCaptureManager()
    @State private var isVoiceBarMode = true // Doubao-style: tap to type, hold to speak
    @State private var isHoldingVoice = false
    @State private var isCancelingVoice = false
    @State private var holdStartedAt: Date?
    @FocusState private var isInputFocused: Bool

    let initialPrompt: String?
    let onOpenPlanDetail: (PlanCandidate) -> Void
    let onOpenAllPlans: ([PlanCandidate]) -> Void
    let onPlanConfirmed: (TripDetail) -> Void

    @State private var didBootstrapPrompt = false
    @State private var showHistorySheet = false

    public init(
        appState: AppState,
        initialPrompt: String?,
        onOpenPlanDetail: @escaping (PlanCandidate) -> Void,
        onOpenAllPlans: @escaping ([PlanCandidate]) -> Void,
        onPlanConfirmed: @escaping (TripDetail) -> Void
    ) {
        self._vm = State(initialValue: AIChatViewModel(appState: appState))
        self.initialPrompt = initialPrompt
        self.onOpenPlanDetail = onOpenPlanDetail
        self.onOpenAllPlans = onOpenAllPlans
        self.onPlanConfirmed = onPlanConfirmed
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            AppAmbientBackground()

            ScrollViewReader { proxy in
                ScrollView(showsIndicators: false) {
                    LazyVStack(alignment: .leading, spacing: AppSpacing.lg) {
                        ForEach(vm.messages) { msg in
                            messageRow(msg)
                                .id(msg.id)
                        }
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.vertical, AppSpacing.lg)
                }
                .background(Color.clear)
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: vm.messages.count) { _, _ in
                    if let lastId = vm.messages.last?.id {
                        withAnimation(.easeOut(duration: 0.25)) {
                            proxy.scrollTo(lastId, anchor: .bottom)
                        }
                    }
                }
            }

            if isHoldingVoice {
                floatingVoiceBubble
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.bottom, 12)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            headerBar
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 8) {
                if let anchor = vm.anchoredPlan {
                    HStack(spacing: 8) {
                        Text("调整 方案\(anchor.index)")
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(AppColor.primary)
                            .clipShape(Capsule())
                        Text(anchor.plan.payload.routeSummary)
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)
                        Spacer()
                        Button {
                            vm.clearAnchoredPlan()
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 16))
                                .foregroundStyle(AppColor.textTertiary)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(.ultraThinMaterial)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(Color.white.opacity(0.65), lineWidth: 0.75))
                    .padding(.horizontal, AppSpacing.pageMargin)
                }

                bottomInputBar
            }
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            if !didBootstrapPrompt, let prompt = initialPrompt, !prompt.isEmpty {
                didBootstrapPrompt = true
                await vm.sendUserText(prompt)
            }
        }
        .sheet(isPresented: $showHistorySheet) {
            ConversationHistorySheet(
                conversations: vm.historyConversations,
                isLoading: vm.isLoadingHistory,
                activeConversationId: vm.conversationId,
                onNewChat: {
                    vm.startNewConversation()
                    showHistorySheet = false
                },
                onSelect: { item in
                    showHistorySheet = false
                    Task { await vm.openConversation(item) }
                }
            )
            .compactFormSheet(height: 420)
        }
    }

    private var headerBar: some View {
        VStack(spacing: 8) {
            HStack {
                Button(action: { dismiss() }) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(AppColor.textPrimary)
                        .frame(width: 36, height: 36)
                        .background(AppColor.bgSoft)
                        .clipShape(Circle())
                }
                .buttonStyle(.plain)

                Spacer()

                VStack(spacing: 1) {
                    Text("轻旅 AI 规划")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                    if !appState.currentCity.isEmpty {
                        Text("当前出发地：\(appState.currentCity)")
                            .font(AppFont.labelSm)
                            .foregroundStyle(AppColor.textSecondary)
                    }
                }

                Spacer()

                HStack(spacing: 8) {
                    Button(action: {
                        showHistorySheet = true
                        Task { await vm.loadHistoryList() }
                    }) {
                        Image(systemName: "clock.arrow.circlepath")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(AppColor.textPrimary)
                            .frame(width: 36, height: 36)
                            .background(AppColor.bgSoft)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)

                    Button(action: {
                        if !vm.latestPlans.isEmpty {
                            onOpenAllPlans(vm.latestPlans)
                        }
                    }) {
                        Image(systemName: "square.grid.2x2")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(vm.latestPlans.isEmpty ? AppColor.textTertiary : AppColor.primary)
                            .frame(width: 36, height: 36)
                            .background(AppColor.bgSoft)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .disabled(vm.latestPlans.isEmpty)
                }
            }

            // Quiet tonal route summary strip (no stacked shadow)
            if !vm.latestPlans.isEmpty {
                HStack {
                    Text(vm.routeHeaderSummary)
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                    Spacer()
                    Text(vm.constraintHeaderSummary)
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 8)
                .background(AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.sm, style: .continuous))
            }
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, 6)
        .padding(.bottom, 10)
        .background(.ultraThinMaterial)
    }

    private var floatingVoiceBubble: some View {
        HStack(spacing: 10) {
            Image(systemName: isCancelingVoice ? "xmark.circle.fill" : "waveform")
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(isCancelingVoice ? AppColor.error : AppColor.primary)

            Text(speechManager.transcript.isEmpty ? "…" : speechManager.transcript)
                .font(AppFont.bodyMd)
                .foregroundStyle(isCancelingVoice ? AppColor.error : AppColor.textPrimary)
                .lineLimit(3)
                .frame(maxWidth: .infinity, alignment: .leading)
        }
        .padding(.horizontal, 14)
        .padding(.vertical, 12)
        .background(isCancelingVoice ? AppColor.errorContainer : Color.white)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                .stroke(isCancelingVoice ? AppColor.error.opacity(0.4) : AppColor.borderSubtle, lineWidth: 1)
        )
        .shadow(color: AppColor.textPrimary.opacity(0.06), radius: 10, x: 0, y: 4)
    }

    @ViewBuilder
    private func messageRow(_ msg: AgentMessageItem) -> some View {
        if msg.role == "USER" {
            HStack {
                Spacer(minLength: 48)
                Text(msg.content)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(AppColor.primary)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
            }
        } else {
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                ForEach(msg.blocks) { block in
                    renderBlock(block)
                }
            }
        }
    }

    @ViewBuilder
    private func renderBlock(_ block: AgentBlockItem) -> some View {
        switch block.content {
        case .text(let text):
            Text(text)
                .font(AppFont.bodyMd)
                .foregroundStyle(AppColor.textPrimary)
                .lineSpacing(3)
                .padding(.horizontal, 14)
                .padding(.vertical, 11)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                        .stroke(AppColor.borderSubtle.opacity(0.85), lineWidth: 0.75)
                )

        case .intentSummary(let title, let badge, let chips):
            AppCard(padding: 12, style: .subtle) {
                VStack(alignment: .leading, spacing: AppSpacing.md) {
                    HStack {
                        Label(title, systemImage: "checkmark.circle.fill")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        AppTag(badge, tone: .success)
                    }

                    FlowLayout(spacing: 8, lineSpacing: 8) {
                        ForEach(chips) { chip in
                            if chip.removable {
                                Button {
                                    Task { await vm.removeIntentChip(chip) }
                                } label: {
                                    AppTag(chip.label, icon: "xmark", tone: mapTone(chip.tone))
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                }
                                .buttonStyle(.plain)
                            } else {
                                AppTag(chip.label, tone: mapTone(chip.tone))
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                            }
                        }
                    }
                }
            }

        case .locationPicker(let field, let title, let subtitle, let multiSelect, let allowLoc, let cities):
            LocationPickerWidget(
                field: field,
                title: title,
                subtitle: subtitle,
                multiSelect: multiSelect,
                allowCurrentLocation: allowLoc,
                cities: cities
            ) { payload, display in
                Task { await vm.submitWidgetResponse(payload, displayText: display) }
            }

        case .datePicker(let field, let title, let subtitle, _, let presets):
            DatePickerWidget(
                field: field,
                title: title,
                subtitle: subtitle,
                presets: presets
            ) { payload, display in
                Task { await vm.submitWidgetResponse(payload, displayText: display) }
            }

        case .planningProgress(_, _, let message, let stages):
            AppCard {
                VStack(alignment: .leading, spacing: AppSpacing.md) {
                    HStack(spacing: 10) {
                        ProgressView()
                            .tint(AppColor.skyBlue)
                        Text(message)
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                    }
                    FlowLayout(spacing: 6, lineSpacing: 6) {
                        ForEach(stages) { st in
                            Text(st.label)
                                .font(AppFont.labelSm)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                                .foregroundStyle(AppColor.onPrimaryContainer)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(AppColor.primaryContainer)
                                .clipShape(Capsule())
                        }
                    }
                }
            }

        case .planCandidateList(_, let summary, let plans):
            PlanCandidateListSection(
                summary: summary,
                plans: plans,
                onOpenAllPlans: onOpenAllPlans,
                onOpenPlanDetail: onOpenPlanDetail,
                onRemoveNode: { planId, nodeKey in
                    Task { await vm.removeRecommendedNode(planId: planId, nodeKey: nodeKey) }
                },
                onAdjustPlan: { idx, plan in
                    vm.anchorPlanForAdjustment(index: idx, plan: plan)
                    isVoiceBarMode = false
                    isInputFocused = true
                },
                onSelectPlan: { plan in
                    Task {
                        let trip = await appState.confirmTrip(from: plan)
                        onPlanConfirmed(trip)
                    }
                }
            )

        case .regionRecommendList(let region, let days, let combos):
            regionRecommendCard(region: region, days: days, combos: combos)

        case .followupSuggestions(let suggestions):
            followupSuggestionsView(suggestions)
        }
    }

    private func regionRecommendCard(region: String, days: Int, combos: [RegionComboOption]) -> some View {
        AppCard(padding: 14) {
            VStack(alignment: .leading, spacing: 12) {
                HStack {
                    Text("\(region)热门路线")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    AppTag("\(days)天推荐", tone: .primary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }

                VStack(spacing: 10) {
                    ForEach(combos) { combo in
                        regionComboRow(combo)
                    }
                }
            }
        }
    }

    private func regionComboRow(_ combo: RegionComboOption) -> some View {
        Button {
            let payload: [String: Any] = [
                "field": "mustVisit",
                "values": combo.cities
            ]
            Task {
                await vm.submitWidgetResponse(
                    payload,
                    displayText: combo.cities.joined(separator: " → ")
                )
            }
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                HStack(alignment: .firstTextBaseline) {
                    Text(combo.title)
                        .font(AppFont.labelLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    Text("\(combo.days)天")
                        .font(AppFont.labelSm)
                        .foregroundStyle(AppColor.primary)
                        .padding(.horizontal, 8)
                        .padding(.vertical, 3)
                        .background(AppColor.primaryContainer)
                        .clipShape(Capsule())
                }

                Text(combo.reason)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                    .multilineTextAlignment(.leading)

                FlowLayout(spacing: 6, lineSpacing: 6) {
                    ForEach(combo.cities, id: \.self) { city in
                        Text(city)
                            .font(AppFont.labelSm)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(AppColor.textPrimary)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(AppColor.bgSoft)
                            .clipShape(Capsule())
                    }
                }
            }
            .padding(12)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
    }

    private func followupSuggestionsView(_ suggestions: [FollowupSuggestion]) -> some View {
        FlowLayout(spacing: 8, lineSpacing: 8) {
            ForEach(suggestions) { item in
                Button(action: {
                    Task { await vm.sendUserText(item.prompt) }
                }) {
                    HStack(spacing: 4) {
                        Image(systemName: "sparkles")
                            .font(.system(size: 12))
                        Text(item.label)
                            .font(AppFont.labelMd)
                            .lineLimit(1)
                    }
                    .fixedSize(horizontal: true, vertical: false)
                    .foregroundStyle(AppColor.onLavenderContainer)
                    .padding(.horizontal, 12)
                    .frame(height: 36)
                    .background(AppColor.lavenderContainer)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Doubao-Style Pure Immersive Floating Composer
    // Default: one clean glass pill (Tap to type / Press-and-hold directly for voice, zero left toggle clutter).
    // Typing: TextField with right-side switch back to voice mode or send CTA.
    private var bottomInputBar: some View {
        Group {
            if isVoiceBarMode && vm.inputText.isEmpty && !isInputFocused {
                HStack(spacing: 10) {
                    Text(isHoldingVoice ? (isCancelingVoice ? "松开取消" : "松开发送") : "说说你的旅行想法…")
                        .font(.system(size: 15, weight: isHoldingVoice ? .semibold : .medium))
                        .foregroundStyle(isHoldingVoice ? .white : AppColor.textSecondary)
                        .lineLimit(1)

                    Spacer()

                    ZStack {
                        Circle()
                            .fill(isHoldingVoice ? Color.white.opacity(0.25) : Color(hex: 0xB5A8F4).opacity(0.40))
                            .frame(width: 42, height: 42)
                        Circle()
                            .fill(isHoldingVoice ? AnyShapeStyle(Color.white) : AnyShapeStyle(AppColor.aiGradient01))
                            .frame(width: 34, height: 34)
                        Image(systemName: isHoldingVoice ? "waveform" : "mic.fill")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(isHoldingVoice ? AppColor.primary : .white)
                    }
                }
                .padding(.leading, 18)
                .padding(.trailing, 7)
                .frame(height: 52)
                .background(
                    isHoldingVoice
                        ? AnyShapeStyle(AppColor.aiGradient01)
                        : AnyShapeStyle(.ultraThinMaterial)
                )
                .clipShape(Capsule())
                .overlay(
                    Capsule()
                        .stroke(isHoldingVoice ? Color.clear : Color.white.opacity(0.85), lineWidth: 1)
                )
                .shadow(color: AppColor.textPrimary.opacity(0.10), radius: 14, x: 0, y: 4)
                .contentShape(Capsule())
                .gesture(holdToSpeakGesture(allowTapToSwitchToText: true))
            } else {
                HStack(alignment: .bottom, spacing: 8) {
                    TextField("说说你的旅行想法…", text: $vm.inputText, axis: .vertical)
                        .font(.system(size: 16))
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1...4)
                        .focused($isInputFocused)
                        .submitLabel(.send)
                        .onSubmit { sendCurrentInput() }
                        .padding(.vertical, 10)
                        .padding(.leading, 14)

                    if vm.inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        Button {
                            withAnimation(.easeInOut(duration: 0.16)) {
                                isInputFocused = false
                                isVoiceBarMode = true
                            }
                        } label: {
                            Image(systemName: "mic.fill")
                                .font(.system(size: 16, weight: .semibold))
                                .foregroundStyle(.white)
                                .frame(width: 38, height: 38)
                                .background(AppColor.aiGradient01)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                        .padding(.trailing, 6)
                        .padding(.bottom, 5)
                    } else {
                        Button(action: sendCurrentInput) {
                            Image(systemName: "arrow.up")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 38, height: 38)
                                .background(AppColor.aiGradient01)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                        .disabled(vm.isSending)
                        .padding(.trailing, 6)
                        .padding(.bottom, 5)
                    }
                }
                .frame(minHeight: 50)
                .background(.ultraThinMaterial)
                .clipShape(RoundedRectangle(cornerRadius: 25, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 25, style: .continuous)
                        .stroke(Color.white.opacity(0.85), lineWidth: 1)
                )
                .shadow(color: AppColor.textPrimary.opacity(0.10), radius: 14, x: 0, y: 4)
            }
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, 6)
        .padding(.bottom, 10)
    }

    private func holdToSpeakGesture(allowTapToSwitchToText: Bool) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in
                if !isHoldingVoice {
                    holdStartedAt = Date()
                    isCancelingVoice = false
                    isHoldingVoice = true
                    UIImpactFeedbackGenerator(style: .light).impactOccurred()
                    speechManager.startListening()
                }
                let shouldCancel = value.translation.height < -60
                if shouldCancel != isCancelingVoice {
                    isCancelingVoice = shouldCancel
                }
            }
            .onEnded { _ in
                let elapsed = Date().timeIntervalSince(holdStartedAt ?? Date())
                let canceled = isCancelingVoice
                speechManager.stopListening()
                let captured = speechManager.transcript.trimmingCharacters(in: .whitespacesAndNewlines)

                withAnimation(.easeOut(duration: 0.18)) {
                    isHoldingVoice = false
                    isCancelingVoice = false
                }

                // Quick tap on "按住说话 · 点击打字" switches cleanly to keyboard typing!
                if allowTapToSwitchToText && elapsed < 0.25 {
                    speechManager.cancel()
                    isVoiceBarMode = false
                    isInputFocused = true
                    return
                }

                if canceled {
                    speechManager.cancel()
                    return
                }

                // Put the transcribed text into the input box so the user can edit or send
                if !captured.isEmpty {
                    if vm.inputText.isEmpty {
                        vm.inputText = captured
                    } else {
                        vm.inputText += captured
                    }
                    isVoiceBarMode = false
                }
                speechManager.cancel()
            }
    }

    private func sendCurrentInput() {
        let txt = vm.inputText
        isInputFocused = false
        Task { await vm.sendUserText(txt) }
    }

    private func mapTone(_ tone: String) -> AppTagTone {
        switch tone {
        case "secondary": return .secondary
        case "warning": return .warning
        case "neutral": return .neutral
        case "success": return .success
        default: return .primary
        }
    }
}

private struct ConversationHistorySheet: View {
    @Environment(\.dismiss) private var dismiss
    let conversations: [ConversationItem]
    let isLoading: Bool
    let activeConversationId: String?
    let onNewChat: () -> Void
    let onSelect: (ConversationItem) -> Void

    var body: some View {
        NavigationStack {
            List {
                if isLoading {
                    HStack {
                        Spacer()
                        ProgressView()
                        Spacer()
                    }
                } else if conversations.isEmpty {
                    Text("暂无历史对话")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)
                } else {
                    ForEach(conversations) { item in
                        Button {
                            onSelect(item)
                        } label: {
                            HStack {
                                VStack(alignment: .leading, spacing: 3) {
                                    Text(item.title)
                                        .font(AppFont.labelLg)
                                        .foregroundStyle(AppColor.textPrimary)
                                    if let preview = item.routePreview, !preview.isEmpty {
                                        Text(preview)
                                            .font(AppFont.bodySm)
                                            .foregroundStyle(AppColor.textSecondary)
                                    }
                                }
                                Spacer()
                                if item.conversationId == activeConversationId {
                                    Image(systemName: "checkmark.circle.fill")
                                        .foregroundStyle(AppColor.primary)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
            .navigationTitle("历史对话")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("新对话") { onNewChat() }
                }
            }
        }
    }
}

private struct PlanCandidateListSection: View {
    let summary: String
    let plans: [PlanCandidate]
    let onOpenAllPlans: ([PlanCandidate]) -> Void
    let onOpenPlanDetail: (PlanCandidate) -> Void
    let onRemoveNode: (String, String) -> Void
    let onAdjustPlan: (Int, PlanCandidate) -> Void
    let onSelectPlan: (PlanCandidate) -> Void

    @State private var selectedFilter: String = "ALL"
    @State private var showAll: Bool = false

    private let filters: [(code: String, label: String)] = [
        ("ALL", "不限"),
        ("ULTRA_BUDGET", "极致省钱"),
        ("FLIGHT", "优先飞机"),
        ("HSR", "优先高铁"),
        ("OVERNIGHT_SLEEPER", "火车卧铺"),
        ("DRIVE", "自驾"),
        ("TRANSFER", "接受中转"),
        ("MULTI_CITY", "顺路多玩")
    ]

    private var filteredPlans: [PlanCandidate] {
        guard selectedFilter != "ALL" else { return plans }
        let matched = plans.filter { plan in
            let tags = plan.payload.filterTags ?? []
            if tags.contains(selectedFilter) { return true }
            if selectedFilter == "FLIGHT" {
                return plan.payload.legs.contains { $0.mode == "FLIGHT" }
            }
            if selectedFilter == "HSR" {
                return plan.payload.legs.contains { $0.mode == "RAIL" }
            }
            if selectedFilter == "TRANSFER" {
                return plan.payload.transferCount > 0 || plan.payload.legs.count > 2
            }
            if selectedFilter == "MULTI_CITY" {
                return plan.payload.recommendedExtraCityCount > 0
            }
            return false
        }
        return matched.isEmpty ? plans : matched
    }

    private var visiblePlans: [PlanCandidate] {
        if showAll || filteredPlans.count <= 3 {
            return filteredPlans
        }
        return Array(filteredPlans.prefix(3))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: AppSpacing.md) {
            HStack {
                Text(summary)
                    .font(AppFont.bodySm)
                    .foregroundStyle(AppColor.textSecondary)
                Spacer()
                if plans.count >= 2 {
                    Button("对比方案") {
                        onOpenAllPlans(filteredPlans)
                    }
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.primary)
                }
            }

            if plans.count >= 4 {
                FlowLayout(spacing: 8, lineSpacing: 8) {
                    ForEach(filters, id: \.code) { item in
                        let active = selectedFilter == item.code
                        Button {
                            selectedFilter = item.code
                            showAll = false
                        } label: {
                            Text(item.code == "ALL" ? "\(item.label)(\(plans.count))" : item.label)
                                .font(AppFont.labelSm)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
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

            ForEach(Array(visiblePlans.enumerated()), id: \.element.id) { idx, plan in
                let globalIndex = (plans.firstIndex(where: { $0.id == plan.id }) ?? idx) + 1
                PlanCandidateCardView(
                    plan: plan,
                    planIndex: globalIndex,
                    onTapDetail: { onOpenPlanDetail(plan) },
                    onRemoveNode: { nodeKey in onRemoveNode(plan.planId, nodeKey) },
                    onAdjustPlan: { onAdjustPlan(globalIndex, plan) },
                    onSelectPlan: { onSelectPlan(plan) }
                )
            }

            if filteredPlans.count > 3 {
                Button {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        showAll.toggle()
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text(showAll ? "收起更多方案" : "展开全部 \(filteredPlans.count) 套方案")
                            .font(AppFont.labelMd)
                        Image(systemName: showAll ? "chevron.up" : "chevron.down")
                            .font(.system(size: 11, weight: .semibold))
                    }
                    .foregroundStyle(AppColor.primary)
                    .frame(maxWidth: .infinity)
                    .frame(height: 38)
                    .background(AppColor.primaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
    }
}
