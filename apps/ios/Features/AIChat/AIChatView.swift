import SwiftUI

public struct AIChatView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var vm: AIChatViewModel
    @State private var speechManager = SpeechCaptureManager()
    @AppStorage("qinglv_chat_voice_bar_mode") private var isVoiceBarMode = true // Remember user's last input mode (voice vs keyboard)
    @State private var isHoldingVoice = false
    @State private var isCancelingVoice = false
    @State private var holdStartedAt: Date?
    @FocusState private var isInputFocused: Bool

    let initialPrompt: String?
    let isRootTab: Bool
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
        isRootTab: Bool = false,
        onOpenPlanDetail: @escaping (PlanCandidate) -> Void,
        onOpenAllPlans: @escaping ([PlanCandidate]) -> Void,
        onPlanConfirmed: @escaping (TripDetail) -> Void
    ) {
        self._vm = State(initialValue: AIChatViewModel(appState: appState))
        self.initialPrompt = initialPrompt
        self.isRootTab = isRootTab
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
            AppAmbientBackground()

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

                        // Live AI thinking / workflow status card (hides once first streaming text token arrives)
                        if vm.isSending && vm.streamingMessageId == nil {
                            AiThinkingStatusView(statusText: vm.streamingStatusText)
                                .id("ai_thinking_indicator")
                        }
                    }
                    .padding(.horizontal, 16)
                    .padding(.vertical, 16)
                }
                .background(Color.clear)
                .onAppear {
                    Task { await vm.resumeIfGenerating() }
                }
                .scrollDismissesKeyboard(.interactively)
                .onChange(of: vm.messages.last?.content.count ?? 0) { _, _ in
                    if vm.streamingMessageId != nil, let lastId = vm.messages.last?.id {
                        proxy.scrollTo(lastId, anchor: .bottom)
                    }
                }
                .onChange(of: vm.messages.last?.id) { _, _ in
                    if let last = vm.messages.last {
                        let hasPlans = last.blocks.contains {
                            if case .planCandidateList = $0.content { return true }
                            return false
                        }
                        withAnimation(.easeOut(duration: 0.25)) {
                            proxy.scrollTo(last.id, anchor: hasPlans ? .top : .bottom)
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
                    .background(AppColor.surfaceCard)
                    .clipShape(Capsule())
                    .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 3)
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
        .onAppear {
            speechManager.prewarm()
        }
        .task(id: isHoldingVoice) {
            guard isHoldingVoice, !speechManager.isAuthorizedForInstantStart else { return }
            // Only when mic/speech permission hasn't been granted yet: wait briefly so a quick tap opens keyboard without a permission popup.
            do { try await Task.sleep(for: .milliseconds(180)) } catch { return }
            guard isHoldingVoice, !Task.isCancelled else { return }
            speechManager.startListening()
        }
        .onDisappear {
            if isHoldingVoice {
                isHoldingVoice = false
                isCancelingVoice = false
            }
            speechManager.releaseAudioSession()
        }
        .toolbar(.hidden, for: .navigationBar)
        .task {
            if !didBootstrapPrompt, let prompt = initialPrompt, !prompt.isEmpty {
                didBootstrapPrompt = true
                await vm.sendUserText(prompt)
            } else if isRootTab, let pending = appState.pendingChatPrompt, !pending.isEmpty {
                appState.pendingChatPrompt = nil
                await vm.sendUserText(pending)
            }
        }
        .onChange(of: appState.pendingChatPrompt) { _, newPrompt in
            guard isRootTab, let prompt = newPrompt, !prompt.isEmpty else { return }
            appState.pendingChatPrompt = nil
            Task { await vm.sendUserText(prompt) }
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
            Button("仅保存为待出发") {
                if let plan = pendingConflictPlan {
                    pendingConflictPlan = nil
                    Task {
                        let trip = await appState.confirmTrip(from: plan, replaceActiveTrip: false)
                        onPlanConfirmed(trip)
                    }
                }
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
            Text(conflictAlertMessage ?? "当前已有进行中的行程，可先保存为待出发，或切换为新行程（原行程将暂停保留）。")
        }
    }

    private var welcomeCanvas: some View {
        VStack(spacing: AppSpacing.xl) {
            VStack(spacing: AppSpacing.md) {
                ZStack {
                    Circle()
                        .fill(AppColor.lavenderContainer.opacity(0.65))
                        .frame(width: 92, height: 92)
                        .blur(radius: 16)
                    Image(systemName: "sparkle")
                        .font(.system(size: 56, weight: .regular))
                        .foregroundStyle(
                            LinearGradient(
                                colors: [Color(hex: 0x8B5CF6), Color(hex: 0x3B82F6)],
                                startPoint: .topLeading,
                                endPoint: .bottomTrailing
                            )
                        )
                }
                .padding(.top, 24)

                Text("这次，想怎么出发？")
                    .font(AppFont.hero)
                    .foregroundStyle(inkPrimary)
            }
            .frame(maxWidth: .infinity)
            .padding(.bottom, 6)

            VStack(spacing: AppSpacing.md) {
                invitation("tram.fill", "坐高铁去哪里玩五天？", AppColor.primary, AppColor.primaryContainer)
                invitation("mappin.and.ellipse", appState.currentCity.isEmpty ? "周末去周边走走" : "周末从\(appState.currentCity)出发去重庆", AppColor.secondary, AppColor.secondaryContainer)
                invitation("camera.fill", "想去成都看大熊猫", AppColor.onLavenderContainer, AppColor.lavenderContainer)
                invitation("wallet.pass.fill", "预算 1500 元，想出去走走", AppColor.orange, AppColor.orangeContainer)
            }
        }
        .foregroundStyle(inkPrimary)
    }

    private func invitation(_ symbol: String, _ prompt: String, _ color: Color, _ bg: Color) -> some View {
        Button { Task { await vm.sendUserText(prompt) } } label: {
            HStack(spacing: AppSpacing.md) {
                Image(systemName: symbol)
                    .font(AppFont.cardTitle)
                    .foregroundStyle(color)
                    .frame(width: 40, height: 40)
                    .background(bg, in: Circle())
                Text(prompt)
                    .font(AppFont.bodyLg)
                    .foregroundStyle(inkPrimary)
                    .multilineTextAlignment(.leading)
                Spacer(minLength: 0)
                Image(systemName: "chevron.right")
                    .font(AppFont.labelSm)
                    .foregroundStyle(AppColor.textTertiary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 13)
            .background(AppColor.surfaceCard, in: RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 4)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private var headerBar: some View {
        AppPageHeader(
            title: "轻旅 AI",
            subtitle: appState.currentCity.isEmpty ? nil : "出发地 · \(appState.currentCity)",
            showSparkle: true,
            onBack: isRootTab ? nil : { dismiss() }
        ) {
            HStack(spacing: 8) {
                AppCircleIconButton(systemName: "clock.arrow.circlepath", size: 40) {
                    showHistorySheet = true
                    Task { await vm.loadHistoryList() }
                }
                .accessibilityLabel("历史对话")

                AppCircleIconButton(systemName: "plus", size: 40) {
                    vm.startNewConversation()
                }
                .accessibilityLabel("新会话")
            }
        }
    }

    @ViewBuilder
    private func messageRow(_ msg: AgentMessageItem) -> some View {
        if msg.role == "USER" {
            HStack(alignment: .top, spacing: 10) {
                Spacer(minLength: 38)
                Text(cleanUserMessageDisplay(msg.content))
                    .font(AppFont.bodyMd)
                    .foregroundStyle(inkPrimary)
                    .lineSpacing(4)
                    .padding(.horizontal, 16)
                    .padding(.vertical, 12)
                    .background(AppColor.userBubble)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))

                Image(systemName: "person.fill")
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.primary)
                    .frame(width: 32, height: 32)
                    .background(AppColor.userBubble)
                    .clipShape(Circle())
            }
        } else {
            let isLatestAssistant = vm.messages.last?.id == msg.id
            let hasErrorBlock = msg.blocks.contains { block in
                if case .errorStatus = block.content { return true }
                return false
            }
            let hasFullWidthCanvasCard = msg.blocks.contains { block in
                switch block.content {
                case .planCandidateList, .regionRecommendList: return true
                default: return false
                }
            }
            VStack(alignment: .leading, spacing: 10) {
                ForEach(Array(msg.blocks.enumerated()), id: \.element.id) { idx, block in
                    let prevBlock = idx > 0 ? msg.blocks[idx - 1] : nil
                    renderBlock(block, previousBlock: prevBlock, hasFullWidthCanvas: hasFullWidthCanvasCard)
                }

                if isLatestAssistant && !hasErrorBlock && vm.canRetryLastTurn {
                    Button {
                        Task { await vm.retryLastTurn() }
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: "arrow.clockwise")
                                .font(AppFont.captionBold)
                            Text("重新生成")
                                .font(AppFont.labelSm)
                        }
                        .foregroundStyle(inkMuted)
                        .padding(.horizontal, 12)
                        .frame(minHeight: 34)
                        .background(AppColor.surfaceCard)
                        .clipShape(Capsule())
                        .shadow(color: AppColor.shadowCard, radius: 6, x: 0, y: 2)
                    }
                    .buttonStyle(.plain)
                    .padding(.leading, hasFullWidthCanvasCard ? 0 : 42)
                }
            }
        }
    }

    @ViewBuilder
    private func markdownTextView(_ raw: String) -> some View {
        let normalized = raw
            .replacingOccurrences(of: "\r\n", with: "\n")
            .replacingOccurrences(of: "\n- ", with: "\n• ")
        if let attr = try? AttributedString(
            markdown: normalized,
            options: AttributedString.MarkdownParsingOptions(interpretedSyntax: .inlineOnlyPreservingWhitespace)
        ) {
            Text(attr)
        } else {
            Text(normalized.replacingOccurrences(of: "**", with: ""))
        }
    }

    private func cleanUserMessageDisplay(_ raw: String) -> String {
        guard raw.contains("[") && raw.contains("]") else { return raw }
        var result = raw
        if let regex = try? NSRegularExpression(pattern: "\\[([^\\]]+)\\]") {
            let ns = result as NSString
            let matches = regex.matches(in: result, range: NSRange(location: 0, length: ns.length))
            for match in matches.reversed() {
                if match.numberOfRanges >= 2 {
                    let inner = ns.substring(with: match.range(at: 1))
                    let joined = inner
                        .split(whereSeparator: { $0 == "," || $0 == "，" })
                        .map { $0.replacingOccurrences(of: "\"", with: "").replacingOccurrences(of: "'", with: "").trimmingCharacters(in: .whitespacesAndNewlines) }
                        .filter { !$0.isEmpty }
                        .joined(separator: "、")
                    result = (result as NSString).replacingCharacters(in: match.range, with: joined)
                }
            }
        }
        return result.replacingOccurrences(of: "我想去：", with: "我想去 ")
    }

    @ViewBuilder
    private func renderBlock(_ block: AgentBlockItem, previousBlock: AgentBlockItem? = nil, hasFullWidthCanvas: Bool = false) -> some View {
        switch block.content {
        case .text(let text):
            HStack(alignment: .top, spacing: 10) {
                Image(systemName: "sparkle")
                    .font(AppFont.labelMd)
                    .foregroundStyle(AppColor.onLavenderContainer)
                    .frame(width: 32, height: 32)
                    .background(AppColor.lavenderContainer)
                    .clipShape(Circle())

                RichMarkdownView(text, isStreaming: vm.streamingMessageId != nil && vm.messages.last?.blocks.contains(where: { $0.id == block.id }) == true)
                    .textSelection(.enabled)
                    .padding(.horizontal, 15)
                    .padding(.top, 12)
                    .padding(.bottom, 16)
                    .fixedSize(horizontal: false, vertical: true)
                    .background(AppColor.surfaceCard)
                    .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
                    .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 4)

                Spacer(minLength: 32)
            }

        case .intentSummary(let title, let badge, let chips):
            let primaryLine = chips.first(where: { $0.key.contains("route") || $0.key.contains("city") || $0.label.contains("→") })?.label
                ?? (vm.routeHeaderSummary.isEmpty ? (title.isEmpty ? "行程条件" : title) : vm.routeHeaderSummary)
            let secondaryParts = chips.filter { !($0.key.contains("route") || $0.key.contains("city") || $0.label.contains("→")) }.map(\.label)
            let secondaryLine = secondaryParts.isEmpty ? badge : secondaryParts.joined(separator: " · ")

            // Compact Canvas-Lane condition bar (aligned cleanly with full-width decision cards)
            HStack(spacing: 10) {
                Image(systemName: "suitcase.fill")
                    .font(.system(size: 13, weight: .semibold))
                    .foregroundStyle(AppColor.primary)
                    .frame(width: 28, height: 28)
                    .background(AppColor.primaryContainer)
                    .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))

                VStack(alignment: .leading, spacing: 1) {
                    Text(primaryLine)
                        .font(AppFont.labelMd)
                        .foregroundStyle(inkPrimary)
                        .lineLimit(1)
                    if !secondaryLine.isEmpty {
                        Text(secondaryLine)
                            .font(AppFont.micro)
                            .foregroundStyle(inkMuted)
                            .lineLimit(1)
                    }
                }

                Spacer(minLength: 4)

                Button {
                    showConditionEditSheet = true
                } label: {
                    HStack(spacing: 3) {
                        Image(systemName: "slider.horizontal.3")
                            .font(.system(size: 11, weight: .semibold))
                        Text("调整")
                            .font(AppFont.captionBold)
                    }
                    .foregroundStyle(AppColor.primary)
                    .padding(.horizontal, 9)
                    .padding(.vertical, 5)
                    .background(AppColor.primaryContainer)
                    .clipShape(Capsule())
                }
                .buttonStyle(.plain)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
            .shadow(color: AppColor.shadowCard, radius: 6, x: 0, y: 2)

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
            .padding(.leading, 42)
            .padding(.trailing, 16)

        case .datePicker(let field, let title, let subtitle, _, let presets):
            DatePickerWidget(
                field: field,
                title: title,
                subtitle: subtitle,
                presets: presets
            ) { payload, display in
                Task { await vm.submitWidgetResponse(payload, displayText: display) }
            }
            .padding(.leading, 42)
            .padding(.trailing, 16)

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
                    if let existing = appState.confirmedTrip(for: plan) {
                        onPlanConfirmed(existing)
                        return
                    }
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

        case .regionRecommendList(let region, let days, let origin, let combos):
            RouteChoiceCardView(
                region: region,
                days: days,
                origin: origin ?? (appState.currentCity.isEmpty ? nil : appState.currentCity),
                combos: combos
            ) { combo, editedCities in
                let finalCities = editedCities.isEmpty ? combo.cities : editedCities
                let payload: [String: Any] = [
                    "field": "mustVisit",
                    "values": finalCities,
                    "days": combo.days,
                    "replace": true
                ]
                Task {
                    await vm.submitWidgetResponse(
                        payload,
                        displayText: finalCities.joined(separator: " → ")
                    )
                }
            }

        case .followupSuggestions(let suggestions):
            let alignFullWidth: Bool = {
                if hasFullWidthCanvas { return true }
                if let prev = previousBlock {
                    switch prev.content {
                    case .planCandidateList, .regionRecommendList: return true
                    default: return false
                    }
                }
                return false
            }()
            followupSuggestionsView(suggestions)
                .padding(.leading, alignFullWidth ? 0 : 42)
                .padding(.trailing, alignFullWidth ? 0 : 16)

        case .errorStatus(let icon, let title, let subtitle, let canRetry):
            AiErrorStatusCard(icon: icon, title: title, subtitle: subtitle, canRetry: canRetry) {
                Task { await vm.retryLastTurn() }
            }
            .padding(.leading, 42)
            .padding(.trailing, 16)
        }
    }

    private func followupSuggestionsView(_ suggestions: [FollowupSuggestion]) -> some View {
        FlowLayout(spacing: 8, lineSpacing: 8) {
            ForEach(suggestions) { item in
                Button(action: {
                    Task { await vm.sendUserText(item.prompt) }
                }) {
                    HStack(spacing: 5) {
                        Image(systemName: "sparkle")
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.softLavender)
                        Text(item.label)
                            .font(AppFont.labelMd)
                            .foregroundStyle(AppColor.primary)
                            .lineLimit(1)
                    }
                    .fixedSize(horizontal: true, vertical: false)
                    .padding(.horizontal, 14)
                    .frame(minHeight: 38)
                    .background(AppColor.surfaceCard)
                    .clipShape(Capsule())
                    .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 3)
                }
                .buttonStyle(.plain)
            }
        }
    }

    // MARK: - Composer
    // Default: one clean pill (Tap to type / Press-and-hold directly for voice, zero left toggle clutter).
    // Doubao-style generous rounded-rectangle composer (height 58pt, cornerRadius 18pt).
    // Voice mode (default): centered "按住说话" with no right-side voice icon; quick tap enters text mode, press-and-hold speaks.
    // Text mode: vertically centered TextField with right-side voice-switch toggle (or send button when text is non-empty).
    private var bottomInputBar: some View {
        let boxShape = RoundedRectangle(cornerRadius: 18, style: .continuous)
        return Group {
            if vm.isSending {
                HStack(spacing: 12) {
                    Text(vm.streamingStatusText)
                        .font(AppFont.bodyMd.weight(.medium))
                        .foregroundStyle(inkMuted)
                        .lineLimit(1)

                    Spacer(minLength: 0)

                    Button {
                        UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                        Task { await vm.stopGeneration() }
                    } label: {
                        ZStack {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .fill(AppColor.error)
                                .frame(width: 38, height: 38)
                            Image(systemName: "stop.fill")
                                .font(.system(size: 13, weight: .bold))
                                .foregroundStyle(.white)
                        }
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("停止生成")
                }
                .padding(.leading, 18)
                .padding(.trailing, 10)
                .frame(height: 58)
                .background(AppColor.surfaceCard)
                .clipShape(boxShape)
                .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 4)
            } else if isVoiceBarMode && vm.inputText.isEmpty && !isInputFocused {
                HStack(spacing: 8) {
                    Spacer(minLength: 0)
                    if isHoldingVoice {
                        Image(systemName: isCancelingVoice ? "xmark" : "waveform")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(.white)
                    }
                    Text(isHoldingVoice ? (isCancelingVoice ? "取消" : "聆听中") : "按住说话")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(isHoldingVoice ? .white : inkPrimary)
                        .lineLimit(1)
                    Spacer(minLength: 0)
                }
                .padding(.horizontal, 18)
                .frame(height: 58)
                .background(
                    isHoldingVoice
                        ? (isCancelingVoice ? AnyShapeStyle(AppColor.error) : AnyShapeStyle(AppColor.aiGradient01))
                        : AnyShapeStyle(AppColor.surfaceCard)
                )
                .clipShape(boxShape)
                .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 4)
                .overlay {
                    InstantHoldToSpeakTouchView(
                        onPressDown: {
                            handleVoicePressDown()
                        },
                        onCancelStateChanged: { shouldCancel in
                            if shouldCancel != isCancelingVoice {
                                isCancelingVoice = shouldCancel
                                if shouldCancel {
                                    UIImpactFeedbackGenerator(style: .medium).impactOccurred()
                                }
                            }
                        },
                        onRelease: {
                            handleVoiceRelease(allowTapToSwitchToText: true)
                        }
                    )
                }
                .accessibilityElement(children: .ignore)
                .accessibilityLabel("按住说话")
                .accessibilityAddTraits(.isButton)
                .accessibilityAction {
                    isVoiceBarMode = false
                    isInputFocused = true
                }
            } else {
                HStack(alignment: .center, spacing: 10) {
                    TextField("说说你的旅行想法…", text: $vm.inputText, axis: .vertical)
                        .font(AppFont.bodyMd)
                        .foregroundStyle(inkPrimary)
                        .lineLimit(1...4)
                        .focused($isInputFocused)
                        .submitLabel(.send)
                        .onSubmit { sendCurrentInput() }
                        .frame(minHeight: 42, alignment: .center)
                        .padding(.leading, 16)

                    if vm.inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                        Button {
                            withAnimation(.easeInOut(duration: 0.16)) {
                                isInputFocused = false
                                isVoiceBarMode = true
                            }
                        } label: {
                            Image(systemName: "waveform")
                                .font(.system(size: 18, weight: .semibold))
                                .foregroundStyle(brandDark)
                                .frame(width: 40, height: 40)
                                .background(AppColor.primaryContainer)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("语音输入")
                    } else {
                        Button(action: sendCurrentInput) {
                            Image(systemName: "arrow.up")
                                .font(AppFont.cardTitle)
                                .foregroundStyle(.white)
                                .frame(width: 40, height: 40)
                                .background(AppColor.primaryGradient)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .shadow(color: AppColor.shadowPrimary, radius: 6, x: 0, y: 2)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("发送")
                        .disabled(vm.isSending)
                    }
                }
                .padding(.vertical, 8)
                .padding(.trailing, 10)
                .frame(minHeight: 58)
                .background(AppColor.surfaceCard)
                .clipShape(boxShape)
                .shadow(color: AppColor.shadowCard, radius: 12, x: 0, y: 4)
            }
        }
        .padding(.horizontal, 16)
        .padding(.top, 4)
        .padding(.bottom, 4)
    }

    private func handleVoicePressDown() {
        guard !isHoldingVoice else { return }
        holdStartedAt = Date()
        isCancelingVoice = false
        withAnimation(.easeOut(duration: 0.12)) {
            isHoldingVoice = true
        }
        UIImpactFeedbackGenerator(style: .light).impactOccurred()
        // 0ms instant audio capture on touchesBegan when permissions are already granted!
        if speechManager.isAuthorizedForInstantStart {
            speechManager.startListening()
        }
    }

    private func handleVoiceRelease(allowTapToSwitchToText: Bool) {
        let elapsed = Date().timeIntervalSince(holdStartedAt ?? Date())
        let canceled = isCancelingVoice
        let captured = speechManager.transcript.trimmingCharacters(in: .whitespacesAndNewlines)

        withAnimation(.easeOut(duration: 0.14)) {
            isHoldingVoice = false
            isCancelingVoice = false
        }

        // Quick tap on "按住说话" switches cleanly to keyboard typing!
        if allowTapToSwitchToText && elapsed < 0.22 && !canceled {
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
            // Preserve user's voice mode preference: preview bar shows while inputText is non-empty,
            // and automatically returns to voice bar once the message is sent!
        }
        speechManager.cancel()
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
        ("MIXED_MODAL", "多种交通"),
        ("ULTRA_BUDGET", "省预算"),
        ("FLIGHT", "飞机"),
        ("HSR", "高铁"),
        ("RAIL", "铁路"),
        ("TRAIN", "火车"),
        ("BUS", "大巴"),
        ("INTERCITY", "城际/地铁"),
        ("OVERNIGHT_SLEEPER", "火车卧铺"),
        ("DRIVE", "自驾"),
        ("CHARTER", "包车/拼车"),
        ("FERRY", "轮渡"),
        ("TRANSFER", "中转"),
        ("MULTI_CITY", "顺路多玩")
    ]

    private func matches(_ plan: PlanCandidate, filter: String) -> Bool {
        if filter == "ALL" || plan.payload.filterTags?.contains(filter) == true { return true }
        let modes = Set(plan.payload.legs.map { $0.mode.uppercased() })
        switch filter {
        case "MIXED_MODAL": return modes.count > 1
        case "BUS": return !modes.isDisjoint(with: ["BUS", "COACH"])
        case "TRAIN": return !modes.isDisjoint(with: ["TRAIN", "SLEEPER"])
        case "DRIVE": return !modes.isDisjoint(with: ["DRIVE", "CAR"])
        case "CHARTER": return !modes.isDisjoint(with: ["CHARTER", "CARPOOL"])
        case "FERRY": return !modes.isDisjoint(with: ["FERRY", "SHIP", "CRUISE"])
        case "INTERCITY": return !modes.isDisjoint(with: ["INTERCITY", "METRO", "SUBWAY"])
        case "HSR", "FLIGHT", "RAIL": return modes.contains(filter)
        case "TRANSFER": return plan.payload.transferCount > 0
        case "MULTI_CITY": return plan.payload.recommendedExtraCityCount > 0
        default: return false
        }
    }

    private var availableFilters: [(code: String, label: String)] {
        filters.filter { item in
            item.code == selectedFilter || plans.contains { matches($0, filter: item.code) }
        }
    }

    private var filteredPlans: [PlanCandidate] {
        plans.filter { matches($0, filter: selectedFilter) }
    }

    private var visiblePlans: [PlanCandidate] {
        if showAll || filteredPlans.count <= 1 {
            return filteredPlans
        }
        return Array(filteredPlans.prefix(1))
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack(spacing: AppSpacing.sm) {
                Image(systemName: "sparkle")
                    .font(AppFont.labelLg)
                    .foregroundStyle(AppColor.onLavenderContainer)
                    .frame(width: 28, height: 28)
                    .background(AppColor.lavenderContainer)
                    .clipShape(Circle())
                Text("为你推荐")
                    .font(AppFont.sectionTitle)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer(minLength: 0)
                if plans.count >= 2 {
                    Button {
                        onOpenAllPlans(filteredPlans.count >= 2 ? filteredPlans : plans)
                    } label: {
                        HStack(spacing: 4) {
                            Text("对比 \(plans.count) 套方案")
                                .font(AppFont.labelMd)
                            Image(systemName: "chevron.right")
                                .font(AppFont.micro)
                        }
                        .foregroundStyle(AppColor.primary)
                    }
                    .buttonStyle(.plain)
                }
            }

            if showAll && plans.count >= 2 && availableFilters.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(availableFilters, id: \.code) { item in
                            AppFilterPill(
                                item.code == "ALL" ? "全部 \(plans.count)" : item.label,
                                isSelected: selectedFilter == item.code
                            ) {
                                selectedFilter = item.code
                            }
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
            if !visiblePlans.isEmpty {
                GroupedPlanCandidateList(
                    allPlans: plans,
                    visiblePlans: visiblePlans,
                    onTapDetail: { onOpenPlanDetail($0) },
                    onRemoveNode: { planId, nodeKey in onRemoveNode(planId, nodeKey) },
                    onAdjustPlan: { globalIndex, plan in onAdjustPlan(globalIndex, plan) },
                    onSelectPlan: { onSelectPlan($0) }
                )
            }

            if filteredPlans.count > 1 {
                Button {
                    withAnimation(.spring(response: 0.3, dampingFraction: 0.85)) {
                        showAll.toggle()
                    }
                } label: {
                    HStack(spacing: 6) {
                        Text(showAll ? "收起其他方案" : "展开其他 \(filteredPlans.count - 1) 套方案")
                            .font(AppFont.labelMd)
                        Image(systemName: showAll ? "chevron.up" : "chevron.down")
                            .font(AppFont.captionBold)
                    }
                    .foregroundStyle(AppColor.onPrimaryContainer)
                    .padding(.horizontal, 24)
                    .frame(height: 40)
                    .background(AppColor.surfaceCard)
                    .clipShape(Capsule())
                    .shadow(color: AppColor.shadowCard, radius: 10, x: 0, y: 3)
                }
                .frame(maxWidth: .infinity)
                .buttonStyle(.plain)
            }
        }
    }
}

private struct TravelConditionEditSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(AppState.self) private var appState

    let defaultOrigin: String
    let routeSummary: String
    let onApply: (String) -> Void

    @State private var origin: String = ""
    @State private var selectedDestinations: [String] = []
    @State private var startDate: Date = Calendar.current.date(byAdding: .day, value: 1, to: Date()) ?? Date()
    @State private var days: Int = 5
    @State private var travelers: Int = 1
    @State private var budgetText: String = ""
    @State private var showOriginPicker = false
    @State private var showDestinationPicker = false

    private var destinationDisplay: String {
        selectedDestinations.isEmpty ? "选择目的地" : selectedDestinations.joined(separator: "、")
    }

    var body: some View {
        VStack(spacing: 0) {
            ZStack {
                Text("调整出行条件")
                    .font(AppFont.navTitle)
                    .foregroundStyle(AppColor.textPrimary)
                HStack {
                    Spacer()
                    Button { dismiss() } label: {
                        Image(systemName: "xmark")
                            .font(AppFont.cardTitle)
                            .foregroundStyle(AppColor.textSecondary)
                            .frame(width: 36, height: 36)
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, AppSpacing.lg)
            .padding(.top, AppSpacing.lg)
            .padding(.bottom, AppSpacing.md)

            VStack(spacing: 0) {
                conditionPickerRow(
                    icon: "mappin.and.ellipse",
                    title: "出发地",
                    value: origin.isEmpty ? "选择出发地" : origin,
                    isPlaceholder: origin.isEmpty
                ) {
                    showOriginPicker = true
                }
                Divider().padding(.leading, 48)
                conditionPickerRow(
                    icon: "point.topleft.down.curvedto.point.bottomright.up",
                    title: "目的地",
                    value: destinationDisplay,
                    isPlaceholder: selectedDestinations.isEmpty
                ) {
                    showDestinationPicker = true
                }
                Divider().padding(.leading, 48)
                HStack(spacing: 12) {
                    Image(systemName: "calendar.badge.clock")
                        .font(AppFont.cardTitle)
                        .foregroundStyle(AppColor.secondary)
                        .frame(width: 24)
                    Text("出发日期")
                        .font(AppFont.bodyLg)
                        .foregroundStyle(AppColor.textPrimary)
                    Spacer()
                    DatePicker("", selection: $startDate, in: Date()..., displayedComponents: .date)
                        .labelsHidden()
                        .datePickerStyle(.compact)
                        .tint(AppColor.primary)
                }
                .frame(height: 54)
                Divider().padding(.leading, 48)
                conditionStepperRow(icon: "calendar", title: "旅行天数", value: $days, range: 1...20, unit: "天")
                Divider().padding(.leading, 48)
                conditionStepperRow(icon: "person", title: "出行人数", value: $travelers, range: 1...12, unit: "人")
                Divider().padding(.leading, 48)
                conditionTextRow(icon: "wallet.pass", title: "预算上限", placeholder: "不限（元）", text: $budgetText, numeric: true)
            }
            .padding(.horizontal, AppSpacing.lg)

            Spacer(minLength: AppSpacing.lg)

            AppButton("更新条件并重新规划", variant: .primary, fullWidth: true) {
                applyChanges()
            }
            .padding(.horizontal, AppSpacing.lg)
            .padding(.bottom, AppSpacing.lg)
        }
        .background(AppColor.surfaceCard)
        .onAppear {
            if origin.isEmpty { origin = defaultOrigin }
            if selectedDestinations.isEmpty && !routeSummary.isEmpty {
                let parts = routeSummary.components(separatedBy: "→").map { $0.trimmingCharacters(in: .whitespaces) }.filter { !$0.isEmpty }
                if parts.count >= 2 {
                    origin = parts.first ?? defaultOrigin
                    let dests = Array(parts.dropFirst()).filter { $0 != origin }
                    selectedDestinations = Array(NSOrderedSet(array: dests)) as? [String] ?? dests
                }
            }
        }
        .sheet(isPresented: $showOriginPicker) {
            ConditionCityPickerSheet(
                title: "选择出发地",
                multiSelect: false,
                initialSelected: origin.isEmpty ? [] : [origin]
            ) { picked in
                if let first = picked.first {
                    origin = first
                }
            }
            .environment(appState)
            .presentationDetents([.medium, .large])
        }
        .sheet(isPresented: $showDestinationPicker) {
            ConditionCityPickerSheet(
                title: "选择目的地（可多选）",
                multiSelect: true,
                initialSelected: selectedDestinations
            ) { picked in
                selectedDestinations = picked
            }
            .environment(appState)
            .presentationDetents([.medium, .large])
        }
    }

    private func conditionPickerRow(icon: String, title: String, value: String, isPlaceholder: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 12) {
                Image(systemName: icon)
                    .font(AppFont.cardTitle)
                    .foregroundStyle(AppColor.secondary)
                    .frame(width: 24)
                Text(title)
                    .font(AppFont.bodyLg)
                    .foregroundStyle(AppColor.textPrimary)
                Spacer()
                Text(value)
                    .font(AppFont.labelLg)
                    .foregroundStyle(isPlaceholder ? AppColor.textTertiary : AppColor.textPrimary)
                    .lineLimit(1)
                Image(systemName: "chevron.right")
                    .font(AppFont.captionBold)
                    .foregroundStyle(AppColor.textTertiary)
            }
            .frame(height: 54)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    private func conditionTextRow(icon: String, title: String, placeholder: String, text: Binding<String>, numeric: Bool = false) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(AppFont.cardTitle)
                .foregroundStyle(AppColor.secondary)
                .frame(width: 24)
            Text(title)
                .font(AppFont.bodyLg)
                .foregroundStyle(AppColor.textPrimary)
            Spacer()
            TextField(placeholder, text: text)
                .font(AppFont.labelLg)
                .foregroundStyle(AppColor.textPrimary)
                .multilineTextAlignment(.trailing)
                .keyboardType(numeric ? .numberPad : .default)
                .frame(maxWidth: 180)
        }
        .frame(height: 54)
    }

    private func conditionStepperRow(icon: String, title: String, value: Binding<Int>, range: ClosedRange<Int>, unit: String) -> some View {
        HStack(spacing: 12) {
            Image(systemName: icon)
                .font(AppFont.cardTitle)
                .foregroundStyle(AppColor.secondary)
                .frame(width: 24)
            Text(title)
                .font(AppFont.bodyLg)
                .foregroundStyle(AppColor.textPrimary)
            Spacer()
            HStack(spacing: 12) {
                Button {
                    if value.wrappedValue > range.lowerBound { value.wrappedValue -= 1 }
                } label: {
                    Image(systemName: "minus")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .frame(width: 30, height: 30)
                        .background(AppColor.bgSoft)
                        .clipShape(Circle())
                }
                .buttonStyle(.plain)

                Text("\(value.wrappedValue) \(unit)")
                    .font(AppFont.labelLg)
                    .foregroundStyle(AppColor.textPrimary)
                    .frame(minWidth: 44)

                Button {
                    if value.wrappedValue < range.upperBound { value.wrappedValue += 1 }
                } label: {
                    Image(systemName: "plus")
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .frame(width: 30, height: 30)
                        .background(AppColor.bgSoft)
                        .clipShape(Circle())
                }
                .buttonStyle(.plain)
            }
        }
        .frame(height: 54)
    }

    private func applyChanges() {
        let df = DateFormatter()
        df.dateFormat = "yyyy-MM-dd"
        let startStr = df.string(from: startDate)
        let endDate = Calendar.current.date(byAdding: .day, value: max(0, days - 1), to: startDate) ?? startDate
        let endStr = df.string(from: endDate)

        var clauses: [String] = []
        let cleanOrigin = origin.trimmingCharacters(in: .whitespacesAndNewlines)
        if !cleanOrigin.isEmpty { clauses.append("从\(cleanOrigin)出发") }
        if !selectedDestinations.isEmpty { clauses.append("去\(selectedDestinations.joined(separator: "、"))") }
        clauses.append("\(startStr)到\(endStr)玩\(days)天")
        clauses.append("\(travelers)人出行")
        if let budget = Int(budgetText.trimmingCharacters(in: .whitespacesAndNewlines)), budget > 0 {
            clauses.append("预算\(budget)元以内")
        }
        onApply("修改出行条件：" + clauses.joined(separator: "，") + "，请重新规划")
    }
}

/// Live-searchable city selector sheet backed by `/api/v1/places/search` (single or multi-select).
private struct ConditionCityPickerSheet: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(AppState.self) private var appState

    let title: String
    let multiSelect: Bool
    let onConfirm: ([String]) -> Void

    @State private var searchText = ""
    @State private var selectedCities: [String]
    @State private var candidates: [PlaceCandidate] = []
    @State private var isSearching = false

    init(title: String, multiSelect: Bool, initialSelected: [String], onConfirm: @escaping ([String]) -> Void) {
        self.title = title
        self.multiSelect = multiSelect
        self._selectedCities = State(initialValue: initialSelected)
        self.onConfirm = onConfirm
    }

    var body: some View {
        NavigationStack {
            VStack(spacing: 12) {
                HStack(spacing: 8) {
                    Image(systemName: "magnifyingglass")
                        .foregroundStyle(AppColor.textTertiary)
                    TextField("搜索城市或省份", text: $searchText)
                        .font(AppFont.bodyMd)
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
                .frame(height: 44)
                .background(AppColor.bgSoft)
                .clipShape(Capsule())
                .padding(.horizontal, AppSpacing.pageMargin)

                if multiSelect && !selectedCities.isEmpty {
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(selectedCities, id: \.self) { city in
                                Button {
                                    selectedCities.removeAll { $0 == city }
                                } label: {
                                    HStack(spacing: 4) {
                                        Text(city).font(AppFont.labelMd)
                                        Image(systemName: "xmark").font(AppFont.micro)
                                    }
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 12)
                                    .frame(height: 32)
                                    .background(AppColor.primary)
                                    .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, AppSpacing.pageMargin)
                    }
                }

                ScrollView(showsIndicators: false) {
                    if isSearching {
                        ProgressView().padding(.vertical, 24)
                    } else if candidates.isEmpty {
                        Text("未找到匹配城市")
                            .font(AppFont.bodySm)
                            .foregroundStyle(AppColor.textSecondary)
                            .padding(.vertical, 24)
                    } else {
                        LazyVGrid(columns: [GridItem(.adaptive(minimum: 88), spacing: 10)], spacing: 10) {
                            ForEach(candidates) { place in
                                let isSelected = selectedCities.contains(place.name)
                                Button {
                                    if multiSelect {
                                        if isSelected {
                                            selectedCities.removeAll { $0 == place.name }
                                        } else {
                                            selectedCities.append(place.name)
                                        }
                                    } else {
                                        onConfirm([place.name])
                                        dismiss()
                                    }
                                } label: {
                                    Text(place.name)
                                        .font(AppFont.labelMd)
                                        .foregroundStyle(isSelected ? .white : AppColor.textPrimary)
                                        .frame(maxWidth: .infinity)
                                        .frame(minHeight: 42)
                                        .background(isSelected ? AppColor.primary : AppColor.bgSoft)
                                        .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                        .padding(.horizontal, AppSpacing.pageMargin)
                        .padding(.vertical, 4)
                    }
                }

                if multiSelect {
                    AppButton("确认（已选 \(selectedCities.count) 个）", variant: .primary, fullWidth: true, isDisabled: selectedCities.isEmpty) {
                        onConfirm(selectedCities)
                        dismiss()
                    }
                    .padding(.horizontal, AppSpacing.pageMargin)
                    .padding(.bottom, 12)
                }
            }
            .padding(.top, 8)
            .navigationTitle(title)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") { dismiss() }
                }
            }
            .task(id: searchText) {
                let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
                isSearching = true
                do {
                    if !q.isEmpty { try await Task.sleep(for: .milliseconds(220)) }
                    let results = try await appState.apiClient.searchPlaces(query: q)
                    try Task.checkCancellation()
                    candidates = results
                } catch {
                    if !Task.isCancelled { candidates = [] }
                }
                isSearching = false
            }
        }
    }
}

#if canImport(UIKit)
/// Native UIKit touch responder delivering 0ms first-frame `touchesBegan` for hold-to-speak,
/// bypassing SwiftUI `DragGesture` / `ScrollView` / bottom-edge gesture arbitration delays.
private struct InstantHoldToSpeakTouchView: UIViewRepresentable {
    let onPressDown: () -> Void
    let onCancelStateChanged: (Bool) -> Void
    let onRelease: () -> Void

    func makeUIView(context: Context) -> TouchPadView {
        let view = TouchPadView()
        view.backgroundColor = .clear
        view.isMultipleTouchEnabled = false
        view.isExclusiveTouch = true
        view.onPressDown = onPressDown
        view.onCancelStateChanged = onCancelStateChanged
        view.onRelease = onRelease
        return view
    }

    func updateUIView(_ uiView: TouchPadView, context: Context) {
        uiView.onPressDown = onPressDown
        uiView.onCancelStateChanged = onCancelStateChanged
        uiView.onRelease = onRelease
    }

    final class TouchPadView: UIView {
        var onPressDown: (() -> Void)?
        var onCancelStateChanged: ((Bool) -> Void)?
        var onRelease: (() -> Void)?
        private var startY: CGFloat = 0
        private var isTracking = false

        override func touchesBegan(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard let touch = touches.first else { return }
            isTracking = true
            startY = touch.location(in: window).y
            onPressDown?()
        }

        override func touchesMoved(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard isTracking, let touch = touches.first else { return }
            let currentY = touch.location(in: window).y
            onCancelStateChanged?((currentY - startY) < -55)
        }

        override func touchesEnded(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard isTracking else { return }
            isTracking = false
            onRelease?()
        }

        override func touchesCancelled(_ touches: Set<UITouch>, with event: UIEvent?) {
            guard isTracking else { return }
            isTracking = false
            onCancelStateChanged?(true)
            onRelease?()
        }
    }
}
#endif
