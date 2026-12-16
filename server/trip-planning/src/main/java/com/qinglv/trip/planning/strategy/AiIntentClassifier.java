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
 * AI-first intent classifier that dynamically injects all registered IntentModeStrategy descriptions
 * into the LLM prompt. Falls back cleanly to a lightweight declarative matcher when LLM is offline/mock.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiIntentClassifier {

    private static final List<String> OUT_OF_SCOPE_TOKENS = List.of(
            "写代码", "python", "java", "爬虫", "算法题", "股票", "涨跌", "基金", "比特币",
            "高数", "微积分", "写论文", "翻译这段代码", "sql语句"
    );

    private static final List<String> REGION_KEYWORDS = List.of(
            "黑龙江", "内蒙古", "新疆", "西藏", "宁夏", "广西",
            "山西", "云南", "四川", "川西", "江浙沪", "江南", "青海", "甘肃", "贵州",
            "福建", "山东", "东北", "海南", "潮汕", "湘西", "甘南", "皖南",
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

        // Fast guard for explicit out-of-scope or exact greetings (zero latency)
        String lower = text.toLowerCase();
        if (OUT_OF_SCOPE_TOKENS.stream().anyMatch(lower::contains)) {
            return IntentClassification.of(IntentMode.UNSUPPORTED);
        }
        String normGreet = lower.replaceAll("[!！?？.,，。~～\\s]", "");
        if (normGreet.length() <= 10 && GREETING_EXACT.contains(normGreet)) {
            return IntentClassification.of(IntentMode.CASUAL_CHAT);
        }

        // Fast deterministic pre-guard for pure Knowledge-Base / Consultation queries so LLM never misroutes them to Planning!
        if (isPureKnowledgeConsultation(ctx, text)) {
            return IntentClassification.of(IntentMode.TRAVEL_QA);
        }

        // Primary path: Ask live AI to classify user intent across all registered strategies!
        if (modelGateway.isLiveConfigured()) {
            Optional<IntentClassification> llmResult = classifyWithLlm(ctx, text);
            if (llmResult.isPresent()) {
                return llmResult.get();
            }
        }

        // Deterministic fallback (used in offline/mock/test environments or transient LLM failures)
        return classifyDeterministically(ctx, text);
    }

    private Optional<IntentClassification> classifyWithLlm(AgentSkill.SkillContext ctx, String text) {
        try {
            String catalog = strategies.stream()
                    .map(s -> "- " + s.mode().name() + ": " + s.classifierDescription())
                    .collect(Collectors.joining("\n"));
            TravelIntent prev = ctx.getPreviousIntent();
            String prevDest = (prev != null && prev.getMustVisit() != null && !prev.getMustVisit().isEmpty())
                    ? String.join("、", prev.getMustVisit()) : "无";

            String sys = """
                    你是「轻旅」旅行助手的意图模式分类器。请根据用户输入和上一轮已选目的地，从以下模式中选择最匹配的一个，严格输出 JSON：
                    {
                      "mode": "模式名",
                      "resetPreviousDestinations": true或false,
                      "regionOrTheme": "若为DISCOVER_DESTINATION，填写省份/大区/主题词如沿海海滨、山西、近期有雪，否则null",
                      "confidence": 0.0到1.0
                    }
                    关键规则：
                    1) 严格区分「纯咨询/查知识(TRAVEL_QA)」与「挑方向去规划(DISCOVER_DESTINATION)」：
                       - 问「最近哪个城市值得去」「最近有什么热门景点」「哪些城市有大熊猫」「西北有哪些旅游城市」「A到B票价多少/哪种交通最划算」「最近哪个地方有下雪吗」「博物馆周一闭馆吗」「方案1和方案2差在哪」→ 必须返回 mode=TRAVEL_QA（直接回答事实，不要跳去规划或推荐路线卡片）！
                       - 问「帮我推荐几个沿海城市玩5天」「西安出发4天自驾去哪好」「换个暖和的方向重新推荐」→ 带有明确规划意图或出发地/天数约束，返回 mode=DISCOVER_DESTINATION（换方向时 resetPreviousDestinations=true）！
                    2) 问日本/韩国/泰国/欧洲等出境游，返回 mode=TRAVEL_QA（由顾问友好告知专注国内游并给国内平替）。
                    3) 如果用户问完全无关旅行的事（如写代码、查股票、代购车票），返回 mode=UNSUPPORTED。
                    4) 如果只是打招呼或闲聊，返回 mode=CASUAL_CHAT。
                    可选模式列表：
                    """ + catalog;

            String usr = "上一轮已选目的地：" + prevDest + "\n本轮用户输入：" + text;
            Optional<String> raw = modelGateway.generateJson(sys, usr);
            if (raw.isEmpty()) {
                return Optional.empty();
            }
            JsonNode node = objectMapper.readTree(raw.get());
            String modeStr = node.path("mode").asText("").trim().toUpperCase();
            IntentMode mode = parseMode(modeStr);
            if (mode == null) {
                return Optional.empty();
            }
            boolean reset = node.path("resetPreviousDestinations").asBoolean(false);
            String regionOrTheme = node.path("regionOrTheme").isNull() ? null : node.path("regionOrTheme").asText(null);
            double conf = node.path("confidence").asDouble(0.85);
            return Optional.of(new IntentClassification(mode, reset, regionOrTheme, conf));
        } catch (Exception ex) {
            log.debug("LLM intent classification fallback: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    private boolean isPureKnowledgeConsultation(AgentSkill.SkillContext ctx, String text) {
        boolean hasPlanningVerb = text.contains("规划") || text.contains("排一下") || text.contains("排个")
                || text.contains("安排行程") || text.contains("生成方案") || text.contains("帮我排");
        boolean hasDuration = text.matches(".*[1-9一二两三四五六七八九十]\\s*[天日].*");
        if (hasPlanningVerb) {
            return false;
        }
        boolean isOutbound = text.contains("日本") || text.contains("东京") || text.contains("大阪")
                || text.contains("京都") || text.contains("韩国") || text.contains("泰国")
                || text.contains("欧洲") || text.contains("美国") || text.contains("出国") || text.contains("出境");
        boolean isPriceOrTransport = text.contains("票价") || text.contains("价格是多少")
                || (text.contains("机票") && text.contains("高铁"))
                || (text.contains("哪种") && (text.contains("划算") || text.contains("交通") || text.contains("出行")))
                || text.contains("高铁还是") || text.contains("飞机还是") || text.contains("要多久");
        boolean isSnowOrWeatherQa = (text.contains("下雪吗") || text.contains("有下雪") || text.contains("有雪吗")
                || text.contains("天气") || text.contains("冷不冷") || text.contains("下雨吗") || text.contains("穿什么"))
                && !hasDuration;
        boolean isTrendingOrRegionConsult = (text.contains("值得去") || text.contains("热门景点") || text.contains("热门的景点")
                || text.contains("热度") || text.contains("升温") || text.contains("推荐的景点") || text.contains("推荐的旅游城市"))
                && !hasDuration;
        boolean isEntityAttributeQa = (text.contains("哪些城市") || text.contains("哪几个城市") || text.contains("哪些地方")
                || text.contains("哪里有") || text.contains("哪儿有") || text.contains("有什么城市") || text.contains("有哪些城市"))
                && !hasDuration;
        boolean isPoiFact = text.contains("闭馆") || text.contains("开门") || text.contains("门票")
                || text.contains("差在哪") || text.contains("顺路吗");
        return isOutbound || isPriceOrTransport || isSnowOrWeatherQa || isTrendingOrRegionConsult || isEntityAttributeQa || isPoiFact;
    }

    private IntentClassification classifyDeterministically(AgentSkill.SkillContext ctx, String text) {
        if (text.contains("仍然") || text.contains("坚持") || text.contains("照样")) {
            return IntentClassification.of(IntentMode.INSIST_PLAN);
        }

        // 0. Pure Knowledge-Base / Consultation Q&A (NEVER jump into route planning!)
        boolean isOutboundQuery = text.contains("日本") || text.contains("东京") || text.contains("大阪")
                || text.contains("京都") || text.contains("韩国") || text.contains("泰国")
                || text.contains("欧洲") || text.contains("美国") || text.contains("出国") || text.contains("出境");
        boolean isPriceOrTransportQa = text.contains("票价") || text.contains("哪种") && (text.contains("划算") || text.contains("交通") || text.contains("出行"))
                || text.contains("高铁还是") || text.contains("飞机还是") || text.contains("要多久") || text.contains("几个小时");
        boolean isTrendingConsultQa = (text.contains("值得去") || text.contains("热门景点") || text.contains("最近火") || text.contains("爆火"))
                && !text.contains("规划") && !text.contains("安排") && !text.contains("行程")
                && (ctx.getMergedIntent() == null || ctx.getMergedIntent().getDays() == null);
        boolean isFactQa = text.contains("闭馆") || text.contains("开门") || text.contains("门票")
                || text.contains("天气") || text.contains("冷不冷") || text.contains("下雨") || text.contains("下雪")
                || text.contains("穿什么") || text.contains("差在哪") || text.contains("顺路吗");
        if (isOutboundQuery || isPriceOrTransportQa || isTrendingConsultQa || isFactQa) {
            return IntentClassification.of(IntentMode.TRAVEL_QA);
        }

        // Check discovery signals FIRST (even if previous mustVisit is non-empty -> user is switching direction!)
        boolean explicitDiscoverAsk = text.contains("推荐") || text.contains("有没有")
                || text.contains("去哪") || text.contains("哪里好玩") || text.contains("换个") || text.contains("算了");

        List<KbTagDict> matchedTags = cityTagDiscoveryService.matchTagsBySynonyms(text);
        if (!matchedTags.isEmpty() && (explicitDiscoverAsk || ctx.getMergedIntent().getMustVisit() == null || ctx.getMergedIntent().getMustVisit().isEmpty())) {
            String tagLabel = matchedTags.stream().map(KbTagDict::getTagName).limit(2).collect(Collectors.joining("·"));
            return new IntentClassification(IntentMode.DISCOVER_DESTINATION, true, tagLabel, 0.9);
        }

        String detectedRegion = REGION_KEYWORDS.stream().filter(text::contains).findFirst().orElse(null);
        if (detectedRegion != null) {
            Set<String> regionCities = cityMasterService.findEnabledByProvince(detectedRegion).stream()
                    .map(KbCityProfile::getCityName)
                    .collect(Collectors.toSet());
            TravelIntent merged = ctx.getMergedIntent();
            boolean alreadyHasConcreteCity = merged.getMustVisit() != null
                    && merged.getMustVisit().stream().anyMatch(regionCities::contains);
            if (!alreadyHasConcreteCity) {
                return new IntentClassification(IntentMode.DISCOVER_DESTINATION, explicitDiscoverAsk, detectedRegion, 0.9);
            }
        }

        if (explicitDiscoverAsk && (ctx.getMergedIntent().getMustVisit() == null
                || ctx.getMergedIntent().getMustVisit().isEmpty()
                || text.contains("换") || text.contains("有没有"))) {
            return new IntentClassification(IntentMode.DISCOVER_DESTINATION, true, "热门目的地", 0.8);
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
}
