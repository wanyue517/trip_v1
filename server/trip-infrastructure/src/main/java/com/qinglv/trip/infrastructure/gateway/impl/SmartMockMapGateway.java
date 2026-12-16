package com.qinglv.trip.infrastructure.gateway.impl;

import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * 100% DB-backed city catalog gateway powered by kb_city_profile (all 355 China cities).
 * Zero hardcoded legacy 19/30-city Java maps.
 */
@Slf4j
@Component
public class SmartMockMapGateway implements MapGateway {

    private static final long CACHE_TTL_SECONDS = 300;

    private final DataSource dataSource;
    private volatile Map<String, PlaceCandidate> cityCatalog = Map.of();
    private volatile Instant lastLoadedAt = Instant.EPOCH;

    @Autowired(required = false)
    public SmartMockMapGateway(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    public SmartMockMapGateway() {
        this.dataSource = null;
    }

    public synchronized void refreshCatalog() {
        if (dataSource == null) {
            return;
        }
        String sql = "SELECT city_code, adcode, city_name, province, region, latitude, longitude, intro, popular_score "
                + "FROM kb_city_profile WHERE enabled = TRUE ORDER BY popular_score DESC, city_name ASC";
        Map<String, PlaceCandidate> loaded = new LinkedHashMap<>();
        try (Connection conn = dataSource.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String name = rs.getString("city_name");
                if (name == null || name.isBlank()) continue;
                String code = rs.getString("adcode");
                if (code == null || code.isBlank()) {
                    code = rs.getString("city_code");
                }
                double lat = rs.getDouble("latitude");
                double lng = rs.getDouble("longitude");
                String province = rs.getString("province");
                String region = rs.getString("region");
                String intro = rs.getString("intro");
                loaded.put(name, PlaceCandidate.builder()
                        .cityCode(code != null ? code : "")
                        .name(name)
                        .province(province != null ? province : "")
                        .region(region != null ? region : "")
                        .latitude(lat)
                        .longitude(lng)
                        .crs("GCJ-02")
                        .source("DB_CITY_MASTER")
                        .highlights(intro != null && !intro.isBlank() ? List.of(intro) : List.of())
                        .tags(region != null && !region.isBlank() ? List.of(region) : List.of())
                        .build());
            }
            if (!loaded.isEmpty()) {
                this.cityCatalog = loaded;
                this.lastLoadedAt = Instant.now();
            }
        } catch (Exception ex) {
            log.debug("DB city catalog load skipped (table may not be migrated yet): {}", ex.getMessage());
        }
    }

    private Map<String, PlaceCandidate> catalog() {
        if (cityCatalog.isEmpty() || Instant.now().isAfter(lastLoadedAt.plusSeconds(CACHE_TTL_SECONDS))) {
            refreshCatalog();
        }
        return cityCatalog;
    }

    public List<PlaceCandidate> listAllCities() {
        return new ArrayList<>(catalog().values());
    }

    @Override
    public List<PlaceCandidate> searchPlaces(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return listPopularCities();
        }
        String normalized = keyword.trim().toLowerCase(Locale.ROOT);
        List<PlaceCandidate> result = new ArrayList<>();
        for (PlaceCandidate candidate : catalog().values()) {
            if (candidate.getName().toLowerCase(Locale.ROOT).contains(normalized)
                    || candidate.getProvince().toLowerCase(Locale.ROOT).contains(normalized)
                    || candidate.getCityCode().equalsIgnoreCase(normalized)) {
                result.add(candidate);
            }
        }
        return result;
    }

    @Override
    public Optional<PlaceCandidate> findByNameOrCode(String query) {
        if (query == null || query.isBlank()) {
            return Optional.empty();
        }
        Map<String, PlaceCandidate> map = catalog();
        String cleaned = query.trim().replace("市", "");
        if (map.containsKey(cleaned)) {
            return Optional.of(map.get(cleaned));
        }
        return map.values().stream()
                .filter(c -> c.getCityCode().equalsIgnoreCase(cleaned)
                        || c.getName().equals(cleaned)
                        || (cleaned.length() >= 2 && c.getName().contains(cleaned)))
                .findFirst();
    }

    @Override
    public List<PlaceCandidate> listPopularCities() {
        List<PlaceCandidate> all = new ArrayList<>(catalog().values());
        return all.subList(0, Math.min(16, all.size()));
    }

    @Override
    public List<PlaceCandidate> findEnRouteCandidates(String fromCity, String toCity, List<String> excludedCities) {
        Optional<PlaceCandidate> fromOpt = findByNameOrCode(fromCity);
        Optional<PlaceCandidate> toOpt = findByNameOrCode(toCity);
        if (fromOpt.isEmpty() || toOpt.isEmpty()) {
            return List.of();
        }
        PlaceCandidate from = fromOpt.get();
        PlaceCandidate to = toOpt.get();
        Set<String> excluded = excludedCities == null ? Set.of() : Set.copyOf(excludedCities);
        double direct = haversineKm(from.getLatitude(), from.getLongitude(), to.getLatitude(), to.getLongitude());
        if (direct < 120.0) {
            return List.of();
        }
        record Scored(PlaceCandidate city, double detourKm) {}
        List<Scored> matches = new ArrayList<>();
        for (PlaceCandidate c : catalog().values()) {
            if (c.getName().equals(from.getName()) || c.getName().equals(to.getName())) continue;
            if (excluded.contains(c.getName())) continue;
            double d1 = haversineKm(from.getLatitude(), from.getLongitude(), c.getLatitude(), c.getLongitude());
            double d2 = haversineKm(c.getLatitude(), c.getLongitude(), to.getLatitude(), to.getLongitude());
            double detour = (d1 + d2) - direct;
            if (d1 >= 60.0 && d2 >= 60.0 && detour <= Math.max(120.0, direct * 0.25)) {
                matches.add(new Scored(c, detour));
            }
        }
        matches.sort(Comparator.comparingDouble(Scored::detourKm));
        return matches.stream().limit(4).map(Scored::city).toList();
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
