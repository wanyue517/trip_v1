package com.qinglv.trip.planning.skill.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbClassicRoute;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.quality.EntityGroundingService;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.CityTagDiscoveryService;
import com.qinglv.trip.planning.service.ClassicRouteService;
import com.qinglv.trip.planning.service.DiscoverySpecService;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Unified 4-layer Recommendation Engine (CITY + SCENIC_ANCHOR dual-level nodes):
 * 1. Dual-level entity & anchor grounding (391 cities + 526 scenic anchors).
 * 2. Spatial ∩ Feature constraint intersection gate (detects contradictions like "山西看大熊猫" without patches).
 * 3. Dual-track recall: DB Classic Route catalog + Grounded AI live composition / geographic quadrant partitioning.
 * 4. Multi-turn refinement state (excluded cities, must-visit anchor fusion, reroll "换一批" seen-combo skipping).
 * 5. Zero silent fallback: if no valid combo matches, explicitly states the reason and actionable next steps.
 */
@Component
@RequiredArgsConstructor
public class RegionRecommendSkill implements AgentSkill {

    private static final List<String> FEATURE_KEYWORDS = List.of(
            "大熊猫", "熊猫", "兵马俑", "滑雪", "看雪", "冰雪", "看海", "海岛", "海边", "沙滩",
            "冲浪", "潜水", "沙漠", "胡杨", "草原", "雪山", "冰川", "温泉", "溶洞", "瀑布",
            "峡谷", "丹霞", "梯田", "古镇", "水乡", "园林", "石窟", "悬塑", "古建", "长城",
            "故宫", "迪士尼", "环球影城", "长隆", "博物馆", "极光", "火山", "茶园"
    );

    private static final List<String> GEO_REGIONS = List.of("西北", "东北", "西南", "华东", "华南", "华北", "华中");

    private final ModelGateway modelGateway;
    private final ObjectMapper objectMapper;
    private final CityMasterService cityMasterService;
    private final CityTagDiscoveryService cityTagDiscoveryService;
    private final ClassicRouteService classicRouteService;
    private final DiscoverySpecService discoverySpecService;
    private final CityPoiHeatMapper cityPoiHeatMapper;
    private final EntityGroundingService entityGroundingService;

    @Override
    public String skillId() {
        return "SKILL_REGION_RECOMMEND";
    }

    @Override
    public String displayName() {
        return "区域/省份双层路线推荐";
    }

    @Override
    public String category() {
        return "DISCOVERY";
    }

    @Override
    public int defaultPriority() {
        return 20;
    }

    @Override
    public String routerDescription() {
        return "用户目的地为省份、大区或模糊地域，或在推荐阶段换一批/排除城市/追加必去点时，基于双层节点实时推荐多组顺路组合。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        String region = context.getDetectedRegion();
        if (region == null || region.isBlank()) {
            region = context.getActiveRecommendRegion();
        }
        if (region == null || region.isBlank()) {
            region = "热门区域";
        }
        int days = context.getMergedIntent().getDays() != null ? context.getMergedIntent().getDays() : 5;
        String origin = context.getMergedIntent().getOrigin() != null
                ? context.getMergedIntent().getOrigin() : context.getCurrentCity();
        String normOrigin = normalizeCity(origin);

        String queryText = context.getLatestUserText() != null && !context.getLatestUserText().isBlank()
                ? context.getLatestUserText() : region;
        List<String> preferredModes = context.getMergedIntent().getPreferredModes() != null
                ? context.getMergedIntent().getPreferredModes() : List.of();
        boolean isSelfDrive = preferredModes.contains("DRIVE")
                || queryText.contains("自驾") || queryText.contains("开车") || region.contains("自驾")
                || (context.getMergedIntent().getForbiddenModes() != null
                && context.getMergedIntent().getForbiddenModes().contains("FLIGHT")
                && context.getMergedIntent().getForbiddenModes().contains("RAIL"));
        boolean isGenericOpenRequest = "热门方向".equals(region) || "热门目的地".equals(region) || "热门区域".equals(region);

        Set<String> excludedCities = collectExcludedCities(context);
        List<String> mustVisitStops = collectGroundedMustVisit(context, normOrigin, excludedCities);
        Set<String> seenSignatures = context.getSeenComboSignatures() != null
                ? context.getSeenComboSignatures() : Set.of();

        // Build top anchor lookup per cityId from DB (526 scenic anchors)
        Map<Long, CityPoiHeatMapper.ScenicAnchorRow> topAnchorByCityId = loadTopAnchorByCityId();

        // 1. Resolve Geographic Candidate Set S_geo
        com.qinglv.trip.planning.service.ChatStreamContext.emitStatus("正在筛选顺路路线…");
        List<KbCityProfile> geoCities = resolveGeoCities(region, queryText);
        List<KbCityProfile> filteredGeoCities = filterCities(geoCities, normOrigin, excludedCities);

        // 1.5. Multi-Table Structured DiscoverySpec Intersection (weather ∩ budget ∩ transit radius ∩ tags ∩ advisories)
        DiscoverySpecService.DiscoverySpec discoverySpec = discoverySpecService.extractSpec(
                queryText, context.getMergedIntent(), normOrigin, days);
        Map<Long, String> cityFactBadges = Map.of();
        List<KbCityProfile> specFilteredPool = null;
        if (discoverySpec.hasCrossTableConstraints()) {
            List<KbCityProfile> basePool = !filteredGeoCities.isEmpty()
                    ? filteredGeoCities
                    : filterCities(cityMasterService.listAllEnabled(), normOrigin, excludedCities);
            DiscoverySpecService.DiscoveryFilterResult filterRes = discoverySpecService.filterAndExplain(discoverySpec, basePool);
            if (filterRes.conflictDetected()) {
                return buildDiscoveryConflictResult(filterRes);
            }
            specFilteredPool = filterRes.matchedCities();
            cityFactBadges = filterRes.cityFactBadges();
        }

        // 2. Spatial ∩ Feature Constraint Intersection Gate (e.g. "山西看大熊猫", "三亚滑雪")
        if (!isGenericOpenRequest && !geoCities.isEmpty() && specFilteredPool == null) {
            Optional<SkillResult> conflictResult = evaluateFeatureConflict(
                    region, queryText, context, geoCities, filteredGeoCities,
                    normOrigin, excludedCities, mustVisitStops, seenSignatures, days, topAnchorByCityId);
            if (conflictResult.isPresent()) {
                return conflictResult.get();
            }
        }

        // 3. Dual-Track Recall: Track A (kb_classic_route) + Track B (Grounded AI / Geographic Quadrant Partitioning)
        List<Map<String, Object>> combos = new ArrayList<>();
        Set<String> localSigs = new LinkedHashSet<>();

        // Track A: Classic Route Catalog (skip if strict cross-table weather/budget/radius constraints are active)
        if (!isGenericOpenRequest && specFilteredPool == null) {
            String modeFilter = isSelfDrive ? "DRIVE" : null;
            List<KbClassicRoute> classicRoutes = classicRouteService.findMatchingRoutes(
                    origin, region + " " + queryText, modeFilter, 6);
            for (KbClassicRoute r : classicRoutes) {
                Map<String, Object> rawCombo = classicRouteService.toRecommendCombo(r, context.getMergedIntent().getDays());
                Optional<Map<String, Object>> sanitized = sanitizeAndFuseCombo(
                        rawCombo, normOrigin, excludedCities, mustVisitStops, days);
                if (sanitized.isPresent()) {
                    String sig = comboSignature(sanitized.get());
                    if (!seenSignatures.contains(sig) && localSigs.add(sig)) {
                        combos.add(sanitized.get());
                        if (combos.size() >= 2) break; // Leave slots for live composed / diverse combos
                    }
                }
            }
        }

        // Track B: Grounded Dual-Level Pool (CITY + SCENIC_ANCHOR)
        List<KbCityProfile> candidatePool = specFilteredPool != null
                ? specFilteredPool
                : buildCandidatePool(region, queryText, filteredGeoCities, normOrigin, excludedCities, days, isSelfDrive, isGenericOpenRequest);

        if (combos.size() < 3 && !candidatePool.isEmpty()) {
            // B1. Grounded AI Live Composition over DB Top-18 Dual-Level Nodes
            List<Map<String, Object>> aiCombos = tryComposeViaGroundedLlm(
                    region, origin, days, queryText, isSelfDrive, candidatePool,
                    topAnchorByCityId, excludedCities, mustVisitStops, seenSignatures);
            for (Map<String, Object> c : aiCombos) {
                Optional<Map<String, Object>> sanitized = sanitizeAndFuseCombo(
                        c, normOrigin, excludedCities, mustVisitStops, days);
                if (sanitized.isPresent()) {
                    String sig = comboSignature(sanitized.get());
                    if (!seenSignatures.contains(sig) && localSigs.add(sig)) {
                        combos.add(sanitized.get());
                        if (combos.size() >= 3) break;
                    }
                }
            }
        }

        if (combos.size() < 3 && !candidatePool.isEmpty()) {
            // B2. Deterministic Spatial-Quadrant Partitioning (North/Central/South/East/West with SCENIC_ANCHOR upgrade)
            List<Map<String, Object>> spatialCombos = buildSpatialPartitionCombos(
                    region, candidatePool, topAnchorByCityId, days, isSelfDrive, normOrigin);
            for (Map<String, Object> c : spatialCombos) {
                Optional<Map<String, Object>> sanitized = sanitizeAndFuseCombo(
                        c, normOrigin, excludedCities, mustVisitStops, days);
                if (sanitized.isPresent()) {
                    String sig = comboSignature(sanitized.get());
                    if (!seenSignatures.contains(sig) && localSigs.add(sig)) {
                        combos.add(sanitized.get());
                        if (combos.size() >= 3) break;
                    }
                }
            }
        }

        // 4. Zero Silent Fallback! If no valid combo exists, explicitly state WHY and provide actionable alternatives.
        if (combos.isEmpty()) {
            return buildHonestEmptyResult(region, origin, days, isSelfDrive, excludedCities, mustVisitStops, !seenSignatures.isEmpty());
        }

        // Enrich combo reasons with real DB weather/cost/transit badges when DiscoverySpec filtered them
        if (!cityFactBadges.isEmpty()) {
            enrichCombosWithFactBadges(combos, candidatePool, cityFactBadges);
        }

        String text = specFilteredPool != null
                ? buildSpecResponseText(discoverySpec, combos.size())
                : buildResponseText(region, origin, days, isSelfDrive, isGenericOpenRequest,
                        combos.size(), excludedCities, mustVisitStops, context.isRecommendRefinementRequested());

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("region", region);
        payload.put("days", days);
        if (normOrigin != null && !normOrigin.isBlank()) {
            payload.put("origin", normOrigin);
        }
        payload.put("combos", combos);

        List<AgentBlock> blocks = new ArrayList<>();
        blocks.add(AgentBlock.builder()
                .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                .blockType("TEXT")
                .payload(Map.of("text", text))
                .build());
        blocks.add(AgentBlock.builder()
                .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                .blockType("REGION_RECOMMEND_LIST")
                .payload(payload)
                .build());
        blocks.add(AgentBlock.builder()
                .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                .blockType("FOLLOWUP_SUGGESTIONS")
                .payload(Map.of("suggestions", List.of(
                        Map.of("label", "换一批路线", "prompt", "这几条不太喜欢，帮我换一批其他路线"),
                        Map.of("label", "只看自驾环线", "prompt", region + "改成自驾环线推荐几条")
                )))
                .build());
        return SkillResult.builder().blocks(blocks).summaryText(text).build();
    }

    /**
     * Layer 2: Spatial ∩ Feature Constraint Intersection Gate.
     * Detects contradictions (e.g. "去山西看大熊猫", "去三亚滑雪") strictly via DB facts, zero hardcoded rules.
     */
    private Optional<SkillResult> evaluateFeatureConflict(
            String region,
            String queryText,
            SkillContext context,
            List<KbCityProfile> rawGeoCities,
            List<KbCityProfile> filteredGeoCities,
            String normOrigin,
            Set<String> excludedCities,
            List<String> mustVisitStops,
            Set<String> seenSignatures,
            int days,
            Map<Long, CityPoiHeatMapper.ScenicAnchorRow> topAnchorByCityId) {

        List<String> requestedFeatures = extractRequestedFeatures(queryText, context);
        if (requestedFeatures.isEmpty()) {
            return Optional.empty();
        }
        Set<String> geoCityNames = rawGeoCities.stream()
                .map(KbCityProfile::getCityName)
                .collect(Collectors.toSet());

        for (String feature : requestedFeatures) {
            // Query DB POIs (9,388) + DB Tag Discovery for cities genuinely possessing this feature
            List<CityPoiHeatMapper.PoiSearchRow> poiHits = cityPoiHeatMapper.searchEnabledPoisByKeyword(feature, 40);
            var tagHits = cityTagDiscoveryService.discoverCities(feature, 30);

            LinkedHashSet<String> featureCityNames = new LinkedHashSet<>();
            for (CityPoiHeatMapper.PoiSearchRow row : poiHits) {
                if (row.getCityName() != null && !row.getCityName().isBlank()) {
                    featureCityNames.add(row.getCityName().trim());
                }
            }
            if (tagHits.hasMatches()) {
                for (KbCityProfile c : tagHits.rankedCities()) {
                    featureCityNames.add(c.getCityName());
                }
            }

            if (featureCityNames.isEmpty()) {
                continue; // Feature not indexed in DB, don't false-positive
            }

            boolean hasIntersection = featureCityNames.stream().anyMatch(geoCityNames::contains);
            if (!hasIntersection) {
                // Conflict confirmed by DB set intersection! Build transparent dual-track recommendations.
                List<Map<String, Object>> dualCombos = new ArrayList<>();

                // Track 1: Keep Geo (region) -> up to 2 combos
                List<Map<String, Object>> geoCombos = buildSpatialPartitionCombos(
                        region, filteredGeoCities, topAnchorByCityId, days, false, normOrigin);
                for (Map<String, Object> c : geoCombos) {
                    Optional<Map<String, Object>> sanitized = sanitizeAndFuseCombo(
                            c, normOrigin, excludedCities, mustVisitStops, days);
                    if (sanitized.isPresent()) {
                        sanitized.get().put("tag", "保留" + region + "方向");
                        dualCombos.add(sanitized.get());
                        if (dualCombos.size() >= 2) break;
                    }
                }

                // Track 2: Keep Feature -> top matching cities from DB
                List<KbCityProfile> featureProfiles = new ArrayList<>();
                for (String cn : featureCityNames) {
                    if (cn.equals(normOrigin) || excludedCities.contains(cn)) continue;
                    cityMasterService.findByName(cn).ifPresent(featureProfiles::add);
                    if (featureProfiles.size() >= 8) break;
                }
                List<Map<String, Object>> featCombos = buildSpatialPartitionCombos(
                        feature + "精选", featureProfiles, topAnchorByCityId, days, false, normOrigin);
                int addedFeat = 0;
                for (Map<String, Object> c : featCombos) {
                    Optional<Map<String, Object>> sanitized = sanitizeAndFuseCombo(
                            c, normOrigin, excludedCities, List.of(), days);
                    if (sanitized.isPresent()) {
                        sanitized.get().put("tag", "满足「" + feature + "」偏好");
                        dualCombos.add(sanitized.get());
                        addedFeat++;
                        if (addedFeat >= 2) break;
                    }
                }

                String matchedCitiesPreview = featureProfiles.stream()
                        .limit(3)
                        .map(KbCityProfile::getCityName)
                        .collect(Collectors.joining("、"));
                String explanation = String.format(
                        "%s目前没有「%s」相关核心景区，这两个条件无法在同一条线路里同时满足。如果坚持去%s，推荐改走当地经典人文/自然线；如果更想体验「%s」，推荐去%s：",
                        region, feature, region, feature,
                        matchedCitiesPreview.isEmpty() ? "其他匹配城市" : matchedCitiesPreview);

                List<AgentBlock> blocks = new ArrayList<>();
                blocks.add(AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("TEXT")
                        .payload(Map.of("text", explanation))
                        .build());
                if (!dualCombos.isEmpty()) {
                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("region", region);
                    payload.put("days", days);
                    if (normOrigin != null && !normOrigin.isBlank()) {
                        payload.put("origin", normOrigin);
                    }
                    payload.put("combos", dualCombos);
                    blocks.add(AgentBlock.builder()
                            .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                            .blockType("REGION_RECOMMEND_LIST")
                            .payload(payload)
                            .build());
                }
                return Optional.of(SkillResult.builder().blocks(blocks).summaryText(explanation).build());
            }
        }
        return Optional.empty();
    }

    private List<String> extractRequestedFeatures(String queryText, SkillContext context) {
        LinkedHashSet<String> features = new LinkedHashSet<>();
        if (queryText != null) {
            for (String kw : FEATURE_KEYWORDS) {
                if (queryText.contains(kw)) {
                    features.add("熊猫".equals(kw) ? "大熊猫" : kw);
                }
            }
        }
        if (context.getMergedIntent() != null && context.getMergedIntent().getInterests() != null) {
            for (String interest : context.getMergedIntent().getInterests()) {
                if (interest != null && FEATURE_KEYWORDS.contains(interest.trim())) {
                    features.add("熊猫".equals(interest.trim()) ? "大熊猫" : interest.trim());
                }
            }
        }
        return new ArrayList<>(features);
    }

    private List<KbCityProfile> resolveGeoCities(String region, String queryText) {
        List<KbCityProfile> byProv = cityMasterService.findEnabledByProvince(region);
        if (!byProv.isEmpty()) {
            return byProv;
        }
        String matchedGeoRegion = GEO_REGIONS.stream()
                .filter(r -> region.contains(r) || queryText.contains(r))
                .findFirst()
                .orElse(null);
        if (matchedGeoRegion != null) {
            return cityMasterService.listAllEnabled().stream()
                    .filter(c -> matchedGeoRegion.equals(c.getRegion()))
                    .sorted(Comparator.comparingInt((KbCityProfile c) ->
                            c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                    .toList();
        }
        return List.of();
    }

    private List<KbCityProfile> buildCandidatePool(
            String region,
            String queryText,
            List<KbCityProfile> filteredGeoCities,
            String normOrigin,
            Set<String> excludedCities,
            int days,
            boolean isSelfDrive,
            boolean isGenericOpenRequest) {

        if (!filteredGeoCities.isEmpty()) {
            if (isSelfDrive && normOrigin != null && !normOrigin.isBlank()) {
                Optional<KbCityProfile> originOpt = cityMasterService.findByName(normOrigin);
                if (originOpt.isPresent() && originOpt.get().getLatitude() != null) {
                    double maxKm = days <= 2 ? 420.0 : (days <= 4 ? 750.0 : 1400.0);
                    List<KbCityProfile> withinRadius = filteredGeoCities.stream()
                            .filter(c -> c.getLatitude() != null && c.getLongitude() != null)
                            .filter(c -> haversineKm(originOpt.get().getLatitude(), originOpt.get().getLongitude(),
                                    c.getLatitude(), c.getLongitude()) <= maxKm)
                            .toList();
                    if (!withinRadius.isEmpty()) {
                        return withinRadius;
                    }
                }
            }
            return filteredGeoCities;
        }

        // Self-drive / nearby radius from origin
        if (normOrigin != null && !normOrigin.isBlank() && (isSelfDrive || region.contains("周边") || region.contains("附近"))) {
            Optional<KbCityProfile> originOpt = cityMasterService.findByName(normOrigin);
            if (originOpt.isPresent() && originOpt.get().getLatitude() != null && originOpt.get().getLongitude() != null) {
                double maxKm = isSelfDrive
                        ? (days <= 2 ? 360.0 : (days <= 4 ? 650.0 : 1100.0))
                        : (days <= 2 ? 480.0 : 900.0);
                var tagDiscovery = cityTagDiscoveryService.discoverCities(queryText, 40);
                Set<String> tagPreferred = tagDiscovery.hasMatches()
                        ? tagDiscovery.rankedCities().stream().map(KbCityProfile::getCityName).collect(Collectors.toSet())
                        : Set.of();
                return cityMasterService.listAllEnabled().stream()
                        .filter(c -> c.getLatitude() != null && c.getLongitude() != null)
                        .filter(c -> !c.getCityName().equals(normOrigin) && !excludedCities.contains(c.getCityName()))
                        .filter(c -> {
                            double km = haversineKm(originOpt.get().getLatitude(), originOpt.get().getLongitude(),
                                    c.getLatitude(), c.getLongitude());
                            return km >= 80.0 && km <= maxKm;
                        })
                        .sorted((a, b) -> {
                            int sa = (a.getPopularScore() != null ? a.getPopularScore() : 70) + (tagPreferred.contains(a.getCityName()) ? 18 : 0);
                            int sb = (b.getPopularScore() != null ? b.getPopularScore() : 70) + (tagPreferred.contains(b.getCityName()) ? 18 : 0);
                            return Integer.compare(sb, sa);
                        })
                        .limit(24)
                        .toList();
            }
        }

        // Tag-based discovery
        var tagDiscovery = cityTagDiscoveryService.discoverCities(queryText, 24);
        if (tagDiscovery.hasMatches()) {
            return filterCities(tagDiscovery.rankedCities(), normOrigin, excludedCities);
        }

        // Generic open request ("推荐热门路线") -> top popular enabled cities from DB
        if (isGenericOpenRequest) {
            return filterCities(cityMasterService.listAllEnabled().stream()
                    .sorted(Comparator.comparingInt((KbCityProfile c) ->
                            c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                    .limit(24)
                    .toList(), normOrigin, excludedCities);
        }

        return List.of();
    }

    /**
     * Track B1: Grounded AI Live Composition strictly bounded to verified DB CITY + SCENIC_ANCHOR pool.
     */
    private List<Map<String, Object>> tryComposeViaGroundedLlm(
            String region,
            String origin,
            int days,
            String userText,
            boolean isSelfDrive,
            List<KbCityProfile> candidatePool,
            Map<Long, CityPoiHeatMapper.ScenicAnchorRow> topAnchorByCityId,
            Set<String> excludedCities,
            List<String> mustVisitStops,
            Set<String> seenSignatures) {

        if (!modelGateway.isLiveConfigured() || candidatePool.isEmpty()) {
            return List.of();
        }
        List<String> verifiedNodes = new ArrayList<>();
        for (KbCityProfile c : candidatePool.stream().limit(16).toList()) {
            String nodeDesc = c.getCityName();
            CityPoiHeatMapper.ScenicAnchorRow anchor = topAnchorByCityId.get(c.getId());
            if (anchor != null && shouldPromoteAnchor(c, anchor)) {
                String aLabel = formatAnchorLabel(anchor.getAnchorName(), c.getCityName());
                nodeDesc = aLabel + " / " + c.getCityName();
            }
            verifiedNodes.add(nodeDesc);
        }
        String sys = "你是中国旅行路线策划师。请仅从给定的已核实节点清单（城市或景区锚点）中，为用户实时组合 3 条地理顺路、主题有差异的路线方向。\n"
                + "严格返回 JSON 对象：{\"combos\":[{\"id\":\"ai1\",\"title\":\"4-10字标题\",\"tag\":\"4字标签\",\"cities\":[\"节点1\",\"节点2\"],\"days\":5,\"reason\":\"15字内亮点\"}]}\n"
                + "强制规则：\n"
                + "1) cities 中的每个节点必须严格来自已核实清单或必去列表，禁止编造；\n"
                + "2) 绝对不能包含排除列表中的城市，也不能包含出发地；\n"
                + "3) 若必去列表非空，每条组合都必须包含必去节点（且不要同时列出该锚点和它的所属地级市）；\n"
                + "4) 尽量避免与已展示过的组合重复；\n"
                + "5) 节点数按天数控制：<=2天选1-2个，3-4天选2-3个，>=5天选3-4个，且按地理顺路排序。";
        String usr = String.format(
                "区域/方向：%s\n出发地：%s\n天数：%d\n是否自驾：%s\n用户原话：%s\n必去节点：%s\n排除城市：%s\n已看过组合（请避开）：%s\n已核实候选节点：%s",
                region,
                origin == null ? "未指定" : origin,
                days,
                isSelfDrive ? "是" : "否",
                userText,
                mustVisitStops.isEmpty() ? "无" : String.join("、", mustVisitStops),
                excludedCities.isEmpty() ? "无" : String.join("、", excludedCities),
                seenSignatures.isEmpty() ? "无" : String.join(" ; ", seenSignatures),
                String.join("；", verifiedNodes));

        Optional<String> raw = modelGateway.generateJson(sys, usr);
        if (raw.isEmpty()) {
            return List.of();
        }
        try {
            JsonNode arr = objectMapper.readTree(raw.get()).path("combos");
            if (!arr.isArray() || arr.isEmpty()) {
                return List.of();
            }
            List<Map<String, Object>> out = new ArrayList<>();
            int i = 1;
            for (JsonNode n : arr) {
                List<String> groundedStops = new ArrayList<>();
                for (JsonNode c : n.path("cities")) {
                    String tok = c.asText("").trim();
                    if (tok.isBlank()) continue;
                    entityGroundingService.groundStop(tok).ifPresent(gs -> groundedStops.add(gs.displayName()));
                }
                if (groundedStops.isEmpty()) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", n.path("id").asText("ai_" + i++));
                item.put("title", n.path("title").asText(String.join(" · ", groundedStops)));
                item.put("tag", n.path("tag").asText("实时编排"));
                item.put("cities", groundedStops);
                item.put("days", n.path("days").asInt(days));
                item.put("reason", n.path("reason").asText(String.join("、", groundedStops) + "顺路串联"));
                out.add(item);
            }
            return out;
        } catch (Exception ex) {
            return List.of();
        }
    }

    /**
     * Track B2: Deterministic Geographic Quadrant / Cluster Partitioning with SCENIC_ANCHOR upgrade.
     * Replaces the old naive subList(0,3) / subList(1,4) slicing so single-province & multi-province
     * requests yield genuinely distinct, non-overlapping regional directions (e.g. 晋北 / 晋中 / 晋南 / 晋东南).
     */
    private List<Map<String, Object>> buildSpatialPartitionCombos(
            String region,
            List<KbCityProfile> pool,
            Map<Long, CityPoiHeatMapper.ScenicAnchorRow> topAnchorByCityId,
            int days,
            boolean isSelfDrive,
            String normOrigin) {

        if (pool == null || pool.isEmpty()) {
            return List.of();
        }
        int maxPerCombo = days <= 2 ? 2 : (days <= 4 ? 3 : 3);

        // First cluster by 650km radius (separates distinct provinces / far regions)
        List<List<KbCityProfile>> clusters = new ArrayList<>();
        for (KbCityProfile city : pool) {
            List<KbCityProfile> matched = null;
            double bestDist = Double.MAX_VALUE;
            for (List<KbCityProfile> cluster : clusters) {
                KbCityProfile head = cluster.get(0);
                double d = haversineKm(head.getLatitude(), head.getLongitude(), city.getLatitude(), city.getLongitude());
                if (d <= 650.0 && d < bestDist) {
                    bestDist = d;
                    matched = cluster;
                }
            }
            if (matched != null) {
                matched.add(city);
            } else {
                List<KbCityProfile> fresh = new ArrayList<>();
                fresh.add(city);
                clusters.add(fresh);
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        int idx = 1;

        if (clusters.size() >= 2) {
            String[] tags = {"人气首选", "精选秘境", "顺路慢游", "深度探索"};
            for (List<KbCityProfile> cluster : clusters) {
                List<KbCityProfile> picked = cluster.subList(0, Math.min(maxPerCombo, cluster.size()));
                List<String> stops = orderGeographicallyAndPromoteAnchors(picked, topAnchorByCityId, normOrigin);
                String areaLabel = resolveClusterAreaLabel(picked, region);
                out.add(buildComboMap("sp_" + idx, areaLabel + " · " + String.join("·", shortNames(stops, 2)),
                        tags[Math.min(idx - 1, tags.length - 1)], stops, days, isSelfDrive));
                idx++;
            }
            return out;
        }

        // Single geographic cluster (e.g. 山西 11 cities): partition by latitude/longitude into North, South, East/West & Popular!
        List<KbCityProfile> single = new ArrayList<>(clusters.get(0));
        List<KbCityProfile> withCoords = single.stream()
                .filter(c -> c.getLatitude() != null && c.getLongitude() != null)
                .toList();
        if (withCoords.size() <= 2) {
            List<String> stops = orderGeographicallyAndPromoteAnchors(single, topAnchorByCityId, normOrigin);
            out.add(buildComboMap("sp_1", region + "精选线", "人气首选", stops, days, isSelfDrive));
            return out;
        }

        // Partition 1: Top popular core (anchor-upgraded)
        List<KbCityProfile> topPop = single.subList(0, Math.min(maxPerCombo, single.size()));
        List<String> topStops = orderGeographicallyAndPromoteAnchors(topPop, topAnchorByCityId, normOrigin);
        out.add(buildComboMap("sp_1", region + "精华全景线", "人气首选", topStops, days, isSelfDrive));

        // Partition 2: Northern belt (sorted by latitude DESC, then popularity)
        List<KbCityProfile> byLatDesc = new ArrayList<>(withCoords);
        byLatDesc.sort(Comparator.comparingDouble(KbCityProfile::getLatitude).reversed());
        List<KbCityProfile> northSlice = byLatDesc.subList(0, Math.min(Math.max(maxPerCombo + 1, 4), byLatDesc.size())).stream()
                .sorted(Comparator.comparingInt((KbCityProfile c) -> c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                .limit(maxPerCombo)
                .toList();
        List<String> northStops = orderGeographicallyAndPromoteAnchors(northSlice, topAnchorByCityId, normOrigin);
        out.add(buildComboMap("sp_2", region + "北线风光", "北线顺游", northStops, days, isSelfDrive));

        // Partition 3: Southern belt (sorted by latitude ASC, then popularity)
        List<KbCityProfile> byLatAsc = new ArrayList<>(withCoords);
        byLatAsc.sort(Comparator.comparingDouble(KbCityProfile::getLatitude));
        List<KbCityProfile> southSlice = byLatAsc.subList(0, Math.min(Math.max(maxPerCombo + 1, 4), byLatAsc.size())).stream()
                .sorted(Comparator.comparingInt((KbCityProfile c) -> c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                .limit(maxPerCombo)
                .toList();
        List<String> southStops = orderGeographicallyAndPromoteAnchors(southSlice, topAnchorByCityId, normOrigin);
        out.add(buildComboMap("sp_3", region + "南线秘境", "南线慢游", southStops, days, isSelfDrive));

        // Partition 4: Secondary / off-the-beaten-path slice (for "换一批" rerolls!)
        if (single.size() >= 5) {
            List<KbCityProfile> altSlice = single.subList(2, Math.min(2 + maxPerCombo, single.size()));
            List<String> altStops = orderGeographicallyAndPromoteAnchors(altSlice, topAnchorByCityId, normOrigin);
            out.add(buildComboMap("sp_4", region + "小众深度线", "错峰小众", altStops, days, isSelfDrive));
        }

        // Partition 5: Eastern/Western flank (extra pool for multi-round rerolls)
        if (withCoords.size() >= 6) {
            List<KbCityProfile> byLngDesc = new ArrayList<>(withCoords);
            byLngDesc.sort(Comparator.comparingDouble(KbCityProfile::getLongitude).reversed());
            List<KbCityProfile> eastSlice = byLngDesc.subList(0, Math.min(maxPerCombo + 1, byLngDesc.size())).stream()
                    .sorted(Comparator.comparingInt((KbCityProfile c) -> c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                    .limit(maxPerCombo)
                    .toList();
            List<String> eastStops = orderGeographicallyAndPromoteAnchors(eastSlice, topAnchorByCityId, normOrigin);
            out.add(buildComboMap("sp_5", region + "东翼环游", "深度探索", eastStops, days, isSelfDrive));
        }

        return out;
    }

    private List<String> orderGeographicallyAndPromoteAnchors(
            List<KbCityProfile> cities,
            Map<Long, CityPoiHeatMapper.ScenicAnchorRow> topAnchorByCityId,
            String normOrigin) {

        List<KbCityProfile> ordered = new ArrayList<>(cities);
        if (ordered.size() >= 2) {
            Optional<KbCityProfile> originOpt = normOrigin != null ? cityMasterService.findByName(normOrigin) : Optional.empty();
            if (originOpt.isPresent() && originOpt.get().getLatitude() != null) {
                double oLat = originOpt.get().getLatitude();
                double oLng = originOpt.get().getLongitude();
                ordered.sort(Comparator.comparingDouble(c -> haversineKm(oLat, oLng, c.getLatitude(), c.getLongitude())));
            } else {
                ordered.sort(Comparator.comparingDouble(c -> c.getLatitude() != null ? -c.getLatitude() : 0.0));
            }
        }
        List<String> labels = new ArrayList<>();
        for (KbCityProfile c : ordered) {
            CityPoiHeatMapper.ScenicAnchorRow anchor = topAnchorByCityId.get(c.getId());
            if (anchor != null && shouldPromoteAnchor(c, anchor)) {
                labels.add(formatAnchorLabel(anchor.getAnchorName(), c.getCityName()));
            } else {
                labels.add(c.getCityName());
            }
        }
        return labels;
    }

    private boolean shouldPromoteAnchor(KbCityProfile city, CityPoiHeatMapper.ScenicAnchorRow anchor) {
        if (anchor == null || anchor.getAnchorName() == null || anchor.getAnchorName().isBlank()) {
            return false;
        }
        int cityPop = city.getPopularScore() != null ? city.getPopularScore() : 75;
        double anchorScore = anchor.getBaseScore() != null ? anchor.getBaseScore().doubleValue() : 85.0;
        // Promote anchor when anchor fame exceeds or rivals non-tier1 city (e.g. 小西天(临汾), 平遥古城(晋中), 五台山(忻州), 华山(渭南), 恩施大峡谷)
        return cityPop < 90 && anchorScore >= 90.0;
    }

    private String formatAnchorLabel(String anchorName, String parentCity) {
        String a = anchorName.trim();
        String p = parentCity.trim();
        return a.contains(p) ? a : a + "(" + p + ")";
    }

    /**
     * Filters out origin & excluded cities (both exact city and anchor parentCity),
     * and cleanly fuses mustVisit stops (replacing duplicate parent city, e.g. 小西天(临汾) replaces 临汾).
     */
    private Optional<Map<String, Object>> sanitizeAndFuseCombo(
            Map<String, Object> rawCombo,
            String normOrigin,
            Set<String> excludedCities,
            List<String> mustVisitStops,
            int days) {

        Object rawCitiesObj = rawCombo.get("cities");
        if (!(rawCitiesObj instanceof List<?> rawList) || rawList.isEmpty()) {
            return Optional.empty();
        }
        List<String> kept = new ArrayList<>();
        Set<String> coveredParentCities = new LinkedHashSet<>();

        // First collect parent cities covered by mustVisitStops so we don't duplicate (e.g. 临汾 + 小西天(临汾))
        Set<String> mustVisitParents = new LinkedHashSet<>();
        for (String mv : mustVisitStops) {
            mustVisitParents.add(resolveParentCityName(mv));
        }

        for (Object item : rawList) {
            if (item == null) continue;
            String tok = String.valueOf(item).trim();
            if (tok.isBlank()) continue;
            String parent = resolveParentCityName(tok);
            if (parent.equals(normOrigin) || excludedCities.contains(parent) || excludedCities.contains(tok)) {
                continue;
            }
            if (mustVisitParents.contains(parent) && !mustVisitStops.contains(tok)) {
                // Will be replaced by user's explicit anchor/city in mustVisitStops
                continue;
            }
            if (coveredParentCities.add(parent)) {
                kept.add(tok);
            }
        }

        // Fuse mustVisitStops (preserving order, no duplicate parent cities)
        for (String mv : mustVisitStops) {
            String parent = resolveParentCityName(mv);
            if (parent.equals(normOrigin) || excludedCities.contains(parent)) continue;
            if (!kept.contains(mv)) {
                kept.add(mv);
            }
        }

        if (kept.isEmpty()) {
            return Optional.empty();
        }

        Map<String, Object> copy = new LinkedHashMap<>(rawCombo);
        copy.put("cities", kept);
        if (!copy.containsKey("days") || copy.get("days") == null) {
            copy.put("days", days);
        }
        if (!mustVisitStops.isEmpty()) {
            String title = String.valueOf(copy.getOrDefault("title", ""));
            String mvShort = mustVisitStops.stream().map(this::stripParentSuffix).collect(Collectors.joining("·"));
            if (!title.contains(mvShort)) {
                copy.put("title", title + " · 含" + mvShort);
            }
            copy.put("reason", String.join("、", kept) + "顺路串联");
        }
        return Optional.of(copy);
    }

    private SkillResult buildHonestEmptyResult(
            String region,
            String origin,
            int days,
            boolean isSelfDrive,
            Set<String> excludedCities,
            List<String> mustVisitStops,
            boolean hadSeenCombos) {

        List<String> reasons = new ArrayList<>();
        if (hadSeenCombos) {
            reasons.add("该方向下可顺路串联的不同组合均已展示过");
        }
        if (!excludedCities.isEmpty()) {
            reasons.add("排除了 " + String.join("、", excludedCities));
        }
        if (isSelfDrive && origin != null && !origin.isBlank()) {
            reasons.add("从" + origin + "出发 " + days + " 天自驾车程范围受限");
        }
        String reasonDetail = reasons.isEmpty()
                ? "暂未检索到满足条件的顺路组合"
                : "因为" + String.join("，且", reasons);

        String text = String.format(
                "当前「%s」暂时没有更多合适的推荐方案（%s）。你可以放宽排除城市、增加出行天数，或切换相邻省份/交通方式试试：",
                region, reasonDetail);

        List<Map<String, String>> suggestions = new ArrayList<>();
        if (!excludedCities.isEmpty()) {
            suggestions.add(Map.of("label", "清空排除条件重看", "prompt", "不排除任何城市，重新推荐" + region + "路线"));
        }
        suggestions.add(Map.of("label", "延长天数看看", "prompt", region + "玩" + Math.min(10, days + 2) + "天推荐几条路线"));
        suggestions.add(Map.of("label", "看看周边其他省", "prompt", (origin != null ? "从" + origin + "出发" : "") + "推荐其他热门省份路线"));

        List<AgentBlock> blocks = List.of(
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("TEXT")
                        .payload(Map.of("text", text))
                        .build(),
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("FOLLOWUP_SUGGESTIONS")
                        .payload(Map.of("suggestions", suggestions))
                        .build()
        );
        return SkillResult.builder().blocks(blocks).summaryText(text).build();
    }

    private String buildResponseText(
            String region, String origin, int days, boolean isSelfDrive, boolean isGenericOpenRequest,
            int count, Set<String> excludedCities, List<String> mustVisitStops, boolean isRefinement) {

        List<String> notes = new ArrayList<>();
        if (!mustVisitStops.isEmpty()) {
            notes.add("已包含" + String.join("、", mustVisitStops));
        }
        if (!excludedCities.isEmpty()) {
            notes.add("已避开" + String.join("、", excludedCities));
        }
        String noteStr = notes.isEmpty() ? "" : "（" + String.join("，", notes) + "）";

        if (isGenericOpenRequest) {
            return String.format("为你挑了 %d 组热门方向%s，点选任意一组可进一步编辑城市或直接生成行程：", count, noteStr);
        }
        if (isRefinement) {
            return String.format("已按你的偏好重新为你筛出 %d 组%s新方向%s，点选即可编辑增删站点或直接排路线：", count, region, noteStr);
        }
        if (isSelfDrive && origin != null && !origin.isBlank()) {
            return String.format("从%s出发 %d 天自驾，按合理车程为你整理了 %d 条%s顺路方向%s：", origin, days, count, region, noteStr);
        }
        return String.format("%s为你整理了 %d 组差异化顺路方向%s，可点选编辑站点或直接生成路线：", region, count, noteStr);
    }

    private Map<String, Object> buildComboMap(String id, String title, String tag, List<String> cities, int days, boolean isSelfDrive) {
        Map<String, Object> combo = new LinkedHashMap<>();
        combo.put("id", id);
        combo.put("comboId", id);
        combo.put("title", title);
        combo.put("tag", tag);
        combo.put("cities", cities);
        combo.put("days", days);
        if (isSelfDrive) {
            combo.put("transportMode", "DRIVE");
        }
        combo.put("reason", cities.size() == 1
                ? cities.get(0) + "单点深度慢游，节奏舒适"
                : String.join("、", cities) + "同片区顺路串联，不走回头路");
        return combo;
    }

    private Set<String> collectExcludedCities(SkillContext context) {
        Set<String> out = new LinkedHashSet<>();
        if (context.getMergedIntent() != null && context.getMergedIntent().getExcluded() != null) {
            for (String ex : context.getMergedIntent().getExcluded()) {
                if (ex != null && !ex.isBlank()) {
                    out.add(normalizeCity(ex));
                }
            }
        }
        return out;
    }

    private List<String> collectGroundedMustVisit(SkillContext context, String normOrigin, Set<String> excludedCities) {
        List<String> out = new ArrayList<>();
        if (context.getMergedIntent() == null || context.getMergedIntent().getMustVisit() == null) {
            return out;
        }
        for (String raw : context.getMergedIntent().getMustVisit()) {
            if (raw == null || raw.isBlank()) continue;
            String display = entityGroundingService.groundStop(raw)
                    .map(EntityGroundingService.GroundedStop::displayName)
                    .orElse(raw.trim());
            String parent = resolveParentCityName(display);
            if (!parent.equals(normOrigin) && !excludedCities.contains(parent) && !out.contains(display)) {
                out.add(display);
            }
        }
        return out;
    }

    private Map<Long, CityPoiHeatMapper.ScenicAnchorRow> loadTopAnchorByCityId() {
        Map<Long, CityPoiHeatMapper.ScenicAnchorRow> map = new HashMap<>();
        try {
            for (CityPoiHeatMapper.ScenicAnchorRow row : cityPoiHeatMapper.findAllRouteAnchors()) {
                if (row.getCityId() != null) {
                    map.putIfAbsent(row.getCityId(), row); // Already ordered by base_score DESC
                }
            }
        } catch (Exception ignored) {
        }
        return map;
    }

    private List<KbCityProfile> filterCities(List<KbCityProfile> cities, String normOrigin, Set<String> excludedCities) {
        if (cities == null || cities.isEmpty()) return List.of();
        return cities.stream()
                .filter(c -> !c.getCityName().equals(normOrigin))
                .filter(c -> !excludedCities.contains(c.getCityName()))
                .toList();
    }

    private String resolveParentCityName(String stopToken) {
        if (stopToken == null) return "";
        String t = stopToken.trim();
        int idx = t.indexOf('(');
        if (idx > 0 && t.endsWith(")")) {
            return normalizeCity(t.substring(idx + 1, t.length() - 1));
        }
        return entityGroundingService.groundStop(t)
                .map(EntityGroundingService.GroundedStop::parentCityName)
                .map(this::normalizeCity)
                .orElse(normalizeCity(t));
    }

    private String stripParentSuffix(String stopToken) {
        if (stopToken == null) return "";
        int idx = stopToken.indexOf('(');
        return idx > 0 ? stopToken.substring(0, idx).trim() : stopToken.trim();
    }

    private List<String> shortNames(List<String> stops, int limit) {
        return stops.stream().limit(limit).map(this::stripParentSuffix).toList();
    }

    private String comboSignature(Map<String, Object> combo) {
        Object c = combo.get("cities");
        if (!(c instanceof List<?> list)) return "";
        return list.stream()
                .filter(java.util.Objects::nonNull)
                .map(Object::toString)
                .map(String::trim)
                .filter(s -> !s.isBlank())
                .sorted()
                .collect(Collectors.joining("|"));
    }

    private String normalizeCity(String s) {
        if (s == null) return null;
        String t = s.trim();
        return t.endsWith("市") && t.length() > 2 ? t.substring(0, t.length() - 1) : t;
    }

    private String resolveClusterAreaLabel(List<KbCityProfile> cluster, String fallbackRegion) {
        List<String> provinces = cluster.stream()
                .map(KbCityProfile::getProvince)
                .filter(p -> p != null && !p.isBlank())
                .map(p -> p.replace("省", "").replace("自治区", "").replace("市", ""))
                .distinct()
                .toList();
        if (provinces.isEmpty()) return fallbackRegion;
        if (provinces.size() == 1) return provinces.get(0);
        return String.join("·", provinces.subList(0, Math.min(2, provinces.size())));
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

    private SkillResult buildDiscoveryConflictResult(DiscoverySpecService.DiscoveryFilterResult filterRes) {
        String text = filterRes.conflictReason();
        List<AgentBlock> blocks = new ArrayList<>();
        blocks.add(AgentBlock.builder()
                .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                .blockType("TEXT")
                .payload(Map.of("text", text))
                .build());
        if (filterRes.relaxationSuggestions() != null && !filterRes.relaxationSuggestions().isEmpty()) {
            blocks.add(AgentBlock.builder()
                    .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                    .blockType("FOLLOWUP_SUGGESTIONS")
                    .payload(Map.of("suggestions", filterRes.relaxationSuggestions()))
                    .build());
        }
        return SkillResult.builder().blocks(blocks).summaryText(text).build();
    }

    @SuppressWarnings("unchecked")
    private void enrichCombosWithFactBadges(List<Map<String, Object>> combos,
                                            List<KbCityProfile> pool,
                                            Map<Long, String> cityFactBadges) {
        Map<String, Long> nameToId = new HashMap<>();
        for (KbCityProfile c : pool) {
            if (c.getCityName() != null && c.getId() != null) {
                nameToId.put(c.getCityName(), c.getId());
            }
        }
        for (Map<String, Object> combo : combos) {
            Object citiesObj = combo.get("cities");
            if (!(citiesObj instanceof List<?> cityList)) continue;
            List<String> badgeParts = new ArrayList<>();
            for (Object item : cityList) {
                String stop = String.valueOf(item);
                String parent = extractParentFromStop(stop);
                Long cid = nameToId.get(parent);
                if (cid != null && cityFactBadges.containsKey(cid)) {
                    badgeParts.add(parent + "（" + cityFactBadges.get(cid) + "）");
                    if (badgeParts.size() >= 2) break;
                }
            }
            if (!badgeParts.isEmpty()) {
                String oldReason = combo.get("reason") != null ? String.valueOf(combo.get("reason")) : "";
                String joined = String.join("；", badgeParts);
                combo.put("reason", oldReason.isBlank() ? joined : (joined + " · " + oldReason));
            }
        }
    }

    private String extractParentFromStop(String stop) {
        if (stop == null) return "";
        int lp = stop.indexOf('(');
        int rp = stop.lastIndexOf(')');
        if (lp > 0 && rp > lp) {
            return stop.substring(lp + 1, rp).trim();
        }
        return normalizeCity(stop);
    }

    private String buildSpecResponseText(DiscoverySpecService.DiscoverySpec spec, int count) {
        List<String> labels = spec.activeConstraintLabels();
        String cond = labels.isEmpty() ? "你的条件" : "「" + String.join(" · ", labels) + "」";
        return String.format("已按 %s 从全国城市中为你筛出 %d 条顺路路线方案，点选任一方向即可生成完整交通与日程：", cond, count);
    }
}
