package com.qinglv.trip.planning.strategy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.CityTagDiscoveryService;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Unified 2D (Stage x Domain) Intent Router with Commitment Gate:
 * 1) Classifies user input into (IntentMode, QueryDomain, hasPlanningCommitment).
 * 2) Enforces the Commitment Gate: unless the user explicitly commits to planning/discovery
 *    (duration, planning verb, widget action, or plan modification), informational queries ALWAYS
 *    route to TRAVEL_QA with an exact QueryDomain — never misrouting into route cards or PlanningJob.
 * 3) Supports both live LLM structured JSON routing and deterministic domain routing fallback.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiIntentClassifier {

    private static final List<String> OUT_OF_SCOPE_TOKENS = List.of(
            "写代码", "python", "java", "爬虫", "算法题", "股票", "涨跌", "基金", "比特币",
            "高数", "微积分", "写论文", "翻译这段代码", "sql语句", "抢票", "代购"
    );

    private static final List<String> OUTBOUND_TOKENS = List.of(
            "日本", "东京", "大阪", "京都", "北海道", "韩国", "首尔", "济州岛",
            "泰国", "曼谷", "普吉", "清迈", "新加坡", "马来西亚", "越南", "巴厘岛",
            "马尔代夫", "欧洲", "巴黎", "伦敦", "瑞士", "意大利", "美国", "澳洲", "澳大利亚", "出国", "出境"
    );

    private static final List<String> GEO_REGIONS = List.of(
            "西北", "东北", "西南", "华东", "华南", "华北", "华中"
    );

    private static final List<String> REGION_KEYWORDS = List.of(
            "黑龙江", "内蒙古", "新疆", "西藏", "宁夏", "广西",
            "山西", "云南", "四川", "川西", "江浙沪", "江南", "青海", "甘肃", "贵州",
            "福建", "山东", "东北", "西北", "西南", "华东", "华南", "华北", "华中",
            "海南", "潮汕", "湘西", "甘南", "皖南",
            "吉林", "辽宁", "陕西", "河南", "河北", "湖北", "湖南", "广东", "江苏", "浙江", "安徽", "江西"
    );

    private static final Set<String> GREETING_EXACT = Set.of(
            "你好", "您好", "嗨", "哈喽", "在吗", "hi", "hello", "早上好", "下午好", "晚上好", "你好呀", "谢谢", "感谢"
    );

    private final List<IntentModeStrategy> strategies;
    private final ModelGateway modelGateway;
    private final CityMasterService cityMasterService;
    private final CityTagDiscoveryService cityTagDiscoveryService;
    private final ObjectMapper objectMapper;

    public IntentClassification classify(AgentSkill.SkillContext ctx) {
        boolean hasWidget = ctx.getWidgetResponse() != null && !ctx.getWidgetResponse().isEmpty();
        if (hasWidget) {
            boolean ignoreWarn = Boolean.TRUE.equals(ctx.getWidgetResponse().get("ignoreFeasibilityWarning"));
            return IntentClassification.of(ignoreWarn ? IntentMode.INSIST_PLAN : IntentMode.PLAN_OR_REFINE);
        }

        String text = ctx.getLatestUserText() == null ? "" : ctx.getLatestUserText().trim();
        if (text.isBlank()) {
            return IntentClassification.of(IntentMode.CASUAL_CHAT);
        }

        // 0. Fast zero-latency guards (out-of-scope, exact greetings, insist)
        String lower = text.toLowerCase();
        if (OUT_OF_SCOPE_TOKENS.stream().anyMatch(lower::contains)) {
            return IntentClassification.of(IntentMode.UNSUPPORTED);
        }
        String normGreet = lower.replaceAll("[!！?？.,，。~～\\s]", "");
        if (normGreet.length() <= 10 && GREETING_EXACT.contains(normGreet)) {
            return IntentClassification.of(IntentMode.CASUAL_CHAT);
        }
        if (text.contains("仍然") || text.contains("坚持") || text.contains("照样")) {
            return IntentClassification.of(IntentMode.INSIST_PLAN);
        }

        // 0.3 Recommendation-stage multi-turn refinement ("换一批 / 不太喜欢 / 不想去太原 / 包含小西天")
        if (ctx.isRecommendRefinementRequested() && ctx.getActiveRecommendRegion() != null) {
            return new IntentClassification(IntentMode.DISCOVER_DESTINATION, false, ctx.getActiveRecommendRegion(), 0.98);
        }

        // 0.5 DB-First Loop / Nearby Self-Drive Discovery Guard:
        // Requests like "西安附近的自驾环线" / "成都周边自驾" MUST route to DB-backed DISCOVER_DESTINATION
        // (kb_classic_route + kb_city_profile) instead of pure free-text LLM Q&A!
        boolean asksLoopOrNearbySelfDrive = (text.contains("环线") || text.contains("环岛")
                || (text.contains("自驾") && (text.contains("附近") || text.contains("周边") || text.contains("路线") || text.contains("线路"))))
                && (ctx.getMergedIntent() == null
                || ctx.getMergedIntent().getMustVisit() == null
                || ctx.getMergedIntent().getMustVisit().isEmpty());
        if (asksLoopOrNearbySelfDrive) {
            String origin = ctx.getMergedIntent() != null && ctx.getMergedIntent().getOrigin() != null
                    ? ctx.getMergedIntent().getOrigin() : ctx.getCurrentCity();
            String label = (origin != null && !origin.isBlank() ? origin + "附近" : "") + "自驾环线";
            return new IntentClassification(IntentMode.DISCOVER_DESTINATION, false, label, 0.96);
        }

        // 1. Evaluate Commitment Gate & Domain deterministically
        boolean hasCommitment = hasExplicitPlanningCommitment(text);
        QueryDomain detectedDomain = detectQueryDomain(text);

        // Hard Commitment Gate for pure L1 Knowledge Consultation (OUTBOUND / TRANSPORT / BUDGET / PLAN_COMPARE always QA;
        // WEATHER / TRENDING / POI_FACT / REGION_CITIES / CITY_ATTR are QA whenever user did NOT express planning commitment)
        if (detectedDomain == QueryDomain.OUTBOUND
                || detectedDomain == QueryDomain.PLAN_COMPARE
                || (!hasCommitment && (detectedDomain == QueryDomain.TRANSPORT || detectedDomain == QueryDomain.BUDGET))) {
            return IntentClassification.qa(detectedDomain, 0.96);
        }
        if (!hasCommitment && detectedDomain != null) {
            return IntentClassification.qa(detectedDomain, 0.92);
        }

        // 2. Primary AI structured 2D classification when live LLM is configured
        if (modelGateway.isLiveConfigured()) {
            Optional<IntentClassification> llmResult = classifyWithLlm(ctx, text, hasCommitment, detectedDomain);
            if (llmResult.isPresent()) {
                return applyCommitmentGate(llmResult.get(), text, hasCommitment, detectedDomain);
            }
        }

        // 3. Deterministic fallback (offline/mock/test or transient LLM failure)
        return classifyDeterministically(ctx, text, hasCommitment, detectedDomain);
    }

    /**
     * Commitment Gate: checks whether user explicitly wants route discovery/planning rather than pure Q&A.
     */
    boolean hasExplicitPlanningCommitment(String text) {
        boolean hasPlanningVerb = text.contains("规划") || text.contains("排一下") || text.contains("排个")
                || text.contains("安排行程") || text.contains("安排路线") || text.contains("生成方案")
                || text.contains("帮我排") || text.contains("做攻略") || text.contains("出个方案")
                || text.contains("出路线") || text.contains("帮我定")
                || text.contains("推荐几条") || text.contains("推荐路线") || text.contains("推荐条路线");
        boolean hasTripDuration = text.matches(".*[1-9一二两三四五六七八九十]\\s*(?:天|日游|日行程|晚).*");
        boolean isBudgetQuestion = text.contains("多少") || text.contains("大概") || text.contains("一般")
                || text.contains("吗") || text.contains("?") || text.contains("？");
        boolean hasBudgetRefineVerb = !isBudgetQuestion && (
                text.contains("预算再降") || text.contains("预算降") || text.contains("压低预算")
                || text.contains("控制花费") || text.contains("控制预算") || text.contains("便宜点")
                || text.contains("便宜一点") || text.contains("省钱点") || text.contains("省点钱")
                || text.contains("预算改") || text.contains("改穷游"));
        boolean hasPlanModifyVerb = hasBudgetRefineVerb
                || text.contains("不要飞机") || text.contains("不坐飞机") || text.contains("不要高铁")
                || text.contains("还是看看直飞") || text.contains("改坐") || text.contains("换个方向")
                || text.contains("加一天") || text.contains("减一天") || text.contains("删掉")
                || text.contains("不用返程") || text.contains("不返程") || text.contains("单程")
                || text.contains("要返程") || text.contains("结束") || text.contains("终点")
                || text.contains("选第") || text.contains("出发") && (text.contains("自驾") || hasTripDuration);
        boolean isBudgetOrFeasibilityAsk = !hasBudgetRefineVerb
                && (text.contains("花多少钱") || text.contains("预算") || text.contains("大概费用")
                || text.contains("来得及吗") || text.contains("划算吗"));
        if (isBudgetOrFeasibilityAsk && !hasPlanningVerb) {
            return false;
        }
        return hasPlanningVerb || hasTripDuration || hasPlanModifyVerb;
    }

    /**
     * Unified Domain Detector covering all 9 structured L1 Knowledge Domains.
     */
    QueryDomain detectQueryDomain(String text) {
        if (OUTBOUND_TOKENS.stream().anyMatch(text::contains)) {
            return QueryDomain.OUTBOUND;
        }
        if (text.contains("方案1") || text.contains("方案2") || text.contains("差在哪")
                || text.contains("区别") && text.contains("方案")
                || (text.contains("为什么") && (text.contains("第") || text.contains("安排") || text.contains("这条路线")))) {
            return QueryDomain.PLAN_COMPARE;
        }
        if (text.contains("票价") || text.contains("价格是多少")
                || (text.contains("机票") && text.contains("高铁"))
                || (text.contains("哪种") && (text.contains("划算") || text.contains("交通") || text.contains("出行")))
                || text.contains("高铁还是") || text.contains("飞机还是") || text.contains("要多久")
                || text.contains("几个小时") || text.contains("来得及吗") || text.contains("划算吗")) {
            return QueryDomain.TRANSPORT;
        }
        boolean hasConcreteBudgetConstraint = text.matches(".*预算\\s*\\d+.*") || text.contains("元") || text.contains("块");
        if (!hasConcreteBudgetConstraint && (text.contains("预算") || text.contains("花多少钱") || text.contains("大概多少钱")
                || text.contains("消费水平") || text.contains("开销") || text.contains("穷游"))) {
            return QueryDomain.BUDGET;
        }
        if (text.contains("下雪") || text.contains("有雪吗") || text.contains("看雪")
                || text.contains("天气") || text.contains("冷不冷") || text.contains("热不热")
                || text.contains("下雨") || text.contains("穿什么") || text.contains("暖和")
                || text.contains("避暑") || text.contains("几月份去") || text.contains("什么时候去")) {
            return QueryDomain.WEATHER_SEASON;
        }
        if (text.contains("闭馆") || text.contains("开门") || text.contains("开放时间")
                || text.contains("门票") || text.contains("预约") || text.contains("顺路吗")
                || text.contains("远不远") || text.contains("亮灯") || text.contains("在哪个城市")
                || text.contains("在哪") && !text.contains("哪里有")
                || text.contains("推荐的景点") || text.contains("必去") || (text.contains("景点") && mentionsConcreteCity(text))) {
            return QueryDomain.POI_FACT;
        }
        boolean hasRegion = GEO_REGIONS.stream().anyMatch(text::contains)
                || REGION_KEYWORDS.stream().anyMatch(text::contains);
        if (hasRegion && (text.contains("哪些") || text.contains("推荐") || text.contains("旅游城市")
                || text.contains("城市") || text.contains("好玩") || text.contains("有没有") || text.contains("值得去"))) {
            return QueryDomain.REGION_CITIES;
        }
        if (text.contains("值得去") || text.contains("热门景点") || text.contains("热门的景点")
                || text.contains("热度") || text.contains("升温") || text.contains("爆火")
                || text.contains("最近火") || text.contains("网红景点") || text.contains("出圈")) {
            return QueryDomain.TRENDING;
        }
        boolean isAttributeAsk = text.contains("哪些城市") || text.contains("哪几个城市") || text.contains("哪些地方")
                || text.contains("哪里有") || text.contains("哪儿有") || text.contains("哪里能看")
                || text.contains("哪里可以看") || text.contains("去哪看") || text.contains("适合带")
                || text.contains("适合老人") || text.contains("适合带娃") || text.contains("适合亲子")
                || text.contains("适合情侣") || text.contains("有什么城市") || text.contains("有哪些城市");
        if (isAttributeAsk || !cityTagDiscoveryService.matchTagsBySynonyms(text).isEmpty()) {
            return QueryDomain.CITY_ATTR;
        }
        return null;
    }

    private boolean mentionsConcreteCity(String text) {
        return cityMasterService.listAllEnabled().stream()
                .anyMatch(c -> c.getCityName() != null && text.contains(c.getCityName()));
    }

    private Optional<IntentClassification> classifyWithLlm(AgentSkill.SkillContext ctx,
                                                         String text,
                                                         boolean hasCommitment,
                                                         QueryDomain heuristicDomain) {
        try {
            String catalog = strategies.stream()
                    .map(s -> "- " + s.mode().name() + ": " + s.classifierDescription())
                    .collect(Collectors.joining("\n"));
            TravelIntent prev = ctx.getPreviousIntent();
            String prevDest = (prev != null && prev.getMustVisit() != null && !prev.getMustVisit().isEmpty())
                    ? String.join("、", prev.getMustVisit()) : "无";

            String sys = """
                    你是「轻旅」旅行助手的二维意图路由器（Stage × Domain）。请根据用户输入和上一轮已选目的地，严格输出 JSON：
                    {
                      "mode": "TRAVEL_QA | DISCOVER_DESTINATION | PLAN_OR_REFINE | INSIST_PLAN | CASUAL_CHAT | UNSUPPORTED",
                      "domain": "CITY_ATTR | REGION_CITIES | WEATHER_SEASON | TRENDING | POI_FACT | TRANSPORT | BUDGET | PLAN_COMPARE | OUTBOUND | GENERAL | null",
                      "hasPlanningCommitment": true或false,
                      "resetPreviousDestinations": true或false,
                      "regionOrTheme": "若为DISCOVER_DESTINATION，填写省份/大区/主题词如沿海海滨、山西、近期有雪，否则null",
                      "confidence": 0.0到1.0
                    }
                    铁律（Commitment Gate）：
                    1) 只要用户在问事实/信息/行情/有哪些地方，且没有明确要求排行程或给出游玩天数（hasPlanningCommitment=false），必须返回 mode=TRAVEL_QA，并选出最精准的 domain：
                       - CITY_ATTR：哪些城市有大熊猫/哪里可以看海/适合带娃/古镇城市
                       - REGION_CITIES：西北/东北/山西有哪些推荐的旅游城市
                       - WEATHER_SEASON：最近哪个地方有下雪吗/哈尔滨冷不冷/几月去合适
                       - TRENDING：最近哪个城市值得去/最近热门或升温的景点
                       - POI_FACT：西安推荐景点/博物馆周一闭馆吗/门票/小西天在哪/顺路吗
                       - TRANSPORT：A到B票价多少/高铁还是飞机划算/多久/来得及吗
                       - BUDGET：去某城市玩几天大概花多少钱/预算多少
                       - PLAN_COMPARE：方案1和方案2差在哪/为什么这样安排
                       - OUTBOUND：日本/韩国/泰国/欧洲等出境游
                    2) 只有当用户明确表达「要规划/给天数/带出发地求推荐路线」（如「西安出发4天自驾」「帮我推荐沿海城市玩5天」「换个暖和方向重新推荐」），才返回 mode=DISCOVER_DESTINATION 或 PLAN_OR_REFINE（hasPlanningCommitment=true）。
                    3) 非旅行问题（写代码/查股票/抢票）返回 UNSUPPORTED；纯打招呼返回 CASUAL_CHAT。
                    可选模式列表：
                    """ + catalog;

            String usr = "上一轮已选目的地：" + prevDest + "\n本轮用户输入：" + text;
            Optional<String> raw = modelGateway.generateJson(sys, usr);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            JsonNode node = objectMapper.readTree(raw.get());
            IntentMode mode = parseMode(node.path("mode").asText("").trim().toUpperCase());
            if (mode == null) {
                return Optional.empty();
            }
            QueryDomain domain = parseDomain(node.path("domain").asText("").trim().toUpperCase());
            boolean llmCommit = node.path("hasPlanningCommitment").asBoolean(hasCommitment);
            boolean reset = node.path("resetPreviousDestinations").asBoolean(false);
            String regionOrTheme = node.path("regionOrTheme").isNull() ? null : node.path("regionOrTheme").asText(null);
            double conf = node.path("confidence").asDouble(0.85);
            if (mode == IntentMode.TRAVEL_QA && domain == null) {
                domain = heuristicDomain != null ? heuristicDomain : QueryDomain.GENERAL;
            }
            return Optional.of(new IntentClassification(mode, domain, llmCommit, reset, regionOrTheme, conf));
        } catch (Exception ex) {
            log.debug("LLM intent classification fallback: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Enforces the Commitment Gate over LLM output so small models can never misroute a factual Q&A into route cards.
     */
    private IntentClassification applyCommitmentGate(IntentClassification llm,
                                                     String text,
                                                     boolean heuristicCommit,
                                                     QueryDomain heuristicDomain) {
        if (llm.mode() == IntentMode.DISCOVER_DESTINATION && !llm.hasPlanningCommitment() && !heuristicCommit) {
            QueryDomain resolved = llm.domain() != null ? llm.domain()
                    : (heuristicDomain != null ? heuristicDomain : QueryDomain.CITY_ATTR);
            return IntentClassification.qa(resolved, llm.confidence());
        }
        return llm;
    }

    private IntentClassification classifyDeterministically(AgentSkill.SkillContext ctx,
                                                           String text,
                                                           boolean hasCommitment,
                                                           QueryDomain detectedDomain) {
        if (!hasCommitment && detectedDomain != null) {
            return IntentClassification.qa(detectedDomain, 0.9);
        }

        boolean explicitDiscoverAsk = text.contains("推荐") || text.contains("有没有")
                || text.contains("去哪") || text.contains("哪里好玩") || text.contains("换个") || text.contains("算了");

        // Exact geographic region or province discovery (when user HAS commitment like "西安出发4天去西北")
        String detectedRegion = REGION_KEYWORDS.stream().filter(text::contains).findFirst().orElse(null);
        if (detectedRegion != null) {
            Set<String> regionCities = cityMasterService.findEnabledByProvince(detectedRegion).stream()
                    .map(KbCityProfile::getCityName)
                    .collect(Collectors.toSet());
            TravelIntent merged = ctx.getMergedIntent();
            boolean alreadyHasConcreteCity = merged != null && merged.getMustVisit() != null
                    && merged.getMustVisit().stream().anyMatch(regionCities::contains);
            if (!alreadyHasConcreteCity) {
                return new IntentClassification(IntentMode.DISCOVER_DESTINATION, null, true, explicitDiscoverAsk, detectedRegion, 0.9);
            }
        }

        List<KbTagDict> matchedTags = cityTagDiscoveryService.matchTagsBySynonyms(text);
        if (!matchedTags.isEmpty() && hasCommitment
                && (explicitDiscoverAsk || ctx.getMergedIntent() == null || ctx.getMergedIntent().getMustVisit() == null
                || ctx.getMergedIntent().getMustVisit().isEmpty())) {
            String tagLabel = matchedTags.stream().map(KbTagDict::getTagName).limit(2).collect(Collectors.joining("·"));
            return new IntentClassification(IntentMode.DISCOVER_DESTINATION, null, true, true, tagLabel, 0.9);
        }

        if (explicitDiscoverAsk && (ctx.getMergedIntent() == null || ctx.getMergedIntent().getMustVisit() == null
                || ctx.getMergedIntent().getMustVisit().isEmpty()
                || text.contains("换") || text.contains("有没有"))) {
            if (!hasCommitment) {
                return IntentClassification.qa(detectedDomain != null ? detectedDomain : QueryDomain.GENERAL, 0.8);
            }
            return new IntentClassification(IntentMode.DISCOVER_DESTINATION, null, true, true, "热门目的地", 0.8);
        }

        return IntentClassification.of(IntentMode.PLAN_OR_REFINE);
    }

    private IntentMode parseMode(String raw) {
        try {
            return IntentMode.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }

    private QueryDomain parseDomain(String raw) {
        if (raw == null || raw.isBlank() || "NULL".equals(raw)) {
            return null;
        }
        try {
            return QueryDomain.valueOf(raw);
        } catch (IllegalArgumentException ex) {
            return null;
        }
    }
}
