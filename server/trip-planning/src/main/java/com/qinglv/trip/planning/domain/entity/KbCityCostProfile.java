package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_city_cost_profile")
public class KbCityCostProfile {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    private String cityName;
    private BigDecimal hotelMin;
    private BigDecimal hotelMax;
    private BigDecimal foodDailyMin;
    private BigDecimal foodDailyMax;
    private BigDecimal ticketDailyMin;
    private BigDecimal ticketDailyMax;
    private BigDecimal localTransitDaily;
    private Integer sampleCount;
    /** ADMIN, USER_AGGREGATED, AI_ESTIMATED */
    private String source;
    private Instant updatedAt;
}
