package com.qinglv.trip.infrastructure.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.trace.AiTraceContext;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.infrastructure.gateway.AiModelRuntimeConfig;
import com.qinglv.trip.infrastructure.gateway.AiModelRuntimeConfigProvider;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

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
    private final ObjectProvider<AiModelRuntimeConfigProvider> runtimeConfigProvider;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(20))
            .build();

    private Optional<AiModelRuntimeConfig> resolveRuntimeConfig() {
        AiModelRuntimeConfigProvider provider = runtimeConfigProvider.getIfAvailable();
        if (provider != null) {
            Optional<AiModelRuntimeConfig> active = provider.getActiveConfig();
            if (active.isPresent() && active.get().isValid()) {
                return active;
            }
        }
        if ("openai".equalsIgnoreCase(props.getAiProvider())
                && props.getOpenaiApiKey() != null
                && !props.getOpenaiApiKey().isBlank()) {
            return Optional.of(new AiModelRuntimeConfig(
                    "环境变量默认模型",
                    "openai",
                    props.getOpenaiBaseUrl(),
                    props.getOpenaiApiKey().trim(),
                    props.getOpenaiModel(),
                    180,
                    0.30
            ));
        }
        return Optional.empty();
    }

    @Override
    public boolean isLiveConfigured() {
        return resolveRuntimeConfig().isPresent();
    }

    @Override
    public String providerName() {
        return resolveRuntimeConfig().map(AiModelRuntimeConfig::provider).orElse("mock-rule-engine");
    }

    @Override
    public String modelName() {
        return resolveRuntimeConfig().map(AiModelRuntimeConfig::modelName).orElse("local-deterministic-v1");
    }

    @Override
    public Optional<String> generateJson(String systemPrompt, String userPrompt) {
        Optional<AiModelRuntimeConfig> cfgOpt = resolveRuntimeConfig();
        if (cfgOpt.isEmpty()) {
            return Optional.empty();
        }
        AiModelRuntimeConfig cfg = cfgOpt.get();
        AiTraceContext.setModelName(cfg.modelName());
        long t0 = System.nanoTime();
        try {
            URI endpoint = buildCompletionsUri(cfg.baseUrl());

            HttpResponse<String> response = sendJsonCompletion(endpoint, cfg, systemPrompt, userPrompt, true, true);
            if (response.statusCode() == 400) {
                log.info("LLM provider rejected json/no-think params (HTTP 400), retrying with standard payload");
                response = sendJsonCompletion(endpoint, cfg, systemPrompt, userPrompt, false, false);
            }
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("LLM provider returned HTTP {}: falling back to local parser", response.statusCode());
                AiTraceContext.recordSpan("LLM_CALL", "generateJson(" + cfg.modelName() + ")", userPrompt,
                        "HTTP " + response.statusCode(), "ERROR", ms);
                AiTraceContext.markFallback("LLM HTTP " + response.statusCode());
                return Optional.empty();
            }

            Optional<String> extracted = extractAssistantJson(response.body());
            AiTraceContext.recordSpan("LLM_CALL", "generateJson(" + cfg.modelName() + ")", userPrompt,
                    extracted.orElse("(empty)"), extracted.isPresent() ? "OK" : "WARN", ms);
            return extracted;
        } catch (Exception ex) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            log.warn("LLM call failed ({}), gracefully falling back to local engine", ex.getMessage());
            AiTraceContext.recordSpan("LLM_CALL", "generateJson(" + cfg.modelName() + ")", userPrompt,
                    ex.getMessage(), "ERROR", ms);
            AiTraceContext.markFallback(ex.getMessage());
            return Optional.empty();
        }
    }

    private HttpResponse<String> sendJsonCompletion(
            URI endpoint,
            AiModelRuntimeConfig cfg,
            String systemPrompt,
            String userPrompt,
            boolean withResponseFormat,
            boolean disableThinking) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.modelName());
        body.put("temperature", Math.min(0.4, cfg.temperature()));
        if (withResponseFormat) {
            body.put("response_format", Map.of("type", "json_object"));
        }
        if (disableThinking) {
            // Disables hidden <think> reasoning on Qwen3/Qwen4/vLLM/Ollama/DashScope for fast structured JSON
            body.put("enable_thinking", false);
            body.put("chat_template_kwargs", Map.of("enable_thinking", false));
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        String jsonBody = objectMapper.writeValueAsString(body);
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(Math.max(15, cfg.timeoutSeconds())))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + cfg.apiKey().trim())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Override
    public Optional<String> generateText(String systemPrompt, String userPrompt) {
        Optional<AiModelRuntimeConfig> cfgOpt = resolveRuntimeConfig();
        if (cfgOpt.isEmpty()) {
            return Optional.empty();
        }
        AiModelRuntimeConfig cfg = cfgOpt.get();
        AiTraceContext.setModelName(cfg.modelName());
        long t0 = System.nanoTime();
        try {
            URI endpoint = buildCompletionsUri(cfg.baseUrl());
            HttpResponse<String> response = sendTextCompletion(endpoint, cfg, systemPrompt, userPrompt, true);
            if (response.statusCode() == 400) {
                log.info("LLM provider rejected no-think params on text call (HTTP 400), retrying standard payload");
                response = sendTextCompletion(endpoint, cfg, systemPrompt, userPrompt, false);
            }
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("LLM text call returned HTTP {}", response.statusCode());
                AiTraceContext.recordSpan("LLM_CALL", "generateText(" + cfg.modelName() + ")", userPrompt,
                        "HTTP " + response.statusCode(), "ERROR", ms);
                return Optional.empty();
            }
            JsonNode root = objectMapper.readTree(response.body());
            String content = root.path("choices").path(0).path("message").path("content").asText("").trim();
            content = content.replaceAll("(?s)<think>.*?</think>", "").trim();
            AiTraceContext.recordSpan("LLM_CALL", "generateText(" + cfg.modelName() + ")", userPrompt,
                    content.length() > 200 ? content.substring(0, 200) + "…" : content,
                    content.isEmpty() ? "WARN" : "OK", ms);
            return content.isEmpty() ? Optional.empty() : Optional.of(content);
        } catch (Exception ex) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            log.warn("LLM text call failed ({})", ex.getMessage());
            AiTraceContext.recordSpan("LLM_CALL", "generateText(" + cfg.modelName() + ")", userPrompt,
                    ex.getMessage(), "ERROR", ms);
            return Optional.empty();
        }
    }

    private HttpResponse<String> sendTextCompletion(
            URI endpoint,
            AiModelRuntimeConfig cfg,
            String systemPrompt,
            String userPrompt,
            boolean disableThinking) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.modelName());
        body.put("temperature", Math.max(0.4, cfg.temperature()));
        if (disableThinking) {
            body.put("enable_thinking", false);
            body.put("chat_template_kwargs", Map.of("enable_thinking", false));
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        String jsonBody = objectMapper.writeValueAsString(body);
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(Math.max(15, cfg.timeoutSeconds())))
                .header("Content-Type", "application/json")
                .header("Authorization", "Bearer " + cfg.apiKey().trim())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofString());
    }

    @Override
    public Optional<String> streamText(String systemPrompt, String userPrompt, Consumer<String> onDelta) {
        Optional<AiModelRuntimeConfig> cfgOpt = resolveRuntimeConfig();
        if (cfgOpt.isEmpty()) {
            return Optional.empty();
        }
        AiModelRuntimeConfig cfg = cfgOpt.get();
        AiTraceContext.setModelName(cfg.modelName());
        long t0 = System.nanoTime();
        try {
            URI endpoint = buildCompletionsUri(cfg.baseUrl());
            HttpResponse<InputStream> response = sendStreamingTextCompletion(endpoint, cfg, systemPrompt, userPrompt, true);
            if (response.statusCode() == 400) {
                log.info("LLM provider rejected no-think params on stream call (HTTP 400), retrying standard payload");
                try (InputStream ignored = response.body()) { /* close */ }
                response = sendStreamingTextCompletion(endpoint, cfg, systemPrompt, userPrompt, false);
            }
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                long ms = (System.nanoTime() - t0) / 1_000_000L;
                log.warn("LLM stream call returned HTTP {}", response.statusCode());
                AiTraceContext.recordSpan("LLM_CALL", "streamText(" + cfg.modelName() + ")", userPrompt,
                        "HTTP " + response.statusCode(), "ERROR", ms);
                return Optional.empty();
            }

            StringBuilder fullVisible = new StringBuilder();
            StringBuilder pendingTag = new StringBuilder();
            boolean insideThink = false;

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(response.body(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    if (Thread.currentThread().isInterrupted()) {
                        log.info("LLM stream interrupted by user cancellation");
                        break;
                    }
                    if (!line.startsWith("data:")) continue;
                    String data = line.substring(5).trim();
                    if (data.isEmpty() || "[DONE]".equals(data)) break;
                    try {
                        JsonNode root = objectMapper.readTree(data);
                        JsonNode deltaNode = root.path("choices").path(0).path("delta");
                        String token = deltaNode.path("content").asText("");
                        if (token.isEmpty()) continue;

                        // Filter out <think>...</think> blocks on the fly so reasoning never leaks to chat UI
                        pendingTag.append(token);
                        while (!pendingTag.isEmpty()) {
                            String buf = pendingTag.toString();
                            if (insideThink) {
                                int closeIdx = buf.indexOf("</think>");
                                if (closeIdx >= 0) {
                                    pendingTag.delete(0, closeIdx + "</think>".length());
                                    insideThink = false;
                                } else {
                                    // Keep only last 8 chars in case "</think>" is split across chunks
                                    if (pendingTag.length() > 8) {
                                        pendingTag.delete(0, pendingTag.length() - 8);
                                    }
                                    break;
                                }
                            } else {
                                int openIdx = buf.indexOf("<think>");
                                if (openIdx >= 0) {
                                    if (openIdx > 0) {
                                        String before = buf.substring(0, openIdx);
                                        fullVisible.append(before);
                                        if (onDelta != null) onDelta.accept(before);
                                    }
                                    pendingTag.delete(0, openIdx + "<think>".length());
                                    insideThink = true;
                                } else if (buf.contains("<")) {
                                    // Hold back potential partial "<think>" prefix at end of chunk
                                    int lastLt = buf.lastIndexOf('<');
                                    String tail = buf.substring(lastLt);
                                    if ("<think>".startsWith(tail)) {
                                        if (lastLt > 0) {
                                            String safe = buf.substring(0, lastLt);
                                            fullVisible.append(safe);
                                            if (onDelta != null) onDelta.accept(safe);
                                            pendingTag.delete(0, lastLt);
                                        }
                                        break;
                                    } else {
                                        fullVisible.append(buf);
                                        if (onDelta != null) onDelta.accept(buf);
                                        pendingTag.setLength(0);
                                    }
                                } else {
                                    fullVisible.append(buf);
                                    if (onDelta != null) onDelta.accept(buf);
                                    pendingTag.setLength(0);
                                }
                            }
                        }
                    } catch (Exception ignoredChunk) {
                        // Skip malformed SSE keepalive chunks
                    }
                }
            }
            if (!insideThink && !pendingTag.isEmpty()) {
                String rem = pendingTag.toString();
                fullVisible.append(rem);
                if (onDelta != null) onDelta.accept(rem);
            }

            long ms = (System.nanoTime() - t0) / 1_000_000L;
            String finalText = fullVisible.toString().trim();
            AiTraceContext.recordSpan("LLM_CALL", "streamText(" + cfg.modelName() + ")", userPrompt,
                    finalText.length() > 200 ? finalText.substring(0, 200) + "…" : finalText,
                    finalText.isEmpty() ? "WARN" : "OK", ms);
            return finalText.isEmpty() ? Optional.empty() : Optional.of(finalText);
        } catch (Exception ex) {
            long ms = (System.nanoTime() - t0) / 1_000_000L;
            log.warn("LLM stream call failed ({})", ex.getMessage());
            AiTraceContext.recordSpan("LLM_CALL", "streamText(" + cfg.modelName() + ")", userPrompt,
                    ex.getMessage(), "ERROR", ms);
            return Optional.empty();
        }
    }

    private HttpResponse<InputStream> sendStreamingTextCompletion(
            URI endpoint,
            AiModelRuntimeConfig cfg,
            String systemPrompt,
            String userPrompt,
            boolean disableThinking) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", cfg.modelName());
        body.put("temperature", Math.max(0.4, cfg.temperature()));
        body.put("stream", true);
        if (disableThinking) {
            body.put("enable_thinking", false);
            body.put("chat_template_kwargs", Map.of("enable_thinking", false));
        }
        body.put("messages", List.of(
                Map.of("role", "system", "content", systemPrompt),
                Map.of("role", "user", "content", userPrompt)
        ));
        String jsonBody = objectMapper.writeValueAsString(body);
        HttpRequest request = HttpRequest.newBuilder(endpoint)
                .timeout(Duration.ofSeconds(Math.max(30, cfg.timeoutSeconds())))
                .header("Content-Type", "application/json")
                .header("Accept", "text/event-stream")
                .header("Authorization", "Bearer " + cfg.apiKey().trim())
                .POST(HttpRequest.BodyPublishers.ofString(jsonBody))
                .build();
        return httpClient.send(request, HttpResponse.BodyHandlers.ofInputStream());
    }

    private URI buildCompletionsUri(String rawBaseUrl) {
        String baseUrl = rawBaseUrl == null ? "" : rawBaseUrl.trim();
        while (baseUrl.endsWith("/")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
        }
        if (baseUrl.endsWith("/chat/completions")) {
            return URI.create(baseUrl);
        }
        return URI.create(baseUrl + "/chat/completions");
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
