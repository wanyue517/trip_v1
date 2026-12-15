package com.qinglv.trip.planning.strategy.impl;

import com.qinglv.trip.planning.domain.model.TravelIntent;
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

        // 1. Missing core slots -> interactive clarification widget
        if (merged.getMissingFields() != null && !merged.getMissingFields().isEmpty()) {
            return skillRegistry.findEnabledSkill("SKILL_SLOT_CLARIFY").orElseThrow().execute(ctx);
        }

        // 2. Feasibility checks ONLY run right before route generation (never blocking discovery/Q&A!)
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

        // 3. All slots ready & feasible -> generate grounded multi-modal plans
        return skillRegistry.findEnabledSkill("SKILL_ROUTE_PLAN").orElseThrow().execute(ctx);
    }
}
