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

    public record OpenWindow(int openMin, int lastEntryMin, int closeMin) {
    }

    public enum GravityTier {
        FULL_DAY_ANCHOR, // visit >= 300m or visit + roundTripTransit >= 420m (at most 1/day, starts before noon)
        HALF_DAY_CORE,   // 120m <= visit < 300m urban core backbone
        CORRIDOR_MICRO   // visit <= 120m urban filler along route corridor
    }

    public boolean isAutoPlannable(KbCityGuideEntry poi) {
        if (poi == null) return false;
        if (poi.getRecommendTier() != null && !poi.getRecommendTier().isBlank()) {
            return "AUTO_PLAN".equalsIgnoreCase(poi.getRecommendTier().trim());
        }
        // Fallback for in-memory test fixtures where recommendTier is null
        if ("OSM_T1".equalsIgnoreCase(poi.getSource())) {
            String lvl = poi.getScenicLevel() == null ? "" : poi.getScenicLevel().toUpperCase(Locale.ROOT);
            return lvl.contains("5A") || lvl.contains("4A");
        }
        return true;
    }

    public String resolveDaytimeViability(KbCityGuideEntry poi) {
        if (poi != null && poi.getDaytimeViability() != null && !poi.getDaytimeViability().isBlank()) {
            return poi.getDaytimeViability().trim().toUpperCase(Locale.ROOT);
        }
        if (isStrictlyNightPrimary(poi)) {
            return "NIGHT_ONLY";
        }
        String slot = poi != null && poi.getBestTimeSlot() != null ? poi.getBestTimeSlot().trim().toUpperCase(Locale.ROOT) : "ANY";
        if ("NIGHT".equals(slot) || "EVENING".equals(slot)) {
            return "NIGHT_BONUS";
        }
        String poiType = poi != null ? PoiType.normalize(poi.getPoiType(), poi.getCategory()) : "SCENIC";
        if (PoiType.SCENIC.name().equals(poiType) || PoiType.CULTURE.name().equals(poiType) || PoiType.PARK.name().equals(poiType)) {
            return "DAY_ONLY";
        }
        return "ALL_DAY";
    }

    /**
     * Unified physical operating window [openMin, lastEntryMin, closeMin] for any POI:
     * 1) Reads DB open_time_range & last_entry_time first when populated;
     * 2) Falls back to type-level physical operating windows (zero spot-name if-else!).
     */
    public OpenWindow resolveOpenWindow(KbCityGuideEntry poi) {
        String poiType = PoiType.normalize(poi.getPoiType(), poi.getCategory());
        String viability = resolveDaytimeViability(poi);
        int dur = poi.getDurationMin() != null && poi.getDurationMin() >= 30 ? poi.getDurationMin() : 90;

        int openMin = 8 * 60 + 30;
        int closeMin = 17 * 60 + 30;
        int lastEntryMin = 16 * 60;

        if ("NIGHT_ONLY".equals(viability) || "NIGHT_BONUS".equals(viability)) {
            openMin = "NIGHT_ONLY".equals(viability) ? 16 * 60 : 9 * 60;
            closeMin = 22 * 60 + 30;
            lastEntryMin = 20 * 60 + 30;
        } else if (PoiType.DISTRICT.name().equals(poiType) || PoiType.LANDMARK.name().equals(poiType)) {
            openMin = 8 * 60;
            closeMin = 22 * 60;
            lastEntryMin = 20 * 60;
        } else if (PoiType.FOOD_LANDMARK.name().equals(poiType)) {
            openMin = 9 * 60;
            closeMin = 22 * 60;
            lastEntryMin = 20 * 60 + 30;
        } else if (PoiType.EXPERIENCE.name().equals(poiType)) {
            openMin = 9 * 60;
            closeMin = dur >= 360 ? 20 * 60 + 30 : 21 * 60;
            lastEntryMin = dur >= 360 ? 12 * 60 : 18 * 60 + 30;
        } else if (PoiType.CULTURE.name().equals(poiType)) {
            openMin = 9 * 60;
            closeMin = 17 * 60 + 30;
            lastEntryMin = 15 * 60 + 30;
        } else {
            // SCENIC / PARK: daylight outdoor sightseeing (mountains, grottoes, gardens)
            openMin = 8 * 60;
            closeMin = dur >= 240 ? 18 * 60 : 18 * 60;
            lastEntryMin = Math.min(16 * 60, closeMin - Math.min(dur, 180));
        }

        // Override with grounded DB open_time_range (e.g. "08:30-17:00") and last_entry_time ("16:00") when present
        if (poi.getOpenTimeRange() != null && poi.getOpenTimeRange().contains("-")) {
            String[] parts = poi.getOpenTimeRange().replace("：", ":").split("-");
            if (parts.length == 2) {
                Integer parsedOpen = parseClock(parts[0]);
                Integer parsedClose = parseClock(parts[1]);
                if (parsedOpen != null && parsedClose != null && parsedClose > parsedOpen + 60) {
                    openMin = parsedOpen;
                    closeMin = parsedClose;
                    lastEntryMin = Math.max(openMin, closeMin - 60);
                }
            }
        }
        if (poi.getLastEntryTime() != null && !poi.getLastEntryTime().isBlank()) {
            Integer parsedLast = parseClock(poi.getLastEntryTime().replace("：", ":"));
            if (parsedLast != null && parsedLast >= openMin && parsedLast <= closeMin) {
                lastEntryMin = parsedLast;
            }
        }
        return new OpenWindow(openMin, lastEntryMin, closeMin);
    }

    public GravityTier classifyGravity(int durationMin, double distFromAnchorKm) {
        int roundTripTransit = distFromAnchorKm >= 20.0 ? 2 * estimateTransitMinutes(distFromAnchorKm) : 20;
        if (durationMin >= 300 || (distFromAnchorKm >= 35.0 && durationMin >= 180) || (durationMin + roundTripTransit >= 420)) {
            return GravityTier.FULL_DAY_ANCHOR;
        }
        if (durationMin > 120 || distFromAnchorKm >= 15.0) {
            return GravityTier.HALF_DAY_CORE;
        }
        return GravityTier.CORRIDOR_MICRO;
    }

    private Integer parseClock(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        int colon = s.indexOf(':');
        if (colon <= 0) return null;
        try {
            String hStr = s.substring(Math.max(0, colon - 2), colon).replaceAll("[^0-9]", "");
            String mStr = s.substring(colon + 1, Math.min(s.length(), colon + 3)).replaceAll("[^0-9]", "");
            if (hStr.isEmpty() || mStr.isEmpty()) return null;
            int h = Integer.parseInt(hStr);
            int m = Integer.parseInt(mStr);
            if (h < 0 || h > 23 || m < 0 || m > 59) return null;
            return h * 60 + m;
        } catch (Exception ignored) {
            return null;
        }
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
     * Fallback heuristic used only when DB daytime_viability column is null (e.g. unit test fixtures).
     */
    public boolean isStrictlyNightPrimary(KbCityGuideEntry poi) {
        if (poi == null) {
            return false;
        }
        if (poi.getDaytimeViability() != null && !poi.getDaytimeViability().isBlank()) {
            return "NIGHT_ONLY".equalsIgnoreCase(poi.getDaytimeViability().trim());
        }
        String poiType = PoiType.normalize(poi.getPoiType(), poi.getCategory());
        String slot = poi.getBestTimeSlot() == null ? "" : poi.getBestTimeSlot().trim().toUpperCase(Locale.ROOT);
        String text = ((poi.getTitle() == null ? "" : poi.getTitle()) + " "
                + (poi.getSummary() == null ? "" : poi.getSummary())).toLowerCase(Locale.ROOT);
        if (text.contains("不夜城") || text.contains("夜市") || text.contains("夜游")
                || text.contains("灯光秀") || text.contains("灯会") || text.contains("彩灯")
                || text.contains("暗夜") || text.contains("观星") || text.contains("亮灯")
                || text.contains("实景演艺") || text.contains("演艺")
                || text.contains("大剧院") || text.contains("剧场")
                || text.contains("戏院") || text.contains("音乐厅") || text.contains("酒吧")) {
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
