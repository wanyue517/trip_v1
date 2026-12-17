package com.qinglv.trip.itinerary.controller;

import com.qinglv.trip.common.api.R;
import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.itinerary.service.TripBookingImportService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * Optional one-stop batch import for user-booked tickets (12306/flight) and hotel orders.
 */
@RestController
@RequestMapping("/api/v1/trips/{tripId}/bookings")
@RequiredArgsConstructor
public class TripBookingImportController {

    private final TripBookingImportService bookingImportService;

    public record ParseBatchRequest(List<TripBookingImportService.BatchItemInput> items) {
    }

    public record ConfirmImportRequest(List<TripBookingImportService.ParsedBookingCard> cards) {
    }

    @PostMapping("/parse-batch")
    public R<Map<String, Object>> parseBatch(@PathVariable Long tripId, @RequestBody ParseBatchRequest request) {
        List<TripBookingImportService.BatchItemInput> items = request != null && request.items() != null
                ? request.items() : List.of();
        return R.ok(bookingImportService.parseBatch(SecurityContextHelper.requireCurrentUserId(), tripId, items));
    }

    @PostMapping("/confirm")
    public R<Map<String, Object>> confirmImport(@PathVariable Long tripId, @RequestBody ConfirmImportRequest request) {
        List<TripBookingImportService.ParsedBookingCard> cards = request != null && request.cards() != null
                ? request.cards() : List.of();
        return R.ok(bookingImportService.confirmImport(SecurityContextHelper.requireCurrentUserId(), tripId, cards));
    }
}
