package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.memory.service.MediaStorageProvider;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/v1/media")
@RequiredArgsConstructor
public class MediaController {

    private static final int MAX_BYTES = 10 * 1024 * 1024; // 10MB

    private final MediaStorageProvider storageProvider;

    @PostMapping("/upload")
    public R<Map<String, String>> uploadBase64(@RequestBody UploadBase64Request request) throws IOException {
        SecurityContextHelper.requireCurrentUserId();
        if (request == null || request.getBase64Data() == null || request.getBase64Data().isBlank()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片数据不能为空");
        }
        String raw = request.getBase64Data().trim();
        int comma = raw.indexOf(',');
        if (comma > 0) {
            raw = raw.substring(comma + 1);
        }
        byte[] bytes;
        try {
            bytes = Base64.getDecoder().decode(raw);
        } catch (IllegalArgumentException ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片编码格式无效");
        }
        return storeImageBytes(bytes);
    }

    @PostMapping(value = "/upload-file", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<Map<String, String>> uploadMultipart(@RequestParam("file") MultipartFile file) throws IOException {
        SecurityContextHelper.requireCurrentUserId();
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请选择要上传的图片");
        }
        return storeImageBytes(file.getBytes());
    }

    @GetMapping("/static/{fileName}")
    public ResponseEntity<Resource> getStaticMedia(@PathVariable("fileName") String fileName) {
        if (fileName == null || !fileName.matches("[a-zA-Z0-9_\\-]+\\.(jpg|jpeg|png|webp)")) {
            return ResponseEntity.notFound().build();
        }
        ClassPathResource resource = new ClassPathResource("media-library/" + fileName);
        if (!resource.exists()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic())
                .contentType(resolveMediaType(fileName))
                .body(resource);
    }

    @GetMapping("/{fileName}")
    public ResponseEntity<Resource> getMedia(@PathVariable("fileName") String fileName) throws IOException {
        if (fileName == null || !fileName.matches("[a-fA-F0-9]{32}\\.(jpg|png|webp)")) {
            return ResponseEntity.notFound().build();
        }
        Optional<byte[]> bytesOpt = storageProvider.load(fileName);
        if (bytesOpt.isEmpty()) {
            return ResponseEntity.notFound().build();
        }
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(1)).cachePublic())
                .contentType(resolveMediaType(fileName))
                .body(new ByteArrayResource(bytesOpt.get()));
    }

    private R<Map<String, String>> storeImageBytes(byte[] bytes) throws IOException {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片大小超出限制（最大 10MB）");
        }
        String ext = detectImageExt(bytes);
        if (ext == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅支持 JPEG、PNG 或 WebP 图片");
        }
        MediaStorageProvider.StoredObject stored = storageProvider.store(bytes, ext);
        return R.ok(Map.of("fileName", stored.fileName(), "url", stored.url()));
    }

    private MediaType resolveMediaType(String fileName) {
        String lower = fileName.toLowerCase();
        if (lower.endsWith(".png")) {
            return MediaType.IMAGE_PNG;
        }
        if (lower.endsWith(".webp")) {
            return MediaType.parseMediaType("image/webp");
        }
        return MediaType.IMAGE_JPEG;
    }

    private String detectImageExt(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytes.length >= 4 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "png";
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "webp";
        }
        return null;
    }

    @Data
    public static class UploadBase64Request {
        private String base64Data;
    }
}
