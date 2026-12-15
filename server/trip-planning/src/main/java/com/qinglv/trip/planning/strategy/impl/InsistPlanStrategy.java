package com.qinglv.trip.planning.strategy.impl;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.skill.AgentSkillRegistry;
import com.qinglv.trip.planning.strategy.IntentClassification;
import com.qinglv.trip.planning.strategy.IntentMode;
import com.qinglv.trip.planning.strategy.IntentModeStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class InsistPlanStrategy implements IntentModeStrategy {

    private final AgentSkillRegistry skillRegistry;

    @Override
    public IntentMode mode() {
        return IntentMode.INSIST_PLAN;
    }

    @Override
    public String classifierDescription() {
        return "用户明确表示忽略距离/耗时提醒，坚持按当前已选城市强行规划路线（如：仍然这样规划、坚持去、照样帮我排）。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        TravelIntent merged = ctx.getMergedIntent();
        if (merged.getMissingFields() != null && !merged.getMissingFields().isEmpty()) {
            return skillRegistry.findEnabledSkill("SKILL_SLOT_CLARIFY").orElseThrow().execute(ctx);
        }
        return skillRegistry.findEnabledSkill("SKILL_ROUTE_PLAN").orElseThrow().execute(ctx);
    }
}
