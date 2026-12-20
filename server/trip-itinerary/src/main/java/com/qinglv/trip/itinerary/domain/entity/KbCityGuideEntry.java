package com.qinglv.trip.itinerary.domain.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.Instant;

@Data
@TableName("kb_city_guide_entry")
public class KbCityGuideEntry {
    @TableId(type = IdType.INPUT)
    private Long id;
    private Long cityId;
    private String cityCode;
    private String cityName;
    private String externalId;
    private String category;       // Legacy: SPOT, FOOD, REST, HOTEL_ZONE
    private String poiType;        // SCENIC, CULTURE, LANDMARK, PARK, DISTRICT, EXPERIENCE, FOOD_LANDMARK, ANCHOR
    private String bestTimeSlot;   // MORNING, LUNCH, AFTERNOON, EVENING, DINNER, NIGHT, ANY
    private BigDecimal baseScore;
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
    private String closedRulesJson;
    private String closedWeekdays;
    private Boolean reservationRequired;
    private Integer bookingLeadDays;
    private String bookingDifficulty;
    private String bookingChannel;
    private String pitfallWarning;
    private String lockedFieldsJson;
    private String scenicLevel;
    private Integer altitudeM;
    private Integer physicalIntensity;
    private String recommendTier;     // AUTO_PLAN, SEARCH_ONLY
    private String daytimeViability;  // ALL_DAY, DAY_ONLY, NIGHT_BONUS, NIGHT_ONLY
    private String address;
    private String contactPhone;
    private Integer ticketPriceMin;
    private Integer ticketPriceMax;
    private String freePolicy;
    private String openTimeRange;
    private String lastEntryTime;
    private String amapPoiId;
    private BigDecimal externalRating;
    private Instant lastVerifiedAt;
    private Integer wishlistHitCount;
    private Instant semanticEnrichedAt;
    private Boolean recommended;
    private Integer sortOrder;
    private String source;
    private Boolean enabled;
    private Instant createdAt;
    private Instant updatedAt;
}
