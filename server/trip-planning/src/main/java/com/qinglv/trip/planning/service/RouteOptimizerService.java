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
import lombok.RequiredArgsConstructor;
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

    public List<PlanPayload> generateCandidates(TravelIntent intent, int intentVersion) {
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
        boolean roundTrip = "ROUND_TRIP".equals(intent.getReturnMode());
        List<String> forbidden = intent.getForbiddenModes() == null ? List.of() : intent.getForbiddenModes();
        boolean allowFlight = !forbidden.contains("FLIGHT");
        boolean allowRail = !forbidden.contains("RAIL");
        boolean allowDrive = !forbidden.contains("DRIVE");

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
            List<List<String>> expandedProvinceRoutes = buildDynamicProvinceCombos(originName, detectedProvinceCities, totalDays);
            int idx = 0;
            for (List<String> cityCombo : expandedProvinceRoutes) {
                idx++;
                List<String> ordered = optimizeCityOrder(originName, cityCombo, roundTrip);
                List<PlanNode> nodes = buildBaseNodes(originName, ordered, totalDays, roundTrip);
                String label = idx == 1 ? "顺路经典" : (idx == 2 ? "全境深度" : "热门精选");
                candidates.add(assemblePlan(
                        "PROVINCE_COMBO_" + idx,
                        label,
                        "已从城市库按顺路组合（" + String.join(" → ", ordered) + "），避免走回头路。",
                        nodes, intent, intentVersion, travelers,
                        TransportProfile.HSR_PRIMARY, 0,
                        List.of("HSR", "MULTI_CITY", "TRANSFER")
                ));
            }
            return pruneAndSort(candidates);
        }

        // 1. Optimize visit order geographically from origin
        List<String> optimizedMustVisit = optimizeCityOrder(originName, cleanedMustVisit, roundTrip);
        boolean reordered = !optimizedMustVisit.equals(cleanedMustVisit);
        double primaryDistKm = estimatePrimaryDistanceKm(originName, optimizedMustVisit);

        List<PlanNode> baseNodes = buildBaseNodes(originName, optimizedMustVisit, totalDays, roundTrip);

        // Plan A: Direct HSR / Efficiency (always primary baseline)
        if (allowRail) {
            String efficiencyReason = reordered
                    ? "已按地理方位优化顺序（" + String.join(" → ", optimizedMustVisit) + "），全程高铁准点稳定。"
                    : "高铁直达不绕路，准点率高，把更多时间留给核心体验。";
            candidates.add(assemblePlan(
                    "EFFICIENCY", "高铁直达", efficiencyReason,
                    cloneNodes(baseNodes), intent, intentVersion, travelers,
                    TransportProfile.HSR_PRIMARY, 0,
                    List.of("HSR", "DIRECT")
            ));
        }

        // Plan B: Direct Flight (for medium/long haul >= 550km)
        if (allowFlight && primaryDistKm >= 550) {
            candidates.add(assemblePlan(
                    "DIRECT_FLIGHT", "直飞",
                    "长途直飞大幅压缩在途时间，多留出近一整天在目的地深度游玩。",
                    cloneNodes(baseNodes), intent, intentVersion, travelers,
                    TransportProfile.FLIGHT_PRIMARY, 0,
                    List.of("FLIGHT", "DIRECT")
            ));
        }

        // Plan C: Air + Rail Hybrid via nearby major hub (for medium/long haul >= 550km)
        List<PlaceCandidate> enRouteCities = findEnRouteCities(originName, optimizedMustVisit, intent.getExcluded(), 3);
        if (allowFlight && allowRail && primaryDistKm >= 550 && !enRouteCities.isEmpty()) {
            PlaceCandidate hubCity = enRouteCities.get(0);
            List<PlanNode> airRailNodes = insertEnRouteNodes(baseNodes, List.of(hubCity), totalDays, true);
            candidates.add(assemblePlan(
                    "AIR_RAIL_HUB", "空铁联运",
                    "先飞" + hubCity.getName() + "大枢纽再无缝转城际高铁，兼顾飞行速度与特价机票性价比。",
                    airRailNodes, intent, intentVersion, travelers,
                    TransportProfile.AIR_RAIL_HYBRID, 0,
                    List.of("FLIGHT", "HSR", "AIR_RAIL", "TRANSFER")
            ));
        }

        // Plan D: Overnight Sleeper Train (for >= 450km, saves 1 hotel night!)
        if (allowRail && primaryDistKm >= 450) {
            candidates.add(assemblePlan(
                    "OVERNIGHT_SLEEPER", "夕发朝至",
                    "普速硬卧/动卧夜间出行，睡一觉直达并直接省下 1 晚酒店住宿费，总预算大幅降低。",
                    cloneNodes(baseNodes), intent, intentVersion, travelers,
                    TransportProfile.OVERNIGHT_SLEEPER, 1,
                    List.of("TRAIN", "OVERNIGHT_SLEEPER", "ULTRA_BUDGET", "DIRECT")
            ));
        }

        // Plan E: En-route +1 city depth plan (days >= 4)
        if (!enRouteCities.isEmpty() && totalDays >= 4) {
            PlaceCandidate extra1 = enRouteCities.get(0);
            List<PlanNode> depthNodes = insertEnRouteNodes(baseNodes, List.of(extra1), totalDays, false);
            candidates.add(assemblePlan(
                    "EN_ROUTE_DEPTH", "顺路双城",
                    "顺路串联" + extra1.getName() + "，交通绕行少，一次打卡两城不单调。",
                    depthNodes, intent, intentVersion, travelers,
                    TransportProfile.HSR_PRIMARY, 0,
                    List.of("HSR", "MULTI_CITY", "TRANSFER")
            ));
        }

        // Plan F: Regional multi-city loop (days >= 6 and >= 2 en-route cities)
        if (enRouteCities.size() >= 2 && totalDays >= 6) {
            List<PlaceCandidate> twoExtras = List.of(enRouteCities.get(0), enRouteCities.get(1));
            List<PlanNode> loopNodes = insertEnRouteNodes(baseNodes, twoExtras, totalDays, false);
            candidates.add(assemblePlan(
                    "REGIONAL_LOOP", "多城环线",
                    "假期充裕，顺路串联" + extraNames(twoExtras) + "，不走回头路玩透沿线。",
                    loopNodes, intent, intentVersion, travelers,
                    TransportProfile.HSR_PRIMARY, 0,
                    List.of("HSR", "MULTI_CITY", "TRANSFER")
            ));
        }

        // Plan G: Ultra-budget train / economical hotel plan
        if (allowRail) {
            candidates.add(assemblePlan(
                    "BUDGET_COMFORT",
                    intent.getBudgetMax() != null ? "极致省钱" : "高性价比",
                    "优选低价列车与高性价比商圈住宿，将含接驳与餐饮的门到门总花销压到最低。",
                    cloneNodes(baseNodes), intent, intentVersion, travelers,
                    TransportProfile.ULTRA_BUDGET_TRAIN, 0,
                    List.of("TRAIN", "ULTRA_BUDGET", "DIRECT")
            ));
        }

        // Plan H: Self-Drive Road Trip (for <= 1500km, computes fuel + highway toll + fatigue warning)
        if (allowDrive && primaryDistKm <= 1500) {
            candidates.add(assemblePlan(
                    "SELF_DRIVE", "自驾自由行",
                    "全程自驾灵活控时，沿途随时停靠观景；费用已含估算油费与高速过路费。",
                    cloneNodes(baseNodes), intent, intentVersion, travelers,
                    TransportProfile.SELF_DRIVE, 0,
                    List.of("DRIVE", "DIRECT")
            ));
        }

        return pruneAndSort(candidates);
    }

    public PlanPayload recalculateWithoutNode(PlanPayload original, String nodeKey, TravelIntent intent) {
        List<PlanNode> filtered = original.getNodes().stream()
                .filter(n -> !n.getKey().equals(nodeKey))
                .map(this::copyNode)
                .collect(Collectors.toList());

        int totalNights = Math.max(1, original.getTotalDays() - 1);
        redistributeNights(filtered, totalNights);
        int travelers = intent != null && intent.getTravelers() != null ? intent.getTravelers() : 1;
        return assemblePlan(
                "EFFICIENCY", "已精简顺路方案",
                "已移除推荐停留点，并将富余时间回补至必去城市。",
                filtered, intent != null ? intent : TravelIntent.builder().days(original.getTotalDays()).build(),
                original.getIntentVersion(), travelers, TransportProfile.HSR_PRIMARY, 0,
                List.of("HSR", "DIRECT")
        );
    }

    /**
     * Dynamically constructs 2-3 differentiated multi-city combinations from DB kb_city_profile rows
     * belonging to a province (zero hardcoded province-to-city lists!).
     */
    private List<List<String>> buildDynamicProvinceCombos(String originName, List<KbCityProfile> dbCities, int totalDays) {
        int cityBudget = totalDays <= 3 ? 2 : (totalDays <= 5 ? 3 : Math.min(4, dbCities.size()));
        List<String> byPopularity = dbCities.stream().map(KbCityProfile::getCityName).toList();
        List<List<String>> combos = new ArrayList<>();

        // Combo 1: Top popular cities in the province
        combos.add(byPopularity.subList(0, Math.min(cityBudget, byPopularity.size())));

        // Combo 2: Nearest-first geographic progression from origin (if different)
        List<String> geoAll = optimizeCityOrder(originName, byPopularity, false);
        List<String> nearCombo = geoAll.subList(0, Math.min(cityBudget, geoAll.size()));
        if (!new LinkedHashSet<>(nearCombo).equals(new LinkedHashSet<>(combos.get(0)))) {
            combos.add(nearCombo);
        }

        // Combo 3: Alternative slice excluding the #1 city (useful when #1 city has active renovation advisory!)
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
        List<String> chain = new ArrayList<>();
        chain.add(origin);
        chain.addAll(mustVisit);

        for (int i = 0; i < chain.size() - 1; i++) {
            List<PlaceCandidate> candidates = mapGateway.findEnRouteCandidates(chain.get(i), chain.get(i + 1), excluded);
            for (PlaceCandidate c : candidates) {
                if (!excludedSet.contains(c.getName()) && found.size() < limit) {
                    found.putIfAbsent(c.getName(), c);
                }
            }
        }

        // Geographic corridor fallback: if gateway returned fewer than limit, discover nearby/corridor cities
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
        return List.of("郑州", "武汉", "南京");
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
        if (intent.getBudgetMax() != null && budget.getTotalMin().compareTo(intent.getBudgetMax()) > 0) {
            warnings.add("当前估算下限略高于目标预算 ¥" + intent.getBudgetMax().intValue());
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
        if (intent.getBudgetMax() != null && budget.getTotalMax().compareTo(intent.getBudgetMax()) <= 0) {
            baseScore += 3.0;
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
                .tripMode(intent.getReturnMode())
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
        return PlanNode.builder()
                .key(key)
                .cityCode(p.getCityCode())
                .name(p.getName())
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
