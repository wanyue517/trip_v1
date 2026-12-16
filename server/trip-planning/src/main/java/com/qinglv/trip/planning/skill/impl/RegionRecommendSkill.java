package com.qinglv.trip.planning.skill.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbClassicRoute;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.CityTagDiscoveryService;
import com.qinglv.trip.planning.service.ClassicRouteService;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Handles province/region/ambiguous destinations (e.g. "西安到山西7日游", "川西5天", "江浙沪")
 * by recommending 2-3 curated multi-city route combinations for 1-tap selection instead of asking blindly.
 */
@Component
@RequiredArgsConstructor
public class RegionRecommendSkill implements AgentSkill {

    private final ModelGateway modelGateway;
    private final ObjectMapper objectMapper;
    private final CityMasterService cityMasterService;
    private final CityTagDiscoveryService cityTagDiscoveryService;
    private final ClassicRouteService classicRouteService;

    @Override
    public String skillId() {
        return "SKILL_REGION_RECOMMEND";
    }

    @Override
    public String displayName() {
        return "区域/省份城市组合推荐";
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
        return "用户目的地为省份、大区或模糊地域（如山西、云南、川西、江浙沪、西北环线）而非具体城市时，推荐2-3组经典城市组合供一键点选。";
    }

    @Override
    public SkillResult execute(SkillContext context) {
        String region = context.getDetectedRegion() != null ? context.getDetectedRegion() : "热门区域";
        int days = context.getMergedIntent().getDays() != null ? context.getMergedIntent().getDays() : 5;
        String origin = context.getMergedIntent().getOrigin() != null
                ? context.getMergedIntent().getOrigin() : context.getCurrentCity();

        // DB-First: 1) Province cities; 2) Tag-Graph discovery; 3) Origin reachability radius (self-drive / short trip); 4) Popular curated fallback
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

        List<KbCityProfile> dbCities = cityMasterService.findEnabledByProvince(region);
        if (dbCities.isEmpty()) {
            // Check exact geographic region ("西北", "东北", "西南", "华东", "华南", "华北", "华中") BEFORE broad tags!
            List<String> geoRegions = List.of("西北", "东北", "西南", "华东", "华南", "华北", "华中");
            String matchedGeoRegion = geoRegions.stream()
                    .filter(r -> region.contains(r) || queryText.contains(r))
                    .findFirst()
                    .orElse(null);
            if (matchedGeoRegion != null) {
                dbCities = cityMasterService.listAllEnabled().stream()
                        .filter(c -> matchedGeoRegion.equals(c.getRegion()))
                        .sorted(java.util.Comparator.comparingInt((KbCityProfile c) ->
                                c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                        .toList();
            }
        }
        List<Map<String, Object>> combos = new ArrayList<>();

        // 0. DB-First Classic Route Catalog (kb_classic_route):
        // Guarantees self-drive loops & flagship regional corridors come 100% from DB with grounded CITY + SCENIC_ANCHOR stops!
        if (!isGenericOpenRequest && (isSelfDrive || queryText.contains("环线") || queryText.contains("环岛")
                || region.contains("环线") || region.contains("甘南") || region.contains("川西")
                || region.contains("青甘") || region.contains("河西") || region.contains("秦岭"))) {
            String modeFilter = isSelfDrive ? "DRIVE" : null;
            List<KbClassicRoute> classicRoutes = classicRouteService.findMatchingRoutes(
                    origin, region + " " + queryText, modeFilter, 4);
            for (KbClassicRoute r : classicRoutes) {
                combos.add(classicRouteService.toRecommendCombo(r, context.getMergedIntent().getDays()));
            }
        }

        if (combos.isEmpty() && !dbCities.isEmpty()) {
            List<KbCityProfile> destCities = filterOutOrigin(dbCities, origin);
            if (isSelfDrive && origin != null && !origin.isBlank()) {
                java.util.Set<String> preferred = destCities.stream().map(KbCityProfile::getCityName).collect(java.util.stream.Collectors.toSet());
                combos = buildReachableCombosFromOrigin(origin, days, true, preferred);
            } else {
                combos = buildCombosFromDbCities(region, destCities, days);
            }
        } else if (combos.isEmpty() && origin != null && !origin.isBlank() && (isSelfDrive || region.contains("周边"))) {
            // Hard-constrain by drivable/reachable radius from origin FIRST, then boost tag-matched cities (e.g. "风景好")!
            var tagDiscovery = cityTagDiscoveryService.discoverCities(queryText, 40);
            java.util.Set<String> tagPreferred = tagDiscovery.hasMatches()
                    ? tagDiscovery.rankedCities().stream().map(KbCityProfile::getCityName).collect(java.util.stream.Collectors.toSet())
                    : java.util.Set.of();
            combos = buildReachableCombosFromOrigin(origin, days, isSelfDrive, tagPreferred);
        } else if (combos.isEmpty()) {
            var tagDiscovery = cityTagDiscoveryService.discoverCities(queryText, 8);
            if (tagDiscovery.hasMatches()) {
                String tagTitle = String.join("·", tagDiscovery.matchedTagNames());
                List<KbCityProfile> destCities = filterOutOrigin(tagDiscovery.rankedCities(), origin);
                combos = buildCombosFromDbCities(tagTitle, destCities, days);
            } else if (origin != null && !origin.isBlank() && days <= 4) {
                combos = buildReachableCombosFromOrigin(origin, days, false, java.util.Set.of());
            } else {
                combos = tryGenerateCombosViaLlm(region, origin, days, context.getLatestUserText());
            }
        }
        if (combos.isEmpty()) {
            combos = defaultCombosForRegion(region, days);
        }

        // Preserve any extra concrete must-visit cities user also mentioned (e.g. "去黑龙江顺带去大连" -> append "大连")
        List<String> extraMustVisit = context.getMergedIntent().getMustVisit() != null
                ? context.getMergedIntent().getMustVisit() : List.of();
        if (!extraMustVisit.isEmpty()) {
            for (Map<String, Object> combo : combos) {
                Object rawCities = combo.get("cities");
                if (rawCities instanceof List<?> list) {
                    java.util.LinkedHashSet<String> mergedCities = new java.util.LinkedHashSet<>();
                    for (Object item : list) {
                        if (item != null) mergedCities.add(String.valueOf(item));
                    }
                    mergedCities.addAll(extraMustVisit);
                    List<String> finalList = new ArrayList<>(mergedCities);
                    combo.put("cities", finalList);
                    combo.put("title", combo.get("title") + " + " + String.join("·", extraMustVisit));
                    combo.put("reason", String.join("、", finalList) + "顺路串联");
                }
            }
        }

        String extraNote = extraMustVisit.isEmpty() ? "" : "（已一并串联" + String.join("、", extraMustVisit) + "）";
        String text;
        if (isGenericOpenRequest) {
            text = "这次出行你有没有大概意向的方向、城市或主题（比如看海、古建、美食、自驾）？可以先告诉我，也可以直接参考下面几个热门路线：";
        } else if (isSelfDrive && origin != null && !origin.isBlank()) {
            text = String.format("从%s出发 %d 天自驾，按合理车程为你筛出了 %d 条顺路方向%s，也可以直接告诉我你更想往哪个省/方向开：",
                    origin, days, combos.size(), extraNote);
        } else {
            text = String.format("%s玩法很丰富%s，为你整理了 %d 组顺路城市组合，点选一组即可直接排路线：",
                    region, extraNote, combos.size());
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("region", region);
        payload.put("days", days);
        payload.put("combos", combos);

        List<AgentBlock> blocks = List.of(
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("TEXT")
                        .payload(Map.of("text", text))
                        .build(),
                AgentBlock.builder()
                        .blockId("blk_" + UUID.randomUUID().toString().substring(0, 8))
                        .blockType("REGION_RECOMMEND_LIST")
                        .payload(payload)
                        .build()
        );
        return SkillResult.builder().blocks(blocks).summaryText(text).build();
    }

    /**
     * Constrained Reachability Discovery over kb_city_profile:
     * Uses real Haversine distance from origin so "西安出发4天自驾" only surfaces realistic driving-radius combos.
     */
    private List<Map<String, Object>> buildReachableCombosFromOrigin(String originName, int days, boolean isSelfDrive,
                                                                     java.util.Set<String> preferredCityNames) {
        Optional<KbCityProfile> originOpt = cityMasterService.findByName(originName);
        if (originOpt.isEmpty() || originOpt.get().getLatitude() == null || originOpt.get().getLongitude() == null) {
            return List.of();
        }
        KbCityProfile origin = originOpt.get();
        double maxKm = isSelfDrive
                ? (days <= 2 ? 360.0 : (days <= 4 ? 650.0 : 1100.0))
                : (days <= 2 ? 480.0 : 900.0);
        double minKm = 90.0;

        record ReachableCity(KbCityProfile city, double km, boolean tagBoosted) {}
        List<ReachableCity> reachable = new ArrayList<>();
        for (KbCityProfile c : cityMasterService.listAllEnabled()) {
            if (c.getLatitude() == null || c.getLongitude() == null) continue;
            if (c.getCityName().equals(origin.getCityName())) continue;
            double km = haversineKm(origin.getLatitude(), origin.getLongitude(), c.getLatitude(), c.getLongitude());
            if (km >= minKm && km <= maxKm) {
                boolean boosted = preferredCityNames != null && preferredCityNames.contains(c.getCityName());
                reachable.add(new ReachableCity(c, km, boosted));
            }
        }
        if (reachable.isEmpty()) {
            return List.of();
        }
        reachable.sort((a, b) -> {
            int scoreA = (a.city().getPopularScore() != null ? a.city().getPopularScore() : 70) + (a.tagBoosted() ? 18 : 0);
            int scoreB = (b.city().getPopularScore() != null ? b.city().getPopularScore() : 70) + (b.tagBoosted() ? 18 : 0);
            int popDiff = Integer.compare(scoreB, scoreA);
            return popDiff != 0 ? popDiff : Double.compare(a.km(), b.km());
        });

        Map<String, List<ReachableCity>> byProvince = new LinkedHashMap<>();
        for (ReachableCity rc : reachable) {
            String prov = rc.city().getProvince() != null ? rc.city().getProvince() : "周边";
            byProvince.computeIfAbsent(prov, k -> new ArrayList<>()).add(rc);
        }

        List<Map<String, Object>> combos = new ArrayList<>();
        int cityLimit = days <= 2 ? 1 : (days <= 4 ? 2 : 3);
        int idx = 1;
        for (Map.Entry<String, List<ReachableCity>> entry : byProvince.entrySet()) {
            if (combos.size() >= 3) break;
            List<ReachableCity> group = entry.getValue();
            List<String> cities = group.stream()
                    .limit(cityLimit)
                    .map(rc -> rc.city().getCityName())
                    .toList();
            int avgKm = (int) Math.round(group.get(0).km() * 1.18);
            String modeLabel = isSelfDrive ? "自驾" : "周边游";
            Map<String, Object> combo = new LinkedHashMap<>();
            combo.put("id", "reach_" + idx);
            combo.put("comboId", "reach_" + idx++);
            combo.put("title", entry.getKey() + "方向 · " + String.join("·", cities));
            combo.put("cities", cities);
            combo.put("days", days);
            combo.put("tag", isSelfDrive ? ("单程约" + avgKm + "km自驾圈") : ("约" + avgKm + "km可达"));
            combo.put("reason", "从" + originName + "出发" + modeLabel + "顺路可达，" + String.join("、", cities) + "节奏舒适不赶路");
            combos.add(combo);
        }
        return combos;
    }

    private List<Map<String, Object>> buildCombosFromDbCities(String region, List<KbCityProfile> dbCities, int days) {
        if (dbCities == null || dbCities.isEmpty()) {
            return List.of();
        }
        int maxPerCombo = days <= 2 ? 1 : (days <= 4 ? 2 : 3);
        double clusterRadiusKm = 850.0;

        // 1. Greedy geographic spatial clustering: NEVER combine cities > 850km apart into one route!
        List<List<KbCityProfile>> clusters = new ArrayList<>();
        for (KbCityProfile city : dbCities) {
            List<KbCityProfile> matchedCluster = null;
            double bestDist = Double.MAX_VALUE;
            for (List<KbCityProfile> cluster : clusters) {
                KbCityProfile anchor = cluster.get(0);
                double dist = haversineKm(anchor.getLatitude(), anchor.getLongitude(), city.getLatitude(), city.getLongitude());
                if (dist <= clusterRadiusKm && dist < bestDist) {
                    bestDist = dist;
                    matchedCluster = cluster;
                }
            }
            if (matchedCluster != null) {
                matchedCluster.add(city);
            } else {
                List<KbCityProfile> fresh = new ArrayList<>();
                fresh.add(city);
                clusters.add(fresh);
            }
        }

        List<Map<String, Object>> out = new ArrayList<>();
        int idx = 1;

        if (clusters.size() >= 2) {
            // Multiple geographic regions match this tag (e.g., Northeast snow vs Xinjiang snow, Shandong coast vs Fujian coast)
            String[] tags = {"人气首选", "精选秘境", "顺路慢游"};
            for (List<KbCityProfile> cluster : clusters) {
                if (out.size() >= 3) break;
                List<KbCityProfile> picked = cluster.subList(0, Math.min(maxPerCombo, cluster.size()));
                List<String> names = picked.stream().map(KbCityProfile::getCityName).toList();
                String areaLabel = resolveClusterAreaLabel(picked, region);

                Map<String, Object> combo = new LinkedHashMap<>();
                combo.put("id", "db_c" + idx);
                combo.put("title", areaLabel + " · " + region);
                combo.put("tag", tags[Math.min(idx - 1, tags.length - 1)]);
                combo.put("cities", names);
                combo.put("days", days);
                combo.put("reason", names.size() == 1
                        ? names.get(0) + "单城深度体验，免去长途折返"
                        : String.join("、", names) + "同片区顺路串联，不走回头路");
                out.add(combo);
                idx++;
            }
        } else {
            // Single geographic cluster (e.g., single province like 山西 / 云南) -> offer Classic + Alternative slice
            List<KbCityProfile> only = clusters.get(0);
            List<String> allNames = only.stream().map(KbCityProfile::getCityName).toList();

            List<String> top = allNames.subList(0, Math.min(maxPerCombo, allNames.size()));
            Map<String, Object> c1 = new LinkedHashMap<>();
            c1.put("id", "db_c1");
            c1.put("title", region + "热门精选");
            c1.put("tag", "人气首选");
            c1.put("cities", top);
            c1.put("days", days);
            c1.put("reason", String.join("、", top) + "顺路串联，覆盖核心地标");
            out.add(c1);

            if (allNames.size() >= 3) {
                List<String> alt = allNames.subList(1, Math.min(1 + Math.min(3, maxPerCombo), allNames.size()));
                Map<String, Object> c2 = new LinkedHashMap<>();
                c2.put("id", "db_c2");
                c2.put("title", region + "深度慢游");
                c2.put("tag", "错峰顺路");
                c2.put("cities", alt);
                c2.put("days", days);
                c2.put("reason", String.join("、", alt) + "顺路组合，节奏舒缓");
                out.add(c2);
            }
        }
        return out;
    }

    private String resolveClusterAreaLabel(List<KbCityProfile> cluster, String fallbackRegion) {
        List<String> provinces = cluster.stream()
                .map(KbCityProfile::getProvince)
                .filter(p -> p != null && !p.isBlank())
                .map(p -> p.replace("省", "").replace("自治区", "").replace("市", ""))
                .distinct()
                .toList();
        if (provinces.isEmpty()) {
            return fallbackRegion;
        }
        if (provinces.size() == 1) {
            return provinces.get(0);
        }
        return String.join("·", provinces.subList(0, Math.min(2, provinces.size())));
    }

    private double haversineKm(Double lat1, Double lng1, Double lat2, Double lng2) {
        if (lat1 == null || lng1 == null || lat2 == null || lng2 == null) {
            return 0.0;
        }
        double dLat = Math.toRadians(lat2 - lat1);
        double dLng = Math.toRadians(lng2 - lng1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLng / 2) * Math.sin(dLng / 2);
        return 6371.0 * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }

    private List<Map<String, Object>> tryGenerateCombosViaLlm(String region, String origin, int days, String userText) {
        if (!modelGateway.isLiveConfigured()) {
            return List.of();
        }
        List<String> availableDbCities = cityMasterService.listCities(null, null).stream()
                .map(KbCityProfile::getCityName)
                .toList();
        String sys = "Return strict JSON object: {\"combos\":[{\"id\":\"c1\",\"title\":\"组合名\",\"tag\":\"海滨慢游\",\"cities\":[\"青岛\",\"威海\"],\"days\":5,\"reason\":\"一句话亮点\"}]}. "
                + "Provide 2 to 3 realistic Chinese city combinations for the requested province/theme, ordered geographically without backtracking. "
                + "Prefer cities from this verified catalog: " + String.join("、", availableDbCities);
        String usr = String.format("Region: %s, Origin: %s, Days: %d, UserText: %s", region, origin, days, userText);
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
                List<String> cities = new ArrayList<>();
                for (JsonNode c : n.path("cities")) {
                    if (!c.asText().isBlank()) cities.add(c.asText().trim());
                }
                if (cities.isEmpty()) continue;
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("id", n.path("id").asText("c" + i++));
                item.put("title", n.path("title").asText(String.join(" · ", cities)));
                item.put("tag", n.path("tag").asText("经典顺路"));
                item.put("cities", cities);
                item.put("days", n.path("days").asInt(days));
                item.put("reason", n.path("reason").asText("顺路不绕行"));
                out.add(item);
            }
            return out;
        } catch (Exception ex) {
            return List.of();
        }
    }

    private List<Map<String, Object>> defaultCombosForRegion(String region, int days) {
        if (region.contains("沿海") || region.contains("海滨") || region.contains("海")) {
            return List.of(
                    combo("sea1", "胶东山海环线", "海滨首选", List.of("青岛", "威海", "烟台"), days, "红瓦绿树与蔚蓝海岸线，高铁顺路串联"),
                    combo("sea2", "闽南海风慢游", "文艺海岛", List.of("厦门", "泉州"), days, "鼓浪屿海风与世遗古城，美食与海景兼得"),
                    combo("sea3", "北方浪漫看海线", "滨海避暑", List.of("大连", "沈阳"), days, "星海湾跨海大桥与盛京人文轻松衔接")
            );
        }
        if (region.contains("冰雪") || region.contains("看雪")) {
            return List.of(
                    combo("snow1", "冰城雪乡经典线", "冬日首选", List.of("哈尔滨", "牡丹江"), days, "圣索菲亚教堂、冰雪大世界与雪乡一线顺游"),
                    combo("snow2", "东北冰雪山海行", "雪景+海滨", List.of("哈尔滨", "大连"), days, "一次打卡北国冰城与浪漫海滨")
            );
        }
        if (region.contains("古镇") || region.contains("水乡") || region.contains("江浙沪") || region.contains("江南")) {
            return List.of(
                    combo("jz1", "宁苏沪经典顺路", "园林都市", List.of("南京", "苏州", "上海"), days, "高铁30分钟一城，不走回头路"),
                    combo("jz2", "苏杭水乡慢游", "治愈轻松", List.of("苏州", "杭州"), days, "园林与西湖慢节奏度假")
            );
        }
        if (region.contains("古建") || region.contains("人文")) {
            return List.of(
                    combo("hist1", "三晋古建经典线", "古建首选", List.of("太原", "平遥", "大同"), days, "高铁串联晋祠、平遥古城与云冈石窟"),
                    combo("hist2", "盛唐双都人文线", "历史古都", List.of("西安", "洛阳"), days, "兵马俑与龙门石窟，高铁 1.5 小时直达")
            );
        }
        if (region.contains("美食")) {
            return List.of(
                    combo("food1", "巴蜀烟火美食线", "吃货首选", List.of("成都", "重庆"), days, "火锅、茶馆、川菜与山城夜市一次吃遍"),
                    combo("food2", "星城江城嗦粉线", "夜市美食", List.of("长沙", "武汉"), days, "茶颜悦色、小龙虾与汉味过早无缝串联")
            );
        }
        if (region.contains("山水") || region.contains("自然")) {
            return List.of(
                    combo("nat1", "彩云之南洱海线", "自然治愈", List.of("昆明", "大理", "丽江"), days, "苍山洱海与玉龙雪山，动车直达不绕路"),
                    combo("nat2", "桂林阳朔山水线", "山水画卷", List.of("桂林", "长沙"), days, "漓江山水竹筏与悠闲慢节奏")
            );
        }
        if (region.contains("山西")) {
            return List.of(
                    combo("sx1", "晋中晋北古建经典线", "古建首选", List.of("太原", "平遥", "大同"), days, "高铁串联晋祠、平遥古城与云冈石窟"),
                    combo("sx2", "晋南人文慢游线", "人文美食", List.of("运城", "临汾", "平遥"), days, "关帝庙、壶口瀑布与晋商古建一线顺游"),
                    combo("sx3", "五台山祈福+晋中线", "轻松慢游", List.of("太原", "忻州", "平遥"), days, "兼顾自然山景与古城慢生活")
            );
        }
        if (region.contains("云南")) {
            return List.of(
                    combo("yn1", "昆大丽经典环线", "初次必去", List.of("昆明", "大理", "丽江"), days, "动车衔接顺畅，洱海雪山一次打卡"),
                    combo("yn2", "滇西北自然深度线", "风景摄影", List.of("大理", "丽江", "香格里拉"), days, "雪山峡谷与高原草甸深度体验")
            );
        }
        if (region.contains("江浙沪") || region.contains("江南")) {
            return List.of(
                    combo("jz1", "宁苏沪经典顺路", "园林都市", List.of("南京", "苏州", "上海"), days, "高铁30分钟一城，不走回头路"),
                    combo("jz2", "苏杭慢游线", "治愈轻松", List.of("苏州", "杭州"), days, "园林与西湖慢节奏度假")
            );
        }
        return List.of(
                combo("r1", region + "核心双城线", "经典顺路", List.of("成都", "重庆"), days, "交通衔接高效，核心体验集中"),
                combo("r2", region + "轻松慢游线", "轻松节奏", List.of("南京", "苏州"), days, "减少换乘频率，留白更充足")
        );
    }

    private List<KbCityProfile> filterOutOrigin(List<KbCityProfile> cities, String origin) {
        if (cities == null || cities.isEmpty() || origin == null || origin.isBlank()) {
            return cities;
        }
        List<KbCityProfile> filtered = cities.stream()
                .filter(c -> c.getCityName() != null && !c.getCityName().equals(origin))
                .toList();
        return filtered.isEmpty() ? cities : filtered;
    }

    private Map<String, Object> combo(String id, String title, String tag, List<String> cities, int days, String reason) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", id);
        m.put("title", title);
        m.put("tag", tag);
        m.put("cities", cities);
        m.put("days", days);
        m.put("reason", reason);
        return m;
    }
}
