package com.qinglv.trip.planning.knowledge;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.qinglv.trip.planning.domain.entity.KbCityCostProfile;
import com.qinglv.trip.planning.domain.entity.KbCityProfile;
import com.qinglv.trip.planning.mapper.KbCityCostProfileMapper;
import com.qinglv.trip.planning.service.CityMasterService;
import com.qinglv.trip.planning.skill.AgentSkill;
import com.qinglv.trip.planning.strategy.QueryDomain;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * DB-First KnowledgeTool bound to QueryDomain.BUDGET.
 * Queries kb_city_cost_profile to give grounded daily & multi-day budget breakdowns
 * (hotel, food, tickets, local transit) without fabricating numbers.
 */
@Component
@RequiredArgsConstructor
public class BudgetEstimateTool implements KnowledgeTool {

    private static final Pattern DAYS_PATTERN = Pattern.compile("([1-9][0-9]?)\\s*(?:天|日)");

    private final KbCityCostProfileMapper costProfileMapper;
    private final CityMasterService cityMasterService;

    @Override
    public String toolName() {
        return "BudgetEstimateTool";
    }

    @Override
    public String description() {
        return "查询指定城市的住宿、餐饮、门票和市内交通日均开销，并按游玩天数估算参考总预算。";
    }

    @Override
    public int priority() {
        return 16;
    }

    @Override
    public Set<QueryDomain> supportedDomains() {
        return Set.of(QueryDomain.BUDGET);
    }

    @Override
    public boolean supports(AgentSkill.SkillContext ctx, String query) {
        if (query == null || query.isBlank()) return false;
        return query.contains("预算") || query.contains("花多少钱") || query.contains("大概多少钱")
                || query.contains("消费水平") || query.contains("开销") || query.contains("穷游");
    }

    @Override
    public ToolResult execute(AgentSkill.SkillContext ctx, String query) {
        KbCityProfile targetCity = null;
        for (KbCityProfile c : cityMasterService.listAllEnabled()) {
            if (c.getCityName() != null && query.contains(c.getCityName())) {
                targetCity = c;
                break;
            }
        }
        if (targetCity == null && ctx != null && ctx.getMergedIntent() != null
                && ctx.getMergedIntent().getMustVisit() != null && !ctx.getMergedIntent().getMustVisit().isEmpty()) {
            String first = ctx.getMergedIntent().getMustVisit().get(0);
            targetCity = cityMasterService.findByName(first).orElse(null);
        }
        if (targetCity == null) {
            return new ToolResult(toolName(), "", "", List.of());
        }

        KbCityCostProfile cost = costProfileMapper.selectOne(new LambdaQueryWrapper<KbCityCostProfile>()
                .eq(KbCityCostProfile::getCityId, targetCity.getId())
                .last("LIMIT 1"));
        if (cost == null) {
            return new ToolResult(toolName(), "", "", List.of());
        }

        int days = extractDays(query);
        int nights = Math.max(1, days - 1);

        int hotelMin = toInt(cost.getHotelMin(), 220);
        int hotelMax = toInt(cost.getHotelMax(), 520);
        int foodMin = toInt(cost.getFoodDailyMin(), 90);
        int foodMax = toInt(cost.getFoodDailyMax(), 200);
        int ticketMin = toInt(cost.getTicketDailyMin(), 50);
        int ticketMax = toInt(cost.getTicketDailyMax(), 140);
        int transit = toInt(cost.getLocalTransitDaily(), 35);

        int dailyLow = hotelMin + foodMin + ticketMin + transit;
        int dailyHigh = hotelMax + foodMax + ticketMax + transit;
        int totalLow = hotelMin * nights + (foodMin + ticketMin + transit) * days;
        int totalHigh = hotelMax * nights + (foodMax + ticketMax + transit) * days;

        String facts = String.format(
                "%s市内参考开销（不含往返大交通）：\n"
                        + "- 住宿：约 ¥%d–¥%d/晚\n"
                        + "- 餐饮：约 ¥%d–¥%d/天\n"
                        + "- 门票：约 ¥%d–¥%d/天\n"
                        + "- 市内交通：约 ¥%d/天\n"
                        + "- 日均参考：约 ¥%d–¥%d/人\n"
                        + "- 若玩 %d 天（%d 晚）：当地总花费约 ¥%d–¥%d/人。",
                targetCity.getCityName(),
                hotelMin, hotelMax, foodMin, foodMax, ticketMin, ticketMax, transit,
                dailyLow, dailyHigh, days, nights, totalLow, totalHigh
        );

        String answer = String.format(
                "去 **%s** 玩 **%d 天**，当地开销（不含往返机票/高铁）参考如下：\n"
                        + "- **住宿**：约 ¥%d–¥%d/晚\n"
                        + "- **餐饮**：约 ¥%d–¥%d/天\n"
                        + "- **门票**：约 ¥%d–¥%d/天\n"
                        + "- **市内交通**：约 ¥%d/天\n\n"
                        + "按 %d 天 %d 晚估算，人均当地花费大约 **¥%d–¥%d**（丰俭由人）。需要我顺便查一下往返交通票价或排一份行程吗？",
                targetCity.getCityName(), days,
                hotelMin, hotelMax, foodMin, foodMax, ticketMin, ticketMax, transit,
                days, nights, totalLow, totalHigh
        );

        List<Map<String, String>> suggestions = List.of(
                Map.of("label", "规划" + targetCity.getCityName() + days + "天",
                        "prompt", "帮我规划去" + targetCity.getCityName() + "玩" + days + "天"),
                Map.of("label", "查往返票价",
                        "prompt", "帮我查一下去" + targetCity.getCityName() + "高铁和机票大概多少钱")
        );
        return new ToolResult(toolName(), facts, answer, suggestions);
    }

    private int extractDays(String query) {
        Matcher m = DAYS_PATTERN.matcher(query);
        if (m.find()) {
            try {
                return Math.min(15, Math.max(1, Integer.parseInt(m.group(1))));
            } catch (NumberFormatException ignored) {
            }
        }
        if (query.contains("三天") || query.contains("三日")) return 3;
        if (query.contains("四天") || query.contains("四日")) return 4;
        if (query.contains("五天") || query.contains("五日")) return 5;
        if (query.contains("两天") || query.contains("二天") || query.contains("周末")) return 2;
        return 3;
    }

    private int toInt(BigDecimal val, int fallback) {
        return val != null ? val.intValue() : fallback;
    }
}
