package com.qinglv.trip.planning.vo;

import lombok.Builder;
import lombok.Data;

import java.time.Instant;

@Data
@Builder
public class AiModelConfigVO {
    private String id;
    private String configName;
    private String provider;
    private String baseUrl;
    private String apiKeyMasked;
    private String modelName;
    private int timeoutSeconds;
    private double temperature;
    private boolean active;
    private String remark;
    private Instant updatedAt;
}
