package com.qinglv.trip.planning.quality;

import com.qinglv.trip.common.security.SecurityContextHelper;
import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Unified 5-Dimension Internal Route Recommendation Scorer (0-100):
 * 1) Intent Fidelity (30 pts): respects direct user intent & budget bounds
 * 2) Theme Synergy (25 pts): tag overlap (kb_city_tag_rel) between destination and added neighbor/corridor cities
 * 3) Pace & Comfort (20 pts): stay nights per visited city
 * 4) Value & Time Competitiveness (15 pts): relative cost & door-to-door time inside the candidate pool
 * 5) User Transport Affinity & Advisories (10 pts): learns historical self-drive affinity
 *    (DRIVE kept as lower-priority option by default, automatically boosted for frequent self-drivers).
 * Note: Scores are strictly for internal ranking and are NEVER leaked into UI copy.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class RouteRecommendationScorer {

    private final JdbcTemplate jdbcTemplate;

    public List<PlanPayload> scoreAndRank(List<PlanPayload> candidates, TravelIntent intent) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        double driveAffinity = computeHistoricalDriveAffinity(intent);
        Set<String> primaryDestCities = new HashSet<>(intent != null && intent.getMustVisit() != null
                ? intent.getMustVisit() : List.of());
        Map<String, Set<String>> cityTagCache = loadCityTagsForCandidates(candidates, primaryDestCities);

        int minMinutes = candidates.stream()
                .mapToInt(PlanPayload::getTotalTravelMinutes)
                .filter(m -> m > 0)
                .min().orElse(180);
        double minBudget = candidates.stream()
                .filter(p -> p.getBudget() != null && p.getBudget().getTotalMin() != null)
                .mapToDouble(p -> p.getBudget().getTotalMin().doubleValue())
                .filter(v -> v > 0)
                .min().orElse(1000.0);

        for (PlanPayload plan : candidates) {
            double score = computeScore(plan, intent, primaryDestCities, cityTagCache, minMinutes, minBudget, driveAffinity);
            plan.setScore(Math.round(score * 10.0) / 10.0);
        }

        candidates.sort(Comparator.comparingDouble(PlanPayload::getScore).reversed());
        return candidates;
    }

    private double computeScore(PlanPayload plan,
                                TravelIntent intent,
                                Set<String> primaryDests,
                                Map<String, Set<String>> cityTags,
                                int minMinutes,
                                double minBudget,
                                double driveAffinity) {
        List<PlanNode> visits = plan.getNodes() == null ? List.of() : plan.getNodes().stream()
                .filter(n -> "VISIT".equals(n.getRole())).toList();
        int extraCities = Math.max(0, visits.size() - primaryDests.size());

        // 1. Intent Fidelity (30 pts)
        double intentPts = switch (extraCities) {
            case 0 -> 29.0;
            case 1 -> 25.0;
            case 2 -> 21.5;
            default -> 18.0;
        };
        if (intent != null && intent.getBudgetMax() != null
                && plan.getBudget() != null && plan.getBudget().getTotalMax() != null) {
            int travelers = intent.getTravelers() != null && intent.getTravelers() > 0 ? intent.getTravelers() : 1;
            java.math.BigDecimal effectiveBudget = ("TOTAL".equalsIgnoreCase(intent.getBudgetScope()) || travelers == 1)
                    ? intent.getBudgetMax()
                    : intent.getBudgetMax().multiply(java.math.BigDecimal.valueOf(travelers));
            if (plan.getBudget().getTotalMax().compareTo(effectiveBudget) <= 0) {
                intentPts = Math.min(30.0, intentPts + 2.5);
            }
        }

        // 2. Theme Synergy (25 pts) via kb_city_tag_rel overlap
        double themePts = 23.0;
        if (extraCities > 0 && !primaryDests.isEmpty()) {
            Set<String> baseTags = new HashSet<>();
            for (String d : primaryDests) {
                baseTags.addAll(cityTags.getOrDefault(d, Set.of()));
            }
            double totalSim = 0.0;
            int addedCount = 0;
            for (PlanNode v : visits) {
                String cName = v.getParentCityName() != null ? v.getParentCityName() : v.getName();
                if (!primaryDests.contains(cName)) {
                    Set<String> addedTags = cityTags.getOrDefault(cName, Set.of());
                    totalSim += jaccard(baseTags, addedTags);
                    addedCount++;
                }
            }
            double avgSim = addedCount > 0 ? totalSim / addedCount : 0.3;
            // Same-theme neighbor (e.g. 威海 + 烟台/青岛) -> ~24-25 pts; cross-theme corridor (威海 + 洛阳) -> ~16-18 pts
            themePts = 15.0 + Math.min(1.0, avgSim * 2.2) * 10.0;
        }

        // 3. Pace & Comfort (20 pts)
        int days = Math.max(1, plan.getTotalDays());
        double daysPerCity = visits.isEmpty() ? days : (double) days / visits.size();
        double pacePts = daysPerCity >= 2.0 ? 20.0
                : (daysPerCity >= 1.5 ? 18.0 : (daysPerCity >= 1.1 ? 14.0 : 9.0));

        // 4. Value & Time Competitiveness (15 pts)
        double timeRatio = plan.getTotalTravelMinutes() > 0 ? (double) minMinutes / plan.getTotalTravelMinutes() : 0.7;
        double budgetVal = (plan.getBudget() != null && plan.getBudget().getTotalMin() != null)
                ? plan.getBudget().getTotalMin().doubleValue() : minBudget;
        double budgetRatio = budgetVal > 0 ? Math.min(1.0, minBudget / budgetVal) : 0.7;
        double valueTimePts = Math.min(15.0, (timeRatio * 7.5 + budgetRatio * 7.5));

        // 5. Dynamic Advisories & User Self-Drive Affinity (10 pts + affinity delta)
        double baseDynamic = 10.0;
        int warningCount = plan.getWarnings() == null ? 0 : plan.getWarnings().size();
        baseDynamic -= Math.min(8.0, warningCount * 2.5);

        boolean isPureDrive = plan.getLegs() != null && !plan.getLegs().isEmpty()
                && plan.getLegs().stream().allMatch(l -> "DRIVE".equalsIgnoreCase(l.getMode()));
        boolean userExplicitDrive = intent != null && intent.getPreferredModes() != null
                && intent.getPreferredModes().contains("DRIVE");
        if (isPureDrive && !userExplicitDrive) {
            // Lower priority by default (-6 pts for non-drivers), smoothly boosted up to +5 pts for frequent self-drivers
            baseDynamic += (-6.0 + driveAffinity * 11.0);
        }

        return Math.max(40.0, Math.min(99.5, intentPts + themePts + pacePts + valueTimePts + baseDynamic));
    }

    /**
     * Reads per-user self-drive affinity [0.0 .. 1.0] strictly isolated by user_id from user_preference.
     * Never bleeds preferences across different users.
     */
    private double computeHistoricalDriveAffinity(TravelIntent intent) {
        if (intent != null && intent.getPreferredModes() != null && intent.getPreferredModes().contains("DRIVE")) {
            return 1.0;
        }
        Long userId = SecurityContextHelper.currentUserIdOrNull();
        if (userId == null) {
            return 0.15;
        }
        try {
            Double affinity = jdbcTemplate.queryForObject(
                    "SELECT drive_affinity FROM user_preference WHERE user_id = ?",
                    Double.class, userId);
            if (affinity != null) {
                return Math.min(1.0, Math.max(0.0, affinity));
            }
        } catch (Exception ex) {
            log.debug("Per-user drive_affinity lookup skipped for user {}: {}", userId, ex.getMessage());
        }
        return 0.15;
    }

    private Map<String, Set<String>> loadCityTagsForCandidates(List<PlanPayload> candidates, Set<String> primaryDests) {
        Set<String> cities = new HashSet<>(primaryDests);
        for (PlanPayload p : candidates) {
            if (p.getNodes() == null) continue;
            for (PlanNode n : p.getNodes()) {
                if ("VISIT".equals(n.getRole())) {
                    cities.add(n.getParentCityName() != null ? n.getParentCityName() : n.getName());
                }
            }
        }
        Map<String, Set<String>> map = new HashMap<>();
        if (cities.isEmpty()) return map;
        try {
            List<Map<String, Object>> rows = jdbcTemplate.queryForList("""
                    SELECT c.city_name, t.tag_code
                    FROM kb_city_profile c
                    JOIN kb_city_tag_rel r ON r.city_id = c.id
                    JOIN kb_tag_dict t ON t.id = r.tag_id
                    WHERE c.enabled = 1 AND t.enabled = 1
                    """);
            for (Map<String, Object> r : rows) {
                String cn = String.valueOf(r.get("city_name"));
                if (cities.contains(cn)) {
                    map.computeIfAbsent(cn, k -> new HashSet<>()).add(String.valueOf(r.get("tag_code")));
                }
            }
        } catch (Exception ex) {
            log.debug("Theme synergy tag lookup skipped: {}", ex.getMessage());
        }
        return map;
    }

    private double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) return 0.25;
        int inter = 0;
        for (String x : a) {
            if (b.contains(x)) inter++;
        }
        int union = a.size() + b.size() - inter;
        return union == 0 ? 0.0 : (double) inter / union;
    }
}
