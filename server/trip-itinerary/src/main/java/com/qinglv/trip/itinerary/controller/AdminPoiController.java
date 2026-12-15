package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.dto.AdminPoiBatchTagRequest;
import com.qinglv.trip.itinerary.dto.AdminPoiUpsertRequest;
import com.qinglv.trip.itinerary.service.AdminPoiService;
import com.qinglv.trip.itinerary.service.PoiBatchImportService;
import com.qinglv.trip.itinerary.vo.AdminPoiVO;
import com.qinglv.trip.itinerary.vo.PoiImportBatchVO;
import com.qinglv.trip.itinerary.vo.PoiImportPreviewVO;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/pois")
@RequiredArgsConstructor
public class AdminPoiController {

    private final AdminPoiService adminPoiService;
    private final PoiBatchImportService importService;

    @GetMapping
    public R<List<AdminPoiVO>> listPois(
            @RequestParam(value = "cityId", required = false) Long cityId,
            @RequestParam(value = "poiType", required = false) String poiType,
            @RequestParam(value = "tagCode", required = false) String tagCode,
            @RequestParam(value = "polarity", required = false) String polarity,
            @RequestParam(value = "enabled", required = false) Boolean enabled,
            @RequestParam(value = "keyword", required = false) String keyword) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminPoiService.listPois(cityId, poiType, tagCode, polarity, enabled, keyword));
    }

    @GetMapping("/{id}")
    public R<AdminPoiVO> getPoi(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminPoiService.getPoi(id));
    }

    @PostMapping
    public R<AdminPoiVO> createPoi(@RequestBody AdminPoiUpsertRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminPoiService.createPoi(request));
    }

    @PutMapping("/{id}")
    public R<AdminPoiVO> updatePoi(@PathVariable("id") Long id, @RequestBody AdminPoiUpsertRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminPoiService.updatePoi(id, request));
    }

    @PostMapping("/batch-tags")
    public R<Map<String, Integer>> batchTags(@RequestBody AdminPoiBatchTagRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(Map.of("affected", adminPoiService.batchUpdateTags(request)));
    }

    @PostMapping("/{id}/trend-tier")
    public R<AdminPoiVO> setTrendTier(@PathVariable("id") Long id, @RequestBody Map<String, Object> body) {
        SecurityContextHelper.requireCurrentUserId();
        String tier = body.get("trendTier") != null ? String.valueOf(body.get("trendTier")) : null;
        Double heatIndex = body.get("heatIndex") instanceof Number n ? n.doubleValue() : null;
        String note = body.get("note") != null ? String.valueOf(body.get("note")) : null;
        return R.ok(adminPoiService.setTrendTier(id, tier, heatIndex, note));
    }

    @DeleteMapping("/{id}")
    public R<Void> deletePoi(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        adminPoiService.deletePoi(id);
        return R.ok(null);
    }

    @PostMapping(value = "/import/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<PoiImportPreviewVO> previewFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "format", required = false) String format,
            @RequestParam(value = "mergeMode", defaultValue = "PATCH") String mergeMode) throws Exception {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(importService.preview(format, file.getOriginalFilename(), mergeMode, file.getBytes()));
    }

    @PostMapping(value = "/import/preview-json", consumes = MediaType.APPLICATION_JSON_VALUE)
    public R<PoiImportPreviewVO> previewJson(
            @RequestBody String rawJson,
            @RequestParam(value = "mergeMode", defaultValue = "PATCH") String mergeMode) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(importService.preview("JSON", "inline.json", mergeMode, rawJson.getBytes(StandardCharsets.UTF_8)));
    }

    @PostMapping(value = "/import/commit", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public R<PoiImportBatchVO> commitFile(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "format", required = false) String format,
            @RequestParam(value = "mergeMode", defaultValue = "PATCH") String mergeMode) throws Exception {
        Long userId = SecurityContextHelper.requireCurrentUserId();
        return R.ok(importService.commit(userId, format, file.getOriginalFilename(), mergeMode, file.getBytes()));
    }

    @PostMapping(value = "/import/commit-json", consumes = MediaType.APPLICATION_JSON_VALUE)
    public R<PoiImportBatchVO> commitJson(
            @RequestBody String rawJson,
            @RequestParam(value = "mergeMode", defaultValue = "PATCH") String mergeMode) {
        Long userId = SecurityContextHelper.requireCurrentUserId();
        return R.ok(importService.commit(userId, "JSON", "inline.json", mergeMode, rawJson.getBytes(StandardCharsets.UTF_8)));
    }

    @GetMapping("/import/batches")
    public R<List<PoiImportBatchVO>> listBatches() {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(importService.listBatches());
    }

    @PostMapping("/import/batches/{id}/rollback")
    public R<PoiImportBatchVO> rollbackBatch(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(importService.rollbackBatch(id));
    }

    @GetMapping("/import/template")
    public ResponseEntity<byte[]> downloadExcelTemplate() {
        SecurityContextHelper.requireCurrentUserId();
        byte[] bytes = importService.generateExcelTemplate();
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"poi-import-template.xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }
}
