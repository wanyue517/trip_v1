package com.qinglv.trip.infrastructure.gateway;

import java.util.Optional;

public interface ModelGateway {
    boolean isLiveConfigured();

    String providerName();

    String modelName();

    /**
     * Calls the configured LLM with a system prompt and user prompt, expecting a JSON object response.
     * Returns Optional.empty() when live AI is not configured or unavailable so callers can gracefully fall back.
     */
    Optional<String> generateJson(String systemPrompt, String userPrompt);

    /**
     * Calls the configured LLM for a natural conversational text response.
     * Returns Optional.empty() when live AI is not configured or unavailable.
     */
    default Optional<String> generateText(String systemPrompt, String userPrompt) {
        return Optional.empty();
    }
}
