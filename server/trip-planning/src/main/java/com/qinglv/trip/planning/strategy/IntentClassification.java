package com.qinglv.trip.planning.strategy;

/**
 * Structured 2D output from AiIntentClassifier:
 * - mode: execution stage / strategy (TRAVEL_QA, DISCOVER_DESTINATION, PLAN_OR_REFINE, INSIST_PLAN, CASUAL_CHAT, UNSUPPORTED)
 * - domain: exact knowledge domain when mode == TRAVEL_QA (null otherwise)
 * - hasPlanningCommitment: Commitment Gate flag indicating whether the user explicitly wants route discovery/planning
 */
public record IntentClassification(
        IntentMode mode,
        QueryDomain domain,
        boolean hasPlanningCommitment,
        boolean resetPreviousDestinations,
        String regionOrTheme,
        double confidence
) {
    public IntentClassification(IntentMode mode, boolean resetPreviousDestinations, String regionOrTheme, double confidence) {
        this(mode, null, mode == IntentMode.PLAN_OR_REFINE || mode == IntentMode.DISCOVER_DESTINATION || mode == IntentMode.INSIST_PLAN,
                resetPreviousDestinations, regionOrTheme, confidence);
    }

    public static IntentClassification of(IntentMode mode) {
        return new IntentClassification(mode, null,
                mode == IntentMode.PLAN_OR_REFINE || mode == IntentMode.DISCOVER_DESTINATION || mode == IntentMode.INSIST_PLAN,
                false, null, 1.0);
    }

    public static IntentClassification qa(QueryDomain domain, double confidence) {
        return new IntentClassification(IntentMode.TRAVEL_QA, domain != null ? domain : QueryDomain.GENERAL,
                false, false, null, confidence);
    }
}
