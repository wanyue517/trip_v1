package com.qinglv.trip.planning.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PlanNode {
    private String key;
    private String cityCode;
    private String name;
    /** CITY (default) or SCENIC_ANCHOR (independent major scenic stop anchored to parentCityName) */
    private String nodeType;
    /** Prefecture-level parent city name when nodeType == SCENIC_ANCHOR (e.g. "甘南", "渭南", "阿坝") */
    private String parentCityName;
    private String province;
    private String role;   // ORIGIN, VISIT, TRANSFER, RETURN
    private String source; // user_intent, ai_recommended, user_added
    private boolean required;
    private int stayNights;
    private double latitude;
    private double longitude;
    private String crs;
    private List<String> highlights;
    private String recommendationReason;
    private Integer detourMinutes;
    private Integer detourBudgetDelta;
    private String coverImageUrl;
}
