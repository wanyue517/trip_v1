package com.qinglv.trip.itinerary.dto;

import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class AdminTagRequest {
    private String tagCode;
    private String tagName;
    private String category;
    private String scope;              // CITY, POI, BOTH
    private String polarity;           // POSITIVE, NEUTRAL, NEGATIVE_SOFT, HARD_BLOCK
    private BigDecimal defaultScoreDelta;
    private Integer decayHalfLifeDays;
    private String badgeColor;         // emerald, sky, amber, rose, slate
    private Boolean isDynamic;
    private List<String> synonyms;
    private List<PoiContextScoringEngine.ContextRule> contextRules;
    private Boolean enabled;
}
