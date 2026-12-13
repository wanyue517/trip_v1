package com.qinglv.trip.planning.dto;

import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class PatchIntentRequest {
    private String origin;
    private List<String> mustVisit;
    private List<String> excluded;
    private String startDate;
    private String endDate;
    private Integer days;
    private Integer travelers;
    private BigDecimal budgetMax;
    private List<String> forbiddenModes;
    private String pace;
    private List<String> interests;
    private Boolean triggerPlanning;
}
