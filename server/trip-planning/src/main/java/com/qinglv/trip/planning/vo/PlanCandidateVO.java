package com.qinglv.trip.planning.vo;

import com.qinglv.trip.planning.domain.model.PlanPayload;
import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class PlanCandidateVO {
    private String planId;
    private String jobId;
    private String strategy;
    private String validationState;
    private String state;
    private PlanPayload payload;
    private Instant createdAt;
}
