package com.qinglv.trip.itinerary.service;

import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds a deterministic day-by-day skeleton from stop highlights.
 * Opening hours and ticket info are always marked as "to be verified" (never fabricated).
 */
@Component
public class CityPlanTemplateBuilder {

    public record DayDraft(DayPlan day, List<PlanItem> items) {
    }

    public List<DayDraft> buildDays(CityStop stop, List<String> highlights, Long versionId,
                                    LocalDate arrival, String pace) {
        int dayCount = Math.max(1, stop.getStayNights() == null ? 1 : stop.getStayNights());
        int spotsPerDay = "RELAXED".equals(pace) ? 1 : ("INTENSIVE".equals(pace) ? 3 : 2);
        List<String> spots = highlights.isEmpty() ? List.of(stop.getDisplayName() + "城区漫步") : highlights;

        List<DayDraft> drafts = new ArrayList<>();
        int cursor = 0;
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
            String[] slots = {"09:30", "14:00", "16:30"};
            for (int s = 0; s < spotsPerDay; s++) {
                String name = spots.get(cursor % spots.size());
                cursor++;
                items.add(item(day, seq++, "SPOT", name, slots[s], 120, stop));
                if (s == 0) {
                    items.add(item(day, seq++, "FOOD", "午餐 · 当地特色餐饮（可替换）", "12:00", 60, stop));
                }
            }
            items.add(item(day, seq, "FOOD", "晚餐与夜间休闲（可选）", "18:30", 90, stop));
            items.get(items.size() - 1).setOptionalItem(true);
            drafts.add(new DayDraft(day, items));
        }
        return drafts;
    }

    public List<HotelZone> buildHotelZones(CityStop stop, Long versionId) {
        List<HotelZone> zones = new ArrayList<>();
        zones.add(zone(stop, versionId, "交通枢纽周边", "到离站点方便，适合到达日与离开日", "参考价待查询", "地铁/公交便利", true));
        zones.add(zone(stop, versionId, "核心景区周边", "步行或短途可达主要游玩点", "参考价待查询", "视景区位置而定", false));
        return zones;
    }

    private PlanItem item(DayPlan day, int seq, String type, String title, String start,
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
