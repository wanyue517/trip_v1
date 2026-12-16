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
@TableName("sys_job_execution_log")
public class SysJobExecutionLog {
    @TableId
    private Long id;
    private Long jobId;
    private String jobCode;
    private String triggerType;
    private String status;
    private Integer fetchedCount;
    private Integer proposalsCreated;
    private Integer proposalsMerged;
    private Long durationMs;
    private String summary;
    private String errorMessage;
    private Instant startedAt;
    private Instant finishedAt;
}
