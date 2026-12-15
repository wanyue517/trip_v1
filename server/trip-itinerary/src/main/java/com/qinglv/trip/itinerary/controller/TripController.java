package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.dto.AddTripHotelRequest;
import com.qinglv.trip.itinerary.dto.AddTripStopRequest;
import com.qinglv.trip.itinerary.dto.CreateTripRequest;
import com.qinglv.trip.itinerary.dto.ReorderStopsRequest;
import com.qinglv.trip.itinerary.dto.UpdateExecutionRequest;
import com.qinglv.trip.itinerary.dto.UpdateTripRequest;
import com.qinglv.trip.itinerary.service.TripExecutionService;
import com.qinglv.trip.itinerary.service.TripHotelService;
import com.qinglv.trip.itinerary.service.TripService;
import com.qinglv.trip.itinerary.vo.TripCityHotelVO;
import com.qinglv.trip.itinerary.vo.TripConflictVO;
import com.qinglv.trip.itinerary.vo.TripDetailVO;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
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
    private final TripExecutionService tripExecutionService;
    private final TripHotelService tripHotelService;

    @GetMapping("/conflict-check")
    public R<TripConflictVO> checkConflict(
            @RequestParam(value = "startDate", required = false) String startDate,
            @RequestParam(value = "endDate", required = false) String endDate,
            @RequestParam(value = "excludeTripId", required = false) Long excludeTripId) {
        return R.ok(tripExecutionService.checkConflict(
                SecurityContextHelper.requireCurrentUserId(), startDate, endDate, excludeTripId));
    }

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

    // MARK: - Persistent Travel Execution Lifecycle

    @PostMapping("/{id}/start")
    public R<TripDetailVO> startTrip(
            @PathVariable("id") Long tripId,
            @RequestParam(value = "replaceActive", defaultValue = "false") boolean replaceActive) {
        return R.ok(tripExecutionService.startTrip(
                SecurityContextHelper.requireCurrentUserId(), tripId, replaceActive));
    }

    @PostMapping("/{id}/pause")
    public R<TripDetailVO> pauseTrip(@PathVariable("id") Long tripId) {
        return R.ok(tripExecutionService.pauseTrip(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PostMapping("/{id}/finish")
    public R<TripDetailVO> finishTrip(@PathVariable("id") Long tripId) {
        return R.ok(tripExecutionService.finishTrip(SecurityContextHelper.requireCurrentUserId(), tripId));
    }

    @PatchMapping("/{id}/execution")
    public R<TripDetailVO> updateExecution(@PathVariable("id") Long tripId,
                                           @RequestBody UpdateExecutionRequest request) {
        return R.ok(tripExecutionService.updateExecution(
                SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    // MARK: - Free Itinerary Stop Editing

    @PutMapping("/{id}/stops/reorder")
    public R<TripDetailVO> reorderStops(@PathVariable("id") Long tripId,
                                        @Valid @RequestBody ReorderStopsRequest request) {
        return R.ok(tripExecutionService.reorderStops(
                SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @PostMapping("/{id}/stops")
    public R<TripDetailVO> addStop(@PathVariable("id") Long tripId,
                                   @Valid @RequestBody AddTripStopRequest request) {
        return R.ok(tripExecutionService.addStop(
                SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @DeleteMapping("/{id}/stops/{nodeKey}")
    public R<TripDetailVO> removeStop(@PathVariable("id") Long tripId,
                                      @PathVariable("nodeKey") String nodeKey) {
        return R.ok(tripExecutionService.removeStop(
                SecurityContextHelper.requireCurrentUserId(), tripId, nodeKey));
    }

    // MARK: - Multi-Hotel Memory per City

    @GetMapping("/{id}/hotels")
    public R<List<TripCityHotelVO>> listHotels(
            @PathVariable("id") Long tripId,
            @RequestParam(value = "cityName", required = false) String cityName) {
        return R.ok(tripHotelService.listHotelsForTrip(
                SecurityContextHelper.requireCurrentUserId(), tripId, cityName));
    }

    @PostMapping("/{id}/hotels")
    public R<TripCityHotelVO> addHotel(@PathVariable("id") Long tripId,
                                       @Valid @RequestBody AddTripHotelRequest request) {
        return R.ok(tripHotelService.addHotel(
                SecurityContextHelper.requireCurrentUserId(), tripId, request));
    }

    @PostMapping("/{id}/hotels/{hotelId}/use")
    public R<TripCityHotelVO> markHotelUsed(@PathVariable("id") Long tripId,
                                            @PathVariable("hotelId") Long hotelId) {
        return R.ok(tripHotelService.markHotelUsed(
                SecurityContextHelper.requireCurrentUserId(), tripId, hotelId));
    }

    @DeleteMapping("/{id}/hotels/{hotelId}")
    public R<Void> deleteHotel(@PathVariable("id") Long tripId,
                               @PathVariable("hotelId") Long hotelId) {
        tripHotelService.deleteHotel(SecurityContextHelper.requireCurrentUserId(), tripId, hotelId);
        return R.ok(null);
    }
}
