package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class WishlistParseResultVO {
    private String detectedCity;
    private String matchedTripId;
    private String matchedNodeKey;
    private List<ParsedSpotVO> spots;

    @Data
    @Builder
    public static class ParsedSpotVO {
        private String title;
        private String cityName;
        private String category; // SPOT, FOOD, CAFE, PHOTO, SHOP
        private String address;
        private Double latitude;
        private Double longitude;
        private String note;
        private Long matchedKbPoiId;
        private String nearestZoneTitle;
        private Integer nearestDayIndex;
        private Double distanceKm;
        private boolean grounded;
    }
}
