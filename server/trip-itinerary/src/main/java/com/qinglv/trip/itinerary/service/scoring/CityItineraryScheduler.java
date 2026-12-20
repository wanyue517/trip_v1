package com.qinglv.trip.itinerary.service.scoring;

import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Multi-day city itinerary scheduler:
 * 1. Role classification (CORE / EVENING_NIGHT / FOOD_LUNCH / FOOD_DINNER / SATELLITE_CHECKIN)
 * 2. Capacity- & duration-constrained spatial clustering (Balanced K-Medoids + Regret-2 + 2-Swap)
 *    with pinned-item anchoring and cluster-to-day optimal matching (closed rules, weather, hub convergence)
 * 3. Corridor-aware attachment of evening/night, lunch/dinner (slot-exclusive), and en-route check-ins
 * 4. Time-window-aware exact TSP for intra-day ordering.
 */
@Component
@RequiredArgsConstructor
public class CityItineraryScheduler {

    private final PoiContextScoringEngine scoringEngine;
    private final PoiRoleClassifier roleClassifier;

    public record DayWindow(
            int dayIndex,
            LocalDate localDate,
            int startMin,
            int latestEndMin,
            int spotQuota,
            boolean isFirstDay,
            boolean isLastDay,
            boolean hasEndHub,
            double endLat,
            double endLng,
            PlanningContext dayCtx
    ) {
        public int availableMinutes() {
            return Math.max(0, latestEndMin - startMin);
        }
    }

    public record ScheduledStop(
            KbCityGuideEntry kbEntry,
            PlanItem pinnedItem,
            PoiRole role,
            int startMin,
            int endMin,
            int durationMin,
            List<PlanItemVO.TagBadgeVO> badges,
            boolean locked
    ) {
    }

    public record DayScheduleResult(int dayIndex, List<ScheduledStop> stops) {
    }

    private static final class CandidateNode {
        final KbCityGuideEntry kbEntry;
        final PlanItem pinnedItem;
        final PoiRole role;
        final String poiType;
        final String preferredSlot;
        final int durationMin;
        final boolean validGeo;
        final double lat;
        final double lng;
        final double distFromAnchorKm;
        final boolean remoteDayTrip;
        final boolean strictlyNight;
        final boolean indoor;
        final PoiRoleClassifier.OpenWindow openWindow;
        final PoiRoleClassifier.GravityTier gravity;
        final int physicalIntensity;
        final Integer altitudeM;
        final boolean locked;
        final Integer pinnedClockMin;
        final double[] dayScores;
        final boolean[] blockedOnDay;
        final double globalScore;
        final double valueDensity;
        final boolean highlighted;

        CandidateNode(KbCityGuideEntry kbEntry, PlanItem pinnedItem, PoiRole role,
                      String poiType, String preferredSlot, int durationMin,
                      boolean validGeo, double lat, double lng, double distFromAnchorKm,
                      boolean remoteDayTrip, boolean strictlyNight, boolean indoor,
                      PoiRoleClassifier.OpenWindow openWindow, PoiRoleClassifier.GravityTier gravity,
                      int physicalIntensity, Integer altitudeM,
                      boolean locked, Integer pinnedClockMin, double[] dayScores, boolean[] blockedOnDay,
                      double globalScore, double valueDensity, boolean highlighted) {
            this.kbEntry = kbEntry;
            this.pinnedItem = pinnedItem;
            this.role = role;
            this.poiType = poiType;
            this.preferredSlot = preferredSlot;
            this.durationMin = durationMin;
            this.validGeo = validGeo;
            this.lat = lat;
            this.lng = lng;
            this.distFromAnchorKm = distFromAnchorKm;
            this.remoteDayTrip = remoteDayTrip;
            this.strictlyNight = strictlyNight;
            this.indoor = indoor;
            this.openWindow = openWindow;
            this.gravity = gravity;
            this.physicalIntensity = physicalIntensity;
            this.altitudeM = altitudeM;
            this.locked = locked;
            this.pinnedClockMin = pinnedClockMin;
            this.dayScores = dayScores;
            this.blockedOnDay = blockedOnDay;
            this.globalScore = globalScore;
            this.valueDensity = valueDensity;
            this.highlighted = highlighted;
        }

        String normalizedKey() {
            if (kbEntry != null && kbEntry.getId() != null) {
                return "kb:" + kbEntry.getId();
            }
            String title = kbEntry != null ? kbEntry.getTitle() : (pinnedItem != null ? pinnedItem.getTitle() : "");
            return "t:" + (title == null ? "" : title.trim().toLowerCase(Locale.ROOT));
        }

        String title() {
            return kbEntry != null ? kbEntry.getTitle() : (pinnedItem != null ? pinnedItem.getTitle() : "");
        }
    }

    public List<DayScheduleResult> schedule(
            List<DayWindow> dayWindows,
            List<KbCityGuideEntry> visitablePois,
            PoiContextScoringEngine.TagSnapshot tagSnapshot,
            double anchorLat,
            double anchorLng,
            double cityLat,
            double cityLng,
            boolean scenicAnchor,
            List<String> highlights,
            Set<String> travelerTags,
            Map<Integer, List<PlanItem>> pinnedByDayIndex) {

        int dayCount = dayWindows.size();
        if (dayCount == 0) {
            return List.of();
        }

        Map<Integer, List<PlanItem>> safePinned = pinnedByDayIndex == null ? Map.of() : pinnedByDayIndex;
        Set<String> pinnedTitleSet = new HashSet<>();
        Map<String, KbCityGuideEntry> kbByTitle = new HashMap<>();
        for (KbCityGuideEntry e : visitablePois) {
            if (e.getTitle() != null) {
                kbByTitle.putIfAbsent(e.getTitle().trim().toLowerCase(Locale.ROOT), e);
            }
        }

        // Convert pinned items per day into locked CandidateNodes
        List<List<CandidateNode>> dayNodes = new ArrayList<>(dayCount);
        for (int d = 0; d < dayCount; d++) {
            dayNodes.add(new ArrayList<>());
            DayWindow dw = dayWindows.get(d);
            List<PlanItem> pinnedList = safePinned.getOrDefault(dw.dayIndex(), List.of());
            for (PlanItem p : pinnedList) {
                if (p.getTitle() != null) {
                    pinnedTitleSet.add(p.getTitle().trim().toLowerCase(Locale.ROOT));
                }
                KbCityGuideEntry matchedKb = p.getTitle() != null
                        ? kbByTitle.get(p.getTitle().trim().toLowerCase(Locale.ROOT))
                        : null;
                dayNodes.get(d).add(buildPinnedNode(p, matchedKb, dayWindows, tagSnapshot,
                        anchorLat, anchorLng, cityLat, cityLng, scenicAnchor, highlights, travelerTags));
            }
        }

        // Source tier isolation: filter to AUTO_PLAN entries (excluding unverified OSM_T1 noise),
        // falling back to all visitablePois only if a tiny city has < 3 AUTO_PLAN entries.
        List<KbCityGuideEntry> autoPlanPois = visitablePois.stream()
                .filter(roleClassifier::isAutoPlannable)
                .toList();
        List<KbCityGuideEntry> effectivePool = autoPlanPois.size() >= 3 ? autoPlanPois : visitablePois;

        boolean hasSenior = hasTravelerTrait(travelerTags, Set.of("SENIOR", "ELDER", "ELDERLY", "老人", "长辈", "父母"));
        boolean hasKids = hasTravelerTrait(travelerTags, Set.of("FAMILY_KIDS", "KIDS", "CHILD", "亲子", "小孩", "儿童", "带娃"));

        double cityTopBaseScore = effectivePool.stream()
                .mapToDouble(e -> e.getBaseScore() != null ? e.getBaseScore().doubleValue() : 60.0)
                .max()
                .orElse(80.0);
        double qualityFloorBase = Math.max(72.0, cityTopBaseScore - 26.0);

        // Stage 1: Score all visitable POIs across all days & partition by role
        List<CandidateNode> corePool = new ArrayList<>();
        List<CandidateNode> eveningPool = new ArrayList<>();
        List<CandidateNode> lunchPool = new ArrayList<>();
        List<CandidateNode> dinnerPool = new ArrayList<>();
        List<CandidateNode> satellitePool = new ArrayList<>();

        boolean anyEveningCapableDay = dayWindows.stream().anyMatch(dw -> dw.latestEndMin() >= 19 * 60 + 30);

        for (KbCityGuideEntry poi : effectivePool) {
            if (poi.getTitle() != null && pinnedTitleSet.contains(poi.getTitle().trim().toLowerCase(Locale.ROOT))) {
                continue;
            }
            boolean validGeo = roleClassifier.hasValidGeo(poi, cityLat, cityLng, scenicAnchor);
            double lat = validGeo ? poi.getLatitude() : anchorLat;
            double lng = validGeo ? poi.getLongitude() : anchorLng;
            double distFromAnchorKm = validGeo ? PoiRoleClassifier.haversineKm(anchorLat, anchorLng, lat, lng) : 0.0;
            int duration = poi.getDurationMin() != null && poi.getDurationMin() >= 30 ? poi.getDurationMin() : 90;
            boolean remote = validGeo && roleClassifier.isRemoteDayTrip(poi, anchorLat, anchorLng);
            String viability = roleClassifier.resolveDaytimeViability(poi);
            boolean strictlyNight = "NIGHT_ONLY".equals(viability);
            PoiRoleClassifier.OpenWindow openWindow = roleClassifier.resolveOpenWindow(poi);
            PoiRoleClassifier.GravityTier gravity = roleClassifier.classifyGravity(duration, distFromAnchorKm);
            int intensity = poi.getPhysicalIntensity() != null && poi.getPhysicalIntensity() >= 1
                    ? poi.getPhysicalIntensity() : (duration >= 240 ? 3 : 2);
            Integer altitudeM = poi.getAltitudeM();
            int remoteFootprintMin = distFromAnchorKm >= 25.0
                    ? (2 * PoiRoleClassifier.estimateTransitMinutes(distFromAnchorKm) + duration)
                    : (20 + duration);

            // Soft 3-layer traveler suitability adjustment (never hard-blocks mountains for seniors!)
            double travelerSoftDelta = 0.0;
            if (hasSenior) {
                if (intensity >= 4) travelerSoftDelta -= 24.0;
                else if (intensity <= 2) travelerSoftDelta += 12.0;
                if (altitudeM != null && altitudeM >= 3500) travelerSoftDelta -= 35.0;
            }
            if (hasKids) {
                if (distFromAnchorKm >= 50.0 && duration >= 240) travelerSoftDelta -= 15.0;
            }

            double[] dayScores = new double[dayCount];
            boolean[] blocked = new boolean[dayCount];
            double bestAllowedScore = Double.NEGATIVE_INFINITY;
            boolean anyAllowed = false;
            for (int d = 0; d < dayCount; d++) {
                DayWindow dw = dayWindows.get(d);
                PoiContextScoringEngine.PoiScoreResult res = scoringEngine.score(poi, tagSnapshot, dw.dayCtx());
                boolean physicallyInfeasible = isClosedOnDate(dw.localDate(), poi.getClosedWeekdays());
                int outMin = PoiRoleClassifier.estimateTransitMinutes(distFromAnchorKm);
                int earliestStart = Math.max(dw.startMin() + outMin, openWindow.openMin());
                if (physicallyInfeasible) {
                    // Hard guard: avoid scheduling closed museums/landmarks on their closed weekday
                } else if (earliestStart > openWindow.lastEntryMin()) {
                    physicallyInfeasible = true;
                } else if (gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR && earliestStart > 13 * 60) {
                    physicallyInfeasible = true;
                } else if (dw.hasEndHub() && validGeo) {
                    int backToHubMin = PoiRoleClassifier.estimateTransitMinutes(
                            PoiRoleClassifier.haversineKm(lat, lng, dw.endLat(), dw.endLng()));
                    int anchorToHubMin = PoiRoleClassifier.estimateTransitMinutes(
                            PoiRoleClassifier.haversineKm(anchorLat, anchorLng, dw.endLat(), dw.endLng()));
                    int extraHubMin = Math.max(0, backToHubMin - anchorToHubMin);
                    if (outMin + duration + extraHubMin > dw.availableMinutes()) {
                        physicallyInfeasible = true;
                    }
                } else if (distFromAnchorKm >= 25.0) {
                    int latestFinish = Math.min(openWindow.closeMin(), dw.latestEndMin() - outMin);
                    if (earliestStart + Math.min(duration, 180) > latestFinish || remoteFootprintMin > (dw.availableMinutes() + 30)) {
                        physicallyInfeasible = true;
                    }
                }
                blocked[d] = res.blocked() || physicallyInfeasible;
                dayScores[d] = res.score() + travelerSoftDelta;
                if (!blocked[d]) {
                    anyAllowed = true;
                    if (dayScores[d] > bestAllowedScore) {
                        bestAllowedScore = dayScores[d];
                    }
                }
            }
            if (!anyAllowed) {
                continue;
            }

            boolean highlighted = roleClassifier.matchesHighlight(poi.getTitle(), highlights);
            double globalScore = bestAllowedScore + (highlighted ? 45.0 : 0.0);
            PoiRole role = roleClassifier.classify(poi, highlights, travelerTags);
            String poiType = PoiType.normalize(poi.getPoiType(), poi.getCategory());
            String preferredSlot = roleClassifier.normalizeSlot(poi.getBestTimeSlot(), poiType);
            boolean indoor = roleClassifier.isIndoorType(poi);

            // Soft daytime degradation when a short trip has NO overnight/evening window
            PoiRole effectiveRole = role;
            double effectiveScore = globalScore;
            if (role == PoiRole.EVENING_NIGHT && !anyEveningCapableDay) {
                effectiveRole = PoiRole.CORE;
                double daytimePenalty = strictlyNight ? 48.0 : 12.0;
                effectiveScore = globalScore - daytimePenalty;
                for (int d = 0; d < dayCount; d++) {
                    dayScores[d] -= daytimePenalty;
                }
            }

            // Pure commute-efficiency objective: penalize ONLY non-productive transit time,
            // NEVER penalize reasonable sightseeing duration of iconic downtown landmarks (e.g. Forbidden City 240m)!
            double commuteEfficiency = computeCommuteEfficiencyScore(effectiveScore, distFromAnchorKm, dayCount, highlighted);

            CandidateNode node = new CandidateNode(poi, null, effectiveRole, poiType, preferredSlot, duration,
                    validGeo, lat, lng, distFromAnchorKm, remote, strictlyNight, indoor,
                    openWindow, gravity, intensity, altitudeM,
                    false, null, dayScores, blocked, effectiveScore, commuteEfficiency, highlighted);

            switch (effectiveRole) {
                case CORE -> corePool.add(node);
                case EVENING_NIGHT -> eveningPool.add(node);
                case FOOD_LUNCH -> lunchPool.add(node);
                case FOOD_DINNER -> dinnerPool.add(node);
                case SATELLITE_CHECKIN -> satellitePool.add(node);
            }
        }

        // Spatial daytime coupling when no evening window exists
        if (!anyEveningCapableDay) {
            List<CandidateNode> nightNeighbors = corePool.stream()
                    .filter(n -> n.strictlyNight && n.validGeo)
                    .toList();
            if (!nightNeighbors.isEmpty()) {
                List<CandidateNode> adjustedCore = new ArrayList<>(corePool.size());
                for (CandidateNode c : corePool) {
                    if (!c.strictlyNight && c.validGeo && !c.highlighted) {
                        boolean nearStrictNight = nightNeighbors.stream()
                                .anyMatch(nn -> PoiRoleClassifier.haversineKm(c.lat, c.lng, nn.lat, nn.lng) <= 1.5);
                        if (nearStrictNight) {
                            double adjScore = c.globalScore - 4.0;
                            double adjEff = computeCommuteEfficiencyScore(adjScore, c.distFromAnchorKm, dayCount, c.highlighted);
                            adjustedCore.add(new CandidateNode(c.kbEntry, c.pinnedItem, c.role, c.poiType, c.preferredSlot,
                                    c.durationMin, c.validGeo, c.lat, c.lng, c.distFromAnchorKm, c.remoteDayTrip,
                                    c.strictlyNight, c.indoor, c.openWindow, c.gravity, c.physicalIntensity, c.altitudeM,
                                    c.locked, c.pinnedClockMin, c.dayScores, c.blockedOnDay,
                                    adjScore, adjEff, c.highlighted));
                            continue;
                        }
                    }
                    adjustedCore.add(c);
                }
                corePool = adjustedCore;
            }
        }

        Comparator<CandidateNode> byValueDensityDesc = Comparator
                .comparingDouble((CandidateNode n) -> n.valueDensity)
                .thenComparingDouble(n -> n.globalScore)
                .reversed();
        Comparator<CandidateNode> byGlobalDesc = Comparator.comparingDouble((CandidateNode n) -> n.globalScore).reversed();
        corePool.sort(byValueDensityDesc);
        eveningPool.sort(byGlobalDesc);
        lunchPool.sort(byGlobalDesc);
        dinnerPool.sort(byGlobalDesc);
        satellitePool.sort(byValueDensityDesc);

        // Identify daytime-active days (quota > 0 and not late-evening arrival)
        List<Integer> activeDayIndices = new ArrayList<>();
        int[] coreCapacity = new int[dayCount];
        for (int d = 0; d < dayCount; d++) {
            DayWindow dw = dayWindows.get(d);
            int pinnedCoreCount = (int) dayNodes.get(d).stream()
                    .filter(n -> n.role == PoiRole.CORE || n.role == PoiRole.SATELLITE_CHECKIN)
                    .count();
            boolean daytimeActive = dw.spotQuota() > 0 && dw.startMin() < 18 * 60;
            if (daytimeActive) {
                int paceQuota = (hasSenior || hasKids) ? Math.max(1, dw.spotQuota() - 1) : dw.spotQuota();
                int cap = Math.max(0, paceQuota - pinnedCoreCount);
                coreCapacity[d] = cap;
                if (cap > 0) {
                    activeDayIndices.add(d);
                }
            }
        }

        // Respect Full-Day Anchor budget:
        // On short trips (<= 2 days), prioritize dense urban core POIs over 50km+ remote day-trips unless explicitly highlighted.
        int maxFullDayAnchors = activeDayIndices.size() <= 2 ? 0 : Math.min(2, activeDayIndices.size() - 1);
        int fullDaySelected = 0;
        int totalCoreNeeded = Arrays.stream(coreCapacity).sum();
        List<CandidateNode> selectedCores = new ArrayList<>();
        List<CandidateNode> reserveCores = new ArrayList<>();
        for (CandidateNode c : corePool) {
            boolean isRemoteFullDay = c.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR && c.distFromAnchorKm >= 50.0;
            if (isRemoteFullDay && fullDaySelected >= maxFullDayAnchors && !c.highlighted) {
                reserveCores.add(c);
                continue;
            }
            if (selectedCores.size() < totalCoreNeeded) {
                selectedCores.add(c);
                if (isRemoteFullDay) fullDaySelected++;
            } else {
                reserveCores.add(c);
            }
        }
        // Fallback promotion if CORE pool has fewer entries than totalCoreNeeded
        if (selectedCores.size() < totalCoreNeeded) {
            List<CandidateNode> fallbackSources = new ArrayList<>(satellitePool);
            fallbackSources.sort(byGlobalDesc);
            Set<String> promotedKeys = new HashSet<>();
            for (CandidateNode s : fallbackSources) {
                if (selectedCores.size() >= totalCoreNeeded) break;
                selectedCores.add(s);
                promotedKeys.add(s.normalizedKey());
            }
            satellitePool.removeIf(s -> promotedKeys.contains(s.normalizedKey()));
        }

        // Stage 2: Capacity- & duration-constrained spatial clustering + cluster-to-day optimal matching
        if (!activeDayIndices.isEmpty() && !selectedCores.isEmpty()) {
            assignCoresSpatially(activeDayIndices, dayWindows, dayNodes, coreCapacity, selectedCores, reserveCores, anchorLat, anchorLng);
        }

        // Track used POI keys across all days
        Set<String> usedKeys = new HashSet<>();
        for (List<CandidateNode> nodes : dayNodes) {
            for (CandidateNode n : nodes) {
                usedKeys.add(n.normalizedKey());
            }
        }

        // Stage 3: Corridor-aware attachment with hard quality floor (no 61-pt local theater invasion!)
        attachEveningNight(dayWindows, dayNodes, eveningPool, usedKeys, anchorLat, anchorLng, qualityFloorBase);
        attachCorridorFood(dayWindows, dayNodes, lunchPool, dinnerPool, usedKeys, anchorLat, anchorLng);
        attachCorridorSatellites(dayWindows, dayNodes, satellitePool, usedKeys, anchorLat, anchorLng);
        // Stage 3.5: Pack leftover usable daytime capacity (including days with 0 daytime cores or >= 2.5h afternoon gaps!)
        packRemainingDaytimeCapacity(dayWindows, dayNodes, reserveCores, usedKeys, anchorLat, anchorLng, qualityFloorBase);

        // Stage 4: Time-window-aware exact TSP per day + badge & risk evaluation
        List<DayScheduleResult> results = new ArrayList<>(dayCount);
        for (int d = 0; d < dayCount; d++) {
            DayWindow dw = dayWindows.get(d);
            List<CandidateNode> rawDayNodes = dayNodes.get(d);
            List<ScheduledStop> orderedStops = orderAndTimestampDay(
                    dw, rawDayNodes, tagSnapshot, anchorLat, anchorLng, d, hasSenior, hasKids);
            results.add(new DayScheduleResult(dw.dayIndex(), orderedStops));
        }
        return results;
    }

    private void assignCoresSpatially(
            List<Integer> activeDayIndices,
            List<DayWindow> dayWindows,
            List<List<CandidateNode>> dayNodes,
            int[] coreCapacity,
            List<CandidateNode> selectedCores,
            List<CandidateNode> reserveCores,
            double anchorLat,
            double anchorLng) {

        int m = activeDayIndices.size();
        if (m == 1) {
            int d = activeDayIndices.get(0);
            DayWindow dw = dayWindows.get(d);
            int daytimeCapMin = Math.min(dw.latestEndMin(), 20 * 60 + 30) - dw.startMin();
            List<CandidateNode> poolForSingleDay = new ArrayList<>(selectedCores);
            poolForSingleDay.addAll(reserveCores);
            for (CandidateNode c : poolForSingleDay) {
                if (dayNodes.get(d).size() >= coreCapacity[d] + countPinnedCores(dayNodes.get(d))) {
                    break;
                }
                if (c.blockedOnDay[d]) continue;
                if (dayNodes.get(d).stream().anyMatch(x -> x.normalizedKey().equals(c.normalizedKey()))) continue;
                boolean alreadyHasFullDay = dayNodes.get(d).stream().anyMatch(x -> x.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR);
                if (alreadyHasFullDay && (c.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR || c.durationMin > 120)) {
                    continue;
                }
                List<CandidateNode> trial = new ArrayList<>(dayNodes.get(d));
                trial.add(c);
                int trialMin = estimateClusterMinutes(trial, anchorLat, anchorLng);
                if (!dayNodes.get(d).isEmpty() && trialMin > daytimeCapMin + 20) {
                    continue;
                }
                dayNodes.get(d).add(c);
            }
            return;
        }

        // Build m clusters; cluster i initially holds any pinned nodes of activeDayIndices.get(i)
        List<List<CandidateNode>> clusters = new ArrayList<>(m);
        int[] clusterCap = new int[m];
        int[] clusterBudgetMin = new int[m];
        boolean[] clusterPinnedToDay = new boolean[m];
        for (int i = 0; i < m; i++) {
            int d = activeDayIndices.get(i);
            List<CandidateNode> init = new ArrayList<>(dayNodes.get(d));
            clusters.add(init);
            clusterCap[i] = init.size() + coreCapacity[d];
            clusterBudgetMin[i] = Math.max(180, dayWindows.get(d).availableMinutes());
            clusterPinnedToDay[i] = !init.isEmpty();
        }

        // Initialize spatial seeds (pinned centroid first, then deterministic farthest-point K-Means++)
        double[] seedLat = new double[m];
        double[] seedLng = new double[m];
        boolean[] hasSeed = new boolean[m];

        for (int i = 0; i < m; i++) {
            double[] centroid = computeGeoCentroid(clusters.get(i));
            if (centroid != null) {
                seedLat[i] = centroid[0];
                seedLng[i] = centroid[1];
                hasSeed[i] = true;
            }
        }

        List<CandidateNode> geoCores = selectedCores.stream().filter(c -> c.validGeo).toList();
        List<CandidateNode> nonGeoCores = selectedCores.stream().filter(c -> !c.validGeo).toList();

        for (int i = 0; i < m; i++) {
            if (hasSeed[i] || geoCores.isEmpty()) continue;
            CandidateNode bestSeed = null;
            boolean anySeedExists = false;
            for (boolean hs : hasSeed) if (hs) { anySeedExists = true; break; }
            if (!anySeedExists) {
                bestSeed = geoCores.get(0);
            } else {
                double maxMinDist = -1.0;
                for (CandidateNode c : geoCores) {
                    double minDist = Double.POSITIVE_INFINITY;
                    for (int j = 0; j < m; j++) {
                        if (!hasSeed[j]) continue;
                        double dist = PoiRoleClassifier.haversineKm(c.lat, c.lng, seedLat[j], seedLng[j]);
                        if (dist < minDist) minDist = dist;
                    }
                    if (minDist > maxMinDist) {
                        maxMinDist = minDist;
                        bestSeed = c;
                    }
                }
            }
            if (bestSeed != null) {
                seedLat[i] = bestSeed.lat;
                seedLng[i] = bestSeed.lng;
                hasSeed[i] = true;
            }
        }

        // Assign remote day-trip anchors first so they never collide in the same day
        List<CandidateNode> remoteCores = new ArrayList<>();
        List<CandidateNode> urbanGeoCores = new ArrayList<>();
        for (CandidateNode c : geoCores) {
            if (c.remoteDayTrip) {
                remoteCores.add(c);
            } else {
                urbanGeoCores.add(c);
            }
        }

        for (CandidateNode remote : remoteCores) {
            int bestCluster = -1;
            double bestCost = Double.POSITIVE_INFINITY;
            for (int i = 0; i < m; i++) {
                if (clusters.get(i).size() >= clusterCap[i]) continue;
                boolean alreadyHasRemote = clusters.get(i).stream().anyMatch(n -> n.remoteDayTrip);
                double dist = hasSeed[i] ? PoiRoleClassifier.haversineKm(remote.lat, remote.lng, seedLat[i], seedLng[i]) : 0.0;
                double cost = dist + (alreadyHasRemote ? 200.0 : 0.0) - (clusterBudgetMin[i] / 60.0);
                if (cost < bestCost) {
                    bestCost = cost;
                    bestCluster = i;
                }
            }
            if (bestCluster >= 0) {
                clusters.get(bestCluster).add(remote);
                updateSeedCentroid(clusters.get(bestCluster), bestCluster, seedLat, seedLng, hasSeed);
            }
        }

        // Regret-2 heuristic assignment for urban geo cores with capacity + duration budget checks
        List<CandidateNode> unassigned = new ArrayList<>(urbanGeoCores);
        while (!unassigned.isEmpty()) {
            int pickIdx = 0;
            int bestClusterForPick = -1;
            double maxRegret = Double.NEGATIVE_INFINITY;

            for (int u = 0; u < unassigned.size(); u++) {
                CandidateNode c = unassigned.get(u);
                int c1 = -1;
                double d1 = Double.POSITIVE_INFINITY;
                double d2 = Double.POSITIVE_INFINITY;
                for (int i = 0; i < m; i++) {
                    if (!canFitInCluster(clusters.get(i), c, clusterCap[i], clusterBudgetMin[i], anchorLat, anchorLng)) {
                        continue;
                    }
                    double dist = hasSeed[i] ? PoiRoleClassifier.haversineKm(c.lat, c.lng, seedLat[i], seedLng[i]) : 0.0;
                    if (dist < d1) {
                        d2 = d1;
                        d1 = dist;
                        c1 = i;
                    } else if (dist < d2) {
                        d2 = dist;
                    }
                }
                if (c1 == -1) continue;
                double regret = Double.isInfinite(d2) ? (1000.0 - d1) : (d2 - d1);
                if (regret > maxRegret) {
                    maxRegret = regret;
                    pickIdx = u;
                    bestClusterForPick = c1;
                }
            }

            if (bestClusterForPick == -1) {
                break; // No cluster can fit remaining nodes within capacity & duration budget
            }
            CandidateNode chosen = unassigned.remove(pickIdx);
            clusters.get(bestClusterForPick).add(chosen);
            updateSeedCentroid(clusters.get(bestClusterForPick), bestClusterForPick, seedLat, seedLng, hasSeed);
        }

        // Assign non-geo / outlier-geo nodes purely by remaining capacity (never affecting centroids)
        for (CandidateNode c : nonGeoCores) {
            int bestCluster = -1;
            int maxRem = 0;
            for (int i = 0; i < m; i++) {
                int rem = clusterCap[i] - clusters.get(i).size();
                if (rem > maxRem && canFitInCluster(clusters.get(i), c, clusterCap[i], clusterBudgetMin[i], anchorLat, anchorLng)) {
                    maxRem = rem;
                    bestCluster = i;
                }
            }
            if (bestCluster >= 0) {
                clusters.get(bestCluster).add(c);
            }
        }

        // 2-Swap local search to tighten intra-day spatial compactness and diversify POI types
        for (int iter = 0; iter < 80; iter++) {
            boolean improved = false;
            double currentCost = totalClusterCost(clusters, anchorLat, anchorLng);

            for (int i = 0; i < m && !improved; i++) {
                for (int j = i + 1; j < m && !improved; j++) {
                    List<CandidateNode> ci = clusters.get(i);
                    List<CandidateNode> cj = clusters.get(j);
                    for (int a = 0; a < ci.size() && !improved; a++) {
                        CandidateNode na = ci.get(a);
                        if (na.locked) continue;
                        for (int b = 0; b < cj.size() && !improved; b++) {
                            CandidateNode nb = cj.get(b);
                            if (nb.locked) continue;

                            ci.set(a, nb);
                            cj.set(b, na);
                            boolean budgetOk = fitsBudgetAfterEdit(ci, clusterBudgetMin[i], anchorLat, anchorLng)
                                    && fitsBudgetAfterEdit(cj, clusterBudgetMin[j], anchorLat, anchorLng);
                            double newCost = budgetOk ? totalClusterCost(clusters, anchorLat, anchorLng) : Double.POSITIVE_INFINITY;
                            if (newCost < currentCost - 0.05) {
                                improved = true;
                            } else {
                                ci.set(a, na);
                                cj.set(b, nb);
                            }
                        }
                    }
                }
            }
            if (!improved) break;
        }

        // Optimal Cluster -> Day matching for free (non-pinned) clusters
        int[] clusterToDayIdx = matchClustersToDays(clusters, activeDayIndices, clusterPinnedToDay, dayWindows, coreCapacity, anchorLat, anchorLng);

        // Write matched clusters back into dayNodes
        for (int i = 0; i < m; i++) {
            int targetDay = clusterToDayIdx[i];
            dayNodes.set(targetDay, new ArrayList<>(clusters.get(i)));
        }

        // Rescue any unlocked POI that still landed on a closed day
        rescueClosedDayNodes(activeDayIndices, dayNodes, reserveCores, anchorLat, anchorLng);
    }

    private int[] matchClustersToDays(
            List<List<CandidateNode>> clusters,
            List<Integer> activeDayIndices,
            boolean[] clusterPinnedToDay,
            List<DayWindow> dayWindows,
            int[] coreCapacity,
            double anchorLat,
            double anchorLng) {

        int m = activeDayIndices.size();
        int[] mapping = new int[m];
        List<Integer> freeClusterPositions = new ArrayList<>();
        List<Integer> freeDayIndices = new ArrayList<>();

        for (int i = 0; i < m; i++) {
            int dayIdx = activeDayIndices.get(i);
            if (clusterPinnedToDay[i]) {
                mapping[i] = dayIdx;
            } else {
                freeClusterPositions.add(i);
                freeDayIndices.add(dayIdx);
            }
        }

        int k = freeClusterPositions.size();
        if (k <= 1) {
            if (k == 1) {
                mapping[freeClusterPositions.get(0)] = freeDayIndices.get(0);
            }
            return mapping;
        }

        double[][] cost = new double[k][k];
        for (int ci = 0; ci < k; ci++) {
            List<CandidateNode> cluster = clusters.get(freeClusterPositions.get(ci));
            for (int di = 0; di < k; di++) {
                int dayIdx = freeDayIndices.get(di);
                cost[ci][di] = evaluateClusterOnDay(cluster, dayWindows.get(dayIdx), dayIdx, coreCapacity[dayIdx], anchorLat, anchorLng);
            }
        }

        int[] bestPerm;
        if (k <= 6) {
            bestPerm = solveExactAssignment(cost);
        } else {
            bestPerm = solveGreedyAssignment(cost);
        }

        for (int ci = 0; ci < k; ci++) {
            mapping[freeClusterPositions.get(ci)] = freeDayIndices.get(bestPerm[ci]);
        }
        return mapping;
    }

    private double evaluateClusterOnDay(List<CandidateNode> cluster, DayWindow dw, int dayIdx, int capacity,
                                        double anchorLat, double anchorLng) {
        double total = 0.0;
        for (CandidateNode n : cluster) {
            if (n.blockedOnDay[dayIdx]) {
                total += 1000.0; // Hard avoidance of closed days (e.g., Monday museum closure)
            } else {
                total -= 0.35 * n.dayScores[dayIdx]; // Favors indoor on rainy days, seasonal/holiday fit
            }
            if (dw.hasEndHub() && n.validGeo) {
                total += 0.8 * PoiRoleClassifier.haversineKm(n.lat, n.lng, dw.endLat(), dw.endLng());
            }
        }
        if (cluster.size() > capacity) {
            total += 60.0 * (cluster.size() - capacity);
        }
        int estMin = estimateClusterMinutes(cluster, anchorLat, anchorLng);
        if (estMin > dw.availableMinutes()) {
            total += 2.0 * (estMin - dw.availableMinutes());
        }
        return total;
    }

    private void rescueClosedDayNodes(List<Integer> activeDayIndices, List<List<CandidateNode>> dayNodes,
                                      List<CandidateNode> reserveCores, double anchorLat, double anchorLng) {
        Set<String> used = new HashSet<>();
        for (List<CandidateNode> list : dayNodes) {
            for (CandidateNode n : list) used.add(n.normalizedKey());
        }

        for (int d : activeDayIndices) {
            List<CandidateNode> list = dayNodes.get(d);
            for (int i = 0; i < list.size(); i++) {
                CandidateNode n = list.get(i);
                if (n.locked || !n.blockedOnDay[d]) continue;

                // 1) Try swapping with an unlocked node on another day where both become unblocked
                boolean rescued = false;
                for (int otherD : activeDayIndices) {
                    if (otherD == d || n.blockedOnDay[otherD]) continue;
                    List<CandidateNode> otherList = dayNodes.get(otherD);
                    for (int j = 0; j < otherList.size(); j++) {
                        CandidateNode cand = otherList.get(j);
                        if (cand.locked || cand.blockedOnDay[d]) continue;
                        list.set(i, cand);
                        otherList.set(j, n);
                        rescued = true;
                        break;
                    }
                    if (rescued) break;
                }
                if (rescued) continue;

                // 2) Replace from reserve pool with nearest open POI
                double[] centroid = computeGeoCentroid(list);
                double refLat = centroid != null ? centroid[0] : anchorLat;
                double refLng = centroid != null ? centroid[1] : anchorLng;
                CandidateNode bestReplacement = null;
                double bestScore = Double.NEGATIVE_INFINITY;
                for (CandidateNode r : reserveCores) {
                    if (used.contains(r.normalizedKey()) || r.blockedOnDay[d]) continue;
                    double distPenalty = r.validGeo ? PoiRoleClassifier.haversineKm(r.lat, r.lng, refLat, refLng) * 2.0 : 5.0;
                    double sc = r.dayScores[d] - distPenalty;
                    if (sc > bestScore) {
                        bestScore = sc;
                        bestReplacement = r;
                    }
                }
                if (bestReplacement != null) {
                    used.add(bestReplacement.normalizedKey());
                    list.set(i, bestReplacement);
                }
            }
        }
    }

    private void attachEveningNight(List<DayWindow> dayWindows, List<List<CandidateNode>> dayNodes,
                                    List<CandidateNode> eveningPool, Set<String> usedKeys,
                                    double anchorLat, double anchorLng, double qualityFloorBase) {
        // Assign top EVENING_NIGHT anchors to the best-matching overnight day (favoring days with a nearby daytime spot <= 2.5km).
        // Enforce hard quality floor so 61-pt local theaters/cinemas NEVER invade evening slots!
        List<Integer> overnightDays = new ArrayList<>();
        for (int d = 0; d < dayWindows.size(); d++) {
            DayWindow dw = dayWindows.get(d);
            if (dw.spotQuota() == 0 && dw.startMin() < 18 * 60) continue;
            if (dw.latestEndMin() < 19 * 60 + 30) continue;
            List<CandidateNode> nodes = dayNodes.get(d);
            if (nodes.stream().anyMatch(n -> n.role == PoiRole.EVENING_NIGHT)) continue;
            overnightDays.add(d);
        }
        // Only avoid adding evening stops onto truly exhausting 6+ hour excursions (e.g. Wulong/Disneyland >= 360m);
        // medium exurban trips (e.g. Dazu 240m, back in city ~16:30) CAN gracefully pair with 1 urban evening landmark!
        List<Integer> lightOvernightDays = overnightDays.stream()
                .filter(d -> dayNodes.get(d).stream().noneMatch(n -> n.durationMin >= 360))
                .toList();
        List<Integer> eligibleDays = lightOvernightDays.isEmpty() ? overnightDays : lightOvernightDays;

        Set<Integer> assignedDays = new HashSet<>();
        for (CandidateNode cand : eveningPool) {
            if (usedKeys.contains(cand.normalizedKey())) continue;
            if (assignedDays.size() >= eligibleDays.size()) break;

            // Quality floor check: reject low-score unrecommended theaters/cinemas
            double rawBase = (cand.kbEntry != null && cand.kbEntry.getBaseScore() != null)
                    ? cand.kbEntry.getBaseScore().doubleValue() : 60.0;
            boolean isCurated = cand.highlighted
                    || (cand.kbEntry != null && Boolean.TRUE.equals(cand.kbEntry.getRecommended()));
            if (!isCurated && rawBase < qualityFloorBase) {
                continue;
            }

            int bestDay = -1;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (int d : eligibleDays) {
                if (assignedDays.contains(d) || cand.blockedOnDay[d]) continue;
                List<CandidateNode> nodes = dayNodes.get(d);
                // If day has a 6+ hour theme park (e.g. Disneyland 480m), don't force an extra night landmark unless no other day exists
                boolean hasFullExhaustingDay = nodes.stream().anyMatch(n -> n.durationMin >= 420);
                if (hasFullExhaustingDay && eligibleDays.size() > 1) continue;

                double minDist = minDistToCorridor(cand, nodes, anchorLat, anchorLng);
                boolean superIconic = cand.highlighted || rawBase >= 85.0;
                if (cand.validGeo && minDist > 4.5 && !superIconic) continue;
                double couplingBonus = (cand.validGeo && minDist <= 2.5 && !nodes.isEmpty()) ? 22.0 : 0.0;
                // Penalize cross-day region overlap if another day already visited <= 2.5km of this evening spot
                double crossDayOverlapPenalty = 0.0;
                for (int otherD = 0; otherD < dayNodes.size(); otherD++) {
                    if (otherD == d) continue;
                    double otherDist = minDistToCorridor(cand, dayNodes.get(otherD), anchorLat, anchorLng);
                    if (cand.validGeo && otherDist <= 2.5 && !dayNodes.get(otherD).isEmpty()) {
                        crossDayOverlapPenalty = 18.0;
                        break;
                    }
                }
                double sc = cand.dayScores[d] + couplingBonus - minDist * 3.5 - crossDayOverlapPenalty;
                if (sc > bestScore) {
                    bestScore = sc;
                    bestDay = d;
                }
            }
            if (bestDay >= 0) {
                dayNodes.get(bestDay).add(cand);
                usedKeys.add(cand.normalizedKey());
                assignedDays.add(bestDay);
            }
        }
    }

    private void packRemainingDaytimeCapacity(List<DayWindow> dayWindows, List<List<CandidateNode>> dayNodes,
                                              List<CandidateNode> reserveCores, Set<String> usedKeys,
                                              double anchorLat, double anchorLng, double qualityFloorBase) {
        if (reserveCores.isEmpty()) return;
        for (int d = 0; d < dayWindows.size(); d++) {
            DayWindow dw = dayWindows.get(d);
            if (dw.spotQuota() <= 0 || dw.startMin() >= 17 * 60) continue;
            List<CandidateNode> nodes = dayNodes.get(d);
            if (nodes.stream().anyMatch(n -> n.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR)) continue;

            int daytimeDeadline = dw.hasEndHub() ? dw.latestEndMin() : Math.min(dw.latestEndMin(), 19 * 60);
            int availableDaytime = daytimeDeadline - dw.startMin();

            // Pack up to 3 backfill passes so the fixed 12-hour day is generously filled whenever >= 75m remains
            for (int pass = 0; pass < 3; pass++) {
                long coreCount = nodes.stream().filter(n -> n.role == PoiRole.CORE).count();
                int maxCoreWithPack = dw.spotQuota() + 2;
                if (coreCount >= maxCoreWithPack) break;

                List<CandidateNode> daytimeOnly = nodes.stream()
                        .filter(n -> n.role != PoiRole.EVENING_NIGHT && n.role != PoiRole.FOOD_DINNER)
                        .toList();
                int usedDaytime = estimateClusterMinutes(daytimeOnly, anchorLat, anchorLng);
                if (availableDaytime - usedDaytime < 75) break;

                CandidateNode bestFill = null;
                double bestFillScore = Double.NEGATIVE_INFINITY;
                for (CandidateNode r : reserveCores) {
                    if (usedKeys.contains(r.normalizedKey()) || r.blockedOnDay[d]) continue;
                    if (r.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR || r.distFromAnchorKm >= 25.0) continue;
                    double rawBase = (r.kbEntry != null && r.kbEntry.getBaseScore() != null)
                            ? r.kbEntry.getBaseScore().doubleValue() : 60.0;
                    boolean isCurated = r.highlighted || (r.kbEntry != null && Boolean.TRUE.equals(r.kbEntry.getRecommended()));
                    if (!isCurated && rawBase < qualityFloorBase) continue;

                    int addMin = r.durationMin + 25;
                    if (usedDaytime + addMin > availableDaytime) continue;
                    double distCorridor = minDistToCorridor(r, nodes, anchorLat, anchorLng);
                    if (r.validGeo && distCorridor > 12.0 && !daytimeOnly.isEmpty()) continue;

                    // Discourage cross-day region overlap
                    double overlapPen = 0.0;
                    for (int otherD = 0; otherD < dayNodes.size(); otherD++) {
                        if (otherD == d || dayNodes.get(otherD).isEmpty()) continue;
                        if (r.validGeo && minDistToCorridor(r, dayNodes.get(otherD), anchorLat, anchorLng) <= 2.5) {
                            overlapPen = 20.0;
                            break;
                        }
                    }
                    double sc = r.valueDensity - distCorridor * 2.0 - overlapPen;
                    if (sc > bestFillScore) {
                        bestFillScore = sc;
                        bestFill = r;
                    }
                }
                if (bestFill == null) break;
                nodes.add(bestFill);
                usedKeys.add(bestFill.normalizedKey());
            }
        }
    }

    private void attachCorridorFood(List<DayWindow> dayWindows, List<List<CandidateNode>> dayNodes,
                                    List<CandidateNode> lunchPool, List<CandidateNode> dinnerPool,
                                    Set<String> usedKeys, double anchorLat, double anchorLng) {
        for (int d = 0; d < dayWindows.size(); d++) {
            DayWindow dw = dayWindows.get(d);
            if (dw.spotQuota() == 0 && dw.startMin() < 18 * 60) continue;
            List<CandidateNode> nodes = dayNodes.get(d);

            boolean hasLunch = nodes.stream().anyMatch(n -> n.role == PoiRole.FOOD_LUNCH);
            boolean hasDinner = nodes.stream().anyMatch(n -> n.role == PoiRole.FOOD_DINNER);

            boolean coversLunch = dw.startMin() <= 12 * 60 + 30 && dw.latestEndMin() >= 13 * 60 + 30;
            boolean coversDinner = dw.startMin() <= 19 * 60 && dw.latestEndMin() >= 19 * 60 + 30;

            // Attach at most 1 LUNCH food landmark en route (<= 3.0 km from corridor or <= 2.0 km from hotel)
            if (!hasLunch && coversLunch) {
                CandidateNode lunch = pickCorridorCandidate(lunchPool, d, nodes, usedKeys, anchorLat, anchorLng, 3.0, 2.0);
                if (lunch != null) {
                    nodes.add(lunch);
                    usedKeys.add(lunch.normalizedKey());
                }
            }

            // Attach at most 1 DINNER food landmark en route (<= 3.0 km from corridor or <= 2.5 km from hotel)
            if (!hasDinner && coversDinner) {
                CandidateNode dinner = pickCorridorCandidate(dinnerPool, d, nodes, usedKeys, anchorLat, anchorLng, 3.0, 2.5);
                if (dinner != null) {
                    nodes.add(dinner);
                    usedKeys.add(dinner.normalizedKey());
                }
            }
        }
    }

    private void attachCorridorSatellites(List<DayWindow> dayWindows, List<List<CandidateNode>> dayNodes,
                                          List<CandidateNode> satellitePool, Set<String> usedKeys,
                                          double anchorLat, double anchorLng) {
        for (int d = 0; d < dayWindows.size(); d++) {
            DayWindow dw = dayWindows.get(d);
            if (dw.spotQuota() == 0 || dw.startMin() >= 18 * 60) continue;
            List<CandidateNode> nodes = dayNodes.get(d);
            if (nodes.size() >= dw.spotQuota() + 2) continue;
            int estMin = estimateClusterMinutes(nodes, anchorLat, anchorLng);
            if (estMin + 75 > dw.availableMinutes()) continue;

            CandidateNode sat = pickCorridorCandidate(satellitePool, d, nodes, usedKeys, anchorLat, anchorLng, 2.5, 1.5);
            if (sat != null) {
                nodes.add(sat);
                usedKeys.add(sat.normalizedKey());
            }
        }
    }

    private CandidateNode pickCorridorCandidate(List<CandidateNode> pool, int dayIdx, List<CandidateNode> dayNodes,
                                                Set<String> usedKeys, double anchorLat, double anchorLng,
                                                double maxCorridorKm, double maxHotelKm) {
        CandidateNode best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (CandidateNode cand : pool) {
            if (usedKeys.contains(cand.normalizedKey()) || cand.blockedOnDay[dayIdx]) continue;
            double distCorridor = minDistToCorridor(cand, dayNodes, anchorLat, anchorLng);
            double distHotel = cand.validGeo ? PoiRoleClassifier.haversineKm(cand.lat, cand.lng, anchorLat, anchorLng) : 0.0;
            if (cand.validGeo && distCorridor > maxCorridorKm && distHotel > maxHotelKm && !cand.highlighted) {
                continue;
            }
            double sc = cand.dayScores[dayIdx] - Math.min(distCorridor, distHotel) * 4.0;
            if (sc > bestScore) {
                bestScore = sc;
                best = cand;
            }
        }
        return best;
    }

    private List<ScheduledStop> orderAndTimestampDay(
            DayWindow dw,
            List<CandidateNode> nodes,
            PoiContextScoringEngine.TagSnapshot tagSnapshot,
            double anchorLat,
            double anchorLng,
            int dayIdx,
            boolean hasSenior,
            boolean hasKids) {

        if (nodes.isEmpty()) {
            return List.of();
        }

        List<CandidateNode> bestOrder;
        if (nodes.size() <= 7) {
            bestOrder = findExactOptimalOrder(dw, nodes, anchorLat, anchorLng);
        } else {
            bestOrder = findGreedyTimeAwareOrder(dw, nodes, anchorLat, anchorLng);
        }

        // Simulate final clock and build ScheduledStops (never drop locked items!)
        // Enforces unified physical OpenWindow [openMin, lastEntryMin, closeMin], return-to-hotel/hub buffer,
        // and senior/kids daily physical intensity budget.
        List<ScheduledStop> stops = new ArrayList<>();
        int clockMin = dw.startMin();
        double curLat = anchorLat;
        double curLng = anchorLng;
        int dayIntensitySum = 0;
        int hotelCeilingMin = (hasSenior || hasKids) ? Math.min(dw.latestEndMin(), 21 * 60) : dw.latestEndMin();

        for (CandidateNode node : bestOrder) {
            double legKm = node.validGeo ? PoiRoleClassifier.haversineKm(curLat, curLng, node.lat, node.lng) : 2.0;
            int commuteMin = PoiRoleClassifier.estimateTransitMinutes(legKm);
            int nextStart = clockMin + commuteMin;

            // Respect venue opening time & meal/night lighting windows
            if (!node.locked) {
                if (nextStart < node.openWindow.openMin()) {
                    nextStart = node.openWindow.openMin();
                }
                if (node.role == PoiRole.FOOD_LUNCH && nextStart < 11 * 60 + 30) {
                    nextStart = 11 * 60 + 30;
                } else if (node.role == PoiRole.FOOD_DINNER && nextStart < 17 * 60 + 30) {
                    nextStart = 17 * 60 + 30;
                } else if (node.role == PoiRole.EVENING_NIGHT && dw.latestEndMin() >= 19 * 60 + 30) {
                    int minStart = "NIGHT".equals(node.preferredSlot) ? (18 * 60 + 30) : (17 * 60);
                    if (nextStart < minStart) {
                        nextStart = minStart;
                    }
                }
            }
            if (node.locked && node.pinnedClockMin != null && node.pinnedClockMin > nextStart) {
                nextStart = node.pinnedClockMin;
            }

            // Compute return transit buffer back to hotel (overnight) or extra transit from POI to departure hub
            int returnTransitMin = 0;
            if (node.validGeo) {
                if (!dw.hasEndHub()) {
                    double backKm = PoiRoleClassifier.haversineKm(node.lat, node.lng, anchorLat, anchorLng);
                    returnTransitMin = Math.max(15, PoiRoleClassifier.estimateTransitMinutes(backKm));
                } else {
                    int poiToHubMin = PoiRoleClassifier.estimateTransitMinutes(
                            PoiRoleClassifier.haversineKm(node.lat, node.lng, dw.endLat(), dw.endLng()));
                    int anchorToHubMin = PoiRoleClassifier.estimateTransitMinutes(
                            PoiRoleClassifier.haversineKm(anchorLat, anchorLng, dw.endLat(), dw.endLng()));
                    returnTransitMin = Math.max(0, poiToHubMin - anchorToHubMin);
                }
            }

            int effectiveDeadline = dw.hasEndHub() ? dw.latestEndMin() : hotelCeilingMin;
            if (!dw.hasEndHub() && node.role != PoiRole.EVENING_NIGHT && node.role != PoiRole.FOOD_DINNER) {
                effectiveDeadline = Math.min(effectiveDeadline, 21 * 60);
            }

            int visitDuration = node.durationMin;
            if (!node.locked && node.role == PoiRole.FOOD_DINNER && visitDuration > 90
                    && bestOrder.stream().anyMatch(other -> other.role == PoiRole.EVENING_NIGHT)) {
                visitDuration = 90;
            }
            if (!node.locked) {
                // Hard physical OpenWindow guard: never enter after lastEntryMin (no 16:21 Great Wall / 16:12 Museum!)
                if (nextStart > node.openWindow.lastEntryMin()) {
                    continue;
                }
                if (node.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR && nextStart > 13 * 60) {
                    continue;
                }
                if (!dw.hasEndHub() && node.role != PoiRole.EVENING_NIGHT && node.role != PoiRole.FOOD_DINNER
                        && nextStart >= 19 * 60) {
                    continue;
                }
                // Senior / Kids daily physical intensity budget guard (softly stops over-packing)
                if ((hasSenior || hasKids) && !stops.isEmpty() && dayIntensitySum + node.physicalIntensity > 7
                        && node.role == PoiRole.CORE) {
                    continue;
                }

                int venueCloseCap = Math.min(effectiveDeadline - returnTransitMin, node.openWindow.closeMin());
                int availableForVisit = venueCloseCap - nextStart;
                if (visitDuration > availableForVisit) {
                    int minEnjoyable = Math.min(node.durationMin, (node.role == PoiRole.EVENING_NIGHT || node.role == PoiRole.FOOD_DINNER) ? 90 : 75);
                    if (availableForVisit >= minEnjoyable) {
                        visitDuration = Math.max(minEnjoyable, (availableForVisit / 15) * 15);
                    } else {
                        continue; // Venue closing or too late to return to hotel/hub
                    }
                }
            }

            String slotCode = clockToSlotCode(nextStart);
            List<PlanItemVO.TagBadgeVO> badges = new ArrayList<>();
            if (node.kbEntry != null) {
                badges.addAll(scoringEngine.score(node.kbEntry, tagSnapshot, dw.dayCtx().withTimeSlot(slotCode)).badges());
            }
            if (hasSenior && node.physicalIntensity >= 4) {
                badges.add(PlanItemVO.TagBadgeVO.builder()
                        .code("SENIOR_CLIMB_HINT").label("需爬坡/可选索道").color("amber").polarity("NEGATIVE_SOFT").build());
            }
            if (hasSenior && node.altitudeM != null && node.altitudeM >= 3500) {
                badges.add(PlanItemVO.TagBadgeVO.builder()
                        .code("HIGH_ALTITUDE").label("高海拔注意").color("rose").polarity("NEGATIVE_SOFT").build());
            }
            // Risk badges for user-locked items that conflict with closed rules or long cross-city jumps
            if (node.locked && node.blockedOnDay[dayIdx]) {
                badges.add(PlanItemVO.TagBadgeVO.builder()
                        .code("CLOSED_CONFLICT").label("当日闭馆").color("rose").polarity("NEGATIVE_SOFT").build());
            }
            if (node.locked && legKm >= 25.0 && !node.remoteDayTrip) {
                badges.add(PlanItemVO.TagBadgeVO.builder()
                        .code("FAR_JUMP").label("跨区较远").color("amber").polarity("NEGATIVE_SOFT").build());
            }

            stops.add(new ScheduledStop(
                    node.kbEntry, node.pinnedItem, node.role,
                    nextStart, nextStart + visitDuration, visitDuration,
                    badges.stream().limit(4).toList(), node.locked
            ));

            dayIntensitySum += node.physicalIntensity;
            clockMin = nextStart + visitDuration;
            if (node.validGeo) {
                curLat = node.lat;
                curLng = node.lng;
            }
        }
        return stops;
    }

    private List<CandidateNode> findExactOptimalOrder(DayWindow dw, List<CandidateNode> nodes,
                                                      double anchorLat, double anchorLng) {
        int n = nodes.size();
        int[] perm = new int[n];
        for (int i = 0; i < n; i++) perm[i] = i;
        int[] bestPerm = perm.clone();
        double[] bestCost = {Double.POSITIVE_INFINITY};

        permuteAndEvaluate(perm, 0, nodes, dw, anchorLat, anchorLng, bestPerm, bestCost);

        List<CandidateNode> result = new ArrayList<>(n);
        for (int idx : bestPerm) {
            result.add(nodes.get(idx));
        }
        return result;
    }

    private void permuteAndEvaluate(int[] perm, int pos, List<CandidateNode> nodes, DayWindow dw,
                                    double anchorLat, double anchorLng, int[] bestPerm, double[] bestCost) {
        if (pos == perm.length) {
            double c = evaluateDayOrderCost(perm, nodes, dw, anchorLat, anchorLng);
            if (c < bestCost[0]) {
                bestCost[0] = c;
                System.arraycopy(perm, 0, bestPerm, 0, perm.length);
            }
            return;
        }
        for (int i = pos; i < perm.length; i++) {
            swap(perm, pos, i);
            permuteAndEvaluate(perm, pos + 1, nodes, dw, anchorLat, anchorLng, bestPerm, bestCost);
            swap(perm, pos, i);
        }
    }

    private double evaluateDayOrderCost(int[] perm, List<CandidateNode> nodes, DayWindow dw,
                                        double anchorLat, double anchorLng) {
        int clockMin = dw.startMin();
        double curLat = anchorLat;
        double curLng = anchorLng;
        double totalCost = 0.0;

        List<CandidateNode> eveningNodes = nodes.stream()
                .filter(n -> n.role == PoiRole.EVENING_NIGHT && n.validGeo)
                .toList();

        for (int p = 0; p < perm.length; p++) {
            int idx = perm[p];
            CandidateNode node = nodes.get(idx);
            double legKm = node.validGeo ? PoiRoleClassifier.haversineKm(curLat, curLng, node.lat, node.lng) : 2.0;
            int commuteMin = PoiRoleClassifier.estimateTransitMinutes(legKm);
            int arrival = clockMin + commuteMin;

            totalCost += legKm * 1.4;
            totalCost += slotMismatchPenalty(node, arrival);

            // Physical OpenWindow & GravityTier ordering guidance
            if (arrival > node.openWindow.lastEntryMin()) {
                totalCost += 220.0 + (arrival - node.openWindow.lastEntryMin()) * 1.5;
            }
            if (node.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR && arrival > 12 * 60 + 30) {
                totalCost += 120.0;
            }

            // Spatial coupling: if a daytime CORE spot (e.g. Giant Wild Goose Pagoda) sits within 2.5km of a night anchor
            // (e.g. Datang Everbright City) in the same day, gently nudge it toward afternoon right before the night anchor
            // rather than visiting that district in early morning and backtracking later.
            if (node.role == PoiRole.CORE && node.validGeo && !eveningNodes.isEmpty()) {
                boolean nearEvening = eveningNodes.stream()
                        .anyMatch(en -> PoiRoleClassifier.haversineKm(node.lat, node.lng, en.lat, en.lng) <= 2.5);
                if (nearEvening) {
                    if (arrival < 12 * 60 + 30) {
                        totalCost += 14.0;
                    }
                    if (p + 1 < perm.length) {
                        CandidateNode nextNode = nodes.get(perm[p + 1]);
                        if (nextNode.role == PoiRole.EVENING_NIGHT && nextNode.validGeo
                                && PoiRoleClassifier.haversineKm(node.lat, node.lng, nextNode.lat, nextNode.lng) <= 2.5) {
                            totalCost -= 12.0;
                        }
                    }
                }
            }

            int end = arrival + node.durationMin;
            if (end > node.openWindow.closeMin()) {
                totalCost += (end - node.openWindow.closeMin()) * 2.5;
            }
            if (end > dw.latestEndMin()) {
                totalCost += (end - dw.latestEndMin()) * 2.0;
            }
            clockMin = end;
            if (node.validGeo) {
                curLat = node.lat;
                curLng = node.lng;
            }
        }

        // End-of-day return or departure-hub convergence
        double endDist = dw.hasEndHub()
                ? PoiRoleClassifier.haversineKm(curLat, curLng, dw.endLat(), dw.endLng()) * 0.7
                : PoiRoleClassifier.haversineKm(curLat, curLng, anchorLat, anchorLng) * 0.25;
        return totalCost + endDist;
    }

    private double slotMismatchPenalty(CandidateNode node, int arrivalMin) {
        if (node.locked && node.pinnedClockMin != null) {
            return Math.abs(arrivalMin - node.pinnedClockMin) * 0.25;
        }
        if (node.role == PoiRole.FOOD_LUNCH) {
            if (arrivalMin < 11 * 60 + 15) return (11 * 60 + 15 - arrivalMin) * 0.22;
            if (arrivalMin > 13 * 60 + 45) return (arrivalMin - (13 * 60 + 45)) * 0.22;
            return 0.0;
        }
        if (node.role == PoiRole.FOOD_DINNER) {
            if (arrivalMin < 17 * 60 + 30) return (17 * 60 + 30 - arrivalMin) * 0.22;
            if (arrivalMin > 20 * 60 + 15) return (arrivalMin - (20 * 60 + 15)) * 0.22;
            return 0.0;
        }
        if (node.role == PoiRole.EVENING_NIGHT) {
            if ("NIGHT".equals(node.preferredSlot)) {
                if (arrivalMin < 18 * 60 + 30) return 35.0 + (18 * 60 + 30 - arrivalMin) * 0.18;
                return 0.0;
            }
            // EVENING / sunset
            if (arrivalMin < 16 * 60 + 15) return 25.0 + (16 * 60 + 15 - arrivalMin) * 0.16;
            if (arrivalMin > 19 * 60 + 30) return (arrivalMin - (19 * 60 + 30)) * 0.16;
            return 0.0;
        }
        if ("MORNING".equals(node.preferredSlot) && arrivalMin > 13 * 60) {
            return (arrivalMin - 13 * 60) * 0.03;
        }
        if ("AFTERNOON".equals(node.preferredSlot) && arrivalMin < 12 * 60) {
            return (12 * 60 - arrivalMin) * 0.03;
        }
        return 0.0;
    }

    private List<CandidateNode> findGreedyTimeAwareOrder(DayWindow dw, List<CandidateNode> nodes,
                                                         double anchorLat, double anchorLng) {
        List<CandidateNode> remaining = new ArrayList<>(nodes);
        List<CandidateNode> ordered = new ArrayList<>(nodes.size());
        int clockMin = dw.startMin();
        double curLat = anchorLat;
        double curLng = anchorLng;

        while (!remaining.isEmpty()) {
            int bestIdx = 0;
            double bestCost = Double.POSITIVE_INFINITY;
            for (int i = 0; i < remaining.size(); i++) {
                CandidateNode c = remaining.get(i);
                double legKm = c.validGeo ? PoiRoleClassifier.haversineKm(curLat, curLng, c.lat, c.lng) : 2.0;
                int commuteMin = Math.max(10, (int) Math.round(legKm * 1.25 / 32.0 * 60.0));
                int arrival = clockMin + commuteMin;
                double cost = legKm * 1.4 + slotMismatchPenalty(c, arrival);
                if (dw.hasEndHub() && c.validGeo) {
                    cost -= 0.3 * PoiRoleClassifier.haversineKm(c.lat, c.lng, dw.endLat(), dw.endLng());
                }
                if (cost < bestCost) {
                    bestCost = cost;
                    bestIdx = i;
                }
            }
            CandidateNode chosen = remaining.remove(bestIdx);
            ordered.add(chosen);
            double legKm = chosen.validGeo ? PoiRoleClassifier.haversineKm(curLat, curLng, chosen.lat, chosen.lng) : 2.0;
            clockMin += Math.max(10, (int) Math.round(legKm * 1.25 / 32.0 * 60.0)) + chosen.durationMin;
            if (chosen.validGeo) {
                curLat = chosen.lat;
                curLng = chosen.lng;
            }
        }
        return ordered;
    }

    private CandidateNode buildPinnedNode(PlanItem item, KbCityGuideEntry matchedKb,
                                          List<DayWindow> dayWindows, PoiContextScoringEngine.TagSnapshot tagSnapshot,
                                          double anchorLat, double anchorLng,
                                          double cityLat, double cityLng, boolean scenicAnchor,
                                          List<String> highlights, Set<String> travelerTags) {
        int dayCount = dayWindows.size();
        double[] scores = new double[dayCount];
        boolean[] blocked = new boolean[dayCount];
        if (matchedKb != null) {
            for (int d = 0; d < dayCount; d++) {
                PoiContextScoringEngine.PoiScoreResult r = scoringEngine.score(matchedKb, tagSnapshot, dayWindows.get(d).dayCtx());
                scores[d] = r.score();
                blocked[d] = r.blocked();
            }
        } else {
            Arrays.fill(scores, 80.0);
        }
        PoiRole role;
        String poiType = PoiType.normalize(item.getPoiType(), item.getType());
        if (matchedKb != null) {
            role = roleClassifier.classify(matchedKb, highlights, travelerTags);
        } else if (PoiType.FOOD_LANDMARK.name().equals(poiType) || "FOOD".equalsIgnoreCase(item.getType())) {
            Integer cm = parseClockOrNull(item.getStartsAt());
            role = (cm != null && cm < 15 * 60) ? PoiRole.FOOD_LUNCH : PoiRole.FOOD_DINNER;
        } else {
            role = PoiRole.CORE;
        }
        int dur = item.getDurationMin() != null && item.getDurationMin() >= 20 ? item.getDurationMin() : 90;
        boolean validGeo = item.getLatitude() != null && item.getLongitude() != null
                && (Math.abs(item.getLatitude()) > 0.01 || Math.abs(item.getLongitude()) > 0.01)
                && PoiRoleClassifier.haversineKm(cityLat, cityLng, item.getLatitude(), item.getLongitude()) <= (scenicAnchor ? 450.0 : 420.0);
        double lat = validGeo ? item.getLatitude() : anchorLat;
        double lng = validGeo ? item.getLongitude() : anchorLng;
        double distFromAnchorKm = validGeo ? PoiRoleClassifier.haversineKm(anchorLat, anchorLng, lat, lng) : 0.0;
        boolean remote = validGeo && (dur >= 240 || distFromAnchorKm >= 25.0);
        boolean strictlyNight = matchedKb != null && roleClassifier.isStrictlyNightPrimary(matchedKb);
        boolean indoor = matchedKb != null && roleClassifier.isIndoorType(matchedKb);
        String preferredSlot = matchedKb != null
                ? roleClassifier.normalizeSlot(matchedKb.getBestTimeSlot(), poiType)
                : roleClassifier.normalizeSlot(null, poiType);

        PoiRoleClassifier.OpenWindow openWindow = matchedKb != null
                ? roleClassifier.resolveOpenWindow(matchedKb)
                : new PoiRoleClassifier.OpenWindow(8 * 60, 21 * 60, 22 * 60 + 30);
        PoiRoleClassifier.GravityTier gravity = roleClassifier.classifyGravity(dur, distFromAnchorKm);
        int intensity = (matchedKb != null && matchedKb.getPhysicalIntensity() != null) ? matchedKb.getPhysicalIntensity() : 2;
        Integer altitudeM = matchedKb != null ? matchedKb.getAltitudeM() : null;

        return new CandidateNode(matchedKb, item, role, poiType, preferredSlot, dur,
                validGeo, lat, lng, distFromAnchorKm, remote, strictlyNight, indoor,
                openWindow, gravity, intensity, altitudeM,
                true, parseClockOrNull(item.getStartsAt()),
                scores, blocked, 999.0, 999.0, true);
    }

    private double computeCommuteEfficiencyScore(double score, double distFromAnchorKm, int dayCount, boolean highlighted) {
        int roundTripMin = distFromAnchorKm >= 15.0
                ? 2 * PoiRoleClassifier.estimateTransitMinutes(distFromAnchorKm)
                : 15;
        double transitWeight = (dayCount <= 1) ? 0.32 : (dayCount == 2 ? 0.22 : 0.12);
        double excessTransit = Math.max(0.0, roundTripMin - 40.0);
        return score - excessTransit * transitWeight + (highlighted ? 20.0 : 0.0);
    }

    private boolean isClosedOnDate(LocalDate date, String closedWeekdays) {
        if (date == null || closedWeekdays == null || closedWeekdays.isBlank()) {
            return false;
        }
        java.time.DayOfWeek dow = date.getDayOfWeek();
        String code3 = switch (dow) {
            case MONDAY -> "MON";
            case TUESDAY -> "TUE";
            case WEDNESDAY -> "WED";
            case THURSDAY -> "THU";
            case FRIDAY -> "FRI";
            case SATURDAY -> "SAT";
            case SUNDAY -> "SUN";
        };
        String num = String.valueOf(dow.getValue());
        for (String token : closedWeekdays.toUpperCase(Locale.ROOT).split("[,;\\s/]+")) {
            String t = token.trim();
            if (t.equals(code3) || t.equals(num) || t.equals(dow.name())) {
                return true;
            }
        }
        return false;
    }

    private boolean hasTravelerTrait(Set<String> travelerTags, Set<String> keywords) {
        if (travelerTags == null || travelerTags.isEmpty()) return false;
        for (String t : travelerTags) {
            if (t == null) continue;
            if (keywords.contains(t.trim().toUpperCase(Locale.ROOT)) || keywords.contains(t.trim())) {
                return true;
            }
        }
        return false;
    }

    private long countPinnedCores(List<CandidateNode> nodes) {
        return nodes.stream().filter(n -> n.locked && (n.role == PoiRole.CORE || n.role == PoiRole.SATELLITE_CHECKIN)).count();
    }

    private boolean canFitInCluster(List<CandidateNode> cluster, CandidateNode candidate,
                                    int cap, int budgetMin, double anchorLat, double anchorLng) {
        if (cluster.size() >= cap) return false;
        // At most 1 FULL_DAY_ANCHOR per day; and a heavy full-day anchor (>= 35km or >= 360m) doesn't accept heavy co-stops
        boolean hasFullDay = cluster.stream().anyMatch(n -> n.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR);
        if (hasFullDay && (candidate.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR || candidate.durationMin > 120)) {
            return false;
        }
        if (candidate.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR
                && cluster.stream().anyMatch(n -> n.durationMin > 120)) {
            return false;
        }
        int currentEst = estimateClusterMinutes(cluster, anchorLat, anchorLng);
        int extra = candidate.durationMin + 25;
        return cluster.isEmpty() || (currentEst + extra <= budgetMin + 45);
    }

    private boolean fitsBudgetAfterEdit(List<CandidateNode> cluster, int budgetMin, double anchorLat, double anchorLng) {
        return cluster.size() <= 1 || estimateClusterMinutes(cluster, anchorLat, anchorLng) <= budgetMin + 45;
    }

    private int estimateClusterMinutes(List<CandidateNode> cluster, double anchorLat, double anchorLng) {
        if (cluster.isEmpty()) return 0;
        int total = 0;
        double curLat = anchorLat;
        double curLng = anchorLng;
        for (CandidateNode n : cluster) {
            double legKm = n.validGeo ? PoiRoleClassifier.haversineKm(curLat, curLng, n.lat, n.lng) : 3.0;
            total += PoiRoleClassifier.estimateTransitMinutes(legKm) + n.durationMin;
            if (n.validGeo) {
                curLat = n.lat;
                curLng = n.lng;
            }
        }
        // Return leg back to hotel / anchor
        double backKm = PoiRoleClassifier.haversineKm(curLat, curLng, anchorLat, anchorLng);
        if (backKm >= 15.0) {
            total += PoiRoleClassifier.estimateTransitMinutes(backKm);
        }
        return total;
    }

    private double totalClusterCost(List<List<CandidateNode>> clusters, double anchorLat, double anchorLng) {
        double cost = 0.0;
        for (List<CandidateNode> cluster : clusters) {
            List<CandidateNode> geo = cluster.stream().filter(n -> n.validGeo).toList();
            if (geo.size() >= 2) {
                double pairSum = 0.0;
                int pairs = 0;
                for (int i = 0; i < geo.size(); i++) {
                    for (int j = i + 1; j < geo.size(); j++) {
                        pairSum += PoiRoleClassifier.haversineKm(geo.get(i).lat, geo.get(i).lng, geo.get(j).lat, geo.get(j).lng);
                        pairs++;
                    }
                }
                cost += (pairSum / pairs) * geo.size();
            }
            long fullDayCount = cluster.stream().filter(n -> n.gravity == PoiRoleClassifier.GravityTier.FULL_DAY_ANCHOR).count();
            if (fullDayCount >= 2) {
                cost += 500.0 * (fullDayCount - 1);
            }
            long remoteCount = cluster.stream().filter(n -> n.remoteDayTrip).count();
            if (remoteCount >= 2) {
                cost += 200.0 * (remoteCount - 1);
            }
            // Anti-fatigue / diversity penalty for 3+ identical POI types on the same day
            Map<String, Integer> typeCounts = new HashMap<>();
            for (CandidateNode n : cluster) {
                typeCounts.merge(n.poiType, 1, Integer::sum);
            }
            for (int cnt : typeCounts.values()) {
                if (cnt >= 3) {
                    cost += 12.0 * (cnt - 2);
                }
            }
        }
        return cost;
    }

    private double minDistToCorridor(CandidateNode cand, List<CandidateNode> corridorNodes,
                                     double anchorLat, double anchorLng) {
        if (!cand.validGeo) return 0.0;
        double min = Double.POSITIVE_INFINITY;
        for (CandidateNode n : corridorNodes) {
            if (!n.validGeo) continue;
            double d = PoiRoleClassifier.haversineKm(cand.lat, cand.lng, n.lat, n.lng);
            if (d < min) min = d;
        }
        if (Double.isInfinite(min)) {
            return PoiRoleClassifier.haversineKm(cand.lat, cand.lng, anchorLat, anchorLng);
        }
        return min;
    }

    private double[] computeGeoCentroid(List<CandidateNode> nodes) {
        double sumLat = 0.0, sumLng = 0.0;
        int cnt = 0;
        for (CandidateNode n : nodes) {
            if (n.validGeo) {
                sumLat += n.lat;
                sumLng += n.lng;
                cnt++;
            }
        }
        return cnt == 0 ? null : new double[]{sumLat / cnt, sumLng / cnt};
    }

    private void updateSeedCentroid(List<CandidateNode> cluster, int idx,
                                    double[] seedLat, double[] seedLng, boolean[] hasSeed) {
        double[] c = computeGeoCentroid(cluster);
        if (c != null) {
            seedLat[idx] = c[0];
            seedLng[idx] = c[1];
            hasSeed[idx] = true;
        }
    }

    private int[] solveExactAssignment(double[][] cost) {
        int n = cost.length;
        int[] perm = new int[n];
        for (int i = 0; i < n; i++) perm[i] = i;
        int[] best = perm.clone();
        double[] bestVal = {Double.POSITIVE_INFINITY};
        permuteAssignment(perm, 0, cost, best, bestVal);
        return best;
    }

    private void permuteAssignment(int[] perm, int pos, double[][] cost, int[] best, double[] bestVal) {
        if (pos == perm.length) {
            double sum = 0.0;
            for (int i = 0; i < perm.length; i++) sum += cost[i][perm[i]];
            if (sum < bestVal[0]) {
                bestVal[0] = sum;
                System.arraycopy(perm, 0, best, 0, perm.length);
            }
            return;
        }
        for (int i = pos; i < perm.length; i++) {
            swap(perm, pos, i);
            permuteAssignment(perm, pos + 1, cost, best, bestVal);
            swap(perm, pos, i);
        }
    }

    private int[] solveGreedyAssignment(double[][] cost) {
        int n = cost.length;
        int[] res = new int[n];
        boolean[] usedCol = new boolean[n];
        for (int r = 0; r < n; r++) {
            int bestC = 0;
            double bestVal = Double.POSITIVE_INFINITY;
            for (int c = 0; c < n; c++) {
                if (!usedCol[c] && cost[r][c] < bestVal) {
                    bestVal = cost[r][c];
                    bestC = c;
                }
            }
            usedCol[bestC] = true;
            res[r] = bestC;
        }
        return res;
    }

    private void swap(int[] a, int i, int j) {
        int t = a[i];
        a[i] = a[j];
        a[j] = t;
    }

    private String clockToSlotCode(int minutesOfDay) {
        int h = minutesOfDay / 60;
        if (h < 11) return "MORNING";
        if (h < 13) return "LUNCH";
        if (h < 17) return "AFTERNOON";
        if (h < 18) return "EVENING";
        if (h < 20) return "DINNER";
        return "NIGHT";
    }

    private Integer parseClockOrNull(String clock) {
        if (clock == null || !clock.contains(":")) return null;
        try {
            String[] p = clock.trim().split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception ex) {
            return null;
        }
    }
}
