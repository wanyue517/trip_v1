package com.qinglv.trip.planning.service;

import com.qinglv.trip.common.util.PlaceNameMatcher;
import com.qinglv.trip.common.util.PlaceNameMatcher.MatchMode;
import com.qinglv.trip.common.util.PlaceNameMatcher.MatchResult;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Unified intermediate layer for POI / Scenic-Anchor / POI-to-City resolution & search ranking.
 * <p>
 * Two-stage architecture (Recall -> Boundary-Aware Filter & Rerank):
 * <ol>
 *   <li>Stage 1 (DB Recall): pulls top-N candidates by keyword and extracted coreName from
 *       {@code kb_city_guide_entry} (without summary pollution on entity resolution).</li>
 *   <li>Stage 2 (Boundary Verification & Ranking): scores every candidate with
 *       {@link PlaceNameMatcher} using province/city-aware left & right boundaries,
 *       enforces {@link MatchMode}, and detects cross-city true same-name ambiguity.</li>
 * </ol>
 */
@Service
public class PlaceMatchService {

    private final CityPoiHeatMapper cityPoiHeatMapper;
    private final CityMasterService cityMasterService;

    public PlaceMatchService(CityPoiHeatMapper cityPoiHeatMapper, CityMasterService cityMasterService) {
        this.cityPoiHeatMapper = cityPoiHeatMapper;
        this.cityMasterService = cityMasterService;
    }

    public record ScoredPoi(
            CityPoiHeatMapper.PoiSearchRow row,
            MatchResult match,
            String province
    ) {
        public double baseScore() {
            return row.getBaseScore() != null ? row.getBaseScore().doubleValue() : 0.0;
        }
    }

    public record ScoredAnchor(
            CityPoiHeatMapper.ScenicAnchorRow row,
            MatchResult match,
            String province
    ) {
        public double baseScore() {
            return row.getBaseScore() != null ? row.getBaseScore().doubleValue() : 0.0;
        }
    }

    public record PoiResolution(
            List<ScoredPoi> matches,
            boolean ambiguous,
            List<ScoredPoi> ambiguousChoices
    ) {
        public Optional<ScoredPoi> best() {
            return matches.isEmpty() ? Optional.empty() : Optional.of(matches.get(0));
        }
    }

    /**
     * Resolves an independent {@code SCENIC_ANCHOR} strictly (blocks "南华山"/"九华山"/"少华山" for "华山").
     *
     * @param keyword          user or LLM token (e.g. "华山", "华山风景区", "拉卜楞寺")
     * @param contextCityHint  optional city/province hint from conversation or bracket suffix
     */
    public Optional<CityPoiHeatMapper.ScenicAnchorRow> findStrictAnchor(String keyword, String contextCityHint) {
        String kw = PlaceNameMatcher.normalize(keyword);
        if (kw.length() < 2) {
            return Optional.empty();
        }
        String kwCore = PlaceNameMatcher.extractCoreName(kw);

        Map<Long, CityPoiHeatMapper.ScenicAnchorRow> dedup = new LinkedHashMap<>();
        for (CityPoiHeatMapper.ScenicAnchorRow r : cityPoiHeatMapper.findRouteAnchorCandidatesByKeyword(kw, 20)) {
            if (r.getPoiId() != null) {
                dedup.putIfAbsent(r.getPoiId(), r);
            }
        }
        if (!kwCore.isEmpty() && !kwCore.equals(kw) && kwCore.length() >= 2) {
            for (CityPoiHeatMapper.ScenicAnchorRow r : cityPoiHeatMapper.findRouteAnchorCandidatesByKeyword(kwCore, 20)) {
                if (r.getPoiId() != null) {
                    dedup.putIfAbsent(r.getPoiId(), r);
                }
            }
        }
        if (dedup.isEmpty()) {
            return Optional.empty();
        }

        Map<String, String> provinceByCity = buildProvinceLookup();
        String normHint = PlaceNameMatcher.stripAdminSuffix(contextCityHint);

        List<ScoredAnchor> strict = new ArrayList<>();
        for (CityPoiHeatMapper.ScenicAnchorRow row : dedup.values()) {
            String city = row.getCityName() != null ? row.getCityName().trim() : "";
            String prov = provinceByCity.getOrDefault(city, "");
            MatchResult mr = PlaceNameMatcher.match(kw, row.getTitle(), row.getAnchorName(), city, prov);
            if (mr.isStrictMatch()) {
                strict.add(new ScoredAnchor(row, mr, prov));
            }
        }
        if (strict.isEmpty()) {
            return Optional.empty();
        }

        strict.sort(Comparator
                .comparingInt((ScoredAnchor s) -> contextBoost(s.row().getCityName(), s.province(), normHint)).reversed()
                .thenComparing(Comparator.comparingInt((ScoredAnchor s) -> s.match().score()).reversed())
                .thenComparing(Comparator.comparingDouble(ScoredAnchor::baseScore).reversed()));
        return Optional.of(strict.get(0).row());
    }

    /**
     * Resolves owning city name strictly from a POI keyword (replaces raw {@code findCityNameByPoiKeyword}).
     * Never polluted by {@code summary LIKE} or substring collisions ("南华山" != "华山").
     */
    public Optional<String> findStrictCityNameByPoi(String keyword, String contextCityHint) {
        PoiResolution res = matchPois(keyword, 5, MatchMode.STRICT_ENTITY, contextCityHint);
        return res.best()
                .map(s -> s.row().getCityName())
                .filter(c -> c != null && !c.isBlank());
    }

    /**
     * Unified POI search & resolution entrypoint across STRICT_ENTITY / USER_SEARCH / ADMIN_SEARCH.
     */
    public PoiResolution matchPois(String keyword, int limit, MatchMode mode, String contextCityHint) {
        String kw = PlaceNameMatcher.normalize(keyword);
        int safeLimit = Math.max(1, Math.min(limit, 50));
        if (kw.length() < 2) {
            return new PoiResolution(List.of(), false, List.of());
        }

        String kwCore = PlaceNameMatcher.extractCoreName(kw);
        int recallLimit = Math.max(safeLimit * 4, 24);

        Map<Long, CityPoiHeatMapper.PoiSearchRow> candidates = new LinkedHashMap<>();
        for (CityPoiHeatMapper.PoiSearchRow r : cityPoiHeatMapper.findPoiCandidatesByTitleOrAnchor(kw, recallLimit)) {
            if (r.getPoiId() != null) {
                candidates.putIfAbsent(r.getPoiId(), r);
            }
        }
        if (!kwCore.isEmpty() && !kwCore.equals(kw) && kwCore.length() >= 2) {
            for (CityPoiHeatMapper.PoiSearchRow r : cityPoiHeatMapper.findPoiCandidatesByTitleOrAnchor(kwCore, recallLimit)) {
                if (r.getPoiId() != null) {
                    candidates.putIfAbsent(r.getPoiId(), r);
                }
            }
        }

        // Only allow summary fallback in USER_SEARCH / ADMIN_SEARCH when title/anchor recall found nothing
        // (e.g., topical queries like "滑雪", "看日出", "非遗体验"). NEVER in STRICT_ENTITY.
        if (candidates.isEmpty() && mode != MatchMode.STRICT_ENTITY) {
            for (CityPoiHeatMapper.PoiSearchRow r : cityPoiHeatMapper.searchEnabledPoisByKeyword(kw, safeLimit)) {
                if (r.getPoiId() != null) {
                    candidates.putIfAbsent(r.getPoiId(), r);
                }
            }
        }
        if (candidates.isEmpty()) {
            return new PoiResolution(List.of(), false, List.of());
        }

        Map<String, String> provinceByCity = buildProvinceLookup();
        String normHint = PlaceNameMatcher.stripAdminSuffix(contextCityHint);

        List<ScoredPoi> strictHits = new ArrayList<>();
        List<ScoredPoi> substringHits = new ArrayList<>();
        List<ScoredPoi> summaryHits = new ArrayList<>();

        for (CityPoiHeatMapper.PoiSearchRow row : candidates.values()) {
            String city = row.getCityName() != null ? row.getCityName().trim() : "";
            String prov = provinceByCity.getOrDefault(city, "");
            MatchResult mr = PlaceNameMatcher.match(kw, row.getTitle(), row.getAnchorName(), city, prov);
            ScoredPoi scored = new ScoredPoi(row, mr, prov);
            if (mr.isStrictMatch()) {
                strictHits.add(scored);
            } else if (mr.isMatch()) {
                substringHits.add(scored);
            } else if (mode != MatchMode.STRICT_ENTITY) {
                summaryHits.add(scored);
            }
        }

        Comparator<ScoredPoi> rankComparator = Comparator
                .comparingInt((ScoredPoi s) -> contextBoost(s.row().getCityName(), s.province(), normHint)).reversed()
                .thenComparing(Comparator.comparingInt((ScoredPoi s) -> s.match().score()).reversed())
                .thenComparing(Comparator.comparing((ScoredPoi s) -> Boolean.TRUE.equals(s.row().getIsRouteAnchor())).reversed())
                .thenComparing(Comparator.comparingDouble(ScoredPoi::baseScore).reversed());

        strictHits.sort(rankComparator);
        substringHits.sort(rankComparator);
        summaryHits.sort(Comparator.comparingDouble(ScoredPoi::baseScore).reversed());

        // Cross-city ambiguity check ONLY among top strict matches when user gave no city hint
        List<ScoredPoi> ambiguousChoices = normHint.isEmpty()
                ? PlaceNameMatcher.detectCrossCityAmbiguity(
                strictHits,
                s -> s.row().getCityName(),
                s -> s.match().score() + s.baseScore() * 0.5,
                6.0)
                : List.of();

        List<ScoredPoi> output = new ArrayList<>();
        if (mode == MatchMode.STRICT_ENTITY) {
            output.addAll(strictHits);
        } else if (mode == MatchMode.USER_SEARCH) {
            output.addAll(strictHits);
            // Suppress noisy substring collisions ("南华山"/"九华山"/"人猿泰山") whenever strict hits exist!
            // Fall back to substring/summary hits ONLY when strictHits is empty (e.g., user typed "长城" or "滑雪").
            if (output.isEmpty()) {
                output.addAll(substringHits);
                output.addAll(summaryHits);
            }
        } else {
            // ADMIN_SEARCH: strict first, then substring, then summary
            output.addAll(strictHits);
            output.addAll(substringHits);
            output.addAll(summaryHits);
        }

        if (output.size() > safeLimit) {
            output = new ArrayList<>(output.subList(0, safeLimit));
        }
        return new PoiResolution(output, !ambiguousChoices.isEmpty(), ambiguousChoices);
    }

    /**
     * Filters and ranks raw JDBC/SQL POI rows (e.g., from {@code UniversalQaQueryEngine.query_pois})
     * using the same unified boundary engine.
     */
    public List<Map<String, Object>> filterQaPoiRows(
            String keyword,
            List<Map<String, Object>> rawRows,
            int limit,
            String contextCityHint
    ) {
        if (rawRows == null || rawRows.isEmpty()) {
            return List.of();
        }
        if (keyword == null || keyword.isBlank()) {
            return rawRows.size() > limit ? rawRows.subList(0, limit) : rawRows;
        }
        String normHint = PlaceNameMatcher.stripAdminSuffix(contextCityHint);
        record ScoredMap(Map<String, Object> row, MatchResult match, double baseScore, int ctxBoost) {}

        List<ScoredMap> strict = new ArrayList<>();
        List<ScoredMap> fallback = new ArrayList<>();
        for (Map<String, Object> row : rawRows) {
            String title = row.get("title") != null ? String.valueOf(row.get("title")) : "";
            String anchor = row.get("anchor_name") != null ? String.valueOf(row.get("anchor_name")) : "";
            String city = row.get("city_name") != null ? String.valueOf(row.get("city_name")) : "";
            String prov = row.get("province") != null ? String.valueOf(row.get("province")) : "";
            double score = row.get("base_score") instanceof Number n ? n.doubleValue() : 0.0;
            MatchResult mr = PlaceNameMatcher.match(keyword, title, anchor, city, prov);
            ScoredMap sm = new ScoredMap(row, mr, score, contextBoost(city, prov, normHint));
            if (mr.isStrictMatch()) {
                strict.add(sm);
            } else {
                fallback.add(sm);
            }
        }
        Comparator<ScoredMap> cmp = Comparator
                .comparingInt(ScoredMap::ctxBoost).reversed()
                .thenComparing(Comparator.comparingInt((ScoredMap s) -> s.match().score()).reversed())
                .thenComparing(Comparator.comparingDouble(ScoredMap::baseScore).reversed());
        strict.sort(cmp);
        fallback.sort(cmp);

        // Prefer strict entity matches exclusively when any exist; fall back only for thematic keywords ("夜景", "博物馆")
        List<ScoredMap> chosen = !strict.isEmpty() ? strict : fallback;
        return chosen.stream().limit(limit).map(ScoredMap::row).toList();
    }

    private Map<String, String> buildProvinceLookup() {
        Map<String, String> map = new HashMap<>();
        for (KbCityProfile c : cityMasterService.listAllEnabled()) {
            if (c.getCityName() != null && !c.getCityName().isBlank()) {
                map.put(c.getCityName().trim(), c.getProvince() != null ? c.getProvince().trim() : "");
            }
        }
        return map;
    }

    private int contextBoost(String cityName, String province, String normHint) {
        if (normHint == null || normHint.isEmpty()) {
            return 0;
        }
        String normCity = PlaceNameMatcher.stripAdminSuffix(cityName);
        String normProv = PlaceNameMatcher.stripAdminSuffix(province);
        if (!normCity.isEmpty() && normCity.equals(normHint)) {
            return 2;
        }
        if (!normProv.isEmpty() && normProv.equals(normHint)) {
            return 1;
        }
        return 0;
    }
}
