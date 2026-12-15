package com.qinglv.trip.itinerary.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AddTripHotelRequest {
    private String cityStopId;
    @NotBlank(message = "请填写城市名称")
    private String cityName;
    @NotBlank(message = "请填写酒店名称")
    private String hotelName;
    private String address;
    private Double latitude;
    private Double longitude;
    private String checkInDate;
    private String checkOutDate;
    private Boolean setDefault;
}
