package com.qinglv.trip.infrastructure.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "trip.infra")
public class InfrastructureProperties {
    private String aiProvider = "mock";
    private String mapProvider = "mock";
    private String openaiBaseUrl = "https://api.openai.com/v1";
    private String openaiApiKey = "";
    private String openaiModel = "gpt-4o-mini";
    private String amapWebKey = "";
    private int planningWorkerThreads = 2;
    private int planningStepDelayMs = 220;
}
