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
                    1) 如果用户换了探索方向（例如上一轮在看东北/滑雪，本轮问「有没有沿海城市推荐一下」或「换去暖和的地方」），必须返回 mode=DISCOVER_DESTINATION 且 resetPreviousDestinations=true！
                    2) 如果用户问完全无关旅行的事，返回 mode=UNSUPPORTED。
                    3) 如果只是打招呼或闲聊，返回 mode=CASUAL_CHAT。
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

    private IntentClassification classifyDeterministically(AgentSkill.SkillContext ctx, String text) {
        if (text.contains("仍然") || text.contains("坚持") || text.contains("照样")) {
            return IntentClassification.of(IntentMode.INSIST_PLAN);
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
