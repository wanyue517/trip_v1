package com.qinglv.trip.itinerary.service.importer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.itinerary.dto.PoiImportRow;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

@Component
@RequiredArgsConstructor
public class JsonPoiImportParser implements PoiImportParser {

    private final ObjectMapper objectMapper;

    @Override
    public String format() {
        return "JSON";
    }

    @Override
    public List<PoiImportRow> parse(byte[] bytes) {
        try {
            String raw = new String(bytes, StandardCharsets.UTF_8).trim();
            if (raw.startsWith("\uFEFF")) {
                raw = raw.substring(1);
            }
            JsonNode root = objectMapper.readTree(raw);
            JsonNode itemsNode = root.isArray() ? root : root.path("items");
            if (!itemsNode.isArray()) {
                throw new BizException(ErrorCode.BAD_REQUEST, "JSON 格式需为数组或包含 items 数组字段");
            }
            List<PoiImportRow> rows = new ArrayList<>();
            int idx = 1;
            for (JsonNode n : itemsNode) {
                PoiImportRow row = new PoiImportRow();
                row.setRowIndex(idx++);
                row.setExternalId(textOrNull(n, "externalId"));
                row.setCityName(textOrNull(n, "cityName"));
                row.setTitle(textOrNull(n, "title"));
                row.setPoiType(textOrNull(n, "poiType"));
                row.setBestTimeSlot(textOrNull(n, "bestTimeSlot"));
                row.setBaseScore(decimalOrNull(n, "baseScore"));
                row.setSummary(textOrNull(n, "summary"));
                row.setImageUrl(textOrNull(n, "imageUrl"));
                row.setTicketInfo(textOrNull(n, "ticketInfo"));
                row.setOpenHoursStatus(textOrNull(n, "openHoursStatus"));
                row.setDurationMin(intOrNull(n, "durationMin"));
                row.setLatitude(doubleOrNull(n, "latitude"));
                row.setLongitude(doubleOrNull(n, "longitude"));
                row.setRecommended(boolOrNull(n, "recommended"));
                row.setEnabled(boolOrNull(n, "enabled"));

                JsonNode closed = n.path("closedRules");
                if (closed.isObject()) {
                    row.setClosedRules(objectMapper.treeToValue(closed, PoiContextScoringEngine.ClosedRule.class));
                }

                List<PoiImportRow.TagSpec> addTags = new ArrayList<>();
                JsonNode tagsNode = n.has("addTags") ? n.path("addTags") : n.path("tags");
                if (tagsNode.isArray()) {
                    for (JsonNode t : tagsNode) {
                        PoiImportRow.TagSpec spec = new PoiImportRow.TagSpec();
                        if (t.isTextual()) {
                            spec.setCode(t.asText().trim());
                        } else if (t.isObject()) {
                            spec.setCode(textOrNull(t, "code"));
                            spec.setWeight(decimalOrNull(t, "weight"));
                            spec.setValidFrom(textOrNull(t, "validFrom"));
                            spec.setValidUntil(textOrNull(t, "validUntil"));
                            spec.setNote(textOrNull(t, "note"));
                        }
                        if (spec.getCode() != null && !spec.getCode().isBlank()) {
                            addTags.add(spec);
                        }
                    }
                }
                row.setAddTags(addTags);

                List<String> removeTags = new ArrayList<>();
                JsonNode remNode = n.path("removeTags");
                if (remNode.isArray()) {
                    for (JsonNode r : remNode) {
                        if (r.isTextual() && !r.asText().isBlank()) {
                            removeTags.add(r.asText().trim());
                        }
                    }
                }
                row.setRemoveTags(removeTags);

                // Support simplified external heat-list fields: trendTier (S/A/B/NORMAL), heatIndex (0..100), trendNote
                applyTrendShortcut(
                        textOrNull(n, "trendTier"),
                        doubleOrNull(n, "heatIndex"),
                        textOrNull(n, "trendNote"),
                        addTags,
                        removeTags
                );
                rows.add(row);
            }
            return rows;
        } catch (BizException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BizException(ErrorCode.BAD_REQUEST, "JSON 解析失败: " + ex.getMessage());
        }
    }

    private String textOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        String s = v.asText().trim();
        return s.isEmpty() ? null : s;
    }

    private BigDecimal decimalOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        try {
            return new BigDecimal(v.asText().trim());
        } catch (Exception e) {
            return null;
        }
    }

    private Integer intOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        try {
            return Integer.parseInt(v.asText().trim());
        } catch (Exception e) {
            return null;
        }
    }

    private Double doubleOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        try {
            return Double.parseDouble(v.asText().trim());
        } catch (Exception e) {
            return null;
        }
    }

    private Boolean boolOrNull(JsonNode n, String field) {
        JsonNode v = n.path(field);
        if (v.isMissingNode() || v.isNull()) return null;
        return v.asBoolean();
    }

    private void applyTrendShortcut(String trendTierRaw, Double heatIndex, String trendNote,
                                    List<PoiImportRow.TagSpec> addTags, List<String> removeTags) {
        com.qinglv.trip.itinerary.service.scoring.TrendTier tier =
                com.qinglv.trip.itinerary.service.scoring.TrendTier.parse(trendTierRaw);
        if (tier == com.qinglv.trip.itinerary.service.scoring.TrendTier.NORMAL) {
            removeTags.add("VIRAL_CHECKIN");
            return;
        }
        BigDecimal computedWeight = null;
        if (tier != null) {
            computedWeight = tier.weightDecimal();
        } else if (heatIndex != null && heatIndex > 0) {
            computedWeight = com.qinglv.trip.itinerary.service.scoring.TrendTier.weightFromHeatIndex(heatIndex);
        }
        if (computedWeight != null && computedWeight.doubleValue() > 0) {
            PoiImportRow.TagSpec viral = new PoiImportRow.TagSpec();
            viral.setCode("VIRAL_CHECKIN");
            viral.setWeight(computedWeight);
            viral.setNote(trendNote);
            addTags.add(viral);
        }
    }
}
