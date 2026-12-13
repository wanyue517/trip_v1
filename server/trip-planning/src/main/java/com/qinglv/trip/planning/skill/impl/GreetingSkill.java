package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.AgentMessageBuilder;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class GreetingSkill implements AgentSkill {

    private final AgentMessageBuilder messageBuilder;

    @Override
    public String skillId() {
        return "SKILL_GREETING";
    }

    @Override
    public String displayName() {
        return "自然寒暄引导";
    }

    @Override
    public String category() {
        return "DIALOG";
    }

    @Override
    public int defaultPriority() {
        return 5;
    }

    @Override
    public String routerDescription() {
        return "用户打招呼或轻度寒暄且无旅行实体时，自然回应并附上轻量灵感标签。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        List<AgentBlock> blocks = messageBuilder.buildGreetingBlocks(context.getLatestUserText());
        String summary = extractText(blocks, "你好呀！这次想去哪里玩呢？");
        return SkillResult.builder().blocks(blocks).summaryText(summary).build();
    }

    private String extractText(List<AgentBlock> blocks, String fallback) {
        return blocks.stream()
                .filter(b -> "TEXT".equals(b.getBlockType()))
                .map(b -> b.getPayload().get("text"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse(fallback);
    }
}
