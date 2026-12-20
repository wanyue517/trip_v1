package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class WishlistItemVO {
    private String id;
    private String cityName;
    private String title;
    private String category;
    private String address;
    private Double latitude;
    private Double longitude;
    private String sourcePlatform;
    private String sourceExcerpt;
    private String status;
    private String createdAt;
}
