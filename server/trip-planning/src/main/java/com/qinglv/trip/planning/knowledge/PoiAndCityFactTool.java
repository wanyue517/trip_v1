package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.service.CityTagDiscoveryService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only KnowledgeTool querying kb_city_guide_entry for POI ticket prices, opening hours,
 * Monday closure rules, parent city lookup, and inter-POI distance.
 */
@Component
@RequiredArgsConstructor
public class PoiAndCityFactTool implements KnowledgeTool {

    private final CityPoiHeatMapper poiMapper;
    private final CityMasterService cityMasterService;
    private final CityTagDiscoveryService cityTagDiscoveryService;

    @Override
    public String toolName() {
        return "PoiAndCityFactTool";
    }

    @Override
    public String description() {
        return "查询景点门票、开放时间、周一闭馆规则、所属城市及两个景点之间的顺路距离。";
    }

    @Override
    public int priority() {
        return 18;
    }

    @Override
    public Set<QueryDomain> supportedDomains() {
        return Set.of(QueryDomain.CITY_ATTR, QueryDomain.REGION_CITIES, QueryDomain.POI_FACT);
    }

    @Override
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (query == null || query.isBlank()) return false;
        return query.contains("闭馆") || query.contains("开门") || query.contains("开放")
                || query.contains("门票") || query.contains("预约") || query.contains("在哪")
                || query.contains("顺路") || query.contains("远不远") || query.contains("博物")
                || query.contains("景点") || query.contains("好玩") || query.contains("必去")
                || query.contains("什么玩") || query.contains("玩什么") || query.contains("玩的")
                || query.contains("好逛") || query.contains("打卡") || query.contains("值得去")
                || query.contains("旅游城市") || query.contains("去哪玩")
                || query.contains("哪些城市") || query.contains("哪几个城市") || query.contains("哪些地方")
                || query.contains("哪里有") || query.contains("哪儿有") || query.contains("熊猫")
                || query.contains("西北") || query.contains("东北") || query.contains("西南")
                || query.contains("华东") || query.contains("华南") || query.contains("华北")
                || query.contains("华中")
                || query.contains("小西天") || query.contains("洪崖洞") || query.contains("兵马俑")
                || query.contains("亮灯") || query.contains("几点");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
        // 1. Check geographic region or province query first ("西北有没有推荐的旅游城市" / "山西有哪些值得去的城市")
        QueryDomain domain = ctx != null ? ctx.getQueryDomain() : null;
        List<String> regions = List.of("西北", "东北", "西南", "华东", "华南", "华北", "华中");
        String hitRegion = regions.stream().filter(query::contains).findFirst().orElse(null);
        if (hitRegion != null && (domain == QueryDomain.REGION_CITIES
                || query.contains("城市") || query.contains("地方") || query.contains("推荐") || query.contains("旅游"))) {
            List<com.qinglv.trip.planning.domain.entity.KbCityProfile> regionCities = cityMasterService.listAllEnabled().stream()
                    .filter(c -> hitRegion.equals(c.getRegion()))
                    .sorted(java.util.Comparator.comparingInt((com.qinglv.trip.planning.domain.entity.KbCityProfile c) ->
                            c.getPopularScore() != null ? c.getPopularScore() : 70).reversed())
                    .limit(6)
                    .toList();
            if (!regionCities.isEmpty()) {
                return formatCityListResult(hitRegion + "地区", regionCities);
            }
        }
        if (domain == QueryDomain.REGION_CITIES || query.contains("有哪些") || query.contains("旅游城市")) {
            List<String> provinces = List.of(
                    "山西", "云南", "四川", "黑龙江", "新疆", "青海", "甘肃", "江苏", "浙江", "福建", "山东",
                    "陕西", "广东", "广西", "湖南", "湖北", "河南", "河北", "安徽", "江西", "辽宁", "吉林", "内蒙古", "海南", "贵州"
            );
            String hitProvince = provinces.stream().filter(query::contains).findFirst().orElse(null);
            if (hitProvince != null) {
                List<com.qinglv.trip.planning.domain.entity.KbCityProfile> provCities = cityMasterService.findEnabledByProvince(hitProvince);
                if (!provCities.isEmpty()) {
                    return formatCityListResult(hitProvince, provCities.stream().limit(6).toList());
                }
            }
        }

        // 1.5. Check factual city-attribute query ("哪些城市有大熊猫" / "哪里可以看海" / "适合带娃的城市") via CityTagDiscoveryService
        boolean isWeatherQuery = query.contains("下雪") || query.contains("有雪") || query.contains("下雨") || query.contains("天气");
        boolean isCityAttributeQuery = domain == QueryDomain.CITY_ATTR
                || query.contains("哪些城市") || query.contains("哪几个城市") || query.contains("哪些地方")
                || query.contains("哪里有") || query.contains("哪儿有") || query.contains("哪里能看")
                || query.contains("哪里可以看") || query.contains("适合带") || query.contains("熊猫");
        if (isCityAttributeQuery && !isWeatherQuery) {
            var tagDiscovery = cityTagDiscoveryService.discoverCities(query, 6);
            if (tagDiscovery.hasMatches()) {
                String tagTitle = String.join("、", tagDiscovery.matchedTagNames());
                return formatCityListResult("符合「" + tagTitle + "」", tagDiscovery.rankedCities());
            }
        }

        // 2. Check specific city's recommended POIs ("西安有没有推荐的景点")
        List<CityPoiHeatMapper.PoiFactRow> all = poiMapper.findAllActivePoiFacts();
        List<CityPoiHeatMapper.PoiFactRow> matched = new ArrayList<>();
        for (CityPoiHeatMapper.PoiFactRow row : all) {
            if (row.getTitle() == null) continue;
            String core = stripParentheses(row.getTitle());
            if (query.contains(row.getTitle()) || (core.length() >= 2 && query.contains(core))) {
                matched.add(row);
            } else if (core.length() >= 4 && query.contains(core.substring(core.length() - 3))) {
                matched.add(row);
            }
            if (matched.size() >= 4) break;
        }
        if (matched.isEmpty()) {
            for (com.qinglv.trip.planning.domain.entity.KbCityProfile c : cityMasterService.listAllEnabled()) {
                if (c.getCityName() != null && c.getCityName().length() >= 2 && query.contains(c.getCityName())) {
                    matched = all.stream()
                            .filter(r -> c.getCityName().equals(r.getCityName()))
                            .limit(6)
                            .toList();
                    break;
                }
            }
        }
        if (matched.isEmpty()) {
            return new ToolResult(toolName(), "", "", List.of());
        }

        StringBuilder facts = new StringBuilder("数据库景点实测信息：\n");
        StringBuilder answer = new StringBuilder();
        List<Map<String, String>> suggestions = new ArrayList<>();

        for (CityPoiHeatMapper.PoiFactRow p : matched) {
            String closedNote = (p.getClosedRulesJson() != null && p.getClosedRulesJson().contains("MONDAY"))
                    ? "周一闭馆（法定节假日除外）" : "常规每日开放";
            String line = String.format("- %s（位于%s）：门票 %s｜开放时间 %s｜闭馆规则：%s｜简介：%s\n",
                    p.getTitle(), p.getCityName(),
                    p.getTicketInfo() != null ? p.getTicketInfo() : "以现场为准",
                    p.getOpenHoursStatus() != null ? p.getOpenHoursStatus() : "以官方公告为准",
                    closedNote,
                    p.getSummary() != null ? p.getSummary() : "");
            facts.append(line);
            answer.append(line);
            if (suggestions.size() < 2) {
                suggestions.add(Map.of(
                        "label", "去" + p.getCityName() + "打卡",
                        "prompt", "帮我规划去" + p.getCityName() + "玩3天，必去" + p.getTitle()
                ));
            }
        }

        if (matched.size() >= 2
                && matched.get(0).getLatitude() != null && matched.get(0).getLongitude() != null
                && matched.get(1).getLatitude() != null && matched.get(1).getLongitude() != null) {
            double km = haversineKm(
                    matched.get(0).getLatitude(), matched.get(0).getLongitude(),
                    matched.get(1).getLatitude(), matched.get(1).getLongitude()
            );
            String distLine = String.format("直线距离参考：%s 与 %s 相距约 %.1f 公里（%s）。\n",
                    matched.get(0).getTitle(), matched.get(1).getTitle(), km,
                    km <= 6.0 ? "非常顺路，可安排在同一半天" : (km <= 20.0 ? "同城打车/地铁可达" : "距离较远，建议分天安排"));
            facts.append(distLine);
            answer.append("\n").append(distLine);
        }

        return new ToolResult(toolName(), facts.toString(), answer.toString(), suggestions);
    }

    private ToolResult formatCityListResult(String heading, List<com.qinglv.trip.planning.domain.entity.KbCityProfile> cities) {
        StringBuilder facts = new StringBuilder(heading + "的推荐城市：\n");
        StringBuilder answer = new StringBuilder("国内" + heading + "的热门旅游城市主要有：\n");
        List<Map<String, String>> suggestions = new ArrayList<>();
        for (com.qinglv.trip.planning.domain.entity.KbCityProfile c : cities) {
            String intro = (c.getIntro() != null && !c.getIntro().isBlank()) ? c.getIntro() : (c.getProvince() + "特色旅游城市");
            String line = String.format("- **%s**（%s）：%s\n", c.getCityName(), c.getProvince(), intro);
            facts.append(line);
            answer.append(line);
            if (suggestions.size() < 3) {
                suggestions.add(Map.of("label", "规划" + c.getCityName() + "4天", "prompt", "帮我规划去" + c.getCityName() + "玩4天"));
            }
        }
        return new ToolResult(toolName(), facts.toString(), answer.toString(), suggestions);
    }

    private String stripParentheses(String title) {
        return title.replaceAll("[（(][^）)]*[）)]", "").trim();
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double r = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return r * 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
    }
}
