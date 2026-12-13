package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.AgentMessageBuilder;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class SlotClarifySkill implements AgentSkill {

    private final AgentMessageBuilder messageBuilder;

    @Override
    public String skillId() {
        return "SKILL_SLOT_CLARIFY";
    }

    @Override
    public String displayName() {
        return "精准交互槽位补齐";
    }

    @Override
    public String category() {
        return "PLANNING";
    }

    @Override
    public int defaultPriority() {
        return 40;
    }

    @Override
    public String routerDescription() {
        return "用户明确要规划旅行但缺少关键槽位（目的地/出发地/日期）时，弹出单张交互卡片快速补齐。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        List<AgentBlock> blocks = messageBuilder.buildClarificationBlocks(
                context.getMergedIntent(), context.getLatestUserText(), context.getRecentHistory());
        String summary = blocks.stream()
                .filter(b -> "TEXT".equals(b.getBlockType()))
                .map(b -> b.getPayload().get("text"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse("请补充行程信息");
        return SkillResult.builder().blocks(blocks).summaryText(summary).build();
    }
}
