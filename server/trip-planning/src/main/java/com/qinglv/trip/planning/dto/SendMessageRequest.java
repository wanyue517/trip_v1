package com.qinglv.trip.planning.dto;

import lombok.Data;

import java.util.Map;

@Data
public class SendMessageRequest {
    private String content;
    private String clientMessageId;
    /**
     * Optional structured response from an interactive AI widget (e.g. location picker, date picker, preference chips).
     * Example: {"widgetType":"WIDGET_LOCATION_PICKER","field":"origin","value":"武汉","cityCode":"420100"}
     */
    private Map<String, Object> widgetResponse;
}
