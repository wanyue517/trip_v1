package com.qinglv.trip.itinerary.service.scoring;

import org.springframework.stereotype.Component;

import java.util.List;

@Component
public class TimeSlotDimensionEvaluator implements ContextDimensionEvaluator {
    @Override
    public String dimensionKey() {
        return "timeSlot";
    }

    @Override
    public boolean matches(PlanningContext context, List<String> expectedValues) {
        if (context == null || context.timeSlot() == null || expectedValues == null || expectedValues.isEmpty()) {
            return false;
        }
        return expectedValues.stream().anyMatch(v -> context.timeSlot().equalsIgnoreCase(v));
    }
}
