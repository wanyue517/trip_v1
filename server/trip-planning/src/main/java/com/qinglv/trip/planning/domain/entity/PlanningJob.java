package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("planning_job")
public class PlanningJob {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long ownerId;
    private Long conversationId;
    private String kind; // ROUTE_PLAN
    private Long intentId;
    private String state; // QUEUED, RUNNING, SUCCEEDED, PARTIAL, FAILED, CANCELED
    private String stage;
    private Integer lastSeq;
    private Boolean cancelRequested;
    private String idempotencyKey;
    private String errorMessage;
    private Instant createdAt;
    private Instant updatedAt;
}
