package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class TripCityHotelVO {
    private String hotelId;
    private String tripId;
    private String cityStopId;
    private String cityName;
    private String hotelName;
    private String address;
    private Double latitude;
    private Double longitude;
    private String checkInDate;
    private String checkOutDate;
    private boolean isDefault;
    private Instant lastUsedAt;
}
