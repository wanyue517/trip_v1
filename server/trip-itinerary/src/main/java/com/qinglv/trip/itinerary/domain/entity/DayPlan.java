package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDate;

@Data
@TableName("day_plan")
public class DayPlan {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long tripVersionId;
    private String nodeKey;
    private Integer dayIndex;
    private LocalDate localDate;
    private String summary;
    private String zoneTitle;
    private String zoneSubtitle;
    private Double zoneCenterLat;
    private Double zoneCenterLng;
    private String availableFrom;
    private String availableTo;
}
