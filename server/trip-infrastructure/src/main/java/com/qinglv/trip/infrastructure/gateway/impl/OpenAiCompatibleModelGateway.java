package com.qinglv.trip.infrastructure.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Universal OpenAI-compatible Chat Completions adapter.
 * Works out of the box with OpenAI, DeepSeek, Qwen (DashScope), Zhipu GLM, Kimi/Moonshot, SiliconFlow, etc.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OpenAiCompatibleModelGateway implements ModelGateway {

    private final InfrastructureProperties props;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    @Override
    public boolean isLiveConfigured() {
        return "openai".equalsIgnoreCase(props.getAiProvider())
                && props.getOpenaiApiKey() != null
                && !props.getOpenaiApiKey().isBlank();
    }

    @Override
    public String providerName() {
        return isLiveConfigured() ? "openai-compatible" : "mock-rule-engine";
    }

    @Override
    public String modelName() {
        return isLiveConfigured() ? props.getOpenaiModel() : "local-deterministic-v1";
    }

    @Override
    public Optional<String> generateJson(String systemPrompt, String userPrompt) {
        if (!isLiveConfigured()) {
            return Optional.empty();
        }
        try {
            String baseUrl = props.getOpenaiBaseUrl();
            if (baseUrl.endsWith("/")) {
                baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            }
            URI endpoint = URI.create(baseUrl + "/chat/completions");

            HttpResponse<String> response = sendJsonCompletion(endpoint, systemPrompt, userPrompt, true);
            if (response.statusCode() == 400) {
                log.info("LLM provider rejected response_format=json_object (HTTP 400), retrying without response_format");
                response = sendJsonCompletion(endpoint, systemPrompt, userPrompt, false);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("LLM provider returned HTTP {}: falling back to local parser", response.statusCode());
                return Optional.empty();
            }

            return extractAssistantJson(response.body());
        } catch (Exception ex) {
            log.warn("LLM call failed ({}), gracefully falling back to local engine", ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpResponse<String> sendJsonCompletion(URI endpoint, String systemPrompt, String userPrompt, boolean withResponseFormat) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", props.getOpenaiModel());
        body.put("temperature", 0.2);
        if (withResponseFormat) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        String jsonBody = objectMapper.writeValueAsString(body);
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(180))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + props.getOpenaiApiKey().trim())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Override
    public Optional<String> generateText(String systemPrompt, String userPrompt) {
        if (!isLiveConfigured()) {
            return Optional.empty();
        }
        try {
            String baseUrl = props.getOpenaiBaseUrl();
            if (baseUrl.endsWith("/")) {
                baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            }
            URI endpoint = URI.create(baseUrl + "/chat/completions");

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", props.getOpenaiModel());
            body.put("temperature", 0.6);
            body.put("messages", List.of(
                    Map.of("role", "system", "content", systemPrompt),
                    Map.of("role", "user", "content", userPrompt)
            ));

            String jsonBody = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(180))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + props.getOpenaiApiKey().trim())
                    .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("LLM text call returned HTTP {}", response.statusCode());
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("").trim();
            return content.isEmpty() ? Optional.empty() : Optional.of(content);
        } catch (Exception ex) {
            log.warn("LLM text call failed ({})", ex.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Package-private helper (also unit-tested) that extracts and sanitizes the JSON content from Chat Completions output.
     */
    public Optional<String> extractAssistantJson(String rawResponseBody) {
        try {
            JsonNode root = objectMapper.readTree(rawResponseBody);
            String content = root.path("choices").path(0).path("message").path("content").asText("");
            if (content.isBlank()) {
                return Optional.empty();
            }
            String cleaned = content.trim();
            // Strip <think>...</think> blocks emitted by reasoning models (DeepSeek-R1 / QwQ / etc.)
            cleaned = cleaned.replaceAll("(?s)<think>.*?</think>", "").trim();
            if (cleaned.startsWith("```")) {
                int firstNewline = cleaned.indexOf('\n');
                int lastFence = cleaned.lastIndexOf("```");
                if (firstNewline > 0 && lastFence > firstNewline) {
                    cleaned = cleaned.substring(firstNewline + 1, lastFence).trim();
                }
            }
            int firstBrace = cleaned.indexOf('{');
            int lastBrace = cleaned.lastIndexOf('}');
            if (firstBrace >= 0 && lastBrace > firstBrace) {
                cleaned = cleaned.substring(firstBrace, lastBrace + 1);
            }
            // Validate JSON before returning
            objectMapper.readTree(cleaned);
            return Optional.of(cleaned);
        } catch (Exception ex) {
            log.warn("Failed to parse LLM JSON content: {}", ex.getMessage());
            return Optional.empty();
        }
    }
}
