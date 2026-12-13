package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class HotelZoneVO {
    private String zoneId;
    private String zoneName;
    private String reason;
    private String priceRange;
    private String transitConvenience;
    private boolean recommended;
}
