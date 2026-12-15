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
public class TravelQaStrategy implements IntentModeStrategy {

    private final AgentSkillRegistry skillRegistry;

    @Override
    public IntentMode mode() {
        return IntentMode.TRAVEL_QA;
    }

    @Override
    public String classifierDescription() {
        return "用户咨询旅行相关常识、天气穿衣、景点闭馆时间、特产美食或两地对比，不要求立刻生成路线。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        return skillRegistry.findEnabledSkill("SKILL_TRAVEL_QA")
                .or(() -> skillRegistry.findEnabledSkill("SKILL_GREETING"))
                .orElseThrow()
                .execute(ctx);
    }
}
