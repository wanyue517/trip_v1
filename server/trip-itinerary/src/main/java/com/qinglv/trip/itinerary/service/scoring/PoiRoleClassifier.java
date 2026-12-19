package com.qinglv.trip.itinerary.service.scoring;

import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Derives scheduling roles (CORE / EVENING_NIGHT / FOOD_LUNCH / FOOD_DINNER / SATELLITE_CHECKIN)
 * and geographic/duration guards directly from existing {@link KbCityGuideEntry} fields.
 */
@Component
public class PoiRoleClassifier {

    private static final Set<String> PHOTO_TRAVELER_TAGS = Set.of(
            "PHOTO", "PHOTOGRAPHY", "CHECKIN", "INSTAGRAM", "出片", "摄影", "拍照", "网红打卡"
    );

    public PoiRole classify(KbCityGuideEntry poi, List<String> highlights, Set<String> travelerTags) {
        String poiType = PoiType.normalize(poi.getPoiType(), poi.getCategory());
        boolean pinnedByUser = matchesHighlight(poi.getTitle(), highlights);
        String explicitSlot = (poi.getBestTimeSlot() != null && !poi.getBestTimeSlot().isBlank()
                && !"ANY".equalsIgnoreCase(poi.getBestTimeSlot().trim()))
                ? poi.getBestTimeSlot().trim().toUpperCase(Locale.ROOT)
                : null;
        String text = ((poi.getTitle() == null ? "" : poi.getTitle()) + " "
                + (poi.getSummary() == null ? "" : poi.getSummary())).toLowerCase(Locale.ROOT);

        if (PoiType.FOOD_LANDMARK.name().equals(poiType)) {
            if ("LUNCH".equals(explicitSlot) || "MORNING".equals(explicitSlot) || "AFTERNOON".equals(explicitSlot)) {
                return PoiRole.FOOD_LUNCH;
            }
            if ("DINNER".equals(explicitSlot) || "NIGHT".equals(explicitSlot) || "EVENING".equals(explicitSlot)) {
                return PoiRole.FOOD_DINNER;
            }
            if (text.contains("早茶") || text.contains("早餐") || text.contains("面") || text.contains("粉")
                    || text.contains("小吃") || text.contains("茶馆") || text.contains("咖啡") || text.contains("午")) {
                return PoiRole.FOOD_LUNCH;
            }
            return PoiRole.FOOD_DINNER;
        }

        boolean explicitNightOrSunset = "NIGHT".equals(explicitSlot) || "EVENING".equals(explicitSlot)
                || text.contains("夜景") || text.contains("夜游") || text.contains("灯光秀")
                || text.contains("夜市") || text.contains("日落") || text.contains("落日");
        if (explicitNightOrSunset) {
            return PoiRole.EVENING_NIGHT;
        }

        // Low-gravity short check-in spots default to SATELLITE_CHECKIN unless promoted
        int duration = poi.getDurationMin() != null && poi.getDurationMin() > 0 ? poi.getDurationMin() : 90;
        double baseScore = poi.getBaseScore() != null ? poi.getBaseScore().doubleValue() : 60.0;
        boolean highScenicLevel = poi.getScenicLevel() != null
                && (poi.getScenicLevel().contains("5A") || poi.getScenicLevel().contains("4A"));
        boolean isSuperLandmark = baseScore >= 85.0 && Boolean.TRUE.equals(poi.getRecommended());
        boolean photoPreference = hasPhotoPreference(travelerTags);

        boolean lightweightType = PoiType.LANDMARK.name().equals(poiType) || PoiType.PARK.name().equals(poiType);
        if (lightweightType && duration <= 60 && !highScenicLevel && !isSuperLandmark && !pinnedByUser && !photoPreference) {
            return PoiRole.SATELLITE_CHECKIN;
        }

        return PoiRole.CORE;
    }

    public boolean isRemoteDayTrip(KbCityGuideEntry poi, double anchorLat, double anchorLng) {
        int duration = poi.getDurationMin() != null ? poi.getDurationMin() : 90;
        if (duration >= 240) {
            return true;
        }
        if (poi.getLatitude() != null && poi.getLongitude() != null) {
            double distKm = haversineKm(anchorLat, anchorLng, poi.getLatitude(), poi.getLongitude());
            return distKm >= 25.0;
        }
        return false;
    }

    /**
     * Distinguishes strictly night-primary attractions (night markets, light shows, night cruises,
     * datang everbright city) from all-day iconic districts/waterfronts (Hongyadong, The Bund, Victoria Harbour)
     * that are still enjoyable during daytime even though they shine brightest at night.
     */
    public boolean isStrictlyNightPrimary(KbCityGuideEntry poi) {
        if (poi == null) {
            return false;
        }
        String poiType = PoiType.normalize(poi.getPoiType(), poi.getCategory());
        String slot = poi.getBestTimeSlot() == null ? "" : poi.getBestTimeSlot().trim().toUpperCase(Locale.ROOT);
        String text = ((poi.getTitle() == null ? "" : poi.getTitle()) + " "
                + (poi.getSummary() == null ? "" : poi.getSummary())).toLowerCase(Locale.ROOT);
        if (text.contains("不夜城") || text.contains("夜市") || text.contains("夜游")
                || text.contains("灯光秀") || text.contains("灯会") || text.contains("彩灯")
                || text.contains("暗夜") || text.contains("观星") || text.contains("实景演艺")
                || text.contains("演艺") || text.contains("大剧院") || text.contains("剧场")
                || text.contains("戏院") || text.contains("酒吧")) {
            return true;
        }
        return PoiType.EXPERIENCE.name().equals(poiType) && ("NIGHT".equals(slot) || "EVENING".equals(slot));
    }

    /**
     * Validates geographic coordinates without misclassifying legitimate exurban scenic areas
     * (e.g., Wulong Karst 122km from downtown Chongqing or Three Gorges) as missing coordinates.
     */
    public boolean hasValidGeo(KbCityGuideEntry poi, double cityLat, double cityLng, boolean scenicAnchor) {
        if (poi.getLatitude() == null || poi.getLongitude() == null) {
            return false;
        }
        double lat = poi.getLatitude();
        double lng = poi.getLongitude();
        if (Math.abs(lat) < 0.01 && Math.abs(lng) < 0.01) {
            return false;
        }
        if (lat < -90.0 || lat > 90.0 || lng < -180.0 || lng > 180.0) {
            return false;
        }
        double maxRadiusKm = scenicAnchor ? 450.0 : 420.0;
        return haversineKm(cityLat, cityLng, lat, lng) <= maxRadiusKm;
    }

    /**
     * Piecewise realistic transit time (minutes):
     * - Urban hops (<= 20 km): ~30 km/h with 1.25x road detour (min 10 min)
     * - Suburban/inter-district trips (> 20 km): urban egress + 65 km/h highway/rail + 15 min boarding overhead
     */
    public static int estimateTransitMinutes(double distKm) {
        if (distKm <= 1.0) {
            return 10;
        }
        if (distKm <= 20.0) {
            return Math.max(10, (int) Math.round(distKm * 1.25 / 30.0 * 60.0));
        }
        double urbanPart = 20.0 * 1.25 / 30.0 * 60.0; // 50 min
        double highwayPart = (distKm - 20.0) * 1.22 / 65.0 * 60.0;
        return (int) Math.round(urbanPart + highwayPart + 15.0);
    }

    public boolean isIndoorType(KbCityGuideEntry poi) {
        String poiType = PoiType.normalize(poi.getPoiType(), poi.getCategory());
        if (PoiType.CULTURE.name().equals(poiType) || PoiType.EXPERIENCE.name().equals(poiType)) {
            return true;
        }
        String text = (poi.getTitle() == null ? "" : poi.getTitle());
        return text.contains("博物馆") || text.contains("美术馆") || text.contains("纪念馆")
                || text.contains("展览") || text.contains("科技馆") || text.contains("书店");
    }

    public String normalizeSlot(String rawSlot, String poiType) {
        if (rawSlot != null && !rawSlot.isBlank() && !"ANY".equalsIgnoreCase(rawSlot.trim())) {
            return rawSlot.trim().toUpperCase(Locale.ROOT);
        }
        try {
            return PoiType.valueOf(poiType).defaultSlot();
        } catch (Exception ignored) {
            return "ANY";
        }
    }

    public boolean matchesHighlight(String title, List<String> highlights) {
        if (title == null || title.isBlank() || highlights == null || highlights.isEmpty()) {
            return false;
        }
        String trimmed = title.trim();
        for (String h : highlights) {
            if (h != null && h.length() >= 2 && (trimmed.contains(h) || h.contains(trimmed))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasPhotoPreference(Set<String> travelerTags) {
        if (travelerTags == null || travelerTags.isEmpty()) {
            return false;
        }
        for (String t : travelerTags) {
            if (t == null) continue;
            if (PHOTO_TRAVELER_TAGS.contains(t.trim().toUpperCase(Locale.ROOT))
                    || PHOTO_TRAVELER_TAGS.contains(t.trim())) {
                return true;
            }
        }
        return false;
    }

    public static double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * r * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
