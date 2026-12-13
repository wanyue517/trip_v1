package com.qinglv.trip.planning.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;
import java.util.List;

@Data
@Builder
public class PlanningJobVO {
    private String jobId;
    private String conversationId;
    private String intentId;
    private String state;
    private String stage;
    private int lastSeq;
    private List<String> candidateIds;
    private String errorMessage;
    private Instant updatedAt;
}
