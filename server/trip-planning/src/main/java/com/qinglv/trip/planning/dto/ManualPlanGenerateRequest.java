package com.qinglv.trip.planning.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;

import java.math.BigDecimal;
import java.util.List;

@Data
public class ManualPlanGenerateRequest {

    @NotBlank(message = "请选择出发地")
    private String origin;

    @NotEmpty(message = "请至少选择一个目的地")
    private List<String> destinations;

    /** Optional YYYY-MM-DD */
    private String startDate;

    /** Optional YYYY-MM-DD */
    private String endDate;

    /** Optional explicit day count (used when dates are omitted) */
    private Integer days;

    /** ROUND_TRIP (default) or OPEN_JAW */
    private String returnMode;

    /** Traveler count (default 1) */
    private Integer travelers;

    /** Optional budget ceiling per person */
    private BigDecimal budgetMax;

    /** RELAXED / MODERATE / INTENSIVE */
    private String pace;

    /** Optional preferred transport modes: HSR, FLIGHT, DRIVE, TRAIN */
    private List<String> preferredModes;
}
