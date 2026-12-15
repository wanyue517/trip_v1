package com.qinglv.trip.planning.service;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbCityTagRel;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.mapper.KbCityTagRelMapper;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Computes dynamic city recommendation heat by combining:
 * 1) Static baseline (0.55 * popular_score)
 * 2) City-level dynamic tag heat (with half-life decay & user accept/skip feedback)
 * 3) Bottom-Up POI-to-City Pull: Top-2 viral/landmark POIs under the city pull obscure cities into recommendations!
 */
@Service
@RequiredArgsConstructor
public class CityDynamicHeatService {

    private final CityPoiHeatMapper poiHeatMapper;
    private final KbCityTagRelMapper cityTagRelMapper;
    private final KbTagDictMapper tagDictMapper;

    public record CityHeatScore(
            KbCityProfile city,
            double staticBase,
            double cityDynamicBoost,
            double poiPullBoost,
            double viralPoiBoost,
            double totalScore,
            String topViralPoiTitle,
            String topViralNote
    ) {
        public boolean hasViralPull() {
            return viralPoiBoost >= 10.0 || cityDynamicBoost >= 10.0;
        }
    }

    public Map<Long, CityHeatScore> evaluateCities(List<KbCityProfile> cities) {
        if (cities == null || cities.isEmpty()) {
            return Map.of();
        }
        Map<Long, KbTagDict> tagById = tagDictMapper.selectList(null).stream()
                .collect(Collectors.toMap(KbTagDict::getId, Function.identity(), (a, b) -> a));

        Map<Long, List<KbCityTagRel>> cityTagsByCityId = cityTagRelMapper.selectList(null).stream()
                .collect(Collectors.groupingBy(KbCityTagRel::getCityId));

        Map<Long, List<CityPoiHeatMapper.PoiHeatRow>> poiRowsByCityId = poiHeatMapper.findAllActivePoiHeatRows().stream()
                .collect(Collectors.groupingBy(CityPoiHeatMapper.PoiHeatRow::getCityId));

        Map<Long, CityHeatScore> result = new HashMap<>();
        Instant now = Instant.now();

        for (KbCityProfile city : cities) {
            double staticBase = (city.getPopularScore() != null ? city.getPopularScore() : 60) * 0.55;

            // 1. City-level dynamic trend tags (only decaying/trend tags, excluding weather-attribute tags) + user feedback
            double cityDynamicBoost = 0.0;
            for (KbCityTagRel rel : cityTagsByCityId.getOrDefault(city.getId(), List.of())) {
                KbTagDict tag = tagById.get(rel.getTagId());
                if (tag == null || !Boolean.TRUE.equals(tag.getEnabled())) continue;
                double dyn = rel.getDynamicScore() != null ? rel.getDynamicScore().doubleValue() : 0.0;
                double base = rel.getBaseWeight() != null ? rel.getBaseWeight().doubleValue() : 1.0;
                if (tag.getDecayHalfLifeDays() != null && !"WEATHER_DYNAMIC".equalsIgnoreCase(tag.getCategory())) {
                    double decayed = applyDecay(base * 10.0, tag.getDecayHalfLifeDays(), rel.getUpdatedAt(), now);
                    cityDynamicBoost += decayed;
                }
                cityDynamicBoost += Math.max(-5.0, Math.min(12.0, dyn * 2.5));
            }
            cityDynamicBoost = Math.min(35.0, Math.max(-10.0, cityDynamicBoost));

            // 2. Bottom-Up POI-to-City Pull (aggregate per POI, take Top-2 highest pull scores)
            Map<Long, List<CityPoiHeatMapper.PoiHeatRow>> rowsByPoi = poiRowsByCityId
                    .getOrDefault(city.getId(), List.of())
                    .stream()
                    .collect(Collectors.groupingBy(CityPoiHeatMapper.PoiHeatRow::getPoiId));

            record PoiPull(String title, String note, double pullScore, double viralScore, boolean isViral) {}
            List<PoiPull> poiPulls = new ArrayList<>();

            for (List<CityPoiHeatMapper.PoiHeatRow> poiRows : rowsByPoi.values()) {
                if (poiRows.isEmpty()) continue;
                String title = poiRows.get(0).getPoiTitle();
                boolean blocked = poiRows.stream().anyMatch(r -> "HARD_BLOCK".equalsIgnoreCase(r.getPolarity()));
                if (blocked) continue;

                double base = poiRows.get(0).getBaseScore() != null ? poiRows.get(0).getBaseScore().doubleValue() : 60.0;
                double tagPull = 0.0;
                double viralScore = 0.0;
                boolean isViral = false;
                String viralNote = null;

                for (CityPoiHeatMapper.PoiHeatRow row : poiRows) {
                    double w = row.getRelWeight() != null
                            ? row.getRelWeight().doubleValue()
                            : (row.getDefaultWeight() != null ? row.getDefaultWeight().doubleValue() : 0.0);
                    double effective = applyDecay(w, row.getDecayHalfLifeDays(), row.getLastRefreshedAt(), now);
                    if ("VIRAL_CHECKIN".equalsIgnoreCase(row.getTagCode())) {
                        if (effective >= 10.0) {
                            isViral = true;
                            viralScore += effective;
                            if (row.getNote() != null && !row.getNote().isBlank()) {
                                viralNote = row.getNote();
                            }
                        }
                        tagPull += effective;
                    } else if ("FOOD_CHECKIN".equalsIgnoreCase(row.getTagCode())) {
                        tagPull += effective * 0.25;
                    } else if ("MUST_VISIT".equalsIgnoreCase(row.getTagCode()) || "GRADE_5A".equalsIgnoreCase(row.getTagCode())) {
                        tagPull += effective * 0.35;
                    }
                }
                double overflow = Math.max(0.0, (base - 80.0) * 0.5) + tagPull;
                if (overflow > 2.0) {
                    poiPulls.add(new PoiPull(title, viralNote, overflow, viralScore, isViral));
                }
            }

            poiPulls.sort(Comparator.comparingDouble(PoiPull::pullScore).reversed());
            double poiPullBoost = 0.0;
            double viralPoiBoost = 0.0;
            String topTitle = null;
            String topNote = null;
            for (int i = 0; i < Math.min(2, poiPulls.size()); i++) {
                PoiPull p = poiPulls.get(i);
                poiPullBoost += (i == 0 ? p.pullScore() : p.pullScore() * 0.45);
                viralPoiBoost += (i == 0 ? p.viralScore() : p.viralScore() * 0.45);
                if (topTitle == null && p.isViral()) {
                    topTitle = p.title();
                    topNote = p.note();
                }
            }
            poiPullBoost = Math.min(40.0, poiPullBoost);
            viralPoiBoost = Math.min(45.0, viralPoiBoost);

            double total = staticBase + cityDynamicBoost + poiPullBoost;
            result.put(city.getId(), new CityHeatScore(city, staticBase, cityDynamicBoost, poiPullBoost, viralPoiBoost, total, topTitle, topNote));
        }

        return result;
    }

    private double applyDecay(double weight, Integer halfLifeDays, Instant refreshedAt, Instant now) {
        if (halfLifeDays == null || halfLifeDays <= 0 || refreshedAt == null) {
            return weight;
        }
        long days = Math.max(0, Duration.between(refreshedAt, now).toDays());
        if (days == 0) return weight;
        return weight * Math.pow(0.5, (double) days / (double) halfLifeDays);
    }
}
