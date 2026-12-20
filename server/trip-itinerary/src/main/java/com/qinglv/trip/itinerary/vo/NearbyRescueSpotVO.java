package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class NearbyRescueSpotVO {
    private String id;
    private String title;
    private String category; // FOOD, INDOOR, SPOT, WISHLIST
    private String summary;
    private String openHoursStatus;
    private String ticketInfo;
    private Double latitude;
    private Double longitude;
    private Double distanceKm;
    private String source; // WISHLIST, KB_POI, DAY_PLAN
    private String existingItemId;
}
