package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.service.KnowledgeBaseService;
import com.qinglv.trip.itinerary.vo.KbCityGuideEntryVO;
import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbCityHub;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.service.CityHubService;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.DynamicIntelligenceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Builder;
import lombok.Data;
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

/**
 * City-centric Master-Detail Admin API.
 * Centralizes city master records and aggregates all child domains (hubs, POIs/guides, cost profile, dynamic advisories).
 */
@RestController
@RequestMapping("/api/v1/admin/cities")
@RequiredArgsConstructor
public class AdminCityController {

    private final CityMasterService cityMasterService;
    private final CityHubService cityHubService;
    private final KnowledgeBaseService knowledgeBaseService;
    private final DynamicIntelligenceService intelligenceService;

    @GetMapping
    public R<List<KbCityProfile>> listCities(
            @RequestParam(value = "province", required = false) String province,
            @RequestParam(value = "keyword", required = false) String keyword) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(cityMasterService.listCities(province, keyword));
    }

    @PostMapping
    public R<KbCityProfile> saveCity(@Valid @RequestBody SaveCityRequest req) {
        SecurityContextHelper.requireCurrentUserId();
        KbCityProfile city = new KbCityProfile();
        city.setId(req.getId());
        city.setCityCode(req.getCityCode());
        city.setCityName(req.getCityName());
        city.setProvince(req.getProvince());
        city.setRegion(req.getRegion());
        city.setAdcode(req.getAdcode());
        city.setLatitude(req.getLatitude());
        city.setLongitude(req.getLongitude());
        city.setCityTier(req.getCityTier());
        city.setPopularScore(req.getPopularScore());
        city.setRecommendedDaysMin(req.getRecommendedDaysMin());
        city.setRecommendedDaysMax(req.getRecommendedDaysMax());
        city.setIntro(req.getIntro());
        city.setCoverImageUrl(req.getCoverImageUrl());
        city.setGalleryImagesJson(req.getGalleryImagesJson());
        city.setEnabled(req.getEnabled());
        return R.ok(cityMasterService.saveOrUpdate(city));
    }

    @GetMapping("/{id}/aggregate")
    public R<CityAggregateVO> getCityAggregate(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        KbCityProfile city = cityMasterService.findById(id)
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "城市不存在"));

        List<KbCityHub> hubs = cityHubService.listAllAdmin(city.getCityName(), null);
        List<KbCityGuideEntryVO> guides = knowledgeBaseService.listEntries(city.getCityCode(), null);
        KbCityCostProfile cost = intelligenceService.getOrDefaultCostProfile(city.getCityName());
        List<KbDynamicAdvisory> advisories = intelligenceService.listAllAdvisories(city.getCityName());

        return R.ok(CityAggregateVO.builder()
                .city(city)
                .hubs(hubs)
                .guides(guides)
                .costProfile(cost)
                .advisories(advisories)
                .build());
    }

    @DeleteMapping("/{id}")
    public R<Void> deleteCity(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        cityMasterService.deleteById(id);
        return R.ok(null);
    }

    @Data
    @Builder
    public static class CityAggregateVO {
        private KbCityProfile city;
        private List<KbCityHub> hubs;
        private List<KbCityGuideEntryVO> guides;
        private KbCityCostProfile costProfile;
        private List<KbDynamicAdvisory> advisories;
    }

    @Data
    public static class SaveCityRequest {
        private Long id;
        private String cityCode;
        @NotBlank(message = "缺少城市名称")
        private String cityName;
        @NotBlank(message = "缺少所属省份")
        private String province;
        private String region;
        private String adcode;
        private Double latitude;
        private Double longitude;
        private String cityTier;
        private Integer popularScore;
        private Integer recommendedDaysMin;
        private Integer recommendedDaysMax;
        private String intro;
        private String coverImageUrl;
        private String galleryImagesJson;
        private Boolean enabled;
    }
}
