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

    public List<AgentBlock> buildClarificationBlocks(TravelIntent intent) {
        return buildClarificationBlocks(intent, null);
    }

    public List<AgentBlock> buildClarificationBlocks(TravelIntent intent, String latestUserText) {
        List<AgentBlock> blocks = new ArrayList<>();
        List<String> missing = intent.getMissingFields();

        // Always show current understood intent chips if anything has been captured
        if (hasAnyCapturedInfo(intent)) {
            blocks.add(buildIntentSummaryBlock(intent, "部分信息待补充"));
        }

        // Prioritize one crisp interactive widget per missing key slot (never ask user to type walls of text)
        if (missing.contains("origin")) {
            String reply = generateDynamicClarification(
                    latestUserText, intent, "出发城市",
                    "收到啦！在帮你规划路线前，请先选一下你的出发城市：");
            blocks.add(AgentBlock.builder()
                    .blockId(nextBlockId())
                    .blockType("TEXT")
                    .payload(Map.of("text", reply))
                    .build());
            blocks.add(buildLocationPickerBlock("origin", "选择出发城市", "点击地图标点或下方城市快捷选定", false, intent.getOrigin()));
            return blocks;
        }

        if (missing.contains("mustVisit")) {
            String reply = generateDynamicClarification(
                    latestUserText, intent, "想去的目的地城市",
                    "从 " + intent.getOrigin() + " 出发很方便！这次最想去哪些城市呢？");
            blocks.add(AgentBlock.builder()
                    .blockId(nextBlockId())
                    .blockType("TEXT")
                    .payload(Map.of("text", reply))
                    .build());
            blocks.add(buildLocationPickerBlock("mustVisit", "在地图上选择目的地（可多选）", "点选城市即可加入必去清单", true, null));
            return blocks;
        }

        if (missing.contains("dateRange")) {
            String reply = generateDynamicClarification(
                    latestUserText, intent, "出发日期或游玩天数",
                    "目的地已记好！请选择预计出发日期或游玩天数：");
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

    public List<AgentBlock> buildConversationalQaBlocks(TravelIntent intent, String latestUserText) {
        String systemPrompt = "你是轻旅AI旅行规划助手。请用友好、简洁、实用的中文直接回答用户的旅行咨询（不超过180字），不编造具体实时票价或精准车次。";
        String userPrompt = "当前行程背景：出发地=" + intent.getOrigin()
                + "，目的地=" + intent.getMustVisit()
                + "，天数=" + intent.getDays()
                + "\n用户提问：" + latestUserText;
        String answer = modelGateway.generateText(systemPrompt, userPrompt)
                .orElse("已收到你的问题！如果你想继续调整路线、增减城市或修改天数，可以直接告诉我。");
        return List.of(
                AgentBlock.builder()
                        .blockId(nextBlockId())
                        .blockType("TEXT")
                        .payload(Map.of("text", answer))
                        .build(),
                buildFollowupSuggestionsBlock()
        );
    }

    private String generateDynamicClarification(String latestUserText, TravelIntent intent,
                                                String missingSlotLabel, String fallback) {
        if (!modelGateway.isLiveConfigured() || latestUserText == null || latestUserText.isBlank()) {
            return fallback;
        }
        String systemPrompt = "你是轻旅AI旅行助手。请用1到2句自然亲切的中文回应用户的话（不超过60字），"
                + "并引导用户直接点击下方的交互卡片选择「" + missingSlotLabel + "」，不要让用户打字输入一大段信息。";
        String userPrompt = "用户刚说：" + latestUserText
                + "\n已识别信息：出发地=" + intent.getOrigin()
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
        payload.put("title", "选择出行日期与天数");
        payload.put("subtitle", "可在日历选起止日期，或直接点选快捷天数");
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
