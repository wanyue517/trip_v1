package com.qinglv.trip.planning.routing;

import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Exact output of the Multi-Modal Graph Solver: both the optimal visiting sequence AND the optimal transport edge per leg.
 */
public record SolvedMultiModalRoute(
        String strategyCode,
        String strategyLabel,
        boolean budgetOptimized,
        List<String> orderedCities,      // Excluding origin/return: [C1, C2, ..., Ck]
        List<MultiModalEdge> legs,       // Exact per-leg chosen edges (size k if open-jaw, k+1 if round-trip)
        int totalDoorToDoorMinutes,
        double totalEffectiveCost,
        double totalFatigue,
        int sleeperNightsSaved
) {
    public String signature() {
        return legs.stream()
                .map(e -> e.fromCity() + "-" + e.mode() + "->" + e.toCity())
                .collect(Collectors.joining("|"));
    }

    public Set<String> distinctModes() {
        return legs.stream().map(MultiModalEdge::mode).collect(Collectors.toSet());
    }

    public boolean isMixedMode() {
        return distinctModes().size() >= 2;
    }

    public List<String> filterTags() {
        java.util.LinkedHashSet<String> tags = new java.util.LinkedHashSet<>();
        for (MultiModalEdge e : legs) {
            tags.add(e.mode());
            if (e.overnightSleeper()) {
                tags.add("OVERNIGHT_SLEEPER");
            }
        }
        if (isMixedMode()) {
            tags.add("MIXED_MODAL");
        }
        if (orderedCities.size() >= 2) {
            tags.add("MULTI_CITY");
        }
        if (budgetOptimized) {
            tags.add("ULTRA_BUDGET");
        }
        return List.copyOf(tags);
    }
}
