package com.qinglv.trip.planning.routing;

/**
 * Authoritative intercity transport mode catalog for China domestic travel planning.
 */
public enum TransportMode {
    HSR("HSR", "高铁/动车", 35),
    TRAIN("TRAIN", "普通火车", 35),
    FLIGHT("FLIGHT", "直飞", 95),
    DRIVE("DRIVE", "自驾", 10),
    CHARTER("CHARTER", "包车/拼车", 10),
    BUS("BUS", "城际大巴", 25),
    FERRY("FERRY", "轮渡/邮轮", 45),
    INTERCITY("INTERCITY", "城际/跨城轨交", 15);

    private final String code;
    private final String label;
    private final int defaultTransferBufferMinutes;

    TransportMode(String code, String label, int defaultTransferBufferMinutes) {
        this.code = code;
        this.label = label;
        this.defaultTransferBufferMinutes = defaultTransferBufferMinutes;
    }

    public String code() {
        return code;
    }

    public String label() {
        return label;
    }

    public int defaultTransferBufferMinutes() {
        return defaultTransferBufferMinutes;
    }

    public static TransportMode fromCode(String raw) {
        if (raw == null || raw.isBlank()) {
            return HSR;
        }
        String upper = raw.trim().toUpperCase();
        return switch (upper) {
            case "RAIL", "HSR", "HIGH_SPEED_RAIL" -> HSR;
            case "TRAIN", "SLEEPER" -> TRAIN;
            case "FLIGHT", "AIR" -> FLIGHT;
            case "DRIVE", "SELF_DRIVE", "CAR" -> DRIVE;
            case "CHARTER", "CARPOOL" -> CHARTER;
            case "BUS", "COACH" -> BUS;
            case "FERRY", "SHIP", "CRUISE" -> FERRY;
            case "INTERCITY", "METRO", "SUBWAY" -> INTERCITY;
            default -> HSR;
        };
    }

    public static String labelOf(String raw, boolean overnightSleeper) {
        if (overnightSleeper) {
            return "夕发朝至卧铺";
        }
        return fromCode(raw).label();
    }
}
