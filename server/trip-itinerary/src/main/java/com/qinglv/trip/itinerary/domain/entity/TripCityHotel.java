package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

@Data
@TableName("trip_city_hotel")
public class TripCityHotel {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long ownerId;
    private Long tripId;
    private Long cityStopId;
    private Long cityId;
    private String cityName;
    private String hotelName;
    private String address;
    private BigDecimal latitude;
    private BigDecimal longitude;
    private LocalDate checkInDate;
    private LocalDate checkOutDate;
    private Boolean isDefault;
    private Instant lastUsedAt;
    private Instant createdAt;
}
