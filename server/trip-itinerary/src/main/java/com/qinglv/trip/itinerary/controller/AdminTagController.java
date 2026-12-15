package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.dto.AdminTagRequest;
import com.qinglv.trip.itinerary.service.AdminTagService;
import com.qinglv.trip.itinerary.vo.AdminTagVO;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/tags")
@RequiredArgsConstructor
public class AdminTagController {

    private final AdminTagService adminTagService;

    @GetMapping
    public R<List<AdminTagVO>> listTags(
            @RequestParam(value = "scope", required = false) String scope,
            @RequestParam(value = "polarity", required = false) String polarity,
            @RequestParam(value = "keyword", required = false) String keyword) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminTagService.listTags(scope, polarity, keyword));
    }

    @PostMapping
    public R<AdminTagVO> createTag(@RequestBody AdminTagRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminTagService.createTag(request));
    }

    @PutMapping("/{id}")
    public R<AdminTagVO> updateTag(@PathVariable("id") Long id, @RequestBody AdminTagRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(adminTagService.updateTag(id, request));
    }

    @DeleteMapping("/{id}")
    public R<Void> deleteTag(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        adminTagService.deleteTag(id);
        return R.ok(null);
    }
}
