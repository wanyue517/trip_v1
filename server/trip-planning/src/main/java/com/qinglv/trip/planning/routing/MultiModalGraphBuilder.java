package com.qinglv.trip.planning.routing;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.gateway.TransportGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.infrastructure.model.TransportOption;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.fare.FareQuote;
import com.qinglv.trip.planning.fare.RouteFareService;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import com.qinglv.trip.planning.service.CityHubService;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.IntercityCorridorService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Hub-grounded 8-mode multimodal transport graph builder with 3-tier fare resolution
 * (L1 Live Commercial API -> L2 kb_route_fare_cache -> L3 Hub-grounded Estimator).
 */
@Service
@RequiredArgsConstructor
public class MultiModalGraphBuilder {

    private static final double SLEEPER_HOTEL_SAVING_CNY = 240.0;

    private static final Set<String> ISLAND_OR_SEA_ISOLATED = Set.of(
            "三沙", "海口", "三亚", "儋州", "文昌", "琼海", "万宁", "五指山",
            "台北", "新北", "桃园", "台中", "台南", "高雄", "花莲"
    );

    private static final Set<String> HAINAN_CITIES = Set.of(
            "海口", "三亚", "儋州", "文昌", "琼海", "万宁", "五指山"
    );

    private static final Set<String> TAIWAN_CITIES = Set.of(
            "台北", "新北", "桃园", "台中", "台南", "高雄", "花莲"
    );

    private static final Set<String> FERRY_PORT_CITIES = Set.of(
            "海口", "湛江", "北海", "三亚", "三沙", "大连", "烟台", "威海",
            "舟山", "宁波", "上海", "珠海", "深圳", "香港", "澳门", "厦门", "福州"
    );

    private static final Set<String> SCENIC_CHARTER_REGIONS = Set.of("西南", "西北");

    private final TransportGateway transportGateway;
    private final CityHubService cityHubService;
    private final CityMasterService cityMasterService;
    private final MapGateway mapGateway;
    private final RouteFareService routeFareService;
    private final IntercityCorridorService intercityCorridorService;
    private final EntityGroundingService entityGroundingService;

    private record Coord(double lat, double lng) {
    }

    public MultiModalGraph build(String originName, List<String> destinationCities, List<String> forbiddenModes) {
        return build(originName, destinationCities, forbiddenModes, List.of());
    }

    public MultiModalGraph build(String originName,
                                 List<String> destinationCities,
                                 List<String> forbiddenModes,
                                 List<String> preferredModes) {
        Set<String> preferredSet = normalizePreferredModes(preferredModes);
        List<String> nodes = new ArrayList<>();
        nodes.add(originName);
        for (String city : destinationCities) {
            if (city != null && !city.isBlank() && !nodes.contains(city)) {
                nodes.add(city);
            }
        }
        int n = nodes.size();
        List<Coord> coords = new ArrayList<>(n);
        List<KbCityProfile> profiles = new ArrayList<>(n);
        List<String> hubCityNames = new ArrayList<>(n);
        for (String stop : nodes) {
            Optional<EntityGroundingService.GroundedStop> grounded = entityGroundingService.groundStop(stop);
            String parentCity = grounded.map(EntityGroundingService.GroundedStop::parentCityName).orElse(stop);
            hubCityNames.add(parentCity);
            Optional<KbCityProfile> prof = cityMasterService.findByName(parentCity);
            profiles.add(prof.orElse(null));
            if (grounded.isPresent()) {
                coords.add(new Coord(grounded.get().latitude(), grounded.get().longitude()));
            } else {
                coords.add(resolveCoord(stop, prof));
            }
        }

        List<List<List<MultiModalEdge>>> adj = new ArrayList<>(n);
        for (int i = 0; i < n; i++) {
            List<List<MultiModalEdge>> row = new ArrayList<>(n);
            for (int j = 0; j < n; j++) {
                row.add(new ArrayList<>());
            }
            adj.add(row);
        }

        double totalMin = 0.0;
        double totalCost = 0.0;
        int edgeCount = 0;

        for (int u = 0; u < n; u++) {
            for (int v = 0; v < n; v++) {
                if (u == v) continue;
                String fromCity = hubCityNames.get(u);
                String toCity = hubCityNames.get(v);
                String fromLabel = nodes.get(u);
                String toLabel = nodes.get(v);
                double distKm = haversineKm(coords.get(u).lat(), coords.get(u).lng(), coords.get(v).lat(), coords.get(v).lng());

                boolean fromHasDbHubs = cityHubService.hasAnyDbHub(fromCity);
                boolean toHasDbHubs = cityHubService.hasAnyDbHub(toCity);
                boolean bothCanFly = (!fromHasDbHubs || cityHubService.hasRealAirport(fromCity))
                        && (!toHasDbHubs || cityHubService.hasRealAirport(toCity));
                boolean bothHaveRail = (!fromHasDbHubs || cityHubService.hasRealRailStation(fromCity))
                        && (!toHasDbHubs || cityHubService.hasRealRailStation(toCity));
                boolean seaSeparated = isSeaSeparated(fromCity, toCity);
                boolean hainanRailFerry = isHainanCrossStrait(fromCity, toCity);
                boolean ferryCorridor = isFerryCorridor(fromCity, toCity, distKm);

                List<TransportOption> rawOptions = transportGateway.queryOptions(fromCity, toCity, forbiddenModes);
                Map<String, TransportOption> byMode = new LinkedHashMap<>();
                for (TransportOption opt : rawOptions) {
                    if (opt == null || opt.getMode() == null) continue;
                    String mode = TransportMode.fromCode(opt.getMode()).code();
                    if ("FLIGHT".equals(mode) && (distKm < 320.0 || !bothCanFly)) {
                        continue;
                    }
                    if ("HSR".equals(mode) && (!bothHaveRail || seaSeparated)) {
                        continue;
                    }
                    if ("TRAIN".equals(mode) && (!bothHaveRail || (seaSeparated && !hainanRailFerry))) {
                        continue;
                    }
                    if ("DRIVE".equals(mode) && seaSeparated) {
                        continue;
                    }
                    // Ground mock gateway options to the true kb_city_profile haversine distance
                    // (eliminates legacy 520km / 149m / ¥218 fallback when cities aren't in the old 30-city map)
                    TransportOption grounded = groundMockOptionToDistance(fromCity, toCity, mode, distKm, opt);
                    byMode.putIfAbsent(mode, grounded);
                }

                // 1. FLIGHT: ensure hub-grounded flight exists on >= 450km corridors (or >= 320km sea-separated)
                if (isAllowed(forbiddenModes, "FLIGHT") && bothCanFly
                        && (distKm >= 450.0 || (seaSeparated && distKm >= 220.0))
                        && !byMode.containsKey("FLIGHT")) {
                    int flightMin = Math.max(70, (int) Math.round(distKm / 740.0 * 60.0) + 40);
                    BigDecimal minP = BigDecimal.valueOf(Math.max(380, Math.round(distKm * 0.52)));
                    BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(260, Math.round(distKm * 0.28))));
                    byMode.put("FLIGHT", buildOption(fromCity, toCity, "FLIGHT",
                            fromCity + "机场", toCity + "机场", flightMin, 95, minP, maxP));
                }

                // 2. INTERCITY: strictly whitelist-grounded cross-city metro & intercity rail (never guessed by distance)
                if (isAllowed(forbiddenModes, "INTERCITY") && !seaSeparated) {
                    intercityCorridorService.findBestCorridor(fromCity, toCity).ifPresent(corridor -> {
                        int buffer = corridor.isCrossCityMetro() ? 10 : 15;
                        String prefix = corridor.isCrossCityMetro() ? "CROSS_CITY_METRO:" : "INTERCITY_RAIL:";
                        byMode.put("INTERCITY", TransportOption.builder()
                                .fromCity(fromCity)
                                .toCity(toCity)
                                .mode("INTERCITY")
                                .fromStation(corridor.fromStation() != null ? corridor.fromStation() : fromCity + "轨交站")
                                .toStation(corridor.toStation() != null ? corridor.toStation() : toCity + "轨交站")
                                .durationMinutes(corridor.durationMinutes())
                                .transferBufferMinutes(buffer)
                                .priceMin(corridor.fareMin())
                                .priceMax(corridor.fareMax())
                                .verification("LIVE_VERIFIED")
                                .geometryType("GREAT_CIRCLE")
                                .provider(prefix + corridor.lineName())
                                .build());
                    });
                }

                // 3. TRAIN (including overnight sleeper on >= 450km rail corridors & Qiongzhou Strait rail-ferry to Hainan)
                if (isAllowed(forbiddenModes, "TRAIN") && (!seaSeparated || hainanRailFerry) && bothHaveRail && distKm >= 380.0
                        && !byMode.containsKey("TRAIN")) {
                    int sleeperMin = Math.max(360, (int) Math.round(distKm / (hainanRailFerry ? 78.0 : 105.0) * 60.0) + (hainanRailFerry ? 120 : 0));
                    BigDecimal sleeperMinPrice = BigDecimal.valueOf(Math.max(110, Math.round(distKm * 0.24)));
                    BigDecimal sleeperMaxPrice = BigDecimal.valueOf(Math.max(170, Math.round(distKm * 0.34)));
                    byMode.put("TRAIN", buildOption(fromCity, toCity, "TRAIN",
                            fromCity + "站", toCity + "站", sleeperMin, 35, sleeperMinPrice, sleeperMaxPrice));
                }

                // 4. FERRY / CRUISE: sea & island corridors (e.g. 海口↔湛江/北海, 三亚↔三沙, 大连↔烟台/威海, 珠澳港, 舟山)
                if (isAllowed(forbiddenModes, "FERRY") && ferryCorridor && !byMode.containsKey("FERRY")) {
                    boolean isXisha = "三沙".equals(fromCity) || "三沙".equals(toCity);
                    int ferryMin = isXisha ? 720 : Math.max(55, (int) Math.round(distKm / 38.0 * 60.0));
                    BigDecimal minP = isXisha ? BigDecimal.valueOf(1800) : BigDecimal.valueOf(Math.max(45, Math.round(distKm * 0.75)));
                    BigDecimal maxP = isXisha ? BigDecimal.valueOf(3600) : minP.add(BigDecimal.valueOf(Math.max(40, Math.round(distKm * 0.45))));
                    byMode.put("FERRY", buildOption(fromCity, toCity, "FERRY",
                            fromCity + "客运港", toCity + "客运港", ferryMin, 45, minP, maxP));
                }

                // 5. BUS: intercity coach / scenic shuttle (<= 550km land-connected, especially vital when HSR is absent)
                if (isAllowed(forbiddenModes, "BUS") && !seaSeparated
                        && (distKm <= 380.0 || (!bothHaveRail && distKm <= 600.0))
                        && !byMode.containsKey("BUS")) {
                    int busMin = Math.max(55, (int) Math.round(distKm / 72.0 * 60.0));
                    BigDecimal minP = BigDecimal.valueOf(Math.max(30, Math.round(distKm * 0.28)));
                    BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(20, Math.round(distKm * 0.12))));
                    byMode.put("BUS", buildOption(fromCity, toCity, "BUS",
                            fromCity + "客运站", toCity + "客运站", busMin, 25, minP, maxP));
                }

                // 6. DRIVE: road-trip / self-driving up to 1200km on land-connected corridors
                if (isAllowed(forbiddenModes, "DRIVE") && !seaSeparated && distKm <= 1200.0
                        && !byMode.containsKey("DRIVE")) {
                    int driveMin = Math.max(55, (int) Math.round(distKm / 82.0 * 60.0));
                    BigDecimal minP = BigDecimal.valueOf(Math.max(70, Math.round(distKm * 0.85)));
                    BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(60, Math.round(distKm * 0.20))));
                    byMode.put("DRIVE", buildOption(fromCity, toCity, "DRIVE",
                            fromCity + "市区", toCity + "市区", driveMin, 10, minP, maxP));
                }

                // 7. CHARTER: private car / carpool (especially for plateau/remote/scenic regions or non-HSR corridors)
                boolean scenicCharter = !bothHaveRail
                        || isScenicCharterCity(profiles.get(u))
                        || isScenicCharterCity(profiles.get(v));
                if (isAllowed(forbiddenModes, "CHARTER") && !seaSeparated && scenicCharter && distKm <= 900.0
                        && !byMode.containsKey("CHARTER")) {
                    int charterMin = Math.max(55, (int) Math.round(distKm / 78.0 * 60.0));
                    // Per-person carpool/charter estimate (assuming 2-4 travelers sharing)
                    BigDecimal minP = BigDecimal.valueOf(Math.max(90, Math.round(distKm * 0.55)));
                    BigDecimal maxP = BigDecimal.valueOf(Math.max(160, Math.round(distKm * 1.05)));
                    byMode.put("CHARTER", buildOption(fromCity, toCity, "CHARTER",
                            fromCity + "上门接送", toCity + "上门接送", charterMin, 10, minP, maxP));
                }

                // Strict preferredModes whitelist filter: when user explicitly specified transport mode(s)
                // (e.g. "自驾" -> [DRIVE], "全程高铁" -> [HSR, INTERCITY]), strip all non-matching modes
                // unless keeping them is required because no preferred mode is physically feasible on this leg.
                if (!preferredSet.isEmpty()) {
                    Map<String, TransportOption> filtered = new LinkedHashMap<>();
                    for (Map.Entry<String, TransportOption> e : byMode.entrySet()) {
                        String m = e.getKey();
                        boolean match = preferredSet.contains(m)
                                || (preferredSet.contains("DRIVE") && "FERRY".equals(m) && seaSeparated)
                                || (preferredSet.contains("HSR") && "INTERCITY".equals(m));
                        if (match) {
                            filtered.put(m, e.getValue());
                        }
                    }
                    if (!filtered.isEmpty()) {
                        byMode.clear();
                        byMode.putAll(filtered);
                    }
                }

                // Safety net: ensure at least one feasible edge exists between any two cities without violating forbidden FLIGHT
                if (byMode.isEmpty()) {
                    String fallbackMode = (seaSeparated && isAllowed(forbiddenModes, "FLIGHT"))
                            ? "FLIGHT"
                            : (hainanRailFerry ? "TRAIN" : (bothHaveRail ? "HSR" : "BUS"));
                    int dur = "FLIGHT".equals(fallbackMode)
                            ? Math.max(85, (int) Math.round(distKm / 720.0 * 60.0) + 45)
                            : ("HSR".equals(fallbackMode)
                            ? Math.max(45, (int) Math.round(distKm / 210.0 * 60.0))
                            : Math.max(60, (int) Math.round(distKm / 72.0 * 60.0)));
                    BigDecimal minP = BigDecimal.valueOf(Math.max(50, Math.round(distKm * ("FLIGHT".equals(fallbackMode) ? 0.55 : 0.38))));
                    BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(40, Math.round(distKm * 0.18))));
                    byMode.put(fallbackMode, buildOption(fromCity, toCity, fallbackMode,
                            fromCity + "枢纽", toCity + "枢纽", dur,
                            TransportMode.fromCode(fallbackMode).defaultTransferBufferMinutes(), minP, maxP));
                }

                List<MultiModalEdge> parallelEdges = new ArrayList<>();
                for (Map.Entry<String, TransportOption> entry : byMode.entrySet()) {
                    String mode = entry.getKey();
                    TransportOption opt = applyLiveOrCachedFare(fromCity, toCity, mode, entry.getValue());
                    boolean budgetMode = "TRAIN".equals(mode) || "BUS".equals(mode);

                    CityHubService.ResolvedHub fromHub = cityHubService.selectBestHub(
                            fromCity, mode, budgetMode, opt.getFromStation(), coords.get(u).lat(), coords.get(u).lng());
                    CityHubService.ResolvedHub toHub = cityHubService.selectBestHub(
                            toCity, mode, budgetMode, opt.getToStation(), coords.get(v).lat(), coords.get(v).lng());

                    int accessMin = fromHub.accessMinutes() + toHub.accessMinutes();
                    int bufferMin = opt.getTransferBufferMinutes() != null
                            ? opt.getTransferBufferMinutes()
                            : TransportMode.fromCode(mode).defaultTransferBufferMinutes();
                    int transitMin = opt.getDurationMinutes() != null ? opt.getDurationMinutes() : 120;
                    int doorToDoorMin = transitMin + bufferMin + accessMin;

                    double fareMin = opt.getPriceMin() != null ? opt.getPriceMin().doubleValue() : 150.0;
                    double fareMax = opt.getPriceMax() != null ? opt.getPriceMax().doubleValue() : fareMin * 1.2;
                    double avgFare = Math.max(20.0, (fareMin + fareMax) / 2.0 + fromHub.fareAdjustment() + toHub.fareAdjustment());
                    double accessCost = fromHub.accessCost().add(toHub.accessCost()).doubleValue();
                    double doorToDoorCost = avgFare + accessCost;

                    boolean overnightSleeper = "TRAIN".equals(mode) && distKm >= 450.0 && transitMin >= 360;
                    double effectiveCost = overnightSleeper
                            ? Math.max(50.0, doorToDoorCost - SLEEPER_HOTEL_SAVING_CNY)
                            : doorToDoorCost;

                    double fatigue = computeFatigue(mode, transitMin, accessMin, distKm);

                    MultiModalEdge edge = new MultiModalEdge(
                            u, v, fromLabel, toLabel, mode, opt, fromHub, toHub,
                            distKm, doorToDoorMin, doorToDoorCost, effectiveCost, fatigue, overnightSleeper
                    );
                    parallelEdges.add(edge);
                    totalMin += doorToDoorMin;
                    totalCost += effectiveCost;
                    edgeCount++;
                }
                adj.get(u).set(v, parallelEdges);
            }
        }

        double avgMin = edgeCount > 0 ? totalMin / edgeCount : 180.0;
        double avgCost = edgeCount > 0 ? totalCost / edgeCount : 300.0;
        return new MultiModalGraph(nodes, adj, avgMin, avgCost);
    }

    private TransportOption groundMockOptionToDistance(String fromCity, String toCity, String mode,
                                                       double distKm, TransportOption opt) {
        String provider = opt.getProvider() == null ? "" : opt.getProvider();
        boolean isMock = provider.isBlank()
                || "RAIL_REFERENCE_CATALOG".equals(provider)
                || "AVIATION_ESTIMATOR".equals(provider)
                || "ROAD_ESTIMATOR".equals(provider);
        if (!isMock || distKm <= 1.0) {
            return opt;
        }
        double routeKm = Math.max(40.0, distKm * 1.18);
        return switch (mode) {
            case "HSR" -> {
                double speed = distKm > 500.0 ? 250.0 : 210.0;
                int dur = Math.max(35, (int) Math.round(routeKm / speed * 60.0));
                BigDecimal minP = BigDecimal.valueOf(Math.max(45, Math.round(routeKm * 0.43)));
                BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(25, Math.round(routeKm * 0.12))));
                yield buildOption(fromCity, toCity, "HSR", opt.getFromStation(), opt.getToStation(), dur, 35, minP, maxP);
            }
            case "FLIGHT" -> {
                int dur = Math.max(70, (int) Math.round(distKm / 740.0 * 60.0) + 40);
                BigDecimal minP = BigDecimal.valueOf(Math.max(380, Math.round(distKm * 0.52)));
                BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(260, Math.round(distKm * 0.28))));
                yield buildOption(fromCity, toCity, "FLIGHT", opt.getFromStation(), opt.getToStation(), dur, 95, minP, maxP);
            }
            case "DRIVE" -> {
                int dur = Math.max(45, (int) Math.round(routeKm / 82.0 * 60.0));
                BigDecimal minP = BigDecimal.valueOf(Math.max(65, Math.round(routeKm * 0.80)));
                BigDecimal maxP = minP.add(BigDecimal.valueOf(Math.max(50, Math.round(routeKm * 0.18))));
                yield buildOption(fromCity, toCity, "DRIVE", opt.getFromStation(), opt.getToStation(), dur, 10, minP, maxP);
            }
            default -> opt;
        };
    }

    private TransportOption applyLiveOrCachedFare(String fromCity, String toCity, String modeCode, TransportOption fallback) {
        TransportMode mode = TransportMode.fromCode(modeCode);
        Optional<FareQuote> resolved = routeFareService.resolveFare(fromCity, toCity, mode, null);
        if (resolved.isEmpty()) {
            return fallback;
        }
        FareQuote q = resolved.get();
        return TransportOption.builder()
                .fromCity(fromCity)
                .toCity(toCity)
                .mode(mode.code())
                .fromStation(q.fromStation() != null ? q.fromStation() : fallback.getFromStation())
                .toStation(q.toStation() != null ? q.toStation() : fallback.getToStation())
                .durationMinutes(q.durationMinutes())
                .transferBufferMinutes(fallback.getTransferBufferMinutes())
                .priceMin(q.priceMin())
                .priceMax(q.priceMax())
                .provider(q.provider())
                .verification(q.verification())
                .geometryType(fallback.getGeometryType())
                .build();
    }

    private TransportOption buildOption(String fromCity, String toCity, String mode,
                                        String fromStation, String toStation,
                                        int durationMin, int bufferMin,
                                        BigDecimal minPrice, BigDecimal maxPrice) {
        return TransportOption.builder()
                .fromCity(fromCity)
                .toCity(toCity)
                .mode(mode)
                .fromStation(fromStation)
                .toStation(toStation)
                .durationMinutes(durationMin)
                .transferBufferMinutes(bufferMin)
                .priceMin(minPrice)
                .priceMax(maxPrice)
                .verification("ESTIMATED")
                .geometryType("GREAT_CIRCLE")
                .provider("HUB_GROUNDED_ESTIMATOR")
                .build();
    }

    private Set<String> normalizePreferredModes(List<String> preferredModes) {
        if (preferredModes == null || preferredModes.isEmpty()) {
            return Set.of();
        }
        java.util.LinkedHashSet<String> set = new java.util.LinkedHashSet<>();
        for (String raw : preferredModes) {
            if (raw != null && !raw.isBlank()) {
                set.add(TransportMode.fromCode(raw).code());
            }
        }
        return set;
    }

    private boolean isAllowed(List<String> forbiddenModes, String mode) {
        if (forbiddenModes == null || forbiddenModes.isEmpty()) {
            return true;
        }
        for (String f : forbiddenModes) {
            if (f == null) continue;
            if (mode.equalsIgnoreCase(f) || TransportMode.fromCode(f).code().equals(mode)) {
                return false;
            }
        }
        return true;
    }

    private boolean isHainanCrossStrait(String a, String b) {
        if ("三沙".equals(a) || "三沙".equals(b) || TAIWAN_CITIES.contains(a) || TAIWAN_CITIES.contains(b)) {
            return false;
        }
        return HAINAN_CITIES.contains(a) != HAINAN_CITIES.contains(b);
    }

    private boolean isSeaSeparated(String a, String b) {
        if ("三沙".equals(a) || "三沙".equals(b)) return true;
        boolean aHainan = HAINAN_CITIES.contains(a);
        boolean bHainan = HAINAN_CITIES.contains(b);
        if (aHainan != bHainan) return true;
        boolean aTaiwan = TAIWAN_CITIES.contains(a);
        boolean bTaiwan = TAIWAN_CITIES.contains(b);
        return aTaiwan != bTaiwan;
    }

    private boolean isFerryCorridor(String a, String b, double distKm) {
        if ("三沙".equals(a) || "三沙".equals(b)) {
            return "三亚".equals(a) || "三亚".equals(b);
        }
        if ((HAINAN_CITIES.contains(a) && ("湛江".equals(b) || "北海".equals(b)))
                || (HAINAN_CITIES.contains(b) && ("湛江".equals(a) || "北海".equals(a)))) {
            return true;
        }
        if (("大连".equals(a) && ("烟台".equals(b) || "威海".equals(b)))
                || ("大连".equals(b) && ("烟台".equals(a) || "威海".equals(a)))) {
            return true;
        }
        if (FERRY_PORT_CITIES.contains(a) && FERRY_PORT_CITIES.contains(b) && distKm <= 320.0) {
            return ("舟山".equals(a) || "舟山".equals(b))
                    || ("香港".equals(a) || "香港".equals(b))
                    || ("澳门".equals(a) || "澳门".equals(b));
        }
        return false;
    }

    private boolean isCrossBorderPair(String a, String b) {
        return ("深圳".equals(a) && "香港".equals(b)) || ("香港".equals(a) && "深圳".equals(b))
                || ("珠海".equals(a) && "澳门".equals(b)) || ("澳门".equals(a) && "珠海".equals(b));
    }

    private boolean isScenicCharterCity(KbCityProfile p) {
        if (p == null) return false;
        if (p.getRegion() != null && SCENIC_CHARTER_REGIONS.contains(p.getRegion())) return true;
        return "内蒙古".equals(p.getProvince()) || "海南".equals(p.getProvince());
    }

    private double computeFatigue(String mode, int transitMin, int accessMin, double distKm) {
        double hours = transitMin / 60.0;
        return switch (mode) {
            case "INTERCITY" -> 0.85 + hours * 0.22 + accessMin * 0.006;
            case "HSR" -> 1.0 + hours * 0.28 + accessMin * 0.008;
            case "FLIGHT" -> 1.35 + hours * 0.25 + accessMin * 0.015;
            case "TRAIN" -> 1.45 + hours * 0.22 + accessMin * 0.01;
            case "CHARTER" -> 1.15 + hours * 0.26;
            case "FERRY" -> 1.30 + hours * 0.24 + accessMin * 0.01;
            case "BUS" -> 1.65 + hours * 0.40 + accessMin * 0.01;
            case "DRIVE" -> (hours > 5.0 ? 2.8 : 1.3) + hours * 0.45 + (distKm > 600 ? 1.5 : 0.0);
            default -> 1.6 + hours * 0.35 + accessMin * 0.01;
        };
    }

    private Coord resolveCoord(String cityName, Optional<KbCityProfile> dbCity) {
        if (dbCity.isPresent() && dbCity.get().getLatitude() != null && dbCity.get().getLongitude() != null) {
            return new Coord(dbCity.get().getLatitude(), dbCity.get().getLongitude());
        }
        Optional<EntityGroundingService.GroundedCity> grounded = entityGroundingService.ground(cityName);
        if (grounded.isPresent()) {
            return new Coord(grounded.get().latitude(), grounded.get().longitude());
        }
        Optional<PlaceCandidate> mapPlace = mapGateway.findByNameOrCode(cityName);
        if (mapPlace.isPresent() && mapPlace.get().getLatitude() != 0.0) {
            return new Coord(mapPlace.get().getLatitude(), mapPlace.get().getLongitude());
        }
        return new Coord(34.3416, 108.9398);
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
}
