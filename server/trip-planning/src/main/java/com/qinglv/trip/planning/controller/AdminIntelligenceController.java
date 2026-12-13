package com.qinglv.trip.planning.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.service.DynamicIntelligenceService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminIntelligenceController {

    private final DynamicIntelligenceService intelligenceService;

    @GetMapping("/cost-profiles")
    public R<List<KbCityCostProfile>> listCostProfiles() {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(intelligenceService.listAllCostProfiles());
    }

    @PostMapping("/cost-profiles/import")
    public R<List<KbCityCostProfile>> importCostProfiles(@Valid @RequestBody BatchCostProfileRequest request) {
        SecurityContextHelper.requireCurrentUserId();
        List<KbCityCostProfile> result = new ArrayList<>();
        for (CostProfileItem item : request.getProfiles()) {
            KbCityCostProfile p = new KbCityCostProfile();
            p.setCityName(item.getCityName());
            p.setHotelMin(item.getHotelMin() != null ? item.getHotelMin() : BigDecimal.valueOf(220));
            p.setHotelMax(item.getHotelMax() != null ? item.getHotelMax() : BigDecimal.valueOf(380));
            p.setFoodDailyMin(item.getFoodDailyMin() != null ? item.getFoodDailyMin() : BigDecimal.valueOf(100));
            p.setFoodDailyMax(item.getFoodDailyMax() != null ? item.getFoodDailyMax() : BigDecimal.valueOf(180));
            p.setTicketDailyMin(item.getTicketDailyMin() != null ? item.getTicketDailyMin() : BigDecimal.valueOf(60));
            p.setTicketDailyMax(item.getTicketDailyMax() != null ? item.getTicketDailyMax() : BigDecimal.valueOf(150));
            p.setLocalTransitDaily(item.getLocalTransitDaily() != null ? item.getLocalTransitDaily() : BigDecimal.valueOf(35));
            p.setSource("ADMIN");
            result.add(intelligenceService.upsertCostProfile(p));
        }
        return R.ok(result);
    }

    @DeleteMapping("/cost-profiles/{id}")
    public R<Void> deleteCostProfile(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        intelligenceService.deleteCostProfile(id);
        return R.ok(null);
    }

    @GetMapping("/advisories")
    public R<List<KbDynamicAdvisory>> listAdvisories(@RequestParam(value = "cityName", required = false) String cityName) {
        SecurityContextHelper.requireCurrentUserId();
        return R.ok(intelligenceService.listAllAdvisories(cityName));
    }

    @PostMapping("/advisories")
    public R<KbDynamicAdvisory> createAdvisory(@Valid @RequestBody SaveAdvisoryRequest req) {
        SecurityContextHelper.requireCurrentUserId();
        KbDynamicAdvisory adv = new KbDynamicAdvisory();
        adv.setTargetType(req.getTargetType());
        adv.setCityName(req.getCityName());
        adv.setTargetName(req.getTargetName());
        adv.setAdvisoryType(req.getAdvisoryType());
        adv.setSeverity(req.getSeverity());
        adv.setScorePenalty(req.getScorePenalty());
        adv.setSummary(req.getSummary());
        adv.setSource("ADMIN");
        adv.setValidFrom(req.getValidFrom() != null && !req.getValidFrom().isBlank() ? LocalDate.parse(req.getValidFrom()) : LocalDate.now());
        adv.setValidUntil(req.getValidUntil() != null && !req.getValidUntil().isBlank() ? LocalDate.parse(req.getValidUntil()) : LocalDate.now().plusDays(90));
        adv.setEnabled(req.getEnabled() == null || req.getEnabled());
        return R.ok(intelligenceService.saveAdvisory(adv));
    }

    @DeleteMapping("/advisories/{id}")
    public R<Void> deleteAdvisory(@PathVariable("id") Long id) {
        SecurityContextHelper.requireCurrentUserId();
        intelligenceService.deleteAdvisory(id);
        return R.ok(null);
    }

    @Data
    public static class BatchCostProfileRequest {
        @NotEmpty(message = "城市预算列表不能为空")
        @Valid
        private List<CostProfileItem> profiles;
    }

    @Data
    public static class CostProfileItem {
        @NotBlank(message = "缺少城市名称")
        private String cityName;
        private BigDecimal hotelMin;
        private BigDecimal hotelMax;
        private BigDecimal foodDailyMin;
        private BigDecimal foodDailyMax;
        private BigDecimal ticketDailyMin;
        private BigDecimal ticketDailyMax;
        private BigDecimal localTransitDaily;
    }

    @Data
    public static class SaveAdvisoryRequest {
        private String targetType;
        @NotBlank(message = "缺少城市名称")
        private String cityName;
        @NotBlank(message = "缺少受影响对象名称")
        private String targetName;
        @NotBlank(message = "缺少预警类型")
        private String advisoryType;
        private String severity;
        private Integer scorePenalty;
        @NotBlank(message = "缺少预警摘要")
        private String summary;
        private String validFrom;
        private String validUntil;
        private Boolean enabled;
    }
}
