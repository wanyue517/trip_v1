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
public class PlanPayload {
    private int schemaVersion;
    private int intentVersion;
    private String strategy;      // EFFICIENCY, EN_ROUTE_DEPTH, BUDGET_COMFORT
    private String strategyLabel; // 直达效率方案, 顺路深度方案, 预算轻松方案
    private String title;
    private String routeSummary;
    private String reasonSummary;
    private String tripMode;
    private int totalDays;
    private int totalNights;
    private int totalTravelMinutes;
    private int transferCount;
    private String paceLabel;
    private String startDate;
    private String endDate;
    private int recommendedExtraCityCount;
    private double score;
    private List<PlanNode> nodes;
    private List<PlanLeg> legs;
    private BudgetBreakdown budget;
    private List<String> warnings;
    private List<String> filterTags;
    private List<String> travelerTags;
    private String routeTopology; // LOOP, OUT_AND_BACK, OPEN_JAW
    private String topologyLabel; // 闭环环线, 直达往返, 单程顺游
    private String themeName;
    private String themeIllustrationUrl;
    private String themeColorHex;
    private String verificationLabel;
}
