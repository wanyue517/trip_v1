package com.qinglv.trip.planning.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbCityHub;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbCityWeatherDaily;
import com.qinglv.trip.planning.domain.entity.KbClassicRoute;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.domain.entity.KbHolidayCalendar;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.mapper.KbCityCostProfileMapper;
import com.qinglv.trip.planning.mapper.KbCityWeatherDailyMapper;
import com.qinglv.trip.planning.mapper.KbClassicRouteMapper;
import com.qinglv.trip.planning.mapper.KbDynamicAdvisoryMapper;
import com.qinglv.trip.planning.mapper.KbHolidayCalendarMapper;
import com.qinglv.trip.common.util.PlaceNameMatcher;
import com.qinglv.trip.planning.service.PlaceMatchService;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import com.qinglv.trip.planning.routing.MultiModalEdge;
import com.qinglv.trip.planning.routing.MultiModalGraph;
import com.qinglv.trip.planning.routing.MultiModalGraphBuilder;
import com.qinglv.trip.planning.service.ChatStreamContext;
import com.qinglv.trip.planning.service.CityDynamicHeatService;
import com.qinglv.trip.planning.service.CityHubService;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.CityTagDiscoveryService;
import com.qinglv.trip.planning.service.CityWeatherService;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Universal Structured QA Query Engine (Safe Query DSL + Multi-Primitive Parallel Executor).
 *
 * Replaces brittle keyword-enumeration routing with a 2-stage grounded architecture:
 *   1. LLM Planner decomposes any single or compound travel question into 0..4 structured,
 *      whitelisted query primitives (zero raw SQL, zero hallucinated columns).
 *   2. Backend executes all planned primitives in parallel across ALL knowledge tables & live
 *      calculators (weather, distance/transport/fares, POIs/booking/tickets, cities/tags/budget/heat,
 *      classic routes, dynamic advisories, holiday calendar, current session plans), then passes
 *      clean grounded facts to AgentMessageBuilder for natural, jargon-free synthesis.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UniversalQaQueryEngine {

    private static final String QA_PLANNER_PROMPT = """
            你是中国境内旅行知识库的结构化查询规划器。根据用户问题和对话背景，生成严格 JSON 查询计划（禁止输出任何解释或 Markdown）。
            输出格式：
            {
              "queries": [
                { "primitive": "原语名", "params": { ... } }
              ]
            }
            支持以下 8 个通用查询原语（一次复合问题可拆出 1~4 个并行查询；若是纯旅行常识如穿衣/拍照/攻略技巧且无需查实时或库内数据，queries 返回空数组 []）：

            1. "query_weather": 查天气/气温/降雨/降雪/避寒/避雨/晴天城市
               params: {
                 "cities": ["城市名"],          // 可选，指定城市
                 "province": "省份名",          // 可选
                 "region": "东北|西北|西南|华东|华南|华北|华中", // 可选
                 "dateFrom": "YYYY-MM-DD",     // 可选，默认今天
                 "dateTo": "YYYY-MM-DD",       // 可选，默认+6天
                 "weatherLike": "雨|雪|晴|多云", // 可选，天气文字模糊匹配
                 "tempMinGte": 数字,            // 可选，最低温>=此值（如暖冬避寒填15或18）
                 "tempMaxLte": 数字,            // 可选，最高温<=此值（如极寒填0）
                 "precipGt": 数字,              // 可选，降水量>此值（如下雨城市填0.5）
                 "snowfallGt": 数字,            // 可选，降雪量>此值（如下雪城市填0）
                 "sortBy": "temp_desc|temp_asc|precip_desc|snow_desc", // 可选
                 "limit": 5
               }

            2. "query_distance_transport": 查两地距离（城↔城、城↔景、景↔景）、票价、耗时、可用交通工具、或某城有哪些机场/高铁站
               params: {
                 "fromPlace": "出发城市或景点名",
                 "toPlace": "到达城市或景点名（若只查某城枢纽可为null）",
                 "modes": ["HSR","TRAIN","FLIGHT","DRIVE"] // 可选过滤
               }

            3. "query_pois": 查景点列表、门票、免门票、开放时间、周一闭馆、需提前预约天数、景点简介
               params: {
                 "city": "城市名",
                 "province": "省份名",
                 "keyword": "景点关键词",
                 "freeOnly": true/false,        // 仅免门票
                 "requiresBooking": true/false, // 仅需提前预约
                 "openOnMonday": true/false,    // 周一正常开放
                 "anchorOnly": true/false,      // 仅知名大景区
                 "limit": 6
               }

            4. "query_cities": 查城市推荐、按省/大区/标签（滑雪/看海/熊猫/亲子/古建/草原等）筛城市、日均预算、近期热门城市榜
               params: {
                 "city": "城市名",
                 "province": "省份名",
                 "region": "东北|西北|西南|华东|华南|华北|华中",
                 "tags": ["标签关键词"],
                 "dailyBudgetMax": 数字,        // 每天总预算上限（元）
                 "trendingOnly": true/false,    // 近期热门/爆火榜
                 "limit": 6
               }

            5. "query_classic_routes": 查经典旅游路线/环线/主题玩法
               params: {
                 "region": "省或大区或关键词",
                 "city": "途经或出发城市",
                 "daysMin": 整数,
                 "daysMax": 整数,
                 "limit": 4
               }

            6. "query_advisories": 查景区/城市近期限流、闭园、修缮、极端天气或交通预警
               params: {
                 "city": "城市名",
                 "province": "省份名",
                 "keyword": "景点或事件关键词",
                 "limit": 5
               }

            7. "query_holidays": 查法定节假日放假日期与天数（元旦/春节/清明/五一/端午/中秋/国庆）
               params: {
                 "year": 整数,
                 "keyword": "节日名"
               }

            8. "query_current_plans": 对比或解答当前会话已生成的旅行路线方案
               params: {}

            规则：
            - 复合问题务必拆出所有需要的原语。例如「西安到大连距离多少、票价多少、有哪些交通工具、大连下周冷不冷」→ 同时输出 query_distance_transport(西安, 大连) 和 query_weather(cities=["大连"])。
            - 若用户问「A到B」但只说了一个城市，可结合上下文出发地补全 fromPlace。
            - limit 不超过 8；所有未提及的筛选参数省略或为 null。
            """;

    private final ModelGateway modelGateway;
    private final ObjectMapper objectMapper;
    private final KnowledgeToolRegistry legacyFallbackRegistry;
    private final CityMasterService cityMasterService;
    private final CityHubService cityHubService;
    private final CityWeatherService cityWeatherService;
    private final CityTagDiscoveryService cityTagDiscoveryService;
    private final CityDynamicHeatService cityDynamicHeatService;
    private final EntityGroundingService entityGroundingService;
    private final MultiModalGraphBuilder graphBuilder;
    private final CurrentPlanContextTool currentPlanContextTool;
    private final KbCityWeatherDailyMapper weatherDailyMapper;
    private final KbCityCostProfileMapper costProfileMapper;
    private final KbClassicRouteMapper classicRouteMapper;
    private final KbDynamicAdvisoryMapper advisoryMapper;
    private final KbHolidayCalendarMapper holidayCalendarMapper;
    private final CityPoiHeatMapper poiHeatMapper;
    private final PlaceMatchService placeMatchService;
    private final JdbcTemplate jdbcTemplate;

    public KnowledgeToolRegistry.AggregatedKnowledge planAndExecute(AgentSkill.SkillContext ctx, String query) {
        String cleanQuery = query == null ? "" : query.trim();
        if (cleanQuery.isBlank()) {
            return new KnowledgeToolRegistry.AggregatedKnowledge("", "", List.of(), List.of());
        }

        // Offline / mock fallback (keeps deterministic unit tests 100% green)
        if (!modelGateway.isLiveConfigured()) {
            return legacyFallbackRegistry.gather(ctx, cleanQuery);
        }

        ChatStreamContext.emitStatus("正在理解问题…");
        List<PlannedCall> plannedCalls = planQueries(ctx, cleanQuery);
        if (plannedCalls == null) {
            // Planner failed -> gracefully fallback to legacy registry
            return legacyFallbackRegistry.gather(ctx, cleanQuery);
        }
        if (plannedCalls.isEmpty()) {
            // Pure general travel common-sense question -> let LLM answer naturally without forcing irrelevant DB dumps
            return new KnowledgeToolRegistry.AggregatedKnowledge("", "", List.of(), List.of());
        }

        ChatStreamContext.emitStatus("正在查询实时参考信息…");
        // Execute up to 4 planned primitives in parallel
        List<PlannedCall> bounded = plannedCalls.size() > 4 ? plannedCalls.subList(0, 4) : plannedCalls;
        List<CompletableFuture<PrimitiveResult>> futures = bounded.stream()
                .map(call -> CompletableFuture.supplyAsync(() -> executeSingle(ctx, cleanQuery, call)))
                .toList();

        StringBuilder factsSb = new StringBuilder();
        StringBuilder fallbackSb = new StringBuilder();
        Map<String, Map<String, String>> dedupSuggestions = new LinkedHashMap<>();
        List<String> invoked = new ArrayList<>();

        for (CompletableFuture<PrimitiveResult> f : futures) {
            try {
                PrimitiveResult res = f.join();
                if (res != null && res.facts() != null && !res.facts().isBlank()) {
                    invoked.add(res.primitive());
                    factsSb.append(res.facts().trim()).append("\n\n");
                    if (res.fallbackText() != null && !res.fallbackText().isBlank()) {
                        if (!fallbackSb.isEmpty()) fallbackSb.append("\n\n");
                        fallbackSb.append(res.fallbackText().trim());
                    }
                    if (res.suggestions() != null) {
                        for (Map<String, String> s : res.suggestions()) {
                            String label = s.get("label");
                            if (label != null && dedupSuggestions.size() < 4) {
                                dedupSuggestions.putIfAbsent(label, s);
                            }
                        }
                    }
                }
            } catch (Exception ex) {
                log.warn("Parallel QA primitive execution failed: {}", ex.getMessage());
            }
        }

        return new KnowledgeToolRegistry.AggregatedKnowledge(
                factsSb.toString().trim(),
                fallbackSb.toString().trim(),
                new ArrayList<>(dedupSuggestions.values()),
                invoked
        );
    }

    private record PlannedCall(String primitive, JsonNode params) {}

    private record PrimitiveResult(String primitive, String facts, String fallbackText, List<Map<String, String>> suggestions) {}

    private List<PlannedCall> planQueries(AgentSkill.SkillContext ctx, String query) {
        long t0 = System.nanoTime();
        try {
            TravelIntent intent = ctx != null ? ctx.getMergedIntent() : null;
            StringBuilder userPrompt = new StringBuilder();
            userPrompt.append("今天日期：").append(LocalDate.now()).append("\n");
            if (ctx != null && ctx.getCurrentCity() != null && !ctx.getCurrentCity().isBlank()) {
                userPrompt.append("用户当前定位城市：").append(ctx.getCurrentCity()).append("\n");
            }
            if (intent != null) {
                userPrompt.append("当前行程背景：出发地=").append(intent.getOrigin())
                        .append("，目的地=").append(intent.getMustVisit())
                        .append("，天数=").append(intent.getDays()).append("\n");
            }
            if (ctx != null && ctx.getRecentHistory() != null && !ctx.getRecentHistory().isEmpty()) {
                int start = Math.max(0, ctx.getRecentHistory().size() - 4);
                userPrompt.append("近期对话：\n");
                for (int i = start; i < ctx.getRecentHistory().size(); i++) {
                    String h = ctx.getRecentHistory().get(i);
                    if (h != null && h.length() > 220) h = h.substring(0, 220) + "…";
                    userPrompt.append(h).append("\n");
                }
            }
            userPrompt.append("用户最新问题：").append(query);

            Optional<String> jsonOpt = modelGateway.generateJson(QA_PLANNER_PROMPT, userPrompt.toString());
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (jsonOpt.isEmpty()) {
                return null;
            }
            JsonNode root = objectMapper.readTree(jsonOpt.get());
            JsonNode arr = root.path("queries");
            if (!arr.isArray()) {
                return List.of();
            }
            List<PlannedCall> calls = new ArrayList<>();
            for (JsonNode item : arr) {
                String primitive = item.path("primitive").asText("").trim();
                if (!primitive.isBlank()) {
                    calls.add(new PlannedCall(primitive, item.path("params")));
                }
            }
            AiTraceContext.recordSpan("QA_PLANNER", "UniversalQaPlanner", query,
                    "planned=" + calls.stream().map(PlannedCall::primitive).toList(), "OK", ms);
            return calls;
        } catch (Exception ex) {
            log.warn("UniversalQaQueryEngine planner failed: {}", ex.getMessage());
            return null;
        }
    }

    private PrimitiveResult executeSingle(AgentSkill.SkillContext ctx, String rawQuery, PlannedCall call) {
        long t0 = System.nanoTime();
        String name = call.primitive();
        JsonNode p = call.params();
        try {
            PrimitiveResult res = switch (name) {
                case "query_weather" -> executeWeather(p);
                case "query_distance_transport" -> executeDistanceAndTransport(ctx, p);
                case "query_pois" -> executePois(p);
                case "query_cities" -> executeCities(ctx, p, rawQuery);
                case "query_classic_routes" -> executeClassicRoutes(p);
                case "query_advisories" -> executeAdvisories(p);
                case "query_holidays" -> executeHolidays(p);
                case "query_current_plans" -> executeCurrentPlans(ctx, rawQuery);
                default -> new PrimitiveResult(name, "", "", List.of());
            };
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            boolean hasFacts = res.facts() != null && !res.facts().isBlank();
            AiTraceContext.recordSpan("QA_PRIMITIVE", name, p != null ? p.toString() : "{}",
                    hasFacts ? res.facts().substring(0, Math.min(200, res.facts().length())) : "empty",
                    hasFacts ? "OK" : "EMPTY", ms);
            return res;
        } catch (Exception ex) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            log.warn("QA primitive {} failed: {}", name, ex.getMessage());
            AiTraceContext.recordSpan("QA_PRIMITIVE", name, p != null ? p.toString() : "{}", ex.getMessage(), "ERROR", ms);
            return new PrimitiveResult(name, "", "", List.of());
        }
    }

    // ==================== 1. query_weather ====================

    private PrimitiveResult executeWeather(JsonNode p) {
        LocalDate today = LocalDate.now();
        LocalDate dateFrom = parseDate(textOrNull(p, "dateFrom"), today);
        LocalDate dateTo = parseDate(textOrNull(p, "dateTo"), dateFrom.plusDays(6));
        if (dateTo.isBefore(dateFrom)) dateTo = dateFrom.plusDays(6);

        List<String> cities = readStringArray(p, "cities");
        String province = textOrNull(p, "province");
        String region = textOrNull(p, "region");
        String weatherLike = textOrNull(p, "weatherLike");
        Double tempMinGte = doubleOrNull(p, "tempMinGte");
        Double tempMaxLte = doubleOrNull(p, "tempMaxLte");
        Double precipGt = doubleOrNull(p, "precipGt");
        Double snowfallGt = doubleOrNull(p, "snowfallGt");
        String sortBy = textOrNull(p, "sortBy");
        int limit = clampLimit(intOrDefault(p, "limit", 5), 8);

        Map<Long, KbCityProfile> cityById = new HashMap<>();
        List<KbCityProfile> allCities = cityMasterService.listAllEnabled();
        for (KbCityProfile c : allCities) cityById.put(c.getId(), c);

        // Case A: Specific cities requested
        if (!cities.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String cName : cities) {
                KbCityProfile prof = cityMasterService.findByName(cName).orElse(null);
                if (prof == null) continue;
                List<KbCityWeatherDaily> rows = weatherDailyMapper.selectList(
                        new LambdaQueryWrapper<KbCityWeatherDaily>()
                                .eq(KbCityWeatherDaily::getCityId, prof.getId())
                                .ge(KbCityWeatherDaily::getForecastDate, dateFrom)
                                .le(KbCityWeatherDaily::getForecastDate, dateTo)
                                .orderByAsc(KbCityWeatherDaily::getForecastDate)
                                .last("LIMIT 5")
                );
                if (!rows.isEmpty()) {
                    sb.append(prof.getCityName()).append("近期天气预报：\n");
                    for (KbCityWeatherDaily w : rows) {
                        sb.append(formatWeatherLine(w));
                    }
                } else {
                    // Live on-demand fallback via CityWeatherService (Open-Meteo cache-aside)
                    Map<String, Object> live = cityWeatherService.getCityWeather(prof.getCityName());
                    if (live != null && live.get("currentTemp") != null) {
                        sb.append(String.format("%s当前实况：%s，约 %s℃\n",
                                prof.getCityName(),
                                live.getOrDefault("weatherText", "晴/多云"),
                                live.get("currentTemp")));
                    }
                }
            }
            String out = sb.toString().trim();
            return new PrimitiveResult("query_weather", out, out, List.of());
        }

        // Case B: Filter cities nationwide / by province / by region (rain, snow, warm, cold, sunny...)
        Set<Long> scopedCityIds = null;
        if (province != null || region != null) {
            scopedCityIds = new LinkedHashSet<>();
            for (KbCityProfile c : allCities) {
                boolean ok = true;
                if (province != null && (c.getProvince() == null || !c.getProvince().contains(province))) ok = false;
                if (region != null && (c.getRegion() == null || !c.getRegion().equals(region))) ok = false;
                if (ok) scopedCityIds.add(c.getId());
            }
            if (scopedCityIds.isEmpty()) {
                return new PrimitiveResult("query_weather", "", "", List.of());
            }
        }

        LambdaQueryWrapper<KbCityWeatherDaily> qw = new LambdaQueryWrapper<KbCityWeatherDaily>()
                .ge(KbCityWeatherDaily::getForecastDate, dateFrom)
                .le(KbCityWeatherDaily::getForecastDate, dateTo);
        if (scopedCityIds != null) {
            qw.in(KbCityWeatherDaily::getCityId, scopedCityIds);
        }
        if (weatherLike != null) {
            qw.like(KbCityWeatherDaily::getWeatherText, weatherLike);
        }
        if (tempMinGte != null) {
            qw.ge(KbCityWeatherDaily::getTempMax, BigDecimal.valueOf(tempMinGte));
        }
        if (tempMaxLte != null) {
            qw.le(KbCityWeatherDaily::getTempMin, BigDecimal.valueOf(tempMaxLte));
        }
        if (precipGt != null) {
            qw.gt(KbCityWeatherDaily::getPrecipMm, BigDecimal.valueOf(precipGt));
        }
        if (snowfallGt != null) {
            qw.gt(KbCityWeatherDaily::getSnowfallCm, BigDecimal.valueOf(snowfallGt));
        }

        if ("temp_desc".equalsIgnoreCase(sortBy) || tempMinGte != null) {
            qw.orderByDesc(KbCityWeatherDaily::getTempMax);
        } else if ("temp_asc".equalsIgnoreCase(sortBy) || tempMaxLte != null) {
            qw.orderByAsc(KbCityWeatherDaily::getTempMin);
        } else if ("precip_desc".equalsIgnoreCase(sortBy) || precipGt != null) {
            qw.orderByDesc(KbCityWeatherDaily::getPrecipMm);
        } else if ("snow_desc".equalsIgnoreCase(sortBy) || snowfallGt != null) {
            qw.orderByDesc(KbCityWeatherDaily::getSnowfallCm);
        } else {
            qw.orderByAsc(KbCityWeatherDaily::getForecastDate);
        }
        qw.last("LIMIT 40");

        List<KbCityWeatherDaily> rows = weatherDailyMapper.selectList(qw);
        Set<Long> seenCity = new LinkedHashSet<>();
        StringBuilder sb = new StringBuilder("近期符合天气条件的城市预报：\n");
        List<Map<String, String>> suggestions = new ArrayList<>();
        for (KbCityWeatherDaily r : rows) {
            if (!seenCity.add(r.getCityId())) continue;
            KbCityProfile c = cityById.get(r.getCityId());
            if (c == null) continue;
            sb.append(String.format("- %s（%s）：%s %s，%.0f℃ ~ %.0f℃%s%s\n",
                    c.getCityName(), c.getProvince(), r.getForecastDate(), r.getWeatherText(),
                    r.getTempMin() != null ? r.getTempMin().doubleValue() : 0.0,
                    r.getTempMax() != null ? r.getTempMax().doubleValue() : 10.0,
                    r.getPrecipMm() != null && r.getPrecipMm().doubleValue() > 0.5 ? String.format("，降水约%.1fmm", r.getPrecipMm().doubleValue()) : "",
                    r.getSnowfallCm() != null && r.getSnowfallCm().doubleValue() > 0 ? String.format("，降雪约%.1fcm", r.getSnowfallCm().doubleValue()) : ""));
            if (suggestions.size() < 3) {
                suggestions.add(Map.of("label", "规划去" + c.getCityName(), "prompt", "帮我规划去" + c.getCityName() + "玩4天"));
            }
            if (seenCity.size() >= limit) break;
        }
        if (seenCity.isEmpty()) {
            return new PrimitiveResult("query_weather", "未来7天主要旅游城市暂未监测到满足该极端气象条件的记录。", "", List.of());
        }
        String out = sb.toString().trim();
        return new PrimitiveResult("query_weather", out, out, suggestions);
    }

    private String formatWeatherLine(KbCityWeatherDaily w) {
        return String.format("  - %s：%s，%.0f℃ ~ %.0f℃%s%s\n",
                w.getForecastDate(),
                w.getWeatherText(),
                w.getTempMin() != null ? w.getTempMin().doubleValue() : 0.0,
                w.getTempMax() != null ? w.getTempMax().doubleValue() : 10.0,
                w.getPrecipMm() != null && w.getPrecipMm().doubleValue() >= 2.0 ? "（有降雨）" : "",
                w.getSnowfallCm() != null && w.getSnowfallCm().doubleValue() > 0.0 ? "（有降雪）" : "");
    }

    // ==================== 2. query_distance_transport ====================

    private PrimitiveResult executeDistanceAndTransport(AgentSkill.SkillContext ctx, JsonNode p) {
        String fromPlace = textOrNull(p, "fromPlace");
        String toPlace = textOrNull(p, "toPlace");
        List<String> filterModes = readStringArray(p, "modes");

        if (fromPlace == null && toPlace == null) {
            return new PrimitiveResult("query_distance_transport", "", "", List.of());
        }

        // Single-city hub query ("哈尔滨有哪些机场和高铁站")
        if (fromPlace != null && toPlace == null) {
            Optional<KbCityProfile> cOpt = cityMasterService.findByName(fromPlace);
            if (cOpt.isPresent()) {
                List<KbCityHub> hubs = cityHubService.findEnabledHubs(cOpt.get().getCityName(), null);
                if (!hubs.isEmpty()) {
                    StringBuilder sb = new StringBuilder(cOpt.get().getCityName() + "主要交通枢纽：\n");
                    for (KbCityHub h : hubs) {
                        sb.append(String.format("- %s（%s）\n", h.getHubName(), hubTypeCn(h.getHubType())));
                    }
                    String out = sb.toString().trim();
                    return new PrimitiveResult("query_distance_transport", out, out, List.of());
                }
            }
            return new PrimitiveResult("query_distance_transport", "", "", List.of());
        }

        // If only toPlace provided, infer fromPlace from intent origin or GPS current city
        if (fromPlace == null) {
            TravelIntent intent = ctx != null ? ctx.getMergedIntent() : null;
            if (intent != null && intent.getOrigin() != null && !intent.getOrigin().isBlank()) {
                fromPlace = intent.getOrigin();
            } else if (ctx != null && ctx.getCurrentCity() != null && !ctx.getCurrentCity().isBlank()) {
                fromPlace = ctx.getCurrentCity();
            } else {
                return new PrimitiveResult("query_distance_transport", "", "", List.of());
            }
        }

        ResolvedPoint p1 = resolvePoint(fromPlace);
        ResolvedPoint p2 = resolvePoint(toPlace);
        if (p1 == null || p2 == null) {
            return new PrimitiveResult("query_distance_transport", "", "", List.of());
        }

        double straightKm = haversineKm(p1.lat(), p1.lng(), p2.lat(), p2.lng());
        double estRoadKm = Math.round(straightKm * 1.24);
        int estDriveMin = (int) Math.max(15, Math.round(estRoadKm / 78.0 * 60.0));

        StringBuilder sb = new StringBuilder();
        sb.append(String.format("%s → %s 距离与交通参考：\n", p1.label(), p2.label()));
        sb.append(String.format("- 空间距离：直线约 %.0f 公里，公路里程约 %.0f 公里（自驾约 %s）\n",
                straightKm, estRoadKm, formatMinutes(estDriveMin)));

        // If two different cities, query MultiModalGraphBuilder for ALL transport modes + live/cached fares
        if (!p1.parentCity().equals(p2.parentCity())) {
            MultiModalGraph graph = graphBuilder.build(p1.parentCity(), List.of(p2.parentCity()), List.of());
            List<MultiModalEdge> edges = graph.edgesBetween(0, 1);
            if (edges != null && !edges.isEmpty()) {
                List<MultiModalEdge> sorted = edges.stream()
                        .filter(e -> filterModes.isEmpty() || filterModes.stream().anyMatch(m -> m.equalsIgnoreCase(e.mode())))
                        .sorted(Comparator.comparingInt(e -> e.fareMin().intValue()))
                        .toList();
                if (sorted.isEmpty()) sorted = edges;
                for (MultiModalEdge e : sorted) {
                    int inVeh = e.option() != null && e.option().getDurationMinutes() != null
                            ? e.option().getDurationMinutes() : e.doorToDoorMinutes();
                    String ver = e.option() != null ? e.option().getVerification() : "ESTIMATED";
                    boolean live = "LIVE_VERIFIED".equalsIgnoreCase(ver) || "CACHED_VERIFIED".equalsIgnoreCase(ver);
                    sb.append(String.format("- %s（%s → %s）：单程%s ¥%d–%d，车程/航程约 %s（含市内接驳门到门约 %s）\n",
                            modeCn(e), e.fromHub().hubName(), e.toHub().hubName(),
                            live ? "参考价" : "预估区间",
                            e.fareMin().intValue(), e.fareMax().intValue(),
                            formatMinutes(inVeh), formatMinutes(e.doorToDoorMinutes())));
                }
            }
        } else {
            sb.append(String.format("- 同属%s市内/周边，建议打车、包车或市内公共交通前往。\n", p1.parentCity()));
        }

        List<Map<String, String>> suggestions = List.of(
                Map.of("label", "规划" + p1.parentCity() + "到" + p2.parentCity() + "路线",
                        "prompt", "从" + p1.parentCity() + "出发去" + p2.parentCity() + "玩4天")
        );
        String out = sb.toString().trim();
        return new PrimitiveResult("query_distance_transport", out, out, suggestions);
    }

    private record ResolvedPoint(String label, String parentCity, double lat, double lng) {}

    private ResolvedPoint resolvePoint(String name) {
        Optional<EntityGroundingService.GroundedStop> stopOpt = entityGroundingService.groundStop(name);
        if (stopOpt.isPresent()) {
            EntityGroundingService.GroundedStop s = stopOpt.get();
            return new ResolvedPoint(s.displayName(), s.parentCityName(), s.latitude(), s.longitude());
        }
        PlaceMatchService.PoiResolution res = placeMatchService.matchPois(
                name, 3, PlaceNameMatcher.MatchMode.STRICT_ENTITY, null);
        for (PlaceMatchService.ScoredPoi s : res.matches()) {
            CityPoiHeatMapper.PoiSearchRow r = s.row();
            if (r.getLatitude() != null && r.getLongitude() != null && r.getCityName() != null) {
                return new ResolvedPoint(r.getTitle(), r.getCityName(), r.getLatitude(), r.getLongitude());
            }
        }
        return null;
    }

    // ==================== 3. query_pois ====================

    private PrimitiveResult executePois(JsonNode p) {
        String city = textOrNull(p, "city");
        String province = textOrNull(p, "province");
        String keyword = textOrNull(p, "keyword");
        boolean freeOnly = boolOrFalse(p, "freeOnly");
        boolean requiresBooking = boolOrFalse(p, "requiresBooking");
        boolean openOnMonday = boolOrFalse(p, "openOnMonday");
        boolean anchorOnly = boolOrFalse(p, "anchorOnly");
        int limit = clampLimit(intOrDefault(p, "limit", 6), 8);

        StringBuilder sql = new StringBuilder("""
                SELECT e.title, e.anchor_name, e.city_name, c.province, e.base_score,
                       e.ticket_info, e.open_hours_status,
                       e.closed_rules_json, e.booking_lead_days, e.booking_difficulty,
                       e.booking_channel, e.summary, e.is_route_anchor
                FROM kb_city_guide_entry e
                LEFT JOIN kb_city_profile c ON c.id = e.city_id
                WHERE e.enabled = 1
                """);
        List<Object> args = new ArrayList<>();

        if (city != null) {
            String normCity = cityMasterService.resolveCanonicalCityName(city).orElse(city.replace("市", "").trim());
            sql.append(" AND e.city_name = ?");
            args.add(normCity);
        }
        if (province != null) {
            sql.append(" AND c.province LIKE ?");
            args.add("%" + province + "%");
        }
        if (keyword != null) {
            sql.append(" AND (e.title LIKE ? OR e.anchor_name LIKE ? OR e.summary LIKE ?)");
            String like = "%" + keyword + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        if (freeOnly) {
            sql.append(" AND (e.ticket_info LIKE '%免费%' OR e.ticket_info LIKE '%0元%' OR e.ticket_info = '免票')");
        }
        if (requiresBooking) {
            sql.append(" AND e.booking_lead_days > 0");
        }
        if (openOnMonday) {
            sql.append(" AND (e.closed_rules_json IS NULL OR e.closed_rules_json NOT LIKE '%MONDAY%')");
        }
        if (anchorOnly) {
            sql.append(" AND e.is_route_anchor = 1");
        }
        int sqlLimit = keyword != null ? Math.max(limit * 4, 24) : limit;
        sql.append(" ORDER BY e.is_route_anchor DESC, e.base_score DESC LIMIT ?");
        args.add(sqlLimit);

        List<Map<String, Object>> rawRows = jdbcTemplate.queryForList(sql.toString(), args.toArray());
        List<Map<String, Object>> rows = placeMatchService.filterQaPoiRows(
                keyword, rawRows, limit, city != null ? city : province);
        if (rows.isEmpty()) {
            return new PrimitiveResult("query_pois", "", "", List.of());
        }

        StringBuilder sb = new StringBuilder("景点参考信息：\n");
        for (Map<String, Object> r : rows) {
            String title = str(r.get("title"));
            String cityName = str(r.get("city_name"));
            String ticket = nonBlank(str(r.get("ticket_info")), "以官方现场为准");
            String hours = nonBlank(str(r.get("open_hours_status")), "常规开放");
            String closed = str(r.get("closed_rules_json")).contains("MONDAY") ? "周一闭馆（节假日除外）" : "常规每日开放";
            int leadDays = r.get("booking_lead_days") instanceof Number n ? n.intValue() : 0;
            String booking = leadDays > 0
                    ? String.format("需提前%d天预约（%s）", leadDays, nonBlank(str(r.get("booking_channel")), "官方小程序"))
                    : "常规可现场购票/预约";
            String summary = str(r.get("summary"));
            if (summary.length() > 60) summary = summary.substring(0, 60) + "…";
            sb.append(String.format("- %s（%s）：门票 %s｜开放 %s｜%s｜%s｜%s\n",
                    title, cityName, ticket, hours, closed, booking, summary));
        }
        String out = sb.toString().trim();
        return new PrimitiveResult("query_pois", out, out, List.of());
    }

    // ==================== 4. query_cities ====================

    private PrimitiveResult executeCities(AgentSkill.SkillContext ctx, JsonNode p, String rawQuery) {
        String city = textOrNull(p, "city");
        String province = textOrNull(p, "province");
        String region = textOrNull(p, "region");
        List<String> tags = readStringArray(p, "tags");
        Double dailyBudgetMax = doubleOrNull(p, "dailyBudgetMax");
        boolean trendingOnly = boolOrFalse(p, "trendingOnly");
        int limit = clampLimit(intOrDefault(p, "limit", 6), 8);

        String excludeOrigin = null;
        if (ctx != null && ctx.getMergedIntent() != null && ctx.getMergedIntent().getOrigin() != null) {
            excludeOrigin = ctx.getMergedIntent().getOrigin().replace("市", "").trim();
        } else if (ctx != null && ctx.getCurrentCity() != null && !ctx.getCurrentCity().isBlank()) {
            excludeOrigin = ctx.getCurrentCity().replace("市", "").trim();
        }

        List<KbCityProfile> all = cityMasterService.listAllEnabled();
        Map<Long, KbCityCostProfile> costByCity = new HashMap<>();
        for (KbCityCostProfile cp : costProfileMapper.selectList(null)) {
            if (cp.getCityId() != null) costByCity.put(cp.getCityId(), cp);
        }

        List<KbCityProfile> candidates;
        if (city != null) {
            candidates = cityMasterService.findByName(city).map(List::of).orElse(List.of());
        } else if (!tags.isEmpty()) {
            var disc = cityTagDiscoveryService.discoverCities(String.join(" ", tags) + " " + rawQuery, limit * 2);
            candidates = disc.hasMatches() ? disc.rankedCities() : all;
        } else {
            candidates = all;
        }

        if (city == null && excludeOrigin != null && !excludeOrigin.isBlank()) {
            String orig = excludeOrigin;
            candidates = candidates.stream()
                    .filter(c -> c.getCityName() == null || !c.getCityName().equals(orig))
                    .toList();
        }
        if (province != null) {
            candidates = candidates.stream()
                    .filter(c -> c.getProvince() != null && c.getProvince().contains(province))
                    .toList();
        }
        if (region != null) {
            candidates = candidates.stream()
                    .filter(c -> region.equals(c.getRegion()))
                    .toList();
        }
        if (dailyBudgetMax != null) {
            candidates = candidates.stream()
                    .filter(c -> {
                        KbCityCostProfile cp = costByCity.get(c.getId());
                        if (cp == null) return false;
                        double minDaily = bd(cp.getHotelMin()) + bd(cp.getFoodDailyMin()) + bd(cp.getTicketDailyMin()) + bd(cp.getLocalTransitDaily());
                        return minDaily <= dailyBudgetMax;
                    })
                    .toList();
        }

        if (trendingOnly) {
            Map<Long, CityDynamicHeatService.CityHeatScore> heat = cityDynamicHeatService.evaluateCities(candidates);
            int month = LocalDate.now().getMonthValue();
            boolean isWinter = (month == 12 || month <= 2);
            boolean isSummer = (month >= 6 && month <= 8);

            // Top-24 seasonal + heat pool, then pick diverse provinces/regions with slight rotation so it never repeats the exact same 5 cities
            List<KbCityProfile> topPool = new ArrayList<>(candidates.stream()
                    .sorted(Comparator.comparingDouble((KbCityProfile c) -> {
                        CityDynamicHeatService.CityHeatScore hs = heat.get(c.getId());
                        double base = hs != null ? (hs.totalScore() + hs.viralPoiBoost() * 1.4) : 0.0;
                        double seasonal = 0.0;
                        String reg = c.getRegion() == null ? "" : c.getRegion();
                        String prov = c.getProvince() == null ? "" : c.getProvince();
                        if (isWinter) {
                            if ("东北".equals(reg) || prov.contains("海南") || prov.contains("云南") || prov.contains("福建") || prov.contains("广西")) {
                                seasonal += 8.0;
                            }
                            if ("伊犁".equals(c.getCityName()) || "呼伦贝尔".equals(c.getCityName())) {
                                seasonal -= 14.0; // Summer grassland destinations shouldn't dominate December recommendations
                            }
                        } else if (isSummer) {
                            if ("西北".equals(reg) || "东北".equals(reg) || prov.contains("贵州") || prov.contains("云南") || prov.contains("山东")) {
                                seasonal += 8.0;
                            }
                        }
                        return base + seasonal;
                    }).reversed())
                    .limit(24)
                    .toList());

            java.util.Collections.shuffle(topPool);
            List<KbCityProfile> diverse = new ArrayList<>();
            Set<String> seenProvinces = new HashSet<>();
            for (KbCityProfile c : topPool) {
                String prov = nonBlank(c.getProvince(), c.getCityName());
                if (seenProvinces.add(prov)) {
                    diverse.add(c);
                    if (diverse.size() >= limit) break;
                }
            }
            if (diverse.size() < limit) {
                for (KbCityProfile c : topPool) {
                    if (!diverse.contains(c)) {
                        diverse.add(c);
                        if (diverse.size() >= limit) break;
                    }
                }
            }
            candidates = diverse;
        } else {
            candidates = candidates.stream()
                    .sorted(Comparator.comparingInt((KbCityProfile c) -> c.getPopularScore() != null ? c.getPopularScore() : 60).reversed())
                    .limit(limit)
                    .toList();
        }

        if (candidates.isEmpty()) {
            return new PrimitiveResult("query_cities", "", "", List.of());
        }

        StringBuilder sb = new StringBuilder("城市参考信息：\n");
        List<Map<String, String>> suggestions = new ArrayList<>();
        for (KbCityProfile c : candidates) {
            KbCityCostProfile cp = costByCity.get(c.getId());
            String costNote = "";
            if (cp != null) {
                int low = (int) Math.round(bd(cp.getHotelMin()) + bd(cp.getFoodDailyMin()) + bd(cp.getTicketDailyMin()) + bd(cp.getLocalTransitDaily()));
                int high = (int) Math.round(bd(cp.getHotelMax()) + bd(cp.getFoodDailyMax()) + bd(cp.getTicketDailyMax()) + bd(cp.getLocalTransitDaily()));
                costNote = String.format("｜日均参考花费 ¥%d–%d/天（住宿¥%.0f–%.0f，餐饮¥%.0f–%.0f）",
                        low, high, bd(cp.getHotelMin()), bd(cp.getHotelMax()), bd(cp.getFoodDailyMin()), bd(cp.getFoodDailyMax()));
            }
            sb.append(String.format("- %s（%s·%s）%s\n",
                    c.getCityName(), nonBlank(c.getProvince(), "中国"), nonBlank(c.getRegion(), ""), costNote));
            if (suggestions.size() < 3) {
                suggestions.add(Map.of("label", "规划" + c.getCityName() + "4天", "prompt", "帮我规划去" + c.getCityName() + "玩4天"));
            }
        }
        String out = sb.toString().trim();
        return new PrimitiveResult("query_cities", out, out, suggestions);
    }

    // ==================== 5. query_classic_routes ====================

    private PrimitiveResult executeClassicRoutes(JsonNode p) {
        String region = textOrNull(p, "region");
        String city = textOrNull(p, "city");
        Integer daysMin = intOrNull(p, "daysMin");
        Integer daysMax = intOrNull(p, "daysMax");
        int limit = clampLimit(intOrDefault(p, "limit", 4), 6);

        List<KbClassicRoute> all = classicRouteMapper.selectList(
                new LambdaQueryWrapper<KbClassicRoute>()
                        .eq(KbClassicRoute::getEnabled, true)
                        .orderByDesc(KbClassicRoute::getPopularity)
        );
        List<KbClassicRoute> filtered = all.stream()
                .filter(r -> {
                    if (region != null) {
                        String hay = (str(r.getRegionTag()) + " " + str(r.getTitle()) + " " + str(r.getSummary()));
                        if (!hay.contains(region)) return false;
                    }
                    if (city != null) {
                        String hay = (str(r.getOriginCity()) + " " + str(r.getNodesJson()) + " " + str(r.getTitle()));
                        if (!hay.contains(city)) return false;
                    }
                    if (daysMin != null && r.getMaxDays() != null && r.getMaxDays() < daysMin) return false;
                    if (daysMax != null && r.getMinDays() != null && r.getMinDays() > daysMax) return false;
                    return true;
                })
                .limit(limit)
                .toList();

        if (filtered.isEmpty()) {
            return new PrimitiveResult("query_classic_routes", "", "", List.of());
        }
        StringBuilder sb = new StringBuilder("经典路线参考：\n");
        for (KbClassicRoute r : filtered) {
            sb.append(String.format("- %s（建议 %d–%d 天｜%s）：%s\n",
                    r.getTitle(),
                    r.getMinDays() != null ? r.getMinDays() : 3,
                    r.getMaxDays() != null ? r.getMaxDays() : 5,
                    Boolean.TRUE.equals(r.getRoundTrip()) ? "环线/往返" : "单程串联",
                    nonBlank(r.getSummary(), r.getNodesJson())));
        }
        String out = sb.toString().trim();
        return new PrimitiveResult("query_classic_routes", out, out, List.of());
    }

    // ==================== 6. query_advisories ====================

    private PrimitiveResult executeAdvisories(JsonNode p) {
        String city = textOrNull(p, "city");
        String province = textOrNull(p, "province");
        String keyword = textOrNull(p, "keyword");
        int limit = clampLimit(intOrDefault(p, "limit", 5), 8);
        LocalDate today = LocalDate.now();

        LambdaQueryWrapper<KbDynamicAdvisory> qw = new LambdaQueryWrapper<KbDynamicAdvisory>()
                .eq(KbDynamicAdvisory::getEnabled, true)
                .and(w -> w.isNull(KbDynamicAdvisory::getValidUntil).or().ge(KbDynamicAdvisory::getValidUntil, today))
                .orderByDesc(KbDynamicAdvisory::getScorePenalty);
        if (city != null) {
            qw.like(KbDynamicAdvisory::getCityName, city.replace("市", "").trim());
        }
        if (keyword != null) {
            qw.and(w -> w.like(KbDynamicAdvisory::getTargetName, keyword).or().like(KbDynamicAdvisory::getSummary, keyword));
        }
        qw.last("LIMIT " + limit);

        List<KbDynamicAdvisory> rows = advisoryMapper.selectList(qw);
        if (province != null && !rows.isEmpty()) {
            Set<String> provCities = new LinkedHashSet<>();
            for (KbCityProfile c : cityMasterService.findEnabledByProvince(province)) {
                provCities.add(c.getCityName());
            }
            rows = rows.stream().filter(r -> r.getCityName() != null && provCities.contains(r.getCityName())).toList();
        }
        if (rows.isEmpty()) {
            return new PrimitiveResult("query_advisories", "目前暂未收到相关景区或城市的闭园、限流或恶劣天气预警，出行前建议再确认一次景区当日公告。", "", List.of());
        }
        StringBuilder sb = new StringBuilder("近期出行提醒与动态预警：\n");
        for (KbDynamicAdvisory a : rows) {
            sb.append(String.format("- %s %s：%s（%s）\n",
                    nonBlank(a.getCityName(), ""),
                    nonBlank(a.getTargetName(), ""),
                    nonBlank(a.getSummary(), "请留意景区最新通知"),
                    advisoryTypeCn(a.getAdvisoryType())));
        }
        String out = sb.toString().trim();
        return new PrimitiveResult("query_advisories", out, out, List.of());
    }

    // ==================== 7. query_holidays ====================

    private PrimitiveResult executeHolidays(JsonNode p) {
        Integer year = intOrNull(p, "year");
        String keyword = textOrNull(p, "keyword");
        LambdaQueryWrapper<KbHolidayCalendar> qw = new LambdaQueryWrapper<KbHolidayCalendar>()
                .orderByAsc(KbHolidayCalendar::getStartDate);
        if (year != null) {
            qw.eq(KbHolidayCalendar::getHolidayYear, year);
        } else {
            qw.ge(KbHolidayCalendar::getEndDate, LocalDate.now());
        }
        if (keyword != null) {
            qw.like(KbHolidayCalendar::getHolidayName, keyword);
        }
        qw.last("LIMIT 8");

        List<KbHolidayCalendar> rows = holidayCalendarMapper.selectList(qw);
        if (rows.isEmpty()) {
            return new PrimitiveResult("query_holidays", "", "", List.of());
        }
        StringBuilder sb = new StringBuilder("节假日安排参考：\n");
        for (KbHolidayCalendar h : rows) {
            sb.append(String.format("- %d年%s：%s 至 %s（共 %d 天）\n",
                    h.getHolidayYear(), h.getHolidayName(), h.getStartDate(), h.getEndDate(), h.getTotalDays()));
        }
        String out = sb.toString().trim();
        return new PrimitiveResult("query_holidays", out, out, List.of());
    }

    // ==================== 8. query_current_plans ====================

    private PrimitiveResult executeCurrentPlans(AgentSkill.SkillContext ctx, String rawQuery) {
        KnowledgeTool.ToolResult res = currentPlanContextTool.execute(ctx, rawQuery);
        if (res == null || !res.hasFacts()) {
            return new PrimitiveResult("query_current_plans", "", "", List.of());
        }
        return new PrimitiveResult("query_current_plans", res.groundedFacts(), res.directFallbackAnswer(), res.followupSuggestions());
    }

    // ==================== Helpers ====================

    private String textOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field)) return null;
        String v = node.path(field).asText("").trim();
        return (v.isBlank() || "null".equalsIgnoreCase(v)) ? null : v;
    }

    private List<String> readStringArray(JsonNode node, String field) {
        List<String> list = new ArrayList<>();
        if (node != null && node.path(field).isArray()) {
            for (JsonNode n : node.path(field)) {
                String v = n.asText("").trim();
                if (!v.isBlank() && !"null".equalsIgnoreCase(v)) list.add(v);
            }
        }
        return list;
    }

    private Double doubleOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field) || !node.path(field).isNumber()) return null;
        return node.path(field).asDouble();
    }

    private Integer intOrNull(JsonNode node, String field) {
        if (node == null || !node.hasNonNull(field) || !node.path(field).isNumber()) return null;
        return node.path(field).asInt();
    }

    private int intOrDefault(JsonNode node, String field, int def) {
        Integer v = intOrNull(node, field);
        return v != null ? v : def;
    }

    private boolean boolOrFalse(JsonNode node, String field) {
        return node != null && node.path(field).asBoolean(false);
    }

    private int clampLimit(int v, int max) {
        return Math.max(1, Math.min(v, max));
    }

    private LocalDate parseDate(String s, LocalDate def) {
        if (s == null) return def;
        try {
            return LocalDate.parse(s);
        } catch (Exception e) {
            return def;
        }
    }

    private double bd(BigDecimal b) {
        return b == null ? 0.0 : b.doubleValue();
    }

    private String str(Object o) {
        return o == null ? "" : String.valueOf(o).trim();
    }

    private String nonBlank(String v, String def) {
        return (v == null || v.isBlank()) ? def : v;
    }

    private String hubTypeCn(String type) {
        if (type == null) return "交通枢纽";
        return switch (type.toUpperCase()) {
            case "AIRPORT" -> "机场";
            case "HSR" -> "高铁站";
            case "TRAIN" -> "火车站";
            case "COACH" -> "长途客运站";
            default -> "交通枢纽";
        };
    }

    private String advisoryTypeCn(String type) {
        if (type == null) return "动态提醒";
        return switch (type.toUpperCase()) {
            case "RENOVATION" -> "维护修缮";
            case "CLOSED_TEMP" -> "临时闭园";
            case "WEATHER_ALERT" -> "天气预警";
            case "CROWD_SURGE" -> "客流高峰/限流";
            default -> "动态提醒";
        };
    }

    private String modeCn(MultiModalEdge e) {
        if (e == null || e.mode() == null) return "城际交通";
        return switch (e.mode().toUpperCase()) {
            case "HSR", "RAIL" -> "高铁/动车";
            case "TRAIN" -> "普通火车/卧铺";
            case "FLIGHT" -> "直飞航班";
            case "DRIVE" -> "自驾";
            case "CHARTER" -> "包车";
            case "BUS" -> "长途大巴";
            case "FERRY" -> "轮渡";
            case "INTERCITY_SUBWAY" -> "跨城地铁";
            default -> e.mode();
        };
    }

    private String formatMinutes(int minutes) {
        if (minutes < 60) return minutes + "分钟";
        int h = minutes / 60;
        int m = minutes % 60;
        return m == 0 ? (h + "小时") : (h + "小时" + m + "分");
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
