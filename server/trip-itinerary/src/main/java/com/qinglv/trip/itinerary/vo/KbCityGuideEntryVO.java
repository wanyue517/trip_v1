package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class KbCityGuideEntryVO {
    private String entryId;
    private String cityCode;
    private String cityName;
    private String category;
    private String title;
    private String summary;
    private String imageUrl;
    private String priceRange;
    private String transitConvenience;
    private String ticketInfo;
    private String openHoursStatus;
    private int durationMin;
    private Double latitude;
    private Double longitude;
    private boolean recommended;
    private int sortOrder;
    private String source;
    private boolean enabled;
}
