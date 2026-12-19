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

            List<PlanItem> startItems = new ArrayList<>();
            int seq = 1;
            int arrivalReadyMinutes = habitStartMin;
            if (isFirstDay && arrivalLeg != null && arrivalLeg.getToStation() != null && !arrivalLeg.getToStation().isBlank()) {
                int accessMin = arrivalLeg.getToAccessMin() != null ? arrivalLeg.getToAccessMin() : 30;
                int accessCost = arrivalLeg.getToAccessCost() != null ? arrivalLeg.getToAccessCost().intValue() : 10;
                String arrClock;
                if (arrivalLeg.getArrivalTime() != null && !arrivalLeg.getArrivalTime().isBlank()) {
                    arrClock = arrivalLeg.getArrivalTime().trim();
                } else if (transitStop && arrivalLeg.getDurationMin() != null && arrivalLeg.getDurationMin() > 0) {
                    int estArr = Math.max(8 * 60 + 30, Math.min(13 * 60, 7 * 60 + 30 + arrivalLeg.getDurationMin()));
                    arrClock = formatClock(estArr);
                } else if (!transitStop && arrivalLeg.getDurationMin() != null && arrivalLeg.getDurationMin() > 0) {
                    // Realistic mass-travel default arrival window when user hasn't imported exact tickets yet
                    int legDur = arrivalLeg.getDurationMin();
                    int estArr = legDur <= 150 ? (10 * 60)
                            : (legDur <= 300 ? (12 * 60 + 30) : (15 * 60));
                    arrClock = formatClock(estArr);
                } else {
                    arrClock = "08:30";
                }
                String carrierTag = (arrivalLeg.getActualCarrierNo() != null && !arrivalLeg.getActualCarrierNo().isBlank())
                        ? "（" + arrivalLeg.getActualCarrierNo() + "）" : "";
                int arrMinOfDay = parseClockMinutes(arrClock, 8 * 60 + 30);

                if (transitStop) {
                    // 0-night transit stop: luggage storage at hub, NO hotel check-in!
                    PlanItem arriveHub = neutralItem(day, seq++, "REST",
                            "抵达 " + arrivalLeg.getToStation() + carrierTag,
                            arrClock, 15, stop);
                    arriveHub.setPoiType(PoiType.ANCHOR.name());
                    arriveHub.setNotes("站内寄存行李后轻装游览，当日不过夜");
                    if (arrivalLeg.getToHubLat() != null && arrivalLeg.getToHubLng() != null) {
                        arriveHub.setLatitude(arrivalLeg.getToHubLat());
                        arriveHub.setLongitude(arrivalLeg.getToHubLng());
                    }
                    startItems.add(arriveHub);
                    arrivalReadyMinutes = arrMinOfDay + 15;
                } else {
                    PlanItem arriveHub = neutralItem(day, seq++, "REST",
                            "抵达 " + arrivalLeg.getToStation() + carrierTag,
                            arrClock, Math.max(20, accessMin), stop);
                    arriveHub.setPoiType(PoiType.ANCHOR.name());
                    arriveHub.setNotes("进城前往酒店约 " + accessMin + " 分钟，估算 ¥" + accessCost);
                    if (arrivalLeg.getToHubLat() != null && arrivalLeg.getToHubLng() != null) {
                        arriveHub.setLatitude(arrivalLeg.getToHubLat());
                        arriveHub.setLongitude(arrivalLeg.getToHubLng());
                    }
                    startItems.add(arriveHub);

                    int checkInMin = arrMinOfDay + Math.max(20, accessMin);
                    arrivalReadyMinutes = checkInMin + 30;
                    PlanItem checkIn = hotelAnchorItem(day, seq++, "入住 " + anchor.name(), formatClock(checkInMin), 30,
                            "寄存行李与休整，后续每日由此往返", anchor, stop);
                    startItems.add(checkIn);
                }
            } else if (!transitStop) {
                String startTitle = isLastDay ? ("退房出发 · " + anchor.name()) : ("出发 · " + anchor.name());
                String startNotes = isLastDay ? "办理退房并寄存/携带行李" : "从固定住宿点出发，顺路游览";
                startItems.add(hotelAnchorItem(day, seq++, startTitle, habitStartClock, 15, startNotes, anchor, stop));
            }
            startItemsByDay.add(startItems);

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

            // 4-band arrival adaptation on Day 1:
            // <= 11:30 full day, 11:30-15:00 afternoon half-day, 15:00-18:30 evening only, >= 18:30 check-in only
            int daySpotQuota = (isFirstDay && arrivalLeg != null
                    && (arrivalReadyMinutes >= 12 * 60 + 30 || (arrivalLeg.getToAccessMin() != null && arrivalLeg.getToAccessMin() >= 50)))
                    ? Math.max(1, spotsPerDay - 1)
                    : spotsPerDay;
            if (isFirstDay && arrivalReadyMinutes >= 18 * 60 + 30) {
                daySpotQuota = 0;
            } else if (isFirstDay && arrivalReadyMinutes >= 15 * 60 + 30) {
                daySpotQuota = 1;
            }
            if (isLastDay && departureLeg != null) {
                if (latestSightseeingEndMin <= 11 * 60) {
                    daySpotQuota = 0;
                } else if (totalDepartBufferMin >= 180 || departHubDistKm >= 80.0 || latestSightseeingEndMin <= 14 * 60) {
                    daySpotQuota = 1;
                } else if (daySpotQuota > 2) {
                    daySpotQuota = 2;
                }
            }

            int startMin = (isFirstDay && arrivalLeg != null)
                    ? Math.max(8 * 60, arrivalReadyMinutes)
                    : (habitStartMin + 10);
            if (isLastDay && departureLeg != null) {
                latestSightseeingEndMin = Math.min(habitEndMin, latestSightseeingEndMin);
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

            // END OF DAY
            boolean isLastDay = (d == dayCount - 1);
            if (isLastDay && departureLeg != null && departureLeg.getFromStation() != null && !departureLeg.getFromStation().isBlank()) {
                int accessCost = departureLeg.getFromAccessCost() != null ? departureLeg.getFromAccessCost().intValue() : 10;
                int totalDepartBufferMin = totalDepartBufferByDay[d];
                int realDepartAccessMin = realDepartAccessByDay[d];
                double departHubDistKm = departHubDistByDay[d];
                String departStartClock = formatClock(departStartClockByDay[d]);
                String carrierTag = (departureLeg.getActualCarrierNo() != null && !departureLeg.getActualCarrierNo().isBlank())
                        ? "（" + departureLeg.getActualCarrierNo()
                        + (departureLeg.getDepartureTime() != null ? " " + departureLeg.getDepartureTime() + "发" : "") + "）"
                        : "";
                PlanItem hubDepart = neutralItem(day, seq, "REST",
                        "前往 " + departureLeg.getFromStation() + carrierTag,
                        departStartClock, Math.max(25, realDepartAccessMin), stop);
                hubDepart.setPoiType(PoiType.ANCHOR.name());
                String distNote = departHubDistKm >= 40.0
                        ? String.format("距枢纽约 %.0f 公里，需预留约 %d 分钟（含路程与候车安检）", departHubDistKm, totalDepartBufferMin)
                        : (transitStop
                                ? String.format("返回枢纽取回行李出发，市内约 %d 分钟，估算 ¥%d", realDepartAccessMin, accessCost)
                                : String.format("前往枢纽出发，市内约 %d 分钟，估算 ¥%d", realDepartAccessMin, accessCost));
                if ("FLIGHT".equalsIgnoreCase(departureLeg.getMode()) && departHubDistKm >= 100.0) {
                    distNote += "；机场距离较远，建议前一晚入住机场所在主城";
                }
                hubDepart.setNotes(distNote);
                if (departureLeg.getFromHubLat() != null && departureLeg.getFromHubLng() != null) {
                    hubDepart.setLatitude(departureLeg.getFromHubLat());
                    hubDepart.setLongitude(departureLeg.getFromHubLng());
                }
                items.add(hubDepart);
            } else if (!transitStop) {
                // Dynamically timestamp return-to-hotel right after the last scheduled activity
                int returnStartMin = 20 * 60 + 30;
                int returnDurationMin = 20;
                if (!stops.isEmpty()) {
                    CityItineraryScheduler.ScheduledStop lastStop = stops.get(stops.size() - 1);
                    returnStartMin = lastStop.endMin();
                    if (lastStop.kbEntry() != null && lastStop.kbEntry().getLatitude() != null && lastStop.kbEntry().getLongitude() != null) {
                        double backKm = PoiRoleClassifier.haversineKm(
                                lastStop.kbEntry().getLatitude(), lastStop.kbEntry().getLongitude(),
                                anchor.latitude(), anchor.longitude());
                        returnDurationMin = Math.max(15, PoiRoleClassifier.estimateTransitMinutes(backKm));
                    }
                }
                items.add(hotelAnchorItem(day, seq, "返回 " + anchor.name(), formatClock(returnStartMin), returnDurationMin,
                        "结束当日游览返回住宿点（次日由此出发）", anchor, stop));
            }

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

        // 0) User's own booked hotel takes absolute priority!
        if (stop.getCustomHotelName() != null && !stop.getCustomHotelName().isBlank()) {
            double lat = stop.getCustomHotelLat() != null ? stop.getCustomHotelLat() : baseLat;
            double lng = stop.getCustomHotelLng() != null ? stop.getCustomHotelLng() : baseLng;
            return new HotelAnchor(stop.getCustomHotelName().trim(), lat, lng, "已绑定我的真实酒店", "已预订");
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
