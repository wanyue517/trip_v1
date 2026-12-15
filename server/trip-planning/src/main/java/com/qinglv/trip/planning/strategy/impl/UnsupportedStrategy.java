package com.qinglv.trip.planning.strategy.impl;

import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.skill.AgentSkillRegistry;
import com.qinglv.trip.planning.strategy.IntentClassification;
import com.qinglv.trip.planning.strategy.IntentMode;
import com.qinglv.trip.planning.strategy.IntentModeStrategy;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class UnsupportedStrategy implements IntentModeStrategy {

    private final AgentSkillRegistry skillRegistry;

    @Override
    public IntentMode mode() {
        return IntentMode.UNSUPPORTED;
    }

    @Override
    public String classifierDescription() {
        return "明显与旅行无关、本产品不支持的请求（如写代码、股票理财、数学题、写论文等）。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        return skillRegistry.findEnabledSkill("SKILL_SCOPE_GUARD").orElseThrow().execute(ctx);
    }
}
