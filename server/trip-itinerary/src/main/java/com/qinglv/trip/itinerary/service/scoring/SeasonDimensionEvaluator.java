package com.qinglv.trip.itinerary.service.scoring;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class SeasonDimensionEvaluator implements ContextDimensionEvaluator {
    @Override
    public String dimensionKey() {
        return "season";
    }

    @Override
    public boolean matches(PlanningContext context, List<String> expectedValues) {
        if (context == null || context.seasonBucket() == null || expectedValues == null || expectedValues.isEmpty()) {
            return false;
        }
        return expectedValues.stream().anyMatch(v -> context.seasonBucket().equalsIgnoreCase(v));
    }
}
