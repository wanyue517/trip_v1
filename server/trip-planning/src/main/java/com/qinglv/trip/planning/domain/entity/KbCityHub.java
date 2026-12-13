package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_city_hub")
public class KbCityHub {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    private String cityCode;
    private String cityName;
    private String hubName;
    /** HSR, TRAIN, AIRPORT, BUS */
    private String hubType;
    /** CORE (city center), MAIN (primary hub), SUBURB (remote/edge hub) */
    private String hubTier;
    private Double latitude;
    private Double longitude;
    private Double distanceToCenterKm;
    private String metroLines;
    private Integer metroMinutes;
    private BigDecimal metroCost;
    private Integer taxiMinutes;
    private BigDecimal taxiCost;
    private Boolean recommended;
    private Boolean enabled;
    private Instant createdAt;
}
