package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Data
@TableName("trip")
public class Trip {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long ownerId;
    private String title;
    private String state; // DRAFT, READY, ACTIVE, PAUSED, COMPLETED, CANCELED
    private String timezone;
    private Integer currentVersion;
    private LocalDate startDate;
    private LocalDate endDate;
    private Integer totalDays;
    private BigDecimal budgetMin;
    private BigDecimal budgetMax;
    private Long sourcePlanId;
    private String themeName;
    private String themeIllustrationUrl;
    private String themeColorHex;
    private String routeTopology;
    private Instant startedAt;
    private Instant endedAt;
    private Long activeStopId;
    private String activePhase; // NOT_STARTED, DEPARTING, IN_TRANSIT, ARRIVED_CITY, RETURNING, COMPLETED
    private String travelerTagsJson;
    private String idempotencyKey;
    private Instant createdAt;
    private Instant updatedAt;
}
