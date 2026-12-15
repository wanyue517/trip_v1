package com.qinglv.trip.planning.strategy;

/**
 * Structured output from AiIntentClassifier describing which strategy mode to execute.
 */
public record IntentClassification(
        IntentMode mode,
        boolean resetPreviousDestinations,
        String regionOrTheme,
        double confidence
) {
    public static IntentClassification of(IntentMode mode) {
        return new IntentClassification(mode, false, null, 1.0);
    }
}
