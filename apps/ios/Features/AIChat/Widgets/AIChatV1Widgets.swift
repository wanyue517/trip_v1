import SwiftUI

// MARK: - 1. Animated Voice Recording Card (`19-recording.png`)
public struct AnimatedVoiceRecordingCard: View {
    public let transcript: String
    public let isCanceling: Bool

    private let barBaseHeights: [CGFloat] = [
        10, 18, 12, 26, 38, 22, 32, 42, 26, 36, 20, 30, 40, 24, 34, 18, 26, 14, 10
    ]

    public init(transcript: String, isCanceling: Bool) {
        self.transcript = transcript
        self.isCanceling = isCanceling
    }

    public var body: some View {
        VStack(spacing: 10) {
            if !transcript.isEmpty {
                Text(transcript)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(isCanceling ? AppColor.error : AppColor.textPrimary)
                    .lineLimit(2)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 12)
            }

            TimelineView(.animation(minimumInterval: 1.0 / 30.0)) { timeline in
                let t = timeline.date.timeIntervalSinceReferenceDate
                HStack(alignment: .center, spacing: 5) {
                    ForEach(0..<barBaseHeights.count, id: \.self) { i in
                        let wave = sin(t * 6.5 + Double(i) * 0.55) * 0.42 + cos(t * 4.1 - Double(i) * 0.35) * 0.22
                        let scale = max(0.35, min(1.25, 0.85 + wave))
                        let h = isCanceling ? max(8, barBaseHeights[i] * 0.45) : (barBaseHeights[i] * scale)
                        Capsule()
                            .fill(
                                isCanceling
                                    ? AppColor.error.opacity(0.8)
                                    : AppColor.onLavenderContainer.opacity(0.65 + Double(i % 3) * 0.12)
                            )
                            .frame(width: 4, height: h)
                    }
                }
                .frame(height: 46)
            }

            Text(isCanceling ? "取消中" : "我在听")
                .font(AppFont.labelLg)
                .foregroundStyle(isCanceling ? AppColor.error : AppColor.onLavenderContainer)
        }
        .padding(.vertical, 18)
        .padding(.horizontal, 16)
        .frame(maxWidth: .infinity)
        .background(
            LinearGradient(
                colors: isCanceling
                    ? [AppColor.errorContainer, AppColor.errorContainer]
                    : [AppColor.primaryContainer, AppColor.lavenderContainer, AppColor.secondaryContainer],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
        )
        .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
        .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 14, x: 0, y: 4)
    }
}

// MARK: - 2. Unified Live Status Strip (Avatar outside + hug-content bubble, Doubao style)
public struct AiThinkingStatusView: View {
    public let statusText: String

    public init(statusText: String = "思考中…") {
        self.statusText = statusText
    }

    public var body: some View {
        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "sparkle")
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.onLavenderContainer)
                .frame(width: 32, height: 32)
                .background(AppColor.lavenderContainer)
                .clipShape(Circle())

            HStack(spacing: 8) {
                TimelineView(.animation(minimumInterval: 1.0 / 20.0)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    HStack(spacing: 3.5) {
                        ForEach(0..<3, id: \.self) { idx in
                            let phase = sin(t * 5.0 - Double(idx) * 0.9)
                            Circle()
                                .fill(AppColor.onLavenderContainer.opacity(0.4 + 0.55 * max(0, phase)))
                                .frame(width: 6, height: 6)
                                .scaleEffect(0.85 + 0.22 * max(0, phase))
                        }
                    }
                }

                Text(statusText)
                    .font(AppFont.bodyMd.weight(.medium))
                    .foregroundStyle(AppColor.textPrimary)
                    .lineLimit(1)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
            .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 3)

            Spacer(minLength: 32)
        }
    }
}

// MARK: - 3. Unified Live Progress Strip for Multi-Stage Planning Jobs (Avatar outside + compact card)
public struct AiGeneratingWorkflowCard: View {
    public let currentStage: String
    public let message: String
    public let stages: [PlanningStageItem]

    @State private var isExpanded = false

    private var normalizedStages: [PlanningStageItem] {
        if !stages.isEmpty { return stages }
        return [
            PlanningStageItem(code: "PARSE_INTENT", label: "解析需求"),
            PlanningStageItem(code: "VERIFY_PLACES", label: "核实地点"),
            PlanningStageItem(code: "QUERY_TRANSPORT", label: "查询交通"),
            PlanningStageItem(code: "OPTIMIZE_ROUTES", label: "计算顺路方案"),
            PlanningStageItem(code: "BUILD_CANDIDATES", label: "整理推荐卡片")
        ]
    }

    private var activeIndex: Int {
        let list = normalizedStages
        if let exact = list.firstIndex(where: { $0.code == currentStage }) {
            return exact
        }
        switch currentStage {
        case "PARSE_INTENT": return 0
        case "VERIFY_PLACES", "VERIFY_LOCATIONS": return min(1, list.count - 1)
        case "QUERY_TRANSPORT": return min(2, list.count - 1)
        case "OPTIMIZE_ROUTES", "COMPUTE_ROUTES": return min(3, list.count - 1)
        case "BUILD_CANDIDATES", "ESTIMATE_BUDGET", "DONE", "SUCCEEDED": return max(0, list.count - 1)
        default: return 0
        }
    }

    private var activeTitle: String {
        let list = normalizedStages
        guard !list.isEmpty else { return "处理中…" }
        let label = list[activeIndex].label
        if !message.isEmpty && message.count <= 20 {
            return message
        }
        return "正在\(label)…"
    }

    public var body: some View {
        let list = normalizedStages
        let cur = activeIndex

        HStack(alignment: .top, spacing: 10) {
            Image(systemName: "sparkle")
                .font(AppFont.labelMd)
                .foregroundStyle(AppColor.onLavenderContainer)
                .frame(width: 32, height: 32)
                .background(AppColor.lavenderContainer)
                .clipShape(Circle())

            VStack(alignment: .leading, spacing: 10) {
                Button {
                    withAnimation(.easeInOut(duration: 0.2)) {
                        isExpanded.toggle()
                    }
                } label: {
                    HStack(spacing: 8) {
                        ProgressView()
                            .controlSize(.small)
                            .tint(AppColor.onLavenderContainer)

                        Text(activeTitle)
                            .font(AppFont.bodyMd.weight(.medium))
                            .foregroundStyle(AppColor.textPrimary)
                            .lineLimit(1)

                        Spacer(minLength: 4)

                        Text("\(min(cur + 1, list.count))/\(list.count)")
                            .font(AppFont.captionBold)
                            .foregroundStyle(AppColor.onLavenderContainer)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 2)
                            .background(AppColor.lavenderContainer)
                            .clipShape(Capsule())

                        Image(systemName: isExpanded ? "chevron.up" : "chevron.down")
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(AppColor.textTertiary)
                    }
                }
                .buttonStyle(.plain)

                // Sleek segmented progress bar synced to exact backend stage
                HStack(spacing: 4) {
                    ForEach(0..<list.count, id: \.self) { idx in
                        Capsule()
                            .fill(
                                idx < cur
                                    ? AppColor.primary
                                    : (idx == cur ? AppColor.onLavenderContainer : AppColor.bgSoft)
                            )
                            .frame(height: 4)
                    }
                }
                .animation(.easeInOut(duration: 0.25), value: cur)

                if isExpanded {
                    VStack(alignment: .leading, spacing: 8) {
                        ForEach(Array(list.enumerated()), id: \.offset) { idx, item in
                            HStack(spacing: 8) {
                                if idx < cur {
                                    Image(systemName: "checkmark.circle.fill")
                                        .font(.system(size: 14))
                                        .foregroundStyle(AppColor.primary)
                                } else if idx == cur {
                                    ProgressView()
                                        .controlSize(.mini)
                                        .tint(AppColor.onLavenderContainer)
                                        .frame(width: 14, height: 14)
                                } else {
                                    Circle()
                                        .stroke(AppColor.borderSubtle, lineWidth: 1.2)
                                        .frame(width: 13, height: 13)
                                }
                                Text(item.label)
                                    .font(AppFont.bodySm.weight(idx == cur ? .semibold : .regular))
                                    .foregroundStyle(
                                        idx == cur
                                            ? AppColor.onLavenderContainer
                                            : (idx < cur ? AppColor.textPrimary : AppColor.textTertiary)
                                    )
                                Spacer()
                            }
                        }
                    }
                    .padding(.top, 2)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 11)
            .background(AppColor.surfaceCard)
            .clipShape(RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: AppRadius.lg, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
            .shadow(color: AppColor.shadowCard, radius: 8, x: 0, y: 3)

            Spacer(minLength: 32)
        }
    }
}

// MARK: - 4. Route Choice Card (`02-route-choice.png`) with inline stop add/remove
public struct RouteChoiceCardView: View {
    public let region: String
    public let days: Int
    public let origin: String?
    public let combos: [RegionComboOption]
    public let onConfirmCombo: (RegionComboOption, [String]) -> Void

    @State private var selectedId: String?
    @State private var confirmedId: String?
    @State private var editingComboId: String?
    @State private var editedCitiesByCombo: [String: [String]] = [:]
    @State private var searchTargetComboId: String?

    private let brandDark = AppColor.primary
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    public init(
        region: String,
        days: Int,
        origin: String? = nil,
        combos: [RegionComboOption],
        onConfirmCombo: @escaping (RegionComboOption, [String]) -> Void
    ) {
        self.region = region
        self.days = days
        self.origin = origin
        self.combos = combos
        self.onConfirmCombo = onConfirmCombo
        self._selectedId = State(initialValue: combos.first?.id)
    }

    private func currentCities(for combo: RegionComboOption) -> [String] {
        editedCitiesByCombo[combo.id] ?? combo.cities
    }

    private func removeCity(_ city: String, from combo: RegionComboOption) {
        var list = currentCities(for: combo)
        guard list.count > 1 else { return }
        list.removeAll { $0 == city }
        editedCitiesByCombo[combo.id] = list
    }

    private func appendCity(_ city: String, to comboId: String) {
        guard let combo = combos.first(where: { $0.id == comboId }) else { return }
        var list = currentCities(for: combo)
        if !list.contains(city) {
            list.append(city)
            editedCitiesByCombo[comboId] = list
        }
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(region.isEmpty ? "目的地灵感" : region + " · 目的地灵感")
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(inkPrimary)

            VStack(spacing: 10) {
                ForEach(combos) { combo in
                    let isSelected = selectedId == combo.id
                    let isEditing = editingComboId == combo.id
                    let activeCities = currentCities(for: combo)

                    VStack(alignment: .leading, spacing: 10) {
                        HStack(spacing: 12) {
                            TravelIllustrationView(scene: .resolve(themeName: combo.title, routeSummary: activeCities.joined()))
                                .frame(width: 60, height: 64)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))

                            VStack(alignment: .leading, spacing: 4) {
                                Text(combo.title)
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundStyle(inkPrimary)
                                    .lineLimit(1)

                                Text(activeCities.joined(separator: " → "))
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(inkMuted)
                                    .lineLimit(2)

                                HStack(spacing: 8) {
                                    Text("\(combo.tag) · \(combo.days)天")
                                        .font(.system(size: 12))
                                        .foregroundStyle(inkMuted)
                                        .lineLimit(1)

                                    Spacer(minLength: 4)

                                    Button {
                                        withAnimation(.easeInOut(duration: 0.18)) {
                                            selectedId = combo.id
                                            editingComboId = isEditing ? nil : combo.id
                                        }
                                    } label: {
                                        HStack(spacing: 3) {
                                            Image(systemName: isEditing ? "checkmark" : "pencil")
                                                .font(.system(size: 11, weight: .semibold))
                                            Text(isEditing ? "完成" : "编辑")
                                                .font(.system(size: 12, weight: .semibold))
                                        }
                                        .foregroundStyle(brandDark)
                                        .padding(.horizontal, 8)
                                        .padding(.vertical, 3)
                                        .background(brandDark.opacity(0.1))
                                        .clipShape(Capsule())
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)

                            if isSelected {
                                Image(systemName: "checkmark.circle.fill")
                                    .font(.system(size: 22))
                                    .foregroundStyle(brandDark)
                            } else {
                                Circle()
                                    .stroke(AppColor.borderSubtle, lineWidth: 1.5)
                                    .frame(width: 21, height: 21)
                            }
                        }

                        if isEditing {
                            Divider().opacity(0.6)
                            FlowLayout(spacing: 8, lineSpacing: 8) {
                                ForEach(activeCities, id: \.self) { stopName in
                                    HStack(spacing: 4) {
                                        Text(stopName)
                                            .font(AppFont.captionBold)
                                            .foregroundStyle(inkPrimary)
                                        if activeCities.count > 1 {
                                            Button {
                                                withAnimation(.easeInOut(duration: 0.15)) {
                                                    removeCity(stopName, from: combo)
                                                }
                                            } label: {
                                                Image(systemName: "xmark.circle.fill")
                                                    .font(.system(size: 13))
                                                    .foregroundStyle(AppColor.textTertiary)
                                            }
                                            .buttonStyle(.plain)
                                        }
                                    }
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(Color.white)
                                    .clipShape(Capsule())
                                    .overlay(
                                        Capsule().stroke(AppColor.borderSubtle, lineWidth: 1)
                                    )
                                }

                                Button {
                                    searchTargetComboId = combo.id
                                } label: {
                                    HStack(spacing: 4) {
                                        Image(systemName: "plus")
                                            .font(.system(size: 11, weight: .bold))
                                        Text("添加城市")
                                            .font(AppFont.captionBold)
                                    }
                                    .foregroundStyle(brandDark)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background(brandDark.opacity(0.1))
                                    .clipShape(Capsule())
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                    .padding(12)
                    .background(isSelected ? AppColor.secondaryContainer : Color.white)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 14, style: .continuous)
                            .stroke(isSelected ? brandDark.opacity(0.55) : AppColor.borderSubtle, lineWidth: 1.2)
                    )
                    .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .onTapGesture {
                        withAnimation(.easeInOut(duration: 0.15)) {
                            selectedId = combo.id
                        }
                    }
                }
            }

            let chosen = combos.first(where: { $0.id == selectedId }) ?? combos.first
            let chosenCities = chosen.map { currentCities(for: $0) } ?? []
            if let confirmedId, confirmedId == selectedId, let active = combos.first(where: { $0.id == confirmedId }) {
                HStack(spacing: 6) {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(brandDark)
                    Text("已选定：\(currentCities(for: active).joined(separator: " → "))")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(brandDark)
                }
            } else {
                Button {
                    guard let chosen else { return }
                    editingComboId = nil
                    confirmedId = chosen.id
                    onConfirmCombo(chosen, chosenCities)
                } label: {
                    Text(confirmedId == nil ? "就选这条路线" : "切换并规划此路线")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(chosen == nil ? AppColor.controlBorder : brandDark)
                        .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                }
                .buttonStyle(.plain)
                .disabled(chosen == nil)
            }
        }
        .padding(16)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
        .sheet(isPresented: Binding(
            get: { searchTargetComboId != nil },
            set: { if !$0 { searchTargetComboId = nil } }
        )) {
            if let targetId = searchTargetComboId,
               let targetCombo = combos.first(where: { $0.id == targetId }) {
                let forbidden: Set<String> = origin.map { [$0] } ?? []
                let existing = Set(currentCities(for: targetCombo))
                UnifiedPlaceSearchSheet(
                    title: "添加城市或景点",
                    forbiddenNames: forbidden,
                    existingNames: existing
                ) { selectedValue, _, _, _ in
                    appendCity(selectedValue, to: targetId)
                }
            }
        }
    }
}

// MARK: - 5. Friendly Error & Retry Card (`22-network-error.png`)
public struct AiErrorStatusCard: View {
    public let icon: String
    public let title: String
    public let subtitle: String
    public let canRetry: Bool
    public let onRetry: () -> Void

    private let brandDark = AppColor.primary
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    public init(icon: String, title: String, subtitle: String, canRetry: Bool, onRetry: @escaping () -> Void) {
        self.icon = icon
        self.title = title
        self.subtitle = subtitle
        self.canRetry = canRetry
        self.onRetry = onRetry
    }

    public var body: some View {
        VStack(spacing: 14) {
            TravelIllustrationView(scene: .plane)
                .frame(height: 82)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))
            ZStack {
                Circle()
                    .fill(AppColor.secondaryContainer)
                    .frame(width: 56, height: 56)
                Image(systemName: icon)
                    .font(.system(size: 24, weight: .semibold))
                    .foregroundStyle(brandDark)
            }
            .padding(.top, 4)

            VStack(spacing: 6) {
                Text(title)
                    .font(.system(size: 19, weight: .bold))
                    .foregroundStyle(inkPrimary)
                    .multilineTextAlignment(.center)

                Text(subtitle)
                    .font(.system(size: 14, weight: .regular))
                    .foregroundStyle(inkMuted)
                    .multilineTextAlignment(.center)
                    .lineSpacing(3)
            }

            if canRetry {
                Button(action: onRetry) {
                    Text("重新生成")
                        .font(.system(size: 16, weight: .semibold))
                        .foregroundStyle(.white)
                        .frame(maxWidth: .infinity)
                        .frame(height: 46)
                        .background(brandDark)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                }
                .buttonStyle(.plain)
                .padding(.top, 4)
            }
        }
        .padding(20)
        .frame(maxWidth: .infinity)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }
}
