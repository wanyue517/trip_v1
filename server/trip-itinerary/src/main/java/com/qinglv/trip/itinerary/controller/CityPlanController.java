package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.dto.AddPlanItemRequest;
import com.qinglv.trip.itinerary.dto.GenerateCityPlanRequest;
import com.qinglv.trip.itinerary.dto.ReorderPlanItemsRequest;
import com.qinglv.trip.itinerary.service.CityPlanService;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.DayPlanVO;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/trips/{tripId}")
@RequiredArgsConstructor
public class CityPlanController {

    private final CityPlanService cityPlanService;

    @GetMapping("/cities/{nodeKey}/guide")
    public R<CityGuideVO> getCityGuide(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey) {
        return R.ok(cityPlanService.getCityGuide(
                SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey));
    }

    @PostMapping("/cities/generate")
    public R<CityGuideVO> generateCityGuide(
            @PathVariable("tripId") Long tripId,
            @Valid @RequestBody GenerateCityPlanRequest request) {
        return R.ok(cityPlanService.generateCityGuide(
                SecurityContextHelper.requireCurrentUserId(), tripId, request.getNodeKey(), request.getPace()));
    }

    @PostMapping("/days/{dayPlanId}/items")
    public R<PlanItemVO> addPlanItem(
            @PathVariable("tripId") Long tripId,
            @PathVariable("dayPlanId") Long dayPlanId,
            @Valid @RequestBody AddPlanItemRequest request) {
        return R.ok(cityPlanService.addPlanItem(
                SecurityContextHelper.requireCurrentUserId(), tripId, dayPlanId, request));
    }

    @DeleteMapping("/items/{itemId}")
    public R<Void> deletePlanItem(
            @PathVariable("tripId") Long tripId,
            @PathVariable("itemId") Long itemId) {
        cityPlanService.deletePlanItem(SecurityContextHelper.requireCurrentUserId(), tripId, itemId);
        return R.ok(null);
    }

    @PatchMapping("/items/{itemId}/lock")
    public R<PlanItemVO> toggleLock(
            @PathVariable("tripId") Long tripId,
            @PathVariable("itemId") Long itemId) {
        return R.ok(cityPlanService.toggleLock(SecurityContextHelper.requireCurrentUserId(), tripId, itemId));
    }

    @PutMapping("/days/{dayPlanId}/items/reorder")
    public R<DayPlanVO> reorderItems(
            @PathVariable("tripId") Long tripId,
            @PathVariable("dayPlanId") Long dayPlanId,
            @Valid @RequestBody ReorderPlanItemsRequest request) {
        return R.ok(cityPlanService.reorderItems(
                SecurityContextHelper.requireCurrentUserId(), tripId, dayPlanId, request));
    }
}
