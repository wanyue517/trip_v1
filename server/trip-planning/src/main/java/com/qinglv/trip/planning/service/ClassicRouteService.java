package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.planning.domain.entity.KbClassicRoute;
import com.qinglv.trip.planning.mapper.KbClassicRouteMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DB-backed Classic Route Catalog (kb_classic_route).
 * Provides grounded multi-stop routes (mixing CITY and SCENIC_ANCHOR stops)
 * so recommendation cards and route planning share the exact same DB truth.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ClassicRouteService {

    private final KbClassicRouteMapper classicRouteMapper;
    private final ObjectMapper objectMapper;

    public record RouteStopSpec(
            String nodeType,
            String name,
            String parentCity,
            Double lat,
            Double lng
    ) {
        public String displayLabel() {
            if ("SCENIC_ANCHOR".equalsIgnoreCase(nodeType)
                    && parentCity != null && !parentCity.isBlank()
                    && !name.contains(parentCity)) {
                return name + "(" + parentCity + ")";
            }
            return name;
        }
    }

    public List<KbClassicRoute> listAllEnabled() {
        return classicRouteMapper.selectList(new LambdaQueryWrapper<KbClassicRoute>()
                .eq(KbClassicRoute::getEnabled, true)
                .orderByDesc(KbClassicRoute::getPopularity));
    }

    public List<KbClassicRoute> findMatchingRoutes(String originCity, String regionOrQuery, String transportMode, int limit) {
        List<KbClassicRoute> all = listAllEnabled();
        if (all.isEmpty()) {
            return List.of();
        }
        String normOrigin = originCity == null ? "" : originCity.replace("市", "").trim();
        String q = regionOrQuery == null ? "" : regionOrQuery.trim();
        String mode = transportMode == null ? "" : transportMode.trim().toUpperCase();

        record Scored(KbClassicRoute route, int score) {}
        List<Scored> scored = new ArrayList<>();
        for (KbClassicRoute r : all) {
            int score = 0;
            boolean originMatch = !normOrigin.isBlank() && normOrigin.equals(r.getOriginCity());
            if (originMatch) {
                score += 60;
            }
            if (!q.isBlank()) {
                if (r.getRegionTag() != null && !r.getRegionTag().isBlank() && q.contains(r.getRegionTag())) {
                    score += 55;
                }
                if (r.getTitle() != null && (q.contains(r.getTitle()) || r.getTitle().contains(q))) {
                    score += 45;
                }
                if (r.getSummary() != null && q.contains(r.getRegionTag() != null ? r.getRegionTag() : "")) {
                    score += 5;
                }
            }
            if (!mode.isBlank() && mode.equalsIgnoreCase(r.getTransportMode())) {
                score += 20;
            }
            if (score >= 55) {
                score += (r.getPopularity() != null ? r.getPopularity() / 5 : 15);
                scored.add(new Scored(r, score));
            }
        }
        scored.sort((a, b) -> Integer.compare(b.score(), a.score()));
        return scored.stream().limit(limit).map(Scored::route).toList();
    }

    public List<RouteStopSpec> parseStops(KbClassicRoute route) {
        if (route == null || route.getNodesJson() == null || route.getNodesJson().isBlank()) {
            return List.of();
        }
        try {
            List<Map<String, Object>> raw = objectMapper.readValue(route.getNodesJson(), new TypeReference<>() {});
            List<RouteStopSpec> stops = new ArrayList<>();
            for (Map<String, Object> item : raw) {
                String nodeType = String.valueOf(item.getOrDefault("nodeType", "CITY"));
                String name = String.valueOf(item.getOrDefault("name", "")).trim();
                String parentCity = item.get("parentCity") != null ? String.valueOf(item.get("parentCity")).trim() : name;
                Double lat = item.get("lat") instanceof Number n ? n.doubleValue() : null;
                Double lng = item.get("lng") instanceof Number n ? n.doubleValue() : null;
                if (!name.isBlank()) {
                    stops.add(new RouteStopSpec(nodeType, name, parentCity, lat, lng));
                }
            }
            return stops;
        } catch (Exception ex) {
            log.warn("Failed to parse nodes_json for classic route {}: {}", route.getRouteCode(), ex.getMessage());
            return List.of();
        }
    }

    public Map<String, Object> toRecommendCombo(KbClassicRoute route, Integer requestedDays) {
        List<RouteStopSpec> stops = parseStops(route);
        List<String> displayStops = stops.stream().map(RouteStopSpec::displayLabel).toList();
        int recDays = requestedDays != null && requestedDays > 0
                ? requestedDays
                : (route.getMinDays() != null ? route.getMinDays() : 5);
        String dayBadge = (route.getMinDays() != null && route.getMaxDays() != null
                && !route.getMinDays().equals(route.getMaxDays()))
                ? (route.getMinDays() + "–" + route.getMaxDays() + "天")
                : (recDays + "天");

        Map<String, Object> combo = new LinkedHashMap<>();
        combo.put("id", "classic_" + route.getRouteCode());
        combo.put("comboId", "classic_" + route.getRouteCode());
        combo.put("routeCode", route.getRouteCode());
        combo.put("title", route.getTitle());
        combo.put("cities", displayStops);
        combo.put("days", recDays);
        combo.put("roundTrip", Boolean.TRUE.equals(route.getRoundTrip()));
        combo.put("transportMode", route.getTransportMode());
        combo.put("tag", dayBadge + " · " + ("DRIVE".equalsIgnoreCase(route.getTransportMode()) ? "经典自驾" : "经典环线"));
        combo.put("reason", route.getSummary() != null && !route.getSummary().isBlank()
                ? route.getSummary()
                : String.join(" → ", displayStops));
        return combo;
    }
}
