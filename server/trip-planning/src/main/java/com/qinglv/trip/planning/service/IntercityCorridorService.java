package com.qinglv.trip.planning.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.planning.domain.entity.KbIntercityCorridor;
import com.qinglv.trip.planning.mapper.KbIntercityCorridorMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * Whitelist resolver for verified cross-city metro & intercity rail corridors.
 * Prevents hallucinating cross-city subways between adjacent cities that have no direct line.
 */
@Service
@RequiredArgsConstructor
public class IntercityCorridorService {

    private final KbIntercityCorridorMapper corridorMapper;

    public record ResolvedCorridor(
            String corridorType,
            String lineName,
            String fromStation,
            String toStation,
            int durationMinutes,
            java.math.BigDecimal fareMin,
            java.math.BigDecimal fareMax
    ) {
        public boolean isCrossCityMetro() {
            return "CROSS_CITY_METRO".equalsIgnoreCase(corridorType);
        }
    }

    public Optional<ResolvedCorridor> findBestCorridor(String fromCity, String toCity) {
        if (fromCity == null || toCity == null || fromCity.isBlank() || toCity.isBlank()) {
            return Optional.empty();
        }
        String from = normalize(fromCity);
        String to = normalize(toCity);
        if (from.equals(to)) {
            return Optional.empty();
        }

        List<KbIntercityCorridor> forward = corridorMapper.selectList(new LambdaQueryWrapper<KbIntercityCorridor>()
                .eq(KbIntercityCorridor::getFromCityName, from)
                .eq(KbIntercityCorridor::getToCityName, to)
                .eq(KbIntercityCorridor::getEnabled, true));
        if (!forward.isEmpty()) {
            KbIntercityCorridor best = forward.stream()
                    .min(Comparator.comparingInt(c -> c.getDurationMinutes() != null ? c.getDurationMinutes() : 999))
                    .orElse(forward.get(0));
            return Optional.of(new ResolvedCorridor(
                    best.getCorridorType(),
                    best.getLineName(),
                    best.getFromStation(),
                    best.getToStation(),
                    best.getDurationMinutes(),
                    best.getFareMin(),
                    best.getFareMax()
            ));
        }

        List<KbIntercityCorridor> reverse = corridorMapper.selectList(new LambdaQueryWrapper<KbIntercityCorridor>()
                .eq(KbIntercityCorridor::getFromCityName, to)
                .eq(KbIntercityCorridor::getToCityName, from)
                .eq(KbIntercityCorridor::getBidirectional, true)
                .eq(KbIntercityCorridor::getEnabled, true));
        if (!reverse.isEmpty()) {
            KbIntercityCorridor best = reverse.stream()
                    .min(Comparator.comparingInt(c -> c.getDurationMinutes() != null ? c.getDurationMinutes() : 999))
                    .orElse(reverse.get(0));
            return Optional.of(new ResolvedCorridor(
                    best.getCorridorType(),
                    best.getLineName(),
                    best.getToStation(),
                    best.getFromStation(),
                    best.getDurationMinutes(),
                    best.getFareMin(),
                    best.getFareMax()
            ));
        }
        return Optional.empty();
    }

    private String normalize(String city) {
        String s = city.trim();
        if (s.endsWith("市") && s.length() > 2) {
            return s.substring(0, s.length() - 1);
        }
        return s;
    }
}
