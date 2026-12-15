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
    @State private var showConditionEditSheet = false
    @State private var pendingConflictPlan: PlanCandidate?
    @State private var conflictAlertMessage: String?
    @State private var showTripConflictAlert = false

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

    private let chatBg = AppColor.bgPage
    private let brandDark = AppColor.primary
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    private var hasUserMessages: Bool {
        vm.messages.contains(where: { $0.role == "USER" })
    }

    public var body: some View {
        ZStack(alignment: .bottom) {
            // Full-bleed immersive #F6F8F7 canvas extending edge-to-edge (including behind bottom home indicator)
            chatBg.ignoresSafeArea()

            ScrollViewReader { proxy in
                ScrollView(showsIndicators: false) {
                    LazyVStack(alignment: .leading, spacing: 18) {
                        if !hasUserMessages && !vm.isSending {
                            welcomeCanvas
                        } else {
                            ForEach(vm.messages) { msg in
                                messageRow(msg)
                                    .id(msg.id)
                            }
                        }

                        // Live AI thinking / workflow status card so user ALWAYS gets immediate feedback
                        if vm.isSending {
                            AiThinkingStatusView(statusText: "正在规划…")
                                .id("ai_thinking_indicator")
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 16)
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
                .onChange(of: vm.isSending) { _, sending in
                    if sending {
                        withAnimation(.easeOut(duration: 0.2)) {
                            proxy.scrollTo("ai_thinking_indicator", anchor: .bottom)
                        }
                    }
                }
            }
        }
        .safeAreaInset(edge: .top, spacing: 0) {
            headerBar
        }
        .safeAreaInset(edge: .bottom, spacing: 0) {
            VStack(spacing: 8) {
                if !isHoldingVoice, let anchor = vm.anchoredPlan {
                    HStack(spacing: 8) {
                        Text("调整 方案\(anchor.index)")
                            .font(.system(size: 12, weight: .semibold))
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .foregroundStyle(.white)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(brandDark)
                            .clipShape(Capsule())
                        Text(anchor.plan.payload.routeSummary)
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(inkPrimary)
                            .lineLimit(1)
                        Spacer()
                        Button {
                            vm.clearAnchoredPlan()
                        } label: {
                            Image(systemName: "xmark.circle.fill")
                                .font(.system(size: 16))
                                .foregroundStyle(inkMuted)
                        }
                        .buttonStyle(.plain)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 8)
                    .background(Color.white)
                    .clipShape(Capsule())
                    .overlay(Capsule().stroke(AppColor.borderSubtle, lineWidth: 1))
                    .padding(.horizontal, 16)
                }

                // Keep bottomInputBar permanently mounted so DragGesture NEVER loses identity or misses onEnded!
                bottomInputBar
            }
            .padding(.top, 6)
            .padding(.bottom, 8)
            .background(
                LinearGradient(
                    colors: [chatBg.opacity(0.0), chatBg.opacity(0.92), chatBg],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .ignoresSafeArea(edges: .bottom)
            )
            .overlay(alignment: .bottom) {
                if isHoldingVoice {
                    AnimatedVoiceRecordingCard(
                        transcript: speechManager.transcript,
                        isCanceling: isCancelingVoice
                    )
                    .padding(.horizontal, 16)
                    .padding(.bottom, 74)
                    .allowsHitTesting(false)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
        }
        .task(id: isHoldingVoice) {
            guard isHoldingVoice else { return }
            // A quick tap opens the keyboard without asking for microphone access.
            do { try await Task.sleep(for: .milliseconds(250)) } catch { return }
            guard isHoldingVoice, !Task.isCancelled else { return }
            speechManager.startListening()
        }
        .onDisappear {
            if isHoldingVoice {
                speechManager.cancel()
                isHoldingVoice = false
                isCancelingVoice = false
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
        .sheet(isPresented: $showConditionEditSheet) {
            TravelConditionEditSheet(
                defaultOrigin: appState.currentCity.isEmpty ? "西安" : appState.currentCity,
                routeSummary: vm.routeHeaderSummary
            ) { prompt in
                showConditionEditSheet = false
                Task { await vm.sendUserText(prompt) }
            }
            .compactFormSheet(height: 460)
        }
        .alert("存在冲突的行程", isPresented: $showTripConflictAlert) {
            Button("取消", role: .cancel) {
                pendingConflictPlan = nil
            }
            Button("切换为新行程") {
                if let plan = pendingConflictPlan {
                    pendingConflictPlan = nil
                    Task {
                        let trip = await appState.confirmTrip(from: plan, replaceActiveTrip: true)
                        onPlanConfirmed(trip)
                    }
                }
            }
        } message: {
            Text(conflictAlertMessage ?? "当前已有进行中的行程，确认切换后原行程将自动暂停保留。")
        }
    }

    private var welcomeCanvas: some View {
        VStack(alignment: .leading, spacing: AppSpacing.lg) {
            TravelIllustrationView(scene: .train)
                .frame(height: 128)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl))
            Text("下一站，想去哪？")
                .font(AppFont.hero)
                .foregroundStyle(inkPrimary)

            VStack(alignment: .leading, spacing: 0) {
                Text("从一个想法开始")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(inkPrimary)
                    .padding(.horizontal, 16)
                    .padding(.top, 16)
                    .padding(.bottom, 10)

                ForEach([
                    "坐高铁去哪里玩五天？",
                    "想去沿海城市旅游，有什么推荐？",
                    appState.currentCity.isEmpty ? "周末想去周边走走" : "周末从\(appState.currentCity)出发",
                    "预算 1500 元，想出去走走"
                ], id: \.self) { prompt in
                    Divider().padding(.horizontal, 16)
                    Button {
                        Task { await vm.sendUserText(prompt) }
                    } label: {
                        HStack {
                            Text(prompt)
                                .font(.system(size: 15, weight: .medium))
                                .foregroundStyle(inkPrimary)
                            Spacer()
                            Image(systemName: "chevron.right")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(inkMuted)
                        }
                        .padding(.horizontal, 16)
                        .frame(height: 50)
                        .contentShape(Rectangle())
                    }
                    .buttonStyle(.plain)
                }
            }
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
            .padding(.top, 8)
        }
    }

    private var headerBar: some View {
        VStack(spacing: 8) {
            HStack {
                Button(action: { dismiss() }) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(inkPrimary)
                        .frame(width: 44, height: 44)
                        .background(Color.white)
                        .clipShape(Circle())
                        .overlay(Circle().stroke(AppColor.borderSubtle, lineWidth: 1))
                }
                .buttonStyle(.plain).accessibilityLabel("返回")

                Spacer()

                VStack(spacing: 2) {
                    HStack(spacing: 4) {
                        Text("轻旅 AI 规划")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(inkPrimary)
                        Image(systemName: "sparkles")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(AppColor.onLavenderContainer)
                    }
                    Text(appState.currentCity.isEmpty ? "旅行灵感" : "出发地 · \(appState.currentCity)")
                        .font(.system(size: 11, weight: .medium))
                        .foregroundStyle(inkMuted)
                }

                Spacer()

                HStack(spacing: 8) {
                    Button(action: {
                        showHistorySheet = true
                        Task { await vm.loadHistoryList() }
                    }) {
                        Image(systemName: "clock.arrow.circlepath")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(inkPrimary)
                            .frame(width: 44, height: 44)
                            .background(Color.white)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(AppColor.borderSubtle, lineWidth: 1))
                    }
                    .buttonStyle(.plain).accessibilityLabel("历史对话")

                    Button(action: {
                        vm.startNewConversation()
                    }) {
                        Image(systemName: "plus")
                            .font(.system(size: 15, weight: .semibold))
                            .foregroundStyle(inkPrimary)
                            .frame(width: 44, height: 44)
                            .background(Color.white)
                            .clipShape(Circle())
                            .overlay(Circle().stroke(AppColor.borderSubtle, lineWidth: 1))
                    }
                    .buttonStyle(.plain).accessibilityLabel("新会话")
                }
            }

            // Always-accessible clickable condition bar once conversation starts (`05-edit.png`)
            if hasUserMessages {
                Button {
                    showConditionEditSheet = true
                } label: {
                    HStack(spacing: 8) {
                        Image(systemName: "mappin.and.ellipse")
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(brandDark)
                        Text(vm.routeHeaderSummary.isEmpty ? "自定义出行条件" : vm.routeHeaderSummary)
                            .font(.system(size: 13, weight: .semibold))
                            .foregroundStyle(inkPrimary)
                            .lineLimit(1)
                        Spacer()
                        if !vm.constraintHeaderSummary.isEmpty {
                            Text(vm.constraintHeaderSummary)
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(inkMuted)
                                .lineLimit(1)
                        }
                        Text("修改")
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(brandDark)
                        Image(systemName: "chevron.right")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(brandDark)
                    }
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .background(AppColor.secondaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
                }
                .buttonStyle(.plain)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 6)
        .padding(.bottom, 10)
        .background(AppColor.aiHeroBackground)
    }

    @ViewBuilder
    private func messageRow(_ msg: AgentMessageItem) -> some View {
        if msg.role == "USER" {
            HStack {
                Spacer(minLength: 48)
                Text(msg.content)
                    .font(.system(size: 16))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(brandDark)
                    .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            }
        } else {
            let isLatestAssistant = vm.messages.last?.id == msg.id
            let hasErrorBlock = msg.blocks.contains { block in
                if case .errorStatus = block.content { return true }
                return false
            }
            VStack(alignment: .leading, spacing: 12) {
                ForEach(msg.blocks) { block in
                    renderBlock(block)
                }

                if isLatestAssistant && !hasErrorBlock && vm.canRetryLastTurn {
                    Button {
                        Task { await vm.retryLastTurn() }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "arrow.clockwise")
                                .font(.system(size: 12, weight: .semibold))
                            Text("重新生成")
                                .font(.system(size: 13, weight: .medium))
                        }
                        .foregroundStyle(inkMuted)
                        .padding(.horizontal, 12)
                        .frame(height: 32)
                        .background(Color.white)
                        .clipShape(Capsule())
                        .overlay(Capsule().stroke(AppColor.borderSubtle, lineWidth: 1))
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    @ViewBuilder
    private func renderBlock(_ block: AgentBlockItem) -> some View {
        switch block.content {
        case .text(let text):
            // 02-route-choice.png / 19-recording.png: AI prose directly on canvas with purple sparkle avatar (no heavy box)
            VStack(alignment: .leading, spacing: 8) {
                HStack(spacing: 8) {
                    ZStack {
                        Circle()
                            .fill(AppColor.lavenderContainer)
                            .frame(width: 28, height: 28)
                        Image(systemName: "sparkle")
                            .font(.system(size: 13, weight: .bold))
                            .foregroundStyle(AppColor.onLavenderContainer)
                    }
                    Text("轻旅 AI")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(inkMuted)
                }

                Text(text)
                    .font(.system(size: 16))
                    .foregroundStyle(inkPrimary)
                    .lineSpacing(5)
                    .textSelection(.enabled)
            }

        case .intentSummary(let title, let badge, let chips):
            // 03-conditions.png TravelConditionCard (#EDF3EF soft mint card)
            VStack(alignment: .leading, spacing: 14) {
                HStack(spacing: 8) {
                    Image(systemName: "checkmark")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(brandDark)
                    Text(title.isEmpty ? "你的旅行计划" : title)
                        .font(.system(size: 18, weight: .bold))
                        .foregroundStyle(inkPrimary)
                    Spacer()
                    if !badge.isEmpty {
                        Text(badge)
                            .font(.system(size: 12, weight: .semibold))
                            .foregroundStyle(brandDark)
                    }
                }

                VStack(spacing: 11) {
                    ForEach(chips) { chip in
                        conditionRow(for: chip)
                    }
                }
            }
            .padding(16)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(AppColor.secondaryContainer)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))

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

        case .planningProgress(_, let stage, let message, let stages):
            AiGeneratingWorkflowCard(currentStage: stage, message: message, stages: stages)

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
                        if let conflict = await appState.checkTripConflict(startDate: plan.payload.startDate, endDate: plan.payload.endDate),
                           conflict.hasConflict {
                            pendingConflictPlan = plan
                            conflictAlertMessage = conflict.message
                            showTripConflictAlert = true
                        } else {
                            let trip = await appState.confirmTrip(from: plan)
                            onPlanConfirmed(trip)
                        }
                    }
                }
            )

        case .regionRecommendList(let region, let days, let combos):
            RouteChoiceCardView(region: region, days: days, combos: combos) { combo in
                let payload: [String: Any] = [
                    "field": "mustVisit",
                    "values": combo.cities,
                    "days": combo.days,
                    "replace": true
                ]
                Task {
                    await vm.submitWidgetResponse(
                        payload,
                        displayText: combo.cities.joined(separator: " → ")
                    )
                }
            }

        case .followupSuggestions(let suggestions):
            followupSuggestionsView(suggestions)

        case .errorStatus(let icon, let title, let subtitle, let canRetry):
            AiErrorStatusCard(icon: icon, title: title, subtitle: subtitle, canRetry: canRetry) {
                Task { await vm.retryLastTurn() }
            }
        }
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

    // MARK: - Composer
    // Default: one clean pill (Tap to type / Press-and-hold directly for voice, zero left toggle clutter).
    // Generating: 08-generating.png live status pill.
    // Typing: TextField with right-side switch back to voice mode or #21796C send CTA.
    private var bottomInputBar: some View {
        Group {
            if vm.isSending {
                HStack(spacing: 12) {
                    Text("规划中…")
                        .font(.system(size: 15, weight: .medium))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)

                    Spacer()

                    ZStack {
                        Circle()
                            .fill(brandDark)
                            .frame(width: 38, height: 38)
                        ProgressView()
                            .tint(.white)
                            .scaleEffect(0.82)
                    }
                }
                .padding(.leading, 18)
                .padding(.trailing, 7)
                .frame(height: 52)
                .background(Color.white)
                .clipShape(Capsule())
                .overlay(Capsule().stroke(AppColor.borderSubtle, lineWidth: 1))
                .shadow(color: inkPrimary.opacity(0.06), radius: 10, x: 0, y: 3)
            } else if isVoiceBarMode && vm.inputText.isEmpty && !isInputFocused {
                HStack(spacing: 10) {
                    Text(isHoldingVoice ? (isCancelingVoice ? "取消中" : "聆听中") : "说说你的旅行想法…")
                        .font(.system(size: 15, weight: isHoldingVoice ? .semibold : .medium))
                        .foregroundStyle(isHoldingVoice ? .white : inkMuted)
                        .lineLimit(1)

                    Spacer()

                    ZStack {
                        if isHoldingVoice {
                            Circle()
                                .fill(Color.white.opacity(0.25))
                                .frame(width: 42, height: 42)
                            Circle()
                                .fill(Color.white)
                                .frame(width: 34, height: 34)
                            Image(systemName: "waveform")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(brandDark)
                        } else {
                            VoiceGlow()
                                .allowsHitTesting(false)
                        }
                    }
                }
                .padding(.leading, 18)
                .padding(.trailing, 6)
                .frame(height: 52)
                .background(
                    isHoldingVoice
                        ? AnyShapeStyle(
                            AppColor.aiGradient01
                        )
                        : AnyShapeStyle(Color.white)
                )
                .clipShape(Capsule())
                .overlay(
                    Capsule()
                        .stroke(isHoldingVoice ? Color.clear : AppColor.borderSubtle, lineWidth: 1)
                )
                .shadow(color: inkPrimary.opacity(0.07), radius: 12, x: 0, y: 4)
                .contentShape(Capsule())
                .gesture(holdToSpeakGesture(allowTapToSwitchToText: true))
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("输入旅行想法")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction {
                    isVoiceBarMode = false
                    isInputFocused = true
                }
            } else {
                HStack(alignment: .bottom, spacing: 8) {
                    TextField("说说你的旅行想法…", text: $vm.inputText, axis: .vertical)
                        .font(.system(size: 16))
                        .foregroundStyle(inkPrimary)
                        .lineLimit(1...4)
                        .focused($isInputFocused)
                        .submitLabel(.send)
                        .onSubmit { sendCurrentInput() }
                        .padding(.vertical, 10)
                        .padding(.leading, 16)

                    if vm.inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        Button {
                            withAnimation(.easeInOut(duration: 0.16)) {
                                isInputFocused = false
                                isVoiceBarMode = true
                            }
                        } label: {
                            VoiceGlow()
                        }
                        .buttonStyle(.plain)
                        .padding(.trailing, 6)
                        .padding(.bottom, 6)
                    } else {
                        Button(action: sendCurrentInput) {
                            Image(systemName: "arrow.up")
                                .font(.system(size: 16, weight: .bold))
                                .foregroundStyle(.white)
                                .frame(width: 44, height: 44)
                                .background(brandDark)
                                .clipShape(Circle())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("发送")
                        .disabled(vm.isSending)
                        .padding(.trailing, 6)
                        .padding(.bottom, 6)
                    }
                }
                .frame(minHeight: 52)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: 26, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 26, style: .continuous)
                        .stroke(AppColor.borderSubtle, lineWidth: 1)
                )
                .shadow(color: inkPrimary.opacity(0.07), radius: 12, x: 0, y: 4)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 4)
        .padding(.bottom, 4)
    }

    private func holdToSpeakGesture(allowTapToSwitchToText: Bool) -> some Gesture {
        DragGesture(minimumDistance: 0, coordinateSpace: .global)
            .onChanged { value in
                if !isHoldingVoice {
                    holdStartedAt = Date()
                    isCancelingVoice = false
                    withAnimation(.spring(response: 0.22, dampingFraction: 0.85)) {
                        isHoldingVoice = true
                    }
                    UIImpactFeedbackGenerator(style: .light).impactOccurred()
                }
                let shouldCancel = value.translation.height < -55
                if shouldCancel != isCancelingVoice {
                    isCancelingVoice = shouldCancel
                    if shouldCancel {
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                    }
                }
            }
            .onEnded { _ in
                let elapsed = Date().timeIntervalSince(holdStartedAt ?? Date())
                let canceled = isCancelingVoice
                let captured = speechManager.transcript.trimmingCharacters(in: .whitespacesAndNewlines)

                withAnimation(.easeOut(duration: 0.16)) {
                    isHoldingVoice = false
                    isCancelingVoice = false
                }

                // Quick tap on "说说你的旅行想法…" switches cleanly to keyboard typing!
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

    @ViewBuilder
    private func conditionRow(for chip: IntentChip) -> some View {
        let parsed = parseConditionChip(chip)
        HStack(spacing: 10) {
            Image(systemName: parsed.icon)
                .font(.system(size: 14, weight: .medium))
                .foregroundStyle(inkMuted)
                .frame(width: 18)

            Text(parsed.fieldLabel)
                .font(.system(size: 14, weight: .regular))
                .foregroundStyle(inkMuted)

            Spacer(minLength: 8)

            HStack(spacing: 6) {
                Text(parsed.valueText)
                    .font(.system(size: 15, weight: .bold))
                    .foregroundStyle(inkPrimary)
                    .lineLimit(1)

                if chip.removable {
                    Button {
                        Task { await vm.removeIntentChip(chip) }
                    } label: {
                        Image(systemName: "xmark.circle.fill")
                            .font(.system(size: 14))
                            .foregroundStyle(inkMuted)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func parseConditionChip(_ chip: IntentChip) -> (icon: String, fieldLabel: String, valueText: String) {
        let raw = chip.label
        let parts = raw.split(separator: "：", maxSplits: 1).map(String.init)
        let label = parts.count == 2 ? parts[0] : conditionFieldLabel(for: chip.key)
        let value = parts.count == 2 ? parts[1] : raw
        let icon: String
        switch chip.key.lowercased() {
        case "origin", "from": icon = "mappin.and.ellipse"
        case "mustvisit", "destination", "dest", "cities": icon = "point.topleft.down.curvedto.point.bottomright.up"
        case "travelers", "people": icon = "person.2"
        case "days", "date", "dates": icon = "calendar"
        case "budget": icon = "yensign.circle"
        default: icon = "slider.horizontal.3"
        }
        return (icon, label, value)
    }

    private func conditionFieldLabel(for key: String) -> String {
        switch key.lowercased() {
        case "origin", "from": return "出发城市"
        case "mustvisit", "destination", "dest", "cities": return "目的地"
        case "travelers", "people": return "出行人数"
        case "days", "date", "dates": return "出行时间"
        case "budget": return "预算"
        default: return "偏好"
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
    @State private var query = ""
    let conversations: [ConversationItem]

    private var results: [ConversationItem] {
        let term = query.trimmingCharacters(in: .whitespacesAndNewlines)
        return conversations.filter {
            term.isEmpty || $0.title.localizedCaseInsensitiveContains(term)
                || ($0.routePreview?.localizedCaseInsensitiveContains(term) ?? false)
        }
    }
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
                } else if results.isEmpty {
                    Text(query.isEmpty ? "暂无历史对话" : "未找到对话")
                        .font(AppFont.bodyMd)
                        .foregroundStyle(AppColor.textSecondary)
                } else {
                    ForEach(results) { item in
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
            .searchable(text: $query, prompt: "搜索对话")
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
                return plan.payload.legs.contains { ["HSR", "RAIL"].contains($0.mode.uppercased()) }
            }
            if selectedFilter == "DRIVE" {
                return plan.payload.legs.contains { $0.mode.uppercased() == "DRIVE" }
            }
            if selectedFilter == "TRANSFER" {
                return plan.payload.transferCount > 0 || plan.payload.legs.count > 2
            }
            if selectedFilter == "MULTI_CITY" {
                return plan.payload.recommendedExtraCityCount > 0
            }
            return false
        }
        return matched
    }

    private var visiblePlans: [PlanCandidate] {
        if showAll || filteredPlans.count <= 3 {
            return filteredPlans
        }
        return Array(filteredPlans.prefix(3))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            // 09-results.png Hero Section Title
            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 4) {
                    Image(systemName: "sparkles")
                        .font(.system(size: 12, weight: .semibold))
                        .foregroundStyle(AppColor.onLavenderContainer)
                    Text("轻旅 AI 为你定制")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(AppColor.onLavenderContainer)
                }
                Text("\(plans.count) 种出发的可能")
                    .font(.system(size: 26, weight: .bold))
                    .foregroundStyle(AppColor.textPrimary)

                if let first = plans.first {
                    Text("\(first.payload.totalDays)天\(first.payload.totalNights)晚 · \(first.payload.routeSummary)")
                        .font(.system(size: 14, weight: .regular))
                        .foregroundStyle(AppColor.textSecondary)
                        .lineLimit(1)
                }
            }
            .padding(.top, 2)

            // Subheader: 为你推荐 + 对比方案
            HStack(alignment: .center) {
                Text("为你推荐")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(AppColor.textPrimary)

                Spacer()

                if plans.count >= 2 {
                    Button {
                        onOpenAllPlans(filteredPlans.count >= 2 ? filteredPlans : plans)
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "rectangle.split.2x1")
                                .font(.system(size: 13, weight: .semibold))
                            Text("对比方案")
                                .font(.system(size: 14, weight: .semibold))
                        }
                        .foregroundStyle(AppColor.secondary)
                    }
                    .buttonStyle(.plain)
                }
            }

            // Horizontal Scrollable Capsule Filters (`09-results.png`)
            if plans.count >= 2 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(filters, id: \.code) { item in
                            let active = selectedFilter == item.code
                            Button {
                                selectedFilter = item.code
                                showAll = false
                            } label: {
                                Text(item.code == "ALL" ? "全部 \(plans.count)" : item.label)
                                    .font(.system(size: 13, weight: .semibold))
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .foregroundStyle(active ? .white : AppColor.textPrimary)
                                    .padding(.horizontal, 14)
                                    .frame(minHeight: 44)
                                    .background(active ? AppColor.secondary : Color.white)
                                    .clipShape(Capsule())
                                    .overlay(
                                        Capsule()
                                            .stroke(active ? Color.clear : AppColor.borderSubtle, lineWidth: 1)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 2)
                }
            }

            if visiblePlans.isEmpty {
                ContentUnavailableView {
                    Label("没有匹配的方案", systemImage: "line.3.horizontal.decrease.circle")
                } description: {
                    EmptyView()
                } actions: {
                    Button("查看全部") { selectedFilter = "ALL" }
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

private struct TravelConditionEditSheet: View {
    @Environment(\.dismiss) private var dismiss

    let defaultOrigin: String
    let routeSummary: String
    let onApply: (String) -> Void

    @State private var origin: String = ""
    @State private var destinations: String = ""
    @State private var days: Int = 5
    @State private var travelers: Int = 1
    @State private var budgetText: String = ""

    private let brandDark = AppColor.primary

    var body: some View {
        NavigationStack {
            Form {
                Section("出发与目的地") {
                    TextField("出发城市（如 西安）", text: $origin)
                    TextField("想去城市（多个用空格或顿号隔开）", text: $destinations)
                }

                Section("时间与人数") {
                    Stepper("游玩天数：\(days) 天", value: $days, in: 1...20)
                    Stepper("出行人数：\(travelers) 人", value: $travelers, in: 1...12)
                    TextField("预算上限（元，可选）", text: $budgetText)
                        .keyboardType(.numberPad)
                }

                Section {
                    Button {
                        applyChanges()
                    } label: {
                        Text("更新条件并重新规划")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(.white)
                            .frame(maxWidth: .infinity)
                            .frame(height: 44)
                            .background(brandDark)
                            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    }
                    .listRowInsets(EdgeInsets(top: 6, leading: 12, bottom: 6, trailing: 12))
                    .listRowBackground(Color.clear)
                    .buttonStyle(.plain)
                }
            }
            .navigationTitle("调整出行条件")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .onAppear {
                if origin.isEmpty { origin = defaultOrigin }
                if destinations.isEmpty && !routeSummary.isEmpty {
                    let parts = routeSummary.components(separatedBy: "→").map { $0.trimmingCharacters(in: .whitespaces) }
                    if parts.count >= 2 {
                        origin = parts.first ?? defaultOrigin
                        destinations = parts.dropFirst().joined(separator: "、")
                    }
                }
            }
        }
    }

    private func applyChanges() {
        var clauses: [String] = []
        let cleanOrigin = origin.trimmingCharacters(in: .whitespacesAndNewlines)
        let cleanDest = destinations.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanOrigin.isEmpty { clauses.append("从\(cleanOrigin)出发") }
        if !cleanDest.isEmpty { clauses.append("去\(cleanDest)") }
        clauses.append("玩\(days)天")
        clauses.append("\(travelers)人出行")
        if let budget = Int(budgetText.trimmingCharacters(in: .whitespacesAndNewlines)), budget > 0 {
            clauses.append("预算\(budget)元以内")
        }
        onApply("修改出行条件：" + clauses.joined(separator: "，") + "，请重新规划")
    }
}
