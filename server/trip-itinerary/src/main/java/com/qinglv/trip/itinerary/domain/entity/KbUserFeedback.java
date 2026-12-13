package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("kb_user_feedback")
public class KbUserFeedback {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long poiId;
    private String cityName;
    private String poiTitle;
    private Long userId;
    private String feedbackType; // CLOSED, HOURS_WRONG, PITFALL, LOCATION_WRONG, OTHER
    private String detail;
    private String status; // PENDING, RESOLVED, IGNORED
    private Instant createdAt;
    private Instant resolvedAt;
}
