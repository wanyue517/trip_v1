package com.qinglv.trip.memory.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class CreateCheckinRequest {
    @NotBlank(message = "缺少城市节点标识")
    private String nodeKey;
    private String cityCode;
    @NotBlank(message = "缺少城市名称")
    private String cityName;
    private Long planItemId;
    @NotBlank(message = "缺少打卡地点名称")
    private String placeName;
    private String source; // FOREGROUND_GPS or MANUAL
    private Double latitude;
    private Double longitude;
    private Double accuracyM;
    private String note;
    /**
     * When true (explicit user tap), immediately mark as CONFIRMED;
     * when false (arrival candidate), mark as PENDING_CONFIRMATION.
     */
    private Boolean confirmImmediately;
}
