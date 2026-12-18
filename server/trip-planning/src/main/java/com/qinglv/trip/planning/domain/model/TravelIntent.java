package com.qinglv.trip.planning.domain.model;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class TravelIntent {
    private String origin;
    private String originCode;
    /** Raw place mentions collected from multi-turn chat before deterministic consolidation (cities, anchors, or POIs). */
    @Builder.Default
    private List<String> rawPlaces = new ArrayList<>();
    /** Consolidated intercity stops produced by PlaceConsolidationService (CITY or SCENIC_ANCHOR). */
    @Builder.Default
    private List<String> mustVisit = new ArrayList<>();
    /** City-level pinned POIs produced by PlaceConsolidationService (parentCity -> list of POI titles). */
    @Builder.Default
    private java.util.Map<String, List<String>> cityPinnedPois = new java.util.LinkedHashMap<>();
    @Builder.Default
    private List<String> excluded = new ArrayList<>();
    private String startDate; // YYYY-MM-DD, nullable
    private String endDate;   // YYYY-MM-DD, nullable
    private Integer days;     // nullable
    /** Nullable until user explicitly specifies OPEN_JAW or ROUND_TRIP; runtime defaults to ROUND_TRIP. */
    private String returnMode;
    private String endCity;   // nullable: explicit final destination when user ends trip in another city (implies OPEN_JAW)

    public boolean isRoundTripEffective() {
        return !"OPEN_JAW".equalsIgnoreCase(returnMode);
    }
    @Builder.Default
    private Integer travelers = 1;
    @Builder.Default
    private Boolean travelersAssumed = true;
    private BigDecimal budgetMax;
    @Builder.Default
    private String budgetScope = "PER_PERSON"; // PER_PERSON, TOTAL
    @Builder.Default
    private List<String> forbiddenModes = new ArrayList<>();
    @Builder.Default
    private List<String> preferredModes = new ArrayList<>();
    @Builder.Default
    private String pace = "MODERATE"; // RELAXED, MODERATE, INTENSIVE
    @Builder.Default
    private List<String> interests = new ArrayList<>();
    @Builder.Default
    private List<String> missingFields = new ArrayList<>();
    @Builder.Default
    private List<String> assumptions = new ArrayList<>();
}
