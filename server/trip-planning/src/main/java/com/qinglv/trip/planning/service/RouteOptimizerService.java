package com.qinglv.trip.planning.service;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.TransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbDynamicAdvisory;
import com.qinglv.trip.planning.domain.model.BudgetBreakdown;
import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.quality.BookingLeadTimeGuardService;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import com.qinglv.trip.planning.quality.PlanQualityGateService;
import com.qinglv.trip.planning.quality.RouteRecommendationScorer;
import com.qinglv.trip.planning.routing.HeldKarpMultiModalSolver;
import com.qinglv.trip.planning.routing.MultiModalEdge;
import com.qinglv.trip.planning.routing.MultiModalGraph;
import com.qinglv.trip.planning.routing.MultiModalGraphBuilder;
import com.qinglv.trip.planning.routing.ParetoRoutePruner;
import com.qinglv.trip.planning.routing.RouteObjectiveStrategy;
import com.qinglv.trip.planning.routing.SolvedMultiModalRoute;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RouteOptimizerService {

    private final MapGateway mapGateway;
    private final TransportGateway transportGateway;
    private final CityHubService cityHubService;
    private final CityMasterService cityMasterService;
    private final DynamicIntelligenceService intelligenceService;
    private final TripThemeResolverService themeResolver;
    private final MultiModalGraphBuilder graphBuilder;
    private final HeldKarpMultiModalSolver multiModalSolver;
    private final ParetoRoutePruner paretoPruner;
    private final List<RouteObjectiveStrategy> objectiveStrategies;
    private final CityDynamicHeatService cityDynamicHeatService;
    private final CorridorCityDiscoveryService corridorDiscoveryService;
    private final EntityGroundingService entityGroundingService;
    private final PlaceConsolidationService placeConsolidationService;
    private final BookingLeadTimeGuardService bookingLeadTimeGuardService;
    private final PlanQualityGateService planQualityGateService;
    private final RouteRecommendationScorer recommendationScorer;
    private final JdbcTemplate jdbcTemplate;

    private List<String> extractTravelerTags(TravelIntent intent) {
        if (intent == null) return List.of();
        LinkedHashSet<String> tags = new LinkedHashSet<>();
        if (intent.getInterests() != null) {
            for (String raw : intent.getInterests()) {
                if (raw == null || raw.isBlank()) continue;
                String t = raw.trim();
                if (t.contains("老人") || t.contains("父母") || t.contains("长辈") || "SENIOR".equalsIgnoreCase(t)) {
                    tags.add("SENIOR");
                }
                if (t.contains("亲子") || t.contains("小孩") || t.contains("带娃") || t.contains("儿童") || "FAMILY_KIDS".equalsIgnoreCase(t)) {
                    tags.add("FAMILY_KIDS");
                }
                if (t.contains("摄影") || t.contains("拍照") || t.contains("出片") || "PHOTO".equalsIgnoreCase(t)) {
                    tags.add("PHOTO");
                }
                if (t.contains("省钱") || t.contains("穷游") || t.contains("性价比") || "BUDGET".equalsIgnoreCase(t)) {
                    tags.add("BUDGET");
                }
            }
        }
        return new ArrayList<>(tags);
    }

    /**
     * Pure geometric detection of dispersed multi-anchor regions (zero hardcoded city names):
     * if >= 3 of Top-4 AUTO_PLAN POIs are route anchors >= 35km from city center with pairwise span >= 60km,
     * decompose into sequential SCENIC_ANCHOR stops ordered from origin.
     */
    private List<String> tryDecomposeDispersedRegion(String cityName, int totalDays, String originName) {
        try {
            Optional<KbCityProfile> cityOpt = cityMasterService.findByName(cityName);
            if (cityOpt.isEmpty() || cityOpt.get().getLatitude() == null || cityOpt.get().getLongitude() == null) {
                return List.of();
            }
            KbCityProfile city = cityOpt.get();
            List<Map<String, Object>> topRows = jdbcTemplate.queryForList("""
                    SELECT anchor_name, title, is_route_anchor, latitude, longitude, base_score
                    FROM kb_city_guide_entry
                    WHERE city_id = ? AND enabled = 1 AND category <> 'HOTEL_ZONE'
                      AND (recommend_tier = 'AUTO_PLAN' OR recommend_tier IS NULL)
                      AND latitude IS NOT NULL AND longitude IS NOT NULL
                    ORDER BY base_score DESC
                    LIMIT 4
                    """, city.getId());
            if (topRows.size() < 3) return List.of();

            List<Map<String, Object>> dispersedAnchors = new ArrayList<>();
            for (Map<String, Object> r : topRows) {
                Object anchorFlag = r.get("is_route_anchor");
                boolean isAnchor = (anchorFlag instanceof Boolean b && b)
                        || (anchorFlag instanceof Number n && n.intValue() == 1);
                String anchorName = r.get("anchor_name") != null ? String.valueOf(r.get("anchor_name")).trim() : "";
                if (!isAnchor || anchorName.isBlank()) continue;
                double lat = ((Number) r.get("latitude")).doubleValue();
                double lng = ((Number) r.get("longitude")).doubleValue();
                double distFromCenter = haversineKm(city.getLatitude(), city.getLongitude(), lat, lng);
                if (distFromCenter >= 35.0) {
                    dispersedAnchors.add(r);
                }
            }
            if (dispersedAnchors.size() < 3) return List.of();

            double maxPairSpan = 0.0;
            for (int i = 0; i < dispersedAnchors.size(); i++) {
                double lat1 = ((Number) dispersedAnchors.get(i).get("latitude")).doubleValue();
                double lng1 = ((Number) dispersedAnchors.get(i).get("longitude")).doubleValue();
                for (int j = i + 1; j < dispersedAnchors.size(); j++) {
                    double lat2 = ((Number) dispersedAnchors.get(j).get("latitude")).doubleValue();
                    double lng2 = ((Number) dispersedAnchors.get(j).get("longitude")).doubleValue();
                    maxPairSpan = Math.max(maxPairSpan, haversineKm(lat1, lng1, lat2, lng2));
                }
            }
            if (maxPairSpan < 60.0) return List.of();

            int targetStopCount = Math.min(dispersedAnchors.size(), Math.max(2, Math.min(3, totalDays)));
            List<Map<String, Object>> chosen = new ArrayList<>(dispersedAnchors.subList(0, targetStopCount));
            // Order greedily starting from origin city coordinates so loop flows sequentially without backtracking
            Optional<KbCityProfile> origOpt = originName != null ? cityMasterService.findByName(originName) : Optional.empty();
            double curLat = origOpt.map(KbCityProfile::getLatitude).orElse(city.getLatitude());
            double curLng = origOpt.map(KbCityProfile::getLongitude).orElse(city.getLongitude());
            List<String> orderedNames = new ArrayList<>();
            while (!chosen.isEmpty()) {
                int bestIdx = 0;
                double bestD = Double.POSITIVE_INFINITY;
                for (int i = 0; i < chosen.size(); i++) {
                    double lat = ((Number) chosen.get(i).get("latitude")).doubleValue();
                    double lng = ((Number) chosen.get(i).get("longitude")).doubleValue();
                    double d = haversineKm(curLat, curLng, lat, lng);
                    if (d < bestD) {
                        bestD = d;
                        bestIdx = i;
                    }
                }
                Map<String, Object> next = chosen.remove(bestIdx);
                orderedNames.add(String.valueOf(next.get("anchor_name")).trim());
                curLat = ((Number) next.get("latitude")).doubleValue();
                curLng = ((Number) next.get("longitude")).doubleValue();
            }
            return orderedNames;
        } catch (Exception ignored) {
            return List.of();
        }
    }

    public List<PlanPayload> generateCandidates(TravelIntent intent, int intentVersion) {
        return generateCandidates(intent, intentVersion, null);
    }

    public List<PlanPayload> generateCandidates(TravelIntent intent, int intentVersion,
                                                java.util.function.BiConsumer<String, String> stageCallback) {
        notifyStage(stageCallback, "VERIFY_PLACES", "正在核实出发地、必去节点与顺路候选");
        String originName = intent.getOrigin();
        // Defensive guardrail: never allow a province name (e.g. "山西") to become an ORIGIN node on the map
        if (originName != null && !originName.isBlank()) {
            List<KbCityProfile> originAsProvince = cityMasterService.findEnabledByProvince(originName);
            if (originAsProvince.size() >= 2) {
                originName = originAsProvince.get(0).getCityName();
            }
        }
        List<String> rawMustVisit = intent.getMustVisit() == null ? List.of() : intent.getMustVisit();
        int totalDays = intent.getDays() != null ? intent.getDays() : 5;
        int travelers = intent.getTravelers() != null ? intent.getTravelers() : 1;
        boolean roundTrip = !"OPEN_JAW".equalsIgnoreCase(intent.getReturnMode());
        String fixedEndCity = roundTrip ? null : intent.getEndCity();
        List<String> forbidden = intent.getForbiddenModes() == null ? List.of() : intent.getForbiddenModes();
        List<String> preferred = intent.getPreferredModes() == null ? List.of() : intent.getPreferredModes();
        boolean allowFlight = !forbidden.contains("FLIGHT") && (preferred.isEmpty() || preferred.contains("FLIGHT"));
        boolean allowRail = !forbidden.contains("RAIL") && !forbidden.contains("HSR")
                && (preferred.isEmpty() || preferred.contains("HSR") || preferred.contains("INTERCITY") || preferred.contains("TRAIN"));
        boolean allowDrive = !forbidden.contains("DRIVE") && (preferred.isEmpty() || preferred.contains("DRIVE"));

        List<PlanPayload> candidates = new ArrayList<>();

        // 0. DB-First Province Decomposition: look up tourist cities of the province directly from kb_city_profile!
        List<String> cleanedMustVisit = new ArrayList<>();
        List<KbCityProfile> detectedProvinceCities = List.of();
        for (String item : rawMustVisit) {
            if (item == null || item.isBlank()) continue;
            List<KbCityProfile> provinceCities = cityMasterService.findEnabledByProvince(item);
            // Only treat as a province if DB has multiple cities under this province (excludes direct municipalities like 北京/上海/重庆)
            if (provinceCities.size() >= 2) {
                detectedProvinceCities = provinceCities;
            } else {
                cleanedMustVisit.add(item.trim());
            }
        }
        if (!detectedProvinceCities.isEmpty() && cleanedMustVisit.isEmpty()) {
            notifyStage(stageCallback, "QUERY_TRANSPORT", "正在查询城际高铁/航班时刻与实时票价");
            List<List<String>> expandedProvinceRoutes = buildDynamicProvinceCombos(originName, detectedProvinceCities, totalDays);
            int idx = 0;
            for (List<String> cityCombo : expandedProvinceRoutes) {
                idx++;
                // Solve multi-modal graph (jointly optimizes city visiting order + per-leg transport mode!)
                List<SolvedMultiModalRoute> solvedList = solveMultiModalCandidates(originName, cityCombo, forbidden, preferred, roundTrip, fixedEndCity, idx == 1 ? 3 : 2);
                for (SolvedMultiModalRoute solved : solvedList) {
                    candidates.add(assemblePlanFromSolvedRoute(solved, originName, totalDays, roundTrip, intent, intentVersion, travelers));
                }
            }
            notifyStage(stageCallback, "OPTIMIZE_ROUTES", "正在多目标求解顺路组合与预算评估");
            List<PlanPayload> ranked = recommendationScorer.scoreAndRank(
                    pruneAndSort(planQualityGateService.filterAndAudit(candidates, intent)), intent);
            notifyStage(stageCallback, "BUILD_CANDIDATES", "正在组装结构化方案卡片");
            return ranked;
        }

        // 0.5 Dispersed Multi-Anchor Region Auto-Decomposition (e.g., Gannan / Chuanxi / Yili):
        // When a single destination's Top-4 POIs are geographically dispersed (>35km from center & >60km span)
        // and marked as is_route_anchor=1, decompose into sequential SCENIC_ANCHOR stops so each stays overnight locally.
        if (cleanedMustVisit.size() == 1 && totalDays >= 2) {
            List<String> decomposedAnchors = tryDecomposeDispersedRegion(cleanedMustVisit.get(0), totalDays, originName);
            if (decomposedAnchors.size() >= 2) {
                cleanedMustVisit = decomposedAnchors;
            }
        }

        // 1. Pool A — Primary Multi-Modal Direct / Multi-City Solver (keeps all valid Flight/HSR/Train variants)
        notifyStage(stageCallback, "QUERY_TRANSPORT", "正在查询城际高铁/航班时刻与实时票价");
        List<SolvedMultiModalRoute> solvedPrimary = solveMultiModalCandidates(originName, cleanedMustVisit, forbidden, preferred, roundTrip, fixedEndCity, 5);
        for (SolvedMultiModalRoute solved : solvedPrimary) {
            candidates.add(assemblePlanFromSolvedRoute(solved, originName, totalDays, roundTrip, intent, intentVersion, travelers));
        }

        // Pool A (Self-Drive Lower-Priority Option): NEVER silently exclude DRIVE when user did not forbid it
        // and road distance is reasonable (<= 1350km); RouteRecommendationScorer ranks it based on user's drive affinity.
        List<String> optimizedMustVisit = solvedPrimary.isEmpty()
                ? optimizeCityOrder(originName, cleanedMustVisit, roundTrip)
                : solvedPrimary.get(0).orderedCities();
        double primaryDistKm = estimatePrimaryDistanceKm(originName, optimizedMustVisit);
        boolean alreadyHasPureDrive = candidates.stream().anyMatch(p -> p.getLegs() != null && !p.getLegs().isEmpty()
                && p.getLegs().stream().allMatch(l -> "DRIVE".equalsIgnoreCase(l.getMode())));
        if (allowDrive && !alreadyHasPureDrive && preferred.isEmpty() && primaryDistKm > 0 && primaryDistKm <= 1350.0) {
            List<SolvedMultiModalRoute> driveSolved = solveMultiModalCandidates(
                    originName, cleanedMustVisit, forbidden, List.of("DRIVE"), roundTrip, fixedEndCity, 1);
            for (SolvedMultiModalRoute ds : driveSolved) {
                SolvedMultiModalRoute relabeled = new SolvedMultiModalRoute(
                        "SELF_DRIVE_ALT", "自驾备选", false,
                        ds.orderedCities(), ds.legs(), ds.totalDoorToDoorMinutes(),
                        ds.totalEffectiveCost(), ds.totalFatigue(), 0);
                candidates.add(assemblePlanFromSolvedRoute(relabeled, originName, totalDays, roundTrip, intent, intentVersion, travelers));
            }
        }

        // 2. Pool B — Destination-Cluster Neighbor Expansion (within 260km of destination, e.g. 威海 -> 烟台/青岛)
        notifyStage(stageCallback, "OPTIMIZE_ROUTES", "正在计算同片区联游、顺路串联与综合评分");
        Set<String> coveredParents = placeConsolidationService.resolveCoveredParentCities(cleanedMustVisit);
        List<String> effectiveExcluded = new ArrayList<>(intent.getExcluded() == null ? List.of() : intent.getExcluded());
        effectiveExcluded.addAll(coveredParents);
        if (cleanedMustVisit.size() == 1 && totalDays >= 4) {
            List<String> destNeighbors = findDestinationClusterNeighbors(
                    originName, cleanedMustVisit.get(0), effectiveExcluded, 2);
            for (String neighbor : destNeighbors) {
                List<String> clusterCombo = List.of(cleanedMustVisit.get(0), neighbor);
                List<SolvedMultiModalRoute> solvedCluster = solveMultiModalCandidates(
                        originName, clusterCombo, forbidden, preferred, roundTrip, fixedEndCity, 1);
                for (SolvedMultiModalRoute solved : solvedCluster) {
                    SolvedMultiModalRoute relabeled = new SolvedMultiModalRoute(
                            "CLUSTER_" + solved.strategyCode(), "同片区联游", solved.budgetOptimized(),
                            solved.orderedCities(), solved.legs(), solved.totalDoorToDoorMinutes(),
                            solved.totalEffectiveCost(), solved.totalFatigue(), solved.sleeperNightsSaved());
                    candidates.add(assemblePlanFromSolvedRoute(relabeled, originName, totalDays, roundTrip, intent, intentVersion, travelers));
                }
            }
        }

        // 3. Pool C — En-Route Corridor Expansion (e.g. 西安 -> 洛阳 -> 威海)
        List<PlaceCandidate> enRouteCities = findEnRouteCities(originName, optimizedMustVisit, effectiveExcluded, 2);

        if (cleanedMustVisit.size() <= 2 && !enRouteCities.isEmpty() && totalDays >= 4) {
            List<String> expanded = new ArrayList<>(cleanedMustVisit);
            expanded.add(enRouteCities.get(0).getName());
            List<SolvedMultiModalRoute> solvedExpanded = solveMultiModalCandidates(originName, expanded, forbidden, preferred, roundTrip, fixedEndCity, 2);
            for (SolvedMultiModalRoute solved : solvedExpanded) {
                SolvedMultiModalRoute relabeled = new SolvedMultiModalRoute(
                        "EN_ROUTE_" + solved.strategyCode(), "顺路串联", solved.budgetOptimized(),
                        solved.orderedCities(), solved.legs(), solved.totalDoorToDoorMinutes(),
                        solved.totalEffectiveCost(), solved.totalFatigue(), solved.sleeperNightsSaved());
                candidates.add(assemblePlanFromSolvedRoute(relabeled, originName, totalDays, roundTrip, intent, intentVersion, travelers));
            }
        }

        if (cleanedMustVisit.size() == 1 && enRouteCities.size() >= 2 && totalDays >= 6) {
            List<String> loopCities = new ArrayList<>(cleanedMustVisit);
            loopCities.add(enRouteCities.get(0).getName());
            loopCities.add(enRouteCities.get(1).getName());
            List<SolvedMultiModalRoute> solvedLoop = solveMultiModalCandidates(originName, loopCities, forbidden, preferred, roundTrip, fixedEndCity, 2);
            for (SolvedMultiModalRoute solved : solvedLoop) {
                SolvedMultiModalRoute relabeled = new SolvedMultiModalRoute(
                        "REGIONAL_LOOP_" + solved.strategyCode(), "多城环线", solved.budgetOptimized(),
                        solved.orderedCities(), solved.legs(), solved.totalDoorToDoorMinutes(),
                        solved.totalEffectiveCost(), solved.totalFatigue(), solved.sleeperNightsSaved());
                candidates.add(assemblePlanFromSolvedRoute(relabeled, originName, totalDays, roundTrip, intent, intentVersion, travelers));
            }
        }

        if (cleanedMustVisit.size() == 1 && allowFlight && allowRail && primaryDistKm >= 550 && !enRouteCities.isEmpty()) {
            List<PlanNode> baseNodes = buildBaseNodes(originName, optimizedMustVisit, totalDays, roundTrip);
            PlaceCandidate hubCity = enRouteCities.get(0);
            List<PlanNode> airRailNodes = insertEnRouteNodes(baseNodes, List.of(hubCity), totalDays, true);
            candidates.add(assemblePlan(
                    "AIR_RAIL_HUB", "空铁联运",
                    "先飞" + hubCity.getName() + "大枢纽再转城际高铁，兼顾速度与性价比。",
                    airRailNodes, intent, intentVersion, travelers,
                    TransportProfile.AIR_RAIL_HYBRID, 0,
                    List.of("FLIGHT", "HSR", "AIR_RAIL", "TRANSFER")
            ));
        }

        notifyStage(stageCallback, "BUILD_CANDIDATES", "正在执行路线质检并组装方案卡片");
        return recommendationScorer.scoreAndRank(
                pruneAndSort(planQualityGateService.filterAndAudit(candidates, intent)), intent);
    }

    private void notifyStage(java.util.function.BiConsumer<String, String> cb, String stage, String message) {
        if (cb != null) {
            cb.accept(stage, message);
        }
    }

    /**
     * Pool B: Finds top popular neighbor cities within 260km of the destination
     * (e.g. 威海 -> 烟台/青岛, 厦门 -> 泉州, 大理 -> 丽江) for same-region multi-city combos.
     */
    private List<String> findDestinationClusterNeighbors(String origin, String dest, List<String> excluded, int limit) {
        Optional<EntityGroundingService.GroundedCity> destOpt = entityGroundingService.ground(dest);
        if (destOpt.isEmpty()) return List.of();
        EntityGroundingService.GroundedCity d = destOpt.get();
        Set<String> skip = new LinkedHashSet<>();
        if (excluded != null) skip.addAll(excluded);
        if (origin != null) skip.add(origin);
        skip.add(d.cityName());

        return cityMasterService.listAllEnabled().stream()
                .filter(c -> c.getLatitude() != null && c.getLongitude() != null)
                .filter(c -> !skip.contains(c.getCityName()))
                .filter(c -> haversineKm(d.latitude(), d.longitude(), c.getLatitude(), c.getLongitude()) <= 260.0)
                .sorted(Comparator
                        .comparingInt((KbCityProfile c) -> (d.province() != null && d.province().equals(c.getProvince())) ? 0 : 1)
                        .thenComparing(Comparator.comparingInt((KbCityProfile c) -> c.getPopularScore() != null ? c.getPopularScore() : 70).reversed()))
                .limit(limit)
                .map(KbCityProfile::getCityName)
                .toList();
    }

    /**
     * Builds the MultiModalGraph once and runs all pluggable RouteObjectiveStrategy strategies
     * plus a K-Shortest edge-penalty pass to discover alternative city orders and mixed-mode combos.
     */
    private List<SolvedMultiModalRoute> solveMultiModalCandidates(String originName,
                                                                  List<String> destinations,
                                                                  List<String> forbiddenModes,
                                                                  List<String> preferredModes,
                                                                  boolean roundTrip,
                                                                  String fixedEndCity,
                                                                  int maxResults) {
        if (destinations == null || destinations.isEmpty()) {
            return List.of();
        }
        MultiModalGraph graph = graphBuilder.build(originName, destinations, forbiddenModes, preferredModes);
        int fixedEndIdx = -1;
        if (!roundTrip && fixedEndCity != null && !fixedEndCity.isBlank()) {
            for (int i = 1; i < graph.nodeCount(); i++) {
                String cn = graph.cityName(i);
                if (cn != null && (cn.equals(fixedEndCity) || cn.contains(fixedEndCity) || fixedEndCity.contains(cn))) {
                    fixedEndIdx = i - 1;
                    break;
                }
            }
        }
        List<RouteObjectiveStrategy> sortedStrategies = objectiveStrategies.stream()
                .sorted(Comparator.comparingInt(RouteObjectiveStrategy::priority))
                .toList();

        List<SolvedMultiModalRoute> rawSolved = new ArrayList<>();
        Set<String> primaryEdgePenalties = new LinkedHashSet<>();

        for (RouteObjectiveStrategy strategy : sortedStrategies) {
            multiModalSolver.solve(graph, strategy, roundTrip, Set.of(), fixedEndIdx).ifPresent(solved -> {
                rawSolved.add(solved);
                if (primaryEdgePenalties.isEmpty()) {
                    for (MultiModalEdge e : solved.legs()) {
                        primaryEdgePenalties.add(HeldKarpMultiModalSolver.edgeKey(e));
                    }
                }
            });
        }

        // K-Shortest Diversity Pass: penalize the primary route's edges to surface genuine alternative orders/mode mixes
        if (!primaryEdgePenalties.isEmpty() && !sortedStrategies.isEmpty()) {
            RouteObjectiveStrategy primaryObj = sortedStrategies.get(0);
            multiModalSolver.solve(graph, primaryObj, roundTrip, primaryEdgePenalties, fixedEndIdx).ifPresent(alt -> {
                rawSolved.add(new SolvedMultiModalRoute(
                        "ALT_MIXED",
                        alt.isMixedMode() ? "备选混搭" : "备选顺序",
                        alt.budgetOptimized(),
                        alt.orderedCities(),
                        alt.legs(),
                        alt.totalDoorToDoorMinutes(),
                        alt.totalEffectiveCost(),
                        alt.totalFatigue(),
                        alt.sleeperNightsSaved()
                ));
            });
        }

        return paretoPruner.pruneAndLabel(rawSolved, maxResults);
    }

    private PlanPayload assemblePlanFromSolvedRoute(SolvedMultiModalRoute solved,
                                                    String originName,
                                                    int totalDays,
                                                    boolean roundTrip,
                                                    TravelIntent intent,
                                                    int intentVersion,
                                                    int travelers) {
        List<PlanNode> nodes = buildBaseNodes(originName, solved.orderedCities(), totalDays, roundTrip);
        // Enrich visit nodes with user-pinned POIs from PlaceConsolidationService (so route cards & daily guides honor them)
        if (intent != null && intent.getCityPinnedPois() != null && !intent.getCityPinnedPois().isEmpty()) {
            for (PlanNode node : nodes) {
                if ("ORIGIN".equals(node.getRole()) || "RETURN".equals(node.getRole())) continue;
                String parentKey = node.getParentCityName() != null ? node.getParentCityName() : node.getName();
                List<String> pinned = intent.getCityPinnedPois().get(parentKey);
                if (pinned != null && !pinned.isEmpty()) {
                    LinkedHashSet<String> mergedHighlights = new LinkedHashSet<>(pinned);
                    if (node.getHighlights() != null) {
                        mergedHighlights.addAll(node.getHighlights());
                    }
                    node.setHighlights(new ArrayList<>(mergedHighlights));
                }
            }
        }
        List<PlanLeg> legs = new ArrayList<>();
        int totalTravelMinutes = 0;
        BigDecimal transportMin = BigDecimal.ZERO;
        BigDecimal transportMax = BigDecimal.ZERO;

        for (int i = 0; i < solved.legs().size() && i < nodes.size() - 1; i++) {
            PlanNode from = nodes.get(i);
            PlanNode to = nodes.get(i + 1);
            MultiModalEdge edge = solved.legs().get(i);

            CityHubService.ResolvedHub fromHub = edge.fromHub();
            CityHubService.ResolvedHub toHub = edge.toHub();
            BigDecimal accessCost = fromHub.accessCost().add(toHub.accessCost());
            totalTravelMinutes += edge.doorToDoorMinutes();

            BigDecimal pMin = edge.fareMin();
            BigDecimal pMax = edge.fareMax();
            transportMin = transportMin.add(pMin.add(accessCost).multiply(BigDecimal.valueOf(travelers)));
            transportMax = transportMax.add(pMax.add(accessCost).multiply(BigDecimal.valueOf(travelers)));

            legs.add(PlanLeg.builder()
                    .key("l" + (i + 1))
                    .fromKey(from.getKey())
                    .toKey(to.getKey())
                    .fromName(from.getName())
                    .toName(to.getName())
                    .mode(edge.mode())
                    .fromStation(fromHub.hubName())
                    .toStation(toHub.hubName())
                    .fromHubLat(fromHub.latitude())
                    .fromHubLng(fromHub.longitude())
                    .toHubLat(toHub.latitude())
                    .toHubLng(toHub.longitude())
                    .fromAccessMin(fromHub.accessMinutes())
                    .fromAccessCost(fromHub.accessCost())
                    .toAccessMin(toHub.accessMinutes())
                    .toAccessCost(toHub.accessCost())
                    .hubNote(fromHub.formatAccessBrief() + " → " + toHub.formatAccessBrief())
                    .durationMinutes(edge.option().getDurationMinutes())
                    .transferBufferMinutes(edge.option().getTransferBufferMinutes())
                    .priceMin(pMin)
                    .priceMax(pMax)
                    .verification(edge.option().getVerification())
                    .geometryType(edge.option().getGeometryType())
                    .build());
        }

        int rooms = Math.max(1, (travelers + 1) / 2);
        BigDecimal hotelMin = BigDecimal.ZERO;
        BigDecimal hotelMax = BigDecimal.ZERO;
        BigDecimal foodMin = BigDecimal.ZERO;
        BigDecimal foodMax = BigDecimal.ZERO;
        int remainingSleeperCredit = solved.sleeperNightsSaved();
        BigDecimal tierFactor = solved.budgetOptimized() ? BigDecimal.valueOf(0.82) : BigDecimal.ONE;
        List<String> warnings = new ArrayList<>();
        int advisoryPenaltyTotal = 0;
        LocalDate refDate = parseDateOrNow(intent.getStartDate());

        for (PlanNode n : nodes) {
            if (!"VISIT".equals(n.getRole())) continue;
            String cityKey = (n.getParentCityName() != null && !n.getParentCityName().isBlank()) ? n.getParentCityName() : n.getName();
            KbCityCostProfile cost = intelligenceService.getOrDefaultCostProfile(cityKey);
            int nights = Math.max(0, n.getStayNights());
            int paidNights = nights;
            if (remainingSleeperCredit > 0 && paidNights > 0) {
                int deduct = Math.min(remainingSleeperCredit, paidNights);
                paidNights -= deduct;
                remainingSleeperCredit -= deduct;
            }
            int stayDays = Math.max(1, nights);
            hotelMin = hotelMin.add(cost.getHotelMin().multiply(tierFactor).multiply(BigDecimal.valueOf((long) paidNights * rooms)));
            hotelMax = hotelMax.add(cost.getHotelMax().multiply(tierFactor).multiply(BigDecimal.valueOf((long) paidNights * rooms)));

            BigDecimal dailyMin = cost.getFoodDailyMin().add(cost.getTicketDailyMin()).add(cost.getLocalTransitDaily()).multiply(tierFactor);
            BigDecimal dailyMax = cost.getFoodDailyMax().add(cost.getTicketDailyMax()).add(cost.getLocalTransitDaily()).multiply(tierFactor);
            foodMin = foodMin.add(dailyMin.multiply(BigDecimal.valueOf((long) stayDays * travelers)));
            foodMax = foodMax.add(dailyMax.multiply(BigDecimal.valueOf((long) stayDays * travelers)));

            for (KbDynamicAdvisory adv : intelligenceService.findActiveAdvisories(cityKey, refDate)) {
                advisoryPenaltyTotal += (adv.getScorePenalty() != null ? adv.getScorePenalty() : 20);
                warnings.add("【动态提示】" + adv.getTargetName() + "：" + adv.getSummary());
            }
            warnings.addAll(bookingLeadTimeGuardService.buildBookingWarnings(cityKey, refDate));
        }

        BudgetBreakdown budget = BudgetBreakdown.builder()
                .currency("CNY")
                .scope(travelers > 1 ? "TOTAL" : "PER_PERSON")
                .transportMin(transportMin.setScale(0, RoundingMode.HALF_UP))
                .transportMax(transportMax.setScale(0, RoundingMode.HALF_UP))
                .hotelMin(hotelMin)
                .hotelMax(hotelMax)
                .foodAndTicketMin(foodMin)
                .foodAndTicketMax(foodMax)
                .totalMin(transportMin.add(hotelMin).add(foodMin).setScale(0, RoundingMode.HALF_UP))
                .totalMax(transportMax.add(hotelMax).add(foodMax).setScale(0, RoundingMode.HALF_UP))
                .complete(true)
                .build();

        if (solved.sleeperNightsSaved() > 0) {
            warnings.add("已自动抵扣 " + solved.sleeperNightsSaved() + " 晚卧铺住宿预算");
        }
        BigDecimal effectiveBudgetMax = resolveEffectiveTotalBudgetMax(intent, travelers);
        if (effectiveBudgetMax != null && budget.getTotalMin().compareTo(effectiveBudgetMax) > 0) {
            String budgetDesc = (travelers > 1 && !"TOTAL".equalsIgnoreCase(intent.getBudgetScope()))
                    ? "人均 ¥" + intent.getBudgetMax().intValue() + "（" + travelers + "人合计 ¥" + effectiveBudgetMax.intValue() + "）"
                    : "¥" + effectiveBudgetMax.intValue();
            warnings.add("当前估算下限略高于目标预算 " + budgetDesc);
        }

        String routeSummary = nodes.stream().map(PlanNode::getName).collect(Collectors.joining(" → "));
        String modeBrief = solved.legs().stream().map(e -> modeCn(e.mode())).collect(Collectors.joining(" + "));
        String reasonSummary = "多模态最优组合（" + modeBrief + "），全程门到门约 "
                + Math.max(1, Math.round(totalTravelMinutes / 60.0)) + " 小时。";

        String startDate = intent.getStartDate();
        String endDate = intent.getEndDate();
        if (startDate != null && endDate == null) {
            endDate = LocalDate.parse(startDate).plusDays(Math.max(0, totalDays - 1)).toString();
        }

        double baseScore = switch (solved.strategyCode()) {
            case "BALANCED" -> 95.0;
            case "FASTEST" -> 93.5;
            case "CHEAPEST" -> 92.5;
            case "COMFORT" -> 92.0;
            case "ALT_MIXED" -> 91.0;
            default -> 89.5;
        };
        if (effectiveBudgetMax != null) {
            if (budget.getTotalMax().compareTo(effectiveBudgetMax) <= 0) {
                baseScore += 8.0;
            } else if (budget.getTotalMin().compareTo(effectiveBudgetMax) <= 0) {
                baseScore += 4.0;
            } else {
                baseScore -= 12.0;
            }
        }
        double finalScore = Math.max(40.0, baseScore - advisoryPenaltyTotal * 0.5);

        List<String> visitCityNames = nodes.stream().filter(n -> "VISIT".equals(n.getRole())).map(PlanNode::getName).toList();
        boolean returnsToOrigin = nodes.size() >= 2 && "RETURN".equals(nodes.get(nodes.size() - 1).getRole());
        String routeTopology = !returnsToOrigin ? "OPEN_JAW" : (visitCityNames.size() >= 2 ? "LOOP" : "OUT_AND_BACK");
        String topologyLabel = switch (routeTopology) {
            case "LOOP" -> "闭环环线";
            case "OUT_AND_BACK" -> "直达往返";
            default -> "单程顺游";
        };
        TripThemeResolverService.ResolvedTheme theme = themeResolver.resolveTheme(visitCityNames);

        return PlanPayload.builder()
                .schemaVersion(3)
                .intentVersion(intentVersion)
                .strategy(solved.strategyCode())
                .strategyLabel(solved.strategyLabel())
                .title(routeSummary)
                .routeSummary(routeSummary)
                .reasonSummary(reasonSummary)
                .tripMode(intent.isRoundTripEffective() ? "ROUND_TRIP" : "OPEN_JAW")
                .totalDays(totalDays)
                .totalNights(Math.max(1, totalDays - 1))
                .totalTravelMinutes(totalTravelMinutes)
                .transferCount(Math.max(0, legs.size() - 1))
                .paceLabel(solved.budgetOptimized() ? "高性价比" : ("RELAXED".equals(intent.getPace()) ? "轻松" : "适中"))
                .startDate(startDate)
                .endDate(endDate)
                .recommendedExtraCityCount(0)
                .score(finalScore)
                .nodes(nodes)
                .legs(legs)
                .budget(budget)
                .warnings(warnings)
                .filterTags(solved.filterTags())
                .travelerTags(extractTravelerTags(intent))
                .routeTopology(routeTopology)
                .topologyLabel(topologyLabel)
                .themeName(theme.themeName())
                .themeIllustrationUrl(theme.illustrationUrl())
                .themeColorHex(theme.accentColor())
                .verificationLabel("已核实参考")
                .build();
    }

    private String modeCn(String mode) {
        return switch (mode) {
            case "FLIGHT" -> "飞机";
            case "HSR" -> "高铁";
            case "INTERCITY" -> "城际轨交";
            case "TRAIN" -> "火车";
            case "DRIVE" -> "自驾";
            case "CHARTER" -> "包车";
            case "FERRY" -> "轮渡";
            default -> "大巴";
        };
    }

    private BigDecimal resolveEffectiveTotalBudgetMax(TravelIntent intent, int travelers) {
        if (intent == null || intent.getBudgetMax() == null) {
            return null;
        }
        int safeTravelers = Math.max(1, travelers);
        if ("TOTAL".equalsIgnoreCase(intent.getBudgetScope()) || safeTravelers == 1) {
            return intent.getBudgetMax();
        }
        return intent.getBudgetMax().multiply(BigDecimal.valueOf(safeTravelers));
    }

    public PlanPayload recalculateWithoutNode(PlanPayload original, String nodeKey, TravelIntent intent) {
        List<PlanNode> filtered = original.getNodes().stream()
                .filter(n -> !n.getKey().equals(nodeKey))
                .map(this::copyNode)
                .collect(Collectors.toList());

        int totalDays = Math.max(1, original.getTotalDays());
        int totalNights = Math.max(1, totalDays - 1);
        redistributeNights(filtered, totalNights);

        TravelIntent effectiveIntent = intent != null
                ? intent
                : TravelIntent.builder()
                .days(totalDays)
                .returnMode("OPEN_JAW".equals(original.getRouteTopology()) ? "OPEN_JAW" : "ROUND_TRIP")
                .build();
        int travelers = effectiveIntent.getTravelers() != null && effectiveIntent.getTravelers() > 0 ? effectiveIntent.getTravelers() : 1;
        String originName = !filtered.isEmpty() ? filtered.get(0).getName() : effectiveIntent.getOrigin();
        boolean roundTrip = filtered.size() >= 2 && "RETURN".equalsIgnoreCase(filtered.get(filtered.size() - 1).getRole());
        List<String> visitCities = filtered.stream()
                .filter(n -> "VISIT".equalsIgnoreCase(n.getRole()))
                .map(PlanNode::getName)
                .toList();

        if (originName != null && !visitCities.isEmpty()) {
            List<SolvedMultiModalRoute> solved = solveMultiModalCandidates(
                    originName,
                    visitCities,
                    effectiveIntent.getForbiddenModes(),
                    effectiveIntent.getPreferredModes(),
                    roundTrip,
                    effectiveIntent.getEndCity(),
                    1);
            if (!solved.isEmpty()) {
                PlanPayload rebuilt = assemblePlanFromSolvedRoute(
                        solved.get(0), originName, totalDays, roundTrip, effectiveIntent, original.getIntentVersion(), travelers);
                rebuilt.setReasonSummary("已移除推荐停留点，并按当前交通偏好重算顺路方案。");
                return rebuilt;
            }
        }

        return assemblePlan(
                "EFFICIENCY", "已精简顺路方案",
                "已移除推荐停留点，并将富余时间回补至必去城市。",
                filtered, effectiveIntent,
                original.getIntentVersion(), travelers, TransportProfile.HSR_PRIMARY, 0,
                List.of("HSR", "DIRECT")
        );
    }

    /**
     * Dual-Track Dynamic Province Decomposition over kb_city_profile:
     * - Track 1 (Classic): Top static popular cities
     * - Track 2 (Viral / Hidden-Gem Exploration): Ranked by Bottom-Up POI-to-City Pull + dynamic city heat
     *   (so obscure cities with viral landmarks like 临汾·小西天 automatically surface!)
     * - Track 3 (Nearest Geographic Progression): Smooth nearest-first progression from origin
     */
    private List<List<String>> buildDynamicProvinceCombos(String originName, List<KbCityProfile> dbCities, int totalDays) {
        int cityBudget = totalDays <= 3 ? 2 : (totalDays <= 5 ? 3 : Math.min(4, dbCities.size()));
        List<String> byPopularity = dbCities.stream().map(KbCityProfile::getCityName).toList();
        List<List<String>> combos = new ArrayList<>();

        // Track 1: Classic popular cities
        combos.add(byPopularity.subList(0, Math.min(cityBudget, byPopularity.size())));

        // Track 2: Viral / Hidden-Gem Exploration Track (POI-to-City Pull boosted)
        Map<Long, CityDynamicHeatService.CityHeatScore> heatMap = cityDynamicHeatService.evaluateCities(dbCities);
        boolean anyViralPull = heatMap.values().stream().anyMatch(CityDynamicHeatService.CityHeatScore::hasViralPull);
        if (anyViralPull) {
            List<String> byExplorationHeat = dbCities.stream()
                    .sorted(Comparator.comparingDouble((KbCityProfile c) -> {
                        CityDynamicHeatService.CityHeatScore h = heatMap.get(c.getId());
                        if (h == null) return 0.0;
                        return h.staticBase() * 0.45 + h.viralPoiBoost() * 2.5 + h.cityDynamicBoost() * 1.5 + h.poiPullBoost() * 0.5;
                    }).reversed())
                    .map(KbCityProfile::getCityName)
                    .toList();
            List<String> viralCombo = byExplorationHeat.subList(0, Math.min(cityBudget, byExplorationHeat.size()));
            if (combos.stream().noneMatch(c -> new LinkedHashSet<>(c).equals(new LinkedHashSet<>(viralCombo)))) {
                combos.add(viralCombo);
            }
        }

        // Track 3: Nearest-first geographic progression from origin
        List<String> geoAll = optimizeCityOrder(originName, byPopularity, false);
        List<String> nearCombo = geoAll.subList(0, Math.min(cityBudget, geoAll.size()));
        if (combos.stream().noneMatch(c -> new LinkedHashSet<>(c).equals(new LinkedHashSet<>(nearCombo)))) {
            combos.add(nearCombo);
        }

        // Track 4: Advisory-safe alternative excluding the #1 city (e.g. when #1 city is under renovation)
        if (byPopularity.size() >= 3) {
            List<String> alt = byPopularity.subList(1, Math.min(1 + Math.min(3, cityBudget), byPopularity.size()));
            if (combos.stream().noneMatch(c -> new LinkedHashSet<>(c).equals(new LinkedHashSet<>(alt)))) {
                combos.add(alt);
            }
        }
        return combos;
    }

    private List<PlanNode> buildBaseNodes(String originName, List<String> mustVisit, int totalDays, boolean roundTrip) {
        List<PlanNode> nodes = new ArrayList<>();
        int idx = 1;
        nodes.add(toPlanNode("n" + idx++, originName, "ORIGIN", "user_intent", true, 0, null));
        for (String city : mustVisit) {
            nodes.add(toPlanNode("n" + idx++, city, "VISIT", "user_intent", true, 1, null));
        }
        if (roundTrip) {
            nodes.add(toPlanNode("n" + idx, originName, "RETURN", "user_intent", true, 0, null));
        }
        redistributeNights(nodes, Math.max(1, totalDays - 1));
        return nodes;
    }

    private List<PlanNode> insertEnRouteNodes(List<PlanNode> baseNodes, List<PlaceCandidate> extras, int totalDays, boolean transitOnly) {
        List<PlanNode> copy = cloneNodes(baseNodes);
        int insertPos = Math.min(1, copy.size());
        for (PlaceCandidate extra : extras) {
            PlanNode extraNode = PlanNode.builder()
                    .key("n_rec_" + extra.getCityCode())
                    .cityCode(extra.getCityCode())
                    .name(extra.getName())
                    .province(extra.getProvince())
                    .role("VISIT")
                    .source("ai_recommended")
                    .required(false)
                    .stayNights(transitOnly ? 0 : 1)
                    .latitude(extra.getLatitude())
                    .longitude(extra.getLongitude())
                    .crs(extra.getCrs())
                    .highlights(extra.getHighlights())
                    .recommendationReason(transitOnly
                            ? "大枢纽高效中转（空铁联运）"
                            : "顺路高铁直达，串联沿线精华体验")
                    .detourMinutes(transitOnly ? 30 : 50)
                    .detourBudgetDelta(transitOnly ? -260 : 240)
                    .build();
            copy.add(insertPos++, extraNode);
        }
        if (!transitOnly) {
            redistributeNights(copy, Math.max(1, totalDays - 1));
        }
        return copy;
    }

    private void redistributeNights(List<PlanNode> nodes, int totalNights) {
        List<PlanNode> visitNodes = nodes.stream().filter(n -> "VISIT".equals(n.getRole())).toList();
        if (visitNodes.isEmpty()) {
            return;
        }
        for (PlanNode n : visitNodes) {
            n.setStayNights(0);
        }
        int remaining = totalNights;
        for (PlanNode n : visitNodes) {
            if (remaining > 0) {
                n.setStayNights(1);
                remaining--;
            }
        }
        int cursor = 0;
        List<PlanNode> priority = visitNodes.stream().filter(PlanNode::isRequired).toList();
        if (priority.isEmpty()) {
            priority = visitNodes;
        }
        while (remaining > 0) {
            PlanNode target = priority.get(cursor % priority.size());
            target.setStayNights(target.getStayNights() + 1);
            remaining--;
            cursor++;
        }
    }

    private List<PlaceCandidate> findEnRouteCities(String origin, List<String> mustVisit, List<String> excluded, int limit) {
        Set<String> excludedSet = new LinkedHashSet<>();
        if (excluded != null) excludedSet.addAll(excluded);
        excludedSet.add(origin);
        excludedSet.addAll(mustVisit);

        Map<String, PlaceCandidate> found = new LinkedHashMap<>();

        // 1. Geometric Corridor Ellipse + Dynamic Viral Heat Discovery (surfaces trending corridor cities like Zibo!)
        if (!mustVisit.isEmpty()) {
            String lastDest = mustVisit.get(mustVisit.size() - 1);
            List<CorridorCityDiscoveryService.CorridorCandidate> corridorCities =
                    corridorDiscoveryService.discoverCorridorCities(origin, lastDest, excludedSet, limit);
            for (CorridorCityDiscoveryService.CorridorCandidate cc : corridorCities) {
                if (found.size() < limit) {
                    found.putIfAbsent(cc.city().getCityName(), cc.toPlaceCandidate());
                }
            }
        }

        // 2. Supplement from MapGateway if corridor discovery returned fewer than limit
        List<String> chain = new ArrayList<>();
        chain.add(origin);
        chain.addAll(mustVisit);

        for (int i = 0; i < chain.size() - 1 && found.size() < limit; i++) {
            List<PlaceCandidate> candidates = mapGateway.findEnRouteCandidates(chain.get(i), chain.get(i + 1), excluded);
            for (PlaceCandidate c : candidates) {
                if (!excludedSet.contains(c.getName()) && found.size() < limit) {
                    found.putIfAbsent(c.getName(), c);
                }
            }
        }

        // 3. Final fallback if DB & gateway still have fewer than limit
        if (found.size() < limit && !mustVisit.isEmpty()) {
            String lastDest = mustVisit.get(mustVisit.size() - 1);
            List<String> corridorHints = corridorFallbackCities(origin, lastDest);
            for (String hint : corridorHints) {
                if (!excludedSet.contains(hint) && !found.containsKey(hint) && found.size() < limit) {
                    PlaceCandidate resolved = mapGateway.findByNameOrCode(hint)
                            .or(() -> mapGateway.searchPlaces(hint).stream().findFirst())
                            .orElseGet(() -> PlaceCandidate.builder()
                                    .cityCode("CN-" + Math.abs(hint.hashCode() % 900000 + 100000))
                                    .name(hint)
                                    .province("中国")
                                    .latitude(36.067)
                                    .longitude(120.382)
                                    .crs("GCJ02")
                                    .highlights(List.of("地标打卡", "地道美食"))
                                    .build());
                    found.put(resolved.getName(), resolved);
                }
            }
        }
        return new ArrayList<>(found.values());
    }

    private List<String> corridorFallbackCities(String origin, String dest) {
        if ("威海".equals(dest)) return List.of("青岛", "烟台", "济南");
        if ("青岛".equals(dest)) return List.of("济南", "烟台", "威海");
        if ("烟台".equals(dest)) return List.of("青岛", "威海", "济南");
        if ("太原".equals(dest) || "大同".equals(dest)) return List.of("运城", "平遥", "洛阳");
        if ("成都".equals(dest)) return List.of("汉中", "乐山", "重庆");
        if ("重庆".equals(dest)) return List.of("成都", "汉中", "贵阳");
        if ("三亚".equals(dest)) return List.of("海口", "广州", "长沙");
        if ("厦门".equals(dest)) return List.of("泉州", "福州", "长沙");
        if ("杭州".equals(dest) || "上海".equals(dest)) return List.of("南京", "苏州", "洛阳");
        return List.of();
    }

    private PlanPayload assemblePlan(String strategy, String strategyLabel, String reasonSummary,
                                     List<PlanNode> nodes, TravelIntent intent, int intentVersion,
                                     int travelers, TransportProfile profile, int sleeperNightsSaved,
                                     List<String> filterTags) {
        List<PlanLeg> legs = new ArrayList<>();
        int totalTravelMinutes = 0;
        BigDecimal transportMin = BigDecimal.ZERO;
        BigDecimal transportMax = BigDecimal.ZERO;
        boolean budgetOptimized = profile == TransportProfile.ULTRA_BUDGET_TRAIN
                || profile == TransportProfile.OVERNIGHT_SLEEPER;

        for (int i = 0; i < nodes.size() - 1; i++) {
            PlanNode from = nodes.get(i);
            PlanNode to = nodes.get(i + 1);
            double legDistKm = haversineKm(from.getLatitude(), from.getLongitude(), to.getLatitude(), to.getLongitude());
            List<TransportOption> options = transportGateway.queryOptions(from.getName(), to.getName(), intent.getForbiddenModes());
            TransportOption chosen = pickOptionForProfile(options, profile, legDistKm, i == 0);

            CityHubService.ResolvedHub fromHub = cityHubService.selectBestHub(
                    from.getName(), chosen.getMode(), budgetOptimized,
                    chosen.getFromStation(), from.getLatitude(), from.getLongitude());
            CityHubService.ResolvedHub toHub = cityHubService.selectBestHub(
                    to.getName(), chosen.getMode(), budgetOptimized,
                    chosen.getToStation(), to.getLatitude(), to.getLongitude());

            int accessMinutes = fromHub.accessMinutes() + toHub.accessMinutes();
            BigDecimal accessCost = fromHub.accessCost().add(toHub.accessCost());
            int legMinutes = (chosen.getDurationMinutes() != null ? chosen.getDurationMinutes() : 120)
                    + (chosen.getTransferBufferMinutes() != null ? chosen.getTransferBufferMinutes() : 30)
                    + accessMinutes;
            totalTravelMinutes += legMinutes;

            BigDecimal fareAdjust = BigDecimal.valueOf(fromHub.fareAdjustment() + toHub.fareAdjustment());
            BigDecimal pMin = (chosen.getPriceMin() != null ? chosen.getPriceMin() : BigDecimal.valueOf(150))
                    .add(fareAdjust).max(BigDecimal.valueOf(30));
            BigDecimal pMax = (chosen.getPriceMax() != null ? chosen.getPriceMax() : BigDecimal.valueOf(260))
                    .add(fareAdjust).max(pMin);
            transportMin = transportMin.add(pMin.add(accessCost).multiply(BigDecimal.valueOf(travelers)));
            transportMax = transportMax.add(pMax.add(accessCost).multiply(BigDecimal.valueOf(travelers)));

            legs.add(PlanLeg.builder()
                    .key("l" + (i + 1))
                    .fromKey(from.getKey())
                    .toKey(to.getKey())
                    .fromName(from.getName())
                    .toName(to.getName())
                    .mode(chosen.getMode())
                    .fromStation(fromHub.hubName())
                    .toStation(toHub.hubName())
                    .fromHubLat(fromHub.latitude())
                    .fromHubLng(fromHub.longitude())
                    .toHubLat(toHub.latitude())
                    .toHubLng(toHub.longitude())
                    .fromAccessMin(fromHub.accessMinutes())
                    .fromAccessCost(fromHub.accessCost())
                    .toAccessMin(toHub.accessMinutes())
                    .toAccessCost(toHub.accessCost())
                    .hubNote(fromHub.formatAccessBrief() + " → " + toHub.formatAccessBrief())
                    .durationMinutes(chosen.getDurationMinutes())
                    .transferBufferMinutes(chosen.getTransferBufferMinutes())
                    .priceMin(pMin)
                    .priceMax(pMax)
                    .verification(chosen.getVerification())
                    .geometryType(chosen.getGeometryType())
                    .build());
        }

        // Calculate real per-city budget from cached KbCityCostProfile (and deduct sleeper nights!)
        int totalDays = intent.getDays() != null ? intent.getDays() : 5;
        int totalNights = Math.max(1, totalDays - 1);
        int rooms = Math.max(1, (travelers + 1) / 2);
        BigDecimal hotelMin = BigDecimal.ZERO;
        BigDecimal hotelMax = BigDecimal.ZERO;
        BigDecimal foodMin = BigDecimal.ZERO;
        BigDecimal foodMax = BigDecimal.ZERO;

        int remainingSleeperCredit = sleeperNightsSaved;
        BigDecimal tierFactor = budgetOptimized ? BigDecimal.valueOf(0.82) : BigDecimal.ONE;
        List<String> warnings = new ArrayList<>();
        int advisoryPenaltyTotal = 0;
        LocalDate refDate = parseDateOrNow(intent.getStartDate());

        for (PlanNode n : nodes) {
            if (!"VISIT".equals(n.getRole())) {
                continue;
            }
            KbCityCostProfile cost = intelligenceService.getOrDefaultCostProfile(n.getName());
            int nights = Math.max(0, n.getStayNights());
            int paidNights = nights;
            if (remainingSleeperCredit > 0 && paidNights > 0) {
                int deduct = Math.min(remainingSleeperCredit, paidNights);
                paidNights -= deduct;
                remainingSleeperCredit -= deduct;
            }
            int stayDays = Math.max(1, nights);

            hotelMin = hotelMin.add(cost.getHotelMin().multiply(tierFactor).multiply(BigDecimal.valueOf((long) paidNights * rooms)));
            hotelMax = hotelMax.add(cost.getHotelMax().multiply(tierFactor).multiply(BigDecimal.valueOf((long) paidNights * rooms)));

            BigDecimal dailyMin = cost.getFoodDailyMin().add(cost.getTicketDailyMin()).add(cost.getLocalTransitDaily()).multiply(tierFactor);
            BigDecimal dailyMax = cost.getFoodDailyMax().add(cost.getTicketDailyMax()).add(cost.getLocalTransitDaily()).multiply(tierFactor);
            foodMin = foodMin.add(dailyMin.multiply(BigDecimal.valueOf((long) stayDays * travelers)));
            foodMax = foodMax.add(dailyMax.multiply(BigDecimal.valueOf((long) stayDays * travelers)));

            // Apply live dynamic advisories (renovations, temporary closures, weather/crowd alerts)
            List<KbDynamicAdvisory> advisories = intelligenceService.findActiveAdvisories(n.getName(), refDate);
            for (KbDynamicAdvisory adv : advisories) {
                advisoryPenaltyTotal += (adv.getScorePenalty() != null ? adv.getScorePenalty() : 20);
                warnings.add("【动态提示】" + adv.getTargetName() + "：" + adv.getSummary());
            }
        }

        hotelMin = hotelMin.setScale(0, RoundingMode.HALF_UP);
        hotelMax = hotelMax.setScale(0, RoundingMode.HALF_UP);
        foodMin = foodMin.setScale(0, RoundingMode.HALF_UP);
        foodMax = foodMax.setScale(0, RoundingMode.HALF_UP);

        BudgetBreakdown budget = BudgetBreakdown.builder()
                .currency("CNY")
                .scope(travelers > 1 ? "TOTAL" : "PER_PERSON")
                .transportMin(transportMin.setScale(0, RoundingMode.HALF_UP))
                .transportMax(transportMax.setScale(0, RoundingMode.HALF_UP))
                .hotelMin(hotelMin)
                .hotelMax(hotelMax)
                .foodAndTicketMin(foodMin)
                .foodAndTicketMax(foodMax)
                .totalMin(transportMin.add(hotelMin).add(foodMin).setScale(0, RoundingMode.HALF_UP))
                .totalMax(transportMax.add(hotelMax).add(foodMax).setScale(0, RoundingMode.HALF_UP))
                .complete(true)
                .build();

        String routeSummary = nodes.stream().map(PlanNode::getName).collect(Collectors.joining(" → "));
        int extraCount = (int) nodes.stream().filter(n -> "ai_recommended".equals(n.getSource())).count();
        String startDate = intent.getStartDate();
        String endDate = intent.getEndDate();
        if (startDate != null && endDate == null) {
            endDate = LocalDate.parse(startDate).plusDays(Math.max(0, totalDays - 1)).toString();
        }

        if (sleeperNightsSaved > 0) {
            warnings.add("已自动抵扣 " + sleeperNightsSaved + " 晚卧铺住宿预算");
        }
        if (profile == TransportProfile.SELF_DRIVE) {
            boolean longLeg = legs.stream().anyMatch(l -> l.getDurationMinutes() != null && l.getDurationMinutes() >= 300);
            if (longLeg) {
                warnings.add("自驾单段超过 5 小时，建议每 2 小时进服务区休整或分段过夜");
            }
        }
        BigDecimal legacyEffectiveBudgetMax = resolveEffectiveTotalBudgetMax(intent, travelers);
        if (legacyEffectiveBudgetMax != null && budget.getTotalMin().compareTo(legacyEffectiveBudgetMax) > 0) {
            warnings.add("当前估算下限略高于目标预算 ¥" + legacyEffectiveBudgetMax.intValue());
        }

        double baseScore = switch (strategy) {
            case "EFFICIENCY" -> 93.0;
            case "DIRECT_FLIGHT" -> 92.5;
            case "AIR_RAIL_HUB" -> 91.8;
            case "EN_ROUTE_DEPTH" -> 91.5;
            case "OVERNIGHT_SLEEPER" -> 90.5;
            case "REGIONAL_LOOP" -> 89.5;
            default -> 89.0;
        };
        if (legacyEffectiveBudgetMax != null) {
            if (budget.getTotalMax().compareTo(legacyEffectiveBudgetMax) <= 0) {
                baseScore += 8.0;
            } else if (budget.getTotalMin().compareTo(legacyEffectiveBudgetMax) <= 0) {
                baseScore += 4.0;
            } else {
                baseScore -= 12.0;
            }
        }
        double finalScore = Math.max(40.0, baseScore - advisoryPenaltyTotal * 0.5);

        // Determine route topology (LOOP vs OUT_AND_BACK vs OPEN_JAW) & resolve 5-level Trip Theme
        List<String> visitCityNames = nodes.stream()
                .filter(n -> "VISIT".equals(n.getRole()))
                .map(PlanNode::getName)
                .toList();
        boolean returnsToOrigin = nodes.size() >= 2 && "RETURN".equals(nodes.get(nodes.size() - 1).getRole());
        String routeTopology = !returnsToOrigin
                ? "OPEN_JAW"
                : (visitCityNames.size() >= 2 ? "LOOP" : "OUT_AND_BACK");
        String topologyLabel = switch (routeTopology) {
            case "LOOP" -> "闭环环线";
            case "OUT_AND_BACK" -> "直达往返";
            default -> "单程顺游";
        };
        TripThemeResolverService.ResolvedTheme theme = themeResolver.resolveTheme(visitCityNames);

        return PlanPayload.builder()
                .schemaVersion(3)
                .intentVersion(intentVersion)
                .strategy(strategy)
                .strategyLabel(strategyLabel)
                .title(routeSummary)
                .routeSummary(routeSummary)
                .reasonSummary(reasonSummary)
                .tripMode(intent.isRoundTripEffective() ? "ROUND_TRIP" : "OPEN_JAW")
                .totalDays(totalDays)
                .totalNights(totalNights)
                .totalTravelMinutes(totalTravelMinutes)
                .transferCount(Math.max(0, legs.size() - 1))
                .paceLabel(budgetOptimized ? "高性价比" : ("RELAXED".equals(intent.getPace()) ? "轻松" : "适中"))
                .startDate(startDate)
                .endDate(endDate)
                .recommendedExtraCityCount(extraCount)
                .score(finalScore)
                .nodes(nodes)
                .legs(legs)
                .budget(budget)
                .warnings(warnings)
                .filterTags(filterTags)
                .routeTopology(routeTopology)
                .topologyLabel(topologyLabel)
                .themeName(theme.themeName())
                .themeIllustrationUrl(theme.illustrationUrl())
                .themeColorHex(theme.accentColor())
                .verificationLabel("已核实参考")
                .build();
    }

    private List<PlanPayload> pruneAndSort(List<PlanPayload> raw) {
        // Deduplicate by (strategy + routeSummary) and remove strictly dominated plans
        List<PlanPayload> kept = new ArrayList<>();
        for (PlanPayload cand : raw) {
            boolean dominated = false;
            for (PlanPayload other : raw) {
                if (other == cand) continue;
                boolean sameRoute = other.getRouteSummary().equals(cand.getRouteSummary());
                boolean sameMainMode = firstLegMode(other).equals(firstLegMode(cand));
                boolean distinctSleeper = "OVERNIGHT_SLEEPER".equals(cand.getStrategy()) && !"OVERNIGHT_SLEEPER".equals(other.getStrategy());
                boolean cheaper = other.getBudget().getTotalMin().compareTo(cand.getBudget().getTotalMin()) <= 0;
                boolean faster = other.getTotalTravelMinutes() <= cand.getTotalTravelMinutes();
                boolean strictlyBetter = other.getBudget().getTotalMin().compareTo(cand.getBudget().getTotalMin()) < 0
                        || other.getTotalTravelMinutes() < cand.getTotalTravelMinutes();
                if (sameRoute && sameMainMode && !distinctSleeper && cheaper && faster && strictlyBetter) {
                    dominated = true;
                    break;
                }
            }
            if (!dominated) {
                kept.add(cand);
            }
        }
        kept.sort(Comparator.comparingDouble(PlanPayload::getScore).reversed());
        return kept;
    }

    private String firstLegMode(PlanPayload p) {
        return (p.getLegs() == null || p.getLegs().isEmpty()) ? "RAIL" : p.getLegs().get(0).getMode();
    }

    private TransportOption pickOptionForProfile(List<TransportOption> options, TransportProfile profile, double distKm, boolean isFirstLeg) {
        switch (profile) {
            case FLIGHT_PRIMARY -> {
                return options.stream().filter(o -> "FLIGHT".equals(o.getMode())).findFirst()
                        .orElseGet(() -> syntheticFlight(distKm, false));
            }
            case AIR_RAIL_HYBRID -> {
                if (isFirstLeg && distKm >= 450) {
                    return syntheticFlight(distKm, true);
                }
                return options.stream().filter(o -> "RAIL".equals(o.getMode())).findFirst()
                        .orElseGet(() -> syntheticRail(distKm, false));
            }
            case OVERNIGHT_SLEEPER -> {
                int mins = Math.max(360, (int) Math.round(distKm / 95.0 * 60.0));
                int price = Math.max(120, (int) Math.round(distKm * 0.24));
                return TransportOption.builder()
                        .mode("TRAIN")
                        .durationMinutes(mins)
                        .transferBufferMinutes(35)
                        .priceMin(BigDecimal.valueOf(price))
                        .priceMax(BigDecimal.valueOf((int) (price * 1.25)))
                        .verification("ESTIMATED")
                        .geometryType("SCHEMATIC")
                        .build();
            }
            case ULTRA_BUDGET_TRAIN -> {
                int mins = Math.max(180, (int) Math.round(distKm / 110.0 * 60.0));
                int price = Math.max(60, (int) Math.round(distKm * 0.18));
                return TransportOption.builder()
                        .mode("TRAIN")
                        .durationMinutes(mins)
                        .transferBufferMinutes(35)
                        .priceMin(BigDecimal.valueOf(price))
                        .priceMax(BigDecimal.valueOf((int) (price * 1.2)))
                        .verification("ESTIMATED")
                        .geometryType("SCHEMATIC")
                        .build();
            }
            case SELF_DRIVE -> {
                int mins = Math.max(45, (int) Math.round(distKm / 85.0 * 60.0));
                // Fuel (~0.70 CNY/km) + Highway toll (~0.48 CNY/km)
                int fuelAndToll = Math.max(40, (int) Math.round(distKm * 1.18));
                return TransportOption.builder()
                        .mode("DRIVE")
                        .durationMinutes(mins)
                        .transferBufferMinutes(15)
                        .priceMin(BigDecimal.valueOf((int) (fuelAndToll * 0.9)))
                        .priceMax(BigDecimal.valueOf((int) (fuelAndToll * 1.15)))
                        .verification("ESTIMATED")
                        .geometryType("SCHEMATIC")
                        .build();
            }
            default -> {
                return options.stream().filter(o -> "RAIL".equals(o.getMode())).findFirst()
                        .orElseGet(() -> syntheticRail(distKm, false));
            }
        }
    }

    private TransportOption syntheticFlight(double distKm, boolean hubDiscount) {
        int mins = Math.max(95, (int) Math.round(distKm / 720.0 * 60.0) + 25);
        double factor = hubDiscount ? 0.55 : 0.78;
        int pMin = Math.max(320, (int) Math.round(distKm * factor));
        return TransportOption.builder()
                .mode("FLIGHT")
                .durationMinutes(mins)
                .transferBufferMinutes(110)
                .priceMin(BigDecimal.valueOf(pMin))
                .priceMax(BigDecimal.valueOf((int) (pMin * 1.45)))
                .verification("ESTIMATED")
                .geometryType("SCHEMATIC")
                .build();
    }

    private TransportOption syntheticRail(double distKm, boolean budget) {
        int mins = Math.max(60, (int) Math.round(distKm / (budget ? 130.0 : 240.0) * 60.0));
        int pMin = Math.max(60, (int) Math.round(distKm * (budget ? 0.22 : 0.44)));
        return TransportOption.builder()
                .mode("RAIL")
                .durationMinutes(mins)
                .transferBufferMinutes(35)
                .priceMin(BigDecimal.valueOf(pMin))
                .priceMax(BigDecimal.valueOf((int) (pMin * 1.25)))
                .verification("ESTIMATED")
                .geometryType("SCHEMATIC")
                .build();
    }

    private double estimatePrimaryDistanceKm(String origin, List<String> dests) {
        if (dests.isEmpty()) return 400.0;
        Optional<PlaceCandidate> o = mapGateway.findByNameOrCode(origin);
        Optional<PlaceCandidate> d = mapGateway.findByNameOrCode(dests.get(0));
        if (o.isPresent() && d.isPresent()) {
            return haversineKm(o.get().getLatitude(), o.get().getLongitude(), d.get().getLatitude(), d.get().getLongitude());
        }
        return 600.0;
    }

    private LocalDate parseDateOrNow(String startDate) {
        if (startDate == null || startDate.isBlank()) return LocalDate.now();
        try {
            return LocalDate.parse(startDate);
        } catch (Exception e) {
            return LocalDate.now();
        }
    }

    private String extraNames(List<PlaceCandidate> list) {
        return list.stream().map(PlaceCandidate::getName).collect(Collectors.joining("、"));
    }

    private List<PlanNode> cloneNodes(List<PlanNode> nodes) {
        return nodes.stream().map(this::copyNode).collect(Collectors.toList());
    }

    private PlanNode copyNode(PlanNode n) {
        return PlanNode.builder()
                .key(n.getKey()).cityCode(n.getCityCode()).name(n.getName())
                .province(n.getProvince()).role(n.getRole()).source(n.getSource())
                .required(n.isRequired()).stayNights(n.getStayNights())
                .latitude(n.getLatitude()).longitude(n.getLongitude())
                .crs(n.getCrs()).highlights(n.getHighlights())
                .recommendationReason(n.getRecommendationReason())
                .detourMinutes(n.getDetourMinutes())
                .detourBudgetDelta(n.getDetourBudgetDelta())
                .build();
    }

    private List<String> optimizeCityOrder(String originName, List<String> mustVisit, boolean roundTrip) {
        if (mustVisit == null || mustVisit.size() <= 1) {
            return mustVisit == null ? List.of() : mustVisit;
        }
        Optional<PlaceCandidate> originPlace = mapGateway.findByNameOrCode(originName);
        if (originPlace.isEmpty()) {
            return mustVisit;
        }
        List<String> remaining = new ArrayList<>(mustVisit);
        List<String> ordered = new ArrayList<>();
        double curLat = originPlace.get().getLatitude();
        double curLon = originPlace.get().getLongitude();

        while (!remaining.isEmpty()) {
            int bestIdx = 0;
            double bestDist = Double.MAX_VALUE;
            double bestLat = curLat;
            double bestLon = curLon;
            for (int i = 0; i < remaining.size(); i++) {
                Optional<PlaceCandidate> cand = mapGateway.findByNameOrCode(remaining.get(i));
                if (cand.isPresent()) {
                    double d = haversineKm(curLat, curLon, cand.get().getLatitude(), cand.get().getLongitude());
                    if (d < bestDist) {
                        bestDist = d;
                        bestIdx = i;
                        bestLat = cand.get().getLatitude();
                        bestLon = cand.get().getLongitude();
                    }
                }
            }
            ordered.add(remaining.remove(bestIdx));
            curLat = bestLat;
            curLon = bestLon;
        }
        // 2-Opt closed-loop refinement ONLY for round-trip loops (eliminates crossing edges when returning to origin)
        if (roundTrip && ordered.size() >= 3) {
            double oLat = originPlace.get().getLatitude();
            double oLon = originPlace.get().getLongitude();
            boolean improved = true;
            int guard = 0;
            while (improved && guard++ < 16) {
                improved = false;
                for (int i = 0; i < ordered.size() - 1; i++) {
                    for (int k = i + 1; k < ordered.size(); k++) {
                        List<String> swapped = twoOptSwap(ordered, i, k);
                        if (closedLoopDistance(oLat, oLon, swapped) + 1.0 < closedLoopDistance(oLat, oLon, ordered)) {
                            ordered = swapped;
                            improved = true;
                        }
                    }
                }
            }
        }
        return ordered;
    }

    private List<String> twoOptSwap(List<String> route, int i, int k) {
        List<String> res = new ArrayList<>(route.subList(0, i));
        for (int idx = k; idx >= i; idx--) {
            res.add(route.get(idx));
        }
        res.addAll(route.subList(k + 1, route.size()));
        return res;
    }

    private double closedLoopDistance(double originLat, double originLon, List<String> cities) {
        double total = 0.0;
        double prevLat = originLat;
        double prevLon = originLon;
        for (String name : cities) {
            Optional<PlaceCandidate> c = cityMasterService.findByName(name)
                    .filter(p -> p.getLatitude() != null && p.getLongitude() != null)
                    .map(p -> PlaceCandidate.builder().latitude(p.getLatitude()).longitude(p.getLongitude()).build())
                    .or(() -> mapGateway.findByNameOrCode(name));
            if (c.isPresent()) {
                total += haversineKm(prevLat, prevLon, c.get().getLatitude(), c.get().getLongitude());
                prevLat = c.get().getLatitude();
                prevLon = c.get().getLongitude();
            }
        }
        total += haversineKm(prevLat, prevLon, originLat, originLon);
        return total;
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private PlanNode toPlanNode(String key, String cityName, String role, String source,
                                boolean required, int stayNights, String recReason) {
        Optional<EntityGroundingService.GroundedStop> stopOpt = entityGroundingService.groundStop(cityName);
        if (stopOpt.isPresent() && stopOpt.get().isScenicAnchor()) {
            EntityGroundingService.GroundedStop stop = stopOpt.get();
            Optional<KbCityProfile> parentProf = cityMasterService.findByName(stop.parentCityName());
            String coverImageUrl = parentProf.map(KbCityProfile::getCoverImageUrl)
                    .filter(u -> u != null && !u.isBlank()).orElse(null);
            List<String> highlights = ("ORIGIN".equals(role) || "RETURN".equals(role))
                    ? List.of()
                    : List.of(stop.rawName() + "核心景区", stop.parentCityName() + "特色风光");
            return PlanNode.builder()
                    .key(key)
                    .cityCode(parentProf.map(KbCityProfile::getCityCode).orElse("ANCHOR-" + Math.abs(stop.rawName().hashCode() % 900000)))
                    .name(stop.displayName())
                    .nodeType("SCENIC_ANCHOR")
                    .parentCityName(stop.parentCityName())
                    .province(stop.province())
                    .role(role)
                    .source(source)
                    .required(required)
                    .stayNights(stayNights)
                    .latitude(stop.latitude())
                    .longitude(stop.longitude())
                    .crs("GCJ02")
                    .highlights(highlights)
                    .recommendationReason(recReason)
                    .coverImageUrl(coverImageUrl)
                    .build();
        }
        PlaceCandidate p = cityMasterService.findByName(cityName)
                .filter(c -> c.getLatitude() != null && c.getLongitude() != null)
                .map(c -> PlaceCandidate.builder()
                        .cityCode(c.getCityCode())
                        .name(c.getCityName())
                        .province(c.getProvince())
                        .latitude(c.getLatitude())
                        .longitude(c.getLongitude())
                        .crs("GCJ02")
                        .highlights(c.getIntro() != null && !c.getIntro().isBlank()
                                ? List.of(c.getIntro()) : List.of("地标打卡", "地道美食"))
                        .build())
                .or(() -> mapGateway.findByNameOrCode(cityName))
                .or(() -> mapGateway.searchPlaces(cityName).stream()
                        .filter(c -> c.getLatitude() != 0.0 && c.getLongitude() != 0.0)
                        .findFirst())
                .orElseGet(() ->
                PlaceCandidate.builder()
                        .cityCode("CN-" + Math.abs(cityName.hashCode() % 900000 + 100000))
                        .name(cityName)
                        .province("中国")
                        .latitude(35.8617)
                        .longitude(104.1954)
                        .crs("GCJ02")
                        .highlights(List.of("地标打卡", "地道美食"))
                        .build()
        );
        List<String> highlights = ("ORIGIN".equals(role) || "RETURN".equals(role))
                ? List.of()
                : p.getHighlights();
        String coverImageUrl = cityMasterService.findByName(p.getName())
                .map(KbCityProfile::getCoverImageUrl)
                .filter(u -> u != null && !u.isBlank())
                .orElse(null);
        return PlanNode.builder()
                .key(key)
                .cityCode(p.getCityCode())
                .name(p.getName())
                .nodeType("CITY")
                .parentCityName(p.getName())
                .province(p.getProvince())
                .role(role)
                .source(source)
                .required(required)
                .stayNights(stayNights)
                .latitude(p.getLatitude())
                .longitude(p.getLongitude())
                .crs(p.getCrs())
                .highlights(highlights)
                .recommendationReason(recReason)
                .coverImageUrl(coverImageUrl)
                .build();
    }

    private enum TransportProfile {
        HSR_PRIMARY,
        FLIGHT_PRIMARY,
        AIR_RAIL_HYBRID,
        OVERNIGHT_SLEEPER,
        ULTRA_BUDGET_TRAIN,
        SELF_DRIVE
    }
}
