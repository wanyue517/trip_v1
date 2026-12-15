package com.qinglv.trip.itinerary.service.scoring;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Standardized 4-tier viral trend mapping so neither admins nor external data scripts ever guess raw scores.
 */
public enum TrendTier {
    NORMAL("普通", 0.0),
    B("小众升温", 12.0),
    A("近期热门", 22.0),
    S("现象爆火", 35.0);

    private final String label;
    private final double weight;

    TrendTier(String label, double weight) {
        this.label = label;
        this.weight = weight;
    }

    public String label() {
        return label;
    }

    public double weight() {
        return weight;
    }

    public BigDecimal weightDecimal() {
        return BigDecimal.valueOf(weight).setScale(2, RoundingMode.HALF_UP);
    }

    public static TrendTier parse(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String s = raw.trim().toUpperCase();
        return switch (s) {
            case "S", "现象爆火", "爆火" -> S;
            case "A", "近期热门", "热门" -> A;
            case "B", "小众升温", "升温" -> B;
            case "NORMAL", "普通", "无", "NONE" -> NORMAL;
            default -> null;
        };
    }

    /**
     * Converts an external 0..100 heatIndex into a standardized score weight (0..35).
     */
    public static BigDecimal weightFromHeatIndex(Double heatIndex) {
        if (heatIndex == null || heatIndex <= 0) {
            return BigDecimal.ZERO;
        }
        double clamped = Math.min(100.0, Math.max(0.0, heatIndex));
        double score = 35.0 * Math.pow(clamped / 100.0, 1.2);
        return BigDecimal.valueOf(score).setScale(2, RoundingMode.HALF_UP);
    }

    public static String inferTierFromWeight(double effectiveWeight) {
        if (effectiveWeight >= 28.0) return S.name();
        if (effectiveWeight >= 17.0) return A.name();
        if (effectiveWeight >= 8.0) return B.name();
        return NORMAL.name();
    }
}
