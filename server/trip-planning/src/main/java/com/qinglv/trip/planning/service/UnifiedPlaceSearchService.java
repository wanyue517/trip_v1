package com.qinglv.trip.planning.service;

import com.qinglv.trip.common.util.PlaceNameMatcher;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.planning.automation.service.AmapPoiAuditService;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.vo.UnifiedPlaceSearchVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * DB-First Unified Place Search (Provinces + 391 Cities + 9,388 POIs/Scenic Anchors).
 * - Searching a province automatically surfaces its cities.
 * - Searching a POI/anchor automatically surfaces its owning city.
 * - Falls back to external MapGateway (Amap) ONLY if local DB has zero hits.
 */
@Service
@RequiredArgsConstructor
public class UnifiedPlaceSearchService {

    private final CityMasterService cityMasterService;
    private final PlaceMatchService placeMatchService;
    private final MapGateway mapGateway;
    private final AmapPoiAuditService amapPoiAuditService;

    public UnifiedPlaceSearchVO search(String rawKeyword, int limit) {
        String kw = rawKeyword == null ? "" : rawKeyword.trim();
        int safeLimit = Math.max(5, Math.min(30, limit));
        List<KbCityProfile> allCities = cityMasterService.listAllEnabled();

        Map<String, KbCityProfile> cityByName = new LinkedHashMap<>();
        Map<String, List<KbCityProfile>> citiesByProvince = new LinkedHashMap<>();
        for (KbCityProfile c : allCities) {
            cityByName.put(c.getCityName(), c);
            if (c.getProvince() != null && !c.getProvince().isBlank()) {
                citiesByProvince.computeIfAbsent(c.getProvince(), k -> new ArrayList<>()).add(c);
            }
        }
        for (List<KbCityProfile> group : citiesByProvince.values()) {
            group.sort(Comparator.comparingInt((KbCityProfile c) ->
                    c.getPopularScore() != null ? c.getPopularScore() : 70).reversed());
        }

        // Empty query -> return popular cities from DB
        if (kw.isBlank()) {
            List<UnifiedPlaceSearchVO.CityResult> popular = allCities.stream()
                    .sorted(Comparator.comparingInt((KbCityProfile c) ->
                            c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                    .limit(safeLimit)
                    .map(this::toCityResult)
                    .toList();
            return UnifiedPlaceSearchVO.builder()
                    .query("")
                    .source("DB")
                    .provinces(List.of())
                    .cities(popular)
                    .pois(List.of())
                    .build();
        }

        String normKw = kw.replace("省", "").replace("市", "").replace("自治区", "").trim();

        // 1. Province match (auto-expands its cities!)
        List<UnifiedPlaceSearchVO.ProvinceResult> provinces = new ArrayList<>();
        for (Map.Entry<String, List<KbCityProfile>> entry : citiesByProvince.entrySet()) {
            String prov = entry.getKey();
            if (prov.equals(normKw) || prov.contains(normKw) || (normKw.length() >= 2 && normKw.contains(prov))) {
                List<UnifiedPlaceSearchVO.CityResult> subCities = entry.getValue().stream()
                        .limit(18)
                        .map(this::toCityResult)
                        .toList();
                provinces.add(UnifiedPlaceSearchVO.ProvinceResult.builder()
                        .province(prov)
                        .cityCount(entry.getValue().size())
                        .cities(subCities)
                        .build());
                if (provinces.size() >= 3) break;
            }
        }

        // 2. City match (exact -> prefix -> contains)
        List<UnifiedPlaceSearchVO.CityResult> cities = allCities.stream()
                .filter(c -> c.getCityName().contains(normKw)
                        || (c.getCityCode() != null && c.getCityCode().equalsIgnoreCase(kw))
                        || (c.getAdcode() != null && c.getAdcode().equals(kw)))
                .sorted(Comparator
                        .comparingInt((KbCityProfile c) -> c.getCityName().equals(normKw) ? 0
                                : (c.getCityName().startsWith(normKw) ? 1 : 2))
                        .thenComparing(Comparator.comparingInt((KbCityProfile c) ->
                                c.getPopularScore() != null ? c.getPopularScore() : 70).reversed()))
                .limit(safeLimit)
                .map(this::toCityResult)
                .toList();

        // 3. POI / Scenic Anchor match via unified boundary-aware PlaceMatchService (USER_SEARCH)
        List<UnifiedPlaceSearchVO.PoiResult> pois = new ArrayList<>();
        if (normKw.length() >= 2) {
            PlaceMatchService.PoiResolution resolution = placeMatchService.matchPois(
                    normKw, safeLimit, PlaceNameMatcher.MatchMode.USER_SEARCH, null);
            for (PlaceMatchService.ScoredPoi scored : resolution.matches()) {
                CityPoiHeatMapper.PoiSearchRow row = scored.row();
                String cName = row.getCityName() != null ? row.getCityName().trim() : "";
                KbCityProfile prof = cityByName.get(cName);
                String prov = !scored.province().isBlank() ? scored.province() : (prof != null ? prof.getProvince() : "");
                boolean isAnchor = Boolean.TRUE.equals(row.getIsRouteAnchor());
                String aName = (row.getAnchorName() != null && !row.getAnchorName().isBlank())
                        ? row.getAnchorName().trim() : row.getTitle();
                String selectVal;
                if (isAnchor && !cName.isBlank()) {
                    selectVal = aName.contains(cName) ? aName : aName + "(" + cName + ")";
                } else {
                    selectVal = cName.isBlank() ? row.getTitle() : cName;
                }
                pois.add(UnifiedPlaceSearchVO.PoiResult.builder()
                        .poiId(String.valueOf(row.getPoiId()))
                        .title(row.getTitle())
                        .anchorName(isAnchor ? aName : null)
                        .cityName(cName)
                        .province(prov)
                        .category(row.getCategory())
                        .poiType(row.getPoiType())
                        .routeAnchor(isAnchor)
                        .selectValue(selectVal)
                        .latitude(row.getLatitude() != null ? row.getLatitude()
                                : (prof != null ? prof.getLatitude() : null))
                        .longitude(row.getLongitude() != null ? row.getLongitude()
                                : (prof != null ? prof.getLongitude() : null))
                        .build());
            }
        }

        // 4. Fallback to external MapGateway ONLY when local DB has zero hits across all 3 layers
        if (provinces.isEmpty() && cities.isEmpty() && pois.isEmpty()) {
            if (normKw.length() >= 2) {
                amapPoiAuditService.captureUserMissedPoiAsync(normKw);
            }
            List<PlaceCandidate> external = mapGateway.searchPlaces(kw);
            List<UnifiedPlaceSearchVO.CityResult> extCities = external.stream()
                    .limit(safeLimit)
                    .map(p -> UnifiedPlaceSearchVO.CityResult.builder()
                            .cityCode(p.getCityCode())
                            .cityName(p.getName())
                            .province(p.getProvince())
                            .latitude(p.getLatitude())
                            .longitude(p.getLongitude())
                            .build())
                    .toList();
            return UnifiedPlaceSearchVO.builder()
                    .query(kw)
                    .source(extCities.isEmpty() ? "DB" : "AMAP")
                    .provinces(List.of())
                    .cities(extCities)
                    .pois(List.of())
                    .build();
        }

        return UnifiedPlaceSearchVO.builder()
                .query(kw)
                .source("DB")
                .provinces(provinces)
                .cities(cities)
                .pois(pois)
                .build();
    }

    private UnifiedPlaceSearchVO.CityResult toCityResult(KbCityProfile c) {
        return UnifiedPlaceSearchVO.CityResult.builder()
                .cityCode(c.getCityCode())
                .cityName(c.getCityName())
                .province(c.getProvince())
                .region(c.getRegion())
                .latitude(c.getLatitude())
                .longitude(c.getLongitude())
                .popularScore(c.getPopularScore())
                .intro(c.getIntro())
                .build();
    }
}
