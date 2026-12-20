package com.qinglv.trip.itinerary.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class CityStopVO {
    private String nodeKey;
    private int seq;
    private String cityCode;
    private String displayName;
    private String nodeType;
    private String parentCityName;
    private String province;
    private String role;
    private String source;
    private boolean required;
    private int stayNights;
    private double latitude;
    private double longitude;
    private String crs;
    private List<String> highlights;
    private String startPointName;
    private Double startPointLat;
    private Double startPointLng;
    private String customHotelName;
    private Double customHotelLat;
    private Double customHotelLng;
    private String coverImageUrl;
}
