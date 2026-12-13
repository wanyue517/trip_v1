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
    /**
     * Optional structured response from an interactive AI widget (e.g. location picker, date picker, preference chips).
     * Example: {"widgetType":"WIDGET_LOCATION_PICKER","field":"origin","value":"武汉","cityCode":"420100"}
     */
    private Map<String, Object> widgetResponse;
}
