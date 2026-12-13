package com.qinglv.trip.itinerary.dto;

import lombok.Data;

@Data
public class UpdateTripRequest {
    private String title;
    private String state;
    private String startDate; // YYYY-MM-DD
    private String endDate;   // YYYY-MM-DD
}
