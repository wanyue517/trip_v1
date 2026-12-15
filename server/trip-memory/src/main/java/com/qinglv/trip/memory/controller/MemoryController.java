package com.qinglv.trip.memory.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.memory.dto.AutoVisitRequest;
import com.qinglv.trip.memory.dto.CreateCheckinRequest;
import com.qinglv.trip.memory.dto.CreatePhotoRequest;
import com.qinglv.trip.memory.dto.ManualFootprintRequest;
import com.qinglv.trip.memory.service.MemoryService;
import com.qinglv.trip.memory.vo.CheckinRecordVO;
import com.qinglv.trip.memory.vo.FootprintSummaryVO;
import com.qinglv.trip.memory.vo.TravelPhotoVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class MemoryController {

    private final MemoryService memoryService;

    @PostMapping("/trips/{tripId}/checkins")
    public R<CheckinRecordVO> createCheckin(
            @PathVariable("tripId") Long tripId,
            @Valid @RequestBody CreateCheckinRequest request) {
        return R.ok(memoryService.createCheckin(
                SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @GetMapping("/trips/{tripId}/checkins")
    public R<List<CheckinRecordVO>> listTripCheckins(@PathVariable("tripId") Long tripId) {
        return R.ok(memoryService.listTripCheckins(
                SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PatchMapping("/checkins/{id}/confirm")
    public R<CheckinRecordVO> confirmCheckin(@PathVariable("id") Long checkinId) {
        return R.ok(memoryService.confirmCheckin(
                SecurityContextHelper.requireCurrentUserId(), checkinId));
    }

    @PatchMapping("/checkins/{id}/revoke")
    public R<CheckinRecordVO> revokeCheckin(@PathVariable("id") Long checkinId) {
        return R.ok(memoryService.revokeCheckin(
                SecurityContextHelper.requireCurrentUserId(), checkinId));
    }

    @PostMapping("/trips/{tripId}/photos")
    public R<TravelPhotoVO> addPhoto(
            @PathVariable("tripId") Long tripId,
            @Valid @RequestBody CreatePhotoRequest request) {
        return R.ok(memoryService.addPhoto(
                SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @GetMapping("/trips/{tripId}/photos")
    public R<List<TravelPhotoVO>> listTripPhotos(@PathVariable("tripId") Long tripId) {
        return R.ok(memoryService.listTripPhotos(
                SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PostMapping("/memories/auto-visits")
    public R<CheckinRecordVO> recordAutoVisit(@RequestBody AutoVisitRequest request) {
        return R.ok(memoryService.recordAutoVisit(
                SecurityContextHelper.requireCurrentUserId(), request));
    }

    @PostMapping("/memories/corrections/add")
    public R<CheckinRecordVO> addManualFootprint(@Valid @RequestBody ManualFootprintRequest request) {
        return R.ok(memoryService.addManualFootprint(
                SecurityContextHelper.requireCurrentUserId(), request));
    }

    @PatchMapping("/memories/checkins/{id}/dismiss")
    public R<CheckinRecordVO> dismissCheckin(@PathVariable("id") Long checkinId) {
        return R.ok(memoryService.revokeCheckin(
                SecurityContextHelper.requireCurrentUserId(), checkinId));
    }

    @GetMapping("/footprints")
    public R<FootprintSummaryVO> getFootprints() {
        return R.ok(memoryService.getFootprints(SecurityContextHelper.requireCurrentUserId()));
    }
}
