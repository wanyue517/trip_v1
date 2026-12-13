package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.AgentMessageBuilder;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class TravelQaSkill implements AgentSkill {

    private final AgentMessageBuilder messageBuilder;

    @Override
    public String skillId() {
        return "SKILL_TRAVEL_QA";
    }

    @Override
    public String displayName() {
        return "旅行问答顾问";
    }

    @Override
    public String category() {
        return "DIALOG";
    }

    @Override
    public int defaultPriority() {
        return 30;
    }

    @Override
    public String routerDescription() {
        return "用户咨询天气、穿衣、门票预约、周一闭馆、避坑、方案对比解读等旅行问题时直接解答。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        List<AgentBlock> blocks = messageBuilder.buildConversationalQaBlocks(
                context.getMergedIntent(), context.getLatestUserText(), context.getRecentHistory());
        String summary = blocks.stream()
                .filter(b -> "TEXT".equals(b.getBlockType()))
                .map(b -> b.getPayload().get("text"))
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .findFirst()
                .orElse("已为你解答。");
        return SkillResult.builder().blocks(blocks).summaryText(summary).build();
    }
}
