package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("plan_candidate")
public class PlanCandidate {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long jobId;
    private Long ownerId;
    private String strategy; // EFFICIENCY, EN_ROUTE_DEPTH, BUDGET_COMFORT
    private String validationState; // VERIFIED, PARTIAL
    private String state; // CANDIDATE, SELECTED, DISCARDED
    private String payloadJson;
    private String scoreJson;
    private Instant createdAt;
}
