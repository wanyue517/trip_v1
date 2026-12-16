package com.qinglv.trip.planning.automation.entity;

import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("kb_change_proposal")
public class KbChangeProposal {
    @TableId
    private Long id;
    private String dedupKey;
    private LocalDate batchDate;
    private LocalDate lastSeenDate;
    private Integer hitCount;
    private String priority;     // P0_URGENT, P1_HIGH, P2_NORMAL
    private String moduleType;   // POI, ADVISORY, CLASSIC_ROUTE, BOOKING_RULE
    private String actionType;   // CREATE, UPDATE, CLOSE_ALERT
    private Long targetEntityId;
    private String cityName;
    private String title;
    private String diffSummary;
    private String beforeJson;
    private String afterJson;
    private String evidenceJson;
    private Integer confidence;
    private String status;       // PENDING, APPROVED, REJECTED
    private String reviewedBy;
    private Instant reviewedAt;
    private String reviewNote;
    private Instant createdAt;
    private Instant updatedAt;
}
