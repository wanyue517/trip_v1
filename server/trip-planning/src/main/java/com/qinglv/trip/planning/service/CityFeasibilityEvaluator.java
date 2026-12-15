package com.qinglv.trip.planning.service;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Evaluates geographic coherence of multi-city selections (e.g. "新疆 + 南京")
 * and emits a non-blocking soft feasibility warning when destinations are severely split.
 */
@Service
@RequiredArgsConstructor
public class CityFeasibilityEvaluator {

    private static final double SPLIT_DISTANCE_KM = 1800.0;

    private final CityMasterService cityMasterService;

    public Optional<String> evaluateGeographicSplitWarning(List<String> cities, Integer days) {
        if (cities == null || cities.size() < 2) {
            return Optional.empty();
        }
        List<KbCityProfile> resolved = new ArrayList<>();
        for (String name : cities) {
            cityMasterService.findByName(name).ifPresent(resolved::add);
        }
        if (resolved.size() < 2) {
            return Optional.empty();
        }

        double maxKm = 0;
        String farA = null;
        String farB = null;
        for (int i = 0; i < resolved.size(); i++) {
            for (int j = i + 1; j < resolved.size(); j++) {
                KbCityProfile a = resolved.get(i);
                KbCityProfile b = resolved.get(j);
                double km = haversineKm(a.getLatitude(), a.getLongitude(), b.getLatitude(), b.getLongitude());
                if (km > maxKm) {
                    maxKm = km;
                    farA = a.getCityName();
                    farB = b.getCityName();
                }
            }
        }

        if (maxKm >= SPLIT_DISTANCE_KM && farA != null && farB != null) {
            int roundedKm = (int) (Math.round(maxKm / 100.0) * 100);
            String daysHint = (days != null && days <= 7) ? ("仅 " + days + " 天行程中") : "同一趟行程中";
            return Optional.of(farA + "与" + farB + "直线相距约 " + roundedKm + " 公里，" + daysHint
                    + "跨区往返交通耗时与费用偏高，性价比不高，建议拆成两趟或先玩其中一片；若你确定都想去，也可直接坚持规划。");
        }
        return Optional.empty();
    }

    private double haversineKm(Double lat1, Double lng1, Double lat2, Double lng2) {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) return 0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
