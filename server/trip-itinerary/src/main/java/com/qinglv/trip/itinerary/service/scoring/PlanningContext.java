package com.qinglv.trip.itinerary.service.scoring;

import java.time.LocalDate;
import java.util.Set;

/**
 * Runtime evaluation context for a specific day and optional time slot.
 */
public record PlanningContext(
        LocalDate localDate,
        String weatherBucket,     // CLEAR, RAIN, SNOW, EXTREME_HEAT, EXTREME_COLD
        String timeSlot,          // MORNING, LUNCH, AFTERNOON, EVENING, DINNER, NIGHT (nullable in Day-Level pass)
        String calendarBucket,    // WORKDAY, WEEKEND, NATIONAL_HOLIDAY
        String seasonBucket,      // SPRING, SUMMER, AUTUMN, WINTER
        Set<String> travelerTags  // FAMILY_KIDS, ELDERLY, PHOTO, BUDGET, etc.
) {
    public PlanningContext withTimeSlot(String slot) {
        return new PlanningContext(localDate, weatherBucket, slot, calendarBucket, seasonBucket, travelerTags);
    }
}
