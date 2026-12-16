package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.planning.domain.entity.KbCityHub;
import com.qinglv.trip.planning.mapper.KbCityHubMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Multi-hub transport resolver and door-to-door hub selector.
 * Resolves exact station/airport coordinates and urban access cost/time from kb_city_hub
 * (admin-managed DB) or falls back to live MapGateway POI lookup when a city has no DB hubs yet.
 */
@Service
@RequiredArgsConstructor
public class CityHubService {

    private final KbCityHubMapper hubMapper;
    private final MapGateway mapGateway;
    private final CityMasterService cityMasterService;
    private final ConcurrentHashMap<String, ResolvedHub> liveHubCache = new ConcurrentHashMap<>();

    public List<KbCityHub> findEnabledHubs(String cityName, String mode) {
        if (cityName == null || cityName.isBlank()) {
            return List.of();
        }
        String normalizedCity = normalizeCityName(cityName);
        LambdaQueryWrapper<KbCityHub> wrapper = new LambdaQueryWrapper<KbCityHub>()
                .eq(KbCityHub::getCityName, normalizedCity)
                .eq(KbCityHub::getEnabled, true);

        if ("FLIGHT".equalsIgnoreCase(mode)) {
            wrapper.eq(KbCityHub::getHubType, "AIRPORT");
        } else if ("TRAIN".equalsIgnoreCase(mode)) {
            wrapper.eq(KbCityHub::getHubType, "TRAIN");
            List<KbCityHub> trainHubs = hubMapper.selectList(wrapper);
            if (!trainHubs.isEmpty()) {
                return trainHubs;
            }
            return hubMapper.selectList(new LambdaQueryWrapper<KbCityHub>()
                    .eq(KbCityHub::getCityName, normalizedCity)
                    .eq(KbCityHub::getEnabled, true)
                    .in(KbCityHub::getHubType, List.of("HSR", "TRAIN")));
        } else if ("RAIL".equalsIgnoreCase(mode) || "HSR".equalsIgnoreCase(mode)) {
            wrapper.eq(KbCityHub::getHubType, "HSR");
            List<KbCityHub> hsrHubs = hubMapper.selectList(wrapper);
            if (!hsrHubs.isEmpty()) {
                return hsrHubs;
            }
            return hubMapper.selectList(new LambdaQueryWrapper<KbCityHub>()
                    .eq(KbCityHub::getCityName, normalizedCity)
                    .eq(KbCityHub::getEnabled, true)
                    .in(KbCityHub::getHubType, List.of("HSR", "TRAIN")));
        } else if ("BUS".equalsIgnoreCase(mode)) {
            wrapper.eq(KbCityHub::getHubType, "BUS");
        } else if ("FERRY".equalsIgnoreCase(mode)) {
            wrapper.eq(KbCityHub::getHubType, "PORT");
        }
        return hubMapper.selectList(wrapper);
    }

    public boolean hasAnyDbHub(String cityName) {
        if (cityName == null || cityName.isBlank()) return false;
        String normalizedCity = normalizeCityName(cityName);
        Long count = hubMapper.selectCount(new LambdaQueryWrapper<KbCityHub>()
                .eq(KbCityHub::getCityName, normalizedCity)
                .eq(KbCityHub::getEnabled, true));
        return count != null && count > 0;
    }

    public boolean hasRealAirport(String cityName) {
        if (cityName == null || cityName.isBlank()) return false;
        String normalizedCity = normalizeCityName(cityName);
        Long count = hubMapper.selectCount(new LambdaQueryWrapper<KbCityHub>()
                .eq(KbCityHub::getCityName, normalizedCity)
                .eq(KbCityHub::getEnabled, true)
                .eq(KbCityHub::getHubType, "AIRPORT"));
        return count != null && count > 0;
    }

    public boolean hasRealRailStation(String cityName) {
        if (cityName == null || cityName.isBlank()) return false;
        String normalizedCity = normalizeCityName(cityName);
        List<KbCityHub> hubs = hubMapper.selectList(new LambdaQueryWrapper<KbCityHub>()
                .eq(KbCityHub::getCityName, normalizedCity)
                .eq(KbCityHub::getEnabled, true)
                .in(KbCityHub::getHubType, List.of("HSR", "TRAIN")));
        return hubs.stream().anyMatch(h -> {
            String n = h.getHubName() == null ? "" : h.getHubName();
            return !n.contains("汽车") && !n.contains("客运") && !n.contains("邮轮") && !n.contains("码头") && !n.contains("建设中") && !n.contains("在建");
        });
    }

    /**
     * Selects the best hub for a city under the given planning strategy by evaluating
     * door-to-door total cost (estimated fare adjustment + urban access cost) and access time.
     *
     * @param cityName        City name
     * @param mode            HSR / TRAIN / FLIGHT / DRIVE / CHARTER / BUS / FERRY / INTERCITY
     * @param budgetOptimized true for BUDGET_COMFORT, false for EFFICIENCY / EN_ROUTE_DEPTH
     * @param preferredName   Optional station name hint from transport gateway
     * @param fallbackLat     City center latitude fallback
     * @param fallbackLng     City center longitude fallback
     */
    public ResolvedHub selectBestHub(String cityName,
                                     String mode,
                                     boolean budgetOptimized,
                                     String preferredName,
                                     Double fallbackLat,
                                     Double fallbackLng) {
        String normalizedCity = normalizeCityName(cityName);
        String upperMode = mode == null ? "HSR" : mode.trim().toUpperCase();

        if ("DRIVE".equals(upperMode) || "CHARTER".equals(upperMode)) {
            return new ResolvedHub(
                    preferredName != null && !preferredName.isBlank() ? preferredName : normalizedCity + "市区",
                    upperMode,
                    "CORE",
                    fallbackLat,
                    fallbackLng,
                    null,
                    0,
                    BigDecimal.ZERO,
                    0,
                    BigDecimal.ZERO,
                    0.0
            );
        }
        if ("FERRY".equals(upperMode)) {
            String portName = preferredName != null && !preferredName.isBlank() ? preferredName : normalizedCity + "客运港";
            return new ResolvedHub(portName, "PORT", "MAIN", fallbackLat, fallbackLng, null, 20, BigDecimal.valueOf(5), 20, BigDecimal.valueOf(30), 0.0);
        }
        if ("BUS".equals(upperMode)) {
            List<KbCityHub> busHubs = findEnabledHubs(cityName, "BUS");
            if (!busHubs.isEmpty()) {
                return toResolvedHub(busHubs.get(0), budgetOptimized);
            }
            String busName = preferredName != null && !preferredName.isBlank() ? preferredName : normalizedCity + "客运站";
            return new ResolvedHub(busName, "BUS", "CORE", fallbackLat, fallbackLng, null, 15, BigDecimal.valueOf(3), 15, BigDecimal.valueOf(20), 0.0);
        }

        if ("INTERCITY".equals(upperMode) && preferredName != null && !preferredName.isBlank()) {
            return new ResolvedHub(preferredName, "INTERCITY", "CORE", fallbackLat, fallbackLng, null, 12, BigDecimal.valueOf(4), 12, BigDecimal.valueOf(18), 0.0);
        }

        String lookupMode = "INTERCITY".equals(upperMode) ? "HSR" : upperMode;
        List<KbCityHub> hubs = findEnabledHubs(cityName, lookupMode);
        if (!hubs.isEmpty()) {
            KbCityHub selected = hubs.stream()
                    .min(Comparator.comparingDouble(h -> doorToDoorPenalty(h, budgetOptimized)))
                    .orElse(hubs.get(0));
            return toResolvedHub(selected, budgetOptimized);
        }

        // Fallback: live MapGateway POI lookup cached per (cityName, mode) to avoid redundant HTTP calls
        String cacheKey = normalizedCity + "|" + lookupMode;
        return liveHubCache.computeIfAbsent(cacheKey, k -> {
            String suffix = "FLIGHT".equalsIgnoreCase(mode) ? "机场"
                    : ("TRAIN".equalsIgnoreCase(mode) ? "火车站" : "高铁站");
            String queryName = normalizedCity + suffix;

            List<PlaceCandidate> poiMatches = mapGateway.searchPlaces(queryName);
            boolean isAirport = "FLIGHT".equalsIgnoreCase(mode);
            double maxAllowedKm = isAirport ? 65.0 : 35.0;
            Optional<PlaceCandidate> validPoi = poiMatches.stream()
                    .filter(p -> isValidChinaCoord(p.getLatitude(), p.getLongitude()))
                    .filter(p -> isValidHubPoiName(p.getName(), mode))
                    .filter(p -> fallbackLat == null || fallbackLng == null
                            || !isValidChinaCoord(fallbackLat, fallbackLng)
                            || haversineKm(p.getLatitude(), p.getLongitude(), fallbackLat, fallbackLng) <= maxAllowedKm)
                    .findFirst();

            if (validPoi.isPresent()) {
                PlaceCandidate poi = validPoi.get();
                String hubType = isAirport ? "AIRPORT" : ("TRAIN".equalsIgnoreCase(mode) ? "TRAIN" : "HSR");
                int metroMin = isAirport ? 45 : 25;
                BigDecimal metroCost = BigDecimal.valueOf(isAirport ? 25 : 6);
                int taxiMin = isAirport ? 40 : 25;
                BigDecimal taxiCost = BigDecimal.valueOf(isAirport ? 90 : 35);
                backfillHubSafe(normalizedCity, poi.getName(), hubType, poi.getLatitude(), poi.getLongitude(),
                        metroMin, metroCost, taxiMin, taxiCost);
                return new ResolvedHub(
                        poi.getName(),
                        hubType,
                        "MAIN",
                        poi.getLatitude(),
                        poi.getLongitude(),
                        null,
                        metroMin,
                        metroCost,
                        taxiMin,
                        taxiCost,
                        0.0
                );
            }

            String fallbackHubName = isAirport ? (normalizedCity + "机场") : (normalizedCity + "站");
            return new ResolvedHub(
                    fallbackHubName,
                    isAirport ? "AIRPORT" : ("TRAIN".equalsIgnoreCase(mode) ? "TRAIN" : "HSR"),
                    "MAIN",
                    fallbackLat,
                    fallbackLng,
                    null,
                    isAirport ? 45 : 25,
                    BigDecimal.valueOf(isAirport ? 20 : 5),
                    isAirport ? 40 : 25,
                    BigDecimal.valueOf(isAirport ? 85 : 35),
                    0.0
            );
        });
    }

    public Optional<KbCityHub> findByCityAndHubName(String cityName, String hubName) {
        if (cityName == null || hubName == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(hubMapper.selectOne(new LambdaQueryWrapper<KbCityHub>()
                .eq(KbCityHub::getCityName, normalizeCityName(cityName))
                .eq(KbCityHub::getHubName, hubName.trim())
                .last("LIMIT 1")));
    }

    public List<KbCityHub> listAllAdmin(String cityName, String hubType) {
        LambdaQueryWrapper<KbCityHub> wrapper = new LambdaQueryWrapper<KbCityHub>()
                .orderByAsc(KbCityHub::getCityName, KbCityHub::getHubType, KbCityHub::getDistanceToCenterKm);
        if (cityName != null && !cityName.isBlank()) {
            wrapper.eq(KbCityHub::getCityName, normalizeCityName(cityName));
        }
        if (hubType != null && !hubType.isBlank()) {
            wrapper.eq(KbCityHub::getHubType, hubType.trim().toUpperCase());
        }
        return hubMapper.selectList(wrapper);
    }

    public KbCityHub saveOrUpdateHub(KbCityHub hub) {
        hub.setCityName(normalizeCityName(hub.getCityName()));
        if (hub.getCityId() == null) {
            hub.setCityId(cityMasterService.resolveCityId(hub.getCityName()));
        }
        if (hub.getId() == null) {
            hub.setId(IdGenerator.nextId());
        }
        if (hub.getHubTier() == null || hub.getHubTier().isBlank()) {
            hub.setHubTier("MAIN");
        }
        if (hub.getDistanceToCenterKm() == null) {
            hub.setDistanceToCenterKm(8.0);
        }
        if (hub.getMetroMinutes() == null) {
            hub.setMetroMinutes(25);
        }
        if (hub.getMetroCost() == null) {
            hub.setMetroCost(BigDecimal.valueOf(5));
        }
        if (hub.getTaxiMinutes() == null) {
            hub.setTaxiMinutes(25);
        }
        if (hub.getTaxiCost() == null) {
            hub.setTaxiCost(BigDecimal.valueOf(35));
        }
        if (hub.getRecommended() == null) {
            hub.setRecommended(true);
        }
        if (hub.getEnabled() == null) {
            hub.setEnabled(true);
        }
        if (hub.getCreatedAt() == null) {
            hub.setCreatedAt(Instant.now());
        }
        hubMapper.insert(hub);
        return hub;
    }

    public void deleteHub(Long id) {
        hubMapper.deleteById(id);
    }

    private void backfillHubSafe(String cityName, String hubName, String hubType,
                                 double lat, double lng,
                                 int metroMin, BigDecimal metroCost, int taxiMin, BigDecimal taxiCost) {
        try {
            Long exists = hubMapper.selectCount(new LambdaQueryWrapper<KbCityHub>()
                    .eq(KbCityHub::getCityName, cityName)
                    .eq(KbCityHub::getHubName, hubName));
            if (exists != null && exists > 0) return;

            KbCityHub hub = new KbCityHub();
            hub.setId(IdGenerator.nextId());
            hub.setCityId(cityMasterService.resolveCityId(cityName));
            hub.setCityCode(cityMasterService.findByName(cityName).map(c -> c.getCityCode()).orElse("CN-AUTO"));
            hub.setCityName(cityName);
            hub.setHubName(hubName);
            hub.setHubType(hubType);
            hub.setHubTier("MAIN");
            hub.setLatitude(lat);
            hub.setLongitude(lng);
            hub.setDistanceToCenterKm("AIRPORT".equals(hubType) ? 25.0 : 8.0);
            hub.setMetroMinutes(metroMin);
            hub.setMetroCost(metroCost);
            hub.setTaxiMinutes(taxiMin);
            hub.setTaxiCost(taxiCost);
            hub.setRecommended(true);
            hub.setEnabled(true);
            hub.setCreatedAt(Instant.now());
            hubMapper.insert(hub);
        } catch (Exception ignored) {
            // Write-through backfill is best-effort and must never fail planning
        }
    }

    /**
     * Lower penalty = better hub.
     * Evaluates real door-to-door total cost (fare delta + urban access cost) and access time.
     * Remote SUBURB hubs with cheap intercity tickets but expensive taxi/long metro automatically
     * lose when their real door-to-door cost/time exceeds a CORE/MAIN hub.
     */
    public double doorToDoorPenalty(KbCityHub hub, boolean budgetOptimized) {
        boolean hasMetro = hub.getMetroLines() != null && !hub.getMetroLines().isBlank();
        double accessMin = hasMetro
                ? (hub.getMetroMinutes() != null ? hub.getMetroMinutes() : 30)
                : (hub.getTaxiMinutes() != null ? hub.getTaxiMinutes() : 40);
        double accessCost = hasMetro
                ? (hub.getMetroCost() != null ? hub.getMetroCost().doubleValue() : 6.0)
                : (hub.getTaxiCost() != null ? hub.getTaxiCost().doubleValue() : 50.0);
        double taxiCost = hub.getTaxiCost() != null ? hub.getTaxiCost().doubleValue() : 40.0;

        // Conventional TRAIN / SUBURB hubs may have slightly lower ticket fare,
        // represented as a small fare credit (-25 CNY) only in budget mode, while still paying full access cost!
        double fareDelta = 0.0;
        if (budgetOptimized && "TRAIN".equalsIgnoreCase(hub.getHubType())) {
            fareDelta = -25.0;
        } else if (budgetOptimized && "SUBURB".equalsIgnoreCase(hub.getHubTier())) {
            fareDelta = -20.0;
        }

        double effectiveAccessCost = hasMetro ? (accessCost * 0.6 + taxiCost * 0.4) : taxiCost;
        double tierPenalty = switch (hub.getHubTier() == null ? "MAIN" : hub.getHubTier().toUpperCase()) {
            case "CORE" -> 0.0;
            case "MAIN" -> 8.0;
            case "SUBURB" -> budgetOptimized ? 28.0 : 55.0;
            default -> 15.0;
        };

        if (budgetOptimized) {
            // Budget mode weights real door-to-door money heavily, but still penalizes excessive time
            return (fareDelta + effectiveAccessCost) * 1.4 + accessMin * 0.8 + tierPenalty;
        } else {
            // Efficiency/Comfort mode weights time & metro convenience heavily
            return accessMin * 1.8 + effectiveAccessCost * 0.6 + tierPenalty + (hasMetro ? -10.0 : 18.0);
        }
    }

    private ResolvedHub toResolvedHub(KbCityHub h, boolean budgetOptimized) {
        boolean hasMetro = h.getMetroLines() != null && !h.getMetroLines().isBlank();
        int accessMin = hasMetro
                ? (h.getMetroMinutes() != null ? h.getMetroMinutes() : 25)
                : (h.getTaxiMinutes() != null ? h.getTaxiMinutes() : 35);
        BigDecimal accessCost = hasMetro
                ? (h.getMetroCost() != null ? h.getMetroCost() : BigDecimal.valueOf(5))
                : (h.getTaxiCost() != null ? h.getTaxiCost() : BigDecimal.valueOf(40));
        double fareAdjustment = 0.0;
        if (budgetOptimized && "TRAIN".equalsIgnoreCase(h.getHubType())) {
            fareAdjustment = -30.0;
        }
        return new ResolvedHub(
                h.getHubName(),
                h.getHubType(),
                h.getHubTier(),
                h.getLatitude(),
                h.getLongitude(),
                h.getMetroLines(),
                accessMin,
                accessCost,
                h.getTaxiMinutes() != null ? h.getTaxiMinutes() : accessMin,
                h.getTaxiCost() != null ? h.getTaxiCost() : accessCost,
                fareAdjustment
        );
    }

    private boolean isValidHubPoiName(String name, String mode) {
        if (name == null || name.isBlank()) return false;
        if ("FLIGHT".equalsIgnoreCase(mode)) {
            return name.contains("机场") && !name.contains("大巴") && !name.contains("酒店") && !name.contains("停车场");
        }
        if ("BUS".equalsIgnoreCase(mode)) {
            return name.contains("汽车") || name.contains("客运");
        }
        // RAIL / HSR / TRAIN: strictly reject bus stations, metro stations, parking lots, ticket offices
        if (name.contains("汽车") || name.contains("客运") || name.contains("公交")
                || name.contains("地铁") || name.contains("停车场") || name.contains("售票")
                || name.contains("货运") || name.contains("物流") || name.contains("出站口") || name.contains("进站口")) {
            return false;
        }
        return name.endsWith("站") || name.contains("火车站") || name.contains("高铁站");
    }

    private String normalizeCityName(String name) {
        String trimmed = name.trim();
        return trimmed.endsWith("市") && trimmed.length() > 2
                ? trimmed.substring(0, trimmed.length() - 1)
                : trimmed;
    }

    private boolean isValidChinaCoord(double lat, double lng) {
        return lat >= 18.0 && lat <= 54.0 && lng >= 73.0 && lng <= 136.0;
    }

    private double haversineKm(double lat1, double lng1, double lat2, double lng2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    public record ResolvedHub(
            String hubName,
            String hubType,
            String hubTier,
            Double latitude,
            Double longitude,
            String metroLines,
            int accessMinutes,
            BigDecimal accessCost,
            int taxiMinutes,
            BigDecimal taxiCost,
            double fareAdjustment
    ) {
        public String formatAccessBrief() {
            String via = (metroLines != null && !metroLines.isBlank())
                    ? "地铁" + metroLines + "约" + accessMinutes + "分"
                    : "打车约" + taxiMinutes + "分/¥" + taxiCost.intValue();
            return hubName + "（" + via + "）";
        }
    }
}
