package com.qinglv.trip.planning.scoring.impl;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.scoring.ScoreDimension;
import org.springframework.stereotype.Component;

import java.time.Month;

@Component
public class SeasonFitDimension implements ScoreDimension {

    @Override
    public String dimensionId() {
        return "SEASON_FIT";
    }

    @Override
    public double weight() {
        return 0.35;
    }

    @Override
    public DimensionScore evaluate(CandidateContext candidate, TravelIntent intent) {
        Month month = candidate.travelMonth();
        if (month == null) {
            return new DimensionScore(80.0, null);
        }
        int m = month.getValue();
        boolean isWinter = (m == 12 || m == 1 || m == 2);
        boolean isSummer = (m == 6 || m == 7 || m == 8);
        if (isWinter && candidate.latitude() < 26.0) {
            return new DimensionScore(95.0, "冬季温暖宜人");
        }
        if (isWinter && candidate.latitude() > 43.0) {
            return new DimensionScore(92.0, "冬季冰雪体验佳");
        }
        if (isSummer && candidate.latitude() > 36.0) {
            return new DimensionScore(90.0, "夏季相对凉爽");
        }
        return new DimensionScore(82.0, null);
    }
}
