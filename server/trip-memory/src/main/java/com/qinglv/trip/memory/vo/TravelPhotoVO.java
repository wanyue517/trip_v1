package com.qinglv.trip.memory.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class TravelPhotoVO {
    private String photoId;
    private String tripId;
    private String checkinId;
    private String cityName;
    private String fileUrl;
    private String thumbnailUrl;
    private String caption;
    private Double latitude;
    private Double longitude;
    private Instant createdAt;
}
