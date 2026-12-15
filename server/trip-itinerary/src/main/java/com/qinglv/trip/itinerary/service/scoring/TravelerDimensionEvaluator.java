package com.qinglv.trip.itinerary.service.scoring;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class TravelerDimensionEvaluator implements ContextDimensionEvaluator {
    @Override
    public String dimensionKey() {
        return "traveler";
    }

    @Override
    public boolean matches(PlanningContext context, List<String> expectedValues) {
        if (context == null || context.travelerTags() == null || context.travelerTags().isEmpty()
                || expectedValues == null || expectedValues.isEmpty()) {
            return false;
        }
        return expectedValues.stream().anyMatch(v ->
                context.travelerTags().stream().anyMatch(t -> t.equalsIgnoreCase(v)));
    }
}
