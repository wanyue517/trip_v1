package com.qinglv.trip.planning.quality;

import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.service.PlaceConsolidationService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Pre-planning Hard-Constraint Feasibility Gate.
 * Runs BEFORE route generation to block physically impossible requests
 * (e.g. "西安 4 天自驾去新疆", "2 天玩 5 个城市") and return honest trade-offs + 1-tap alternatives.
 */
@Service
@RequiredArgsConstructor
public class FeasibilityGateService {

    private static final double MAX_DAILY_DRIVE_KM = 620.0;
    private static final double MAX_SINGLE_DRIVE_LEG_KM = 1350.0;
    private static final Set<String> SEA_ISOLATED = Set.of("三沙", "台北", "新北", "桃园", "台中", "台南", "高雄", "花莲");

    private final EntityGroundingService groundingService;
    private final PlaceConsolidationService placeConsolidationService;

    public record FeasibilityResult(
            boolean feasible,
            String reasonCode,
            String userMessage,
            List<Map<String, String>> alternatives
    ) {
        public static FeasibilityResult ok() {
            return new FeasibilityResult(true, "OK", null, List.of());
        }
    }

    public FeasibilityResult evaluate(TravelIntent intent) {
        if (intent == null || intent.getOrigin() == null || intent.getMustVisit() == null || intent.getMustVisit().isEmpty()) {
            return FeasibilityResult.ok();
        }
        int days = intent.getDays() != null && intent.getDays() > 0 ? intent.getDays() : 4;
        List<String> preferred = intent.getPreferredModes() == null ? List.of() : intent.getPreferredModes();
        boolean driveOnly = preferred.size() == 1 && "DRIVE".equalsIgnoreCase(preferred.get(0));
        boolean roundTrip = intent.isRoundTripEffective();

        Optional<EntityGroundingService.GroundedCity> originOpt = groundingService.ground(intent.getOrigin());
        if (originOpt.isEmpty()) {
            return FeasibilityResult.ok();
        }
        EntityGroundingService.GroundedCity origin = originOpt.get();

        List<EntityGroundingService.GroundedCity> dests = new ArrayList<>();
        for (String raw : intent.getMustVisit()) {
            groundingService.ground(raw).ifPresent(dests::add);
        }
        if (dests.isEmpty()) {
            return FeasibilityResult.ok();
        }

        // 1. Over-packed itinerary check (e.g. 2 days across 5 cities)
        if (dests.size() > days + 1 && days <= 3) {
            String msg = String.format("%d 天安排 %d 座城市（%s）行程过密，路上耗时将超过游玩时间。建议精简为 %d 座城市或增加天数。",
                    days, dests.size(),
                    String.join("、", dests.stream().map(EntityGroundingService.GroundedCity::cityName).toList()),
                    Math.max(1, days - 1));
            List<Map<String, String>> alts = List.of(
                    Map.of("label", "精简为" + Math.max(1, days - 1) + "城", "prompt",
                            "从" + origin.cityName() + "出发" + days + "天，只去" + dests.get(0).cityName()),
                    Map.of("label", "延长至" + (dests.size() + 1) + "天", "prompt",
                            "把天数改成" + (dests.size() + 1) + "天")
            );
            return new FeasibilityResult(false, "OVERPACKED_DAYS", msg, alts);
        }

        // 1b. POI-load capacity check via PlaceConsolidationService (real DB duration_min + intra-city spread)
        if (intent.getCityPinnedPois() != null && !intent.getCityPinnedPois().isEmpty()) {
            PlaceConsolidationService.ConsolidatedResult cons = placeConsolidationService.consolidate(intent);
            int requiredDays = cons.minDaysByCity().values().stream().mapToInt(Integer::intValue).sum();
            if (requiredDays >= days + 2) {
                String heavyCities = cons.minDaysByCity().entrySet().stream()
                        .filter(e -> e.getValue() >= 2)
                        .map(e -> e.getKey() + "(约需" + e.getValue() + "天)")
                        .collect(java.util.stream.Collectors.joining("、"));
                String msg = String.format(
                        "当前行程已包含多个必游景点%s，按正常游览节奏至少需要 %d 天，%d 天安排会非常赶。建议延长天数或精简部分景点：",
                        heavyCities.isEmpty() ? "" : "（" + heavyCities + "）",
                        requiredDays, days);
                List<Map<String, String>> alts = List.of(
                        Map.of("label", "延长至" + requiredDays + "天", "prompt", "把天数改成" + requiredDays + "天重新规划"),
                        Map.of("label", "坚持按" + days + "天排", "prompt", "坚持按" + days + "天帮我规划")
                );
                return new FeasibilityResult(false, "OVERPACKED_POI_LOAD", msg, alts);
            }
        }

        // 2. Self-drive physical reachability check
        if (driveOnly) {
            for (EntityGroundingService.GroundedCity d : dests) {
                if (SEA_ISOLATED.contains(d.cityName()) && !SEA_ISOLATED.contains(origin.cityName())) {
                    String msg = String.format("从%s到%s跨海无法全程自驾，建议改为直飞抵达后当地租车自驾，或换陆路可达目的地。",
                            origin.cityName(), d.cityName());
                    return new FeasibilityResult(false, "SEA_NOT_DRIVABLE", msg, List.of(
                            Map.of("label", "改为飞抵当地自驾", "prompt", "不限交通，从" + origin.cityName() + "出发去" + d.cityName() + "玩" + days + "天"),
                            Map.of("label", "换周边" + days + "天自驾", "prompt", "换个方向，从" + origin.cityName() + "出发" + days + "天自驾")
                    ));
                }
            }

            double maxOneWayRoadKm = 0.0;
            for (EntityGroundingService.GroundedCity d : dests) {
                double roadKm = groundingService.haversineKm(origin.latitude(), origin.longitude(), d.latitude(), d.longitude()) * 1.18;
                if (roadKm > maxOneWayRoadKm) {
                    maxOneWayRoadKm = roadKm;
                }
            }
            double estimatedTotalKm = roundTrip ? maxOneWayRoadKm * 2.1 : maxOneWayRoadKm * 1.15;
            double maxAllowableTotalKm = days * MAX_DAILY_DRIVE_KM;

            if (maxOneWayRoadKm > MAX_SINGLE_DRIVE_LEG_KM || estimatedTotalKm > maxAllowableTotalKm) {
                int oneWayInt = (int) Math.round(maxOneWayRoadKm);
                int driveHours = (int) Math.round(maxOneWayRoadKm / 82.0);
                String destNames = String.join("、", dests.stream().map(EntityGroundingService.GroundedCity::cityName).toList());
                String msg = String.format(
                        "从%s自驾到%s单程约 %d 公里（纯驾驶约 %d 小时），%d 天%s自驾时间不够、几乎全耗在高速上。你可以：",
                        origin.cityName(), destNames, oneWayInt, driveHours, days, roundTrip ? "环线往返" : "");
                List<Map<String, String>> alts = List.of(
                        Map.of("label", "换周边" + days + "天自驾圈", "prompt",
                                "换个方向，从" + origin.cityName() + "出发" + days + "天自驾环线"),
                        Map.of("label", "飞抵当地租车/包车", "prompt",
                                "改为坐飞机从" + origin.cityName() + "去" + destNames + "玩" + days + "天")
                );
                return new FeasibilityResult(false, "DRIVE_DISTANCE_EXCEEDED", msg, alts);
            }
        }

        return FeasibilityResult.ok();
    }
}
