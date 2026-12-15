package com.qinglv.trip.itinerary.service.importer;

import com.qinglv.trip.itinerary.dto.PoiImportRow;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Shared tabular row mapper used by both Excel (.xlsx) and CSV parsers.
 */
public final class TabularPoiRowMapper {

    private TabularPoiRowMapper() {
    }

    public static final List<String> TEMPLATE_HEADERS = List.of(
            "cityName", "title", "externalId", "poiType", "bestTimeSlot",
            "baseScore", "addTags", "removeTags", "closedWeekdays", "validUntil",
            "ticketInfo", "openHoursStatus", "durationMin", "latitude", "longitude",
            "summary", "enabled"
    );

    public static Map<String, Integer> indexHeaders(List<String> headerRow) {
        Map<String, Integer> map = new HashMap<>();
        for (int i = 0; i < headerRow.size(); i++) {
            String key = normalizeHeader(headerRow.get(i));
            if (!key.isEmpty()) {
                map.put(key, i);
            }
        }
        return map;
    }

    public static PoiImportRow mapRow(int rowIndex, List<String> cells, Map<String, Integer> headers) {
        PoiImportRow row = new PoiImportRow();
        row.setRowIndex(rowIndex);
        row.setCityName(get(cells, headers, "cityname", "城市", "城市名"));
        row.setTitle(get(cells, headers, "title", "景点名", "景点名称", "名称"));
        row.setExternalId(get(cells, headers, "externalid", "外部id", "poi_id"));
        row.setPoiType(get(cells, headers, "poitype", "主分类", "分类"));
        row.setBestTimeSlot(get(cells, headers, "besttimeslot", "最佳时段", "时段"));
        row.setBaseScore(parseDecimal(get(cells, headers, "basescore", "基础分")));
        row.setTicketInfo(get(cells, headers, "ticketinfo", "门票"));
        row.setOpenHoursStatus(get(cells, headers, "openhoursstatus", "营业时间", "开放时间"));
        row.setDurationMin(parseInt(get(cells, headers, "durationmin", "建议时长")));
        row.setLatitude(parseDouble(get(cells, headers, "latitude", "纬度")));
        row.setLongitude(parseDouble(get(cells, headers, "longitude", "经度")));
        row.setSummary(get(cells, headers, "summary", "简介", "亮点"));
        row.setImageUrl(get(cells, headers, "imageurl", "图片"));
        row.setEnabled(parseBool(get(cells, headers, "enabled", "是否启用")));

        String validUntil = get(cells, headers, "validuntil", "临时状态截止日", "截止日期");
        String addTagRaw = get(cells, headers, "addtags", "tags", "新增标签", "标签");
        List<PoiImportRow.TagSpec> addTags = new ArrayList<>();
        if (addTagRaw != null) {
            for (String token : addTagRaw.split("[,，;；|]")) {
                String code = token.trim();
                if (!code.isEmpty()) {
                    PoiImportRow.TagSpec spec = new PoiImportRow.TagSpec();
                    spec.setCode(code);
                    if (validUntil != null && !validUntil.isBlank()) {
                        spec.setValidUntil(validUntil);
                    }
                    addTags.add(spec);
                }
            }
        }
        row.setAddTags(addTags);

        String removeTagRaw = get(cells, headers, "removetags", "移除标签");
        List<String> removeTags = new ArrayList<>();
        if (removeTagRaw != null) {
            for (String token : removeTagRaw.split("[,，;；|]")) {
                String code = token.trim();
                if (!code.isEmpty()) {
                    removeTags.add(code);
                }
            }
        }
        row.setRemoveTags(removeTags);

        String closedWeekdays = get(cells, headers, "closedweekdays", "周期闭馆", "闭馆星期");
        if (closedWeekdays != null) {
            List<Integer> weekdays = parseWeekdays(closedWeekdays);
            if (!weekdays.isEmpty()) {
                row.setClosedRules(new PoiContextScoringEngine.ClosedRule(weekdays, List.of(), true));
            }
        }

        // Support simplified heat-list columns in Excel/CSV: trendTier / heatIndex / trendNote
        String trendTierRaw = get(cells, headers, "trendtier", "热度档位", "热力档位");
        Double heatIndex = parseDouble(get(cells, headers, "heatindex", "热度指数"));
        String trendNote = get(cells, headers, "trendnote", "热点原因", "爆火原因");
        com.qinglv.trip.itinerary.service.scoring.TrendTier tier =
                com.qinglv.trip.itinerary.service.scoring.TrendTier.parse(trendTierRaw);
        if (tier == com.qinglv.trip.itinerary.service.scoring.TrendTier.NORMAL) {
            removeTags.add("VIRAL_CHECKIN");
        } else {
            BigDecimal weight = tier != null
                    ? tier.weightDecimal()
                    : (heatIndex != null && heatIndex > 0
                            ? com.qinglv.trip.itinerary.service.scoring.TrendTier.weightFromHeatIndex(heatIndex)
                            : null);
            if (weight != null && weight.doubleValue() > 0) {
                PoiImportRow.TagSpec viral = new PoiImportRow.TagSpec();
                viral.setCode("VIRAL_CHECKIN");
                viral.setWeight(weight);
                viral.setNote(trendNote);
                addTags.add(viral);
            }
        }
        return row;
    }

    private static List<Integer> parseWeekdays(String raw) {
        List<Integer> res = new ArrayList<>();
        if (raw.contains("周一") || raw.contains("1")) res.add(1);
        if (raw.contains("周二") || raw.contains("2")) res.add(2);
        if (raw.contains("周三") || raw.contains("3")) res.add(3);
        if (raw.contains("周四") || raw.contains("4")) res.add(4);
        if (raw.contains("周五") || raw.contains("5")) res.add(5);
        if (raw.contains("周六") || raw.contains("6")) res.add(6);
        if (raw.contains("周日") || raw.contains("周天") || raw.contains("7")) res.add(7);
        return res;
    }

    private static String normalizeHeader(String raw) {
        if (raw == null) return "";
        return raw.replace("\uFEFF", "").replace(" ", "").replace("_", "").trim().toLowerCase();
    }

    private static String get(List<String> cells, Map<String, Integer> headers, String... aliases) {
        for (String alias : aliases) {
            Integer idx = headers.get(alias.toLowerCase());
            if (idx != null && idx < cells.size()) {
                String v = cells.get(idx);
                if (v != null && !v.trim().isEmpty()) {
                    return v.trim();
                }
            }
        }
        return null;
    }

    private static BigDecimal parseDecimal(String v) {
        if (v == null) return null;
        try { return new BigDecimal(v); } catch (Exception e) { return null; }
    }

    private static Integer parseInt(String v) {
        if (v == null) return null;
        try { return (int) Double.parseDouble(v); } catch (Exception e) { return null; }
    }

    private static Double parseDouble(String v) {
        if (v == null) return null;
        try { return Double.parseDouble(v); } catch (Exception e) { return null; }
    }

    private static Boolean parseBool(String v) {
        if (v == null) return null;
        String s = v.trim().toLowerCase();
        if ("true".equals(s) || "1".equals(s) || "是".equals(s) || "启用".equals(s)) return true;
        if ("false".equals(s) || "0".equals(s) || "否".equals(s) || "禁用".equals(s)) return false;
        return null;
    }
}
