package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.Instant;

@Data
@TableName("kb_city_guide_entry")
public class KbCityGuideEntry {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    private String cityCode;
    private String cityName;
    private String category; // SPOT, FOOD, REST, HOTEL_ZONE
    private String title;
    private String summary;
    private String imageUrl;
    private String priceRange;
    private String transitConvenience;
    private String ticketInfo;
    private String openHoursStatus;
    private Integer durationMin;
    private Double latitude;
    private Double longitude;
    private Boolean recommended;
    private Integer sortOrder;
    private String source;
    private Boolean enabled;
    private Instant createdAt;
    private Instant updatedAt;
}
