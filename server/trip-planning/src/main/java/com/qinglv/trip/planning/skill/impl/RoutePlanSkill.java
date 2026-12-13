package com.qinglv.trip.planning.skill.impl;

import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.AgentMessageBuilder;
import com.qinglv.trip.planning.service.PlanningJobService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.vo.PlanningJobVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@RequiredArgsConstructor
public class RoutePlanSkill implements AgentSkill {

    private final PlanningJobService planningJobService;
    private final AgentMessageBuilder messageBuilder;

    @Override
    public String skillId() {
        return "SKILL_ROUTE_PLAN";
    }

    @Override
    public String displayName() {
        return "城际顺路规划引擎";
    }

    @Override
    public String category() {
        return "PLANNING";
    }

    @Override
    public int defaultPriority() {
        return 50;
    }

    @Override
    public String routerDescription() {
        return "出发地、目的地城市与天数条件齐全时，触发异步城际顺路优化并生成多套可对比方案卡。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        PlanningJobVO job = planningJobService.createJob(
                context.getOwnerId(),
                context.getConversationId(),
                context.getIntentSnapshotId(),
                "conv_" + context.getConversationId() + "_v" + context.getIntentVersionNo()
        );
        List<AgentBlock> blocks = messageBuilder.buildPlanningStartedBlocks(context.getMergedIntent(), job.getJobId());
        return SkillResult.builder()
                .blocks(blocks)
                .summaryText("正在为你规划顺路方案…")
                .activeJobId(job.getJobId())
                .build();
    }
}
