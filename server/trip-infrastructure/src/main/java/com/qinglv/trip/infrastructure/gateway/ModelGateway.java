package com.qinglv.trip.infrastructure.gateway;

import java.util.Optional;
import java.util.function.Consumer;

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

    /**
     * Streams a natural conversational text response token-by-token via OpenAI-compatible SSE (`stream: true`).
     * Invokes `onDelta` for each visible text chunk (filtering out hidden `<think>...</think>` reasoning blocks)
     * and returns the complete assembled text.
     */
    default Optional<String> streamText(String systemPrompt, String userPrompt, Consumer<String> onDelta) {
        Optional<String> full = generateText(systemPrompt, userPrompt);
        full.ifPresent(text -> {
            if (onDelta != null && !text.isBlank()) {
                onDelta.accept(text);
            }
        });
        return full;
    }
}
