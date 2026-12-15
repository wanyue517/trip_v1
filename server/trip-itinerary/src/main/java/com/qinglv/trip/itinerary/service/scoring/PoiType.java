package com.qinglv.trip.itinerary.service.scoring;

import java.util.Set;

public enum PoiType {
    SCENIC("核心景区", "MORNING"),
    CULTURE("文博展馆", "MORNING"),
    LANDMARK("城市地标", "ANY"),
    PARK("公园绿地", "AFTERNOON"),
    DISTRICT("街区古镇", "EVENING"),
    EXPERIENCE("互动体验", "AFTERNOON"),
    FOOD_LANDMARK("网红餐饮打卡", "DINNER"),
    ANCHOR("住宿与交通锚点", "ANY");

    private final String label;
    private final String defaultSlot;

    PoiType(String label, String defaultSlot) {
        this.label = label;
        this.defaultSlot = defaultSlot;
    }

    public String label() {
        return label;
    }

    public String defaultSlot() {
        return defaultSlot;
    }

    public static final Set<String> VISITABLE_TYPES = Set.of(
            SCENIC.name(), CULTURE.name(), LANDMARK.name(), PARK.name(),
            DISTRICT.name(), EXPERIENCE.name(), FOOD_LANDMARK.name()
    );

    public static String normalize(String raw, String legacyCategory) {
        if (raw != null && !raw.isBlank()) {
            String upper = raw.trim().toUpperCase();
            for (PoiType t : values()) {
                if (t.name().equals(upper)) {
                    return t.name();
                }
            }
        }
        if ("HOTEL_ZONE".equalsIgnoreCase(legacyCategory)) {
            return ANCHOR.name();
        }
        if ("FOOD".equalsIgnoreCase(legacyCategory)) {
            return FOOD_LANDMARK.name();
        }
        return SCENIC.name();
    }
}
