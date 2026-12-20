package com.qinglv.trip.itinerary.service.scoring;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.KbPoiTagRel;
import com.qinglv.trip.itinerary.mapper.KbPoiTagRelMapper;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import com.qinglv.trip.planning.domain.entity.KbCityWeatherDaily;
import com.qinglv.trip.planning.domain.entity.KbHolidayCalendar;
import com.qinglv.trip.planning.domain.entity.KbTagDict;
import com.qinglv.trip.planning.mapper.KbCityWeatherDailyMapper;
import com.qinglv.trip.planning.mapper.KbHolidayCalendarMapper;
import com.qinglv.trip.planning.mapper.KbTagDictMapper;
import org.springframework.stereotype.Service;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class PoiContextScoringEngine {

    private final KbPoiTagRelMapper poiTagRelMapper;
    private final KbTagDictMapper tagDictMapper;
    private final KbCityWeatherDailyMapper weatherMapper;
    private final KbHolidayCalendarMapper holidayMapper;
    private final JsonCodec jsonCodec;
    private final Map<String, ContextDimensionEvaluator> evaluators;

    public PoiContextScoringEngine(KbPoiTagRelMapper poiTagRelMapper,
                                   KbTagDictMapper tagDictMapper,
                                   KbCityWeatherDailyMapper weatherMapper,
                                   KbHolidayCalendarMapper holidayMapper,
                                   JsonCodec jsonCodec,
                                   List<ContextDimensionEvaluator> evaluatorList) {
        this.poiTagRelMapper = poiTagRelMapper;
        this.tagDictMapper = tagDictMapper;
        this.weatherMapper = weatherMapper;
        this.holidayMapper = holidayMapper;
        this.jsonCodec = jsonCodec;
        this.evaluators = evaluatorList.stream()
                .collect(Collectors.toMap(ContextDimensionEvaluator::dimensionKey, Function.identity()));
    }

    public record ContextRule(Map<String, List<String>> when, Double scoreDelta, String badge) {
    }

    public record ClosedRule(List<Integer> weekdays, List<Integer> months, Boolean excludeHolidays) {
    }

    public record PoiScoreResult(boolean blocked, double score, List<PlanItemVO.TagBadgeVO> badges) {
    }

    public record TagSnapshot(Map<Long, List<KbPoiTagRel>> relsByPoiId, Map<Long, KbTagDict> dictById) {
    }

    public TagSnapshot loadTagSnapshot(List<KbCityGuideEntry> pois) {
        if (pois == null || pois.isEmpty()) {
            return new TagSnapshot(Map.of(), Map.of());
        }
        List<Long> poiIds = pois.stream()
                .map(KbCityGuideEntry::getId)
                .filter(id -> id != null && id > 0)
                .toList();
        if (poiIds.isEmpty()) {
            return new TagSnapshot(Map.of(), Map.of());
        }
        List<KbPoiTagRel> rels = poiTagRelMapper.selectList(
                new LambdaQueryWrapper<KbPoiTagRel>().in(KbPoiTagRel::getPoiId, poiIds));
        if (rels.isEmpty()) {
            return new TagSnapshot(Map.of(), Map.of());
        }
        Set<Long> tagIds = rels.stream().map(KbPoiTagRel::getTagId).collect(Collectors.toSet());
        Map<Long, KbTagDict> dictById = tagDictMapper.selectList(
                        new LambdaQueryWrapper<KbTagDict>()
                                .in(KbTagDict::getId, tagIds)
                                .eq(KbTagDict::getEnabled, true))
                .stream()
                .collect(Collectors.toMap(KbTagDict::getId, Function.identity()));
        Map<Long, List<KbPoiTagRel>> relsByPoi = rels.stream()
                .collect(Collectors.groupingBy(KbPoiTagRel::getPoiId));
        return new TagSnapshot(relsByPoi, dictById);
    }

    public PlanningContext buildDayContext(Long cityId, LocalDate localDate, Set<String> travelerTags) {
        LocalDate date = localDate != null ? localDate : LocalDate.now();
        String weatherBucket = resolveWeatherBucket(cityId, date);
        String calendarBucket = resolveCalendarBucket(date);
        String seasonBucket = resolveSeasonBucket(date.getMonthValue());
        return new PlanningContext(
                date,
                weatherBucket,
                null,
                calendarBucket,
                seasonBucket,
                travelerTags == null ? Set.of() : travelerTags
        );
    }

    public PoiScoreResult score(KbCityGuideEntry poi, TagSnapshot snapshot, PlanningContext context) {
        LocalDate date = context.localDate() != null ? context.localDate() : LocalDate.now();

        // 1. Check periodic closed_rules_json (e.g. Monday closed, winter closure)
        if (isClosedByPeriodicRule(poi.getClosedRulesJson(), date, context.calendarBucket())) {
            return new PoiScoreResult(true, -9999.0, List.of());
        }

        double total = poi.getBaseScore() != null ? poi.getBaseScore().doubleValue() : 60.0;
        if (Boolean.TRUE.equals(poi.getRecommended())) {
            total += 8.0;
        }
        // UGC Wishlist popularity signal flywheel (bounded log boost, max +12.0)
        if (poi.getWishlistHitCount() != null && poi.getWishlistHitCount() > 0) {
            total += Math.min(12.0, Math.log1p(poi.getWishlistHitCount()) * 4.0);
        }

        // Best time slot affinity when scoring inside Slot-Level pass
        if (context.timeSlot() != null && poi.getBestTimeSlot() != null
                && !poi.getBestTimeSlot().isBlank() && !"ANY".equalsIgnoreCase(poi.getBestTimeSlot())) {
            if (context.timeSlot().equalsIgnoreCase(poi.getBestTimeSlot())) {
                total += 16.0;
            }
        }

        List<KbPoiTagRel> rels = poi.getId() != null
                ? snapshot.relsByPoiId().getOrDefault(poi.getId(), List.of())
                : List.of();

        // Preserve insertion order and deduplicate badges by code
        Map<String, PlanItemVO.TagBadgeVO> badgeMap = new LinkedHashMap<>();

        for (KbPoiTagRel rel : rels) {
            KbTagDict tag = snapshot.dictById().get(rel.getTagId());
            if (tag == null) {
                continue;
            }
            if (!isWithinValidWindow(rel, date)) {
                continue;
            }

            String polarity = tag.getPolarity() == null ? "POSITIVE" : tag.getPolarity().toUpperCase();
            if ("HARD_BLOCK".equals(polarity)) {
                return new PoiScoreResult(true, -9999.0, List.of());
            }

            double rawWeight = rel.getBaseWeight() != null
                    ? rel.getBaseWeight().doubleValue()
                    : (tag.getDefaultScoreDelta() != null ? tag.getDefaultScoreDelta().doubleValue() : 0.0);

            double effectiveWeight = applyHalfLifeDecay(rawWeight, tag.getDecayHalfLifeDays(), rel.getLastRefreshedAt());
            total += effectiveWeight;

            // Only show badge if weight hasn't decayed below relevance threshold (or it's a non-decaying tag)
            boolean stillRelevant = tag.getDecayHalfLifeDays() == null || Math.abs(effectiveWeight) >= 4.0;
            if (stillRelevant) {
                badgeMap.putIfAbsent(tag.getTagCode(), PlanItemVO.TagBadgeVO.builder()
                        .code(tag.getTagCode())
                        .label(tag.getTagName())
                        .color(tag.getBadgeColor() != null ? tag.getBadgeColor() : "emerald")
                        .polarity(polarity)
                        .build());
            }

            // 2. Evaluate pluggable context rules (weather, timeSlot, calendar, season, traveler...)
            List<ContextRule> rules = parseContextRules(tag.getContextRulesJson());
            for (ContextRule rule : rules) {
                if (matchesAllDimensions(rule.when(), context)) {
                    if (rule.scoreDelta() != null) {
                        total += rule.scoreDelta();
                    }
                    if (rule.badge() != null && !rule.badge().isBlank()) {
                        badgeMap.put(tag.getTagCode() + "_CTX", PlanItemVO.TagBadgeVO.builder()
                                .code(tag.getTagCode())
                                .label(rule.badge())
                                .color(rule.scoreDelta() != null && rule.scoreDelta() < 0 ? "rose" : (tag.getBadgeColor() != null ? tag.getBadgeColor() : "sky"))
                                .polarity(rule.scoreDelta() != null && rule.scoreDelta() < 0 ? "NEGATIVE_SOFT" : "POSITIVE")
                                .build());
                    }
                }
            }
        }

        // Limit display badges to at most 4 concise chips for clean UI
        List<PlanItemVO.TagBadgeVO> badges = badgeMap.values().stream().limit(4).toList();
        return new PoiScoreResult(false, total, badges);
    }

    private boolean matchesAllDimensions(Map<String, List<String>> when, PlanningContext context) {
        if (when == null || when.isEmpty()) {
            return false;
        }
        for (Map.Entry<String, List<String>> entry : when.entrySet()) {
            ContextDimensionEvaluator evaluator = evaluators.get(entry.getKey());
            if (evaluator == null || !evaluator.matches(context, entry.getValue())) {
                return false;
            }
        }
        return true;
    }

    public double applyHalfLifeDecay(double baseWeight, Integer halfLifeDays, Instant lastRefreshedAt) {
        if (halfLifeDays == null || halfLifeDays <= 0 || lastRefreshedAt == null) {
            return baseWeight;
        }
        long days = Math.max(0, Duration.between(lastRefreshedAt, Instant.now()).toDays());
        if (days == 0) {
            return baseWeight;
        }
        double factor = Math.pow(0.5, (double) days / (double) halfLifeDays);
        return Math.round(baseWeight * factor * 100.0) / 100.0;
    }

    private boolean isWithinValidWindow(KbPoiTagRel rel, LocalDate date) {
        if (rel.getValidFrom() != null && date.isBefore(rel.getValidFrom())) {
            return false;
        }
        if (rel.getValidUntil() != null && date.isAfter(rel.getValidUntil())) {
            return false;
        }
        return true;
    }

    public boolean isClosedByPeriodicRule(String closedRulesJson, LocalDate date, String calendarBucket) {
        if (closedRulesJson == null || closedRulesJson.isBlank() || date == null) {
            return false;
        }
        try {
            ClosedRule rule = jsonCodec.fromJson(closedRulesJson, ClosedRule.class);
            if (rule == null) {
                return false;
            }
            boolean isHoliday = "NATIONAL_HOLIDAY".equalsIgnoreCase(calendarBucket);
            if (Boolean.TRUE.equals(rule.excludeHolidays()) && isHoliday) {
                return false;
            }
            if (rule.months() != null && rule.months().contains(date.getMonthValue())) {
                return true;
            }
            int isoWeekday = date.getDayOfWeek().getValue(); // 1=Mon .. 7=Sun
            return rule.weekdays() != null && rule.weekdays().contains(isoWeekday);
        } catch (Exception ignored) {
            return false;
        }
    }

    private List<ContextRule> parseContextRules(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        try {
            return jsonCodec.fromJson(json, new TypeReference<>() {});
        } catch (Exception ignored) {
            return Collections.emptyList();
        }
    }

    private String resolveWeatherBucket(Long cityId, LocalDate date) {
        if (cityId == null || date == null) {
            return "CLEAR";
        }
        KbCityWeatherDaily weather = weatherMapper.selectOne(new LambdaQueryWrapper<KbCityWeatherDaily>()
                .eq(KbCityWeatherDaily::getCityId, cityId)
                .eq(KbCityWeatherDaily::getForecastDate, date)
                .last("LIMIT 1"));
        if (weather == null) {
            return "CLEAR";
        }
        if (weather.getSnowfallCm() != null && weather.getSnowfallCm().doubleValue() >= 0.5) {
            return "SNOW";
        }
        if (weather.getPrecipMm() != null && weather.getPrecipMm().doubleValue() >= 2.0) {
            return "RAIN";
        }
        if (weather.getTempMax() != null && weather.getTempMax().doubleValue() >= 34.0) {
            return "EXTREME_HEAT";
        }
        if (weather.getTempMin() != null && weather.getTempMin().doubleValue() <= 0.0) {
            return "EXTREME_COLD";
        }
        String text = weather.getWeatherText() == null ? "" : weather.getWeatherText();
        if (text.contains("雪")) {
            return "SNOW";
        }
        if (text.contains("雨")) {
            return "RAIN";
        }
        return "CLEAR";
    }

    private String resolveCalendarBucket(LocalDate date) {
        Long holidayCount = holidayMapper.selectCount(new LambdaQueryWrapper<KbHolidayCalendar>()
                .le(KbHolidayCalendar::getStartDate, date)
                .ge(KbHolidayCalendar::getEndDate, date));
        if (holidayCount != null && holidayCount > 0) {
            return "NATIONAL_HOLIDAY";
        }
        DayOfWeek dow = date.getDayOfWeek();
        if (dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY) {
            return "WEEKEND";
        }
        return "WORKDAY";
    }

    private String resolveSeasonBucket(int month) {
        if (month >= 3 && month <= 5) {
            return "SPRING";
        }
        if (month >= 6 && month <= 8) {
            return "SUMMER";
        }
        if (month >= 9 && month <= 11) {
            return "AUTUMN";
        }
        return "WINTER";
    }
}
