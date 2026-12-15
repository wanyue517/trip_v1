package com.qinglv.trip.planning.routing;

import com.qinglv.trip.infrastructure.model.TransportOption;
import com.qinglv.trip.planning.service.CityHubService;

import java.math.BigDecimal;

/**
 * A single directed edge in the Multi-Modal City Graph representing one transport mode between two cities,
 * carrying door-to-door time, door-to-door effective cost (including hub access & overnight sleeper savings),
 * and passenger fatigue score.
 */
public record MultiModalEdge(
        int fromIndex,
        int toIndex,
        String fromCity,
        String toCity,
        String mode,                 // HSR, TRAIN, FLIGHT, DRIVE, BUS
        TransportOption option,
        CityHubService.ResolvedHub fromHub,
        CityHubService.ResolvedHub toHub,
        double distanceKm,
        int doorToDoorMinutes,
        double doorToDoorCost,       // Ticket + hub access cost (per person)
        double effectiveCost,        // doorToDoorCost - overnightSleeperHotelCredit
        double fatigueScore,         // Lower is more comfortable
        boolean overnightSleeper
) {
    public BigDecimal fareMin() {
        BigDecimal base = option.getPriceMin() != null ? option.getPriceMin() : BigDecimal.valueOf(150);
        BigDecimal adj = BigDecimal.valueOf(fromHub.fareAdjustment() + toHub.fareAdjustment());
        return base.add(adj).max(BigDecimal.valueOf(30));
    }

    public BigDecimal fareMax() {
        BigDecimal base = option.getPriceMax() != null ? option.getPriceMax() : BigDecimal.valueOf(260);
        BigDecimal adj = BigDecimal.valueOf(fromHub.fareAdjustment() + toHub.fareAdjustment());
        return base.add(adj).max(fareMin());
    }
}
