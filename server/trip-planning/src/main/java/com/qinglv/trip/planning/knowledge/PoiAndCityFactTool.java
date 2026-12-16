package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.planning.mapper.CityPoiHeatMapper;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Read-only KnowledgeTool querying kb_city_guide_entry for POI ticket prices, opening hours,
 * Monday closure rules, parent city lookup, and inter-POI distance.
 */
@Component
@RequiredArgsConstructor
public class PoiAndCityFactTool implements KnowledgeTool {

    private final CityPoiHeatMapper poiMapper;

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
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (query == null || query.isBlank()) return false;
        return query.contains("闭馆") || query.contains("开门") || query.contains("开放")
                || query.contains("门票") || query.contains("预约") || query.contains("在哪")
                || query.contains("顺路") || query.contains("远不远") || query.contains("博物")
                || query.contains("小西天") || query.contains("洪崖洞") || query.contains("兵马俑")
                || query.contains("亮灯") || query.contains("几点");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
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
