package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.dto.BatchImportGuideRequest;
import com.qinglv.trip.itinerary.service.KnowledgeBaseService;
import com.qinglv.trip.itinerary.vo.KbCityGuideEntryVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/kb/city-guides")
@RequiredArgsConstructor
public class AdminKnowledgeController {

    private final KnowledgeBaseService knowledgeBaseService;

    @PostMapping("/import")
    public R<List<KbCityGuideEntryVO>> batchImport(@Valid @RequestBody BatchImportGuideRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(knowledgeBaseService.batchImport(request));
    }

    @GetMapping
    public R<List<KbCityGuideEntryVO>> listEntries(
            @RequestParam(value = "cityCode", required = false) String cityCode,
            @RequestParam(value = "category", required = false) String category) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(knowledgeBaseService.listEntries(cityCode, category));
    }

    @DeleteMapping("/{id}")
    public R<Void> deleteEntry(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        knowledgeBaseService.deleteEntry(id);
        return R.ok(null);
    }
}
