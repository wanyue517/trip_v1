package com.qinglv.trip.planning.service;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.model.TravelIntent;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Deterministic Data-Cleaning & Consolidation Layer between Multi-Turn Chat Collection and Route Planning.
 *
 * Takes flat `rawPlaces` collected from conversation (cities, scenic anchors, or intra-city POIs),
 * grounds every mention strictly against the local DB (`kb_city_profile` + `kb_city_guide_entry`),
 * groups by parent prefecture city, and applies a clean, reversible consolidation rule:
 *
 *  - Case 1 (Single standalone anchor): 1 high-fame SCENIC_ANCHOR under a parent city (e.g. 小西天 under 临汾)
 *      -> stays as independent `SCENIC_ANCHOR` stop `小西天(临汾)`.
 *  - Case 2 (Distant multi-anchors > 80km apart): e.g. 九寨沟 & 四姑娘山 under 阿坝 (360km apart)
 *      -> kept as separate independent `SCENIC_ANCHOR` stops so lodging/routing stays geographically accurate.
 *  - Case 3 (Multi-POI cluster or urban POI / city mention): e.g. 悬空寺 + 云冈石窟 + 华严寺 + 善化寺 under 大同
 *      -> cleanly upgraded to `CITY` stop `大同` with all 4 POIs attached to `cityPinnedPois["大同"]`.
 *  - Case 4 (Single regular non-anchor POI): e.g. 山西博物院 under 太原
 *      -> rolled up to `CITY` stop `太原` with `cityPinnedPois["太原"] = ["山西博物院"]`.
 *
 * Also estimates minimum required days per city from real DB `duration_min` + inter-POI distance.
 */
@Service
@RequiredArgsConstructor
public class PlaceConsolidationService {

    private static final double SEPARATE_ANCHOR_DISTANCE_KM = 80.0;

    private final EntityGroundingService entityGroundingService;
    private final CityMasterService cityMasterService;
    private final CityPoiHeatMapper cityPoiHeatMapper;

    public record ConsolidatedResult(
            List<String> intercityStops,
            Map<String, List<String>> cityPinnedPois,
            Set<String> coveredParentCities,
            Map<String, Integer> minDaysByCity
    ) {}

    private record GroundedMention(
            String rawToken,
            String kind, // CITY, SCENIC_ANCHOR, POI
            String displayName,
            String cleanName,
            String parentCity,
            Double lat,
            Double lng,
            int durationMin
    ) {}

    /**
     * Consolidates `intent.rawPlaces` (plus any legacy `intent.mustVisit` items) into clean
     * `intent.mustVisit` (intercity stops) and `intent.cityPinnedPois` (intra-city pinned POIs).
     */
    public ConsolidatedResult consolidate(TravelIntent intent) {
        if (intent == null) {
            return new ConsolidatedResult(List.of(), Map.of(), Set.of(), Map.of());
        }
        String normOrigin = normalizeCity(intent.getOrigin());
        Set<String> excluded = new LinkedHashSet<>();
        if (intent.getExcluded() != null) {
            for (String ex : intent.getExcluded()) {
                if (ex != null && !ex.isBlank()) {
                    excluded.add(normalizeCity(ex));
                }
            }
        }

        // Gather all raw mentions preserving insertion order
        LinkedHashSet<String> rawInputs = new LinkedHashSet<>();
        if (intent.getRawPlaces() != null) {
            rawInputs.addAll(intent.getRawPlaces());
        }
        if (intent.getMustVisit() != null) {
            rawInputs.addAll(intent.getMustVisit());
        }
        if (intent.getCityPinnedPois() != null) {
            for (List<String> pois : intent.getCityPinnedPois().values()) {
                if (pois != null) rawInputs.addAll(pois);
            }
        }

        // Ground each mention against DB and group by parentCity
        Map<String, List<GroundedMention>> groupedByParent = new LinkedHashMap<>();
        List<String> ungroundedPassThrough = new ArrayList<>();

        for (String raw : rawInputs) {
            if (raw == null || raw.isBlank()) continue;
            String token = raw.trim();
            Optional<GroundedMention> grounded = groundMention(token);
            if (grounded.isEmpty()) {
                // Skip macro-region / bare province names (e.g. "东北", "山西") or noise
                if (Set.of("东北", "西北", "西南", "华东", "华南", "华北", "华中", "中国", "国内").contains(token)
                        || cityMasterService.findEnabledByProvince(token).size() >= 2) {
                    continue;
                }
                if (!token.equals(normOrigin) && !excluded.contains(normalizeCity(token))) {
                    ungroundedPassThrough.add(token);
                }
                continue;
            }
            GroundedMention gm = grounded.get();
            if (gm.parentCity().equals(normOrigin) || excluded.contains(gm.parentCity())) {
                continue;
            }
            groupedByParent.computeIfAbsent(gm.parentCity(), k -> new ArrayList<>()).add(gm);
        }

        List<String> stops = new ArrayList<>();
        Map<String, List<String>> pinnedPois = new LinkedHashMap<>();
        Set<String> coveredParents = new LinkedHashSet<>();
        Map<String, Integer> minDaysByCity = new LinkedHashMap<>();

        for (Map.Entry<String, List<GroundedMention>> entry : groupedByParent.entrySet()) {
            String parentCity = entry.getKey();
            List<GroundedMention> mentions = deduplicateMentions(entry.getValue());
            coveredParents.add(parentCity);

            List<GroundedMention> anchors = mentions.stream().filter(m -> "SCENIC_ANCHOR".equals(m.kind())).toList();
            List<GroundedMention> regularPois = mentions.stream().filter(m -> "POI".equals(m.kind())).toList();
            boolean hasExplicitCity = mentions.stream().anyMatch(m -> "CITY".equals(m.kind()));

            // Collect all POI/anchor names for intra-city guide pinning & day-capacity estimation
            LinkedHashSet<String> allPoiNames = new LinkedHashSet<>();
            int totalDurationMin = 0;
            List<GroundedMention> allSpotMentions = new ArrayList<>();
            for (GroundedMention m : mentions) {
                if (!"CITY".equals(m.kind())) {
                    allPoiNames.add(m.cleanName());
                    totalDurationMin += m.durationMin();
                    allSpotMentions.add(m);
                }
            }

            // Compute max intra-city spread between mentioned spots (e.g. 悬空寺 <-> 云冈石窟 = ~70km)
            double maxSpreadKm = computeMaxSpreadKm(allSpotMentions);
            int estimatedMinDays = estimateCityMinDays(allSpotMentions.size(), totalDurationMin, maxSpreadKm);
            minDaysByCity.put(parentCity, estimatedMinDays);

            if (!hasExplicitCity && regularPois.isEmpty() && anchors.size() == 1) {
                // Case 1: Single standalone SCENIC_ANCHOR (e.g. 小西天(临汾), 平遥古城(晋中)) -> stays independent!
                GroundedMention only = anchors.get(0);
                stops.add(only.displayName());
                pinnedPois.put(parentCity, List.of(only.cleanName()));
            } else if (!hasExplicitCity && regularPois.isEmpty() && anchors.size() >= 2
                    && allPairsDistant(anchors, SEPARATE_ANCHOR_DISTANCE_KM)) {
                // Case 2: Multiple far-apart anchors (>80km, e.g. 九寨沟 & 四姑娘山 under 阿坝) -> keep separate!
                for (GroundedMention a : anchors) {
                    stops.add(a.displayName());
                }
                pinnedPois.put(parentCity, new ArrayList<>(allPoiNames));
            } else {
                // Case 3 & 4: Multiple spots (e.g. 悬空寺+云冈石窟+华严寺+善化寺) or regular POI or city -> upgrade to CITY + pinned POIs!
                stops.add(parentCity);
                if (!allPoiNames.isEmpty()) {
                    pinnedPois.put(parentCity, new ArrayList<>(allPoiNames));
                }
            }
        }

        // Preserve any ungrounded custom stop tokens cleanly
        for (String extra : ungroundedPassThrough) {
            if (!stops.contains(extra)) {
                stops.add(extra);
            }
        }

        // Write consolidated results back to TravelIntent
        intent.setRawPlaces(new ArrayList<>(rawInputs));
        intent.setMustVisit(stops);
        intent.setCityPinnedPois(pinnedPois);

        return new ConsolidatedResult(stops, pinnedPois, coveredParents, minDaysByCity);
    }

    /**
     * Collects parent city names already covered by a stop list (for Pool B/C duplicate prevention).
     */
    public Set<String> resolveCoveredParentCities(List<String> stops) {
        Set<String> covered = new LinkedHashSet<>();
        if (stops == null) return covered;
        for (String stop : stops) {
            if (stop == null || stop.isBlank()) continue;
            entityGroundingService.groundStop(stop)
                    .map(EntityGroundingService.GroundedStop::parentCityName)
                    .map(this::normalizeCity)
                    .ifPresent(covered::add);
        }
        return covered;
    }

    private Optional<GroundedMention> groundMention(String token) {
        String cleanKw = token.replaceAll("[\\(（][^\\)）]*[\\)）]", "").trim();
        if (Set.of("东北", "西北", "西南", "华东", "华南", "华北", "华中", "中国", "国内").contains(cleanKw)
                || (token.equals(cleanKw) && cityMasterService.findEnabledByProvince(cleanKw).size() >= 2)) {
            return Optional.empty();
        }
        // 1. Check exact CITY or SCENIC_ANCHOR via EntityGroundingService
        Optional<EntityGroundingService.GroundedStop> stopOpt = entityGroundingService.groundStop(token);
        if (stopOpt.isPresent()) {
            EntityGroundingService.GroundedStop gs = stopOpt.get();
            String parent = normalizeCity(gs.parentCityName());
            if (gs.isScenicAnchor()) {
                return Optional.of(new GroundedMention(
                        token, "SCENIC_ANCHOR", gs.displayName(), gs.rawName(), parent,
                        gs.latitude(), gs.longitude(), 180));
            }
            return Optional.of(new GroundedMention(
                    token, "CITY", parent, parent, parent, gs.latitude(), gs.longitude(), 0));
        }

        // 2. Check regular POIs in kb_city_guide_entry (9,388 POIs, e.g. 华严寺, 善化寺, 大同古城墙, 山西博物院)
        if (cleanKw.length() >= 2) {
            List<CityPoiHeatMapper.PoiSearchRow> hits = cityPoiHeatMapper.searchEnabledPoisByKeyword(cleanKw, 3);
            for (CityPoiHeatMapper.PoiSearchRow best : hits) {
                if (best.getCityName() == null || best.getCityName().isBlank()) continue;
                String title = best.getTitle() == null ? "" : best.getTitle().trim();
                String aName = best.getAnchorName() == null ? "" : best.getAnchorName().trim();
                boolean meaningfulMatch = cleanKw.equals(title) || cleanKw.equals(aName)
                        || title.startsWith(cleanKw) || (!aName.isBlank() && aName.startsWith(cleanKw))
                        || (cleanKw.length() >= 3 && (title.contains(cleanKw) || cleanKw.contains(title)));
                if (!meaningfulMatch) continue;
                String parent = normalizeCity(best.getCityName());
                boolean isAnchor = Boolean.TRUE.equals(best.getIsRouteAnchor());
                String shortName = !aName.isBlank() ? aName : title;
                String display = isAnchor
                        ? (shortName.contains(parent) ? shortName : shortName + "(" + parent + ")")
                        : parent;
                Double lat = best.getLatitude();
                Double lng = best.getLongitude();
                if (lat == null || lng == null) {
                    Optional<KbCityProfile> prof = cityMasterService.findByName(parent);
                    lat = prof.map(KbCityProfile::getLatitude).orElse(null);
                    lng = prof.map(KbCityProfile::getLongitude).orElse(null);
                }
                return Optional.of(new GroundedMention(
                        token,
                        isAnchor ? "SCENIC_ANCHOR" : "POI",
                        display,
                        shortName,
                        parent,
                        lat,
                        lng,
                        isAnchor ? 180 : 120));
            }
        }
        return Optional.empty();
    }

    private List<GroundedMention> deduplicateMentions(List<GroundedMention> list) {
        Map<String, GroundedMention> dedup = new LinkedHashMap<>();
        for (GroundedMention m : list) {
            String key = m.kind() + ":" + m.cleanName();
            dedup.putIfAbsent(key, m);
        }
        return new ArrayList<>(dedup.values());
    }

    private boolean allPairsDistant(List<GroundedMention> anchors, double thresholdKm) {
        for (int i = 0; i < anchors.size(); i++) {
            for (int j = i + 1; j < anchors.size(); j++) {
                double d = haversineKm(anchors.get(i).lat(), anchors.get(i).lng(),
                        anchors.get(j).lat(), anchors.get(j).lng());
                if (d < thresholdKm) {
                    return false;
                }
            }
        }
        return true;
    }

    private double computeMaxSpreadKm(List<GroundedMention> spots) {
        double max = 0.0;
        for (int i = 0; i < spots.size(); i++) {
            for (int j = i + 1; j < spots.size(); j++) {
                double d = haversineKm(spots.get(i).lat(), spots.get(i).lng(),
                        spots.get(j).lat(), spots.get(j).lng());
                if (d > max) max = d;
            }
        }
        return max;
    }

    /**
     * Estimates minimum realistic days needed in one city based on pinned POI count,
     * total sightseeing duration, and intra-city driving/commute spread (e.g. >45km cross-county jump).
     */
    private int estimateCityMinDays(int spotCount, int totalDurationMin, double maxSpreadKm) {
        if (spotCount <= 1) return 1;
        // Each comfortable sightseeing day fits ~360-420 minutes of core spots + commute
        int commuteOverhead = maxSpreadKm >= 45.0 ? 150 : (maxSpreadKm >= 20.0 ? 60 : 30);
        int effectiveMinutes = totalDurationMin + commuteOverhead;
        int byTime = (int) Math.ceil(effectiveMinutes / 420.0);
        int bySpread = (maxSpreadKm >= 50.0 && spotCount >= 2) ? 2 : 1;
        return Math.max(1, Math.max(byTime, bySpread));
    }

    private String normalizeCity(String s) {
        if (s == null) return "";
        String t = s.trim();
        return t.endsWith("市") && t.length() > 2 ? t.substring(0, t.length() - 1) : t;
    }

    private double haversineKm(Double lat1, Double lng1, Double lat2, Double lng2) {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) return 0.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
