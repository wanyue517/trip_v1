package com.qinglv.trip.infrastructure.gateway;

/**
 * Runtime snapshot of the currently active AI model configuration.
 */
public record AiModelRuntimeConfig(
        String configName,
        String provider,
        String baseUrl,
        String apiKey,
        String modelName,
        int timeoutSeconds,
        double temperature
) {
    public boolean isValid() {
        return baseUrl != null && !baseUrl.isBlank()
                && apiKey != null && !apiKey.isBlank()
                && modelName != null && !modelName.isBlank();
    }
}
