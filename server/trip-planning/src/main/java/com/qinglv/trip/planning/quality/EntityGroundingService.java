package com.qinglv.trip.planning.quality;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.service.CityMasterService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Single authoritative DB-First Dual-Level Entity Grounding Gateway.
 * Supports two node levels anchored to kb_city_profile:
 * - CITY: prefecture-level hub city from kb_city_profile
 * - SCENIC_ANCHOR: independent major scenic destination (is_route_anchor = 1)
 *   carrying its own coordinates while anchored to parentCityName (city_id).
 * NEVER silently falls back to Xi'an coordinates.
 */
@Service
@RequiredArgsConstructor
public class EntityGroundingService {

    private static final Pattern BRACKET_SUFFIX = Pattern.compile("^([^()（）]+)[(（]([^()（）]+)[)）]$");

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

    public record GroundedStop(
            String nodeType,
            String displayName,
            String rawName,
            String parentCityName,
            Long cityId,
            String province,
            double latitude,
            double longitude
    ) {
        public boolean isScenicAnchor() {
            return "SCENIC_ANCHOR".equals(nodeType);
        }
    }

    /**
     * Resolves a stop token into either a SCENIC_ANCHOR (e.g. "华山(渭南)", "郎木寺(甘南)")
     * or a CITY (e.g. "天水", "兰州").
     */
    public Optional<GroundedStop> groundStop(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        String trimmed = rawToken.trim();
        String coreName = trimmed;
        String bracketHint = null;
        Matcher m = BRACKET_SUFFIX.matcher(trimmed);
        if (m.matches()) {
            coreName = m.group(1).trim();
            bracketHint = m.group(2).trim();
        }

        // 0. Reject macro-region or bare province names — they are discovery scopes, NEVER a single stop
        if (Set.of("东北", "西北", "西南", "华东", "华南", "华北", "华中", "中国", "国内").contains(coreName)
                || (bracketHint == null && cityMasterService.findEnabledByProvince(coreName).size() >= 2)) {
            return Optional.empty();
        }

        // 1. Exact prefecture-level CITY match FIRST (when no bracket hint) so "大连" NEVER gets hijacked by "五大连池风景区"!
        if (bracketHint == null) {
            Optional<KbCityProfile> exactCity = cityMasterService.findByName(coreName);
            if (exactCity.isPresent()) {
                KbCityProfile c = exactCity.get();
                if (c.getLatitude() != null && c.getLongitude() != null) {
                    return Optional.of(new GroundedStop(
                            "CITY",
                            c.getCityName(),
                            c.getCityName(),
                            c.getCityName(),
                            c.getId(),
                            c.getProvince() != null ? c.getProvince() : "中国",
                            c.getLatitude(),
                            c.getLongitude()
                    ));
                }
            }
        }

        // 2. Check independent SCENIC_ANCHOR (e.g. 华山, 拉卜楞寺, 郎木寺, 若尔盖, 九寨沟, 稻城亚丁, 小西天, 悬空寺)
        if (coreName.length() >= 2) {
            CityPoiHeatMapper.ScenicAnchorRow anchor = cityPoiHeatMapper.findRouteAnchorByKeyword(coreName);
            if (anchor != null && anchor.getCityName() != null && isValidAnchorMatch(coreName, anchor)) {
                Optional<KbCityProfile> parentProfile = cityMasterService.findByName(anchor.getCityName());
                double lat = anchor.getLatitude() != null
                        ? anchor.getLatitude()
                        : parentProfile.map(KbCityProfile::getLatitude).orElse(0.0);
                double lng = anchor.getLongitude() != null
                        ? anchor.getLongitude()
                        : parentProfile.map(KbCityProfile::getLongitude).orElse(0.0);
                if (lat != 0.0 && lng != 0.0) {
                    String shortName = anchor.getAnchorName() != null && !anchor.getAnchorName().isBlank()
                            ? anchor.getAnchorName().trim() : coreName;
                    String parentCity = anchor.getCityName().trim();
                    String display = shortName.contains(parentCity)
                            ? shortName
                            : shortName + "(" + parentCity + ")";
                    return Optional.of(new GroundedStop(
                            "SCENIC_ANCHOR",
                            display,
                            shortName,
                            parentCity,
                            anchor.getCityId() != null ? anchor.getCityId() : parentProfile.map(KbCityProfile::getId).orElse(null),
                            parentProfile.map(KbCityProfile::getProvince).orElse("中国"),
                            lat,
                            lng
                    ));
                }
            }
        }

        // 3. Fallback to prefecture-level CITY grounding (handles aliases / city suffixes / bracketHint)
        Optional<GroundedCity> cityOpt = ground(coreName);
        if (cityOpt.isEmpty() && bracketHint != null) {
            cityOpt = ground(bracketHint);
        }
        return cityOpt.map(c -> new GroundedStop(
                "CITY",
                c.cityName(),
                c.cityName(),
                c.cityName(),
                c.cityId(),
                c.province(),
                c.latitude(),
                c.longitude()
        ));
    }

    private boolean isValidAnchorMatch(String coreName, CityPoiHeatMapper.ScenicAnchorRow anchor) {
        String aName = anchor.getAnchorName() == null ? "" : anchor.getAnchorName().trim();
        String title = anchor.getTitle() == null ? "" : anchor.getTitle().trim();
        if (coreName.equals(aName) || coreName.equals(title)) {
            return true;
        }
        if (!aName.isBlank() && (aName.startsWith(coreName) || coreName.contains(aName))) {
            return true;
        }
        if (!title.isBlank() && (title.startsWith(coreName) || coreName.contains(title))) {
            return true;
        }
        // Prevent 2-char generic words (e.g. "东北", "大连") from matching unrelated long scenic names
        return coreName.length() >= 3 && !aName.isBlank() && coreName.length() * 2 >= aName.length();
    }

    public Optional<GroundedCity> ground(String rawToken) {
        if (rawToken == null || rawToken.isBlank()) {
            return Optional.empty();
        }
        String trimmed = rawToken.trim();
        String coreName = trimmed;
        String bracketHint = null;
        Matcher m = BRACKET_SUFFIX.matcher(trimmed);
        if (m.matches()) {
            coreName = m.group(1).trim();
            bracketHint = m.group(2).trim();
        }

        Optional<String> canonical = cityMasterService.resolveCanonicalCityName(coreName);
        if (canonical.isEmpty() && bracketHint != null) {
            canonical = cityMasterService.resolveCanonicalCityName(bracketHint);
        }
        if (canonical.isEmpty() && coreName.length() >= 2) {
            String byPoi = cityPoiHeatMapper.findCityNameByPoiKeyword(coreName);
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
        boolean folded = !c.getCityName().equals(coreName.replace("市", ""));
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
