package com.qinglv.trip.auth.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("user_preference")
public class UserPreference {
    @TableId(type = IdType.INPUT)
    private Long userId;
    private String homeCity;
    private String budgetPref;
    private String transportPref;
    private String pacePref;
    private String schedulePreset;
    private String dailyStartTime;
    private String dailyEndTime;
    private String cityTransitPref;
    private Double transitScoreTransit;
    private Double transitScoreDrive;
    private String interestsJson;
    private java.math.BigDecimal driveAffinity;
    private Instant updatedAt;
}
