package com.qinglv.trip.planning.automation.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Offline LLM Semantic Enrichment Engine for Curated POIs with 4 Guardrails:
 * 1. Amap Hard-Fact Veto: parses Amap open_time_range to veto impossible night/day flags & honor explicit closure text.
 * 2. Confidence Threshold: high-risk fields (closedWeekdays, reservationRequired, bookingLeadDays, pitfallWarning)
 *    are only emitted when highRiskConfidence >= 85 (or corroborated by Amap hard facts).
 * 3. Human Lock Protection: strips any field present in locked_fields_json so AI never overrides admin-verified values.
 * 4. Strict Whitelist & Bounds: validates enums (poiType, bestTimeSlot, daytimeViability) and clamps durationMin [30..480].
 *
 * Strictly DB-First: LLM never generates or overwrites coordinates, addresses, phones, ratings, or Amap IDs.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PoiSemanticEnrichmentService {

    public static final int MIN_SEMANTIC_CONFIDENCE = 70;
    public static final int HIGH_RISK_CONFIDENCE_THRESHOLD = 85;

    private static final Set<String> VALID_POI_TYPES = Set.of(
            "SCENIC", "CULTURE", "LANDMARK", "PARK", "DISTRICT", "EXPERIENCE", "FOOD_LANDMARK"
    );
    private static final Set<String> VALID_TIME_SLOTS = Set.of(
            "MORNING", "LUNCH", "AFTERNOON", "EVENING", "DINNER", "NIGHT", "ANY"
    );
    private static final Set<String> VALID_DAYTIME_VIABILITY = Set.of(
            "ALL_DAY", "DAY_ONLY", "NIGHT_BONUS", "NIGHT_ONLY"
    );
    private static final Pattern TIME_RANGE_PATTERN = Pattern.compile("(\\d{1,2}):(\\d{2})\\s*[-~至—]\\s*(\\d{1,2}):(\\d{2})");

    private final ModelGateway modelGateway;
    private final ObjectMapper objectMapper;

    public record PoiContextInput(
            String cityName,
            String title,
            String amapType,
            String address,
            String openTimeRange,
            Double externalRating,
            String existingSummary,
            Set<String> lockedFields
    ) {}

    public record EnrichmentResult(
            boolean enriched,
            Map<String, Object> fields,
            int confidence,
            int highRiskConfidence,
            List<String> guardrailNotes
    ) {
        public static EnrichmentResult empty(String reason) {
            return new EnrichmentResult(false, Map.of(), 0, 0, reason == null ? List.of() : List.of(reason));
        }
    }

    public boolean isLlmAvailable() {
        return modelGateway != null && modelGateway.isLiveConfigured();
    }

    public EnrichmentResult enrich(PoiContextInput input) {
        if (input == null || input.title() == null || input.title().isBlank()) {
            return EnrichmentResult.empty("标题为空");
        }
        if (!isLlmAvailable()) {
            return applyHardFactFallbackOnly(input);
        }

        String systemPrompt = """
                你是资深中国自由行旅游数据编辑。你的任务是根据给定城市和真实高德POI基础信息，仅补充“旅游玩法语义字段”。
                严格遵守：
                1. 只输出合法 JSON 对象，不要输出任何额外解释文字或 Markdown 代码块。
                2. 严禁输出或猜测经纬度、地址、电话。
                3. 如果你对闭馆日、是否必须预约、提前预约天数不确定，必须把 highRiskConfidence 设为 <= 70，宁可留空也绝不瞎编。
                4. 输出格式：
                {
                  "poiType": "SCENIC|CULTURE|LANDMARK|PARK|DISTRICT|EXPERIENCE|FOOD_LANDMARK",
                  "bestTimeSlot": "MORNING|AFTERNOON|EVENING|NIGHT|ANY",
                  "daytimeViability": "ALL_DAY|DAY_ONLY|NIGHT_BONUS|NIGHT_ONLY",
                  "durationMin": 120,
                  "closedWeekdays": "",
                  "reservationRequired": false,
                  "bookingLeadDays": 0,
                  "pitfallWarning": "",
                  "summary": "不超过40字的真实玩法亮点",
                  "confidence": 85,
                  "highRiskConfidence": 60
                }
                说明：
                - daytimeViability：ALL_DAY=全天适合；DAY_ONLY=仅白天适合（如博物馆/传统山岳/18点前关门景点）；NIGHT_BONUS=白天可去但夜景更出彩（如洪崖洞/外滩/夫子庙）；NIGHT_ONLY=白天基本无看点建议晚上去（如大唐不夜城/纯夜市）。
                - closedWeekdays：数字逗号分隔，1=周一..7=周日，无固定闭馆则留空字符串""。
                - durationMin：建议游玩分钟数（30~480）。
                """;

        String userPrompt = String.format(
                "城市：%s\n景点名称：%s\n高德分类：%s\n地址：%s\n高德营业时间：%s\n高德评分：%s",
                nonBlank(input.cityName(), "-"),
                input.title(),
                nonBlank(input.amapType(), "-"),
                nonBlank(input.address(), "-"),
                nonBlank(input.openTimeRange(), "未知"),
                input.externalRating() != null ? input.externalRating() : "未知"
        );

        try {
            Optional<String> rawOpt = modelGateway.generateJson(systemPrompt, userPrompt);
            if (rawOpt.isEmpty()) {
                return applyHardFactFallbackOnly(input);
            }
            String cleaned = rawOpt.get().trim();
            int start = cleaned.indexOf('{');
            int end = cleaned.lastIndexOf('}');
            if (start < 0 || end <= start) {
                return applyHardFactFallbackOnly(input);
            }
            JsonNode node = objectMapper.readTree(cleaned.substring(start, end + 1));
            return applyGuardrails(input, node);
        } catch (Exception ex) {
            log.warn("LLM semantic enrichment failed for {} ({}): {}", input.title(), input.cityName(), ex.getMessage());
            return applyHardFactFallbackOnly(input);
        }
    }

    /**
     * Applies all 4 guardrails on top of LLM output and Amap hard facts.
     */
    EnrichmentResult applyGuardrails(PoiContextInput input, JsonNode node) {
        List<String> notes = new ArrayList<>();
        int confidence = clampInt(node.path("confidence").asInt(0), 0, 100);
        int highRiskConfidence = clampInt(node.path("highRiskConfidence").asInt(0), 0, 100);

        if (confidence < MIN_SEMANTIC_CONFIDENCE) {
            notes.add("LLM整体置信度过低(" + confidence + "<" + MIN_SEMANTIC_CONFIDENCE + ")，仅保留高德硬事实");
            return applyHardFactFallbackOnly(input);
        }

        Map<String, Object> fields = new LinkedHashMap<>();

        // Validate enums & bounds
        String poiType = node.path("poiType").asText("").trim().toUpperCase(Locale.ROOT);
        if (VALID_POI_TYPES.contains(poiType)) {
            fields.put("poiType", poiType);
        }
        String bestTimeSlot = node.path("bestTimeSlot").asText("").trim().toUpperCase(Locale.ROOT);
        if (VALID_TIME_SLOTS.contains(bestTimeSlot)) {
            fields.put("bestTimeSlot", bestTimeSlot);
        }
        String daytimeViability = node.path("daytimeViability").asText("").trim().toUpperCase(Locale.ROOT);
        if (VALID_DAYTIME_VIABILITY.contains(daytimeViability)) {
            fields.put("daytimeViability", daytimeViability);
        }
        if (node.has("durationMin") && node.path("durationMin").isNumber()) {
            int dur = clampInt(node.path("durationMin").asInt(120), 30, 480);
            // Round to nearest 15 mins for crisp UX
            dur = Math.max(30, (int) (Math.round(dur / 15.0) * 15));
            fields.put("durationMin", dur);
        }
        String summary = node.path("summary").asText("").trim();
        if (summary.length() >= 8) {
            fields.put("summary", summary.length() > 60 ? summary.substring(0, 60) : summary);
        }

        // Guardrail 2: High-Risk Confidence Gate (>= 85)
        if (highRiskConfidence >= HIGH_RISK_CONFIDENCE_THRESHOLD) {
            String closedWeekdays = sanitizeWeekdays(node.path("closedWeekdays").asText(""));
            if (!closedWeekdays.isEmpty()) {
                fields.put("closedWeekdays", closedWeekdays);
            }
            if (node.has("reservationRequired") && node.path("reservationRequired").isBoolean()) {
                boolean req = node.path("reservationRequired").asBoolean();
                fields.put("reservationRequired", req);
                if (req && node.has("bookingLeadDays") && node.path("bookingLeadDays").isNumber()) {
                    int lead = clampInt(node.path("bookingLeadDays").asInt(0), 0, 30);
                    if (lead > 0) {
                        fields.put("bookingLeadDays", lead);
                    }
                }
            }
            String pitfall = node.path("pitfallWarning").asText("").trim();
            if (pitfall.length() >= 4) {
                fields.put("pitfallWarning", pitfall.length() > 50 ? pitfall.substring(0, 50) : pitfall);
            }
        } else {
            notes.add("高风险字段置信度(" + highRiskConfidence + "<85)，已丢弃AI猜测的闭馆/预约/避坑字段");
        }

        // Guardrail 1: Amap Hard-Fact Veto on open_time_range
        applyAmapOpenTimeVeto(input.openTimeRange(), fields, notes);

        // Guardrail 3: Locked Fields Protection
        stripLockedFields(fields, input.lockedFields(), notes);

        return new EnrichmentResult(!fields.isEmpty(), fields, confidence, highRiskConfidence, notes);
    }

    private EnrichmentResult applyHardFactFallbackOnly(PoiContextInput input) {
        Map<String, Object> fields = new LinkedHashMap<>();
        List<String> notes = new ArrayList<>();
        applyAmapOpenTimeVeto(input.openTimeRange(), fields, notes);
        stripLockedFields(fields, input.lockedFields(), notes);
        return new EnrichmentResult(!fields.isEmpty(), fields, fields.isEmpty() ? 0 : 90, fields.isEmpty() ? 0 : 90, notes);
    }

    /**
     * Guardrail 1: Cross-check against Amap's authoritative open_time_range.
     */
    private void applyAmapOpenTimeVeto(String openTimeRange, Map<String, Object> fields, List<String> notes) {
        if (openTimeRange == null || openTimeRange.isBlank()) {
            return;
        }
        String raw = openTimeRange.trim();

        // Explicit Monday closure from Amap text is an authoritative hard fact
        if (raw.contains("周一闭馆") || raw.contains("周一不开放") || raw.contains("每周一闭馆") || raw.contains("周一休馆")) {
            fields.put("closedWeekdays", "1");
            notes.add("高德营业时间明确包含周一闭馆，已写入硬事实 closedWeekdays=1");
        }

        Matcher m = TIME_RANGE_PATTERN.matcher(raw);
        if (m.find()) {
            int openHour = safeParseInt(m.group(1), -1);
            int closeHour = safeParseInt(m.group(3), -1);
            int closeMin = safeParseInt(m.group(4), 0);
            if (openHour >= 0 && closeHour >= 0) {
                // Case A: Closes at or before 18:30 (and not overnight like 09:00-02:00)
                boolean closesEarly = closeHour >= openHour && (closeHour < 18 || (closeHour == 18 && closeMin <= 30));
                if (closesEarly) {
                    Object dv = fields.get("daytimeViability");
                    if ("NIGHT_ONLY".equals(dv) || "NIGHT_BONUS".equals(dv)) {
                        fields.put("daytimeViability", "DAY_ONLY");
                        notes.add("高德硬事实一票否决：闭园时间 " + m.group(3) + ":" + m.group(4) + " <= 18:30，已将 " + dv + " 纠正为 DAY_ONLY");
                    } else if (dv == null) {
                        fields.put("daytimeViability", "DAY_ONLY");
                    }
                    Object slot = fields.get("bestTimeSlot");
                    if ("NIGHT".equals(slot) || "EVENING".equals(slot)) {
                        fields.put("bestTimeSlot", "MORNING");
                        notes.add("高德硬事实一票否决：傍晚前闭园，已将 bestTimeSlot 纠正为 MORNING");
                    }
                }
                // Case B: Opens at or after 16:00 (evening/night-only venue)
                if (openHour >= 16) {
                    fields.put("daytimeViability", "NIGHT_ONLY");
                    fields.put("bestTimeSlot", "NIGHT");
                    notes.add("高德硬事实校验：16:00后开放，已标记为 NIGHT_ONLY");
                }
            }
        }
    }

    private void stripLockedFields(Map<String, Object> fields, Set<String> lockedFields, List<String> notes) {
        if (lockedFields == null || lockedFields.isEmpty()) return;
        List<String> removed = new ArrayList<>();
        for (String lf : lockedFields) {
            if (fields.remove(lf) != null) {
                removed.add(lf);
            }
        }
        if (!removed.isEmpty()) {
            notes.add("跳过人工锁定字段：" + String.join(",", removed));
        }
    }

    public Set<String> parseLockedFields(String lockedFieldsJson) {
        if (lockedFieldsJson == null || lockedFieldsJson.isBlank()) {
            return Set.of();
        }
        try {
            List<String> list = objectMapper.readValue(lockedFieldsJson, new TypeReference<>() {});
            return new LinkedHashSet<>(list);
        } catch (Exception ex) {
            return Set.of();
        }
    }

    private String sanitizeWeekdays(String raw) {
        if (raw == null || raw.isBlank()) return "";
        Set<String> valid = new LinkedHashSet<>();
        for (String p : raw.split("[,，\\s]+")) {
            String t = p.trim();
            if (t.matches("[1-7]")) {
                valid.add(t);
            }
        }
        return String.join(",", valid);
    }

    private int clampInt(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    private int safeParseInt(String s, int def) {
        try {
            return Integer.parseInt(s);
        } catch (Exception e) {
            return def;
        }
    }

    private String nonBlank(String s, String def) {
        return (s == null || s.isBlank()) ? def : s;
    }
}
