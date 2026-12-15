package com.qinglv.trip.itinerary.dto;

import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class AdminPoiUpsertRequest {
    private Long cityId;
    private String cityName;
    private String externalId;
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
    private Boolean recommended;
    private Integer sortOrder;
    private Boolean enabled;
    private List<PoiTagBinding> tags;

    @Data
    public static class PoiTagBinding {
        private Long tagId;
        private String tagCode;
        private BigDecimal baseWeight;
        private String validFrom;   // yyyy-MM-dd
        private String validUntil;  // yyyy-MM-dd
        private Boolean lockedByAdmin;
        private String note;
    }
}
