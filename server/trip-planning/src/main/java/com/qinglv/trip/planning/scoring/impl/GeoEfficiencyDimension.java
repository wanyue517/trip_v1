package com.qinglv.trip.planning.scoring.impl;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.scoring.ScoreDimension;
import org.springframework.stereotype.Component;

@Component
public class GeoEfficiencyDimension implements ScoreDimension {

    @Override
    public String dimensionId() {
        return "GEO_EFFICIENCY";
    }

    @Override
    public double weight() {
        return 0.40;
    }

    @Override
    public DimensionScore evaluate(CandidateContext candidate, TravelIntent intent) {
        double km = haversineKm(candidate.originLat(), candidate.originLon(), candidate.latitude(), candidate.longitude());
        int days = intent.getDays() != null ? intent.getDays() : 4;
        if (days <= 2 && km > 1200) {
            return new DimensionScore(45.0, "短途往返耗时偏长");
        }
        if (km <= 800) {
            return new DimensionScore(94.0, "高铁直达顺路");
        }
        return new DimensionScore(80.0, null);
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
