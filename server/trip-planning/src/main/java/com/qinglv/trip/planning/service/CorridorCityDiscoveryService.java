package com.qinglv.trip.planning.service;

import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Geometric Corridor Ellipse Discovery over kb_city_profile:
 * Finds cities inside the <= 18% detour ellipse between Origin and Destination,
 * ranked by Detour-Adjusted Dynamic Heat Score (so trending corridor cities like Zibo automatically surface!).
 */
@Service
@RequiredArgsConstructor
public class CorridorCityDiscoveryService {

    private static final double MAX_DETOUR_RATIO = 0.18;

    private final CityMasterService cityMasterService;
    private final CityDynamicHeatService heatService;

    public record CorridorCandidate(
            KbCityProfile city,
            double detourRatio,
            double corridorScore,
            CityDynamicHeatService.CityHeatScore heat
    ) {
        public PlaceCandidate toPlaceCandidate() {
            List<String> highlights = new ArrayList<>();
            if (heat.topViralPoiTitle() != null && !heat.topViralPoiTitle().isBlank()) {
                highlights.add("近期爆火 · " + heat.topViralPoiTitle());
            } else if (city.getIntro() != null && !city.getIntro().isBlank()) {
                highlights.add(city.getIntro());
            } else {
                highlights.add("顺路宝藏小城");
            }
            return PlaceCandidate.builder()
                    .cityCode(city.getCityCode())
                    .name(city.getCityName())
                    .province(city.getProvince())
                    .latitude(city.getLatitude() != null ? city.getLatitude() : 34.3416)
                    .longitude(city.getLongitude() != null ? city.getLongitude() : 108.9398)
                    .crs("GCJ02")
                    .highlights(highlights)
                    .build();
        }
    }

    public List<CorridorCandidate> discoverCorridorCities(String originName,
                                                          String destName,
                                                          Set<String> excludedCities,
                                                          int limit) {
        KbCityProfile origin = cityMasterService.findByName(originName).orElse(null);
        KbCityProfile dest = cityMasterService.findByName(destName).orElse(null);
        if (origin == null || dest == null
                || origin.getLatitude() == null || origin.getLongitude() == null
                || dest.getLatitude() == null || dest.getLongitude() == null) {
            return List.of();
        }

        double directKm = haversineKm(origin.getLatitude(), origin.getLongitude(), dest.getLatitude(), dest.getLongitude());
        if (directKm < 180.0) {
            return List.of();
        }

        List<KbCityProfile> allCities = cityMasterService.listAllEnabled();
        List<KbCityProfile> inEllipse = new ArrayList<>();
        Map<Long, Double> detourMap = new java.util.HashMap<>();

        for (KbCityProfile c : allCities) {
            if (c.getLatitude() == null || c.getLongitude() == null) continue;
            if (excludedCities != null && excludedCities.contains(c.getCityName())) continue;
            if (c.getCityName().equals(origin.getCityName()) || c.getCityName().equals(dest.getCityName())) continue;

            double d1 = haversineKm(origin.getLatitude(), origin.getLongitude(), c.getLatitude(), c.getLongitude());
            double d2 = haversineKm(c.getLatitude(), c.getLongitude(), dest.getLatitude(), dest.getLongitude());
            // Skip cities too close to origin or destination (< 80km)
            if (d1 < 80.0 || d2 < 80.0) continue;

            double detourRatio = (d1 + d2 - directKm) / directKm;
            if (detourRatio <= MAX_DETOUR_RATIO) {
                inEllipse.add(c);
                detourMap.put(c.getId(), Math.max(0.0, detourRatio));
            }
        }

        if (inEllipse.isEmpty()) {
            return List.of();
        }

        Map<Long, CityDynamicHeatService.CityHeatScore> heatMap = heatService.evaluateCities(inEllipse);
        List<CorridorCandidate> ranked = new ArrayList<>();

        for (KbCityProfile c : inEllipse) {
            CityDynamicHeatService.CityHeatScore heat = heatMap.get(c.getId());
            if (heat == null) continue;
            double detour = detourMap.getOrDefault(c.getId(), 0.15);
            // Viral / POI-pulled corridor cities get an extra discovery lift proportional to viral pull so trending small cities surface!
            double viralLift = heat.hasViralPull() ? (18.0 + heat.viralPoiBoost() * 0.6) : 0.0;
            double score = (heat.totalScore() + viralLift) / (1.0 + 2.5 * detour);
            ranked.add(new CorridorCandidate(c, detour, score, heat));
        }

        ranked.sort(Comparator.comparingDouble(CorridorCandidate::corridorScore).reversed());
        return ranked.stream().limit(Math.max(1, limit)).toList();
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
