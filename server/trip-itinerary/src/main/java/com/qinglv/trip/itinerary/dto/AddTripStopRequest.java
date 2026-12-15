package com.qinglv.trip.itinerary.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AddTripStopRequest {
    @NotBlank(message = "请填写城市名称")
    private String cityName;
    private String province;
    private Integer stayNights;
    private Double latitude;
    private Double longitude;
}
