package com.qinglv.trip.planning.skill;

import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Unified pluggable intent router.
 * Determines which AgentSkill should handle the current turn without hardcoded monoliths.
 */
@Component
@RequiredArgsConstructor
public class AgentIntentRouter {

    private static final List<String> REGION_KEYWORDS = List.of(
            "山西", "云南", "川西", "江浙沪", "江南", "新疆", "西藏", "青海", "甘肃", "贵州",
            "广西", "福建", "山东", "东北", "海南", "潮汕", "湘西", "甘南", "皖南"
    );

    private static final List<String> OUT_OF_SCOPE_KEYWORDS = List.of(
            "写代码", "python", "java", "爬虫", "算法题", "股票", "涨跌", "基金", "比特币",
            "高数", "微积分", "写论文", "翻译这段代码", "sql语句"
    );

    private static final Set<String> FAR_REGIONS = Set.of("新疆", "西藏", "拉萨", "乌鲁木齐", "喀纳斯");

    private final AgentSkillRegistry registry;
    private final ModelGateway modelGateway;

    public RouteDecision route(AgentSkill.SkillContext ctx) {
        String text = ctx.getLatestUserText() == null ? "" : ctx.getLatestUserText().trim();
        String lower = text.toLowerCase();
        TravelIntent merged = ctx.getMergedIntent();
        boolean hasWidget = ctx.getWidgetResponse() != null && !ctx.getWidgetResponse().isEmpty();

        // 1. Out-of-scope guard (e.g. coding, stock market, math homework)
        if (!hasWidget && !text.isBlank() && OUT_OF_SCOPE_KEYWORDS.stream().anyMatch(lower::contains)) {
            return new RouteDecision("SKILL_SCOPE_GUARD", null, null);
        }

        // 2. Casual greeting with no travel slots yet
        if (!hasWidget && isCasualGreeting(merged, text)) {
            return new RouteDecision("SKILL_GREETING", null, null);
        }

        // 3. Hard feasibility conflict check (e.g. <= 2 days to Xinjiang/Tibet)
        if (!hasWidget && merged.getDays() != null && merged.getDays() <= 2) {
            boolean farTarget = FAR_REGIONS.stream().anyMatch(text::contains)
                    || (merged.getMustVisit() != null && merged.getMustVisit().stream().anyMatch(FAR_REGIONS::contains));
            if (farTarget) {
                return new RouteDecision(
                        "SKILL_FEASIBILITY_CHECK",
                        null,
                        merged.getDays() + " 天时间去偏远长途目的地，光往返交通就会占掉大部分时间，建议拉长天数或换高铁直达周边："
                );
            }
        }

        // 4. Province / Region recommendation (e.g. "西安到山西七日游")
        if (!hasWidget && !text.isBlank()) {
            String detectedRegion = REGION_KEYWORDS.stream()
                    .filter(text::contains)
                    .findFirst()
                    .orElse(null);
            if (detectedRegion != null && (merged.getMustVisit() == null || merged.getMustVisit().size() <= 1)) {
                // If the only item in mustVisit is actually the origin ("西安到山西") or the region itself ("山西省"), clear it
                if (merged.getMustVisit() != null && merged.getMustVisit().size() == 1) {
                    String firstCity = merged.getMustVisit().get(0);
                    if (merged.getOrigin() == null && (text.contains(firstCity + "到" + detectedRegion) || text.contains(firstCity + "去" + detectedRegion))) {
                        merged.setOrigin(firstCity);
                        merged.setMustVisit(new java.util.ArrayList<>());
                    } else if (firstCity.replace("省", "").replace("自治区", "").equals(detectedRegion)) {
                        merged.setMustVisit(new java.util.ArrayList<>());
                    }
                }
                if (merged.getMustVisit() == null || merged.getMustVisit().isEmpty()) {
                    return new RouteDecision("SKILL_REGION_RECOMMEND", detectedRegion, null);
                }
            }
        }

        // 5. General travel Q&A (only when live LLM is configured and core route slots unchanged)
        if (!hasWidget && modelGateway.isLiveConfigured() && isGeneralQuestion(ctx.getPreviousIntent(), merged, text)) {
            return new RouteDecision("SKILL_TRAVEL_QA", null, null);
        }

        // 6. Missing core planning slots -> Clarify via interactive widget
        if (merged.getMissingFields() != null && !merged.getMissingFields().isEmpty()) {
            return new RouteDecision("SKILL_SLOT_CLARIFY", null, null);
        }

        // 7. All slots ready -> Trigger route planning engine
        return new RouteDecision("SKILL_ROUTE_PLAN", null, null);
    }

    public AgentSkill resolveSkill(String skillId) {
        return registry.findEnabledSkill(skillId)
                .or(() -> registry.findEnabledSkill("SKILL_SLOT_CLARIFY"))
                .orElseThrow();
    }

    private boolean isCasualGreeting(TravelIntent merged, String text) {
        if (text.isBlank()) return false;
        boolean noSlotsYet = (merged.getOrigin() == null || merged.getOrigin().isBlank())
                && (merged.getMustVisit() == null || merged.getMustVisit().isEmpty())
                && merged.getDays() == null && merged.getStartDate() == null;
        if (!noSlotsYet) return false;
        String norm = text.toLowerCase().replaceAll("[!！?？.,，。~～\\s]", "");
        return norm.length() <= 12 && (
                norm.equals("你好") || norm.equals("您好") || norm.equals("嗨") || norm.equals("哈喽")
                        || norm.equals("在吗") || norm.equals("hi") || norm.equals("hello")
                        || norm.equals("早上好") || norm.equals("下午好") || norm.equals("晚上好") || norm.equals("你好呀")
        );
    }

    private boolean isGeneralQuestion(TravelIntent prev, TravelIntent merged, String text) {
        if (text.isBlank()) return false;
        boolean looksLikeQ = text.contains("?") || text.contains("？") || text.contains("吗")
                || text.contains("怎么") || text.contains("冷不冷") || text.contains("天气")
                || text.contains("穿什么") || text.contains("带什么") || text.contains("闭馆")
                || text.contains("还是") || text.contains("哪个好");
        if (!looksLikeQ) return false;
        if (prev == null) {
            return merged.getOrigin() == null
                    && (merged.getMustVisit() == null || merged.getMustVisit().isEmpty())
                    && merged.getDays() == null;
        }
        return java.util.Objects.equals(prev.getOrigin(), merged.getOrigin())
                && java.util.Objects.equals(prev.getMustVisit(), merged.getMustVisit())
                && java.util.Objects.equals(prev.getDays(), merged.getDays())
                && java.util.Objects.equals(prev.getStartDate(), merged.getStartDate());
    }

    public record RouteDecision(String skillId, String detectedRegion, String conflictReason) {
    }
}
