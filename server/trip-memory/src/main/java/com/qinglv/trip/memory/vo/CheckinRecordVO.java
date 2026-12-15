package com.qinglv.trip.memory.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class CheckinRecordVO {
    private String checkinId;
    private String tripId;
    private String nodeKey;
    private String cityCode;
    private String cityName;
    private String planItemId;
    private String placeName;
    private String status;
    private String source;
    private Integer dwellMinutes;
    private Double latitude;
    private Double longitude;
    private Double accuracyM;
    private String note;
    private Instant arrivedAt;
    private Instant confirmedAt;
}
