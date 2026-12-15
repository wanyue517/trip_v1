package com.qinglv.trip.itinerary.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateTripRequest {
    @NotBlank(message = "请选择一个候选方案")
    private String planId;
    private String title;
    private Boolean replaceActiveTrip;
}
