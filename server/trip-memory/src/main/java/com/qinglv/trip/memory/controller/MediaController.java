package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.security.SecurityContextHelper;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/media")
public class MediaController {

    private static final int MAX_BYTES = 10 * 1024 * 1024; // 10MB

    @Value("${trip.media.storage-dir:${java.io.tmpdir}/qinglv-trip-media}")
    private String storageDir;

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
        if (bytes.length == 0 || bytes.length > MAX_BYTES) {
            throw new BizException(ErrorCode.BAD_REQUEST, "图片大小超出限制");
        }
        String ext = detectImageExt(bytes);
        if (ext == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "仅支持 JPEG 或 PNG 图片");
        }

        Path dir = Paths.get(storageDir).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        String fileName = UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Files.write(dir.resolve(fileName), bytes);

        String urlPath = "/api/v1/media/" + fileName;
        return R.ok(Map.of("fileName", fileName, "url", urlPath));
    }

    @GetMapping("/{fileName}")
    public ResponseEntity<Resource> getMedia(@PathVariable("fileName") String fileName) throws IOException {
        if (fileName == null || !fileName.matches("[a-fA-F0-9]{32}\\.(jpg|png)")) {
            return ResponseEntity.notFound().build();
        }
        Path file = Paths.get(storageDir).toAbsolutePath().normalize().resolve(fileName);
        if (!Files.exists(file)) {
            return ResponseEntity.notFound().build();
        }
        MediaType type = fileName.endsWith(".png") ? MediaType.IMAGE_PNG : MediaType.IMAGE_JPEG;
        return ResponseEntity.ok()
                .contentType(type)
                .body(new ByteArrayResource(Files.readAllBytes(file)));
    }

    private String detectImageExt(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return "jpg";
        }
        if (bytes.length >= 4 && (bytes[0] & 0xFF) == 0x89 && bytes[1] == 0x50 && bytes[2] == 0x4E && bytes[3] == 0x47) {
            return "png";
        }
        return null;
    }

    @Data
    public static class UploadBase64Request {
        private String base64Data;
    }
}
