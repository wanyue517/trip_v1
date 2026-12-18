package com.qinglv.trip.memory.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.memory.domain.entity.SysMediaAsset;
import com.qinglv.trip.memory.domain.entity.SysStorageConfig;
import com.qinglv.trip.memory.mapper.SysMediaAssetMapper;
import com.qinglv.trip.memory.mapper.SysStorageConfigMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Pluggable Resource Storage Gateway supporting LOCAL_DISK and S3_COMPATIBLE
 * (AWS S3, Cloudflare R2, MinIO, Aliyun OSS S3, Tencent COS S3, Qiniu Kodo).
 * Supports runtime hot-switching in Admin Console and client-side direct uploads.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class StorageGatewayService {

    private static final Set<String> IMAGE_MIMES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp", "image/heic", "image/gif"
    );
    private static final Set<String> VIDEO_MIMES = Set.of(
            "video/mp4", "video/quicktime", "video/webm", "video/x-m4v"
    );
    private static final DateTimeFormatter YM_FMT = DateTimeFormatter.ofPattern("yyyy/MM");

    private final SysStorageConfigMapper configMapper;
    private final SysMediaAssetMapper assetMapper;
    private final S3SigV4Presigner s3Presigner;
    private final MediaStorageProvider localStorageProvider;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(8))
            .build();

    public SysStorageConfig getActiveConfig() {
        SysStorageConfig active = configMapper.selectOne(new LambdaQueryWrapper<SysStorageConfig>()
                .eq(SysStorageConfig::getIsActive, true)
                .last("LIMIT 1"));
        if (active != null) return active;
        return SysStorageConfig.builder()
                .id(910001L)
                .configName("默认服务器本地存储")
                .providerType("LOCAL_DISK")
                .pathPrefix("uploads")
                .localRootDir("./data/media")
                .directUploadEnabled(true)
                .maxImageMb(10)
                .maxVideoMb(40)
                .maxVideoSec(60)
                .isActive(true)
                .build();
    }

    public Map<String, Object> getClientLimits() {
        SysStorageConfig cfg = getActiveConfig();
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("providerType", cfg.getProviderType());
        m.put("directUploadEnabled", Boolean.TRUE.equals(cfg.getDirectUploadEnabled()));
        m.put("maxImageMb", cfg.getMaxImageMb() != null ? cfg.getMaxImageMb() : 10);
        m.put("maxVideoMb", cfg.getMaxVideoMb() != null ? cfg.getMaxVideoMb() : 40);
        m.put("maxVideoSec", cfg.getMaxVideoSec() != null ? cfg.getMaxVideoSec() : 60);
        return m;
    }

    public Map<String, Object> createUploadGrant(Long ownerId,
                                                 String fileName,
                                                 String mimeType,
                                                 long sizeBytes,
                                                 String bizScope,
                                                 Integer width,
                                                 Integer height,
                                                 Integer durationSec) {
        String normMime = mimeType == null ? "" : mimeType.trim().toLowerCase();
        boolean isImage = IMAGE_MIMES.contains(normMime);
        boolean isVideo = VIDEO_MIMES.contains(normMime);
        if (!isImage && !isVideo) {
            throw new BizException(ErrorCode.BAD_REQUEST, "不支持的文件格式：" + mimeType);
        }

        SysStorageConfig cfg = getActiveConfig();
        int maxImgMb = cfg.getMaxImageMb() != null ? cfg.getMaxImageMb() : 10;
        int maxVidMb = cfg.getMaxVideoMb() != null ? cfg.getMaxVideoMb() : 40;
        int maxVidSec = cfg.getMaxVideoSec() != null ? cfg.getMaxVideoSec() : 60;

        if (isImage && sizeBytes > (long) maxImgMb * 1024 * 1024) {
            throw new BizException(ErrorCode.BAD_REQUEST, "单张图片不能超过 " + maxImgMb + " MB");
        }
        if (isVideo && sizeBytes > (long) maxVidMb * 1024 * 1024) {
            throw new BizException(ErrorCode.BAD_REQUEST, "视频体积不能超过 " + maxVidMb + " MB，请压缩后上传");
        }
        if (isVideo && durationSec != null && durationSec > maxVidSec) {
            throw new BizException(ErrorCode.BAD_REQUEST, "短视频时长不能超过 " + maxVidSec + " 秒");
        }

        String ext = extractSafeExt(fileName, normMime, isVideo);
        String scope = (bizScope == null || bizScope.isBlank()) ? "social" : bizScope.trim().toLowerCase();
        String prefix = (cfg.getPathPrefix() == null || cfg.getPathPrefix().isBlank()) ? "uploads" : trimSlashes(cfg.getPathPrefix());
        String objectKey = prefix + "/" + scope + "/" + YM_FMT.format(LocalDate.now()) + "/" + UUID.randomUUID().toString().replace("-", "") + "." + ext;

        Long assetId = IdGenerator.nextId();
        boolean useS3Direct = "S3_COMPATIBLE".equalsIgnoreCase(cfg.getProviderType())
                && Boolean.TRUE.equals(cfg.getDirectUploadEnabled())
                && cfg.getEndpoint() != null && !cfg.getEndpoint().isBlank()
                && cfg.getBucket() != null && !cfg.getBucket().isBlank()
                && cfg.getAccessKey() != null && !cfg.getAccessKey().isBlank()
                && cfg.getSecretKey() != null && !cfg.getSecretKey().isBlank();

        String uploadMethod;
        String uploadUrl;
        String publicUrl;
        Map<String, String> headers = new LinkedHashMap<>();

        if (useS3Direct) {
            uploadMethod = "PUT";
            uploadUrl = s3Presigner.presignUrl(
                    "PUT", cfg.getEndpoint(), cfg.getRegion(), cfg.getBucket(),
                    objectKey, cfg.getAccessKey(), cfg.getSecretKey(), 300);
            headers.put("Content-Type", normMime);
            publicUrl = buildS3PublicUrl(cfg, objectKey);
        } else {
            uploadMethod = "POST";
            uploadUrl = "/api/v1/storage/local/upload/" + assetId;
            publicUrl = "/api/v1/media/" + objectKey;
        }

        SysMediaAsset asset = SysMediaAsset.builder()
                .id(assetId)
                .storageConfigId(cfg.getId())
                .providerType(useS3Direct ? "S3_COMPATIBLE" : "LOCAL_DISK")
                .bizScope(scope.toUpperCase())
                .ownerId(ownerId)
                .objectKey(objectKey)
                .publicUrl(publicUrl)
                .mediaType(isVideo ? "VIDEO" : "IMAGE")
                .mimeType(normMime)
                .sizeBytes(Math.max(0, sizeBytes))
                .width(width)
                .height(height)
                .durationSec(durationSec)
                .status(useS3Direct ? "UPLOADED" : "PENDING")
                .createdAt(Instant.now())
                .build();
        assetMapper.insert(asset);

        Map<String, Object> grant = new LinkedHashMap<>();
        grant.put("assetId", String.valueOf(assetId));
        grant.put("providerType", asset.getProviderType());
        grant.put("uploadMethod", uploadMethod);
        grant.put("uploadUrl", uploadUrl);
        grant.put("publicUrl", publicUrl);
        grant.put("headers", headers);
        grant.put("expiresInSeconds", 300);
        return grant;
    }

    public Map<String, Object> handleLocalDirectUpload(Long ownerId, Long assetId, MultipartFile file) {
        SysMediaAsset asset = assetMapper.selectById(assetId);
        if (asset == null || !asset.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.NOT_FOUND, "上传凭证不存在或无权访问");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "上传文件不能为空");
        }
        try {
            String ext = extractSafeExt(file.getOriginalFilename(), asset.getMimeType(), "VIDEO".equals(asset.getMediaType()));
            MediaStorageProvider.StoredObject stored = localStorageProvider.store(file.getBytes(), ext);
            asset.setPublicUrl(stored.url());
            asset.setSizeBytes(file.getSize());
            asset.setStatus("UPLOADED");
            assetMapper.updateById(asset);

            return Map.of(
                    "assetId", String.valueOf(asset.getId()),
                    "publicUrl", stored.url(),
                    "mediaType", asset.getMediaType(),
                    "sizeBytes", file.getSize()
            );
        } catch (Exception ex) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "本地文件写入失败：" + ex.getMessage());
        }
    }

    // ==================== Admin Storage Configuration CRUD ====================

    public List<Map<String, Object>> listConfigsMasked() {
        return configMapper.selectList(new LambdaQueryWrapper<SysStorageConfig>()
                        .orderByDesc(SysStorageConfig::getIsActive)
                        .orderByAsc(SysStorageConfig::getId))
                .stream()
                .map(this::toMaskedMap)
                .toList();
    }

    @Transactional
    public Map<String, Object> saveConfig(Long id, Map<String, Object> body) {
        Instant now = Instant.now();
        SysStorageConfig cfg = id != null ? configMapper.selectById(id) : null;
        boolean isNew = (cfg == null);
        if (isNew) {
            cfg = new SysStorageConfig();
            cfg.setId(IdGenerator.nextId());
            cfg.setCreatedAt(now);
            cfg.setIsActive(false);
        }
        cfg.setConfigName(str(body.get("configName"), isNew ? "新建存储配置" : cfg.getConfigName()));
        cfg.setProviderType(str(body.get("providerType"), isNew ? "S3_COMPATIBLE" : cfg.getProviderType()).toUpperCase());
        cfg.setEndpoint(str(body.get("endpoint"), cfg.getEndpoint()));
        cfg.setRegion(str(body.get("region"), cfg.getRegion()));
        cfg.setBucket(str(body.get("bucket"), cfg.getBucket()));
        cfg.setAccessKey(str(body.get("accessKey"), cfg.getAccessKey()));
        String incomingSecret = body.get("secretKey") != null ? String.valueOf(body.get("secretKey")).trim() : "";
        if (!incomingSecret.isBlank() && !incomingSecret.startsWith("****")) {
            cfg.setSecretKey(incomingSecret);
        }
        cfg.setPublicBaseUrl(str(body.get("publicBaseUrl"), cfg.getPublicBaseUrl()));
        cfg.setPathPrefix(str(body.get("pathPrefix"), cfg.getPathPrefix() != null ? cfg.getPathPrefix() : "uploads"));
        cfg.setLocalRootDir(str(body.get("localRootDir"), cfg.getLocalRootDir() != null ? cfg.getLocalRootDir() : "./data/media"));
        if (body.get("directUploadEnabled") instanceof Boolean b) cfg.setDirectUploadEnabled(b);
        else if (cfg.getDirectUploadEnabled() == null) cfg.setDirectUploadEnabled(true);
        if (body.get("maxImageMb") instanceof Number n) cfg.setMaxImageMb(Math.max(1, n.intValue()));
        else if (cfg.getMaxImageMb() == null) cfg.setMaxImageMb(10);
        if (body.get("maxVideoMb") instanceof Number n) cfg.setMaxVideoMb(Math.max(5, n.intValue()));
        else if (cfg.getMaxVideoMb() == null) cfg.setMaxVideoMb(40);
        if (body.get("maxVideoSec") instanceof Number n) cfg.setMaxVideoSec(Math.max(10, n.intValue()));
        else if (cfg.getMaxVideoSec() == null) cfg.setMaxVideoSec(60);
        cfg.setUpdatedAt(now);

        if (isNew) configMapper.insert(cfg);
        else configMapper.updateById(cfg);
        return toMaskedMap(cfg);
    }

    @Transactional
    public Map<String, Object> activateConfig(Long id) {
        SysStorageConfig target = configMapper.selectById(id);
        if (target == null) throw new BizException(ErrorCode.NOT_FOUND, "存储配置不存在");
        List<SysStorageConfig> all = configMapper.selectList(null);
        Instant now = Instant.now();
        for (SysStorageConfig c : all) {
            boolean shouldBeActive = c.getId().equals(id);
            if (!Boolean.valueOf(shouldBeActive).equals(c.getIsActive())) {
                c.setIsActive(shouldBeActive);
                c.setUpdatedAt(now);
                configMapper.updateById(c);
            }
        }
        target.setIsActive(true);
        return toMaskedMap(target);
    }

    public void deleteConfig(Long id) {
        SysStorageConfig target = configMapper.selectById(id);
        if (target == null) return;
        if (Boolean.TRUE.equals(target.getIsActive())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当前正在启用的存储配置不可删除，请先切换启用其他配置");
        }
        configMapper.deleteById(id);
    }

    public Map<String, Object> testConnectivity(Long id) {
        SysStorageConfig cfg = configMapper.selectById(id);
        if (cfg == null) throw new BizException(ErrorCode.NOT_FOUND, "存储配置不存在");

        long t0 = System.nanoTime();
        try {
            if ("LOCAL_DISK".equalsIgnoreCase(cfg.getProviderType())) {
                Path dir = Path.of(cfg.getLocalRootDir() != null && !cfg.getLocalRootDir().isBlank() ? cfg.getLocalRootDir() : "./data/media");
                Files.createDirectories(dir);
                Path probe = dir.resolve(".storage_probe_" + System.currentTimeMillis() + ".tmp");
                Files.writeString(probe, "qinglv-ok", StandardCharsets.UTF_8);
                Files.deleteIfExists(probe);
                return Map.of("ok", true, "latencyMs", (System.nanoTime() - t0) / 1_000_000L, "message", "本地磁盘读写权限正常：" + dir.toAbsolutePath());
            }

            if (cfg.getEndpoint() == null || cfg.getBucket() == null || cfg.getAccessKey() == null || cfg.getSecretKey() == null) {
                return Map.of("ok", false, "latencyMs", 0, "message", "请完整填写 Endpoint、Bucket、AccessKey 和 SecretKey");
            }
            String probeKey = "_healthcheck/probe_" + System.currentTimeMillis() + ".txt";
            String putUrl = s3Presigner.presignUrl("PUT", cfg.getEndpoint(), cfg.getRegion(), cfg.getBucket(), probeKey, cfg.getAccessKey(), cfg.getSecretKey(), 120);
            HttpResponse<String> putResp = httpClient.send(
                    HttpRequest.newBuilder(URI.create(putUrl))
                            .timeout(Duration.ofSeconds(10))
                            .header("Content-Type", "text/plain")
                            .PUT(HttpRequest.BodyPublishers.ofString("qinglv-probe"))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            if (putResp.statusCode() >= 200 && putResp.statusCode() < 300) {
                // Best-effort cleanup probe file
                String delUrl = s3Presigner.presignUrl("DELETE", cfg.getEndpoint(), cfg.getRegion(), cfg.getBucket(), probeKey, cfg.getAccessKey(), cfg.getSecretKey(), 120);
                httpClient.send(HttpRequest.newBuilder(URI.create(delUrl)).timeout(Duration.ofSeconds(8)).DELETE().build(), HttpResponse.BodyHandlers.discarding());
                return Map.of("ok", true, "latencyMs", (System.nanoTime() - t0) / 1_000_000L, "message", "S3 兼容存储连通性测试通过（读写正常）");
            }
            return Map.of("ok", false, "latencyMs", (System.nanoTime() - t0) / 1_000_000L, "message", "写入探针失败，HTTP " + putResp.statusCode());
        } catch (Exception ex) {
            return Map.of("ok", false, "latencyMs", (System.nanoTime() - t0) / 1_000_000L, "message", "连通性异常：" + ex.getMessage());
        }
    }

    private Map<String, Object> toMaskedMap(SysStorageConfig c) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", String.valueOf(c.getId()));
        m.put("configName", c.getConfigName());
        m.put("providerType", c.getProviderType());
        m.put("endpoint", c.getEndpoint() != null ? c.getEndpoint() : "");
        m.put("region", c.getRegion() != null ? c.getRegion() : "");
        m.put("bucket", c.getBucket() != null ? c.getBucket() : "");
        m.put("accessKey", c.getAccessKey() != null ? c.getAccessKey() : "");
        m.put("secretKeyMasked", (c.getSecretKey() != null && !c.getSecretKey().isBlank()) ? "********" : "");
        m.put("publicBaseUrl", c.getPublicBaseUrl() != null ? c.getPublicBaseUrl() : "");
        m.put("pathPrefix", c.getPathPrefix() != null ? c.getPathPrefix() : "uploads");
        m.put("localRootDir", c.getLocalRootDir() != null ? c.getLocalRootDir() : "./data/media");
        m.put("directUploadEnabled", Boolean.TRUE.equals(c.getDirectUploadEnabled()));
        m.put("maxImageMb", c.getMaxImageMb() != null ? c.getMaxImageMb() : 10);
        m.put("maxVideoMb", c.getMaxVideoMb() != null ? c.getMaxVideoMb() : 40);
        m.put("maxVideoSec", c.getMaxVideoSec() != null ? c.getMaxVideoSec() : 60);
        m.put("isActive", Boolean.TRUE.equals(c.getIsActive()));
        m.put("updatedAt", c.getUpdatedAt() != null ? c.getUpdatedAt().toString() : null);
        return m;
    }

    private String buildS3PublicUrl(SysStorageConfig cfg, String objectKey) {
        if (cfg.getPublicBaseUrl() != null && !cfg.getPublicBaseUrl().isBlank()) {
            String base = cfg.getPublicBaseUrl().endsWith("/") ? cfg.getPublicBaseUrl().substring(0, cfg.getPublicBaseUrl().length() - 1) : cfg.getPublicBaseUrl();
            return base + "/" + objectKey;
        }
        String ep = cfg.getEndpoint().endsWith("/") ? cfg.getEndpoint().substring(0, cfg.getEndpoint().length() - 1) : cfg.getEndpoint();
        return ep + "/" + cfg.getBucket() + "/" + objectKey;
    }

    private String extractSafeExt(String fileName, String mime, boolean isVideo) {
        if (fileName != null && fileName.contains(".")) {
            String raw = fileName.substring(fileName.lastIndexOf('.') + 1).toLowerCase().replaceAll("[^a-z0-9]", "");
            if (raw.length() >= 2 && raw.length() <= 5) return raw;
        }
        if (isVideo) return mime.contains("quicktime") ? "mov" : "mp4";
        if (mime.contains("png")) return "png";
        if (mime.contains("webp")) return "webp";
        return "jpg";
    }

    private String trimSlashes(String s) {
        return s.replaceAll("^/+|/+$", "");
    }

    private String str(Object o, String fallback) {
        if (o == null) return fallback;
        String v = String.valueOf(o).trim();
        return v.isBlank() ? fallback : v;
    }
}
