package com.qinglv.trip.planning.automation.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("kb_entity_change_log")
public class KbEntityChangeLog {
    @TableId
    private Long id;
    private String entityType;   // POI, ADVISORY, CLASSIC_ROUTE
    private Long entityId;
    private String cityName;
    private String entityTitle;
    private String changeType;   // CREATED, VIRAL_SURGE, CLOSED, REOPENED, BOOKING_RULE, PRICE_CHANGE, UPDATED, ROLLBACK
    private String diffSummary;
    private String beforeJson;
    private String afterJson;
    private String sourceUrl;
    private Long proposalId;
    private String operator;
    private Instant createdAt;
}
