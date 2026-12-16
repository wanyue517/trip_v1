package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_intercity_corridor")
public class KbIntercityCorridor {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long fromCityId;
    private Long toCityId;
    private String fromCityName;
    private String toCityName;
    /** CROSS_CITY_METRO or INTERCITY_RAIL */
    private String corridorType;
    private String lineName;
    private String fromStation;
    private String toStation;
    private Integer durationMinutes;
    private BigDecimal fareMin;
    private BigDecimal fareMax;
    private Boolean bidirectional;
    private Boolean enabled;
    private Instant updatedAt;
}
