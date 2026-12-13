package com.qinglv.trip.planning.service;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.TransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import com.qinglv.trip.planning.domain.model.BudgetBreakdown;
import com.qinglv.trip.planning.domain.model.PlanLeg;
import com.qinglv.trip.planning.domain.model.PlanNode;
import com.qinglv.trip.planning.domain.model.PlanPayload;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class RouteOptimizerService {

    private final MapGateway mapGateway;
    private final TransportGateway transportGateway;
    private final CityHubService cityHubService;

    public List<PlanPayload> generateCandidates(TravelIntent intent, int intentVersion) {
        String originName = intent.getOrigin();
        List<String> mustVisit = intent.getMustVisit();
        int totalDays = intent.getDays() != null ? intent.getDays() : 5;
        int travelers = intent.getTravelers() != null ? intent.getTravelers() : 1;

        List<PlanPayload> candidates = new ArrayList<>();

        // 1. Optimize visit order geographically from origin to avoid backtracking
        List<String> optimizedMustVisit = optimizeCityOrder(originName, mustVisit);
        boolean reordered = !optimizedMustVisit.equals(mustVisit);
        String efficiencyReason = reordered
                ? "已按地理方位为你优化游览顺序（" + String.join(" → ", optimizedMustVisit) + "），减少折返绕路，把更多时间留给核心体验。"
                : "全程直达不绕路，把更多时间留给必去城市的核心体验。";

        List<PlanNode> baseNodes = buildBaseNodes(originName, optimizedMustVisit, totalDays, "ROUND_TRIP".equals(intent.getReturnMode()));
        PlanPayload efficiencyPlan = assemblePlan(
                "EFFICIENCY", "直达效率方案",
                efficiencyReason,
                baseNodes, intent, intentVersion, travelers, false
        );
        candidates.add(efficiencyPlan);

        // 2. En-Route Depth Plan (only when a valid non-excluded en-route city exists and days >= 4)
        Optional<PlaceCandidate> enRouteOpt = findBestEnRouteCity(originName, optimizedMustVisit, intent.getExcluded());
        if (enRouteOpt.isPresent() && totalDays >= 4) {
            PlaceCandidate extra = enRouteOpt.get();
            List<PlanNode> depthNodes = insertEnRouteNode(baseNodes, extra, totalDays);
            PlanPayload depthPlan = assemblePlan(
                    "EN_ROUTE_DEPTH", "顺路深度方案",
                    "顺路串联" + extra.getName() + "（" + String.join("、", extra.getHighlights().stream().limit(2).toList())
                            + "），交通绕行少，不压缩必去城市核心行程。",
                    depthNodes, intent, intentVersion, travelers, false
            );
            candidates.add(depthPlan);
        }

        // 3. Budget / Comfort Plan
        boolean isBudgetFocused = intent.getBudgetMax() != null || !"INTENSIVE".equals(intent.getPace());
        if (isBudgetFocused) {
            List<PlanNode> comfortNodes = buildBaseNodes(originName, optimizedMustVisit, totalDays, "ROUND_TRIP".equals(intent.getReturnMode()));
            PlanPayload comfortPlan = assemblePlan(
                    "BUDGET_COMFORT",
                    intent.getBudgetMax() != null ? "高性价比方案" : "轻松慢游方案",
                    intent.getBudgetMax() != null
                            ? "优选性价比高铁与核心地铁商圈住宿，有效控制整体花费。"
                            : "减少换乘频率，每日安排留白更充足，适合放松度假。",
                    comfortNodes, intent, intentVersion, travelers, true
            );
            candidates.add(comfortPlan);
        }

        return candidates;
    }

    public PlanPayload recalculateWithoutNode(PlanPayload original, String nodeKey, TravelIntent intent) {
        List<PlanNode> filtered = original.getNodes().stream()
                .filter(n -> !n.getKey().equals(nodeKey))
                .map(n -> PlanNode.builder()
                        .key(n.getKey())
                        .cityCode(n.getCityCode())
                        .name(n.getName())
                        .province(n.getProvince())
                        .role(n.getRole())
                        .source(n.getSource())
                        .required(n.isRequired())
                        .stayNights(n.getStayNights())
                        .latitude(n.getLatitude())
                        .longitude(n.getLongitude())
                        .crs(n.getCrs())
                        .highlights(n.getHighlights())
                        .build())
                .collect(Collectors.toList());

        int totalNights = Math.max(1, original.getTotalDays() - 1);
        redistributeNights(filtered, totalNights);
        int travelers = intent != null && intent.getTravelers() != null ? intent.getTravelers() : 1;
        return assemblePlan(
                "EFFICIENCY", "已精简顺路方案",
                "已移除推荐停留点，并将富余时间回补至必去城市。",
                filtered, intent != null ? intent : TravelIntent.builder().days(original.getTotalDays()).build(),
                original.getIntentVersion(), travelers, false
        );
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

    private List<PlanNode> insertEnRouteNode(List<PlanNode> baseNodes, PlaceCandidate extra, int totalDays) {
        List<PlanNode> copy = new ArrayList<>();
        for (PlanNode n : baseNodes) {
            copy.add(PlanNode.builder()
                    .key(n.getKey()).cityCode(n.getCityCode()).name(n.getName())
                    .province(n.getProvince()).role(n.getRole()).source(n.getSource())
                    .required(n.isRequired()).stayNights(n.getStayNights())
                    .latitude(n.getLatitude()).longitude(n.getLongitude())
                    .crs(n.getCrs()).highlights(n.getHighlights()).build());
        }
        PlanNode extraNode = PlanNode.builder()
                .key("n_rec_" + extra.getCityCode())
                .cityCode(extra.getCityCode())
                .name(extra.getName())
                .province(extra.getProvince())
                .role("VISIT")
                .source("ai_recommended")
                .required(false)
                .stayNights(1)
                .latitude(extra.getLatitude())
                .longitude(extra.getLongitude())
                .crs(extra.getCrs())
                .highlights(extra.getHighlights())
                .recommendationReason("顺路高铁直达，仅多花约 50 分钟交通时间即可打卡 " + String.join("、", extra.getHighlights().stream().limit(2).toList()))
                .detourMinutes(50)
                .detourBudgetDelta(260)
                .build();

        int insertPos = Math.min(2, copy.size());
        copy.add(insertPos, extraNode);
        redistributeNights(copy, Math.max(1, totalDays - 1));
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
        // First give each recommended node 1 night, each required node at least 1 night
        for (PlanNode n : visitNodes) {
            if (remaining > 0) {
                n.setStayNights(1);
                remaining--;
            }
        }
        // Distribute remaining nights to required user-intent nodes first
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

    private Optional<PlaceCandidate> findBestEnRouteCity(String origin, List<String> mustVisit, List<String> excluded) {
        List<String> chain = new ArrayList<>();
        chain.add(origin);
        chain.addAll(mustVisit);
        for (int i = 0; i < chain.size() - 1; i++) {
            List<PlaceCandidate> candidates = mapGateway.findEnRouteCandidates(chain.get(i), chain.get(i + 1), excluded);
            for (PlaceCandidate c : candidates) {
                if (!mustVisit.contains(c.getName()) && !c.getName().equals(origin)) {
                    return Optional.of(c);
                }
            }
        }
        return Optional.empty();
    }

    private PlanPayload assemblePlan(String strategy, String strategyLabel, String reasonSummary,
                                     List<PlanNode> nodes, TravelIntent intent, int intentVersion,
                                     int travelers, boolean budgetOptimized) {
        List<PlanLeg> legs = new ArrayList<>();
        int totalTravelMinutes = 0;
        BigDecimal transportMin = BigDecimal.ZERO;
        BigDecimal transportMax = BigDecimal.ZERO;

        for (int i = 0; i < nodes.size() - 1; i++) {
            PlanNode from = nodes.get(i);
            PlanNode to = nodes.get(i + 1);
            List<TransportOption> options = transportGateway.queryOptions(from.getName(), to.getName(), intent.getForbiddenModes());
            TransportOption chosen = pickOption(options, budgetOptimized);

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

        int totalDays = intent.getDays() != null ? intent.getDays() : 5;
        int totalNights = Math.max(1, totalDays - 1);
        int rooms = Math.max(1, (travelers + 1) / 2);
        BigDecimal nightMin = budgetOptimized ? BigDecimal.valueOf(240) : BigDecimal.valueOf(340);
        BigDecimal nightMax = budgetOptimized ? BigDecimal.valueOf(360) : BigDecimal.valueOf(520);
        BigDecimal hotelMin = nightMin.multiply(BigDecimal.valueOf((long) totalNights * rooms));
        BigDecimal hotelMax = nightMax.multiply(BigDecimal.valueOf((long) totalNights * rooms));

        BigDecimal dailyMin = budgetOptimized ? BigDecimal.valueOf(130) : BigDecimal.valueOf(180);
        BigDecimal dailyMax = budgetOptimized ? BigDecimal.valueOf(210) : BigDecimal.valueOf(280);
        BigDecimal foodMin = dailyMin.multiply(BigDecimal.valueOf((long) totalDays * travelers));
        BigDecimal foodMax = dailyMax.multiply(BigDecimal.valueOf((long) totalDays * travelers));

        BudgetBreakdown budget = BudgetBreakdown.builder()
                .currency("CNY")
                .scope(travelers > 1 ? "TOTAL" : "PER_PERSON")
                .transportMin(transportMin)
                .transportMax(transportMax)
                .hotelMin(hotelMin)
                .hotelMax(hotelMax)
                .foodAndTicketMin(foodMin)
                .foodAndTicketMax(foodMax)
                .totalMin(transportMin.add(hotelMin).add(foodMin))
                .totalMax(transportMax.add(hotelMax).add(foodMax))
                .complete(true)
                .build();

        String routeSummary = nodes.stream().map(PlanNode::getName).collect(Collectors.joining(" → "));
        int extraCount = (int) nodes.stream().filter(n -> "ai_recommended".equals(n.getSource())).count();
        String startDate = intent.getStartDate();
        String endDate = intent.getEndDate();
        if (startDate != null && endDate == null) {
            endDate = LocalDate.parse(startDate).plusDays(Math.max(0, totalDays - 1)).toString();
        }

        List<String> warnings = new ArrayList<>();
        warnings.add("铁路时刻与余票请以 12306 官方实时查询为准");
        if (intent.getBudgetMax() != null && budget.getTotalMin().compareTo(intent.getBudgetMax()) > 0) {
            warnings.add("当前估算下限略高于目标预算 ¥" + intent.getBudgetMax().intValue() + "，可尝试减少天数或更换住宿档位");
        }

        double score = switch (strategy) {
            case "EN_ROUTE_DEPTH" -> 93.5;
            case "BUDGET_COMFORT" -> 90.0;
            default -> 91.5;
        };

        return PlanPayload.builder()
                .schemaVersion(1)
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
                .paceLabel(budgetOptimized ? "轻松" : ("RELAXED".equals(intent.getPace()) ? "轻松" : "适中"))
                .startDate(startDate)
                .endDate(endDate)
                .recommendedExtraCityCount(extraCount)
                .score(score)
                .nodes(nodes)
                .legs(legs)
                .budget(budget)
                .warnings(warnings)
                .verificationLabel("已核实参考")
                .build();
    }

    private TransportOption pickOption(List<TransportOption> options, boolean budgetOptimized) {
        if (options.isEmpty()) {
            return TransportOption.builder()
                    .mode("RAIL").durationMinutes(150).transferBufferMinutes(40)
                    .priceMin(BigDecimal.valueOf(180)).priceMax(BigDecimal.valueOf(260))
                    .verification("UNVERIFIED").geometryType("SCHEMATIC").build();
        }
        if (budgetOptimized) {
            return options.stream()
                    .filter(o -> "RAIL".equals(o.getMode()))
                    .findFirst()
                    .orElse(options.get(0));
        }
        return options.get(0);
    }

    private List<String> optimizeCityOrder(String originName, List<String> mustVisit) {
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
        return ordered;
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

    private PlanNode toPlanNode(String key, String name, String role, String source,
                                boolean required, int stayNights, String recReason) {
        Optional<PlaceCandidate> place = mapGateway.findByNameOrCode(name);
        boolean isOriginOrReturn = "ORIGIN".equals(role) || "RETURN".equals(role);
        return PlanNode.builder()
                .key(key)
                .cityCode(place.map(PlaceCandidate::getCityCode).orElse("000000"))
                .name(place.map(PlaceCandidate::getName).orElse(name))
                .province(place.map(PlaceCandidate::getProvince).orElse("中国"))
                .role(role)
                .source(source)
                .required(required)
                .stayNights(stayNights)
                .latitude(place.map(PlaceCandidate::getLatitude).orElse(30.5928))
                .longitude(place.map(PlaceCandidate::getLongitude).orElse(114.3055))
                .crs("GCJ-02")
                .highlights(isOriginOrReturn ? List.of() : place.map(PlaceCandidate::getHighlights).orElse(List.of()))
                .recommendationReason(recReason)
                .build();
    }
}
