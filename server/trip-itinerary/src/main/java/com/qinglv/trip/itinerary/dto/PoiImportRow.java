package com.qinglv.trip.itinerary.dto;

import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class PoiImportRow {
    private int rowIndex;
    private String externalId;
    private String cityName;
    private String title;
    private String poiType;
    private String bestTimeSlot;
    private BigDecimal baseScore;
    private String summary;
    private String imageUrl;
    private String ticketInfo;
    private String openHoursStatus;
    private Integer durationMin;
    private Double latitude;
    private Double longitude;
    private Boolean recommended;
    private Boolean enabled;
    private PoiContextScoringEngine.ClosedRule closedRules;
    private List<TagSpec> addTags;
    private List<String> removeTags;

    @Data
    public static class TagSpec {
        private String code;
        private BigDecimal weight;
        private String validFrom;
        private String validUntil;
        private String note;
    }
}
