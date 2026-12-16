package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.skill.AgentSkill;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

@Component
public class FeasibilityCheckSkill implements AgentSkill {

    @Override
    public String skillId() {
        return "SKILL_FEASIBILITY_CHECK";
    }

    @Override
    public String displayName() {
        return "可行性冲突校验";
    }

    @Override
    public String category() {
        return "PLANNING";
    }

    @Override
    public int defaultPriority() {
        return 15;
    }

    @Override
    public String routerDescription() {
        return "当用户天数、预算与跨度明显物理不可行（如2天去新疆/西藏或预算极低）时，诚实说明冲突并给出可点击的折中放宽选项。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        String reason = context.getConflictReason() != null
                ? context.getConflictReason()
                : "当前时间或预算与目的地跨度存在明显冲突，强行安排会大部分时间都在赶路。";
        List<Map<String, String>> suggestions = (context.getConflictAlternatives() != null && !context.getConflictAlternatives().isEmpty())
                ? context.getConflictAlternatives()
                : List.of(
                        Map.of("label", "仍然这样规划", "prompt", "我确定都想去，仍然按当前城市规划"),
                        Map.of("label", "拉长到 6 天", "prompt", "把游玩天数拉长到6天重新规划"),
                        Map.of("label", "改去高铁2小时周边", "prompt", "改去从出发地高铁2小时内可达的周边城市玩2天")
                );
        List<AgentBlock> blocks = List.of(
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("TEXT")
                        .payload(Map.of("text", reason))
                        .build(),
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("FOLLOWUP_SUGGESTIONS")
                        .payload(Map.of("suggestions", suggestions))
                        .build()
        );
        return SkillResult.builder().blocks(blocks).summaryText(reason).build();
    }
}
