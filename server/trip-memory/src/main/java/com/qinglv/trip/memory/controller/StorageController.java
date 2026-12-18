package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.memory.service.StorageGatewayService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.Map;

@RestController
@RequestMapping("/api/v1/storage")
@RequiredArgsConstructor
public class StorageController {

    private final StorageGatewayService storageGatewayService;

    @GetMapping("/limits")
    public R<Map<String, Object>> limits() {
        return R.ok(storageGatewayService.getClientLimits());
    }

    @PostMapping("/upload-grant")
    public R<Map<String, Object>> createUploadGrant(@RequestBody Map<String, Object> body) {
        Long userId = SecurityContextHelper.requireCurrentUserId();
        String fileName = body.get("fileName") != null ? String.valueOf(body.get("fileName")) : "upload.jpg";
        String mimeType = body.get("mimeType") != null ? String.valueOf(body.get("mimeType")) : "image/jpeg";
        long sizeBytes = body.get("sizeBytes") instanceof Number n ? n.longValue() : 0L;
        String bizScope = body.get("bizScope") != null ? String.valueOf(body.get("bizScope")) : "SOCIAL";
        Integer width = body.get("width") instanceof Number n ? n.intValue() : null;
        Integer height = body.get("height") instanceof Number n ? n.intValue() : null;
        Integer durationSec = body.get("durationSec") instanceof Number n ? n.intValue() : null;
        return R.ok(storageGatewayService.createUploadGrant(
                userId, fileName, mimeType, sizeBytes, bizScope, width, height, durationSec));
    }

    @PostMapping("/local/upload/{assetId}")
    public R<Map<String, Object>> uploadLocal(@PathVariable Long assetId,
                                              @RequestParam("file") MultipartFile file) {
        Long userId = SecurityContextHelper.requireCurrentUserId();
        return R.ok(storageGatewayService.handleLocalDirectUpload(userId, assetId, file));
    }
}
