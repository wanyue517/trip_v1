package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("sys_error_log")
public class SysErrorLog {
    @TableId(type = IdType.INPUT)
    private Long id;
    /** BACKEND | IOS_APP | ADMIN_WEB */
    private String source;
    /** ERROR | WARN */
    private String level;
    /** AI_CHAT | ROUTE_PLAN | SSE_STREAM | FARE_API | CLIENT_DECODE | SYSTEM */
    private String module;
    private String errorCode;
    private String message;
    private String stackTrace;
    private String requestPath;
    private Long conversationId;
    private Long userId;
    private String clientInfo;
    /** OPEN | RESOLVED | IGNORED */
    private String status;
    private String resolvedNote;
    private Instant createdAt;
    private Instant updatedAt;
}
