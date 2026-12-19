import Foundation
import Observation

@MainActor
@Observable
public final class AIChatViewModel {
    public var conversationId: String?
    public var routeHeaderSummary: String = ""
    public var constraintHeaderSummary: String = ""
    public var messages: [AgentMessageItem] = []
    public var inputText: String = ""
    public var isSending: Bool = false
    public var streamingStatusText: String = "思考中…"
    public var streamingMessageId: String? = nil
    private var activePlanningJobId: String? = nil
    private var userRequestedStop: Bool = false
    public var latestPlans: [PlanCandidate] = []
    public var anchoredPlan: (index: Int, plan: PlanCandidate)? = nil
    public var historyConversations: [ConversationItem] = []
    public var isLoadingHistory: Bool = false

    private var lastTurnRequest: (text: String?, widgetResponse: [String: Any]?, displayText: String)?
    public var canRetryLastTurn: Bool { lastTurnRequest != nil && !isSending }

    // Local intent state for seamless offline demo mode
    private var localIntent = TravelIntent(
        origin: nil,
        originCode: nil,
        mustVisit: [],
        excluded: [],
        startDate: nil,
        endDate: nil,
        days: nil,
        returnMode: "OPEN_JAW",
        travelers: 1,
        travelersAssumed: true,
        budgetMax: nil,
        forbiddenModes: [],
        pace: "MODERATE",
        interests: [],
        missingFields: [],
        assumptions: []
    )

    private let appState: AppState

    public init(appState: AppState) {
        self.appState = appState
        self.messages = [
            AgentMessageItem(
                role: "ASSISTANT",
                content: "想去哪玩？",
                blocks: [
                    AgentBlockItem(blockType: "TEXT", content: .text("想去哪玩？"))
                ]
            )
        ]
    }

    public func anchorPlanForAdjustment(index: Int, plan: PlanCandidate) {
        anchoredPlan = (index: index, plan: plan)
    }

    public func clearAnchoredPlan() {
        anchoredPlan = nil
    }

    public func sendUserText(_ rawText: String) async {
        let text = rawText.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !text.isEmpty, !isSending else { return }
        inputText = ""

        var effectivePrompt = text
        var display = text
        if let anchor = anchoredPlan {
            effectivePrompt = "针对方案\(anchor.index)（\(anchor.plan.payload.routeSummary)，\(anchor.plan.payload.strategyLabel)）调整：\(text)"
            display = "【方案\(anchor.index)】\(text)"
            anchoredPlan = nil
        } else if !latestPlans.isEmpty, let match = text.range(of: "方案\\d+", options: .regularExpression) {
            let digits = text[match].replacingOccurrences(of: "方案", with: "")
            if let num = Int(digits), num >= 1, num <= latestPlans.count {
                let target = latestPlans[num - 1]
                effectivePrompt = "针对方案\(num)（\(target.payload.routeSummary)，\(target.payload.strategyLabel)）调整：\(text)"
            }
        }
        await processTurn(text: effectivePrompt, widgetResponse: nil, displayText: display)
    }

    public func submitWidgetResponse(_ payload: [String: Any], displayText: String) async {
        guard !isSending else { return }
        await processTurn(text: nil, widgetResponse: payload, displayText: displayText)
    }

    public func stopGeneration() async {
        guard isSending else { return }
        userRequestedStop = true
        let cid = conversationId
        let jobId = activePlanningJobId
        activePlanningJobId = nil
        if let cid {
            await appState.apiClient.cancelGeneration(conversationId: cid, activeJobId: jobId)
        }
        if let sid = streamingMessageId, let idx = messages.firstIndex(where: { $0.id == sid }) {
            let partial = messages[idx].content.trimmingCharacters(in: .whitespacesAndNewlines)
            if partial.isEmpty {
                messages.remove(at: idx)
            } else {
                messages[idx] = AgentMessageItem(
                    id: sid,
                    role: "ASSISTANT",
                    content: partial + "\n\n*（已停止生成）*",
                    blocks: [AgentBlockItem(blockType: "TEXT", content: .text(partial + "\n\n*（已停止生成）*"))]
                )
            }
        }
        streamingMessageId = nil
        isSending = false
    }

    /// Called when returning to chat screen: seamlessly resumes an in-flight background generation
    /// (showing already-generated partial text + live remaining deltas) or syncs newly completed messages.
    private var isProbingResume = false

    public func resumeIfGenerating() async {
        guard !appState.useOfflineDemoMode, !isSending, !isProbingResume, let cid = conversationId else { return }
        isProbingResume = true
        defer { isProbingResume = false }

        let tempStreamId = "resume_\(UUID().uuidString.prefix(8))"
        var streamedText = ""
        var streamedExtraBlocks: [AgentBlockItem] = []
        var didReceiveLiveStream = false

        func ensureLiveSendingState() {
            if !didReceiveLiveStream {
                didReceiveLiveStream = true
                isSending = true
            }
        }

        func upsertResumeBubble() {
            ensureLiveSendingState()
            var liveBlocks: [AgentBlockItem] = []
            if !streamedText.isEmpty {
                liveBlocks.append(AgentBlockItem(id: tempStreamId + "_txt", blockType: "TEXT", content: .text(streamedText)))
            }
            liveBlocks.append(contentsOf: streamedExtraBlocks)
            guard !liveBlocks.isEmpty else { return }
            if let idx = messages.firstIndex(where: { $0.id == tempStreamId }) {
                messages[idx] = AgentMessageItem(id: tempStreamId, role: "ASSISTANT", content: streamedText, blocks: liveBlocks)
            } else {
                streamingMessageId = tempStreamId
                messages.append(AgentMessageItem(id: tempStreamId, role: "ASSISTANT", content: streamedText, blocks: liveBlocks))
            }
        }

        defer {
            if didReceiveLiveStream {
                streamingMessageId = nil
                isSending = false
            }
        }

        if let doneResp = try? await appState.apiClient.resumeGenerationStream(
            conversationId: cid,
            onStatus: { [weak self] status in
                await MainActor.run {
                    ensureLiveSendingState()
                    self?.streamingStatusText = status
                }
            },
            onTextDelta: { [weak self] delta in
                await MainActor.run {
                    guard self != nil else { return }
                    streamedText += delta
                    upsertResumeBubble()
                }
            },
            onBlock: { [weak self] remoteBlk in
                await MainActor.run {
                    guard self != nil else { return }
                    streamedExtraBlocks.append(contentsOf: APIClient.mapRemoteBlocks([remoteBlk]))
                    upsertResumeBubble()
                }
            }
        ) {
            let mapped = APIClient.mapRemoteBlocks(doneResp.assistantMessage.blocks)
            let finalMsg = AgentMessageItem(
                id: doneResp.assistantMessage.messageId,
                role: "ASSISTANT",
                content: doneResp.assistantMessage.content,
                blocks: mapped
            )
            if let idx = messages.firstIndex(where: { $0.id == tempStreamId }) {
                messages[idx] = finalMsg
            } else {
                messages.append(finalMsg)
            }
            if let jobId = doneResp.activeJobId {
                activePlanningJobId = jobId
                await pollRemoteJob(jobId: jobId)
                activePlanningJobId = nil
            }
        } else if let remoteMsgs = try? await appState.apiClient.listMessages(conversationId: cid),
                  remoteMsgs.count > messages.count {
            // Generation finished while user was away -> seamlessly append completed messages!
            for m in remoteMsgs where !messages.contains(where: { $0.id == m.messageId }) {
                let mapped = APIClient.mapRemoteBlocks(m.blocks)
                let finalBlocks = mapped.isEmpty && !m.content.isEmpty
                    ? [AgentBlockItem(blockType: "TEXT", content: .text(m.content))]
                    : mapped
                if !finalBlocks.isEmpty {
                    messages.append(AgentMessageItem(
                        id: m.messageId,
                        role: m.role.uppercased(),
                        content: m.content,
                        blocks: finalBlocks
                    ))
                }
            }
        }
    }

    public func retryLastTurn() async {
        guard !isSending, let last = lastTurnRequest else { return }
        // Remove trailing assistant messages from the previous attempt so retry replaces cleanly
        while let tail = messages.last, tail.role == "ASSISTANT" {
            messages.removeLast()
        }
        await processTurn(
            text: last.text,
            widgetResponse: last.widgetResponse,
            displayText: last.displayText,
            appendUserBubble: false
        )
    }

    public func loadHistoryList() async {
        guard !appState.useOfflineDemoMode else { return }
        isLoadingHistory = true
        defer { isLoadingHistory = false }
        if let list = try? await appState.apiClient.listConversations() {
            historyConversations = list
        }
    }

    public func openConversation(_ item: ConversationItem) async {
        guard !appState.useOfflineDemoMode else { return }
        isSending = true
        defer { isSending = false }
        do {
            let remoteMsgs = try await appState.apiClient.listMessages(conversationId: item.conversationId)
            conversationId = item.conversationId
            routeHeaderSummary = item.routePreview ?? item.title
            var restored: [AgentMessageItem] = []
            var restoredPlans: [PlanCandidate] = []
            for m in remoteMsgs {
                let mapped = APIClient.mapRemoteBlocks(m.blocks)
                for b in mapped {
                    if case .planCandidateList(_, _, let plans) = b.content, !plans.isEmpty {
                        restoredPlans = plans
                    }
                }
                let finalBlocks = mapped.isEmpty && !m.content.isEmpty
                    ? [AgentBlockItem(blockType: "TEXT", content: .text(m.content))]
                    : mapped
                if !finalBlocks.isEmpty {
                    restored.append(AgentMessageItem(
                        id: m.messageId,
                        role: m.role.uppercased(),
                        content: m.content,
                        blocks: finalBlocks
                    ))
                }
            }
            // Strip stale planning progress cards when restored conversation already has plans
            if !restoredPlans.isEmpty {
                for idx in restored.indices.reversed() {
                    restored[idx].blocks.removeAll { block in
                        if case .planningProgress = block.content { return true }
                        return false
                    }
                    if restored[idx].blocks.isEmpty {
                        restored.remove(at: idx)
                    }
                }
            }
            messages = restored.isEmpty
                ? [AgentMessageItem(role: "ASSISTANT", content: "想去哪玩？", blocks: [AgentBlockItem(blockType: "TEXT", content: .text("想去哪玩？"))])]
                : restored
            latestPlans = restoredPlans
        } catch {
            let mappedErr = classifyError(error)
            messages = [
                AgentMessageItem(
                    role: "ASSISTANT",
                    content: mappedErr.title,
                    blocks: [
                        AgentBlockItem(
                            blockType: "ERROR_STATUS",
                            content: .errorStatus(
                                icon: mappedErr.icon,
                                title: mappedErr.title,
                                subtitle: mappedErr.subtitle,
                                canRetry: false
                            )
                        )
                    ]
                )
            ]
        }
    }

    public func startNewConversation() {
        conversationId = nil
        latestPlans = []
        routeHeaderSummary = ""
        constraintHeaderSummary = ""
        messages = [
            AgentMessageItem(
                role: "ASSISTANT",
                content: "想去哪玩？",
                blocks: [AgentBlockItem(blockType: "TEXT", content: .text("想去哪玩？"))]
            )
        ]
    }

    public func removeIntentChip(_ chip: IntentChip) async {
        guard chip.removable, !isSending else { return }
        let prompt: String
        switch chip.key {
        case "forbiddenFlight":
            prompt = "取消不坐飞机的限制，重新规划"
        case "budget":
            prompt = "放宽预算限制，重新规划"
        default:
            prompt = "取消「\(chip.label)」这个限制，重新规划"
        }
        await sendUserText(prompt)
    }

    public func removeRecommendedNode(planId: String, nodeKey: String) async {
        if !appState.useOfflineDemoMode {
            if let updated = try? await appState.apiClient.removeRecommendedNode(planId: planId, nodeKey: nodeKey) {
                replacePlanInMessages(updated)
                return
            }
        }
        // Offline recalculation
        guard let existing = latestPlans.first(where: { $0.planId == planId }) else { return }
        let keptNodes = existing.payload.nodes.filter { $0.key != nodeKey }
        let keptLegs = Array(existing.payload.legs.prefix(max(1, keptNodes.count - 1)))
        let routeStr = keptNodes.map(\.name).joined(separator: " → ")
        let newBudget = BudgetBreakdown(
            currency: "CNY",
            scope: existing.payload.budget.scope,
            transportMin: max(200, existing.payload.budget.transportMin - 120),
            transportMax: max(300, existing.payload.budget.transportMax - 150),
            hotelMin: existing.payload.budget.hotelMin,
            hotelMax: existing.payload.budget.hotelMax,
            foodAndTicketMin: existing.payload.budget.foodAndTicketMin,
            foodAndTicketMax: existing.payload.budget.foodAndTicketMax,
            totalMin: max(800, existing.payload.budget.totalMin - 240),
            totalMax: max(1200, existing.payload.budget.totalMax - 280),
            complete: true
        )
        let newPayload = PlanPayload(
            schemaVersion: 1,
            intentVersion: existing.payload.intentVersion,
            strategy: "EFFICIENCY",
            strategyLabel: "已精简顺路方案",
            title: routeStr,
            routeSummary: routeStr,
            reasonSummary: "已移除顺路推荐点，并将停留时间回补至必去城市。",
            tripMode: existing.payload.tripMode,
            totalDays: existing.payload.totalDays,
            totalNights: existing.payload.totalNights,
            totalTravelMinutes: max(120, existing.payload.totalTravelMinutes - 50),
            transferCount: max(0, keptLegs.count - 1),
            paceLabel: existing.payload.paceLabel,
            startDate: existing.payload.startDate,
            endDate: existing.payload.endDate,
            recommendedExtraCityCount: 0,
            score: 92.0,
            nodes: keptNodes,
            legs: keptLegs,
            budget: newBudget,
            warnings: existing.payload.warnings,
            verificationLabel: "已核实参考"
        )
        let updated = PlanCandidate(
            planId: existing.planId,
            jobId: existing.jobId,
            strategy: "EFFICIENCY",
            validationState: "VERIFIED",
            state: "CANDIDATE",
            payload: newPayload
        )
        replacePlanInMessages(updated)
    }

    private func replacePlanInMessages(_ updated: PlanCandidate) {
        if let idx = latestPlans.firstIndex(where: { $0.planId == updated.planId }) {
            latestPlans[idx] = updated
        }
        for mIdx in messages.indices {
            for bIdx in messages[mIdx].blocks.indices {
                if case .planCandidateList(let jobId, let summary, var plans) = messages[mIdx].blocks[bIdx].content {
                    if let pIdx = plans.firstIndex(where: { $0.planId == updated.planId }) {
                        plans[pIdx] = updated
                        messages[mIdx].blocks[bIdx] = AgentBlockItem(
                            id: messages[mIdx].blocks[bIdx].id,
                            blockType: "PLAN_CANDIDATE_LIST",
                            content: .planCandidateList(jobId: jobId, summary: summary, plans: plans)
                        )
                    }
                }
            }
        }
    }

    private func processTurn(
        text: String?,
        widgetResponse: [String: Any]?,
        displayText: String,
        appendUserBubble: Bool = true
    ) async {
        lastTurnRequest = (text: text, widgetResponse: widgetResponse, displayText: displayText)
        isSending = true
        defer { isSending = false }

        if appendUserBubble {
            messages.append(AgentMessageItem(
                role: "USER",
                content: displayText,
                blocks: [AgentBlockItem(blockType: "TEXT", content: .text(displayText))]
            ))
        }

        if !appState.useOfflineDemoMode {
            do {
                try await appState.ensureAuthenticated()
                if conversationId == nil {
                    let conv = try await appState.apiClient.createConversation(title: "轻旅规划对话")
                    conversationId = conv.conversationId
                }
                if let cid = conversationId {
                    let liveCity = appState.currentCity.isEmpty ? nil : appState.currentCity
                    userRequestedStop = false
                    streamingStatusText = "思考中…"
                    streamingMessageId = nil
                    let tempStreamId = "stream_\(UUID().uuidString.prefix(8))"
                    var streamedText = ""
                    var streamedExtraBlocks: [AgentBlockItem] = []
                    var lastFlushUptime: UInt64 = 0

                    func upsertStreamingBubble(force: Bool = false) {
                        let now = DispatchTime.now().uptimeNanoseconds
                        if !force && now - lastFlushUptime < 40_000_000 { // 40ms UI throttle
                            return
                        }
                        lastFlushUptime = now
                        var liveBlocks: [AgentBlockItem] = []
                        if !streamedText.isEmpty {
                            liveBlocks.append(AgentBlockItem(
                                id: tempStreamId + "_txt",
                                blockType: "TEXT",
                                content: .text(streamedText)
                            ))
                        }
                        liveBlocks.append(contentsOf: streamedExtraBlocks)
                        guard !liveBlocks.isEmpty else { return }
                        if let idx = messages.firstIndex(where: { $0.id == tempStreamId }) {
                            messages[idx] = AgentMessageItem(
                                id: tempStreamId,
                                role: "ASSISTANT",
                                content: streamedText,
                                blocks: liveBlocks
                            )
                        } else {
                            streamingMessageId = tempStreamId
                            messages.append(AgentMessageItem(
                                id: tempStreamId,
                                role: "ASSISTANT",
                                content: streamedText,
                                blocks: liveBlocks
                            ))
                        }
                    }

                    let resp: RemoteSendMessageResponse
                    do {
                        resp = try await appState.apiClient.streamMessage(
                            conversationId: cid,
                            content: text,
                            widgetResponse: widgetResponse,
                            currentCity: liveCity,
                            onStatus: { [weak self] status in
                                await MainActor.run {
                                    self?.streamingStatusText = status
                                }
                            },
                            onTextDelta: { [weak self] delta in
                                await MainActor.run {
                                    guard self != nil else { return }
                                    streamedText += delta
                                    upsertStreamingBubble(force: false)
                                }
                            },
                            onBlock: { [weak self] remoteBlk in
                                await MainActor.run {
                                    guard self != nil else { return }
                                    let mappedOne = APIClient.mapRemoteBlocks([remoteBlk])
                                    streamedExtraBlocks.append(contentsOf: mappedOne)
                                    upsertStreamingBubble(force: true)
                                }
                            }
                        )
                    } catch {
                        // Graceful fallback to standard POST /messages if SSE failed before streaming text
                        if streamedText.isEmpty {
                            resp = try await appState.apiClient.sendMessage(
                                conversationId: cid,
                                content: text,
                                widgetResponse: widgetResponse,
                                currentCity: liveCity
                            )
                        } else {
                            streamingMessageId = nil
                            throw error
                        }
                    }

                    if userRequestedStop {
                        return
                    }
                    let mapped = APIClient.mapRemoteBlocks(resp.assistantMessage.blocks)
                    let finalMsg = AgentMessageItem(
                        id: resp.assistantMessage.messageId,
                        role: "ASSISTANT",
                        content: resp.assistantMessage.content,
                        blocks: mapped
                    )
                    if let idx = messages.firstIndex(where: { $0.id == tempStreamId }) {
                        messages[idx] = finalMsg
                    } else {
                        messages.append(finalMsg)
                    }
                    streamingMessageId = nil
                    if let jobId = resp.activeJobId {
                        activePlanningJobId = jobId
                        await pollRemoteJob(jobId: jobId)
                        activePlanningJobId = nil
                    }
                    return
                }
            } catch {
                if userRequestedStop {
                    return
                }
                // Silent fire-and-forget telemetry to Admin Error Monitor
                appState.apiClient.reportClientError(
                    module: "CLIENT_DECODE",
                    errorCode: String((error as NSError).code),
                    message: error.localizedDescription,
                    requestPath: "/api/v1/ai/conversations/\(conversationId ?? "new")/messages/stream",
                    conversationId: conversationId,
                    stackTrace: String(describing: error)
                )
                let mappedErr = classifyError(error)
                messages.append(AgentMessageItem(
                    role: "ASSISTANT",
                    content: mappedErr.title,
                    blocks: [
                        AgentBlockItem(
                            blockType: "ERROR_STATUS",
                            content: .errorStatus(
                                icon: mappedErr.icon,
                                title: mappedErr.title,
                                subtitle: mappedErr.subtitle,
                                canRetry: mappedErr.canRetry
                            )
                        )
                    ]
                ))
                return
            }
        }

        await runOfflineDemoTurn(text: text, widgetResponse: widgetResponse)
    }

    private func classifyError(_ error: Error) -> (icon: String, title: String, subtitle: String, canRetry: Bool) {
        if let urlErr = error as? URLError {
            switch urlErr.code {
            case .timedOut:
                return ("clock.arrow.circlepath", "AI 繁忙，请稍后再试", "刚才的旅行条件已保留，点击下方按钮即可重试。", true)
            case .notConnectedToInternet, .networkConnectionLost, .dataNotAllowed:
                return ("wifi.slash", "暂时连接不上轻旅", "旅行条件已保留。检查网络后，可以从这里重试。", true)
            case .cannotConnectToHost, .cannotFindHost, .dnsLookupFailed:
                return ("icloud.slash", "规划服务暂时不可用", "旅行条件已保留，请稍后再试。", true)
            case .cancelled:
                return ("stop.circle", "已取消本次生成", "旅行条件已保留，随时可以重新生成。", true)
            default:
                return ("wifi.exclamationmark", "网络开小差了", "旅行条件已保留，点击重试再试一次。", true)
            }
        }
        let nsErr = error as NSError
        if nsErr.code == 401 || nsErr.code == 40101 {
            return ("person.crop.circle.badge.exclamationmark", "登录状态已失效", "请重新登录后继续为你规划行程。", false)
        }
        if nsErr.code == 429 {
            return ("hourglass", "AI 当前咨询人数较多", "稍等片刻再试，刚才的条件已保留。", true)
        }
        if nsErr.code >= 500 && nsErr.code < 600 {
            return ("exclamationmark.triangle", "AI 服务开小差了", "旅行条件已保留，请稍后重试。", true)
        }
        let lower = error.localizedDescription.lowercased()
        if lower.contains("timed out") || lower.contains("timeout") || lower.contains("超时") {
            return ("clock.arrow.circlepath", "AI 繁忙，请稍后再试", "刚才的旅行条件已保留，点击下方按钮即可重试。", true)
        }
        return ("exclamationmark.triangle", "AI 回复遇到一点小状况", "刚才的旅行条件已保留，点击重试再试一次。", true)
    }

    private func updateProgressBlock(forJobId jobId: String, stage: String, message: String) {
        for mIdx in messages.indices {
            for bIdx in messages[mIdx].blocks.indices {
                if case .planningProgress(let jid, _, _, let stages) = messages[mIdx].blocks[bIdx].content,
                   jid == jobId {
                    messages[mIdx].blocks[bIdx] = AgentBlockItem(
                        id: messages[mIdx].blocks[bIdx].id,
                        blockType: "PLANNING_PROGRESS",
                        content: .planningProgress(jobId: jobId, stage: stage, message: message, stages: stages)
                    )
                }
            }
        }
    }

    private func stageDefaultMessage(_ stage: String) -> String {
        switch stage {
        case "PARSE_INTENT": return "正在解析旅行约束与偏好"
        case "VERIFY_PLACES": return "正在核实出发地、必去节点与顺路候选"
        case "QUERY_TRANSPORT": return "正在查询城际高铁/航班时刻与实时票价"
        case "OPTIMIZE_ROUTES": return "正在多目标求解顺路组合与预算评估"
        case "BUILD_CANDIDATES": return "正在执行路线质检并组装方案卡片"
        case "COMPLETED": return "路线方案已就绪"
        default: return "正在规划…"
        }
    }

    private func pollRemoteJob(jobId: String) async {
        defer {
            removeProgressBlocks(forJobId: jobId)
        }

        // Primary: real-time SSE stream for instant node-by-node stage updates
        var sseFinishedTerminal = false
        do {
            try await appState.apiClient.streamPlanningJobEvents(jobId: jobId) { [weak self] eventName, payload in
                guard let self else { return }
                await MainActor.run {
                    if eventName == "progress", let stage = payload["stage"] as? String {
                        let msg = (payload["message"] as? String) ?? self.stageDefaultMessage(stage)
                        self.updateProgressBlock(forJobId: jobId, stage: stage, message: msg)
                    } else if eventName == "completed" || eventName == "error" || eventName == "canceled" {
                        sseFinishedTerminal = true
                    }
                }
            }
        } catch {
            // Fall through to fast polling fallback below
        }

        // Fallback / terminal state resolution (fast 250ms polling that ALSO live-updates stage!)
        for _ in 0..<720 {
            guard let job = try? await appState.apiClient.getJob(jobId: jobId) else {
                try? await Task.sleep(nanoseconds: 250_000_000)
                continue
            }
            updateProgressBlock(forJobId: jobId, stage: job.stage, message: stageDefaultMessage(job.stage))
            if job.state == "FAILED" {
                removeProgressBlocks(forJobId: jobId)
                let errMsg = (job.errorMessage?.isEmpty == false ? job.errorMessage! : "当前条件下暂无合适方案，可以调整城市、天数或交通限制后重试。")
                messages.append(AgentMessageItem(
                    role: "ASSISTANT",
                    content: errMsg,
                    blocks: [
                        AgentBlockItem(
                            blockType: "ERROR_STATUS",
                            content: .errorStatus(
                                icon: "exclamationmark.triangle",
                                title: "暂未找到合适方案",
                                subtitle: errMsg,
                                canRetry: true
                            )
                        )
                    ]
                ))
                return
            }
            if job.state == "SUCCEEDED" {
                removeProgressBlocks(forJobId: jobId)
                do {
                    let plans = try await appState.apiClient.listPlans(jobId: jobId)
                    latestPlans = plans
                    if let first = plans.first {
                        routeHeaderSummary = first.payload.routeSummary
                        constraintHeaderSummary = "\(first.payload.totalDays)天 · \(plans.count)套方案"
                    }
                    messages.append(AgentMessageItem(
                        role: "ASSISTANT",
                        content: "为你整理了 \(plans.count) 套方案",
                        blocks: [
                            AgentBlockItem(blockType: "PLAN_CANDIDATE_LIST", content: .planCandidateList(
                                jobId: jobId,
                                summary: "为你整理了 \(plans.count) 套方案",
                                plans: plans
                            )),
                            AgentBlockItem(blockType: "FOLLOWUP_SUGGESTIONS", content: .followupSuggestions(defaultFollowups()))
                        ]
                    ))
                } catch {
                    appState.apiClient.reportClientError(
                        module: "CLIENT_DECODE",
                        errorCode: String((error as NSError).code),
                        message: "方案列表加载失败: \(error.localizedDescription)",
                        requestPath: "/api/v1/planning/jobs/\(jobId)/plans",
                        conversationId: conversationId,
                        stackTrace: String(describing: error)
                    )
                    messages.append(AgentMessageItem(
                        role: "ASSISTANT",
                        content: "方案加载遇到了一点问题",
                        blocks: [
                            AgentBlockItem(
                                blockType: "ERROR_STATUS",
                                content: .errorStatus(
                                    icon: "wifi.exclamationmark",
                                    title: "方案加载遇到了一点问题",
                                    subtitle: "旅行条件已保留，点击下方按钮即可重新加载。",
                                    canRetry: true
                                )
                            )
                        ]
                    ))
                }
                return
            }
            if sseFinishedTerminal { break }
            try? await Task.sleep(nanoseconds: 250_000_000)
        }
        messages.append(AgentMessageItem(
            role: "ASSISTANT",
            content: "AI 繁忙，请稍后再试",
            blocks: [
                AgentBlockItem(
                    blockType: "ERROR_STATUS",
                    content: .errorStatus(
                        icon: "clock.arrow.circlepath",
                        title: "AI 繁忙，请稍后再试",
                        subtitle: "本次规划耗时较长，条件已保留，点击下方按钮重试。",
                        canRetry: true
                    )
                )
            ]
        ))
    }

    private func removeProgressBlocks(forJobId jobId: String) {
        for idx in messages.indices.reversed() {
            messages[idx].blocks.removeAll { block in
                if case .planningProgress(let jid, _, _, _) = block.content {
                    return jid == jobId || jid.isEmpty
                }
                return false
            }
            if messages[idx].blocks.isEmpty {
                messages.remove(at: idx)
            }
        }
    }

    // MARK: - Built-in Offline Interactive Agent Engine (matches backend MVC rules)
    private func runOfflineDemoTurn(text: String?, widgetResponse: [String: Any]?) async {
        if let wr = widgetResponse {
            let field = wr["field"] as? String ?? ""
            if field == "origin", let val = wr["value"] as? String {
                localIntent.origin = val
            } else if field == "mustVisit", let vals = wr["values"] as? [String] {
                for v in vals where !localIntent.mustVisit.contains(v) {
                    localIntent.mustVisit.append(v)
                }
            } else if field == "dateRange" {
                localIntent.startDate = wr["startDate"] as? String
                localIntent.endDate = wr["endDate"] as? String
                localIntent.days = wr["days"] as? Int
            }
        }

        if let text {
            parseOfflineNaturalLanguage(text)
        }

        updateHeaderSummary()

        // 1. Missing Origin -> Emit Map Location Picker Widget!
        if localIntent.origin == nil {
            messages.append(AgentMessageItem(
                role: "ASSISTANT",
                content: "请先在地图上选择你的出发城市",
                blocks: [
                    buildLocalIntentSummaryBlock("等待选择出发地"),
                    AgentBlockItem(blockType: "TEXT", content: .text("收到啦！在帮你规划路线前，请先选一下你的出发城市：")),
                    AgentBlockItem(blockType: "WIDGET_LOCATION_PICKER", content: .locationPicker(
                        field: "origin",
                        title: "选择出发城市",
                        subtitle: "点击地图标点或下方快捷城市，无需打字",
                        multiSelect: false,
                        allowCurrentLocation: true,
                        cities: DemoCatalog.cities
                    ))
                ]
            ))
            return
        }

        // 2. Missing Must-Visit Destinations -> Emit Multi-Select Map Picker!
        if localIntent.mustVisit.isEmpty {
            messages.append(AgentMessageItem(
                role: "ASSISTANT",
                content: "请选择你想去的城市",
                blocks: [
                    buildLocalIntentSummaryBlock("等待选择目的地"),
                    AgentBlockItem(blockType: "TEXT", content: .text("从 \(localIntent.origin!) 出发很方便！这次最想去哪些城市呢？")),
                    AgentBlockItem(blockType: "WIDGET_LOCATION_PICKER", content: .locationPicker(
                        field: "mustVisit",
                        title: "在地图上选择目的地（可多选）",
                        subtitle: "点选城市即可加入必去清单",
                        multiSelect: true,
                        allowCurrentLocation: false,
                        cities: DemoCatalog.cities
                    ))
                ]
            ))
            return
        }

        // 3. Missing Date / Days -> Emit Calendar Date Picker Widget!
        if localIntent.days == nil {
            messages.append(AgentMessageItem(
                role: "ASSISTANT",
                content: "请选择出发日期和游玩天数",
                blocks: [
                    buildLocalIntentSummaryBlock("等待选择日期"),
                    AgentBlockItem(blockType: "TEXT", content: .text("目的地已记好！请选择预计出发日期或游玩天数：")),
                    AgentBlockItem(blockType: "WIDGET_DATE_PICKER", content: .datePicker(
                        field: "dateRange",
                        title: "选择出行日期与天数",
                        subtitle: "可在日历选起止日期，或直接点选快捷天数",
                        defaultStartDate: "2026-12-18",
                        presets: [
                            DatePreset(label: "周末 2 天", days: 2),
                            DatePreset(label: "小长假 3 天", days: 3),
                            DatePreset(label: "经典 5 天", days: 5),
                            DatePreset(label: "深度 7 天", days: 7)
                        ]
                    ))
                ]
            ))
            return
        }

        // 4. All required slots ready -> Animate Planning Progress & produce structured Route Cards!
        let jobId = "job_local_\(Int(Date().timeIntervalSince1970))"
        let stages = [
            PlanningStageItem(code: "PARSE_INTENT", label: "解析需求"),
            PlanningStageItem(code: "VERIFY_PLACES", label: "核实地点"),
            PlanningStageItem(code: "QUERY_TRANSPORT", label: "查询交通"),
            PlanningStageItem(code: "OPTIMIZE_ROUTES", label: "计算顺路方案"),
            PlanningStageItem(code: "BUILD_CANDIDATES", label: "整理推荐卡片")
        ]
        let progressMsgId = UUID().uuidString
        messages.append(AgentMessageItem(
            id: progressMsgId,
            role: "ASSISTANT",
            content: "正在规划多套方案…",
            blocks: [
                buildLocalIntentSummaryBlock("条件齐全 · 规划中"),
                AgentBlockItem(blockType: "PLANNING_PROGRESS", content: .planningProgress(
                    jobId: jobId, stage: "VERIFY_PLACES", message: "正在核实城际高铁与顺路候选城市…", stages: stages
                ))
            ]
        ))

        try? await Task.sleep(nanoseconds: 550_000_000)

        let plans = generateOfflinePlans(jobId: jobId)
        latestPlans = plans
        messages.append(AgentMessageItem(
            role: "ASSISTANT",
            content: "为你生成了 \(plans.count) 套旅行方案",
            blocks: [
                AgentBlockItem(blockType: "PLAN_CANDIDATE_LIST", content: .planCandidateList(
                    jobId: jobId,
                    summary: "为你生成了 \(plans.count) 套差异化方案，可逐个点击看详情、移除顺路城市或直接选定：",
                    plans: plans
                )),
                AgentBlockItem(blockType: "FOLLOWUP_SUGGESTIONS", content: .followupSuggestions(defaultFollowups()))
            ]
        ))
    }

    private func parseOfflineNaturalLanguage(_ text: String) {
        for city in DemoCatalog.cities {
            if text.contains("从\(city.name)") {
                localIntent.origin = city.name
            }
        }
        for city in DemoCatalog.cities {
            if text.contains("不去\(city.name)") || text.contains("排除\(city.name)") {
                if !localIntent.excluded.contains(city.name) {
                    localIntent.excluded.append(city.name)
                }
                localIntent.mustVisit.removeAll { $0 == city.name }
            } else if text.contains(city.name), city.name != localIntent.origin, !localIntent.excluded.contains(city.name) {
                if !localIntent.mustVisit.contains(city.name) {
                    localIntent.mustVisit.append(city.name)
                }
            }
        }
        if let match = text.range(of: #"(\d{1,2})\s*[天日]"#, options: .regularExpression) {
            let digits = text[match].filter(\.isNumber)
            if let d = Int(digits) { localIntent.days = d }
        } else if text.contains("五天") { localIntent.days = 5 }
        else if text.contains("三天") { localIntent.days = 3 }
        else if text.contains("一周") || text.contains("七天") { localIntent.days = 7 }
        else if text.contains("周末") || text.contains("两天") { localIntent.days = 2 }

        if text.contains("不坐飞机") || text.contains("高铁") {
            if !localIntent.forbiddenModes.contains("FLIGHT") {
                localIntent.forbiddenModes.append("FLIGHT")
            }
        }
        if text.contains("轻松") || text.contains("慢") { localIntent.pace = "RELAXED" }
        if text.contains("预算再降") || text.contains("省钱") {
            localIntent.budgetMax = (localIntent.budgetMax ?? 2800) * 0.8
        }
    }

    private func updateHeaderSummary() {
        let origin = localIntent.origin ?? "待选出发地"
        let dest = localIntent.mustVisit.isEmpty ? "待选目的地" : localIntent.mustVisit.joined(separator: " · ")
        routeHeaderSummary = "\(origin) → \(dest)"
        var parts: [String] = []
        if let d = localIntent.days { parts.append("\(d)天") }
        if localIntent.forbiddenModes.contains("FLIGHT") { parts.append("不坐飞机") }
        if localIntent.pace == "RELAXED" { parts.append("轻松节奏") }
        constraintHeaderSummary = parts.isEmpty ? "点击卡片快速补充" : parts.joined(separator: " · ")
    }

    private func buildLocalIntentSummaryBlock(_ badge: String) -> AgentBlockItem {
        var chips: [IntentChip] = []
        if let o = localIntent.origin {
            chips.append(IntentChip(key: "origin", label: "出发 · \(o)", tone: "primary", removable: false))
        }
        if !localIntent.mustVisit.isEmpty {
            chips.append(IntentChip(key: "must", label: "必去 · \(localIntent.mustVisit.joined(separator: "、"))", tone: "primary", removable: false))
        }
        if !localIntent.excluded.isEmpty {
            chips.append(IntentChip(key: "ex", label: "排除 · \(localIntent.excluded.joined(separator: "、"))", tone: "neutral", removable: true))
        }
        if let d = localIntent.days {
            chips.append(IntentChip(key: "days", label: "\(d)天", tone: "secondary", removable: false))
        }
        if localIntent.forbiddenModes.contains("FLIGHT") {
            chips.append(IntentChip(key: "noflight", label: "不坐飞机 · 高铁", tone: "neutral", removable: true))
        }
        chips.append(IntentChip(key: "travelers", label: "默认 \(localIntent.travelers) 人 · 可修改", tone: "warning", removable: false))
        return AgentBlockItem(blockType: "INTENT_SUMMARY", content: .intentSummary(title: "已理解你的旅行条件", statusBadge: badge, chips: chips))
    }

    private func generateOfflinePlans(jobId: String) -> [PlanCandidate] {
        let originName = localIntent.origin ?? "武汉"
        let dests = localIntent.mustVisit.isEmpty ? ["成都", "重庆"] : localIntent.mustVisit
        let days = localIntent.days ?? 5
        let nights = max(1, days - 1)
        let originPlace = DemoCatalog.cities.first { $0.name == originName } ?? DemoCatalog.cities[0]

        func makeNode(_ key: String, _ name: String, role: String, source: String, nights: Int) -> PlanNode {
            let p = DemoCatalog.cities.first { $0.name == name } ?? originPlace
            return PlanNode(
                key: key, cityCode: p.cityCode, name: p.name, province: p.province,
                role: role, source: source, required: source == "user_intent", stayNights: nights,
                latitude: p.latitude, longitude: p.longitude, crs: "GCJ-02",
                highlights: p.highlights, recommendationReason: source == "ai_recommended" ? "顺路高铁仅多花 50 分钟，适合深度美食打卡" : nil,
                detourMinutes: source == "ai_recommended" ? 50 : nil,
                detourBudgetDelta: source == "ai_recommended" ? 260 : nil,
                coverImageUrl: nil
            )
        }

        func makeLegs(_ nodes: [PlanNode]) -> [PlanLeg] {
            guard nodes.count >= 2 else { return [] }
            return (0..<(nodes.count - 1)).map { i in
                let a = nodes[i], b = nodes[i + 1]
                return PlanLeg(
                    key: "l\(i + 1)", fromKey: a.key, toKey: b.key, fromName: a.name, toName: b.name,
                    mode: "RAIL", fromStation: "\(a.name)站", toStation: "\(b.name)东站",
                    durationMinutes: i == 0 ? 310 : 85, transferBufferMinutes: 35,
                    priceMin: i == 0 ? 380 : 96, priceMax: i == 0 ? 460 : 145,
                    verification: "VERIFIED_REFERENCE", geometryType: "SCHEMATIC"
                )
            }
        }

        // Plan 1: En-route Depth (if Chengdu/Chongqing included and days >= 4)
        var result: [PlanCandidate] = []
        if dests.contains("成都") && days >= 4 && !localIntent.excluded.contains("乐山") {
            var depthNodes = [makeNode("n1", originName, role: "ORIGIN", source: "user_intent", nights: 0)]
            for (idx, d) in dests.enumerated() {
                depthNodes.append(makeNode("n\(idx + 2)", d, role: "VISIT", source: "user_intent", nights: max(1, (nights - 1) / dests.count)))
                if d == "成都" {
                    depthNodes.append(makeNode("n_rec_511100", "乐山", role: "VISIT", source: "ai_recommended", nights: 1))
                }
            }
            let legs = makeLegs(depthNodes)
            let summary = depthNodes.map(\.name).joined(separator: " → ")
            result.append(PlanCandidate(
                planId: "plan_depth_\(Int(Date().timeIntervalSince1970))",
                jobId: jobId,
                strategy: "EN_ROUTE_DEPTH",
                validationState: "VERIFIED",
                state: "CANDIDATE",
                payload: PlanPayload(
                    schemaVersion: 1, intentVersion: 1, strategy: "EN_ROUTE_DEPTH", strategyLabel: "顺路深度方案",
                    title: summary, routeSummary: summary,
                    reasonSummary: "顺路串联乐山大佛与地道美食，成都至乐山高铁仅多花 50 分钟，不压缩必去城市核心行程。",
                    tripMode: localIntent.returnMode, totalDays: days, totalNights: nights,
                    totalTravelMinutes: 480, transferCount: max(0, legs.count - 1), paceLabel: "适中",
                    startDate: localIntent.startDate ?? "2026-12-18", endDate: localIntent.endDate ?? "2026-12-22",
                    recommendedExtraCityCount: 1, score: 93.5, nodes: depthNodes, legs: legs,
                    budget: BudgetBreakdown(currency: "CNY", scope: "PER_PERSON", transportMin: 630, transportMax: 790, hotelMin: 1280, hotelMax: 1680, foodAndTicketMin: 770, foodAndTicketMax: 1050, totalMin: 2680, totalMax: 3520, complete: true),
                    warnings: ["铁路时刻与余票请以 12306 官方实时查询为准"],
                    verificationLabel: "已核实参考"
                )
            ))
        }

        // Plan 2: Direct Efficiency
        var directNodes = [makeNode("n1", originName, role: "ORIGIN", source: "user_intent", nights: 0)]
        for (idx, d) in dests.enumerated() {
            directNodes.append(makeNode("n\(idx + 2)", d, role: "VISIT", source: "user_intent", nights: max(1, nights / dests.count)))
        }
        let directLegs = makeLegs(directNodes)
        let directSummary = directNodes.map(\.name).joined(separator: " → ")
        result.append(PlanCandidate(
            planId: "plan_eff_\(Int(Date().timeIntervalSince1970))",
            jobId: jobId,
            strategy: "EFFICIENCY",
            validationState: "VERIFIED",
            state: "CANDIDATE",
            payload: PlanPayload(
                schemaVersion: 1, intentVersion: 1, strategy: "EFFICIENCY", strategyLabel: "直达效率方案",
                title: directSummary, routeSummary: directSummary,
                reasonSummary: "全程直达不绕路，换乘次数最少，留给必去城市与休闲打卡的时间更充裕。",
                tripMode: localIntent.returnMode, totalDays: days, totalNights: nights,
                totalTravelMinutes: 395, transferCount: max(0, directLegs.count - 1), paceLabel: "轻松",
                startDate: localIntent.startDate ?? "2026-12-18", endDate: localIntent.endDate ?? "2026-12-22",
                recommendedExtraCityCount: 0, score: 91.5, nodes: directNodes, legs: directLegs,
                budget: BudgetBreakdown(currency: "CNY", scope: "PER_PERSON", transportMin: 520, transportMax: 660, hotelMin: 1180, hotelMax: 1520, foodAndTicketMin: 720, foodAndTicketMax: 980, totalMin: 2420, totalMax: 3160, complete: true),
                warnings: ["铁路时刻与余票请以 12306 官方实时查询为准"],
                verificationLabel: "已核实参考"
            )
        ))

        // Plan 3: Budget / Comfort
        result.append(PlanCandidate(
            planId: "plan_budget_\(Int(Date().timeIntervalSince1970))",
            jobId: jobId,
            strategy: "BUDGET_COMFORT",
            validationState: "VERIFIED",
            state: "CANDIDATE",
            payload: PlanPayload(
                schemaVersion: 1, intentVersion: 1, strategy: "BUDGET_COMFORT", strategyLabel: "高性价比方案",
                title: directSummary, routeSummary: directSummary,
                reasonSummary: "优选高性价比动车班次与核心地铁商圈住宿，兼顾舒适度与预算控制。",
                tripMode: localIntent.returnMode, totalDays: days, totalNights: nights,
                totalTravelMinutes: 420, transferCount: max(0, directLegs.count - 1), paceLabel: "轻松",
                startDate: localIntent.startDate ?? "2026-12-18", endDate: localIntent.endDate ?? "2026-12-22",
                recommendedExtraCityCount: 0, score: 90.0, nodes: directNodes, legs: directLegs,
                budget: BudgetBreakdown(currency: "CNY", scope: "PER_PERSON", transportMin: 460, transportMax: 580, hotelMin: 920, hotelMax: 1240, foodAndTicketMin: 640, foodAndTicketMax: 860, totalMin: 2020, totalMax: 2680, complete: true),
                warnings: ["铁路时刻与余票请以 12306 官方实时查询为准"],
                verificationLabel: "已核实参考"
            )
        ))

        return result
    }

    private func defaultFollowups() -> [FollowupSuggestion] {
        [
            FollowupSuggestion(label: "预算再降一点", prompt: "预算再降一点，帮我控制花费"),
            FollowupSuggestion(label: "节奏更轻松", prompt: "行程安排轻松点，不想早起"),
            FollowupSuggestion(label: "不坐飞机", prompt: "全程不坐飞机，优先高铁动车")
        ]
    }
}
