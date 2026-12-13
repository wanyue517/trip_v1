package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.dto.CreateTripRequest;
import com.qinglv.trip.itinerary.dto.UpdateTripRequest;
import com.qinglv.trip.itinerary.service.TripService;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/v1/trips")
@RequiredArgsConstructor
public class TripController {

    private final TripService tripService;

    @PostMapping
    public R<TripDetailVO> createTrip(
            @Valid @RequestBody CreateTripRequest request,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey) {
        return R.ok(tripService.createTripFromPlan(
                SecurityContextHelper.requireCurrentUserId(), request, idempotencyKey));
    }

    @GetMapping
    public R<List<TripDetailVO>> listTrips(@RequestParam(value = "state", required = false) String state) {
        return R.ok(tripService.listTrips(SecurityContextHelper.requireCurrentUserId(), state));
    }

    @GetMapping("/{id}")
    public R<TripDetailVO> getTrip(@PathVariable("id") Long tripId) {
        return R.ok(tripService.getTripDetail(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PatchMapping("/{id}")
    public R<TripDetailVO> updateTrip(@PathVariable("id") Long tripId,
                                      @RequestBody UpdateTripRequest request) {
        return R.ok(tripService.updateTrip(SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @DeleteMapping("/{id}")
    public R<Void> deleteTrip(@PathVariable("id") Long tripId) {
        tripService.deleteTrip(SecurityContextHelper.requireCurrentUserId(), tripId);
        return R.ok(null);
    }
}
