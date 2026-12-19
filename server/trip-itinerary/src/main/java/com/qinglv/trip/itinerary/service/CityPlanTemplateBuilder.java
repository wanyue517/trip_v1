package com.qinglv.trip.itinerary.service;

import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.service.scoring.CityItineraryScheduler;
import com.qinglv.trip.itinerary.service.scoring.PlanningContext;
import com.qinglv.trip.itinerary.service.scoring.PoiContextScoringEngine;
import com.qinglv.trip.itinerary.service.scoring.PoiRoleClassifier;
import com.qinglv.trip.itinerary.service.scoring.PoiType;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Builds closed-loop day-by-day city itineraries anchored to a single optimal HotelAnchor,
 * powered by multi-day spatial clustering, role-based corridor attachment, pinned-item anchoring,
 * and time-window-aware exact intra-day routing.
 */
@Component
@RequiredArgsConstructor
public class CityPlanTemplateBuilder {

    private final PoiContextScoringEngine scoringEngine;
    private final CityItineraryScheduler itineraryScheduler;
    private final JsonCodec jsonCodec;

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
        return buildDays(stop, highlights, kbEntries, versionId, arrival, pace,
                arrivalLeg, departureLeg, Set.of(), Map.of());
    }

    public List<DayDraft> buildDays(CityStop stop, List<String> highlights, List<KbCityGuideEntry> kbEntries,
                                    Long versionId, LocalDate arrival, String pace,
                                    TransportLeg arrivalLeg, TransportLeg departureLeg,
                                    Set<String> travelerTags,
                                    Map<Integer, List<PlanItem>> pinnedByDayIndex) {
        return buildDays(stop, highlights, kbEntries, versionId, arrival, pace,
                arrivalLeg, departureLeg, travelerTags, pinnedByDayIndex, "STANDARD");
    }

    public List<DayDraft> buildDays(CityStop stop, List<String> highlights, List<KbCityGuideEntry> kbEntries,
                                    Long versionId, LocalDate arrival, String pace,
                                    TransportLeg arrivalLeg, TransportLeg departureLeg,
                                    Set<String> travelerTags,
                                    Map<Integer, List<PlanItem>> pinnedByDayIndex,
                                    String departureHabit) {
        return buildDays(stop, highlights, kbEntries, versionId, arrival, pace,
                arrivalLeg, departureLeg, travelerTags, pinnedByDayIndex, departureHabit,
                null, null, Set.of());
    }

    public List<DayDraft> buildDays(CityStop stop, List<String> highlights, List<KbCityGuideEntry> kbEntries,
                                    Long versionId, LocalDate arrival, String pace,
                                    TransportLeg arrivalLeg, TransportLeg departureLeg,
                                    Set<String> travelerTags,
                                    Map<Integer, List<PlanItem>> pinnedByDayIndex,
                                    String departureHabit,
                                    String dailyStartTime,
                                    String dailyEndTime,
                                    Set<String> excludedSpotTitles) {
        int defaultHabitStart = resolveHabitStartMinutes(departureHabit, pace);
        int habitStartMin = (dailyStartTime != null && dailyStartTime.contains(":"))
                ? Math.max(6 * 60, Math.min(13 * 60, parseClockMinutes(dailyStartTime, defaultHabitStart)))
                : defaultHabitStart;
        int habitEndMin = (dailyEndTime != null && dailyEndTime.contains(":"))
                ? Math.max(17 * 60, Math.min(23 * 60 + 30, parseClockMinutes(dailyEndTime, 21 * 60 + 30)))
                : (21 * 60 + 30);
        String habitStartClock = formatClock(habitStartMin);
        String habitEndClock = formatClock(habitEndMin);
        int stayNights = stop.getStayNights() == null ? 0 : Math.max(0, stop.getStayNights());
        boolean transitStop = (stayNights == 0);
        boolean hasBothLegs = arrivalLeg != null && departureLeg != null;
        // 0-night transit stop = 1 day (hub-to-hub, NO hotel check-in).
        // >=1-night stay with both arrival & departure legs = stayNights + 1 calendar days
        // so arrival check-in + overnight night-tour and next-day checkout + departure never collide on Day 1.
        int dayCount = transitStop ? 1 : (hasBothLegs ? stayNights + 1 : stayNights);
        int spotsPerDay = "RELAXED".equals(pace) ? 2 : ("INTENSIVE".equals(pace) ? 4 : 3);
        List<String> effectiveHighlights = "ai_recommended".equalsIgnoreCase(stop.getSource())
                ? List.of()
                : (highlights == null ? List.of() : highlights);

        Set<String> excludedNorm = excludedSpotTitles == null ? Set.of() : excludedSpotTitles;
        List<KbCityGuideEntry> visitablePois = kbEntries.stream()
                .filter(e -> !"HOTEL_ZONE".equalsIgnoreCase(e.getCategory()))
                .filter(e -> {
                    String type = PoiType.normalize(e.getPoiType(), e.getCategory());
                    return PoiType.VISITABLE_TYPES.contains(type);
                })
                .filter(e -> e.getTitle() == null || !excludedNorm.contains(normalizeTitle(e.getTitle())))
                .toList();

        HotelAnchor anchor = transitStop
                ? resolveTransitHubAnchor(stop, arrivalLeg, departureLeg)
                : resolveHotelAnchor(stop, kbEntries, visitablePois, arrivalLeg, departureLeg);
        PoiContextScoringEngine.TagSnapshot tagSnapshot = scoringEngine.loadTagSnapshot(visitablePois);
        Long cityId = visitablePois.stream()
                .map(KbCityGuideEntry::getCityId)
                .filter(id -> id != null && id > 0)
                .findFirst()
                .orElse(null);

        List<String> fallbackSpots = effectiveHighlights.isEmpty()
                ? List.of(stop.getDisplayName() + "核心地标探索")
                : effectiveHighlights;

        // Precompute DayPlan shells, start/end anchors, and DayWindows for multi-day spatial scheduling
        List<DayPlan> dayPlans = new ArrayList<>(dayCount);
        List<List<PlanItem>> startItemsByDay = new ArrayList<>(dayCount);
        List<CityItineraryScheduler.DayWindow> windows = new ArrayList<>(dayCount);
        int[] realDepartAccessByDay = new int[dayCount];
        int[] totalDepartBufferByDay = new int[dayCount];
        double[] departHubDistByDay = new double[dayCount];
        int[] departStartClockByDay = new int[dayCount];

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
            day.setAvailableFrom(habitStartClock);
            day.setAvailableTo(habitEndClock);
            dayPlans.add(day);

            // Compute invisible Day-1 arrival ready clock:
            // Only compress Day 1 when the user actually booked an explicit arrivalTime OR on a 0-night transit stop!
            // Without an explicit ticket time, treat Day 1 as a full sightseeing day aligned to user's daily schedule.
            int arrivalReadyMinutes = habitStartMin;
            boolean hasExplicitArrivalTicket = isFirstDay && arrivalLeg != null
                    && arrivalLeg.getArrivalTime() != null && !arrivalLeg.getArrivalTime().isBlank();
            if (hasExplicitArrivalTicket) {
                int accessMin = arrivalLeg.getToAccessMin() != null ? arrivalLeg.getToAccessMin() : 30;
                int arrMinOfDay = parseClockMinutes(arrivalLeg.getArrivalTime().trim(), habitStartMin);
                arrivalReadyMinutes = transitStop ? (arrMinOfDay + 15) : (arrMinOfDay + Math.max(20, accessMin) + 30);
            } else if (isFirstDay && transitStop && arrivalLeg != null && arrivalLeg.getDurationMin() != null && arrivalLeg.getDurationMin() > 0) {
                int estArr = Math.max(8 * 60 + 30, Math.min(13 * 60, 7 * 60 + 30 + arrivalLeg.getDurationMin()));
                arrivalReadyMinutes = estArr + 15;
            }
            startItemsByDay.add(List.of());

            int realDepartAccessMin = 30;
            int totalDepartBufferMin = 60;
            double departHubDistKm = 0.0;
            int latestSightseeingEndMin = habitEndMin;
            int departStartClockMin = 17 * 60;
            if (isLastDay && departureLeg != null) {
                int baseAccess = departureLeg.getFromAccessMin() != null ? departureLeg.getFromAccessMin() : 30;
                if (departureLeg.getFromHubLat() != null && departureLeg.getFromHubLng() != null) {
                    departHubDistKm = PoiRoleClassifier.haversineKm(anchor.latitude(), anchor.longitude(),
                            departureLeg.getFromHubLat(), departureLeg.getFromHubLng());
                    int roadMin = (int) Math.round(departHubDistKm * 1.18 / 65.0 * 60.0);
                    realDepartAccessMin = Math.max(baseAccess, roadMin);
                } else {
                    realDepartAccessMin = baseAccess;
                }
                String dMode = departureLeg.getMode() != null ? departureLeg.getMode().toUpperCase() : "HSR";
                int securityBuffer = "FLIGHT".equals(dMode) ? 95 : ("DRIVE".equals(dMode) ? 0 : 40);
                totalDepartBufferMin = realDepartAccessMin + securityBuffer;
                if (departureLeg.getDepartureTime() != null && !departureLeg.getDepartureTime().isBlank()) {
                    int depClockMin = parseClockMinutes(departureLeg.getDepartureTime(), 18 * 60);
                    departStartClockMin = Math.max(6 * 60, depClockMin - totalDepartBufferMin);
                    latestSightseeingEndMin = departStartClockMin;
                } else if (transitStop && departureLeg.getDurationMin() != null && departureLeg.getDurationMin() > 0) {
                    // 0-night transit stop: depart early enough to reach the next city before ~21:30
                    int estDepClock = Math.max(14 * 60 + 30, Math.min(17 * 60 + 30, 21 * 60 + 30 - departureLeg.getDurationMin()));
                    departStartClockMin = Math.max(arrivalReadyMinutes + 90, estDepClock - totalDepartBufferMin);
                    latestSightseeingEndMin = departStartClockMin;
                } else {
                    // Align default departure cutoff with the default "前往枢纽站" start time (17:00 or 14:00)
                    departStartClockMin = totalDepartBufferMin >= 180 ? (14 * 60) : (17 * 60);
                    latestSightseeingEndMin = departStartClockMin;
                }
            }
            realDepartAccessByDay[d] = realDepartAccessMin;
            totalDepartBufferByDay[d] = totalDepartBufferMin;
            departHubDistByDay[d] = departHubDistKm;
            departStartClockByDay[d] = departStartClockMin;

            // Only throttle Day 1 / Day N quota when user actually booked explicit arrival/departure times or on 0-night transit
            int daySpotQuota = spotsPerDay;
            if (hasExplicitArrivalTicket) {
                if (arrivalReadyMinutes >= 18 * 60 + 30) {
                    daySpotQuota = 0;
                } else if (arrivalReadyMinutes >= 15 * 60 + 30) {
                    daySpotQuota = 1;
                } else if (arrivalReadyMinutes >= 12 * 60 + 30) {
                    daySpotQuota = Math.max(2, spotsPerDay - 1);
                }
            }
            boolean hasExplicitDepartTicket = isLastDay && departureLeg != null
                    && departureLeg.getDepartureTime() != null && !departureLeg.getDepartureTime().isBlank();
            if (isLastDay && departureLeg != null && (hasExplicitDepartTicket || transitStop)) {
                if (latestSightseeingEndMin <= 11 * 60) {
                    daySpotQuota = 0;
                } else if (totalDepartBufferMin >= 180 || departHubDistKm >= 80.0 || latestSightseeingEndMin <= 14 * 60) {
                    daySpotQuota = 1;
                } else if (daySpotQuota > 2) {
                    daySpotQuota = 2;
                }
            }

            int startMin = (hasExplicitArrivalTicket || (isFirstDay && transitStop))
                    ? Math.max(8 * 60, arrivalReadyMinutes)
                    : (habitStartMin + 10);
            if (isLastDay && departureLeg != null && (hasExplicitDepartTicket || transitStop)) {
                latestSightseeingEndMin = Math.min(habitEndMin, latestSightseeingEndMin);
            } else if (isLastDay && departureLeg != null) {
                // Departure day without explicit ticket: full daytime capacity until ~18:30 so night-only spots stay on overnight nights
                latestSightseeingEndMin = Math.min(habitEndMin, 18 * 60 + 30);
            } else {
                latestSightseeingEndMin = habitEndMin;
            }
            boolean hasEndHub = isLastDay && departureLeg != null
                    && departureLeg.getFromHubLat() != null && departureLeg.getFromHubLng() != null;
            double endLat = hasEndHub ? departureLeg.getFromHubLat() : anchor.latitude();
            double endLng = hasEndHub ? departureLeg.getFromHubLng() : anchor.longitude();
            PlanningContext dayCtx = scoringEngine.buildDayContext(cityId, dayDate, travelerTags);

            windows.add(new CityItineraryScheduler.DayWindow(
                    d + 1, dayDate, startMin, latestSightseeingEndMin, daySpotQuota,
                    isFirstDay, isLastDay, hasEndHub, endLat, endLng, dayCtx
            ));
        }

        double cityLat = stop.getLatitude() != null ? stop.getLatitude() : anchor.latitude();
        double cityLng = stop.getLongitude() != null ? stop.getLongitude() : anchor.longitude();
        List<CityItineraryScheduler.DayScheduleResult> scheduledDays = itineraryScheduler.schedule(
                windows, visitablePois, tagSnapshot,
                anchor.latitude(), anchor.longitude(),
                cityLat, cityLng, stop.isScenicAnchor(),
                effectiveHighlights, travelerTags, pinnedByDayIndex
        );

        int fallbackCursor = 0;
        List<DayDraft> drafts = new ArrayList<>(dayCount);
        for (int d = 0; d < dayCount; d++) {
            DayPlan day = dayPlans.get(d);
            CityItineraryScheduler.DayWindow win = windows.get(d);
            List<PlanItem> items = new ArrayList<>(startItemsByDay.get(d));
            int seq = items.size() + 1;

            List<CityItineraryScheduler.ScheduledStop> stops = d < scheduledDays.size()
                    ? scheduledDays.get(d).stops() : List.of();
            if (!stops.isEmpty()) {
                for (CityItineraryScheduler.ScheduledStop st : stops) {
                    PlanItem poiItem;
                    if (st.pinnedItem() != null) {
                        poiItem = clonePinnedItem(day, seq++, st.pinnedItem(), formatClock(st.startMin()),
                                formatClock(st.endMin()), st.badges(), stop);
                    } else if (st.kbEntry() != null) {
                        poiItem = fromKbEntry(day, seq++, st.kbEntry(), formatClock(st.startMin()), stop, st.badges());
                        poiItem.setDurationMin(st.durationMin());
                        poiItem.setEndsAt(formatClock(st.endMin()));
                        poiItem.setLocked(st.locked());
                    } else {
                        continue;
                    }
                    items.add(poiItem);
                }
            } else if (visitablePois.isEmpty() && win.spotQuota() > 0 && fallbackCursor < fallbackSpots.size()) {
                int clockMin = win.startMin();
                int maxFallback = Math.min(win.spotQuota(), Math.min(2, fallbackSpots.size() - fallbackCursor));
                for (int s = 0; s < maxFallback; s++) {
                    if (clockMin + 120 > win.latestEndMin()) break;
                    String name = fallbackSpots.get(fallbackCursor++);
                    PlanItem fb = neutralItem(day, seq++, "SPOT", name, formatClock(clockMin), 120, stop);
                    fb.setEndsAt(formatClock(clockMin + 120));
                    items.add(fb);
                    clockMin += 150;
                }
            }

            // V3 Pure-Spot Timeline: NO rigid "前往枢纽" or "返回酒店" placeholder cards in plan_item!
            // Invisible departure buffer & hotel return ceiling were already enforced by DayWindow above.
            drafts.add(new DayDraft(day, items));
        }
        return drafts;
    }

    private PlanItem clonePinnedItem(DayPlan day, int seq, PlanItem src, String start, String end,
                                     List<PlanItemVO.TagBadgeVO> badges, CityStop stop) {
        PlanItem it = new PlanItem();
        it.setId(IdGenerator.nextId());
        it.setDayPlanId(day.getId());
        it.setItemKey("it_" + it.getId());
        it.setSeq(seq);
        it.setType(src.getType() != null ? src.getType() : "SPOT");
        it.setPoiType(src.getPoiType());
        it.setTitle(src.getTitle());
        it.setPlaceRef(src.getPlaceRef() != null ? src.getPlaceRef() : stop.getDisplayName());
        it.setStartsAt(start);
        it.setEndsAt(end);
        it.setDurationMin(src.getDurationMin() != null && src.getDurationMin() > 0 ? src.getDurationMin() : 90);
        it.setTicketInfo(src.getTicketInfo());
        it.setOpenHoursStatus(src.getOpenHoursStatus());
        it.setNotes(src.getNotes());
        if (badges != null && !badges.isEmpty()) {
            it.setTagsJson(jsonCodec.toJson(badges));
        } else {
            it.setTagsJson(src.getTagsJson());
        }
        it.setLatitude(src.getLatitude() != null ? src.getLatitude() : stop.getLatitude());
        it.setLongitude(src.getLongitude() != null ? src.getLongitude() : stop.getLongitude());
        it.setLocked(true);
        it.setOptionalItem(Boolean.TRUE.equals(src.getOptionalItem()));
        it.setStatus(src.getStatus() != null && !src.getStatus().isBlank() ? src.getStatus() : "PENDING");
        it.setVisitedAt(src.getVisitedAt());
        it.setVisitSource(src.getVisitSource());
        it.setPostponedToDay(src.getPostponedToDay());
        return it;
    }

    private String normalizeTitle(String raw) {
        if (raw == null) return "";
        return raw.trim().replace("（", "(").replace("）", ")").replaceAll("\\s+", "").toLowerCase();
    }

    private int resolveHabitStartMinutes(String departureHabit, String pace) {
        if (departureHabit != null) {
            switch (departureHabit.trim().toUpperCase()) {
                case "EARLY": return 8 * 60;
                case "LATE": return 10 * 60 + 30;
                default: break;
            }
        }
        return "RELAXED".equals(pace) ? (9 * 60 + 30) : (9 * 60);
    }

    private int parseClockMinutes(String clock, int fallbackMin) {
        if (clock == null || !clock.contains(":")) return fallbackMin;
        try {
            String[] p = clock.trim().split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception ex) {
            return fallbackMin;
        }
    }

    private String formatClock(int totalMinutes) {
        int clamped = Math.max(0, Math.min(23 * 60 + 55, totalMinutes));
        return String.format("%02d:%02d", clamped / 60, clamped % 60);
    }

    public List<HotelZone> buildHotelZones(CityStop stop, List<KbCityGuideEntry> kbEntries, Long versionId, TransportLeg arrivalLeg) {
        if (stop.getStayNights() == null || stop.getStayNights() <= 0) {
            return List.of();
        }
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

    private HotelAnchor resolveTransitHubAnchor(CityStop stop, TransportLeg arrivalLeg, TransportLeg departureLeg) {
        double baseLat = stop.getLatitude() != null ? stop.getLatitude() : 34.3416;
        double baseLng = stop.getLongitude() != null ? stop.getLongitude() : 108.9398;
        if (arrivalLeg != null && arrivalLeg.getToHubLat() != null && arrivalLeg.getToHubLng() != null) {
            String name = arrivalLeg.getToStation() != null ? arrivalLeg.getToStation() : stop.getDisplayName() + "交通枢纽";
            return new HotelAnchor(name, arrivalLeg.getToHubLat(), arrivalLeg.getToHubLng(), "站内寄存行李", "不过夜");
        }
        if (departureLeg != null && departureLeg.getFromHubLat() != null && departureLeg.getFromHubLng() != null) {
            String name = departureLeg.getFromStation() != null ? departureLeg.getFromStation() : stop.getDisplayName() + "交通枢纽";
            return new HotelAnchor(name, departureLeg.getFromHubLat(), departureLeg.getFromHubLng(), "站内寄存行李", "不过夜");
        }
        return new HotelAnchor(stop.getDisplayName() + "市区", baseLat, baseLng, "不过夜经停", "不过夜");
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

        // 0) User's optional start point (or booked hotel) takes absolute priority!
        String spName = stop.resolvedStartPointName();
        if (spName != null && !spName.isBlank()) {
            double lat = stop.resolvedStartPointLat() != null ? stop.resolvedStartPointLat() : baseLat;
            double lng = stop.resolvedStartPointLng() != null ? stop.resolvedStartPointLng() : baseLng;
            return new HotelAnchor(spName, lat, lng, "已设出发点", "已绑定");
        }

        // 0.5) Independent SCENIC_ANCHOR on DRIVE/CHARTER trips stays right at the scenic gate
        boolean isRoadAccess = (arrivalLeg != null && ("DRIVE".equalsIgnoreCase(arrivalLeg.getMode()) || "CHARTER".equalsIgnoreCase(arrivalLeg.getMode())))
                || (departureLeg != null && ("DRIVE".equalsIgnoreCase(departureLeg.getMode()) || "CHARTER".equalsIgnoreCase(departureLeg.getMode())));
        if (stop.isScenicAnchor() && isRoadAccess) {
            return new HotelAnchor(
                    stop.getDisplayName() + "景区周边",
                    baseLat,
                    baseLng,
                    "自驾直达景区入口，免回主城折返",
                    "参考价待查询"
            );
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

        // Only average urban POIs within 25km of the city center (weighted by score)
        // so distant exurban 5A parks (e.g., Wulong 122km or Three Gorges 369km away) never drag the hotel anchor into suburbs.
        List<KbCityGuideEntry> urbanSpots = kbSpots.stream()
                .filter(s -> s.getLatitude() != null && s.getLongitude() != null)
                .filter(s -> Math.abs(s.getLatitude()) > 0.01 || Math.abs(s.getLongitude()) > 0.01)
                .filter(s -> PoiRoleClassifier.haversineKm(baseLat, baseLng, s.getLatitude(), s.getLongitude()) <= 25.0)
                .sorted(Comparator.comparingDouble((KbCityGuideEntry s) ->
                        (s.getBaseScore() != null ? s.getBaseScore().doubleValue() : 60.0)
                                + (Boolean.TRUE.equals(s.getRecommended()) ? 15.0 : 0.0)).reversed())
                .limit(12)
                .toList();

        double spotLatSum = 0.0;
        double spotLngSum = 0.0;
        double weightSum = 0.0;
        for (KbCityGuideEntry s : urbanSpots) {
            double w = (s.getBaseScore() != null ? s.getBaseScore().doubleValue() : 60.0)
                    + (Boolean.TRUE.equals(s.getRecommended()) ? 20.0 : 0.0);
            spotLatSum += s.getLatitude() * w;
            spotLngSum += s.getLongitude() * w;
            weightSum += w;
        }
        double spotLat = weightSum > 0.0 ? (spotLatSum / weightSum) : baseLat;
        double spotLng = weightSum > 0.0 ? (spotLngSum / weightSum) : baseLng;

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
}
