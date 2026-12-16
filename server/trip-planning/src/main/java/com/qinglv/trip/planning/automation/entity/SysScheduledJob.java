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
@TableName("sys_scheduled_job")
public class SysScheduledJob {
    @TableId
    private Long id;
    private String jobCode;
    private String jobName;
    private String jobGroup;
    private String description;
    private String cronExpr;
    private String intervalLabel;
    private Boolean enabled;
    private Boolean notifyEmailEnabled;
    private String notifyEmailTo;
    private Instant lastRunAt;
    private String lastStatus;
    private String lastSummary;
    private Instant nextRunAt;
    private Instant createdAt;
    private Instant updatedAt;
}
