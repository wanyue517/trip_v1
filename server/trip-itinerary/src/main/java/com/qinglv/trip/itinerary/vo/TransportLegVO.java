package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class TransportLegVO {
    private String legKey;
    private String fromNodeKey;
    private String toNodeKey;
    private String fromName;
    private String toName;
    private String mode;
    private String fromStation;
    private String toStation;
    private Double fromHubLat;
    private Double fromHubLng;
    private Double toHubLat;
    private Double toHubLng;
    private Integer fromAccessMin;
    private BigDecimal fromAccessCost;
    private Integer toAccessMin;
    private BigDecimal toAccessCost;
    private String hubNote;
    private String actualCarrierNo;
    private BigDecimal actualPrice;
    private String departureTime;
    private String arrivalTime;
    private Integer durationMin;
    private BigDecimal priceMin;
    private BigDecimal priceMax;
    private String verification;
    private String geometryType;
}
