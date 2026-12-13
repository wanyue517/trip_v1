package com.qinglv.trip.itinerary.service;

import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Builds closed-loop day-by-day city itineraries anchored to a single optimal HotelAnchor:
 * - Day 1: Arrival Hub -> HotelAnchor (check-in) -> ordered spots/food -> HotelAnchor
 * - Day 2..N-1: HotelAnchor -> ordered spots/food -> HotelAnchor
 * - Day N: HotelAnchor (check-out) -> ordered spots/lunch -> Departure Hub
 * Every consecutive day's start coordinate/location matches the previous day's end location.
 */
@Component
public class CityPlanTemplateBuilder {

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
        int spotsPerDay = "RELAXED".equals(pace) ? 1 : ("INTENSIVE".equals(pace) ? 3 : 2);

        List<KbCityGuideEntry> kbSpots = kbEntries.stream()
                .filter(e -> "SPOT".equals(e.getCategory()) || "REST".equals(e.getCategory()))
                .toList();
        List<KbCityGuideEntry> kbFoods = kbEntries.stream()
                .filter(e -> "FOOD".equals(e.getCategory()))
                .toList();

        HotelAnchor anchor = resolveHotelAnchor(stop, kbEntries, kbSpots, arrivalLeg, departureLeg);

        List<String> fallbackSpots = highlights.isEmpty()
                ? List.of(stop.getDisplayName() + "核心地标探索")
                : highlights;

        // Order KB spots geographically around the hotel anchor so each day flows smoothly
        List<KbCityGuideEntry> orderedSpots = new ArrayList<>(kbSpots);
        orderedSpots.sort(Comparator.comparingDouble(s ->
                distanceSq(anchor.latitude(), anchor.longitude(),
                        s.getLatitude() != null ? s.getLatitude() : anchor.latitude(),
                        s.getLongitude() != null ? s.getLongitude() : anchor.longitude())));

        List<DayDraft> drafts = new ArrayList<>();
        int spotCursor = 0;
        int foodCursor = 0;
        String[] slots = {"10:00", "14:00", "16:30"};

        for (int d = 0; d < dayCount; d++) {
            boolean isFirstDay = (d == 0);
            boolean isLastDay = (d == dayCount - 1);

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

            // 1. START OF DAY (Strictly connected to Arrival Hub on Day 1, or HotelAnchor on Day 2..N)
            if (isFirstDay && arrivalLeg != null && arrivalLeg.getToStation() != null && !arrivalLeg.getToStation().isBlank()) {
                int accessMin = arrivalLeg.getToAccessMin() != null ? arrivalLeg.getToAccessMin() : 30;
                int accessCost = arrivalLeg.getToAccessCost() != null ? arrivalLeg.getToAccessCost().intValue() : 10;
                PlanItem arriveHub = neutralItem(day, seq++, "REST",
                        "抵达 " + arrivalLeg.getToStation(),
                        "08:30", Math.max(20, accessMin), stop);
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

            // 2. MID-DAY SPOTS & FOOD (Quota adjusted if Day 1 has long airport/suburb transfer)
            int daySpotQuota = (isFirstDay && arrivalLeg != null && arrivalLeg.getToAccessMin() != null && arrivalLeg.getToAccessMin() >= 50)
                    ? Math.max(1, spotsPerDay - 1)
                    : spotsPerDay;
            if (isLastDay && departureLeg != null && daySpotQuota > 2) {
                daySpotQuota = 2;
            }

            for (int s = 0; s < daySpotQuota; s++) {
                String slotTime = (isFirstDay && s == 0) ? "10:15" : slots[Math.min(s, slots.length - 1)];
                if (!orderedSpots.isEmpty()) {
                    KbCityGuideEntry entry = orderedSpots.get(spotCursor % orderedSpots.size());
                    spotCursor++;
                    items.add(fromKbEntry(day, seq++, entry, slotTime, stop));
                } else {
                    String name = fallbackSpots.get(spotCursor % fallbackSpots.size());
                    spotCursor++;
                    items.add(neutralItem(day, seq++, "SPOT", name, slotTime, 120, stop));
                }

                if (s == 0) {
                    if (!kbFoods.isEmpty()) {
                        KbCityGuideEntry lunch = kbFoods.get(foodCursor % kbFoods.size());
                        foodCursor++;
                        items.add(fromKbEntry(day, seq++, lunch, "12:15", stop));
                    } else {
                        items.add(neutralItem(day, seq++, "FOOD", "午餐（当地特色）", "12:15", 60, stop));
                    }
                }
            }

            // 3. END OF DAY (Departure Hub on Last Day, or Return to HotelAnchor so Day d+1 starts at exact same spot!)
            if (isLastDay && departureLeg != null && departureLeg.getFromStation() != null && !departureLeg.getFromStation().isBlank()) {
                int accessMin = departureLeg.getFromAccessMin() != null ? departureLeg.getFromAccessMin() : 30;
                int accessCost = departureLeg.getFromAccessCost() != null ? departureLeg.getFromAccessCost().intValue() : 10;
                PlanItem hubDepart = neutralItem(day, seq, "REST",
                        "前往 " + departureLeg.getFromStation(),
                        "17:30", Math.max(30, accessMin), stop);
                hubDepart.setNotes("前往枢纽出发，市内约 " + accessMin + " 分钟，估算 ¥" + accessCost);
                if (departureLeg.getFromHubLat() != null && departureLeg.getFromHubLng() != null) {
                    hubDepart.setLatitude(departureLeg.getFromHubLat());
                    hubDepart.setLongitude(departureLeg.getFromHubLng());
                }
                items.add(hubDepart);
            } else {
                PlanItem dinner;
                if (kbFoods.size() > 1) {
                    KbCityGuideEntry dinnerKb = kbFoods.get(foodCursor % kbFoods.size());
                    foodCursor++;
                    dinner = fromKbEntry(day, seq++, dinnerKb, "18:30", stop);
                } else {
                    dinner = neutralItem(day, seq++, "FOOD", "晚餐（可选）", "18:30", 75, stop);
                }
                dinner.setOptionalItem(true);
                items.add(dinner);

                items.add(hotelAnchorItem(day, seq, "返回 " + anchor.name(), "20:30", 20,
                        "结束当日行程返回住宿点（次日由此出发）", anchor, stop));
            }

            drafts.add(new DayDraft(day, items));
        }
        return drafts;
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

    private PlanItem fromKbEntry(DayPlan day, int seq, KbCityGuideEntry entry, String start, CityStop stop) {
        PlanItem it = new PlanItem();
        it.setId(IdGenerator.nextId());
        it.setDayPlanId(day.getId());
        it.setItemKey("it_" + it.getId());
        it.setSeq(seq);
        it.setType(entry.getCategory());
        it.setTitle(entry.getTitle());
        it.setPlaceRef(stop.getDisplayName());
        it.setStartsAt(start);
        it.setDurationMin(entry.getDurationMin() == null ? 120 : entry.getDurationMin());
        it.setTicketInfo(entry.getTicketInfo() != null && !entry.getTicketInfo().isBlank()
                ? entry.getTicketInfo() : "票价以现场或官方为准");
        it.setOpenHoursStatus(entry.getOpenHoursStatus() != null && !entry.getOpenHoursStatus().isBlank()
                ? entry.getOpenHoursStatus() : "开放时间待核实");
        it.setNotes(entry.getSummary() != null ? entry.getSummary() : "");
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
