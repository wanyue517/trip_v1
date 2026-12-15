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
public class CasualChatStrategy implements IntentModeStrategy {

    private final AgentSkillRegistry skillRegistry;

    @Override
    public IntentMode mode() {
        return IntentMode.CASUAL_CHAT;
    }

    @Override
    public String classifierDescription() {
        return "日常打招呼、寒暄、感谢或轻量闲聊（如：你好、在吗、谢谢你）。";
    }

    @Override
    public AgentSkill.SkillResult handle(AgentSkill.SkillContext ctx, IntentClassification classification) {
        return skillRegistry.findEnabledSkill("SKILL_GREETING").orElseThrow().execute(ctx);
    }
}
