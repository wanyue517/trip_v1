package com.qinglv.trip.memory.dto;

import lombok.Data;

@Data
public class AutoVisitRequest {
    private Long tripId;
    private String cityName;
    private String placeName;
    private Double latitude;
    private Double longitude;
    private Integer dwellMinutes;
}
