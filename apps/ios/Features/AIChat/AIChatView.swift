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
        VStack(spacing: 0) {
            headerBar

            ZStack(alignment: .bottom) {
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
                    .background(AppColor.bgPage)
                    .onTapGesture {
                        isInputFocused = false
                    }
                    .onChange(of: vm.messages.count) { _, _ in
                        if let lastId = vm.messages.last?.id {
                            withAnimation(.easeOut(duration: 0.25)) {
                                proxy.scrollTo(lastId, anchor: .bottom)
                            }
                        }
                    }
                }

                // Floating live speech bubble right above the input bar while holding
                if isHoldingVoice {
                    floatingVoiceBubble
                        .padding(.horizontal, AppSpacing.pageMargin)
                        .padding(.bottom, 12)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }

            bottomInputBar
        }
        .navigationBarBackButtonHidden(true)
        .task {
            if !didBootstrapPrompt, let prompt = initialPrompt, !prompt.isEmpty {
                didBootstrapPrompt = true
                await vm.sendUserText(prompt)
            }
        }
    }

    private var headerBar: some View {
        VStack(spacing: AppSpacing.md) {
            HStack {
                Button(action: { dismiss() }) {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(AppColor.textPrimary)
                        .frame(width: 42, height: 42)
                        .background(Color.white)
                        .clipShape(Circle())
                        .shadow(color: AppColor.textPrimary.opacity(0.06), radius: 6, x: 0, y: 2)
                }
                .buttonStyle(.plain)

                Spacer()

                HStack(spacing: 6) {
                    Image(systemName: "sparkles")
                        .foregroundStyle(AppColor.primary)
                    Text("轻旅规划对话")
                        .font(AppFont.titleLg)
                        .foregroundStyle(AppColor.textPrimary)
                }

                Spacer()

                Button(action: {
                    if !vm.latestPlans.isEmpty {
                        onOpenAllPlans(vm.latestPlans)
                    }
                }) {
                    Image(systemName: "square.grid.2x2")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(vm.latestPlans.isEmpty ? AppColor.textTertiary : AppColor.primary)
                        .frame(width: 42, height: 42)
                        .background(Color.white)
                        .clipShape(Circle())
                        .shadow(color: AppColor.textPrimary.opacity(0.06), radius: 6, x: 0, y: 2)
                }
                .buttonStyle(.plain)
                .disabled(vm.latestPlans.isEmpty)
            }

            // Route summary strip
            HStack {
                HStack(spacing: 6) {
                    Image(systemName: "point.topleft.down.curvedto.point.bottomright.up")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(AppColor.skyBlue)
                    Text(vm.routeHeaderSummary)
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.textPrimary)
                        .lineLimit(1)
                }
                Spacer()
                Text(vm.constraintHeaderSummary)
                    .font(AppFont.labelSm)
                    .foregroundStyle(AppColor.textSecondary)
                    .lineLimit(1)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            .shadow(color: AppColor.textPrimary.opacity(0.05), radius: 8, x: 0, y: 3)
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, AppSpacing.sm)
        .padding(.bottom, AppSpacing.md)
        .background(
            LinearGradient(
                colors: [AppColor.primaryContainer.opacity(0.75), AppColor.bgPage],
                startPoint: .top,
                endPoint: .bottom
            )
        )
    }

    private var floatingVoiceBubble: some View {
        VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 8) {
                Circle()
                    .fill(isCancelingVoice ? AppColor.error : AppColor.mintTeal)
                    .frame(width: 10, height: 10)
                Image(systemName: isCancelingVoice ? "xmark.circle.fill" : "waveform")
                    .font(.system(size: 16, weight: .semibold))
                    .foregroundStyle(isCancelingVoice ? AppColor.error : AppColor.skyBlue)
                Text(isCancelingVoice ? "松开手指，取消语音输入" : "正在聆听 · 松开填入输入框")
                    .font(AppFont.labelMd)
                    .foregroundStyle(isCancelingVoice ? AppColor.error : AppColor.textPrimary)
                Spacer()
                Text("上滑取消")
                    .font(AppFont.labelSm)
                    .foregroundStyle(AppColor.textTertiary)
            }

            Text(speechManager.transcript.isEmpty ? "请说出想去的地方、天数或预算…" : speechManager.transcript)
                .font(AppFont.bodyMd)
                .foregroundStyle(speechManager.transcript.isEmpty ? AppColor.textTertiary : AppColor.textPrimary)
                .frame(maxWidth: .infinity, alignment: .leading)
                .frame(minHeight: 44, alignment: .topLeading)
                .padding(12)
                .background(isCancelingVoice ? AppColor.errorContainer.opacity(0.55) : AppColor.bgSoft)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
        }
        .padding(14)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous)
                .stroke(
                    isCancelingVoice ? AnyShapeStyle(AppColor.error.opacity(0.45)) : AnyShapeStyle(AppColor.aiGradient01),
                    lineWidth: 1.5
                )
        )
        .shadow(color: AppColor.skyBlue.opacity(0.22), radius: 18, x: 0, y: 8)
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
                .padding(.horizontal, 16)
                .padding(.vertical, 12)
                .background(Color.white)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
                .shadow(color: AppColor.textPrimary.opacity(0.05), radius: 8, x: 0, y: 3)

        case .intentSummary(let title, let badge, let chips):
            AppCard {
                VStack(alignment: .leading, spacing: AppSpacing.md) {
                    HStack {
                        Label(title, systemImage: "checkmark.circle.fill")
                            .font(AppFont.labelLg)
                            .foregroundStyle(AppColor.textPrimary)
                        Spacer()
                        AppTag(badge, tone: .success)
                    }

                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 8) {
                            ForEach(chips) { chip in
                                AppTag(chip.label, tone: mapTone(chip.tone))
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
                    HStack(spacing: 6) {
                        ForEach(stages) { st in
                            Text(st.label)
                                .font(AppFont.labelSm)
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
            VStack(alignment: .leading, spacing: AppSpacing.md) {
                HStack {
                    Text(summary)
                        .font(AppFont.bodySm)
                        .foregroundStyle(AppColor.textSecondary)
                    Spacer()
                    if plans.count >= 2 {
                        Button("对比方案") {
                            onOpenAllPlans(plans)
                        }
                        .font(AppFont.labelMd)
                        .foregroundStyle(AppColor.primary)
                    }
                }

                ForEach(plans) { plan in
                    PlanCandidateCardView(
                        plan: plan,
                        onTapDetail: { onOpenPlanDetail(plan) },
                        onRemoveNode: { nodeKey in
                            Task { await vm.removeRecommendedNode(planId: plan.planId, nodeKey: nodeKey) }
                        },
                        onSelectPlan: {
                            Task {
                                let trip = await appState.confirmTrip(from: plan)
                                onPlanConfirmed(trip)
                            }
                        }
                    )
                }
            }

        case .followupSuggestions(let suggestions):
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(spacing: 8) {
                    ForEach(suggestions) { item in
                        Button(action: {
                            Task { await vm.sendUserText(item.prompt) }
                        }) {
                            HStack(spacing: 4) {
                                Image(systemName: "sparkles")
                                    .font(.system(size: 12))
                                Text(item.label)
                                    .font(AppFont.labelMd)
                            }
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
        }
    }

    // MARK: - Doubao-style Input Bar (Tap to Type / Hold to Speak -> populates input box on release)
    private var bottomInputBar: some View {
        HStack(spacing: 8) {
            // Left mode toggle: Voice bar <-> Keyboard
            Button(action: {
                withAnimation(.easeInOut(duration: 0.16)) {
                    isVoiceBarMode.toggle()
                    isInputFocused = !isVoiceBarMode
                }
            }) {
                Image(systemName: isVoiceBarMode ? "keyboard" : "waveform")
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(AppColor.textSecondary)
                    .frame(width: 40, height: 40)
                    .background(AppColor.bgSoft)
                    .clipShape(Circle())
            }
            .buttonStyle(.plain)

            if isVoiceBarMode && vm.inputText.isEmpty {
                // Doubao-style Hold-to-Speak / Tap-to-Type bar
                HStack(spacing: 8) {
                    Image(systemName: isHoldingVoice ? "waveform" : "mic.fill")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(isHoldingVoice ? .white : AppColor.primary)
                    Text(isHoldingVoice ? (isCancelingVoice ? "松开取消" : "正在说话，松开填入…") : "按住说话 · 点击打字")
                        .font(AppFont.labelLg)
                        .foregroundStyle(isHoldingVoice ? .white : AppColor.textPrimary)
                }
                .frame(maxWidth: .infinity)
                .frame(height: 44)
                .background(isHoldingVoice ? AnyShapeStyle(AppColor.aiGradient01) : AnyShapeStyle(AppColor.bgSoft))
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md, style: .continuous))
                .contentShape(Rectangle())
                .gesture(holdToSpeakGesture(allowTapToSwitchToText: true))
            } else {
                // Text input field (populated automatically after voice release!)
                TextField("发消息或长按右侧话筒说话…", text: $vm.inputText, axis: .vertical)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1...4)
                    .focused($isInputFocused)
                    .submitLabel(.send)
                    .onSubmit { sendCurrentInput() }
                    .padding(.vertical, 8)
                    .padding(.horizontal, 6)

                if vm.inputText.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty {
                    // Hold-to-speak mic button even in text mode
                    Image(systemName: "mic.fill")
                        .font(.system(size: 17, weight: .semibold))
                        .foregroundStyle(isHoldingVoice ? .white : AppColor.primary)
                        .frame(width: 40, height: 40)
                        .background(isHoldingVoice ? AnyShapeStyle(AppColor.aiGradient01) : AnyShapeStyle(AppColor.primaryContainer))
                        .clipShape(Circle())
                        .contentShape(Circle())
                        .gesture(holdToSpeakGesture(allowTapToSwitchToText: false))
                } else {
                    Button(action: sendCurrentInput) {
                        Image(systemName: "arrow.up")
                            .font(.system(size: 16, weight: .bold))
                            .foregroundStyle(.white)
                            .frame(width: 40, height: 40)
                            .background(AppColor.primary)
                            .clipShape(Circle())
                    }
                    .buttonStyle(.plain)
                    .disabled(vm.isSending)
                }
            }
        }
        .padding(.horizontal, 10)
        .padding(.vertical, 8)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: AppRadius.xl, style: .continuous))
        .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 12, x: 0, y: 4)
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, 8)
        .padding(.bottom, 12)
        .background(AppColor.bgPage)
        .overlay(alignment: .top) {
            Divider().background(AppColor.borderSubtle)
        }
    }

    private func holdToSpeakGesture(allowTapToSwitchToText: Bool) -> some Gesture {
        DragGesture(minimumDistance: 0)
            .onChanged { value in
                if !isHoldingVoice {
                    holdStartedAt = Date()
                    isCancelingVoice = false
                    withAnimation(.spring(response: 0.24, dampingFraction: 0.85)) {
                        isHoldingVoice = true
                    }
                    speechManager.startListening()
                }
                let shouldCancel = value.translation.height < -60
                if shouldCancel != isCancelingVoice {
                    withAnimation(.easeInOut(duration: 0.15)) {
                        isCancelingVoice = shouldCancel
                    }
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
