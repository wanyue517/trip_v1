package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.domain.entity.KbCityHub;
import com.qinglv.trip.planning.service.CityHubService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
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

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin/hubs")
@RequiredArgsConstructor
public class AdminHubController {

    private final CityHubService cityHubService;

    @GetMapping
    public R<List<KbCityHub>> listHubs(
            @RequestParam(value = "cityName", required = false) String cityName,
            @RequestParam(value = "hubType", required = false) String hubType) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(cityHubService.listAllAdmin(cityName, hubType));
    }

    @PostMapping
    public R<KbCityHub> createHub(@Valid @RequestBody HubItemRequest req) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(cityHubService.saveOrUpdateHub(toEntity(req)));
    }

    @PostMapping("/import")
    public R<List<KbCityHub>> batchImport(@Valid @RequestBody BatchImportHubRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        List<KbCityHub> saved = new ArrayList<>();
        for (HubItemRequest item : request.getHubs()) {
            saved.add(cityHubService.saveOrUpdateHub(toEntity(item)));
        }
        return R.ok(saved);
    }

    @DeleteMapping("/{id}")
    public R<Void> deleteHub(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        cityHubService.deleteHub(id);
        return R.ok(null);
    }

    private KbCityHub toEntity(HubItemRequest req) {
        KbCityHub h = new KbCityHub();
        h.setCityCode(req.getCityCode() != null && !req.getCityCode().isBlank() ? req.getCityCode().trim() : "CN-CUSTOM");
        h.setCityName(req.getCityName().trim());
        h.setHubName(req.getHubName().trim());
        h.setHubType(req.getHubType().trim().toUpperCase());
        h.setHubTier(req.getHubTier() != null && !req.getHubTier().isBlank() ? req.getHubTier().trim().toUpperCase() : "MAIN");
        h.setLatitude(req.getLatitude());
        h.setLongitude(req.getLongitude());
        h.setDistanceToCenterKm(req.getDistanceToCenterKm());
        h.setMetroLines(req.getMetroLines());
        h.setMetroMinutes(req.getMetroMinutes());
        h.setMetroCost(req.getMetroCost());
        h.setTaxiMinutes(req.getTaxiMinutes());
        h.setTaxiCost(req.getTaxiCost());
        h.setRecommended(req.getRecommended());
        h.setEnabled(req.getEnabled());
        return h;
    }

    @Data
    public static class BatchImportHubRequest {
        @NotEmpty(message = "枢纽列表不能为空")
        @Valid
        private List<HubItemRequest> hubs;
    }

    @Data
    public static class HubItemRequest {
        private String cityCode;
        @NotBlank(message = "缺少城市名称")
        private String cityName;
        @NotBlank(message = "缺少枢纽名称")
        private String hubName;
        @NotBlank(message = "缺少枢纽类型(HSR/TRAIN/AIRPORT/BUS)")
        private String hubType;
        private String hubTier;
        @NotNull(message = "缺少纬度")
        private Double latitude;
        @NotNull(message = "缺少经度")
        private Double longitude;
        private Double distanceToCenterKm;
        private String metroLines;
        private Integer metroMinutes;
        private BigDecimal metroCost;
        private Integer taxiMinutes;
        private BigDecimal taxiCost;
        private Boolean recommended;
        private Boolean enabled;
    }
}
