package com.qinglv.trip.planning.scoring;

import com.qinglv.trip.planning.domain.model.TravelIntent;

import java.time.Month;
import java.util.List;

/**
 * Pluggable scoring dimension for dynamic recommendation ranking.
 * New scoring dimensions can be added as Spring @Component beans without modifying existing code.
 */
public interface ScoreDimension {

    String dimensionId();

    double weight();

    DimensionScore evaluate(CandidateContext candidate, TravelIntent intent);

    record CandidateContext(
            String cityName,
            String province,
            double latitude,
            double longitude,
            double originLat,
            double originLon,
            Month travelMonth,
            String crowdLevel,
            List<String> tags
    ) {
    }

    record DimensionScore(double score, String reason) {
    }
}
