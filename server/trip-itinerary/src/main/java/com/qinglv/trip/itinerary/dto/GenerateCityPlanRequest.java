package com.qinglv.trip.itinerary.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class GenerateCityPlanRequest {
    @NotBlank(message = "缺少城市节点标识")
    private String nodeKey;
    private String pace; // RELAXED, MODERATE, INTENSIVE
}
