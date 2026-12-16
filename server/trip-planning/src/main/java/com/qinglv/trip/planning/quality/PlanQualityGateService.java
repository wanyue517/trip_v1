package com.qinglv.trip.planning.quality;

import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.routing.TransportMode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Post-planning Automated Quality Gate (PlanQualityGate).
 * Inspects every generated PlanPayload against hard structural & domain invariants
 * before exposing candidates to the user.
 */
@Slf4j
@Service
public class PlanQualityGateService {

    public record AuditResult(boolean passed, List<String> violations) {
    }

    public List<PlanPayload> filterAndAudit(List<PlanPayload> candidates, TravelIntent intent) {
        if (candidates == null || candidates.isEmpty()) {
            return List.of();
        }
        List<PlanPayload> passed = new ArrayList<>();
        for (PlanPayload plan : candidates) {
            AuditResult audit = audit(plan, intent);
            if (audit.passed()) {
                passed.add(plan);
            } else {
                log.warn("PlanQualityGate filtered candidate [{}] ({}): {}",
                        plan.getStrategy(), plan.getRouteSummary(), String.join("; ", audit.violations()));
            }
        }
        // Never return empty if at least one candidate was produced; fall back to highest-scored candidate
        return passed.isEmpty() ? List.of(candidates.get(0)) : passed;
    }

    public AuditResult audit(PlanPayload plan, TravelIntent intent) {
        List<String> violations = new ArrayList<>();
        if (plan == null || plan.getNodes() == null || plan.getNodes().size() < 2) {
            return new AuditResult(false, List.of("INSUFFICIENT_NODES"));
        }

        String origin = intent != null ? intent.getOrigin() : null;
        boolean roundTrip = intent != null && "ROUND_TRIP".equalsIgnoreCase(intent.getReturnMode());
        Set<String> preferred = normalizeModes(intent != null ? intent.getPreferredModes() : null);
        Set<String> forbidden = normalizeModes(intent != null ? intent.getForbiddenModes() : null);

        // 1. Origin must not duplicate as a DESTINATION node
        List<PlanNode> destNodes = plan.getNodes().stream()
                .filter(n -> !"ORIGIN".equalsIgnoreCase(n.getRole()) && !"RETURN".equalsIgnoreCase(n.getRole()))
                .toList();
        if (origin != null && destNodes.stream().anyMatch(n -> origin.equals(n.getName()))) {
            violations.add("ORIGIN_IN_DESTINATIONS");
        }

        // 2. Round-trip closure check
        if (roundTrip) {
            PlanNode first = plan.getNodes().get(0);
            PlanNode last = plan.getNodes().get(plan.getNodes().size() - 1);
            if (first.getName() != null && !first.getName().equals(last.getName())) {
                violations.add("ROUND_TRIP_NOT_CLOSED");
            }
        }

        // 3. No 0-night ghost destinations when totalDays > destNodes.size()
        int totalDays = plan.getTotalDays();
        if (totalDays > destNodes.size()) {
            long zeroNightDests = destNodes.stream()
                    .filter(n -> n.getStayNights() <= 0)
                    .count();
            if (zeroNightDests > 0) {
                violations.add("ZERO_NIGHT_GHOST_DESTINATION");
            }
        }

        // 4. Leg transport constraint, physical continuity & sanity checks
        if (plan.getLegs() != null) {
            String firstLegMode = plan.getLegs().isEmpty() ? null : TransportMode.fromCode(plan.getLegs().get(0).getMode()).code();
            for (int i = 0; i < plan.getLegs().size(); i++) {
                PlanLeg leg = plan.getLegs().get(i);
                String mode = TransportMode.fromCode(leg.getMode()).code();
                if (!forbidden.isEmpty() && forbidden.contains(mode)) {
                    violations.add("FORBIDDEN_MODE_" + mode);
                }
                if (!preferred.isEmpty()) {
                    boolean allowed = preferred.contains(mode)
                            || (preferred.contains("DRIVE") && "FERRY".equals(mode))
                            || (preferred.contains("HSR") && "INTERCITY".equals(mode));
                    if (!allowed) {
                        violations.add("VIOLATED_PREFERRED_MODE_" + mode);
                    }
                }
                // Hard topological invariant: personal DRIVE cannot appear on a middle leg if trip did not start with DRIVE
                if (i > 0 && "DRIVE".equals(mode) && !"DRIVE".equals(firstLegMode)) {
                    String prevMode = TransportMode.fromCode(plan.getLegs().get(i - 1).getMode()).code();
                    if (!"FERRY".equals(prevMode)) {
                        violations.add("DRIVE_ON_MIDDLE_LEG");
                    }
                }
                if (leg.getDurationMinutes() != null && leg.getDurationMinutes() <= 0) {
                    violations.add("NON_POSITIVE_DURATION");
                }
            }
        }

        return new AuditResult(violations.isEmpty(), violations);
    }

    private Set<String> normalizeModes(List<String> modes) {
        if (modes == null || modes.isEmpty()) return Set.of();
        Set<String> out = new LinkedHashSet<>();
        for (String m : modes) {
            if (m != null && !m.isBlank()) {
                out.add(TransportMode.fromCode(m).code());
            }
        }
        return out;
    }
}
