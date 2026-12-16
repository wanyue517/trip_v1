package com.qinglv.trip.planning.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.planning.domain.entity.PlanCandidate;
import com.qinglv.trip.planning.domain.entity.PlanningJob;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.mapper.PlanCandidateMapper;
import com.qinglv.trip.planning.mapper.PlanningJobMapper;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/**
 * Read-only KnowledgeTool injecting the latest generated PlanCandidate list in this conversation
 * so users asking "方案1和方案2差在哪 / 方案2预算多少 / 坐车累不累" receive exact grounded figures.
 */
@Component
@RequiredArgsConstructor
public class CurrentPlanContextTool implements KnowledgeTool {

    private final PlanningJobMapper planningJobMapper;
    private final PlanCandidateMapper planCandidateMapper;
    private final JsonCodec jsonCodec;

    @Override
    public String toolName() {
        return "CurrentPlanContextTool";
    }

    @Override
    public String description() {
        return "读取当前会话最新生成的候选路线方案，解答方案间耗时、预算、交通方式差异。";
    }

    @Override
    public int priority() {
        return 20;
    }

    @Override
    public Set<QueryDomain> supportedDomains() {
        return Set.of(QueryDomain.PLAN_COMPARE);
    }

    @Override
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (ctx.getConversationId() == null || query == null) return false;
        return query.contains("方案") || query.contains("差在哪") || query.contains("区别")
                || query.contains("对比") || query.contains("哪个好") || query.contains("累不累")
                || query.contains("够不够");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
        PlanningJob latestJob = planningJobMapper.selectOne(
                new LambdaQueryWrapper<PlanningJob>()
                        .eq(PlanningJob::getConversationId, ctx.getConversationId())
                        .orderByDesc(PlanningJob::getCreatedAt)
                        .last("LIMIT 1")
        );
        if (latestJob == null) {
            return new ToolResult(toolName(), "", "", List.of());
        }
        List<PlanCandidate> latest = planCandidateMapper.selectList(
                new LambdaQueryWrapper<PlanCandidate>()
                        .eq(PlanCandidate::getJobId, latestJob.getId())
                        .orderByAsc(PlanCandidate::getId)
                        .last("LIMIT 4")
        );
        if (latest.isEmpty()) {
            return new ToolResult(toolName(), "", "", List.of());
        }
        StringBuilder facts = new StringBuilder("本会话当前已生成的路线方案：\n");
        StringBuilder answer = new StringBuilder("当前这几套方案的核心差异如下：\n");
        int idx = 1;
        for (PlanCandidate pc : latest) {
            PlanPayload p = jsonCodec.fromJson(pc.getPayloadJson(), PlanPayload.class);
            if (p == null) continue;
            String budgetStr = p.getBudget() != null
                    ? String.format("¥%d–%d", p.getBudget().getTotalMin().intValue(), p.getBudget().getTotalMax().intValue())
                    : "待估";
            int hours = p.getTotalTravelMinutes() / 60;
            int mins = p.getTotalTravelMinutes() % 60;
            String line = String.format("- 方案%d（%s）：%s，%d天，全程交通约%d时%d分，参考预算 %s\n",
                    idx++, p.getStrategyLabel(), p.getRouteSummary(), p.getTotalDays(), hours, mins, budgetStr);
            facts.append(line);
            answer.append(line);
        }
        return new ToolResult(toolName(), facts.toString(), answer.toString(), List.of());
    }
}
