package com.qinglv.trip.planning.scoring;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class RecommendationScoringEngine {

    private final List<ScoreDimension> dimensions;

    public ScoredResult score(ScoreDimension.CandidateContext candidate, TravelIntent intent) {
        double weightedSum = 0.0;
        double totalWeight = 0.0;
        List<String> reasons = new ArrayList<>();

        for (ScoreDimension dim : dimensions) {
            ScoreDimension.DimensionScore ds = dim.evaluate(candidate, intent);
            weightedSum += ds.score() * dim.weight();
            totalWeight += dim.weight();
            if (ds.reason() != null && !ds.reason().isBlank()) {
                reasons.add(ds.reason());
            }
        }
        double finalScore = totalWeight > 0 ? weightedSum / totalWeight : 75.0;
        return new ScoredResult(Math.round(finalScore * 10.0) / 10.0, reasons);
    }

    public record ScoredResult(double totalScore, List<String> highlights) {
    }
}
