package com.qinglv.trip.planning.scoring.impl;

import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.scoring.ScoreDimension;
import com.qinglv.trip.planning.service.DynamicIntelligenceService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;

/**
 * Pluggable scoring dimension that dynamically penalizes cities/POIs affected by active
 * renovations, temporary closures, extreme weather, or crowd alerts within the travel date window.
 */
@Component
@RequiredArgsConstructor
public class DynamicAdvisoryDimension implements ScoreDimension {

    private final DynamicIntelligenceService intelligenceService;

    @Override
    public String dimensionId() {
        return "DYNAMIC_ADVISORY";
    }

    @Override
    public double weight() {
        return 0.30;
    }

    @Override
    public DimensionScore evaluate(CandidateContext candidate, TravelIntent intent) {
        LocalDate refDate = LocalDate.now();
        if (intent != null && intent.getStartDate() != null && !intent.getStartDate().isBlank()) {
            try {
                refDate = LocalDate.parse(intent.getStartDate());
            } catch (Exception ignored) {
            }
        }
        List<KbDynamicAdvisory> active = intelligenceService.findActiveAdvisories(candidate.cityName(), refDate);
        if (active.isEmpty()) {
            return new DimensionScore(100.0, "近期无封控或改造预警");
        }
        int totalPenalty = active.stream()
                .mapToInt(a -> a.getScorePenalty() != null ? a.getScorePenalty() : 20)
                .sum();
        double score = Math.max(15.0, 100.0 - totalPenalty);
        String topReason = active.get(0).getTargetName() + "：" + active.get(0).getSummary();
        return new DimensionScore(score, topReason);
    }
}
