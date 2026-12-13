package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class CityGuideVO {
    private String tripId;
    private String nodeKey;
    private String cityName;
    private String province;
    private int stayNights;
    private boolean generated;
    private List<DayPlanVO> days;
    private List<HotelZoneVO> hotelZones;
}
