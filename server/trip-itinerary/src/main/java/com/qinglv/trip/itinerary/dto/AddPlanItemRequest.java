package com.qinglv.trip.itinerary.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AddPlanItemRequest {
    @NotBlank(message = "请输入地点名称")
    private String title;
    private String type; // SPOT, FOOD, REST
    private String startsAt;
    private String endsAt;
    private Integer durationMin;
    private String notes;
    private Double latitude;
    private Double longitude;
}
