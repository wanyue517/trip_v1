package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("ai_message")
public class AiMessage {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long conversationId;
    private String role; // USER, ASSISTANT, SYSTEM
    private String content;
    private String blocksJson;
    private String clientMessageId;
    private Instant createdAt;
}
