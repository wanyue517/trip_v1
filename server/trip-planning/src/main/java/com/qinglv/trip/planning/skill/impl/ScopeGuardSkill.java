package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.AgentMessageBuilder;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
@RequiredArgsConstructor
public class ScopeGuardSkill implements AgentSkill {

    private final ModelGateway modelGateway;
    private final AgentMessageBuilder messageBuilder;

    @Override
    public String skillId() {
        return "SKILL_SCOPE_GUARD";
    }

    @Override
    public String displayName() {
        return "范围边界守卫";
    }

    @Override
    public String category() {
        return "DIALOG";
    }

    @Override
    public int defaultPriority() {
        return 10;
    }

    @Override
    public String routerDescription() {
        return "用户提问明显偏离旅行规划/地理/攻略/出行范围（如写代码、炒股、做数学题、法律医疗等）时触发，礼貌打招呼并说明范围。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        String fallback = "你好呀～我是专注帮你规划旅行路线与攻略的助手，这个问题超出我的范围啦。如果想聊聊去哪玩、怎么排行程，随时告诉我！";
        String reply = fallback;
        if (modelGateway.isLiveConfigured() && context.getLatestUserText() != null) {
            String sys = "你是轻旅AI旅行规划助手。用户问了一个和旅行无关的问题。请用1到2句温和礼貌的话打招呼并说明这超出了旅行规划范围（不超过55字），顺便引导回旅行话题。";
            reply = modelGateway.generateText(sys, "用户说：" + context.getLatestUserText()).orElse(fallback);
        }
        List<AgentBlock> blocks = List.of(
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("TEXT")
                        .payload(Map.of("text", reply))
                        .build(),
                messageBuilder.buildGreetingBlocks("hi").get(1)
        );
        return SkillResult.builder().blocks(blocks).summaryText(reply).build();
    }
}
