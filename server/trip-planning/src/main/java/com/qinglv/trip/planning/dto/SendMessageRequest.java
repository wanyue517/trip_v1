package com.qinglv.trip.planning.dto;

import lombok.Data;

import java.util.Map;

@Data
public class SendMessageRequest {
    private String content;
    private String clientMessageId;
    /**
     * Optional live located or user-selected current city (e.g. "武汉"),
     * automatically prioritized as default origin when user doesn't specify another departure city.
     */
    private String currentCity;
    /** Optional specific planId when the user clicked "调整" on a candidate card */
    private String targetPlanId;
    private Map<String, Object> widgetResponse;
}
