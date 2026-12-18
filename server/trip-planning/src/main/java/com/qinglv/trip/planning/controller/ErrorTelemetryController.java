package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.service.ErrorLogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class ErrorTelemetryController {

    private final ErrorLogService errorLogService;

    @PostMapping("/api/v1/telemetry/client-errors")
    public R<Map<String, Object>> reportClientError(@RequestBody Map<String, Object> body) {
        Long uid = null;
        try {
            uid = SecurityContextHelper.requireCurrentUserId();
        } catch (Exception ignored) {}
        var saved = errorLogService.recordClientError(uid, body);
        return R.ok(Map.of("id", String.valueOf(saved.getId())));
    }

    @GetMapping("/api/v1/admin/error-logs")
    public R<Map<String, Object>> listErrorLogs(
            @RequestParam(value = "source", required = false) String source,
            @RequestParam(value = "module", required = false) String module,
            @RequestParam(value = "status", required = false) String status,
            @RequestParam(value = "keyword", required = false) String keyword,
            @RequestParam(value = "limit", defaultValue = "80") int limit) {
        return R.ok(errorLogService.listErrorLogs(source, module, status, keyword, limit));
    }

    @PatchMapping("/api/v1/admin/error-logs/{id}/status")
    public R<Map<String, Object>> updateStatus(@PathVariable("id") Long id,
                                               @RequestBody Map<String, Object> body) {
        String status = body.get("status") != null ? String.valueOf(body.get("status")) : "RESOLVED";
        String note = body.get("resolvedNote") != null ? String.valueOf(body.get("resolvedNote")) : null;
        return R.ok(errorLogService.updateStatus(id, status, note));
    }
}
