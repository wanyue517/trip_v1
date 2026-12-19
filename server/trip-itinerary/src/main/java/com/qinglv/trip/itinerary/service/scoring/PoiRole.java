package com.qinglv.trip.itinerary.service.scoring;

/**
 * Scheduling role derived from POI type, duration, time-slot affinity, and user intent.
 * Controls whether a POI drives spatial clustering (CORE) or attaches along a day's corridor.
 */
public enum PoiRole {
    /** Primary sightseeing anchor that drives multi-day spatial clustering. */
    CORE,
    /** Sunset / night-view / night-market anchor bound to evening or night slots. */
    EVENING_NIGHT,
    /** Lunch / daytime snack food landmark attached along the day's corridor. */
    FOOD_LUNCH,
    /** Dinner / supper / night-food landmark attached along the day's corridor. */
    FOOD_DINNER,
    /** Short, low-gravity photo/check-in spot attached only when en route unless promoted. */
    SATELLITE_CHECKIN
}
