import SwiftUI

public struct AIChatView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    @State private var vm: AIChatViewModel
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
                .onChange(of: vm.messages.count) { _, _ in
                    if let lastId = vm.messages.last?.id {
                        withAnimation(.easeOut(duration: 0.25)) {
                            proxy.scrollTo(lastId, anchor: .bottom)
                        }
                    }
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

    private var bottomInputBar: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                TextField("继续补充要求，比如“加一天去都江堰”…", text: $vm.inputText)
                    .font(AppFont.bodyMd)
                    .foregroundStyle(AppColor.textPrimary)
                    .submitLabel(.send)
                    .onSubmit {
                        let txt = vm.inputText
                        Task { await vm.sendUserText(txt) }
                    }

                Button(action: {
                    let txt = vm.inputText
                    Task { await vm.sendUserText(txt) }
                }) {
                    Image(systemName: "arrow.up")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(.white)
                        .frame(width: 40, height: 40)
                        .background(vm.inputText.trimmingCharacters(in: .whitespaces).isEmpty ? AppColor.textTertiary : AppColor.primary)
                        .clipShape(Circle())
                }
                .buttonStyle(.plain)
                .disabled(vm.isSending || vm.inputText.trimmingCharacters(in: .whitespaces).isEmpty)
            }
            .padding(.leading, 16)
            .padding(.trailing, 6)
            .frame(height: 52)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 12, x: 0, y: 4)
        }
        .padding(.horizontal, AppSpacing.pageMargin)
        .padding(.top, 10)
        .padding(.bottom, 14)
        .background(AppColor.bgPage)
        .overlay(alignment: .top) {
            Divider().background(AppColor.borderSubtle)
        }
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
