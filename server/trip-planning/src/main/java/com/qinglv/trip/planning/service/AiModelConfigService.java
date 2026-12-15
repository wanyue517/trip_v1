package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.infrastructure.gateway.AiModelRuntimeConfig;
import com.qinglv.trip.infrastructure.gateway.AiModelRuntimeConfigProvider;
import com.qinglv.trip.planning.domain.entity.AiModelConfig;
import com.qinglv.trip.planning.dto.SaveAiModelConfigRequest;
import com.qinglv.trip.planning.mapper.AiModelConfigMapper;
import com.qinglv.trip.planning.vo.AiModelConfigVO;
import com.qinglv.trip.planning.vo.AiModelTestResultVO;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Dynamic multi-model AI configuration manager.
 * Implements AiModelRuntimeConfigProvider so switching active model in Admin Console
 * takes effect immediately without restarting the server.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiModelConfigService implements AiModelRuntimeConfigProvider {

    private final AiModelConfigMapper mapper;
    private final InfrastructureProperties infraProps;
    private final ObjectMapper objectMapper;

    private volatile Optional<AiModelRuntimeConfig> cachedActive = Optional.empty();
    private volatile boolean cacheLoaded = false;

    private final HttpClient testHttpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    @PostConstruct
    public void initDefaultFromEnvIfEmpty() {
        try {
            long count = mapper.selectCount(new LambdaQueryWrapper<>());
            if (count == 0
                    && "openai".equalsIgnoreCase(infraProps.getAiProvider())
                    && infraProps.getOpenaiApiKey() != null
                    && !infraProps.getOpenaiApiKey().isBlank()) {
                Instant now = Instant.now();
                AiModelConfig seed = new AiModelConfig();
                seed.setId(IdGenerator.nextId());
                seed.setConfigName("默认模型 (" + infraProps.getOpenaiModel() + ")");
                seed.setProvider("openai");
                seed.setBaseUrl(infraProps.getOpenaiBaseUrl());
                seed.setApiKey(infraProps.getOpenaiApiKey().trim());
                seed.setModelName(infraProps.getOpenaiModel());
                seed.setTimeoutSeconds(180);
                seed.setTemperature(BigDecimal.valueOf(0.30));
                seed.setIsActive(true);
                seed.setRemark("由启动环境变量自动导入");
                seed.setCreatedAt(now);
                seed.setUpdatedAt(now);
                mapper.insert(seed);
                log.info("Seeded default AI model config from environment: {}", seed.getModelName());
            }
            refreshCache();
        } catch (Exception ex) {
            log.warn("Deferred AI model config initialization: {}", ex.getMessage());
        }
    }

    @Override
    public Optional<AiModelRuntimeConfig> getActiveConfig() {
        if (!cacheLoaded) {
            refreshCache();
        }
        return cachedActive;
    }

    public synchronized void refreshCache() {
        AiModelConfig active = mapper.selectOne(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getIsActive, true)
                .orderByDesc(AiModelConfig::getUpdatedAt)
                .last("LIMIT 1"));
        if (active == null) {
            cachedActive = Optional.empty();
        } else {
            cachedActive = Optional.of(new AiModelRuntimeConfig(
                    active.getConfigName(),
                    active.getProvider(),
                    active.getBaseUrl(),
                    active.getApiKey(),
                    active.getModelName(),
                    active.getTimeoutSeconds() == null ? 180 : active.getTimeoutSeconds(),
                    active.getTemperature() == null ? 0.30 : active.getTemperature().doubleValue()
            ));
        }
        cacheLoaded = true;
    }

    public List<AiModelConfigVO> listAll() {
        return mapper.selectList(new LambdaQueryWrapper<AiModelConfig>()
                        .orderByDesc(AiModelConfig::getIsActive)
                        .orderByDesc(AiModelConfig::getUpdatedAt))
                .stream()
                .map(this::toVO)
                .toList();
    }

    @Transactional
    public AiModelConfigVO create(SaveAiModelConfigRequest req) {
        if (req.getApiKey() == null || req.getApiKey().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "新增模型配置必须填写 API Key");
        }
        Instant now = Instant.now();
        boolean shouldActivate = Boolean.TRUE.equals(req.getActivate()) || mapper.selectCount(new LambdaQueryWrapper<>()) == 0;
        if (shouldActivate) {
            deactivateAll(now);
        }

        AiModelConfig entity = new AiModelConfig();
        entity.setId(IdGenerator.nextId());
        entity.setConfigName(req.getConfigName().trim());
        entity.setProvider(normalizeProvider(req.getProvider()));
        entity.setBaseUrl(req.getBaseUrl().trim());
        entity.setApiKey(req.getApiKey().trim());
        entity.setModelName(req.getModelName().trim());
        entity.setTimeoutSeconds(clampTimeout(req.getTimeoutSeconds()));
        entity.setTemperature(BigDecimal.valueOf(clampTemp(req.getTemperature())));
        entity.setIsActive(shouldActivate);
        entity.setRemark(req.getRemark() == null ? null : req.getRemark().trim());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        mapper.insert(entity);

        refreshCache();
        return toVO(entity);
    }

    @Transactional
    public AiModelConfigVO update(Long id, SaveAiModelConfigRequest req) {
        AiModelConfig entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "AI 模型配置不存在");
        }
        Instant now = Instant.now();
        if (Boolean.TRUE.equals(req.getActivate())) {
            deactivateAll(now);
            entity.setIsActive(true);
        }
        entity.setConfigName(req.getConfigName().trim());
        entity.setProvider(normalizeProvider(req.getProvider()));
        entity.setBaseUrl(req.getBaseUrl().trim());
        if (req.getApiKey() != null && !req.getApiKey().isBlank()) {
            entity.setApiKey(req.getApiKey().trim());
        }
        entity.setModelName(req.getModelName().trim());
        entity.setTimeoutSeconds(clampTimeout(req.getTimeoutSeconds()));
        entity.setTemperature(BigDecimal.valueOf(clampTemp(req.getTemperature())));
        entity.setRemark(req.getRemark() == null ? null : req.getRemark().trim());
        entity.setUpdatedAt(now);
        mapper.updateById(entity);

        refreshCache();
        return toVO(entity);
    }

    @Transactional
    public AiModelConfigVO activate(Long id) {
        AiModelConfig entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "AI 模型配置不存在");
        }
        Instant now = Instant.now();
        deactivateAll(now);
        entity.setIsActive(true);
        entity.setUpdatedAt(now);
        mapper.updateById(entity);

        refreshCache();
        log.info("Switched active AI model to [{}] ({})", entity.getConfigName(), entity.getModelName());
        return toVO(entity);
    }

    @Transactional
    public void delete(Long id) {
        AiModelConfig entity = mapper.selectById(id);
        if (entity == null) {
            return;
        }
        mapper.deleteById(id);
        refreshCache();
    }

    public AiModelTestResultVO testConnectivity(Long id) {
        AiModelConfig entity = mapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "AI 模型配置不存在");
        }
        long start = System.currentTimeMillis();
        try {
            String baseUrl = entity.getBaseUrl().trim();
            while (baseUrl.endsWith("/")) {
                baseUrl = baseUrl.substring(0, baseUrl.length() - 1);
            }
            URI endpoint = baseUrl.endsWith("/chat/completions")
                    ? URI.create(baseUrl)
                    : URI.create(baseUrl + "/chat/completions");

            Map<String, Object> body = new LinkedHashMap<>();
            body.put("model", entity.getModelName());
            body.put("max_tokens", 32);
            body.put("temperature", 0.1);
            body.put("messages", List.of(
                    Map.of("role", "user", "content", "请回复：连通正常")
            ));

            HttpRequest req = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofSeconds(Math.min(60, clampTimeout(entity.getTimeoutSeconds()))))
                    .header("Content-Type", "application/json")
                    .header("Authorization", "Bearer " + entity.getApiKey().trim())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                    .build();

            HttpResponse<String> resp = testHttpClient.send(req, HttpResponse.BodyHandlers.ofString());
            long elapsed = System.currentTimeMillis() - start;
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                return AiModelTestResultVO.builder()
                        .success(false)
                        .latencyMs(elapsed)
                        .modelName(entity.getModelName())
                        .errorMessage("HTTP " + resp.statusCode() + ": " + truncate(resp.body(), 180))
                        .build();
            }
            JsonNode root = objectMapper.readTree(resp.body());
            String reply = root.path("choices").path(0).path("message").path("content").asText("").trim();
            return AiModelTestResultVO.builder()
                    .success(true)
                    .latencyMs(elapsed)
                    .modelName(entity.getModelName())
                    .replyPreview(truncate(reply.isEmpty() ? "连接成功" : reply, 120))
                    .build();
        } catch (Exception ex) {
            return AiModelTestResultVO.builder()
                    .success(false)
                    .latencyMs(System.currentTimeMillis() - start)
                    .modelName(entity.getModelName())
                    .errorMessage(ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage())
                    .build();
        }
    }

    private void deactivateAll(Instant now) {
        List<AiModelConfig> actives = mapper.selectList(new LambdaQueryWrapper<AiModelConfig>()
                .eq(AiModelConfig::getIsActive, true));
        for (AiModelConfig item : actives) {
            item.setIsActive(false);
            item.setUpdatedAt(now);
            mapper.updateById(item);
        }
    }

    private AiModelConfigVO toVO(AiModelConfig e) {
        return AiModelConfigVO.builder()
                .id(String.valueOf(e.getId()))
                .configName(e.getConfigName())
                .provider(e.getProvider())
                .baseUrl(e.getBaseUrl())
                .apiKeyMasked(maskApiKey(e.getApiKey()))
                .modelName(e.getModelName())
                .timeoutSeconds(e.getTimeoutSeconds() == null ? 180 : e.getTimeoutSeconds())
                .temperature(e.getTemperature() == null ? 0.30 : e.getTemperature().doubleValue())
                .active(Boolean.TRUE.equals(e.getIsActive()))
                .remark(e.getRemark())
                .updatedAt(e.getUpdatedAt())
                .build();
    }

    private String maskApiKey(String key) {
        if (key == null || key.isBlank()) return "";
        String k = key.trim();
        if (k.length() <= 8) return "****";
        return k.substring(0, 6) + "****" + k.substring(k.length() - 4);
    }

    private String normalizeProvider(String provider) {
        if (provider == null || provider.isBlank()) return "openai";
        return provider.trim().toLowerCase();
    }

    private int clampTimeout(Integer seconds) {
        if (seconds == null) return 180;
        return Math.max(15, Math.min(300, seconds));
    }

    private double clampTemp(Double temp) {
        if (temp == null) return 0.30;
        return Math.max(0.0, Math.min(1.5, temp));
    }

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
