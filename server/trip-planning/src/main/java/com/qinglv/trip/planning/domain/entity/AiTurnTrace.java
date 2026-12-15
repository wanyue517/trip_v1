package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("ai_turn_trace")
public class AiTurnTrace {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long conversationId;
    private Long ownerId;
    private Long userMessageId;
    private Long assistantMessageId;
    private String userInput;
    private String currentCity;
    private String modelName;
    private String intentMode;
    private String strategyName;
    private String parsedIntentJson;
    private String assistantReply;
    private String blocksSummary;
    private String status;
    private String errorMessage;
    private Integer spanCount;
    private Integer totalLatencyMs;
    private Instant createdAt;
}
