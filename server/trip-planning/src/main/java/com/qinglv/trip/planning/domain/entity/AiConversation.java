package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("ai_conversation")
public class AiConversation {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long ownerId;
    private String title;
    private Instant archivedAt;
    private Instant createdAt;
    private Instant updatedAt;
}
