package com.qinglv.trip.planning.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class SendMessageResponseVO {
    private AgentMessageVO userMessage;
    private AgentMessageVO assistantMessage;
    private IntentSnapshotVO latestIntent;
    private String activeJobId;
    private List<PlanCandidateVO> readyPlans;
}
