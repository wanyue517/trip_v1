package com.qinglv.trip.itinerary.vo;

import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class AdminPoiVO {
    private String id;
    private String cityId;
    private String cityCode;
    private String cityName;
    private String externalId;
    private String category;
    private String poiType;
    private String bestTimeSlot;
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
    private PoiContextScoringEngine.ClosedRule closedRules;
    private List<String> lockedFields;
    private boolean recommended;
    private Integer sortOrder;
    private String source;
    private boolean enabled;
    private String scenicLevel;
    private Integer altitudeM;
    private String address;
    private String contactPhone;
    private Integer ticketPriceMin;
    private Integer ticketPriceMax;
    private String freePolicy;
    private String openTimeRange;
    private String lastEntryTime;
    private String amapPoiId;
    private BigDecimal externalRating;
    private String lastVerifiedAt;
    private String trendTier;          // NORMAL, B, A, S (computed from active VIRAL_CHECKIN decayed weight)
    private BigDecimal effectiveViralScore;
    private String updatedAt;
    private List<PoiTagRelVO> tags;

    @Data
    @Builder
    public static class PoiTagRelVO {
        private String tagId;
        private String tagCode;
        private String tagName;
        private String polarity;
        private String badgeColor;
        private BigDecimal baseWeight;
        private BigDecimal effectiveWeight;
        private String validFrom;
        private String validUntil;
        private String lastRefreshedAt;
        private String source;
        private boolean lockedByAdmin;
        private String note;
    }
}
