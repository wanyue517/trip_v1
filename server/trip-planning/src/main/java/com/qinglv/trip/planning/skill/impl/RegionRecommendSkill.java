package com.qinglv.trip.planning.skill.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.model.AgentBlock;
import com.qinglv.trip.planning.service.CityMasterService;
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

        // DB-First: query actual cities belonging to this province from kb_city_profile first!
        List<KbCityProfile> dbCities = cityMasterService.findEnabledByProvince(region);
        List<Map<String, Object>> combos = !dbCities.isEmpty()
                ? buildCombosFromDbCities(region, dbCities, days)
                : tryGenerateCombosViaLlm(region, origin, days, context.getLatestUserText());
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
        String text = String.format("%s玩法很丰富%s，为你整理了 %d 组顺路城市组合，点选一组即可直接排路线：",
                region, extraNote, combos.size());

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

    private List<Map<String, Object>> buildCombosFromDbCities(String region, List<KbCityProfile> dbCities, int days) {
        List<String> names = dbCities.stream().map(KbCityProfile::getCityName).toList();
        int count = days <= 3 ? 2 : (days <= 5 ? 3 : Math.min(4, names.size()));
        List<Map<String, Object>> out = new ArrayList<>();

        List<String> top = names.subList(0, Math.min(count, names.size()));
        Map<String, Object> c1 = new LinkedHashMap<>();
        c1.put("id", "db_c1");
        c1.put("title", region + "热门精选");
        c1.put("tag", "人气首选");
        c1.put("cities", top);
        c1.put("days", days);
        c1.put("reason", String.join("、", top) + "串联，覆盖核心地标");
        out.add(c1);

        if (names.size() >= 3) {
            List<String> alt = names.subList(1, Math.min(1 + Math.min(3, count), names.size()));
            Map<String, Object> c2 = new LinkedHashMap<>();
            c2.put("id", "db_c2");
            c2.put("title", region + "深度慢游");
            c2.put("tag", "错峰顺路");
            c2.put("cities", alt);
            c2.put("days", days);
            c2.put("reason", String.join("、", alt) + "顺路组合，节奏舒缓");
            out.add(c2);
        }
        return out;
    }

    private List<Map<String, Object>> tryGenerateCombosViaLlm(String region, String origin, int days, String userText) {
        if (!modelGateway.isLiveConfigured()) {
            return List.of();
        }
        String sys = "Return strict JSON object: {\"combos\":[{\"id\":\"c1\",\"title\":\"组合名\",\"tag\":\"古建经典\",\"cities\":[\"太原\",\"平遥\",\"大同\"],\"days\":7,\"reason\":\"一句话亮点\"}]}. "
                + "Provide 2 to 3 realistic Chinese city combinations for the requested province/region, ordered geographically without backtracking.";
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
