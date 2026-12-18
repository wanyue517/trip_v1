package com.qinglv.trip.planning.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Slf4j
@Service
@RequiredArgsConstructor
public class IntentParseService {

    private static final Pattern ORIGIN_PATTERN = Pattern.compile("从([\\u4e00-\\u9fa5]{2,5}?)(?:出发|走|坐|飞|去)");
    private static final Pattern END_CITY_PATTERN = Pattern.compile("(?:最后|最终|玩完|旅游完|行程结束|终点)(?:到|去|在|到达|落脚|停在|回到)?([\\u4e00-\\u9fa5]{2,5})|到([\\u4e00-\\u9fa5]{2,5}?)(?:结束|为止)");
    private static final Pattern NEARBY_ORIGIN_PATTERN = Pattern.compile("([\\u4e00-\\u9fa5]{2,4}?)(?:附近|周边)");
    private static final Pattern EXCLUDE_PATTERN = Pattern.compile("(?:不太想去|不想去|不要去|不去|排除|避开|别去|跳过|不考虑|去掉|移除)([\\u4e00-\\u9fa5]{2,5})");
    private static final Pattern DAYS_NUM_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:天|日)");
    private static final Pattern BUDGET_PATTERN = Pattern.compile("(?:预算|控制在|不超过|大概)?\\s*(\\d{3,5})\\s*(?:元|块|以内|左右)?");
    private static final Pattern DATE_PATTERN = Pattern.compile("(20\\d{2}-\\d{2}-\\d{2})");
    private static final Pattern TRAVELERS_PATTERN = Pattern.compile("(\\d{1,2})\\s*(?:个人|人|位)");

    private static final Map<String, Integer> CN_DAYS = Map.of(
            "两天", 2, "二天", 2, "三天", 3, "四天", 4, "五天", 5,
            "六天", 6, "七天", 7, "一周", 7, "周末", 2, "十天", 10
    );

    private static final List<String> KNOWN_INTERESTS = List.of(
            "美食", "大熊猫", "熊猫", "看海", "海边", "海岛", "滑雪", "看雪", "冰雪",
            "草原", "沙漠", "温泉", "古建", "悬塑", "石窟", "兵马俑", "自然", "历史",
            "人文", "摄影", "夜景", "古镇", "水乡", "园林", "海滨", "亲子", "茶馆", "峡谷", "瀑布", "博物馆"
    );

    private static final String INTENT_SYSTEM_PROMPT = """
            你是中国境内旅行规划意图解析引擎。请根据已有意图 JSON 和用户最新一句话，合并输出严格 JSON 对象（不要输出任何解释或 Markdown）。
            字段规范：
            {
              "origin": "出发城市名或null",
              "rawPlaces": ["仅放用户明确点名要去、或明确用'这几个/上面那些/就去它'指代确认的城市或景点名"],
              "mustVisit": ["同 rawPlaces，保留兼容"],
              "replacePlaces": false,
              "excluded": ["明确排除不去的城市或景点名列表"],
              "startDate": "YYYY-MM-DD或null",
              "endDate": "YYYY-MM-DD或null",
              "days": 整数或null,
              "returnMode": "null（未提及，默认往返）| OPEN_JAW（仅明确不返程/单程或指定不同终点城市）| ROUND_TRIP（明确往返/环线）",
              "endCity": "用户明确指定的结束/到达终点城市名或null",
              "travelers": 整数或null,
              "budgetMax": 数字或null,
              "forbiddenModes": ["FLIGHT","DRIVE"等禁用交通],
              "pace": "RELAXED|MODERATE|INTENSIVE",
              "interests": ["兴趣标签"]
            }
            规则：
            1) 严禁把助手之前随口推荐、但用户尚未明确选定的城市或景点擅自填入 rawPlaces/mustVisit！若用户只是表达宽泛偏好（如"我最近想去玩滑雪"、"东北有滑雪的地方吗"），只更新 interests，rawPlaces 保持空或原值，不要填入大区名（如"东北/西北"）或助手举例的城市；
            2) 仅当用户明确说"这几个都加进去/把上面推荐的加上/就去那几个"等指代词时，才结合最近对话把助手刚推荐的具体景点/城市名加入 rawPlaces；
            3) 若用户从之前的方向切换或最终拍板新目的地（如"哈尔滨跟大连吧"、"换去山西"），设 replacePlaces=true 且 rawPlaces 只放新选定的城市/景点；
            4) 明确否定的城市必须放入 excluded 且不能出现在 rawPlaces/mustVisit；
            5) 未明确提及是否返程时 returnMode 填 null；不要编造用户未提及的出发地或具体日期；
            6) 若用户发出简短确认（如"好/可以/按这个生成路线"），请结合最近一条助手建议中明确提到的预算上限、交通方式（如首选卧铺/不坐飞机）或城市调整更新对应槽位。
            """;

    private final MapGateway mapGateway;
    private final ModelGateway modelGateway;
    private final CityMasterService cityMasterService;
    private final CityPoiHeatMapper cityPoiHeatMapper;
    private final EntityGroundingService entityGroundingService;
    private final PlaceConsolidationService placeConsolidationService;
    private final ChineseDateHolidayResolver holidayResolver;
    private final ObjectMapper objectMapper;

    public TravelIntent parseAndMerge(TravelIntent previous, String text, Map<String, Object> widgetResponse) {
        return parseAndMerge(previous, text, widgetResponse, List.of());
    }

    public TravelIntent parseAndMerge(TravelIntent previous, String text, Map<String, Object> widgetResponse,
                                      List<String> recentHistory) {
        TravelIntent intent = copyOrDefault(previous);

        if (widgetResponse != null && !widgetResponse.isEmpty()) {
            applyWidgetResponse(intent, widgetResponse);
        }

        if (text != null && !text.isBlank()) {
            boolean isFreshPlanningTurn = previous == null
                    || previous.getMustVisit() == null
                    || previous.getMustVisit().isEmpty();

            // Deterministic Rule Fast-Path: run grounded rule parser first
            applyNaturalLanguage(intent, text);
            applyModeUnforbidAndCityUnexclude(intent, text);
            if (intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
                resolveCityFromMentionedPoi(intent, text);
            }
            normalizeMustVisitToMasterCities(intent);

            boolean fastPathSatisfied = isFreshPlanningTurn
                    && intent.getOrigin() != null && !intent.getOrigin().isBlank()
                    && intent.getDays() != null && intent.getDays() > 0
                    && intent.getMustVisit() != null && !intent.getMustVisit().isEmpty()
                    && !hasAmbiguousMultiTurnMarkers(text);
            boolean pureConsultationQuestion = isPureConsultationQuestion(text);

            if (!fastPathSatisfied && !pureConsultationQuestion) {
                boolean llmApplied = tryApplyLlmExtraction(intent, text, recentHistory);
                if (!llmApplied || intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
                    applyNaturalLanguage(intent, text);
                }
                applyModeUnforbidAndCityUnexclude(intent, text);
                if (intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
                    resolveCityFromMentionedPoi(intent, text);
                }
                normalizeMustVisitToMasterCities(intent);
            } else {
                com.qinglv.trip.common.trace.AiTraceContext.recordSpan(
                        "INTENT", pureConsultationQuestion ? "PureQaFastSkip" : "RuleFastPath", text,
                        (pureConsultationQuestion ? "纯咨询问答跳过冗余LLM意图解析" : "规则直通解析命中（跳过LLM）")
                                + ": origin=" + intent.getOrigin()
                                + ", mustVisit=" + intent.getMustVisit()
                                + ", days=" + intent.getDays(),
                        "OK", 0);
            }

            // Return-mode & explicit end-city resolution (default ROUND_TRIP unless user explicitly opts out or sets a different endCity)
            applyReturnAndEndCityRules(intent, text);
            // First-class transport whitelist (preferredModes): replaces ad-hoc blacklisting
            applyPreferredTransportModes(intent, text);
            // Explicit date/holiday in the latest message ALWAYS overrides previous default dates,
            // but NEVER overwrites an explicit numeric day count (e.g. "周末3天" stays 3 days)
            boolean hasExplicitDays = DAYS_NUM_PATTERN.matcher(text).find();
            holidayResolver.resolve(text).ifPresent(range -> {
                intent.setStartDate(range.startDate().toString());
                if (!hasExplicitDays && (intent.getDays() == null || intent.getDays() <= 0 || text.contains("周末") || text.contains("国庆") || text.contains("五一"))) {
                    intent.setEndDate(range.endDate().toString());
                    intent.setDays(range.days());
                } else if (intent.getDays() != null && intent.getDays() > 0) {
                    intent.setEndDate(range.startDate().plusDays(Math.max(1, intent.getDays()) - 1L).toString());
                }
            });
        }

        // Deterministic Data-Cleaning & Consolidation Layer (rawPlaces -> intercity stops + cityPinnedPois)
        if ((intent.getRawPlaces() != null && !intent.getRawPlaces().isEmpty())
                || (intent.getMustVisit() != null && !intent.getMustVisit().isEmpty())) {
            PlaceConsolidationService.ConsolidatedResult consolidated = placeConsolidationService.consolidate(intent);
            com.qinglv.trip.common.trace.AiTraceContext.recordSpan(
                    "CONSOLIDATE", "PlaceConsolidationService",
                    String.valueOf(intent.getRawPlaces()),
                    "stops=" + consolidated.intercityStops() + ", pinnedPois=" + consolidated.cityPinnedPois()
                            + ", minDays=" + consolidated.minDaysByCity(),
                    "OK", 0);
        }

        recalculateMissingAndAssumptions(intent);
        return intent;
    }

    /**
     * Avoids a redundant 15-25s synchronous LLM intent extraction when the user is only asking
     * an informational question ("大同还有什么玩的吗", "想去山西玩有什么推荐没") without planning/modifying slots.
     */
    private boolean isPureConsultationQuestion(String text) {
        if (text == null || text.isBlank()) return false;
        boolean hasPlanningOrModify = text.contains("规划") || text.contains("排一下") || text.contains("排个")
                || text.contains("安排") || text.contains("方案") || text.contains("加进去") || text.contains("加上")
                || text.contains("包含") || text.contains("去掉") || text.contains("删掉") || text.contains("不去")
                || text.contains("不想去") || text.contains("换一批") || text.contains("换个") || text.contains("自驾")
                || text.contains("不坐") || text.contains("不要") || text.contains("预算") || text.contains("单程")
                || text.contains("返程") || text.contains("结束") || text.contains("终点") || text.contains("选第")
                || text.matches(".*[1-9一二两三四五六七八九十]\\s*(?:天|日|晚|个人|人).*");
        if (hasPlanningOrModify) return false;
        return text.contains("有什么玩的") || text.contains("还有什么") || text.contains("有什么推荐")
                || text.contains("好玩吗") || text.contains("值得去吗") || text.contains("门票")
                || text.contains("闭馆") || text.contains("开放时间") || text.contains("冷不冷")
                || text.contains("热不热") || text.contains("天气") || text.contains("下雪")
                || text.contains("花多少钱") || text.contains("要多久") || text.contains("几个小时");
    }

    private void applyPreferredTransportModes(TravelIntent intent, String text) {
        if (text == null || text.isBlank()) {
            return;
        }
        if (text.contains("不限交通") || text.contains("交通不限") || text.contains("都可以") || text.contains("随便什么交通")) {
            intent.setPreferredModes(new ArrayList<>());
            return;
        }
        LinkedHashSet<String> detected = new LinkedHashSet<>();
        if ((text.contains("自驾") || text.contains("开车去") || text.contains("自己开车"))
                && !text.contains("不自驾") && !text.contains("不开车") && !text.contains("落地租车")) {
            detected.add("DRIVE");
        }
        if ((text.contains("全程高铁") || text.contains("高铁为主") || text.contains("只坐高铁")
                || text.contains("坐高铁") || text.contains("动车为主") || text.contains("换高铁") || text.contains("改高铁")
                || text.contains("偏好高铁"))
                && !text.contains("不坐高铁")) {
            detected.add("HSR");
            detected.add("INTERCITY");
        }
        if ((text.contains("包车") || text.contains("拼车")) && !text.contains("不包车")) {
            detected.add("CHARTER");
        }
        if ((text.contains("直飞") || text.contains("坐飞机") || text.contains("换飞机") || text.contains("改飞") || text.contains("飞过去"))
                && !text.contains("不坐飞机") && !text.contains("不要飞机")) {
            detected.add("FLIGHT");
        }
        if ((text.contains("卧铺") || text.contains("绿皮") || text.contains("普通火车"))
                && !text.contains("不坐火车")) {
            detected.add("TRAIN");
        }
        if (!detected.isEmpty()) {
            intent.setPreferredModes(new ArrayList<>(detected));
            if (intent.getForbiddenModes() != null) {
                intent.getForbiddenModes().removeAll(detected);
            }
        }
    }

    private void normalizeMustVisitToMasterCities(TravelIntent intent) {
        if (intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
            return;
        }
        String normOrigin = intent.getOrigin() == null ? null
                : cityMasterService.resolveCanonicalCityName(intent.getOrigin()).orElse(intent.getOrigin().replace("市", "").trim());
        if (normOrigin != null && !normOrigin.isBlank()) {
            intent.setOrigin(normOrigin);
        }

        LinkedHashSet<String> normalizedCities = new LinkedHashSet<>();
        LinkedHashSet<String> interests = new LinkedHashSet<>(
                intent.getInterests() == null ? List.of() : intent.getInterests());

        for (String raw : intent.getMustVisit()) {
            if (raw == null || raw.isBlank()) continue;
            String trimmed = raw.trim();
            // Dual-level grounding: preserve independent SCENIC_ANCHOR stops as "anchorName(parentCity)"
            // (e.g. "拉卜楞寺(甘南)", "郎木寺(甘南)", "若尔盖(阿坝)", "华山(渭南)"), fold normal POIs to CITY
            Optional<EntityGroundingService.GroundedStop> stopOpt = entityGroundingService.groundStop(trimmed);
            if (stopOpt.isPresent()) {
                EntityGroundingService.GroundedStop stop = stopOpt.get();
                if (stop.isScenicAnchor()) {
                    interests.add(stop.rawName());
                    if (normOrigin == null || !stop.displayName().equals(normOrigin)) {
                        normalizedCities.add(stop.displayName());
                    }
                } else {
                    if (!stop.displayName().equals(trimmed)) {
                        interests.add(trimmed);
                    }
                    if (normOrigin == null || !stop.displayName().equals(normOrigin)) {
                        normalizedCities.add(stop.displayName());
                    }
                }
            } else {
                if (normOrigin == null || !trimmed.equals(normOrigin)) {
                    normalizedCities.add(trimmed);
                }
            }
        }
        // If a SCENIC_ANCHOR stop already covers a parent city (e.g. "拉卜楞寺(甘南)" / "郎木寺(甘南)"),
        // remove redundant bare parent city ("甘南") so the route stays crisp and non-duplicated!
        Set<String> anchorParentCities = new LinkedHashSet<>();
        for (String s : normalizedCities) {
            int lp = s.indexOf('(');
            int rp = s.lastIndexOf(')');
            if (lp > 0 && rp > lp) {
                anchorParentCities.add(s.substring(lp + 1, rp).trim());
            }
        }
        if (!anchorParentCities.isEmpty()) {
            normalizedCities.removeAll(anchorParentCities);
        }
        intent.setMustVisit(new ArrayList<>(normalizedCities));
        intent.setInterests(new ArrayList<>(interests));
    }

    private boolean hasAmbiguousMultiTurnMarkers(String text) {
        return text.contains("或者") || text.contains("还是去") || text.contains("换成")
                || text.contains("替换") || text.contains("顺便") || text.contains("尽量");
    }

    public void applyDefaultOriginFromLocation(TravelIntent intent, String currentCity) {
        if (currentCity == null || currentCity.isBlank()) {
            return;
        }
        if (intent.getOrigin() != null && !intent.getOrigin().isBlank()) {
            return;
        }
        String cleaned = currentCity.trim().replace("市", "");
        Optional<PlaceCandidate> resolved = mapGateway.findByNameOrCode(cleaned);
        String name = resolved.map(PlaceCandidate::getName).orElse(cleaned);
        intent.setOrigin(name);
        intent.setOriginCode(resolved.map(PlaceCandidate::getCityCode).orElse(null));
        if (intent.getMustVisit() != null) {
            intent.getMustVisit().removeIf(c -> c.equals(name));
        }
        recalculateMissingAndAssumptions(intent);
        if (intent.getAssumptions() != null) {
            String note = "出发地已优先使用当前定位：" + name + "（可随时修改）";
            if (!intent.getAssumptions().contains(note)) {
                intent.getAssumptions().add(note);
            }
        }
    }

    private boolean tryApplyLlmExtraction(TravelIntent intent, String text, List<String> recentHistory) {
        if (!modelGateway.isLiveConfigured()) {
            return false;
        }
        try {
            String prevJson = objectMapper.writeValueAsString(intent);
            StringBuilder promptSb = new StringBuilder();
            if (recentHistory != null && !recentHistory.isEmpty()) {
                int start = Math.max(0, recentHistory.size() - 6);
                promptSb.append("最近对话上下文（用于消解'这几个/上面说的/那个'等指代）：\n");
                for (int i = start; i < recentHistory.size(); i++) {
                    String h = recentHistory.get(i);
                    if (h != null && h.length() > 380) {
                        h = h.substring(0, 380) + "…";
                    }
                    promptSb.append(h).append("\n");
                }
                promptSb.append("\n");
            }
            promptSb.append("当前已有意图：").append(prevJson).append("\n用户最新输入：").append(text);
            Optional<String> jsonOpt = modelGateway.generateJson(INTENT_SYSTEM_PROMPT, promptSb.toString());
            if (jsonOpt.isEmpty()) {
                return false;
            }
            JsonNode node = objectMapper.readTree(jsonOpt.get());

            if (node.hasNonNull("origin") && !node.path("origin").asText().isBlank()) {
                String rawOrigin = node.path("origin").asText().trim();
                boolean isProvince = cityMasterService.findEnabledByProvince(rawOrigin).size() >= 2;
                if (isProvince) {
                    // Small LLMs often misclassify "山西五日游" as origin="山西"; never accept a province as origin!
                    log.info("Rejected province '{}' as origin from LLM; keeping origin unset for GPS/user default", rawOrigin);
                    com.qinglv.trip.common.trace.AiTraceContext.recordSpan(
                            "GUARDRAIL", "ProvinceOriginGuardrail", "origin=" + rawOrigin,
                            "已拒绝省份作为出发地，交由定位兜底并归入目的地", "WARN", 0);
                    if (intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
                        intent.setMustVisit(new ArrayList<>(List.of(rawOrigin)));
                    }
                } else {
                    boolean userExplicitlyGaveOrigin = ORIGIN_PATTERN.matcher(text).find()
                            || text.contains("出发")
                            || text.contains("去")
                            || text.contains("到")
                            || (intent.getOrigin() != null && intent.getOrigin().equals(rawOrigin));
                    // Guard against small-model hallucinating a destination as origin (e.g., "西安五日游" -> origin="西安")
                    boolean mentionedAsDestinationOnly = text.contains(rawOrigin + "五日")
                            || text.contains(rawOrigin + "三日")
                            || text.contains(rawOrigin + "七日")
                            || text.contains(rawOrigin + "旅游")
                            || text.contains(rawOrigin + "自由行")
                            || text.contains(rawOrigin + "游");
                    if (userExplicitlyGaveOrigin && !mentionedAsDestinationOnly) {
                        Optional<PlaceCandidate> resolved = mapGateway.findByNameOrCode(rawOrigin);
                        if (resolved.isPresent() || cityMasterService.findByName(rawOrigin).isPresent()) {
                            intent.setOrigin(resolved.map(PlaceCandidate::getName).orElse(rawOrigin));
                            intent.setOriginCode(resolved.map(PlaceCandidate::getCityCode).orElse(null));
                        }
                    }
                }
            }
            if (node.path("excluded").isArray()) {
                Set<String> excluded = new LinkedHashSet<>(intent.getExcluded());
                for (JsonNode item : node.path("excluded")) {
                    if (!item.asText().isBlank()) excluded.add(item.asText().trim());
                }
                intent.setExcluded(new ArrayList<>(excluded));
            }
            if (node.path("rawPlaces").isArray() || node.path("mustVisit").isArray()) {
                boolean replacePlaces = node.path("replacePlaces").asBoolean(false);
                Set<String> rawMerged = new LinkedHashSet<>();
                if (!replacePlaces) {
                    if (intent.getRawPlaces() != null) {
                        rawMerged.addAll(intent.getRawPlaces());
                    }
                    if (intent.getMustVisit() != null) {
                        rawMerged.addAll(intent.getMustVisit());
                    }
                }
                if (node.path("rawPlaces").isArray()) {
                    for (JsonNode item : node.path("rawPlaces")) {
                        String place = item.asText().trim();
                        if (!place.isBlank() && !intent.getExcluded().contains(place) && !place.equals(intent.getOrigin())) {
                            rawMerged.add(place);
                        }
                    }
                }
                if (node.path("mustVisit").isArray()) {
                    for (JsonNode item : node.path("mustVisit")) {
                        String city = item.asText().trim();
                        if (!city.isBlank() && !intent.getExcluded().contains(city) && !city.equals(intent.getOrigin())) {
                            rawMerged.add(city);
                        }
                    }
                }
                rawMerged.removeAll(intent.getExcluded());
                intent.setRawPlaces(new ArrayList<>(rawMerged));
                intent.setMustVisit(new ArrayList<>(rawMerged));
                if (replacePlaces) {
                    intent.setCityPinnedPois(new java.util.LinkedHashMap<>());
                }
            }
            if (node.hasNonNull("startDate") && !node.path("startDate").asText().isBlank()) {
                intent.setStartDate(node.path("startDate").asText().trim());
            }
            if (node.hasNonNull("endDate") && !node.path("endDate").asText().isBlank()) {
                intent.setEndDate(node.path("endDate").asText().trim());
            }
            if (node.hasNonNull("days") && node.path("days").asInt(0) > 0) {
                intent.setDays(node.path("days").asInt());
            }
            if (node.hasNonNull("travelers") && node.path("travelers").asInt(0) > 0) {
                intent.setTravelers(node.path("travelers").asInt());
                intent.setTravelersAssumed(false);
            }
            if (node.hasNonNull("budgetMax") && node.path("budgetMax").asDouble(0) > 0) {
                intent.setBudgetMax(BigDecimal.valueOf(node.path("budgetMax").asDouble()));
            }
            if (node.path("forbiddenModes").isArray()) {
                Set<String> forbidden = new LinkedHashSet<>(intent.getForbiddenModes());
                for (JsonNode item : node.path("forbiddenModes")) {
                    if (!item.asText().isBlank()) forbidden.add(item.asText().trim().toUpperCase());
                }
                intent.setForbiddenModes(new ArrayList<>(forbidden));
            }
            if (node.hasNonNull("pace") && !node.path("pace").asText().isBlank()) {
                intent.setPace(node.path("pace").asText().trim().toUpperCase());
            }
            if (node.path("interests").isArray()) {
                Set<String> interests = new LinkedHashSet<>(intent.getInterests());
                for (JsonNode item : node.path("interests")) {
                    if (!item.asText().isBlank()) interests.add(item.asText().trim());
                }
                intent.setInterests(new ArrayList<>(interests));
            }
            return true;
        } catch (Exception ex) {
            log.warn("Failed to apply LLM intent extraction ({}), falling back to deterministic parser", ex.getMessage());
            return false;
        }
    }

    private void applyWidgetResponse(TravelIntent intent, Map<String, Object> resp) {
        Object fieldObj = resp.get("field");
        String field = fieldObj == null ? "" : String.valueOf(fieldObj);

        if ("origin".equals(field) && resp.get("value") != null) {
            String cityName = String.valueOf(resp.get("value")).trim();
            Optional<PlaceCandidate> resolved = mapGateway.findByNameOrCode(cityName);
            intent.setOrigin(resolved.map(PlaceCandidate::getName).orElse(cityName));
            intent.setOriginCode(resolved.map(PlaceCandidate::getCityCode).orElse(null));
        } else if ("mustVisit".equals(field) && resp.get("values") instanceof List<?> values) {
            boolean replace = Boolean.TRUE.equals(resp.get("replace"));
            Set<String> merged = replace ? new LinkedHashSet<>() : new LinkedHashSet<>(intent.getMustVisit());
            for (Object v : values) {
                if (v != null && !String.valueOf(v).isBlank()) {
                    String name = String.valueOf(v).trim();
                    merged.add(mapGateway.findByNameOrCode(name).map(PlaceCandidate::getName).orElse(name));
                }
            }
            intent.setMustVisit(new ArrayList<>(merged));
            if (Boolean.TRUE.equals(resp.get("roundTrip"))) {
                intent.setReturnMode("ROUND_TRIP");
            }
            if (resp.get("transportMode") != null && !String.valueOf(resp.get("transportMode")).isBlank()) {
                String tm = String.valueOf(resp.get("transportMode")).trim().toUpperCase();
                if (intent.getPreferredModes() == null || intent.getPreferredModes().isEmpty()) {
                    intent.setPreferredModes(new ArrayList<>(List.of(tm)));
                }
            }
            if (intent.getDays() == null && resp.get("days") != null) {
                try {
                    int d = Integer.parseInt(String.valueOf(resp.get("days")));
                    if (d > 0) {
                        intent.setDays(d);
                    }
                } catch (NumberFormatException ignored) {
                }
            }
        } else if ("dateRange".equals(field)) {
            if (resp.get("startDate") != null && !String.valueOf(resp.get("startDate")).isBlank()) {
                intent.setStartDate(String.valueOf(resp.get("startDate")).trim());
            }
            if (resp.get("endDate") != null && !String.valueOf(resp.get("endDate")).isBlank()) {
                intent.setEndDate(String.valueOf(resp.get("endDate")).trim());
            }
            if (resp.get("days") != null) {
                intent.setDays(Integer.parseInt(String.valueOf(resp.get("days"))));
            } else if (intent.getStartDate() != null && intent.getEndDate() != null) {
                LocalDate start = LocalDate.parse(intent.getStartDate());
                LocalDate end = LocalDate.parse(intent.getEndDate());
                long diff = ChronoUnit.DAYS.between(start, end) + 1;
                if (diff > 0) {
                    intent.setDays((int) diff);
                }
            }
        } else if ("preferences".equals(field)) {
            if (resp.get("travelers") != null) {
                intent.setTravelers(Integer.parseInt(String.valueOf(resp.get("travelers"))));
                intent.setTravelersAssumed(false);
            }
            if (resp.get("budgetMax") != null && !String.valueOf(resp.get("budgetMax")).isBlank()) {
                intent.setBudgetMax(new BigDecimal(String.valueOf(resp.get("budgetMax"))));
            }
            if (resp.get("pace") != null && !String.valueOf(resp.get("pace")).isBlank()) {
                intent.setPace(String.valueOf(resp.get("pace")));
            }
            if (resp.get("forbiddenModes") instanceof List<?> modes) {
                List<String> list = new ArrayList<>();
                for (Object m : modes) {
                    if (m != null) {
                        list.add(String.valueOf(m));
                    }
                }
                intent.setForbiddenModes(list);
            }
        }
    }

    private void applyNaturalLanguage(TravelIntent intent, String text) {
        Matcher originMatcher = ORIGIN_PATTERN.matcher(text);
        if (originMatcher.find()) {
            String candidate = originMatcher.group(1);
            mapGateway.findByNameOrCode(candidate).ifPresent(place -> {
                intent.setOrigin(place.getName());
                intent.setOriginCode(place.getCityCode());
            });
        } else if (intent.getOrigin() == null || intent.getOrigin().isBlank()) {
            Matcher nearbyMatcher = NEARBY_ORIGIN_PATTERN.matcher(text);
            if (nearbyMatcher.find()) {
                String candidate = nearbyMatcher.group(1);
                mapGateway.findByNameOrCode(candidate).ifPresent(place -> {
                    intent.setOrigin(place.getName());
                    intent.setOriginCode(place.getCityCode());
                });
            }
        }

        Set<String> excluded = new LinkedHashSet<>(intent.getExcluded());
        Matcher excludeMatcher = EXCLUDE_PATTERN.matcher(text);
        while (excludeMatcher.find()) {
            String raw = excludeMatcher.group(1);
            for (PlaceCandidate city : mapGateway.searchPlaces("")) {
                if (raw.contains(city.getName())) {
                    excluded.add(city.getName());
                }
            }
        }
        intent.setExcluded(new ArrayList<>(excluded));

        Set<String> mustVisit = new LinkedHashSet<>(intent.getMustVisit());
        mustVisit.removeAll(excluded);
        // DB-First: match all independent SCENIC_ANCHOR stops (e.g. 小西天, 华山, 乌镇, 平遥古城, 九寨沟, 若尔盖)
        for (CityPoiHeatMapper.ScenicAnchorRow anchor : cityPoiHeatMapper.findAllRouteAnchors()) {
            String aName = anchor.getAnchorName();
            String cName = anchor.getCityName();
            if (aName != null && aName.length() >= 2 && text.contains(aName)
                    && !aName.equals(intent.getOrigin()) && !excluded.contains(aName)) {
                if (!text.contains("不去" + aName) && !text.contains("排除" + aName) && !text.contains("不要去" + aName)) {
                    String display = (cName != null && !cName.isBlank() && !aName.contains(cName))
                            ? (aName + "(" + cName + ")") : aName;
                    mustVisit.add(display);
                }
            }
        }
        // DB-First: match all cities from kb_city_profile
        for (var profile : cityMasterService.listCities(null, null)) {
            String name = profile.getCityName();
            if (name != null && !name.isBlank() && text.contains(name)
                    && !name.equals(intent.getOrigin()) && !excluded.contains(name)) {
                if (!text.contains("不去" + name) && !text.contains("排除" + name) && !text.contains("不要去" + name) && !text.contains("移除" + name)) {
                    mustVisit.add(name);
                }
            }
        }
        for (PlaceCandidate city : mapGateway.listPopularCities()) {
            String name = city.getName();
            if (text.contains(name) && !name.equals(intent.getOrigin()) && !excluded.contains(name)) {
                if (!text.contains("不去" + name) && !text.contains("排除" + name) && !text.contains("不要去" + name)) {
                    mustVisit.add(name);
                }
            }
        }
        intent.setMustVisit(new ArrayList<>(mustVisit));

        List<String> dates = new ArrayList<>();
        Matcher dateMatcher = DATE_PATTERN.matcher(text);
        while (dateMatcher.find()) {
            dates.add(dateMatcher.group(1));
        }
        if (dates.size() >= 2) {
            intent.setStartDate(dates.get(0));
            intent.setEndDate(dates.get(1));
            long diff = ChronoUnit.DAYS.between(LocalDate.parse(dates.get(0)), LocalDate.parse(dates.get(1))) + 1;
            if (diff > 0) {
                intent.setDays((int) diff);
            }
        } else if (dates.size() == 1) {
            intent.setStartDate(dates.get(0));
        }

        Matcher daysMatcher = DAYS_NUM_PATTERN.matcher(text);
        if (daysMatcher.find()) {
            int d = Integer.parseInt(daysMatcher.group(1));
            if (d >= 1 && d <= 30) {
                intent.setDays(d);
            }
        } else {
            for (Map.Entry<String, Integer> entry : CN_DAYS.entrySet()) {
                if (text.contains(entry.getKey())) {
                    intent.setDays(entry.getValue());
                    break;
                }
            }
        }

        boolean explicitBudgetParsed = false;
        if (text.contains("预算") || text.contains("元") || text.contains("块") || text.contains("控制在")) {
            Matcher budgetMatcher = BUDGET_PATTERN.matcher(text);
            if (budgetMatcher.find()) {
                intent.setBudgetMax(new BigDecimal(budgetMatcher.group(1)));
                explicitBudgetParsed = true;
            }
        }
        boolean wantsLowerBudget = text.contains("省钱") || text.contains("省点钱")
                || text.contains("再降") || text.contains("降一点") || text.contains("压低预算")
                || text.contains("便宜") || text.contains("控制花费") || text.contains("控制预算") || text.contains("穷游");
        if (!explicitBudgetParsed && wantsLowerBudget) {
            int estDays = intent.getDays() != null && intent.getDays() > 0 ? intent.getDays() : 4;
            BigDecimal current = intent.getBudgetMax() != null
                    ? intent.getBudgetMax()
                    : BigDecimal.valueOf(Math.max(1000L, estDays * 520L));
            BigDecimal reduced = current.multiply(BigDecimal.valueOf(0.75)).setScale(0, java.math.RoundingMode.HALF_UP);
            intent.setBudgetMax(reduced.max(BigDecimal.valueOf(600)));
        }

        Set<String> forbidden = new LinkedHashSet<>(intent.getForbiddenModes());
        if (wantsLowerBudget && !text.contains("飞机") && !text.contains("直飞")) {
            forbidden.add("FLIGHT");
        }
        if (text.contains("不坐飞机") || text.contains("不要飞机") || text.contains("只坐高铁")) {
            forbidden.add("FLIGHT");
        }
        if (text.contains("不自驾") || text.contains("不开车")) {
            forbidden.add("DRIVE");
        }
        intent.setForbiddenModes(new ArrayList<>(forbidden));

        if (text.contains("轻松") || text.contains("慢节奏") || text.contains("不想早起") || text.contains("放松")) {
            intent.setPace("RELAXED");
        } else if (text.contains("特种兵") || text.contains("紧凑") || text.contains("多玩")) {
            intent.setPace("INTENSIVE");
        }

        Matcher travelerMatcher = TRAVELERS_PATTERN.matcher(text);
        if (travelerMatcher.find()) {
            intent.setTravelers(Integer.parseInt(travelerMatcher.group(1)));
            intent.setTravelersAssumed(false);
        } else if (text.contains("两位朋友") || text.contains("三个人")) {
            intent.setTravelers(3);
            intent.setTravelersAssumed(false);
        } else if (text.contains("情侣") || text.contains("两人") || text.contains("两个人") || text.contains("和朋友")) {
            intent.setTravelers(2);
            intent.setTravelersAssumed(false);
        }

        Set<String> interests = new LinkedHashSet<>(intent.getInterests());
        for (String tag : KNOWN_INTERESTS) {
            if (text.contains(tag)) {
                interests.add("熊猫".equals(tag) ? "大熊猫" : tag);
            }
        }
        intent.setInterests(new ArrayList<>(interests));

        // Handled uniformly by applyReturnAndEndCityRules after merge
    }

    private void applyReturnAndEndCityRules(TravelIntent intent, String text) {
        // Keep returnMode null until user explicitly overrides (runtime defaults to ROUND_TRIP via isRoundTripEffective())
        if ("UNDECIDED".equalsIgnoreCase(intent.getReturnMode())) {
            intent.setReturnMode(null);
        }
        if (text == null || text.isBlank()) {
            return;
        }
        boolean explicitNoReturn = text.contains("不用返程") || text.contains("不返程") || text.contains("无需返程")
                || text.contains("不用回") || text.contains("不回去了") || text.contains("不回来了")
                || text.contains("单程") || text.contains("只去不回") || text.contains("不回出发地");
        boolean explicitRoundTrip = !explicitNoReturn && (text.contains("环线") || text.contains("环岛")
                || text.contains("往返") || text.contains("来回") || text.contains("要返程")
                || text.contains("需要返程") || text.contains("回到出发地") || text.contains("返回出发地"));

        // Check explicit end city (e.g. "玩完到上海结束", "最后到北京", "终点是成都")
        Matcher endMatcher = END_CITY_PATTERN.matcher(text);
        String detectedEnd = null;
        while (endMatcher.find()) {
            String raw = endMatcher.group(1) != null ? endMatcher.group(1) : endMatcher.group(2);
            if (raw == null || raw.isBlank()) continue;
            // Strip trailing verbs/particles
            String cleaned = raw.replaceAll("(结束|为止|落脚|就好|就行|吧|了)$", "").trim();
            if (cleaned.length() < 2) continue;
            Optional<EntityGroundingService.GroundedStop> gs = entityGroundingService.groundStop(cleaned);
            if (gs.isPresent()) {
                detectedEnd = gs.get().displayName();
                break;
            }
        }

        if (detectedEnd != null) {
            String normOrigin = intent.getOrigin() == null ? "" : intent.getOrigin().replace("市", "").trim();
            String normEnd = detectedEnd.replace("市", "").trim();
            if (!normOrigin.isBlank() && normEnd.equals(normOrigin)) {
                intent.setReturnMode("ROUND_TRIP");
                intent.setEndCity(null);
            } else {
                intent.setReturnMode("OPEN_JAW");
                intent.setEndCity(detectedEnd);
                List<String> must = new ArrayList<>(intent.getMustVisit() == null ? List.of() : intent.getMustVisit());
                if (!must.contains(detectedEnd)) {
                    must.add(detectedEnd);
                    intent.setMustVisit(must);
                }
            }
        } else if (explicitNoReturn) {
            intent.setReturnMode("OPEN_JAW");
            intent.setEndCity(null);
        } else if (explicitRoundTrip) {
            intent.setReturnMode("ROUND_TRIP");
            intent.setEndCity(null);
        }
    }

    private void applyModeUnforbidAndCityUnexclude(TravelIntent intent, String text) {
        if (intent.getForbiddenModes() != null && !intent.getForbiddenModes().isEmpty()) {
            List<String> modes = new ArrayList<>(intent.getForbiddenModes());
            boolean forbidsFlightNow = text.contains("不坐飞机") || text.contains("不要飞机") || text.contains("只坐高铁");
            if (!forbidsFlightNow && (text.contains("直飞") || text.contains("坐飞机") || text.contains("看看飞机") || text.contains("机票"))) {
                modes.remove("FLIGHT");
            }
            boolean forbidsDriveNow = text.contains("不自驾") || text.contains("不开车");
            if (!forbidsDriveNow && (text.contains("自驾") || text.contains("开车"))) {
                modes.remove("DRIVE");
            }
            if (text.contains("高铁") || text.contains("动车") || text.contains("火车")) {
                modes.remove("RAIL");
            }
            intent.setForbiddenModes(modes);
        }

        // If user explicitly re-adds a previously excluded city ("把泉州加回来" / "还是去成都"), remove it from excluded!
        if (intent.getExcluded() != null && !intent.getExcluded().isEmpty()
                && (text.contains("加回") || text.contains("加上") || text.contains("还是去") || text.contains("两个都去"))) {
            List<String> remainingExcluded = new ArrayList<>();
            List<String> must = new ArrayList<>(intent.getMustVisit() == null ? List.of() : intent.getMustVisit());
            for (String ex : intent.getExcluded()) {
                if (text.contains(ex)) {
                    if (!must.contains(ex)) must.add(ex);
                } else {
                    remainingExcluded.add(ex);
                }
            }
            intent.setExcluded(remainingExcluded);
            intent.setMustVisit(must);
        }
    }

    private void resolveCityFromMentionedPoi(TravelIntent intent, String text) {
        List<CityPoiHeatMapper.PoiFactRow> pois = cityPoiHeatMapper.findAllActivePoiFacts();
        Set<String> resolvedCities = new LinkedHashSet<>();
        for (CityPoiHeatMapper.PoiFactRow p : pois) {
            if (p.getTitle() == null || p.getCityName() == null) continue;
            String core = p.getTitle().replaceAll("[（(][^）)]*[）)]", "").trim();
            if (text.contains(p.getTitle())
                    || (core.length() >= 3 && text.contains(core))
                    || (core.length() >= 5 && text.contains(core.substring(core.length() - 3)))) {
                resolvedCities.add(p.getCityName());
                if (resolvedCities.size() >= 2) break;
            }
        }
        if (!resolvedCities.isEmpty()) {
            intent.setMustVisit(new ArrayList<>(resolvedCities));
        }
    }

    public void recalculateMissingAndAssumptions(TravelIntent intent) {
        List<String> missing = new ArrayList<>();
        if (intent.getOrigin() == null || intent.getOrigin().isBlank()) {
            missing.add("origin");
        }
        if (intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
            missing.add("mustVisit");
        }
        if (intent.getDays() == null && (intent.getStartDate() == null || intent.getEndDate() == null)) {
            missing.add("dateRange");
        }
        intent.setMissingFields(missing);

        List<String> assumptions = new ArrayList<>();
        if (Boolean.TRUE.equals(intent.getTravelersAssumed())) {
            assumptions.add("默认 1 人出行 · 可修改");
        }
        if (intent.getStartDate() == null && intent.getDays() != null && intent.getDays() > 0) {
            java.time.LocalDate defaultStart = java.time.LocalDate.now().plusDays(1);
            java.time.LocalDate defaultEnd = defaultStart.plusDays(Math.max(0, intent.getDays() - 1));
            intent.setStartDate(defaultStart.toString());
            intent.setEndDate(defaultEnd.toString());
            assumptions.add("默认明天出发（" + defaultStart + "）· 已匹配近期天气，可随时修改");
        }
        if (intent.getBudgetMax() == null) {
            assumptions.add("预算未限 · 提供多档参考区间");
        }
        intent.setAssumptions(assumptions);
    }

    private TravelIntent copyOrDefault(TravelIntent prev) {
        if (prev == null) {
            return TravelIntent.builder().build();
        }
        return TravelIntent.builder()
                .origin(prev.getOrigin())
                .originCode(prev.getOriginCode())
                .rawPlaces(new ArrayList<>(prev.getRawPlaces() == null ? List.of() : prev.getRawPlaces()))
                .mustVisit(new ArrayList<>(prev.getMustVisit() == null ? List.of() : prev.getMustVisit()))
                .cityPinnedPois(prev.getCityPinnedPois() == null ? new java.util.LinkedHashMap<>() : new java.util.LinkedHashMap<>(prev.getCityPinnedPois()))
                .excluded(new ArrayList<>(prev.getExcluded() == null ? List.of() : prev.getExcluded()))
                .startDate(prev.getStartDate())
                .endDate(prev.getEndDate())
                .days(prev.getDays())
                .returnMode(prev.getReturnMode())
                .endCity(prev.getEndCity())
                .travelers(prev.getTravelers())
                .travelersAssumed(prev.getTravelersAssumed())
                .budgetMax(prev.getBudgetMax())
                .budgetScope(prev.getBudgetScope())
                .forbiddenModes(new ArrayList<>(prev.getForbiddenModes() == null ? List.of() : prev.getForbiddenModes()))
                .preferredModes(new ArrayList<>(prev.getPreferredModes() == null ? List.of() : prev.getPreferredModes()))
                .pace(prev.getPace())
                .interests(new ArrayList<>(prev.getInterests()))
                .missingFields(new ArrayList<>(prev.getMissingFields()))
                .assumptions(new ArrayList<>(prev.getAssumptions()))
                .build();
    }
}
