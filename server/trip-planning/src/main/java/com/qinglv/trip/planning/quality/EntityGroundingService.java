package com.qinglv.trip.planning.quality;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;

/**
 * Single authoritative DB-First entity grounding gateway.
 * Resolves prefecture cities, county-level cities, composite names, and landmark POIs
 * strictly against kb_city_profile and kb_city_guide_entry — NEVER silently falling back to Xi'an coordinates.
 */
@Service
@RequiredArgsConstructor
public class EntityGroundingService {

    private final CityMasterService cityMasterService;
    private final CityPoiHeatMapper cityPoiHeatMapper;

    public record GroundedCity(
            Long cityId,
            String cityName,
            String province,
            String region,
            double latitude,
            double longitude,
            String originalToken,
            boolean foldedFromLandmark
    ) {
    }

    public Optional<GroundedCity> ground(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        String trimmed = rawToken.trim();
        Optional<String> canonical = cityMasterService.resolveCanonicalCityName(trimmed);
        if (canonical.isEmpty() && trimmed.length() >= 2) {
            String byPoi = cityPoiHeatMapper.findCityNameByPoiKeyword(trimmed);
            if (byPoi != null && !byPoi.isBlank()) {
                canonical = Optional.of(byPoi);
            }
        }
        if (canonical.isEmpty()) {
            return Optional.empty();
        }
        Optional<KbCityProfile> profileOpt = cityMasterService.findByName(canonical.get());
        if (profileOpt.isEmpty() || profileOpt.get().getLatitude() == null || profileOpt.get().getLongitude() == null) {
            return Optional.empty();
        }
        KbCityProfile c = profileOpt.get();
        boolean folded = !c.getCityName().equals(trimmed.replace("市", ""));
        return Optional.of(new GroundedCity(
                c.getId(),
                c.getCityName(),
                c.getProvince(),
                c.getRegion(),
                c.getLatitude(),
                c.getLongitude(),
                trimmed,
                folded
        ));
    }

    public double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
