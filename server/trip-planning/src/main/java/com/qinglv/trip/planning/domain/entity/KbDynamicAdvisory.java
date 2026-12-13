package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;
import java.time.LocalDate;

@Data
@TableName("kb_dynamic_advisory")
public class KbDynamicAdvisory {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    /** CITY or POI */
    private String targetType;
    private String cityName;
    private String targetName;
    /** RENOVATION, CLOSED_TEMP, WEATHER_ALERT, CROWD_SURGE */
    private String advisoryType;
    /** HIGH, MEDIUM, LOW */
    private String severity;
    /** Score penalty applied in DynamicAdvisoryDimension (0-60) */
    private Integer scorePenalty;
    private String summary;
    /** ADMIN, USER_FEEDBACK, AI_FRESHNESS */
    private String source;
    private LocalDate validFrom;
    private LocalDate validUntil;
    private Boolean enabled;
    private Instant createdAt;
}
