package com.qinglv.trip.itinerary.service.scoring;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class CalendarDimensionEvaluator implements ContextDimensionEvaluator {
    @Override
    public String dimensionKey() {
        return "calendar";
    }

    @Override
    public boolean matches(PlanningContext context, List<String> expectedValues) {
        if (context == null || context.calendarBucket() == null || expectedValues == null || expectedValues.isEmpty()) {
            return false;
        }
        return expectedValues.stream().anyMatch(v -> context.calendarBucket().equalsIgnoreCase(v));
    }
}
