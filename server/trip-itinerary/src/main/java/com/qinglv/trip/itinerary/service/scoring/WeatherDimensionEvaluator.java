package com.qinglv.trip.itinerary.service.scoring;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class WeatherDimensionEvaluator implements ContextDimensionEvaluator {
    @Override
    public String dimensionKey() {
        return "weather";
    }

    @Override
    public boolean matches(PlanningContext context, List<String> expectedValues) {
        if (context == null || context.weatherBucket() == null || expectedValues == null || expectedValues.isEmpty()) {
            return false;
        }
        return expectedValues.stream().anyMatch(v -> context.weatherBucket().equalsIgnoreCase(v));
    }
}
