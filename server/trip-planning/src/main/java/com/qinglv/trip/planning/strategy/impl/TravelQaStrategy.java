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
        return "纯咨询/查知识库问题，不触发排路线：包括查两地票价与哪种交通最划算、问「最近哪个城市值得去/最近有什么热门景点」、查天气穿衣、查景点门票/闭馆时间/距离、对比已有方案差异、或询问出境游。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        return skillRegistry.findEnabledSkill("SKILL_TRAVEL_QA")
                .or(() -> skillRegistry.findEnabledSkill("SKILL_GREETING"))
                .orElseThrow()
                .execute(ctx);
    }
}
