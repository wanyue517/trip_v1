package com.qinglv.trip.planning.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanLeg {
    private String key;
    private String fromKey;
    private String toKey;
    private String fromName;
    private String toName;
    private String mode; // RAIL, FLIGHT, DRIVE, BUS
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
    private Integer durationMinutes;
    private Integer transferBufferMinutes;
    private BigDecimal priceMin;
    private BigDecimal priceMax;
    private String verification; // VERIFIED_REFERENCE, ESTIMATED, UNVERIFIED
    private String geometryType; // POLYLINE, SCHEMATIC
}
