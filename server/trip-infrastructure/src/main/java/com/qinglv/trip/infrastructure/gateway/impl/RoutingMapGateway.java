package com.qinglv.trip.infrastructure.gateway.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.config.InfrastructureProperties;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpResponse;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Primary MapGateway routing between Amap Web API (when MAP_PROVIDER=amap & AMAP_WEB_KEY is set)
 * and the built-in SmartMockMapGateway catalog.
 */
@Slf4j
@Primary
@Component
@RequiredArgsConstructor
public class RoutingMapGateway implements MapGateway {

    private final InfrastructureProperties props;
    private final SmartMockMapGateway mockMapGateway;
    private final ObjectMapper objectMapper;

    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

    private record AroundCacheEntry(List<PlaceCandidate> items, Instant expiresAt) {}
    private final ConcurrentHashMap<String, AroundCacheEntry> aroundCache = new ConcurrentHashMap<>();
    private static final Duration AROUND_CACHE_TTL = Duration.ofMinutes(10);

    public boolean isAmapLive() {
        return "amap".equalsIgnoreCase(props.getMapProvider())
                && props.getAmapWebKey() != null
                && !props.getAmapWebKey().isBlank();
    }

    @Override
    public List<PlaceCandidate> searchPlaces(String keyword) {
        if (keyword == null || keyword.isBlank() || !isAmapLive()) {
            return mockMapGateway.searchPlaces(keyword);
        }
        try {
            String encoded = URLEncoder.encode(keyword.trim(), StandardCharsets.UTF_8);
            String url = "https://restapi.amap.com/v5/place/text?key=" + props.getAmapWebKey().trim()
                    + "&keywords=" + encoded + "&page_size=10";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                List<PlaceCandidate> parsed = parseAmapPlaceTextResponse(resp.body());
                if (!parsed.isEmpty()) {
                    return parsed;
                }
            }
        } catch (Exception ex) {
            log.warn("Amap place search failed ({}), falling back to mock catalog", ex.getMessage());
        }
        return mockMapGateway.searchPlaces(keyword);
    }

    @Override
    public Optional<PlaceCandidate> findByNameOrCode(String query) {
        // Check local verified city catalog first for instant resolution of major Chinese cities
        Optional<PlaceCandidate> local = mockMapGateway.findByNameOrCode(query);
        if (local.isPresent() || !isAmapLive() || query == null || query.isBlank()) {
            return local;
        }
        try {
            String encoded = URLEncoder.encode(query.trim(), StandardCharsets.UTF_8);
            String url = "https://restapi.amap.com/v3/geocode/geo?key=" + props.getAmapWebKey().trim()
                    + "&address=" + encoded;
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                return parseAmapGeocodeResponse(resp.body(), query.trim());
            }
        } catch (Exception ex) {
            log.warn("Amap geocode failed ({})", ex.getMessage());
        }
        return Optional.empty();
    }

    @Override
    public List<PlaceCandidate> listPopularCities() {
        return mockMapGateway.listPopularCities();
    }

    @Override
    public List<PlaceCandidate> findEnRouteCandidates(String fromCity, String toCity, List<String> excludedCities) {
        return mockMapGateway.findEnRouteCandidates(fromCity, toCity, excludedCities);
    }

    @Override
    public List<PlaceCandidate> searchAround(double latitude, double longitude, String types, String keywords, int radiusMeters) {
        if (!isAmapLive()) {
            return List.of();
        }
        int safeRadius = Math.max(300, Math.min(10000, radiusMeters));
        String cacheKey = String.format(Locale.ROOT, "%.3f,%.3f|%s|%s|%d",
                latitude, longitude, types == null ? "" : types, keywords == null ? "" : keywords, safeRadius);
        AroundCacheEntry cached = aroundCache.get(cacheKey);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.items();
        }
        try {
            String loc = String.format(Locale.ROOT, "%.6f,%.6f", longitude, latitude);
            StringBuilder url = new StringBuilder("https://restapi.amap.com/v5/place/around?key=")
                    .append(props.getAmapWebKey().trim())
                    .append("&location=").append(loc)
                    .append("&radius=").append(safeRadius)
                    .append("&sortrule=weight&page_size=10");
            if (types != null && !types.isBlank()) {
                url.append("&types=").append(URLEncoder.encode(types.trim(), StandardCharsets.UTF_8));
            }
            if (keywords != null && !keywords.isBlank()) {
                url.append("&keywords=").append(URLEncoder.encode(keywords.trim(), StandardCharsets.UTF_8));
            }
            HttpRequest req = HttpRequest.newBuilder(URI.create(url.toString()))
                    .timeout(Duration.ofSeconds(8))
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() == 200) {
                List<PlaceCandidate> parsed = parseAmapPlaceTextResponse(resp.body());
                if (aroundCache.size() > 500) {
                    aroundCache.clear();
                }
                aroundCache.put(cacheKey, new AroundCacheEntry(parsed, Instant.now().plus(AROUND_CACHE_TTL)));
                return parsed;
            }
        } catch (Exception ex) {
            log.warn("Amap around search failed ({})", ex.getMessage());
        }
        return List.of();
    }

    public Optional<PlaceCandidate> reverseGeocode(double latitude, double longitude) {
        if (isAmapLive()) {
            try {
                String loc = String.format("%.6f,%.6f", longitude, latitude);
                String url = "https://restapi.amap.com/v3/geocode/regeo?key=" + props.getAmapWebKey().trim()
                        + "&location=" + loc + "&extensions=base";
                HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                        .timeout(Duration.ofSeconds(8))
                        .GET()
                        .build();
                HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
                if (resp.statusCode() == 200) {
                    Optional<PlaceCandidate> parsed = parseAmapRegeoResponse(resp.body(), latitude, longitude);
                    if (parsed.isPresent()) {
                        return parsed;
                    }
                }
            } catch (Exception ex) {
                log.warn("Amap reverse geocode failed ({}), falling back to nearest city", ex.getMessage());
            }
        }
        // Fallback: find nearest city across all DB cities in kb_city_profile
        return mockMapGateway.listAllCities().stream()
                .min((a, b) -> Double.compare(
                        Math.hypot(a.getLatitude() - latitude, a.getLongitude() - longitude),
                        Math.hypot(b.getLatitude() - latitude, b.getLongitude() - longitude)));
    }

    public List<PlaceCandidate> parseAmapPlaceTextResponse(String body) {
        List<PlaceCandidate> out = new ArrayList<>();
        try {
            JsonNode root = objectMapper.readTree(body);
            if (!"1".equals(root.path("status").asText())) {
                return out;
            }
            for (JsonNode poi : root.path("pois")) {
                String name = poi.path("name").asText("");
                String loc = poi.path("location").asText("");
                String[] parts = loc.split(",");
                if (name.isBlank() || parts.length != 2) continue;
                double lng = Double.parseDouble(parts[0]);
                double lat = Double.parseDouble(parts[1]);
                out.add(PlaceCandidate.builder()
                        .cityCode(poi.path("adcode").asText("000000"))
                        .name(name)
                        .province(poi.path("pname").asText(""))
                        .region(poi.path("cityname").asText(""))
                        .latitude(lat)
                        .longitude(lng)
                        .crs("GCJ-02")
                        .source("AMAP_POI_V5")
                        .highlights(List.of(poi.path("address").asText(name)))
                        .tags(List.of(poi.path("type").asText("地点")))
                        .build());
            }
        } catch (Exception ex) {
            log.warn("Failed to parse Amap place text response: {}", ex.getMessage());
        }
        return out;
    }

    public Optional<PlaceCandidate> parseAmapGeocodeResponse(String body, String fallbackName) {
        try {
            JsonNode root = objectMapper.readTree(body);
            if (!"1".equals(root.path("status").asText())) return Optional.empty();
            JsonNode first = root.path("geocodes").path(0);
            if (first.isMissingNode()) return Optional.empty();
            String[] parts = first.path("location").asText("").split(",");
            if (parts.length != 2) return Optional.empty();
            String city = first.path("city").asText("");
            if (city.isBlank() || "[]".equals(city)) {
                city = first.path("province").asText(fallbackName);
            }
            return Optional.of(PlaceCandidate.builder()
                    .cityCode(first.path("adcode").asText("000000"))
                    .name(city.replace("市", ""))
                    .province(first.path("province").asText(""))
                    .latitude(Double.parseDouble(parts[1]))
                    .longitude(Double.parseDouble(parts[0]))
                    .crs("GCJ-02")
                    .source("AMAP_GEOCODE")
                    .highlights(List.of(city + "核心景区"))
                    .tags(List.of("高德核实"))
                    .build());
        } catch (Exception ex) {
            return Optional.empty();
        }
    }

    public Optional<PlaceCandidate> parseAmapRegeoResponse(String body, double lat, double lng) {
        try {
            JsonNode root = objectMapper.readTree(body);
            if (!"1".equals(root.path("status").asText())) return Optional.empty();
            JsonNode comp = root.path("regeocode").path("addressComponent");
            String province = comp.path("province").asText("");
            String city = comp.path("city").isArray() || comp.path("city").asText("").isBlank()
                    ? province : comp.path("city").asText("");
            String adcode = comp.path("adcode").asText("000000");
            if (city.isBlank()) return Optional.empty();
            return Optional.of(PlaceCandidate.builder()
                    .cityCode(adcode)
                    .name(city.replace("市", ""))
                    .province(province)
                    .latitude(lat)
                    .longitude(lng)
                    .crs("GCJ-02")
                    .source("AMAP_REGEO")
                    .highlights(List.of(comp.path("district").asText(city)))
                    .tags(List.of("当前位置"))
                    .build());
        } catch (Exception ex) {
            return Optional.empty();
        }
    }
}
