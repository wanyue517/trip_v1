package com.qinglv.trip.planning.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.domain.entity.KbCityWeatherDaily;
import com.qinglv.trip.planning.mapper.KbCityWeatherDailyMapper;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Read-only KnowledgeTool querying kb_city_weather_daily for real 7-day forecasts & clothing/rain tips.
 */
@Component
@RequiredArgsConstructor
public class WeatherQueryTool implements KnowledgeTool {

    private final CityMasterService cityMasterService;
    private final KbCityWeatherDailyMapper weatherDailyMapper;

    @Override
    public String toolName() {
        return "WeatherQueryTool";
    }

    @Override
    public String description() {
        return "查询目标城市未来 7 天真实气温、降雨降雪预报及穿衣避坑建议。";
    }

    @Override
    public int priority() {
        return 15;
    }

    @Override
    public Set<QueryDomain> supportedDomains() {
        return Set.of(QueryDomain.WEATHER_SEASON);
    }

    @Override
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (query == null || query.isBlank()) return false;
        return query.contains("天气") || query.contains("冷不冷") || query.contains("热不热")
                || query.contains("下雨") || query.contains("下雪") || query.contains("有雪")
                || query.contains("穿什么") || query.contains("带什么衣")
                || query.contains("气温") || query.contains("温度");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
        LocalDate today = LocalDate.now();
        Set<String> targetCities = extractMentionedOrIntentCities(ctx, query);

        // Nationwide snow / warm weather discovery ("最近哪个地方有下雪吗？")
        if (targetCities.isEmpty() && (query.contains("下雪") || query.contains("有雪"))) {
            return queryNationwideSnowCities(today);
        }
        if (targetCities.isEmpty()) {
            return new ToolResult(toolName(), "", "", List.of());
        }
        StringBuilder facts = new StringBuilder();
        StringBuilder fallback = new StringBuilder();

        for (String cityName : targetCities) {
            KbCityProfile city = cityMasterService.findByName(cityName).orElse(null);
            if (city == null) continue;
            List<KbCityWeatherDaily> rows = weatherDailyMapper.selectList(
                    new LambdaQueryWrapper<KbCityWeatherDaily>()
                            .eq(KbCityWeatherDaily::getCityId, city.getId())
                            .ge(KbCityWeatherDaily::getForecastDate, today)
                            .orderByAsc(KbCityWeatherDaily::getForecastDate)
                            .last("LIMIT 5")
            );
            if (rows.isEmpty()) continue;

            facts.append(city.getCityName()).append("近期天气预报（DB 缓存）：\n");
            fallback.append(city.getCityName()).append("近期天气：\n");
            for (KbCityWeatherDaily w : rows) {
                String line = String.format("  - %s：%s，%.0f℃ ~ %.0f℃%s%s\n",
                        w.getForecastDate(),
                        w.getWeatherText(),
                        w.getTempMin() != null ? w.getTempMin().doubleValue() : 0.0,
                        w.getTempMax() != null ? w.getTempMax().doubleValue() : 10.0,
                        w.getPrecipMm() != null && w.getPrecipMm().doubleValue() >= 2.0 ? "（有降雨，建议带伞并优先安排室内展馆）" : "",
                        w.getSnowfallCm() != null && w.getSnowfallCm().doubleValue() > 0.0 ? "（有降雪，注意防滑保暖）" : "");
                facts.append(line);
                fallback.append(line);
            }
        }
        return new ToolResult(toolName(), facts.toString(), fallback.toString(), List.of());
    }

    private ToolResult queryNationwideSnowCities(LocalDate today) {
        List<KbCityWeatherDaily> snowRows = weatherDailyMapper.selectList(
                new LambdaQueryWrapper<KbCityWeatherDaily>()
                        .ge(KbCityWeatherDaily::getForecastDate, today)
                        .le(KbCityWeatherDaily::getForecastDate, today.plusDays(6))
                        .and(w -> w.gt(KbCityWeatherDaily::getSnowfallCm, 0).or().like(KbCityWeatherDaily::getWeatherText, "雪"))
                        .orderByDesc(KbCityWeatherDaily::getSnowfallCm)
        );
        Map<Long, KbCityProfile> cityById = new java.util.HashMap<>();
        for (KbCityProfile c : cityMasterService.listAllEnabled()) {
            cityById.put(c.getId(), c);
        }
        Set<Long> seenCity = new LinkedHashSet<>();
        StringBuilder facts = new StringBuilder("未来 7 天有降雪预报的城市（实时天气缓存）：\n");
        StringBuilder answer = new StringBuilder("根据近期 7 天天气预报，以下城市近期有降雪：\n");
        List<java.util.Map<String, String>> suggestions = new ArrayList<>();

        for (KbCityWeatherDaily row : snowRows) {
            if (!seenCity.add(row.getCityId())) continue;
            KbCityProfile city = cityById.get(row.getCityId());
            if (city == null) continue;
            String line = String.format("- **%s**（%s）：%s 预计%s，气温 %.0f℃ ~ %.0f℃\n",
                    city.getCityName(), city.getProvince(), row.getForecastDate(), row.getWeatherText(),
                    row.getTempMin() != null ? row.getTempMin().doubleValue() : -10.0,
                    row.getTempMax() != null ? row.getTempMax().doubleValue() : 0.0);
            facts.append(line);
            answer.append(line);
            if (suggestions.size() < 3) {
                suggestions.add(java.util.Map.of(
                        "label", "规划" + city.getCityName() + "看雪",
                        "prompt", "帮我规划去" + city.getCityName() + "玩4天看雪"
                ));
            }
            if (seenCity.size() >= 5) break;
        }
        if (seenCity.isEmpty()) {
            String none = "未来 7 天库内主要城市暂无明显降雪预报，想看雪景可以重点关注哈尔滨、长春、漠河等东北高纬度城市。";
            return new ToolResult(toolName(), none, none, List.of(
                    java.util.Map.of("label", "规划哈尔滨冰雪游", "prompt", "帮我规划去哈尔滨玩4天")
            ));
        }
        return new ToolResult(toolName(), facts.toString(), answer.toString(), suggestions);
    }

    private Set<String> extractMentionedOrIntentCities(AgentSkill.SkillContext ctx, String query) {
        Set<String> result = new LinkedHashSet<>();
        for (KbCityProfile c : cityMasterService.listAllEnabled()) {
            if (query.contains(c.getCityName())) {
                result.add(c.getCityName());
            }
        }
        if (result.isEmpty() && ctx.getMergedIntent() != null && ctx.getMergedIntent().getMustVisit() != null) {
            result.addAll(ctx.getMergedIntent().getMustVisit());
        }
        return result;
    }
}
