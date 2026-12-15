package com.qinglv.trip.memory.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class ManualFootprintRequest {
    @NotBlank(message = "请填写城市名称")
    private String cityName;
    private String placeName;
    private Double latitude;
    private Double longitude;
    private String note;
}
