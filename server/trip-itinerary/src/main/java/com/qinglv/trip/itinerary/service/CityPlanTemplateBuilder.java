package com.qinglv.trip.itinerary.service;

import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.service.scoring.PlanningContext;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import com.qinglv.trip.itinerary.service.scoring.PoiType;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds closed-loop day-by-day city itineraries anchored to a single optimal HotelAnchor,
 * powered by Two-Stage Context-Aware POI Scoring:
 * - Stage 1 (Day-Level): Filters out closed/HARD_BLOCK POIs on that date and ranks by weather/holiday/season/decay score.
 * - Stage 2 (Slot-Level): Assigns each day's selected POIs to optimal time slots (MORNING/LUNCH/AFTERNOON/EVENING/DINNER/NIGHT)
 *   so FOOD_LANDMARK gravitates to meal times, SUNSET_SPOT to evening, and NIGHT_VIEW to night.
 */
@Component
@RequiredArgsConstructor
public class CityPlanTemplateBuilder {

    private final PoiContextScoringEngine scoringEngine;
    private final JsonCodec jsonCodec;

    private record TimeSlotDef(String code, String startTime) {
    }

    private static final List<TimeSlotDef> CANDIDATE_SLOTS = List.of(
            new TimeSlotDef("MORNING", "09:30"),
            new TimeSlotDef("LUNCH", "12:00"),
            new TimeSlotDef("AFTERNOON", "14:00"),
            new TimeSlotDef("EVENING", "17:30"),
            new TimeSlotDef("DINNER", "18:30"),
            new TimeSlotDef("NIGHT", "19:30")
    );

    public record DayDraft(DayPlan day, List<PlanItem> items) {
    }

    public record HotelAnchor(
            String name,
            double latitude,
            double longitude,
            String transitSummary,
            String priceRange
    ) {
    }

    public List<DayDraft> buildDays(CityStop stop, List<String> highlights, List<KbCityGuideEntry> kbEntries,
                                    Long versionId, LocalDate arrival, String pace,
                                    TransportLeg arrivalLeg, TransportLeg departureLeg) {
        int dayCount = Math.max(1, stop.getStayNights() == null ? 1 : stop.getStayNights());
        int spotsPerDay = "RELAXED".equals(pace) ? 2 : ("INTENSIVE".equals(pace) ? 4 : 3);

        // Visitable POIs: 7 visitable types (including FOOD_LANDMARK check-ins, excluding ANCHOR / HOTEL_ZONE)
        List<KbCityGuideEntry> visitablePois = kbEntries.stream()
                .filter(e -> !"HOTEL_ZONE".equalsIgnoreCase(e.getCategory()))
                .filter(e -> {
                    String type = PoiType.normalize(e.getPoiType(), e.getCategory());
                    return PoiType.VISITABLE_TYPES.contains(type);
                })
                .toList();

        HotelAnchor anchor = resolveHotelAnchor(stop, kbEntries, visitablePois, arrivalLeg, departureLeg);
        PoiContextScoringEngine.TagSnapshot tagSnapshot = scoringEngine.loadTagSnapshot(visitablePois);
        Long cityId = visitablePois.stream()
                .map(KbCityGuideEntry::getCityId)
                .filter(id -> id != null && id > 0)
                .findFirst()
                .orElse(null);

        List<String> fallbackSpots = highlights.isEmpty()
                ? List.of(stop.getDisplayName() + "核心地标探索")
                : highlights;

        Set<Long> usedPoiIds = new HashSet<>();
        int fallbackCursor = 0;
        List<DayDraft> drafts = new ArrayList<>();

        for (int d = 0; d < dayCount; d++) {
            boolean isFirstDay = (d == 0);
            boolean isLastDay = (d == dayCount - 1);
            LocalDate dayDate = arrival == null ? LocalDate.now().plusDays(d) : arrival.plusDays(d);

            DayPlan day = new DayPlan();
            day.setId(IdGenerator.nextId());
            day.setTripVersionId(versionId);
            day.setNodeKey(stop.getNodeKey());
            day.setDayIndex(d + 1);
            day.setLocalDate(arrival == null ? null : arrival.plusDays(d));
            day.setSummary(stop.getDisplayName() + " 第" + (d + 1) + "天");
            day.setAvailableFrom("RELAXED".equals(pace) ? "09:30" : "08:30");
            day.setAvailableTo("21:00");

            List<PlanItem> items = new ArrayList<>();
            int seq = 1;

            // 1. START OF DAY
            if (isFirstDay && arrivalLeg != null && arrivalLeg.getToStation() != null && !arrivalLeg.getToStation().isBlank()) {
                int accessMin = arrivalLeg.getToAccessMin() != null ? arrivalLeg.getToAccessMin() : 30;
                int accessCost = arrivalLeg.getToAccessCost() != null ? arrivalLeg.getToAccessCost().intValue() : 10;
                PlanItem arriveHub = neutralItem(day, seq++, "REST",
                        "抵达 " + arrivalLeg.getToStation(),
                        "08:30", Math.max(20, accessMin), stop);
                arriveHub.setPoiType(PoiType.ANCHOR.name());
                arriveHub.setNotes("进城前往酒店约 " + accessMin + " 分钟，估算 ¥" + accessCost);
                if (arrivalLeg.getToHubLat() != null && arrivalLeg.getToHubLng() != null) {
                    arriveHub.setLatitude(arrivalLeg.getToHubLat());
                    arriveHub.setLongitude(arrivalLeg.getToHubLng());
                }
                items.add(arriveHub);

                PlanItem checkIn = hotelAnchorItem(day, seq++, "入住 " + anchor.name(), "09:15", 30,
                        "寄存行李与休整，后续每日由此往返", anchor, stop);
                items.add(checkIn);
            } else {
                String startTitle = isLastDay ? ("退房出发 · " + anchor.name()) : ("出发 · " + anchor.name());
                String startNotes = isLastDay ? "办理退房并寄存/携带行李" : "从固定住宿点出发，顺路游览";
                items.add(hotelAnchorItem(day, seq++, startTitle, "09:00", 15, startNotes, anchor, stop));
            }

            // 2. STAGE 1 (Day-Level): Score & filter POIs for this specific date (weather, holiday, closed_rules, decay)
            int daySpotQuota = (isFirstDay && arrivalLeg != null && arrivalLeg.getToAccessMin() != null && arrivalLeg.getToAccessMin() >= 50)
                    ? Math.max(1, spotsPerDay - 1)
                    : spotsPerDay;
            if (isLastDay && departureLeg != null && daySpotQuota > 2) {
                daySpotQuota = 2;
            }

            PlanningContext dayCtx = scoringEngine.buildDayContext(cityId, dayDate, Set.of());
            List<KbCityGuideEntry> dayCandidates = new ArrayList<>();
            Map<KbCityGuideEntry, Double> dayScores = new LinkedHashMap<>();

            for (KbCityGuideEntry poi : visitablePois) {
                if (poi.getId() != null && usedPoiIds.contains(poi.getId())) {
                    continue;
                }
                PoiContextScoringEngine.PoiScoreResult result = scoringEngine.score(poi, tagSnapshot, dayCtx);
                if (result.blocked()) {
                    continue;
                }
                double distPenalty = Math.min(10.0, Math.sqrt(distanceSq(
                        anchor.latitude(), anchor.longitude(),
                        poi.getLatitude() != null ? poi.getLatitude() : anchor.latitude(),
                        poi.getLongitude() != null ? poi.getLongitude() : anchor.longitude())) * 12.0);
                dayScores.put(poi, result.score() - distPenalty);
                dayCandidates.add(poi);
            }
            dayCandidates.sort(Comparator.comparingDouble((KbCityGuideEntry p) -> dayScores.getOrDefault(p, 0.0)).reversed());

            List<KbCityGuideEntry> selectedForDay = new ArrayList<>();
            int foodLandmarkCount = 0;
            for (KbCityGuideEntry candidate : dayCandidates) {
                if (selectedForDay.size() >= daySpotQuota) {
                    break;
                }
                String normalizedType = PoiType.normalize(candidate.getPoiType(), candidate.getCategory());
                // At most 1 FOOD_LANDMARK per day so itinerary remains attraction-first
                if (PoiType.FOOD_LANDMARK.name().equals(normalizedType)) {
                    if (foodLandmarkCount >= 1) {
                        continue;
                    }
                    foodLandmarkCount++;
                }
                selectedForDay.add(candidate);
                if (candidate.getId() != null) {
                    usedPoiIds.add(candidate.getId());
                }
            }

            // 3. STAGE 2 (Slot-Level): Assign selected POIs to optimal time slots (e.g. FOOD_LANDMARK -> LUNCH/DINNER, NIGHT_VIEW -> NIGHT)
            if (!selectedForDay.isEmpty()) {
                List<TimeSlotDef> allowedSlots = isLastDay && departureLeg != null
                        ? List.of(CANDIDATE_SLOTS.get(0), CANDIDATE_SLOTS.get(1), CANDIDATE_SLOTS.get(2))
                        : CANDIDATE_SLOTS;
                Map<TimeSlotDef, KbCityGuideEntry> slotAssignments = assignOptimalSlots(selectedForDay, allowedSlots, tagSnapshot, dayCtx);
                for (TimeSlotDef slot : allowedSlots) {
                    KbCityGuideEntry assigned = slotAssignments.get(slot);
                    if (assigned != null) {
                        PoiContextScoringEngine.PoiScoreResult slotScore = scoringEngine.score(assigned, tagSnapshot, dayCtx.withTimeSlot(slot.code()));
                        String startTime = (isFirstDay && seq <= 3 && "09:30".equals(slot.startTime())) ? "10:15" : slot.startTime();
                        items.add(fromKbEntry(day, seq++, assigned, startTime, stop, slotScore.badges()));
                    }
                }
            } else {
                String[] fallbackTimes = {"10:00", "14:00", "16:30"};
                for (int s = 0; s < Math.min(daySpotQuota, fallbackTimes.length); s++) {
                    String name = fallbackSpots.get(fallbackCursor % fallbackSpots.size());
                    fallbackCursor++;
                    items.add(neutralItem(day, seq++, "SPOT", name, fallbackTimes[s], 120, stop));
                }
            }

            // 4. END OF DAY
            if (isLastDay && departureLeg != null && departureLeg.getFromStation() != null && !departureLeg.getFromStation().isBlank()) {
                int accessMin = departureLeg.getFromAccessMin() != null ? departureLeg.getFromAccessMin() : 30;
                int accessCost = departureLeg.getFromAccessCost() != null ? departureLeg.getFromAccessCost().intValue() : 10;
                PlanItem hubDepart = neutralItem(day, seq, "REST",
                        "前往 " + departureLeg.getFromStation(),
                        "17:30", Math.max(30, accessMin), stop);
                hubDepart.setPoiType(PoiType.ANCHOR.name());
                hubDepart.setNotes("前往枢纽出发，市内约 " + accessMin + " 分钟，估算 ¥" + accessCost);
                if (departureLeg.getFromHubLat() != null && departureLeg.getFromHubLng() != null) {
                    hubDepart.setLatitude(departureLeg.getFromHubLat());
                    hubDepart.setLongitude(departureLeg.getFromHubLng());
                }
                items.add(hubDepart);
            } else {
                items.add(hotelAnchorItem(day, seq, "返回 " + anchor.name(), "20:30", 20,
                        "结束当日游览返回住宿点（次日由此出发）", anchor, stop));
            }

            drafts.add(new DayDraft(day, items));
        }
        return drafts;
    }

    private Map<TimeSlotDef, KbCityGuideEntry> assignOptimalSlots(List<KbCityGuideEntry> pois,
                                                                   List<TimeSlotDef> slots,
                                                                   PoiContextScoringEngine.TagSnapshot snapshot,
                                                                   PlanningContext dayCtx) {
        Map<TimeSlotDef, KbCityGuideEntry> assigned = new LinkedHashMap<>();
        Set<TimeSlotDef> usedSlots = new HashSet<>();
        // Prioritize POIs with stronger time-slot preferences (e.g. FOOD_LANDMARK, NIGHT_VIEW, SUNSET_SPOT) first
        List<KbCityGuideEntry> sortedByPreference = new ArrayList<>(pois);
        sortedByPreference.sort(Comparator.comparingDouble((KbCityGuideEntry poi) -> {
            double max = Double.NEGATIVE_INFINITY;
            double min = Double.POSITIVE_INFINITY;
            for (TimeSlotDef slot : slots) {
                double sc = scoringEngine.score(poi, snapshot, dayCtx.withTimeSlot(slot.code())).score();
                if (sc > max) max = sc;
                if (sc < min) min = sc;
            }
            return max - min;
        }).reversed());

        for (KbCityGuideEntry poi : sortedByPreference) {
            TimeSlotDef bestSlot = null;
            double bestScore = Double.NEGATIVE_INFINITY;
            for (TimeSlotDef slot : slots) {
                if (usedSlots.contains(slot)) {
                    continue;
                }
                double sc = scoringEngine.score(poi, snapshot, dayCtx.withTimeSlot(slot.code())).score();
                if (sc > bestScore) {
                    bestScore = sc;
                    bestSlot = slot;
                }
            }
            if (bestSlot != null) {
                usedSlots.add(bestSlot);
                assigned.put(bestSlot, poi);
            }
        }
        return assigned;
    }

    public List<HotelZone> buildHotelZones(CityStop stop, List<KbCityGuideEntry> kbEntries, Long versionId, TransportLeg arrivalLeg) {
        List<KbCityGuideEntry> kbZones = kbEntries.stream()
                .filter(e -> "HOTEL_ZONE".equals(e.getCategory()))
                .toList();
        if (!kbZones.isEmpty()) {
            return kbZones.stream().map(e -> zone(
                    stop,
                    versionId,
                    e.getTitle(),
                    e.getSummary() != null && !e.getSummary().isBlank() ? e.getSummary() : "精选高性价比住宿片区",
                    e.getPriceRange() != null && !e.getPriceRange().isBlank() ? e.getPriceRange() : "参考价待查询",
                    e.getTransitConvenience() != null && !e.getTransitConvenience().isBlank()
                            ? e.getTransitConvenience() : "公共交通可达",
                    Boolean.TRUE.equals(e.getRecommended())
            )).toList();
        }
        HotelAnchor anchor = resolveHotelAnchor(stop, kbEntries,
                kbEntries.stream().filter(e -> "SPOT".equals(e.getCategory())).toList(),
                arrivalLeg, null);
        return List.of(
                zone(stop, versionId, anchor.name(), "综合景点重心与交通枢纽的最优固定住宿片区", anchor.priceRange(), anchor.transitSummary(), true),
                zone(stop, versionId, stop.getDisplayName() + "核心商圈", "夜生活与餐饮集中，逛吃便利", "参考价待查询", "地铁/公交直达", false)
        );
    }

    /**
     * Computes the optimal fixed HotelAnchor for a city:
     * 1) Prefer DB HOTEL_ZONE with coordinates (recommended=true first).
     * 2) Otherwise compute a weighted geographic centroid: 75% city spots + 25% arrival/departure hub.
     */
    public HotelAnchor resolveHotelAnchor(CityStop stop,
                                          List<KbCityGuideEntry> kbEntries,
                                          List<KbCityGuideEntry> kbSpots,
                                          TransportLeg arrivalLeg,
                                          TransportLeg departureLeg) {
        double baseLat = stop.getLatitude() != null ? stop.getLatitude() : 34.3416;
        double baseLng = stop.getLongitude() != null ? stop.getLongitude() : 108.9398;

        // 0) User's own booked hotel takes absolute priority!
        if (stop.getCustomHotelName() != null && !stop.getCustomHotelName().isBlank()) {
            double lat = stop.getCustomHotelLat() != null ? stop.getCustomHotelLat() : baseLat;
            double lng = stop.getCustomHotelLng() != null ? stop.getCustomHotelLng() : baseLng;
            return new HotelAnchor(stop.getCustomHotelName().trim(), lat, lng, "已绑定我的真实酒店", "已预订");
        }

        KbCityGuideEntry dbZone = kbEntries.stream()
                .filter(e -> "HOTEL_ZONE".equals(e.getCategory()))
                .sorted(Comparator.comparing((KbCityGuideEntry e) -> Boolean.TRUE.equals(e.getRecommended())).reversed())
                .findFirst()
                .orElse(null);

        if (dbZone != null) {
            double lat = dbZone.getLatitude() != null ? dbZone.getLatitude() : baseLat;
            double lng = dbZone.getLongitude() != null ? dbZone.getLongitude() : baseLng;
            String transit = dbZone.getTransitConvenience() != null && !dbZone.getTransitConvenience().isBlank()
                    ? dbZone.getTransitConvenience() : "地铁/公交直达";
            String price = dbZone.getPriceRange() != null && !dbZone.getPriceRange().isBlank()
                    ? dbZone.getPriceRange() : "¥220-380/晚";
            return new HotelAnchor(dbZone.getTitle(), lat, lng, transit, price);
        }

        // Compute weighted centroid: 75% spots + 25% arrival/departure hub
        double spotLatSum = 0.0;
        double spotLngSum = 0.0;
        int spotCount = 0;
        for (KbCityGuideEntry s : kbSpots) {
            if (s.getLatitude() != null && s.getLongitude() != null) {
                spotLatSum += s.getLatitude();
                spotLngSum += s.getLongitude();
                spotCount++;
            }
        }
        double spotLat = spotCount > 0 ? (spotLatSum / spotCount) : baseLat;
        double spotLng = spotCount > 0 ? (spotLngSum / spotCount) : baseLng;

        Double hubLat = arrivalLeg != null && arrivalLeg.getToHubLat() != null
                ? arrivalLeg.getToHubLat()
                : (departureLeg != null ? departureLeg.getFromHubLat() : null);
        Double hubLng = arrivalLeg != null && arrivalLeg.getToHubLng() != null
                ? arrivalLeg.getToHubLng()
                : (departureLeg != null ? departureLeg.getFromHubLng() : null);

        double anchorLat = (hubLat != null) ? (spotLat * 0.75 + hubLat * 0.25) : spotLat;
        double anchorLng = (hubLng != null) ? (spotLng * 0.75 + hubLng * 0.25) : spotLng;

        String hubTransit = (arrivalLeg != null && arrivalLeg.getToStation() != null)
                ? arrivalLeg.getToStation() + "直达约" + (arrivalLeg.getToAccessMin() != null ? arrivalLeg.getToAccessMin() : 25) + "分"
                : "核心地铁沿线";
        String zoneName = (arrivalLeg != null && arrivalLeg.getToStation() != null)
                ? stop.getDisplayName() + "中心酒店片区（" + arrivalLeg.getToStation() + "直达）"
                : stop.getDisplayName() + "核心推荐住宿片区";

        return new HotelAnchor(zoneName, anchorLat, anchorLng, hubTransit, "¥220-380/晚");
    }

    private PlanItem hotelAnchorItem(DayPlan day, int seq, String title, String start, int durationMin,
                                     String notes, HotelAnchor anchor, CityStop stop) {
        PlanItem it = new PlanItem();
        it.setId(IdGenerator.nextId());
        it.setDayPlanId(day.getId());
        it.setItemKey("it_" + it.getId());
        it.setSeq(seq);
        it.setType("HOTEL");
        it.setTitle(title);
        it.setPlaceRef(anchor.name());
        it.setStartsAt(start);
        it.setDurationMin(durationMin);
        it.setTicketInfo(anchor.priceRange());
        it.setOpenHoursStatus(anchor.transitSummary());
        it.setNotes(notes);
        it.setLatitude(anchor.latitude());
        it.setLongitude(anchor.longitude());
        it.setLocked(false);
        it.setOptionalItem(false);
        return it;
    }

    private PlanItem fromKbEntry(DayPlan day, int seq, KbCityGuideEntry entry, String start, CityStop stop,
                                 List<PlanItemVO.TagBadgeVO> badges) {
        PlanItem it = new PlanItem();
        it.setId(IdGenerator.nextId());
        it.setDayPlanId(day.getId());
        it.setItemKey("it_" + it.getId());
        it.setSeq(seq);
        String poiType = PoiType.normalize(entry.getPoiType(), entry.getCategory());
        it.setType(PoiType.FOOD_LANDMARK.name().equals(poiType) ? "SPOT" : (entry.getCategory() != null ? entry.getCategory() : "SPOT"));
        it.setPoiType(poiType);
        it.setTitle(entry.getTitle());
        it.setPlaceRef(stop.getDisplayName());
        it.setStartsAt(start);
        it.setDurationMin(entry.getDurationMin() == null ? 120 : entry.getDurationMin());
        it.setTicketInfo(entry.getTicketInfo() != null && !entry.getTicketInfo().isBlank()
                ? entry.getTicketInfo() : "票价以现场或官方为准");
        it.setOpenHoursStatus(entry.getOpenHoursStatus() != null && !entry.getOpenHoursStatus().isBlank()
                ? entry.getOpenHoursStatus() : "开放时间待核实");
        it.setNotes(entry.getSummary() != null ? entry.getSummary() : "");
        if (badges != null && !badges.isEmpty()) {
            it.setTagsJson(jsonCodec.toJson(badges));
        }
        it.setLatitude(entry.getLatitude() != null ? entry.getLatitude() : stop.getLatitude());
        it.setLongitude(entry.getLongitude() != null ? entry.getLongitude() : stop.getLongitude());
        it.setLocked(false);
        it.setOptionalItem(false);
        return it;
    }

    private PlanItem neutralItem(DayPlan day, int seq, String type, String title, String start, int durationMin, CityStop stop) {
        PlanItem it = new PlanItem();
        it.setId(IdGenerator.nextId());
        it.setDayPlanId(day.getId());
        it.setItemKey("it_" + it.getId());
        it.setSeq(seq);
        it.setType(type);
        it.setTitle(title);
        it.setPlaceRef(stop.getDisplayName());
        it.setStartsAt(start);
        it.setDurationMin(durationMin);
        it.setTicketInfo("待核实");
        it.setOpenHoursStatus("出发前请核实实时开放与营业状态");
        it.setNotes("");
        it.setLatitude(stop.getLatitude());
        it.setLongitude(stop.getLongitude());
        it.setLocked(false);
        it.setOptionalItem(false);
        return it;
    }

    private HotelZone zone(CityStop stop, Long versionId, String name, String reason,
                           String price, String transit, boolean recommended) {
        HotelZone z = new HotelZone();
        z.setId(IdGenerator.nextId());
        z.setTripVersionId(versionId);
        z.setNodeKey(stop.getNodeKey());
        z.setZoneName(name);
        z.setReason(reason);
        z.setPriceRange(price);
        z.setTransitConvenience(transit);
        z.setRecommended(recommended);
        return z;
    }

    private double distanceSq(double lat1, double lng1, double lat2, double lng2) {
        double dLat = lat1 - lat2;
        double dLng = lng1 - lng2;
        return dLat * dLat + dLng * dLng;
    }
}
