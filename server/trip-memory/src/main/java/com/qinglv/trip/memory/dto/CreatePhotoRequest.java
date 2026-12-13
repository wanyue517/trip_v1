package com.qinglv.trip.memory.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreatePhotoRequest {
    private Long checkinId;
    @NotBlank(message = "缺少城市名称")
    private String cityName;
    @NotBlank(message = "缺少图片地址")
    private String fileUrl;
    private String thumbnailUrl;
    private String caption;
    private Double latitude;
    private Double longitude;
}
