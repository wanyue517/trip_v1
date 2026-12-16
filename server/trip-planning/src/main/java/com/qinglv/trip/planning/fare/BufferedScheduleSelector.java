package com.qinglv.trip.planning.fare;

import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Buffered Pareto Schedule Selector over live full-day rail/flight schedules:
 * 1) Low-Price Cluster Buffer: groups schedules within +18% (or +¥25) of the absolute lowest fare,
 *    then picks the most practical departure time & shortest duration inside that low-price cluster
 *    (avoiding miserable 3 AM standing tickets when a ¥10-more daytime/evening seat exists).
 * 2) Fastest Time-Tolerance Window: within [minDuration, minDuration + max(20m, 15%)],
 *    picks the cheapest option (avoiding paying ¥80 extra just to save 8 minutes).
 */
public final class BufferedScheduleSelector {

    private BufferedScheduleSelector() {
    }

    public record ScheduleOption(
            String serviceNo,
            String fromStation,
            String toStation,
            int durationMinutes,
            BigDecimal price,
            int departureHour,
            boolean bookable
    ) {
    }

    public static Optional<FareQuote> select(List<ScheduleOption> rawOptions, String providerName) {
        if (rawOptions == null || rawOptions.isEmpty()) {
            return Optional.empty();
        }
        List<ScheduleOption> valid = rawOptions.stream()
                .filter(o -> o.price() != null && o.price().compareTo(BigDecimal.ZERO) > 0 && o.durationMinutes() > 0)
                .toList();
        if (valid.isEmpty()) {
            return Optional.empty();
        }
        List<ScheduleOption> bookable = valid.stream().filter(ScheduleOption::bookable).toList();
        List<ScheduleOption> pool = bookable.isEmpty() ? valid : bookable;

        // 1. Low-Price Cluster Buffer
        BigDecimal minPrice = pool.stream()
                .map(ScheduleOption::price)
                .min(BigDecimal::compareTo)
                .orElseThrow();
        BigDecimal clusterCeiling = minPrice.multiply(BigDecimal.valueOf(1.18))
                .max(minPrice.add(BigDecimal.valueOf(25)));

        ScheduleOption bestCheap = pool.stream()
                .filter(o -> o.price().compareTo(clusterCeiling) <= 0)
                .min(Comparator
                        .comparingInt((ScheduleOption o) -> isReasonableDeparture(o.departureHour()) ? 0 : 1)
                        .thenComparingInt(ScheduleOption::durationMinutes)
                        .thenComparing(ScheduleOption::price))
                .orElse(pool.get(0));

        // 2. Fastest Time-Tolerance Window
        int minDuration = pool.stream()
                .mapToInt(ScheduleOption::durationMinutes)
                .min()
                .orElse(bestCheap.durationMinutes());
        int toleranceMin = Math.max(20, (int) Math.round(minDuration * 0.15));
        int maxFastDuration = minDuration + toleranceMin;

        ScheduleOption bestFast = pool.stream()
                .filter(o -> o.durationMinutes() <= maxFastDuration)
                .min(Comparator
                        .comparing(ScheduleOption::price)
                        .thenComparingInt(ScheduleOption::durationMinutes))
                .orElse(bestCheap);

        BigDecimal pMin = bestCheap.price().min(bestFast.price());
        BigDecimal pMax = bestCheap.price().max(bestFast.price());
        String sampleNo = bestFast.serviceNo() != null ? bestFast.serviceNo() : bestCheap.serviceNo();

        return Optional.of(new FareQuote(
                bestFast.fromStation(),
                bestFast.toStation(),
                bestFast.durationMinutes(),
                pMin,
                pMax,
                sampleNo,
                providerName,
                "LIVE_VERIFIED"
        ));
    }

    private static boolean isReasonableDeparture(int hour) {
        return hour >= 7 && hour <= 22;
    }
}
