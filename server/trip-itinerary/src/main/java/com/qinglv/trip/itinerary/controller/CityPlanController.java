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

    @PutMapping("/cities/{nodeKey}/hotel")
    public R<CityGuideVO> setCustomHotel(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey,
            @RequestBody SetHotelRequest request) {
        return R.ok(cityPlanService.setCustomHotel(
                SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey,
                request.getHotelName(), request.getLatitude(), request.getLongitude()));
    }

    @PutMapping("/cities/{nodeKey}/start-point")
    public R<CityGuideVO> setStartPoint(
            @PathVariable("tripId") Long tripId,
            @PathVariable("nodeKey") String nodeKey,
            @RequestBody SetStartPointRequest request) {
        return R.ok(cityPlanService.setStartPoint(
                SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey,
                request.getName(), request.getLatitude(), request.getLongitude()));
    }

    @PostMapping("/days/{dayPlanId}/optimize-selection")
    public R<CityGuideVO> optimizeDaySelection(
            @PathVariable("tripId") Long tripId,
            @PathVariable("dayPlanId") Long dayPlanId,
            @RequestBody OptimizeDaySelectionRequest request) {
        return R.ok(cityPlanService.optimizeDaySelection(
                SecurityContextHelper.requireCurrentUserId(), tripId, dayPlanId,
                request.getSpots(),
                request.getReplanFutureDays() == null || request.getReplanFutureDays()));
    }

    @PostMapping("/items/{itemId}/swap")
    public R<PlanItemVO> swapPlanItem(
            @PathVariable("tripId") Long tripId,
            @PathVariable("itemId") Long itemId,
            @RequestBody SwapItemRequest request) {
        return R.ok(cityPlanService.swapPlanItem(
                SecurityContextHelper.requireCurrentUserId(), tripId, itemId,
                request.getNewTitle(), request.getNewType(), request.getNotes(),
                request.getLatitude(), request.getLongitude(),
                Boolean.TRUE.equals(request.getRainyIndoor())));
    }

    @PostMapping("/items/{itemId}/postpone")
    public R<CityGuideVO> postponePlanItem(
            @PathVariable("tripId") Long tripId,
            @PathVariable("itemId") Long itemId) {
        return R.ok(cityPlanService.postponePlanItem(
                SecurityContextHelper.requireCurrentUserId(), tripId, itemId));
    }

    @PatchMapping("/items/{itemId}/status")
    public R<CityGuideVO> updatePlanItemStatus(
            @PathVariable("tripId") Long tripId,
            @PathVariable("itemId") Long itemId,
            @RequestBody UpdateItemStatusRequest request) {
        return R.ok(cityPlanService.updatePlanItemStatus(
                SecurityContextHelper.requireCurrentUserId(),
                tripId,
                itemId,
                request.getStatus(),
                request.getVisitSource()));
    }

    @PatchMapping("/legs/{legKey}/booking")
    public R<Void> updateLegBooking(
            @PathVariable("tripId") Long tripId,
            @PathVariable("legKey") String legKey,
            @RequestBody UpdateBookingRequest request) {
        cityPlanService.updateLegBooking(
                SecurityContextHelper.requireCurrentUserId(), tripId, legKey,
                request.getCarrierNo(), request.getActualPrice(), request.getDepartureTime(), request.getArrivalTime());
        return R.ok(null);
    }

    @lombok.Data
    public static class SetHotelRequest {
        private String hotelName;
        private Double latitude;
        private Double longitude;
    }

    @lombok.Data
    public static class SwapItemRequest {
        private String newTitle;
        private String newType;
        private String notes;
        private Double latitude;
        private Double longitude;
        private Boolean rainyIndoor;
    }

    @lombok.Data
    public static class UpdateBookingRequest {
        private String carrierNo;
        private java.math.BigDecimal actualPrice;
        private String departureTime;
        private String arrivalTime;
    }

    @lombok.Data
    public static class UpdateItemStatusRequest {
        private String status;      // PENDING, VISITED, SKIPPED, POSTPONED
        private String visitSource; // MANUAL, AUTO_GEOFENCE, MOMENT, CHECKIN
    }

    @lombok.Data
    public static class SetStartPointRequest {
        private String name;
        private Double latitude;
        private Double longitude;
    }

    @lombok.Data
    public static class OptimizeDaySelectionRequest {
        private java.util.List<SelectedSpotInput> spots;
        private Boolean replanFutureDays;
    }

    @lombok.Data
    public static class SelectedSpotInput {
        private String title;
        private String type;
        private String poiType;
        private Integer durationMin;
        private String notes;
        private String ticketInfo;
        private String openHoursStatus;
        private String bestTimeSlot;
        private Double latitude;
        private Double longitude;
    }
}
