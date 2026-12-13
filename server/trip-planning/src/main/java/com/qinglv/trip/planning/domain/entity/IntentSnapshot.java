package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("intent_snapshot")
public class IntentSnapshot {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long conversationId;
    private Integer versionNo;
    private String payloadJson;
    private Integer schemaVersion;
    private Instant createdAt;
}
