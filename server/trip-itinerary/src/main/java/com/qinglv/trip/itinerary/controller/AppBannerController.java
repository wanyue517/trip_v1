package com.qinglv.trip.itinerary.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.AppHomeBanner;
import com.qinglv.trip.itinerary.mapper.AppHomeBannerMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AppBannerController {

    private final AppHomeBannerMapper bannerMapper;

    @GetMapping("/app/banners")
    public R<List<AppHomeBanner>> listPublicBanners() {
        return R.ok(bannerMapper.selectList(new LambdaQueryWrapper<AppHomeBanner>()
                .eq(AppHomeBanner::getEnabled, true)
                .orderByAsc(AppHomeBanner::getSortOrder, AppHomeBanner::getCreatedAt)));
    }

    @GetMapping("/admin/banners")
    public R<List<AppHomeBanner>> listAllAdminBanners() {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(bannerMapper.selectList(new LambdaQueryWrapper<AppHomeBanner>()
                .orderByAsc(AppHomeBanner::getSortOrder, AppHomeBanner::getCreatedAt)));
    }

    @PostMapping("/admin/banners")
    public R<AppHomeBanner> createBanner(@Valid @RequestBody SaveBannerRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        AppHomeBanner b = new AppHomeBanner();
        b.setId(IdGenerator.nextId());
        b.setTitle(request.getTitle().trim());
        b.setSubtitle(request.getSubtitle());
        b.setImageUrl(request.getImageUrl());
        b.setGradientStart(request.getGradientStart() != null && !request.getGradientStart().isBlank()
                ? request.getGradientStart().trim() : "#1D63ED");
        b.setGradientEnd(request.getGradientEnd() != null && !request.getGradientEnd().isBlank()
                ? request.getGradientEnd().trim() : "#0D7A68");
        b.setActionPrompt(request.getActionPrompt().trim());
        b.setSortOrder(request.getSortOrder() != null ? request.getSortOrder() : 10);
        b.setEnabled(request.getEnabled() == null || request.getEnabled());
        b.setCreatedAt(Instant.now());
        bannerMapper.insert(b);
        return R.ok(b);
    }

    @PatchMapping("/admin/banners/{id}")
    public R<AppHomeBanner> updateBanner(@PathVariable("id") Long id, @RequestBody SaveBannerRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        AppHomeBanner b = bannerMapper.selectById(id);
        if (b == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "Banner 不存在");
        }
        if (request.getTitle() != null && !request.getTitle().isBlank()) b.setTitle(request.getTitle().trim());
        if (request.getSubtitle() != null) b.setSubtitle(request.getSubtitle());
        if (request.getImageUrl() != null) b.setImageUrl(request.getImageUrl());
        if (request.getGradientStart() != null && !request.getGradientStart().isBlank()) b.setGradientStart(request.getGradientStart().trim());
        if (request.getGradientEnd() != null && !request.getGradientEnd().isBlank()) b.setGradientEnd(request.getGradientEnd().trim());
        if (request.getActionPrompt() != null && !request.getActionPrompt().isBlank()) b.setActionPrompt(request.getActionPrompt().trim());
        if (request.getSortOrder() != null) b.setSortOrder(request.getSortOrder());
        if (request.getEnabled() != null) b.setEnabled(request.getEnabled());
        bannerMapper.updateById(b);
        return R.ok(b);
    }

    @DeleteMapping("/admin/banners/{id}")
    public R<Void> deleteBanner(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        bannerMapper.deleteById(id);
        return R.ok(null);
    }

    @Data
    public static class SaveBannerRequest {
        @NotBlank(message = "请输入标题")
        private String title;
        private String subtitle;
        private String imageUrl;
        private String gradientStart;
        private String gradientEnd;
        @NotBlank(message = "请输入触发词")
        private String actionPrompt;
        private Integer sortOrder;
        private Boolean enabled;
    }
}
