package com.qinglv.trip.planning.strategy;

/**
 * Extensible intent mode registry.
 * Adding a new capability only requires adding an enum value and a corresponding @Component IntentModeStrategy.
 */
public enum IntentMode {
    DISCOVER_DESTINATION,
    PLAN_OR_REFINE,
    INSIST_PLAN,
    TRAVEL_QA,
    CASUAL_CHAT,
    UNSUPPORTED
}
