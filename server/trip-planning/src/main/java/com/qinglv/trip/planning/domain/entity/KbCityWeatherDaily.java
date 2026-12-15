package com.qinglv.trip.planning.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Data
@TableName("kb_city_weather_daily")
public class KbCityWeatherDaily {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    private LocalDate forecastDate;
    private Integer weatherCode;
    private String weatherText;
    private BigDecimal tempMin;
    private BigDecimal tempMax;
    private BigDecimal precipMm;
    private BigDecimal snowfallCm;
    private BigDecimal windKph;
    private String source;
    private Instant updatedAt;
}
