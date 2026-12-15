package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("ai_trace_span")
public class AiTraceSpan {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long traceId;
    private Integer seq;
    private String spanType;
    private String spanName;
    private String inputJson;
    private String outputJson;
    private String status;
    private Integer latencyMs;
    private Instant createdAt;
}
