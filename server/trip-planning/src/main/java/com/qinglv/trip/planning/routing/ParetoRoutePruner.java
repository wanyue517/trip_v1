package com.qinglv.trip.planning.routing;

import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deduplicates solved routes by exact (city order + per-leg mode) signature and applies Pareto dominance pruning
 * so strictly inferior (slower + more expensive + more fatiguing) routes are eliminated.
 */
@Component
public class ParetoRoutePruner {

    public List<SolvedMultiModalRoute> pruneAndLabel(List<SolvedMultiModalRoute> rawRoutes, int maxResults) {
        if (rawRoutes == null || rawRoutes.isEmpty()) {
            return List.of();
        }
        // 1. Exact signature deduplication (preserve first/highest-priority objective)
        Map<String, SolvedMultiModalRoute> unique = new LinkedHashMap<>();
        for (SolvedMultiModalRoute r : rawRoutes) {
            unique.putIfAbsent(r.signature(), r);
        }
        List<SolvedMultiModalRoute> deduped = new ArrayList<>(unique.values());

        // 2. Pareto dominance pruning (keep route unless another route is strictly better/equal on time, cost, AND fatigue)
        List<SolvedMultiModalRoute> frontier = new ArrayList<>();
        for (SolvedMultiModalRoute candidate : deduped) {
            if ("SELF_DRIVE".equals(candidate.strategyCode())) {
                frontier.add(candidate); // Keep self-drive as a distinct travel modality
                continue;
            }
            boolean dominated = false;
            for (SolvedMultiModalRoute other : deduped) {
                if (other == candidate || "SELF_DRIVE".equals(other.strategyCode())) continue;
                boolean noWorse = other.totalDoorToDoorMinutes() <= candidate.totalDoorToDoorMinutes()
                        && other.totalEffectiveCost() <= candidate.totalEffectiveCost()
                        && other.totalFatigue() <= candidate.totalFatigue() + 0.15;
                boolean strictlyBetter = other.totalDoorToDoorMinutes() < candidate.totalDoorToDoorMinutes() - 10
                        || other.totalEffectiveCost() < candidate.totalEffectiveCost() - 30.0;
                if (noWorse && strictlyBetter) {
                    dominated = true;
                    break;
                }
            }
            if (!dominated) {
                frontier.add(candidate);
            }
        }
        if (frontier.isEmpty()) {
            frontier = deduped;
        }

        // 3. Relabel dynamically based on actual solved mode mix (concise 2-5 char labels)
        List<SolvedMultiModalRoute> labeled = new ArrayList<>();
        for (SolvedMultiModalRoute r : frontier) {
            String dynamicLabel = resolveDynamicLabel(r);
            labeled.add(new SolvedMultiModalRoute(
                    r.strategyCode(),
                    dynamicLabel,
                    r.budgetOptimized(),
                    r.orderedCities(),
                    r.legs(),
                    r.totalDoorToDoorMinutes(),
                    r.totalEffectiveCost(),
                    r.totalFatigue(),
                    r.sleeperNightsSaved()
            ));
            if (labeled.size() >= maxResults) {
                break;
            }
        }
        return labeled;
    }

    private String resolveDynamicLabel(SolvedMultiModalRoute r) {
        Set<String> modes = r.distinctModes();
        if ("SELF_DRIVE".equals(r.strategyCode())) {
            return "自由自驾";
        }
        if (modes.contains("FLIGHT") && (modes.contains("HSR") || modes.contains("TRAIN"))) {
            return "FASTEST".equals(r.strategyCode()) ? "飞铁极速" : "空铁混搭";
        }
        if (r.sleeperNightsSaved() > 0 && "CHEAPEST".equals(r.strategyCode())) {
            return "卧铺省钱";
        }
        if (modes.size() == 1 && modes.contains("FLIGHT")) {
            return "全程直飞";
        }
        if (modes.size() == 1 && modes.contains("HSR")) {
            return "COMFORT".equals(r.strategyCode()) ? "全程高铁" : r.strategyLabel();
        }
        return r.strategyLabel();
    }
}
