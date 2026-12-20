package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

@Data
@Builder
public class TripDetailVO {
    private String tripId;
    private String sourcePlanId;
    private String title;
    private String state;
    private int currentVersion;
    private String startDate;
    private String endDate;
    private int totalDays;
    private BigDecimal budgetMin;
    private BigDecimal budgetMax;
    private String routeSummary;
    private String themeName;
    private String themeIllustrationUrl;
    private String themeColorHex;
    private String routeTopology;
    private Instant startedAt;
    private Instant endedAt;
    private String activeStopId;
    private String activePhase;
    private List<CityStopVO> stops;
    private List<TransportLegVO> legs;
    private List<TripCityHotelVO> hotels;
    private List<TripAlertVO> alerts;
    private Instant updatedAt;
}
