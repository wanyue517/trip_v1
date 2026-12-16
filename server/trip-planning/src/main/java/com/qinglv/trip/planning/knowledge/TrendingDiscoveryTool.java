package com.qinglv.trip.planning.knowledge;

import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.service.CityDynamicHeatService;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.skill.AgentSkill;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Read-only KnowledgeTool answering "最近哪个城市值得去 / 最近有什么热门景点 / 近期爆火目的地"
 * directly from CityDynamicHeatService (static baseline + decaying viral POI pull).
 */
@Component
@RequiredArgsConstructor
public class TrendingDiscoveryTool implements KnowledgeTool {

    private final CityMasterService cityMasterService;
    private final CityDynamicHeatService heatService;

    @Override
    public String toolName() {
        return "TrendingDiscoveryTool";
    }

    @Override
    public String description() {
        return "查询近期全网高热城市与 S/A 级爆款景点榜单（基于动态热度衰减模型）。";
    }

    @Override
    public int priority() {
        return 10;
    }

    @Override
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (query == null || query.isBlank()) return false;
        return query.contains("值得去") || query.contains("热门") || query.contains("爆火")
                || query.contains("最近火") || query.contains("网红") || query.contains("榜")
                || query.contains("适合去哪") || query.contains("推荐去哪");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
        List<KbCityProfile> allCities = cityMasterService.listAllEnabled();
        if (allCities.isEmpty()) {
            return new ToolResult(toolName(), "", "", List.of());
        }
        Map<Long, CityDynamicHeatService.CityHeatScore> heatMap = heatService.evaluateCities(allCities);
        List<CityDynamicHeatService.CityHeatScore> ranked = heatMap.values().stream()
                .sorted(Comparator.comparingDouble((CityDynamicHeatService.CityHeatScore h) ->
                        h.totalScore() + h.viralPoiBoost() * 1.4).reversed())
                .limit(5)
                .toList();

        StringBuilder facts = new StringBuilder("近期动态热度 TOP 城市与爆款景点（DB 实时计算）：\n");
        StringBuilder answer = new StringBuilder("结合近期热度与出行口碑，这几个城市最值得关注：\n");
        List<Map<String, String>> suggestions = new ArrayList<>();
        String origin = ctx.getMergedIntent() != null && ctx.getMergedIntent().getOrigin() != null
                ? ctx.getMergedIntent().getOrigin()
                : (ctx.getCurrentCity() != null && !ctx.getCurrentCity().isBlank() ? ctx.getCurrentCity() : "西安");

        int idx = 1;
        for (CityDynamicHeatService.CityHeatScore h : ranked) {
            KbCityProfile c = h.city();
            String viralText = h.topViralPoiTitle() != null
                    ? ("近期爆款「" + h.topViralPoiTitle() + "」" + (h.topViralNote() != null ? "（" + h.topViralNote() + "）" : ""))
                    : (c.getIntro() != null && !c.getIntro().isBlank() ? c.getIntro() : "综合口碑高");
            facts.append(String.format("%d. %s（%s，动态综合分 %.1f，爆火拉动 %.1f）：%s\n",
                    idx, c.getCityName(), c.getProvince(), h.totalScore(), h.viralPoiBoost(), viralText));
            if (idx <= 4) {
                answer.append(String.format("%d. **%s**：%s\n", idx, c.getCityName(), viralText));
            }
            if (suggestions.size() < 3) {
                suggestions.add(Map.of(
                        "label", "规划" + c.getCityName() + "4天",
                        "prompt", "从" + origin + "出发去" + c.getCityName() + "玩4天"
                ));
            }
            idx++;
        }
        answer.append("\n如果对其中某个城市感兴趣，可以直接告诉我天数和出发地，我马上为你排路线。");
        return new ToolResult(toolName(), facts.toString(), answer.toString(), suggestions);
    }
}
