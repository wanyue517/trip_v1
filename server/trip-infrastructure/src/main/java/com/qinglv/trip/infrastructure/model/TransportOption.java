package com.qinglv.trip.infrastructure.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TransportOption {
    private String fromCity;
    private String toCity;
    private String mode; // RAIL, FLIGHT, DRIVE, BUS
    private String fromStation;
    private String toStation;
    private Integer durationMinutes;
    private Integer transferBufferMinutes;
    private BigDecimal priceMin;
    private BigDecimal priceMax;
    private String verification; // VERIFIED_REFERENCE, ESTIMATED, UNVERIFIED
    private String geometryType; // POLYLINE, SCHEMATIC
    private String provider;
}
