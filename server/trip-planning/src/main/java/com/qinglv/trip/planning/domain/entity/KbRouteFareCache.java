package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_route_fare_cache")
public class KbRouteFareCache {
    @TableId(type = IdType.INPUT)
    private Long id;
    private String fromCityName;
    private String toCityName;
    private String transportMode;
    private String travelDate;
    private String fromStation;
    private String toStation;
    private Integer durationMinutes;
    private BigDecimal priceMin;
    private BigDecimal priceMax;
    private String sampleServiceNo;
    private String provider;
    private String verification;
    private Instant expiresAt;
    private Instant updatedAt;
}
