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
            TravelIllustrationView(scene: .plane)
                .frame(height: 82)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))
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
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .stroke(isCanceling ? AppColor.errorContainer : Color.white.opacity(0.85), lineWidth: 1)
        )
        .shadow(color: AppColor.textPrimary.opacity(0.08), radius: 14, x: 0, y: 4)
    }
}

// MARK: - 2. Live AI Thinking Indicator (shown immediately while awaiting LLM / workflow)
public struct AiThinkingStatusView: View {
    public let statusText: String

    public init(statusText: String = "正在理解你的想法…") {
        self.statusText = statusText
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 10) {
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
                    .foregroundStyle(AppColor.textSecondary)
            }

            HStack(spacing: 10) {
                TimelineView(.animation(minimumInterval: 1.0 / 20.0)) { timeline in
                    let t = timeline.date.timeIntervalSinceReferenceDate
                    HStack(spacing: 4) {
                        ForEach(0..<3, id: \.self) { idx in
                            let phase = sin(t * 5.0 - Double(idx) * 0.9)
                            Circle()
                                .fill(AppColor.onLavenderContainer.opacity(0.45 + 0.5 * max(0, phase)))
                                .frame(width: 7, height: 7)
                                .scaleEffect(0.85 + 0.25 * max(0, phase))
                        }
                    }
                }

                Text(statusText)
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(AppColor.textPrimary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .background(Color.white)
            .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 16, style: .continuous)
                    .stroke(AppColor.borderSubtle, lineWidth: 1)
            )
        }
    }
}

// MARK: - 3. 4-Stage Workflow Generating Card (`08-generating.png`)
public struct AiGeneratingWorkflowCard: View {
    public let currentStage: String
    public let message: String
    public let stages: [PlanningStageItem]

    private let brandDark = AppColor.primary
    private let purpleAccent = AppColor.onLavenderContainer
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    private var resolvedRows: [(title: String, state: String)] {
        if !stages.isEmpty {
            let curIdx = stages.firstIndex(where: { $0.code == currentStage }) ?? max(0, stages.count - 1)
            return stages.enumerated().map { idx, item in
                if idx < curIdx { return (item.label, "DONE") }
                if idx == curIdx { return (item.label, "ACTIVE") }
                return (item.label, "PENDING")
            }
        }
        let defaults = [
            ("PARSE_INTENT", "整理旅行目的地"),
            ("VERIFY_LOCATIONS", "核实城市与交通枢纽"),
            ("QUERY_TRANSPORT", "比较城市间交通方式"),
            ("COMPUTE_ROUTES", "组合适合你的旅行路线"),
            ("ESTIMATE_BUDGET", "估算旅行费用")
        ]
        let curIdx = defaults.firstIndex(where: { $0.0 == currentStage }) ?? 1
        return defaults.enumerated().map { idx, item in
            if idx < curIdx { return (item.1, "DONE") }
            if idx == curIdx { return (item.1, "ACTIVE") }
            return (item.1, "PENDING")
        }
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 14) {
            TravelIllustrationView(scene: .train)
                .frame(height: 82)
                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))
            HStack(spacing: 10) {
                ZStack {
                    Circle()
                        .fill(AppColor.lavenderContainer)
                        .frame(width: 32, height: 32)
                    Image(systemName: "sparkle")
                        .font(.system(size: 14, weight: .bold))
                        .foregroundStyle(purpleAccent)
                }
                Text("正在为你规划旅程")
                    .font(.system(size: 18, weight: .bold))
                    .foregroundStyle(inkPrimary)
            }

            VStack(alignment: .leading, spacing: 12) {
                ForEach(Array(resolvedRows.enumerated()), id: \.offset) { _, row in
                    HStack(spacing: 12) {
                        stageIcon(state: row.state)
                        Text(row.title)
                            .font(.system(size: 15, weight: row.state == "ACTIVE" ? .semibold : .regular))
                            .foregroundStyle(
                                row.state == "ACTIVE"
                                    ? purpleAccent
                                    : (row.state == "DONE" ? inkPrimary : inkMuted)
                            )
                        Spacer()
                        if row.state == "ACTIVE" {
                            Text("进行中")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(purpleAccent)
                        }
                    }
                }
            }
        }
        .padding(18)
        .background(Color.white)
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .stroke(AppColor.borderSubtle, lineWidth: 1)
        )
    }

    @ViewBuilder
    private func stageIcon(state: String) -> some View {
        switch state {
        case "DONE":
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 22))
                .foregroundStyle(brandDark)
        case "ACTIVE":
            ProgressView()
                .tint(purpleAccent)
                .frame(width: 22, height: 22)
        default:
            Circle()
                .stroke(AppColor.borderSubtle, lineWidth: 1.5)
                .frame(width: 20, height: 20)
                .padding(1)
        }
    }
}

// MARK: - 4. Route Choice Card (`02-route-choice.png`)
public struct RouteChoiceCardView: View {
    public let region: String
    public let days: Int
    public let combos: [RegionComboOption]
    public let onConfirmCombo: (RegionComboOption) -> Void

    @State private var selectedId: String?
    @State private var confirmedId: String?

    private let brandDark = AppColor.primary
    private let inkPrimary = AppColor.textPrimary
    private let inkMuted = AppColor.textSecondary

    public init(region: String, days: Int, combos: [RegionComboOption], onConfirmCombo: @escaping (RegionComboOption) -> Void) {
        self.region = region
        self.days = days
        self.combos = combos
        self.onConfirmCombo = onConfirmCombo
        self._selectedId = State(initialValue: combos.first?.id)
    }

    public var body: some View {
        VStack(alignment: .leading, spacing: 12) {
            Text(region.isEmpty ? "目的地灵感" : region + " · 目的地灵感")
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(inkPrimary)

            VStack(spacing: 10) {
                ForEach(combos) { combo in
                    let isSelected = selectedId == combo.id
                    Button {
                        withAnimation(.easeInOut(duration: 0.15)) {
                            selectedId = combo.id
                        }
                    } label: {
                        HStack(spacing: 12) {
                            TravelIllustrationView(scene: .resolve(themeName: combo.title, routeSummary: combo.cities.joined()))
                                .frame(width: 64, height: 68)
                                .clipShape(RoundedRectangle(cornerRadius: AppRadius.md))

                            VStack(alignment: .leading, spacing: 4) {
                                Text(combo.title)
                                    .font(.system(size: 16, weight: .bold))
                                    .foregroundStyle(inkPrimary)
                                    .lineLimit(1)

                                Text(combo.cities.joined(separator: " → "))
                                    .font(.system(size: 13, weight: .medium))
                                    .foregroundStyle(inkMuted)
                                    .lineLimit(1)

                                Text("\(combo.tag) · \(combo.days)天")
                                    .font(.system(size: 12))
                                    .foregroundStyle(inkMuted)
                                    .lineLimit(1)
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
                        .padding(12)
                        .background(isSelected ? AppColor.secondaryContainer : Color.white)
                        .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 14, style: .continuous)
                                .stroke(isSelected ? brandDark.opacity(0.55) : AppColor.borderSubtle, lineWidth: 1.2)
                        )
                        .contentShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                    }
                    .buttonStyle(.plain)
                }
            }

            let chosen = combos.first(where: { $0.id == selectedId }) ?? combos.first
            if let confirmedId, confirmedId == selectedId, let active = combos.first(where: { $0.id == confirmedId }) {
                HStack(spacing: 6) {
                    Image(systemName: "checkmark.circle.fill")
                        .foregroundStyle(brandDark)
                    Text("已选定：\(active.cities.joined(separator: " → "))")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(brandDark)
                }
            } else {
                Button {
                    guard let chosen else { return }
                    confirmedId = chosen.id
                    onConfirmCombo(chosen)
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
