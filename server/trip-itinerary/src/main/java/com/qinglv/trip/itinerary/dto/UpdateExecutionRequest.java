package com.qinglv.trip.itinerary.dto;

import lombok.Data;

@Data
public class UpdateExecutionRequest {
    private String activeStopId;
    private String activePhase; // DEPARTING, IN_TRANSIT, ARRIVED_CITY, RETURNING, COMPLETED
}
