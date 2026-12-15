package com.qinglv.trip.itinerary.service.scoring;

import java.util.List;

/**
 * Pluggable strategy interface for evaluating a single context dimension (weather, timeSlot, calendar, season, traveler...).
 * Adding a new dimension only requires registering a new @Component implementing this interface.
 */
public interface ContextDimensionEvaluator {
    String dimensionKey();

    boolean matches(PlanningContext context, List<String> expectedValues);
}
