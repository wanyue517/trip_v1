package com.qinglv.trip.planning.strategy.impl;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.quality.FeasibilityGateService;
import com.qinglv.trip.planning.service.CityFeasibilityEvaluator;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.skill.AgentSkillRegistry;
import com.qinglv.trip.planning.strategy.IntentClassification;
import com.qinglv.trip.planning.strategy.IntentMode;
import com.qinglv.trip.planning.strategy.IntentModeStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;
import java.util.Set;

@Component
@RequiredArgsConstructor
public class PlanOrRefineStrategy implements IntentModeStrategy {

    private static final Set<String> FAR_REGIONS = Set.of("新疆", "西藏", "拉萨", "乌鲁木齐", "喀纳斯");

    private final AgentSkillRegistry skillRegistry;
    private final CityFeasibilityEvaluator feasibilityEvaluator;
    private final FeasibilityGateService feasibilityGateService;

    @Override
    public IntentMode mode() {
        return IntentMode.PLAN_OR_REFINE;
    }

    @Override
    public String classifierDescription() {
        return "用户给出了具体的出发地、目的地城市、出行日期/天数、预算、人数或交通偏好，或提交了卡片选择，准备生成或修改路线方案。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        TravelIntent merged = ctx.getMergedIntent();

        // 1. Missing destination -> NEVER force a bare destination picker form;
        //    use constrained reachability / popular direction recommendations + natural conversational text!
        if (merged.getMissingFields() != null && merged.getMissingFields().contains("mustVisit")) {
            ctx.setDetectedRegion(buildConstrainedDiscoveryLabel(merged, ctx.getLatestUserText()));
            return skillRegistry.findEnabledSkill("SKILL_REGION_RECOMMEND").orElseThrow().execute(ctx);
        }

        // 2. Missing origin or dateRange -> interactive clarification
        if (merged.getMissingFields() != null && !merged.getMissingFields().isEmpty()) {
            return skillRegistry.findEnabledSkill("SKILL_SLOT_CLARIFY").orElseThrow().execute(ctx);
        }

        // 3. Hard-Constraint Feasibility Gate (runs right before route generation unless user explicitly forced override)
        String latestText = ctx.getLatestUserText() == null ? "" : ctx.getLatestUserText();
        boolean userForcedOverride = latestText.contains("仍然按当前") || latestText.contains("强制规划");
        if (!userForcedOverride) {
            FeasibilityGateService.FeasibilityResult gate = feasibilityGateService.evaluate(merged);
            if (!gate.feasible()) {
                ctx.setConflictReason(gate.userMessage());
                ctx.setConflictAlternatives(gate.alternatives());
                return skillRegistry.findEnabledSkill("SKILL_FEASIBILITY_CHECK").orElseThrow().execute(ctx);
            }
            if (merged.getDays() != null && merged.getDays() <= 2
                    && merged.getMustVisit() != null
                    && merged.getMustVisit().stream().anyMatch(FAR_REGIONS::contains)) {
                ctx.setConflictReason(merged.getDays() + " 天时间去偏远长途目的地，光往返交通就会占掉大部分时间，建议拉长天数或换高铁直达周边：");
                return skillRegistry.findEnabledSkill("SKILL_FEASIBILITY_CHECK").orElseThrow().execute(ctx);
            }
            Optional<String> splitWarning = feasibilityEvaluator.evaluateGeographicSplitWarning(
                    merged.getMustVisit(), merged.getDays());
            if (splitWarning.isPresent()) {
                ctx.setConflictReason(splitWarning.get());
                return skillRegistry.findEnabledSkill("SKILL_FEASIBILITY_CHECK").orElseThrow().execute(ctx);
            }
        }

        // 4. All slots ready & feasible -> generate grounded multi-modal plans
        return skillRegistry.findEnabledSkill("SKILL_ROUTE_PLAN").orElseThrow().execute(ctx);
    }

    private String buildConstrainedDiscoveryLabel(TravelIntent intent, String latestText) {
        String text = latestText == null ? "" : latestText;
        boolean isSelfDrive = text.contains("自驾") || text.contains("开车")
                || (intent.getPreferredModes() != null && intent.getPreferredModes().contains("DRIVE"))
                || (intent.getForbiddenModes() != null
                && intent.getForbiddenModes().contains("FLIGHT")
                && intent.getForbiddenModes().contains("RAIL"));
        String origin = intent.getOrigin();
        Integer days = intent.getDays();
        if (origin != null && !origin.isBlank() && isSelfDrive) {
            return origin + "出发" + (days != null ? days + "天" : "") + "自驾";
        }
        if (origin != null && !origin.isBlank() && days != null) {
            return origin + "出发" + days + "天周边";
        }
        if (origin != null && !origin.isBlank()) {
            return origin + "出发热门方向";
        }
        return "热门方向";
    }
}
