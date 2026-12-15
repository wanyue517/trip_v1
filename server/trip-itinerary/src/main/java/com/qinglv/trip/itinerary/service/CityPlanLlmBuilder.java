package com.qinglv.trip.itinerary.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.infrastructure.gateway.ModelGateway;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Optional LLM-backed city guide builder.
 * Returns empty when live AI is not configured or response cannot be parsed,
 * allowing CityPlanService to fall back cleanly to CityPlanTemplateBuilder.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CityPlanLlmBuilder {

    private final ModelGateway modelGateway;
    private final ObjectMapper objectMapper;

    public record GeneratedPlan(List<CityPlanTemplateBuilder.DayDraft> days, List<HotelZone> zones) {
    }

    public Optional<GeneratedPlan> tryBuild(CityStop stop, List<String> highlights, Long versionId,
                                            LocalDate arrival, String pace,
                                            TransportLeg arrivalLeg, TransportLeg departureLeg) {
        if (!modelGateway.isLiveConfigured()) {
            return Optional.empty();
        }
        int dayCount = Math.max(1, stop.getStayNights() == null ? 1 : stop.getStayNights());
        String systemPrompt = "Return strict JSON with keys 'days' and 'hotelZones'. "
                + "Each day has summary, items[{type(SPOT|REST),title,startsAt,durationMin,notes,optional}]. "
                + "Plan ONLY geographically coherent sightseeing spots (SPOT) and hub transfers (REST). "
                + "DO NOT schedule meals/breakfast/lunch/dinner items; users decide when and where to eat freely. "
                + "Each hotelZone has zoneName, reason, priceRange, transitConvenience, recommended. "
                + "Never fabricate exact ticket prices or opening hours; mark them as to be verified.";
        String arrivalInfo = arrivalLeg != null && arrivalLeg.getToStation() != null
                ? arrivalLeg.getToStation() + " (city access ~" + (arrivalLeg.getToAccessMin() != null ? arrivalLeg.getToAccessMin() : 30) + "m)"
                : "Unspecified";
        String departureInfo = departureLeg != null && departureLeg.getFromStation() != null
                ? departureLeg.getFromStation() + " (city access ~" + (departureLeg.getFromAccessMin() != null ? departureLeg.getFromAccessMin() : 30) + "m)"
                : "Unspecified";
        String userPrompt = String.format(
                "City: %s, Days: %d, Pace: %s, Highlights: %s, ArrivalHub: %s, DepartureHub: %s. Output Chinese JSON.",
                stop.getDisplayName(), dayCount, pace == null ? "MODERATE" : pace, highlights, arrivalInfo, departureInfo);

        Optional<String> raw = modelGateway.generateJson(systemPrompt, userPrompt);
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            JsonNode root = objectMapper.readTree(raw.get());
            JsonNode daysNode = root.path("days");
            if (!daysNode.isArray() || daysNode.isEmpty()) {
                return Optional.empty();
            }
            List<CityPlanTemplateBuilder.DayDraft> drafts = new ArrayList<>();
            int idx = 0;
            for (JsonNode dNode : daysNode) {
                idx++;
                DayPlan day = new DayPlan();
                day.setId(IdGenerator.nextId());
                day.setTripVersionId(versionId);
                day.setNodeKey(stop.getNodeKey());
                day.setDayIndex(idx);
                day.setLocalDate(arrival == null ? null : arrival.plusDays(idx - 1));
                day.setSummary(dNode.path("summary").asText(stop.getDisplayName() + " 第" + idx + "天"));
                day.setAvailableFrom("09:00");
                day.setAvailableTo("21:00");

                List<PlanItem> items = new ArrayList<>();
                int seq = 1;
                for (JsonNode iNode : dNode.path("items")) {
                    String title = iNode.path("title").asText("").trim();
                    String itemType = normalizeType(iNode.path("type").asText("SPOT"));
                    if (title.isEmpty() || "FOOD".equals(itemType) || isMealTitle(title)) {
                        continue;
                    }
                    PlanItem it = new PlanItem();
                    it.setId(IdGenerator.nextId());
                    it.setDayPlanId(day.getId());
                    it.setItemKey("it_" + it.getId());
                    it.setSeq(seq++);
                    it.setType(itemType);
                    it.setTitle(title);
                    it.setPlaceRef(stop.getDisplayName());
                    it.setStartsAt(iNode.path("startsAt").asText("10:00"));
                    it.setDurationMin(Math.max(30, iNode.path("durationMin").asInt(90)));
                    it.setTicketInfo("票价待核实");
                    it.setOpenHoursStatus("开放时间待核实，出发前请查看官方渠道");
                    it.setNotes(iNode.path("notes").asText(""));
                    it.setLatitude(stop.getLatitude());
                    it.setLongitude(stop.getLongitude());
                    it.setLocked(false);
                    it.setOptionalItem(iNode.path("optional").asBoolean(false));
                    items.add(it);
                }
                if (!items.isEmpty()) {
                    drafts.add(new CityPlanTemplateBuilder.DayDraft(day, items));
                }
            }
            if (drafts.isEmpty()) {
                return Optional.empty();
            }

            List<HotelZone> zones = new ArrayList<>();
            for (JsonNode zNode : root.path("hotelZones")) {
                String zName = zNode.path("zoneName").asText("").trim();
                if (zName.isEmpty()) {
                    continue;
                }
                HotelZone z = new HotelZone();
                z.setId(IdGenerator.nextId());
                z.setTripVersionId(versionId);
                z.setNodeKey(stop.getNodeKey());
                z.setZoneName(zName);
                z.setReason(zNode.path("reason").asText("交通便利"));
                z.setPriceRange(zNode.path("priceRange").asText("参考价待查询"));
                z.setTransitConvenience(zNode.path("transitConvenience").asText("地铁/公交可达"));
                z.setRecommended(zNode.path("recommended").asBoolean(zones.isEmpty()));
                zones.add(z);
            }
            return Optional.of(new GeneratedPlan(drafts, zones));
        } catch (Exception ex) {
            log.warn("Failed to parse LLM city guide JSON for {}, falling back to template: {}",
                    stop.getDisplayName(), ex.getMessage());
            return Optional.empty();
        }
    }

    private String normalizeType(String raw) {
        String upper = raw == null ? "SPOT" : raw.trim().toUpperCase();
        return switch (upper) {
            case "FOOD", "REST", "HOTEL" -> upper;
            default -> "SPOT";
        };
    }

    private boolean isMealTitle(String title) {
        if (title == null || title.isBlank()) return false;
        return title.contains("早餐") || title.contains("早饭")
                || title.contains("午餐") || title.contains("午饭")
                || title.contains("晚餐") || title.contains("晚饭")
                || title.contains("宵夜") || title.contains("用餐")
                || title.contains("吃饭");
    }
}
