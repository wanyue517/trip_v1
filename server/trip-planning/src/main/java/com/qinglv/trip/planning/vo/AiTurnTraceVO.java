package com.qinglv.trip.planning.vo;

import lombok.Builder;
import lombok.Data;

import java.util.List;

@Data
@Builder
public class AiTurnTraceVO {
    private String id;
    private String conversationId;
    private String conversationTitle;
    private String ownerId;
    private String userInput;
    private String currentCity;
    private String modelName;
    private String intentMode;
    private String strategyName;
    private String parsedIntentJson;
    private String assistantReply;
    private String blocksSummary;
    private String status;
    private String errorMessage;
    private int spanCount;
    private int totalLatencyMs;
    private String createdAt;
    private List<SpanVO> spans;

    @Data
    @Builder
    public static class SpanVO {
        private String id;
        private int seq;
        private String spanType;
        private String spanName;
        private String inputJson;
        private String outputJson;
        private String status;
        private int latencyMs;
        private String createdAt;
    }
}
