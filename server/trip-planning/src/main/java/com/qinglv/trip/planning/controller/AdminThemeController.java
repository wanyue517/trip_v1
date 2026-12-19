package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.domain.entity.KbTripTheme;
import com.qinglv.trip.planning.service.TripThemeResolverService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/admin/themes")
@RequiredArgsConstructor
public class AdminThemeController {

    private final TripThemeResolverService themeResolverService;

    @GetMapping
    public R<List<Map<String, Object>>> listThemes() {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(themeResolverService.listAllAdminThemes());
    }

    @PostMapping
    public R<KbTripTheme> saveTheme(@Valid @RequestBody SaveThemeRequest req) {
        SecurityContextHelper.requireCurrentUserId();
        KbTripTheme t = new KbTripTheme();
        t.setId(req.getId());
        t.setThemeCode(req.getThemeCode().trim().toUpperCase());
        t.setThemeName(req.getThemeName().trim());
        t.setSubtitle(req.getSubtitle());
        t.setMinMatchCount(req.getMinMatchCount());
        t.setPriority(req.getPriority());
        t.setIllustrationUrl(req.getIllustrationUrl());
        t.setCoverImageUrl(req.getCoverImageUrl());
        t.setGalleryImagesJson(req.getGalleryImagesJson());
        t.setAccentColor(req.getAccentColor());
        t.setEnabled(req.getEnabled());
        return R.ok(themeResolverService.saveTheme(t, req.getCityIds()));
    }

    @DeleteMapping("/{id}")
    public R<Void> deleteTheme(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        themeResolverService.deleteTheme(id);
        return R.ok(null);
    }

    @Data
    public static class SaveThemeRequest {
        private Long id;
        @NotBlank(message = "缺少主题编码")
        private String themeCode;
        @NotBlank(message = "缺少主题名称")
        private String themeName;
        private String subtitle;
        private Integer minMatchCount;
        private Integer priority;
        private String illustrationUrl;
        private String coverImageUrl;
        private String galleryImagesJson;
        private String accentColor;
        private Boolean enabled;
        private List<Long> cityIds;
    }
}
