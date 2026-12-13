package com.qinglv.trip.itinerary.service;

import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds day-by-day plans primarily from database knowledge-base entries (admin imported),
 * falling back to neutral structural slots from stop highlights when the KB has no entries for a city.
 */
@Component
public class CityPlanTemplateBuilder {

    public record DayDraft(DayPlan day, List<PlanItem> items) {
    }

    public List<DayDraft> buildDays(CityStop stop, List<String> highlights, List<KbCityGuideEntry> kbEntries,
                                    Long versionId, LocalDate arrival, String pace) {
        int dayCount = Math.max(1, stop.getStayNights() == null ? 1 : stop.getStayNights());
        int spotsPerDay = "RELAXED".equals(pace) ? 1 : ("INTENSIVE".equals(pace) ? 3 : 2);

        List<KbCityGuideEntry> kbSpots = kbEntries.stream()
                .filter(e -> "SPOT".equals(e.getCategory()) || "REST".equals(e.getCategory()))
                .toList();
        List<KbCityGuideEntry> kbFoods = kbEntries.stream()
                .filter(e -> "FOOD".equals(e.getCategory()))
                .toList();

        List<String> fallbackSpots = highlights.isEmpty()
                ? List.of(stop.getDisplayName() + "自由探索")
                : highlights;

        List<DayDraft> drafts = new ArrayList<>();
        int spotCursor = 0;
        int foodCursor = 0;
        String[] slots = {"09:30", "14:00", "16:30"};

        for (int d = 0; d < dayCount; d++) {
            DayPlan day = new DayPlan();
            day.setId(IdGenerator.nextId());
            day.setTripVersionId(versionId);
            day.setNodeKey(stop.getNodeKey());
            day.setDayIndex(d + 1);
            day.setLocalDate(arrival == null ? null : arrival.plusDays(d));
            day.setSummary(stop.getDisplayName() + " 第" + (d + 1) + "天");
            day.setAvailableFrom("RELAXED".equals(pace) ? "10:00" : "09:00");
            day.setAvailableTo("21:00");

            List<PlanItem> items = new ArrayList<>();
            int seq = 1;
            for (int s = 0; s < spotsPerDay; s++) {
                if (!kbSpots.isEmpty()) {
                    KbCityGuideEntry entry = kbSpots.get(spotCursor % kbSpots.size());
                    spotCursor++;
                    items.add(fromKbEntry(day, seq++, entry, slots[s], stop));
                } else {
                    String name = fallbackSpots.get(spotCursor % fallbackSpots.size());
                    spotCursor++;
                    items.add(neutralItem(day, seq++, "SPOT", name, slots[s], 120, stop));
                }

                if (s == 0) {
                    if (!kbFoods.isEmpty()) {
                        KbCityGuideEntry lunch = kbFoods.get(foodCursor % kbFoods.size());
                        foodCursor++;
                        items.add(fromKbEntry(day, seq++, lunch, "12:00", stop));
                    } else {
                        items.add(neutralItem(day, seq++, "FOOD", "午餐（待补充）", "12:00", 60, stop));
                    }
                }
            }

            PlanItem dinner;
            if (kbFoods.size() > 1) {
                KbCityGuideEntry dinnerKb = kbFoods.get(foodCursor % kbFoods.size());
                foodCursor++;
                dinner = fromKbEntry(day, seq, dinnerKb, "18:30", stop);
            } else {
                dinner = neutralItem(day, seq, "FOOD", "晚餐与自由活动（可选）", "18:30", 90, stop);
            }
            dinner.setOptionalItem(true);
            items.add(dinner);
            drafts.add(new DayDraft(day, items));
        }
        return drafts;
    }

    public List<HotelZone> buildHotelZones(CityStop stop, List<KbCityGuideEntry> kbEntries, Long versionId) {
        List<KbCityGuideEntry> kbZones = kbEntries.stream()
                .filter(e -> "HOTEL_ZONE".equals(e.getCategory()))
                .toList();
        if (!kbZones.isEmpty()) {
            return kbZones.stream().map(e -> zone(
                    stop,
                    versionId,
                    e.getTitle(),
                    e.getSummary() != null && !e.getSummary().isBlank() ? e.getSummary() : "知识库推荐住宿片区",
                    e.getPriceRange() != null && !e.getPriceRange().isBlank() ? e.getPriceRange() : "参考价待查询",
                    e.getTransitConvenience() != null && !e.getTransitConvenience().isBlank()
                            ? e.getTransitConvenience() : "公共交通可达",
                    Boolean.TRUE.equals(e.getRecommended())
            )).toList();
        }
        return List.of(
                zone(stop, versionId, "交通枢纽周边", "便于到达与返程衔接", "参考价待查询", "地铁/公交便利", true),
                zone(stop, versionId, "主要游览片区周边", "缩短市内往返通勤时间", "参考价待查询", "视具体位置而定", false)
        );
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
        it.setDurationMin(entry.getDurationMin() == null ? 90 : entry.getDurationMin());
        it.setTicketInfo(entry.getTicketInfo() != null ? entry.getTicketInfo() : "票价待核实");
        it.setOpenHoursStatus(entry.getOpenHoursStatus() != null ? entry.getOpenHoursStatus() : "开放时间待核实");
        it.setNotes(entry.getSummary());
        it.setLocked(false);
        it.setOptionalItem(false);
        it.setLatitude(entry.getLatitude() != null ? entry.getLatitude() : stop.getLatitude());
        it.setLongitude(entry.getLongitude() != null ? entry.getLongitude() : stop.getLongitude());
        return it;
    }

    private PlanItem neutralItem(DayPlan day, int seq, String type, String title, String start,
                                 int duration, CityStop stop) {
        PlanItem it = new PlanItem();
        it.setId(IdGenerator.nextId());
        it.setDayPlanId(day.getId());
        it.setItemKey("it_" + it.getId());
        it.setSeq(seq);
        it.setType(type);
        it.setTitle(title);
        it.setPlaceRef(stop.getDisplayName());
        it.setStartsAt(start);
        it.setDurationMin(duration);
        it.setTicketInfo("票价待核实");
        it.setOpenHoursStatus("开放时间待核实，出发前请查看官方渠道");
        it.setLocked(false);
        it.setOptionalItem(false);
        it.setLatitude(stop.getLatitude());
        it.setLongitude(stop.getLongitude());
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
}
