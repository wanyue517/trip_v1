package com.qinglv.trip.planning.service;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.vo.PlanCandidateVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AgentMessageBuilder {

    private final MapGateway mapGateway;
    private final ModelGateway modelGateway;

    public List<AgentBlock> buildGreetingBlocks(String latestUserText) {
        String fallback = "你好呀！我是你的轻旅规划伙伴。这次想出去散散心还是打卡美食风景？随便告诉我几个想法，或者点下面灵感聊聊～";
        String reply = fallback;
        if (modelGateway.isLiveConfigured()) {
            String systemPrompt = "你是轻旅AI旅行规划师，语气自然、温暖、像懂旅行的朋友，不要用机械客服套话。"
                    + "用户刚跟你打招呼，请用1到2句轻松自然的话回应（不超过60字），顺便温和地问一句这次想去哪玩或有什么出行想法。";
            reply = modelGateway.generateText(systemPrompt, "用户说：" + latestUserText).orElse(fallback);
        }
        return List.of(
                AgentBlock.builder()
                        .blockId(nextBlockId())
                        .blockType("TEXT")
                        .payload(Map.of("text", reply))
                        .build(),
                AgentBlock.builder()
                        .blockId(nextBlockId())
                        .blockType("FOLLOWUP_SUGGESTIONS")
                        .payload(Map.of("suggestions", List.of(
                                Map.of("label", "周末找个高铁2小时内的城市放松", "prompt", "周末想坐高铁2小时内去周边轻松玩2天"),
                                Map.of("label", "去成都和重庆看熊猫吃美食", "prompt", "想去成都和重庆玩5天，看大熊猫和吃美食"),
                                Map.of("label", "江南南京苏州杭州逛一圈", "prompt", "想去南京、苏州、上海玩6天，不走回头路")
                        )))
                        .build()
        );
    }

    public List<AgentBlock> buildClarificationBlocks(TravelIntent intent) {
        return buildClarificationBlocks(intent, null, List.of());
    }

    public List<AgentBlock> buildClarificationBlocks(TravelIntent intent, String latestUserText, List<String> recentHistory) {
        List<AgentBlock> blocks = new ArrayList<>();
        List<String> missing = intent.getMissingFields();

        // Always show current understood intent chips if anything has been captured
        if (hasAnyCapturedInfo(intent)) {
            blocks.add(buildIntentSummaryBlock(intent, "信息收集中"));
        }

        // Natural human-like flow: ask direction in plain text (no forced destination picker form!)
        if (missing.contains("mustVisit")) {
            String fallback = intent.getOrigin() != null
                    ? "从" + intent.getOrigin() + "出发选择挺多的，你这次大概偏向哪个方向、城市或主题（比如看海、古建、美食、自驾）？"
                    : "你心里有没有大概意向的方向、城市或主题呢？直接告诉我你的想法就行。";
            String reply = generateDynamicClarification(latestUserText, recentHistory, intent, "意向方向或城市线索", fallback);
            blocks.add(AgentBlock.builder()
                    .blockId(nextBlockId())
                    .blockType("TEXT")
                    .payload(Map.of("text", reply))
                    .build());
            return blocks;
        }

        if (missing.contains("origin")) {
            String fallback = "目的地记下啦！你打算从哪个城市出发呢？可以自动定位当前城市，也可以直接选其他出发地：";
            String reply = generateDynamicClarification(latestUserText, recentHistory, intent, "出发城市（提醒可一键使用当前定位或自行更换）", fallback);
            blocks.add(AgentBlock.builder()
                    .blockId(nextBlockId())
                    .blockType("TEXT")
                    .payload(Map.of("text", reply))
                    .build());
            blocks.add(buildLocationPickerBlock("origin", "选择出发地", "", false, intent.getOrigin()));
            return blocks;
        }

        if (missing.contains("dateRange")) {
            String fallback = "路线方向已经很清晰啦～最后确认一下大概哪天出发、玩几天，我马上为你排合理路线：";
            String reply = generateDynamicClarification(latestUserText, recentHistory, intent, "出发日期或游玩天数", fallback);
            blocks.add(AgentBlock.builder()
                    .blockId(nextBlockId())
                    .blockType("TEXT")
                    .payload(Map.of("text", reply))
                    .build());
            blocks.add(buildDatePickerBlock(intent));
            return blocks;
        }

        return blocks;
    }

    public List<AgentBlock> buildConversationalQaBlocks(TravelIntent intent, String latestUserText, List<String> recentHistory) {
        return buildGroundedQaBlocks(intent, latestUserText, recentHistory, "", "", List.of());
    }

    public List<AgentBlock> buildGroundedQaBlocks(TravelIntent intent,
                                                  String latestUserText,
                                                  List<String> recentHistory,
                                                  String groundedFacts,
                                                  String directFallbackAnswer,
                                                  List<Map<String, String>> customSuggestions) {
        boolean hasFacts = groundedFacts != null && !groundedFacts.isBlank();
        String knownOrigin = (intent != null && intent.getOrigin() != null && !intent.getOrigin().isBlank())
                ? intent.getOrigin() : null;
        String originRule = knownOrigin != null
                ? "5) 系统已通过定位明确知晓用户出发地为「" + knownOrigin + "」，回答时默认按此出发地给出参考，严禁再反问用户「从哪个城市出发」或「你在哪出发」。\n"
                : "";
        String systemPrompt = hasFacts
                ? """
                  你是轻旅AI旅行顾问，像真实懂旅行的朋友一样自然、清晰地交流。
                  1) 下方「参考资料」是刚为你查好的准确信息（距离/交通/票价/天气/景点/预约/预警/节假日/当前方案），回答时必须优先完整引用这些信息，复合问题要逐项答全；
                  2) 严禁在回复中出现「数据库」「实测数据」「库内」「缓存」「系统字段」「评分/权重」等任何技术或开发术语；
                  3) 严禁编造具体实时余票、精准车次或当天临时闭馆时间；若某项实时动态信息未查到，自然提醒「以官方当天公告/实时票务为准」即可；
                  4) 对于稳定的地理与旅行常识（如气候特征、穿衣装备、美食特色），可自然补充实用建议。回复简洁清晰（不超过260字）。
                  """ + originRule
                : """
                  你是轻旅AI旅行伙伴，像真实懂旅行的朋友一样自然交流。
                  请用友好、简洁、实用的中文直接回答用户的旅行问题（不超过200字）。
                  严禁提及「数据库」「实测数据」「库内」「缓存」等技术术语；不要编造具体实时车次或精准票价，稳定地理与旅行常识可直接给出实用参考。
                  """ + originRule;
        String userPrompt = "最近对话：\n" + String.join("\n", recentHistory)
                + "\n当前行程背景：出发地=" + (knownOrigin != null ? knownOrigin : "未指定")
                + "，目的地=" + intent.getMustVisit()
                + "，天数=" + intent.getDays()
                + (hasFacts ? ("\n\n【参考资料】\n" + groundedFacts) : "")
                + "\n\n用户最新问题：" + latestUserText;

        String fallback = (directFallbackAnswer != null && !directFallbackAnswer.isBlank())
                ? directFallbackAnswer
                : "收到你的问题啦！如果你想进一步查某个城市的天气、交通比价，或直接规划行程，随时告诉我～";
        ChatStreamContext.Sink streamSink = ChatStreamContext.current();
        String answer;
        if (modelGateway.isLiveConfigured()) {
            if (streamSink != null) {
                streamSink.emitStatus("正在整理回复…");
                answer = modelGateway.streamText(systemPrompt, userPrompt, streamSink::emitDelta).orElse(fallback);
            } else {
                answer = modelGateway.generateText(systemPrompt, userPrompt).orElse(fallback);
            }
        } else {
            answer = fallback;
        }

        List<AgentBlock> result = new ArrayList<>();
        result.add(AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("TEXT")
                .payload(Map.of("text", answer))
                .build());
        if (customSuggestions != null && !customSuggestions.isEmpty()) {
            result.add(AgentBlock.builder()
                    .blockId(nextBlockId())
                    .blockType("FOLLOWUP_SUGGESTIONS")
                    .payload(Map.of("suggestions", customSuggestions))
                    .build());
        } else {
            result.add(buildFollowupSuggestionsBlock());
        }
        return result;
    }

    private String generateDynamicClarification(String latestUserText, List<String> recentHistory,
                                                TravelIntent intent, String missingSlotLabel, String fallback) {
        if (!modelGateway.isLiveConfigured() || latestUserText == null || latestUserText.isBlank()) {
            return fallback;
        }
        String systemPrompt = "你是轻旅AI旅行规划伙伴，语气自然亲切、像真人聊天，严禁说「收到啦」「已收到」等机械模板开场白。"
                + "请结合上下文用1到2句自然中文回应用户（不超过65字），并温和引导用户在下方卡片选一下「" + missingSlotLabel + "」。";
        String historyText = recentHistory == null || recentHistory.isEmpty()
                ? "无" : String.join("\n", recentHistory);
        String userPrompt = "最近对话：\n" + historyText
                + "\n用户刚说：" + latestUserText
                + "\n已了解信息：出发地=" + intent.getOrigin()
                + "，目的地=" + intent.getMustVisit()
                + "，天数=" + intent.getDays();
        return modelGateway.generateText(systemPrompt, userPrompt).orElse(fallback);
    }

    public List<AgentBlock> buildPlanningStartedBlocks(TravelIntent intent, String jobId) {
        List<AgentBlock> blocks = new ArrayList<>();
        blocks.add(buildIntentSummaryBlock(intent, "条件齐全 · 规划中"));
        Map<String, Object> progressPayload = new LinkedHashMap<>();
        progressPayload.put("jobId", jobId);
        progressPayload.put("stage", "PARSE_INTENT");
        progressPayload.put("message", "正在核实地点、查询城际交通并生成多套方案…");
        progressPayload.put("stages", List.of(
                Map.of("code", "PARSE_INTENT", "label", "解析需求"),
                Map.of("code", "VERIFY_PLACES", "label", "核实地点"),
                Map.of("code", "QUERY_TRANSPORT", "label", "查询交通"),
                Map.of("code", "OPTIMIZE_ROUTES", "label", "计算顺路方案"),
                Map.of("code", "BUILD_CANDIDATES", "label", "整理推荐卡片")
        ));
        blocks.add(AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("PLANNING_PROGRESS")
                .payload(progressPayload)
                .build());
        return blocks;
    }

    public List<AgentBlock> buildCandidateResultBlocks(TravelIntent intent, String jobId, List<PlanCandidateVO> plans) {
        List<AgentBlock> blocks = new ArrayList<>();
        blocks.add(buildIntentSummaryBlock(intent, "已核实参考"));

        Map<String, Object> listPayload = new LinkedHashMap<>();
        listPayload.put("jobId", jobId);
        listPayload.put("summary", "为你生成了 " + plans.size() + " 套差异化方案，可点击卡片查看详情、对比或直接选定：");
        listPayload.put("plans", plans);
        blocks.add(AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("PLAN_CANDIDATE_LIST")
                .payload(listPayload)
                .build());

        Map<String, Object> followupPayload = new LinkedHashMap<>();
        followupPayload.put("suggestions", List.of(
                Map.of("label", "预算再降一点", "prompt", "预算再降一点，控制在更省钱的区间"),
                Map.of("label", "节奏更轻松", "prompt", "行程节奏安排轻松点，不想太赶"),
                Map.of("label", "不坐飞机", "prompt", "全程不坐飞机，优先高铁动车")
        ));
        blocks.add(AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("FOLLOWUP_SUGGESTIONS")
                .payload(followupPayload)
                .build());
        return blocks;
    }

    private AgentBlock buildIntentSummaryBlock(TravelIntent intent, String statusBadge) {
        List<Map<String, Object>> chips = new ArrayList<>();
        if (intent.getOrigin() != null) {
            chips.add(Map.of("key", "origin", "label", "出发 · " + intent.getOrigin(), "tone", "primary", "removable", false));
        }
        if ("OPEN_JAW".equalsIgnoreCase(intent.getReturnMode())) {
            if (intent.getEndCity() != null && !intent.getEndCity().isBlank()) {
                chips.add(Map.of("key", "endCity", "label", "终点 · " + intent.getEndCity(), "tone", "secondary", "removable", true));
            } else {
                chips.add(Map.of("key", "returnMode", "label", "单程 · 不返程", "tone", "neutral", "removable", true));
            }
        } else {
            chips.add(Map.of("key", "returnMode", "label", "往返 · 含返程", "tone", "secondary", "removable", false));
        }
        if (intent.getMustVisit() != null && !intent.getMustVisit().isEmpty()) {
            chips.add(Map.of("key", "mustVisit", "label", "必去 · " + String.join("、", intent.getMustVisit()), "tone", "primary", "removable", false));
        }
        if (intent.getExcluded() != null && !intent.getExcluded().isEmpty()) {
            chips.add(Map.of("key", "excluded", "label", "排除 · " + String.join("、", intent.getExcluded()), "tone", "neutral", "removable", true));
        }
        if (intent.getDays() != null) {
            String dateLabel = intent.getStartDate() != null
                    ? intent.getStartDate() + " 起 · " + intent.getDays() + "天"
                    : intent.getDays() + "天";
            chips.add(Map.of("key", "dateRange", "label", dateLabel, "tone", "secondary", "removable", false));
        }
        if (intent.getForbiddenModes() != null && intent.getForbiddenModes().contains("FLIGHT")) {
            chips.add(Map.of("key", "forbiddenFlight", "label", "不坐飞机 · 高铁优先", "tone", "neutral", "removable", true));
        }
        if (intent.getBudgetMax() != null) {
            chips.add(Map.of("key", "budget", "label", "预算 ≤ ¥" + intent.getBudgetMax().intValue(), "tone", "secondary", "removable", true));
        }
        if (Boolean.TRUE.equals(intent.getTravelersAssumed())) {
            chips.add(Map.of("key", "travelers", "label", "默认 1 人 · 可修改", "tone", "warning", "removable", false));
        } else if (intent.getTravelers() != null) {
            chips.add(Map.of("key", "travelers", "label", intent.getTravelers() + " 人同行", "tone", "secondary", "removable", false));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("title", "已理解你的旅行条件");
        payload.put("statusBadge", statusBadge);
        payload.put("chips", chips);
        payload.put("assumptions", intent.getAssumptions());
        return AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("INTENT_SUMMARY")
                .payload(payload)
                .build();
    }

    private AgentBlock buildLocationPickerBlock(String field, String title, String subtitle,
                                                boolean multiSelect, String selectedValue) {
        List<PlaceCandidate> cities = mapGateway.listPopularCities();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("field", field);
        payload.put("title", title);
        payload.put("subtitle", subtitle);
        payload.put("multiSelect", multiSelect);
        payload.put("allowCurrentLocation", "origin".equals(field));
        payload.put("selectedValue", selectedValue);
        payload.put("cities", cities);
        return AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("WIDGET_LOCATION_PICKER")
                .payload(payload)
                .build();
    }

    private AgentBlock buildDatePickerBlock(TravelIntent intent) {
        LocalDate nextWeekend = LocalDate.now().plusDays(7);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("field", "dateRange");
        payload.put("title", "选择出行日期");
        payload.put("subtitle", "");
        payload.put("defaultStartDate", intent.getStartDate() != null ? intent.getStartDate() : nextWeekend.toString());
        payload.put("quickPresets", List.of(
                Map.of("label", "周末 2 天", "days", 2),
                Map.of("label", "小长假 3 天", "days", 3),
                Map.of("label", "经典 5 天", "days", 5),
                Map.of("label", "深度 7 天", "days", 7)
        ));
        return AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("WIDGET_DATE_PICKER")
                .payload(payload)
                .build();
    }

    private boolean hasAnyCapturedInfo(TravelIntent intent) {
        return (intent.getOrigin() != null && !intent.getOrigin().isBlank())
                || (intent.getMustVisit() != null && !intent.getMustVisit().isEmpty())
                || intent.getDays() != null
                || intent.getBudgetMax() != null;
    }

    private AgentBlock buildFollowupSuggestionsBlock() {
        return AgentBlock.builder()
                .blockId(nextBlockId())
                .blockType("FOLLOWUP_SUGGESTIONS")
                .payload(Map.of("suggestions", List.of(
                        Map.of("label", "帮我按这个条件规划路线", "prompt", "按现在的条件直接帮我生成路线方案"),
                        Map.of("label", "预算控制在 2500 以内", "prompt", "把预算控制在2500元以内重新规划"),
                        Map.of("label", "节奏更轻松一些", "prompt", "把行程节奏调轻松一点")
                )))
                .build();
    }

    private String nextBlockId() {
        return "blk_" + UUID.randomUUID().toString().substring(0, 8);
    }
}
