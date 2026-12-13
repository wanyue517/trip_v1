package com.qinglv.trip.planning.scoring.impl;

import com.qinglv.trip.planning.domain.entity.KbCityHub;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.scoring.ScoreDimension;
import com.qinglv.trip.planning.service.CityHubService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

/**
 * Pluggable scoring dimension evaluating door-to-door hub accessibility (urban transfer time & cost).
 * Penalizes cities whose available hubs are remote SUBURB stations/airports with expensive/long city transfers.
 */
@Component
@RequiredArgsConstructor
public class HubAccessDimension implements ScoreDimension {

    private final CityHubService cityHubService;

    @Override
    public String dimensionId() {
        return "HUB_ACCESS";
    }

    @Override
    public double weight() {
        return 0.25;
    }

    @Override
    public DimensionScore evaluate(CandidateContext candidate, TravelIntent intent) {
        List<KbCityHub> hubs = cityHubService.findEnabledHubs(candidate.cityName(), "RAIL");
        if (hubs.isEmpty()) {
            return new DimensionScore(78.0, "枢纽接驳信息待完善");
        }
        boolean budgetFocused = intent != null && intent.getBudgetMax() != null;
        KbCityHub best = hubs.stream()
                .min(Comparator.comparingDouble(h -> cityHubService.doorToDoorPenalty(h, budgetFocused)))
                .orElse(hubs.get(0));

        boolean hasMetro = best.getMetroLines() != null && !best.getMetroLines().isBlank();
        int accessMin = hasMetro
                ? (best.getMetroMinutes() != null ? best.getMetroMinutes() : 30)
                : (best.getTaxiMinutes() != null ? best.getTaxiMinutes() : 40);
        double accessCost = hasMetro
                ? (best.getMetroCost() != null ? best.getMetroCost().doubleValue() : 6.0)
                : (best.getTaxiCost() != null ? best.getTaxiCost().doubleValue() : 50.0);

        double timeScore = Math.max(20.0, Math.min(100.0, 115.0 - accessMin * 1.1));
        double costScore = Math.max(20.0, Math.min(100.0, 108.0 - accessCost * 0.6));
        double finalScore = timeScore * 0.55 + costScore * 0.45;
        String reason = best.getHubName() + (hasMetro
                ? "地铁直达（约" + accessMin + "分）"
                : "需打车进城（约" + accessMin + "分/¥" + (int) accessCost + "）");
        return new DimensionScore(finalScore, reason);
    }
}
