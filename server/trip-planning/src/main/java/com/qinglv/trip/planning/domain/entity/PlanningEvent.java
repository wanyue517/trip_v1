package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("planning_event")
public class PlanningEvent {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long jobId;
    private Integer seq;
    private String eventType;
    private String payloadJson;
    private Instant createdAt;
}
