package com.qinglv.trip.planning.vo;

import lombok.Builder;
import lombok.Data;

@Data
@Builder
public class AiModelTestResultVO {
    private boolean success;
    private long latencyMs;
    private String modelName;
    private String replyPreview;
    private String errorMessage;
}
