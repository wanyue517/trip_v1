package com.qinglv.trip.itinerary.vo;

import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
@Builder
public class AdminTagVO {
    private String id;
    private String tagCode;
    private String tagName;
    private String category;
    private String scope;
    private String polarity;
    private BigDecimal defaultScoreDelta;
    private Integer decayHalfLifeDays;
    private String badgeColor;
    private boolean isDynamic;
    private List<String> synonyms;
    private List<PoiContextScoringEngine.ContextRule> contextRules;
    private boolean enabled;
}
