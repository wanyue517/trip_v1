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
    private final TripGuardService tripGuardService;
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
        // Fixed 12-hour daily planning window (09:00 - 21:00 = 720 min) without enforcing user schedules or hub cutoffs
        int habitStartMin = 9 * 60;
        int habitEndMin = 21 * 60;
        String habitStartClock = "09:00";
        String habitEndClock = "21:00";
        int stayNights = stop.getStayNights() == null ? 0 : Math.max(0, stop.getStayNights());
        boolean transitStop = (stayNights == 0);
        boolean hasBothLegs = arrivalLeg != null && departureLeg != null;
        int dayCount = transitStop ? 1 : (hasBothLegs ? stayNights + 1 : stayNights);
        int spotsPerDay = "RELAXED".equals(pace) ? 3 : ("INTENSIVE".equals(pace) ? 5 : 4);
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
            startItemsByDay.add(List.of());

            int daySpotQuota = spotsPerDay;
            int startMin = habitStartMin;
            int latestSightseeingEndMin = habitEndMin;
            boolean hasEndHub = false;
            double endLat = anchor.latitude();
            double endLng = anchor.longitude();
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

        // Collect all titles already assigned as CORE across all days so NEARBY_ALT never duplicates a CORE spot
        java.util.Set<String> usedNormTitles = new java.util.HashSet<>();
        for (CityItineraryScheduler.DayScheduleResult res : scheduledDays) {
            for (CityItineraryScheduler.ScheduledStop st : res.stops()) {
                String t = st.pinnedItem() != null ? st.pinnedItem().getTitle()
                        : (st.kbEntry() != null ? st.kbEntry().getTitle() : null);
                if (t != null && !t.isBlank()) {
                    usedNormTitles.add(normalizeTitle(t));
                }
            }
        }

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
                        poiItem.setRoleTier(st.pinnedItem().getRoleTier() != null ? st.pinnedItem().getRoleTier() : "CORE");
                        poiItem.setSourceType(st.pinnedItem().getSourceType() != null ? st.pinnedItem().getSourceType() : "USER_PICK");
                        if (poiItem.getConstraintJson() == null && st.kbEntry() != null) {
                            poiItem.setConstraintJson(tripGuardService.serializeConstraint(st.kbEntry()));
                        }
                    } else if (st.kbEntry() != null) {
                        poiItem = fromKbEntry(day, seq++, st.kbEntry(), formatClock(st.startMin()), stop, st.badges());
                        poiItem.setDurationMin(st.durationMin());
                        poiItem.setEndsAt(formatClock(st.endMin()));
                        poiItem.setLocked(st.locked());
                        poiItem.setRoleTier("CORE");
                        poiItem.setSourceType("SYSTEM");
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
                    fb.setRoleTier("CORE");
                    fb.setSourceType("SYSTEM");
                    items.add(fb);
                    clockMin += 150;
                }
            }

            // Compute Geographic Zone center from CORE items
            List<PlanItem> coreItems = items.stream()
                    .filter(it -> !"NEARBY_ALT".equalsIgnoreCase(it.getRoleTier()))
                    .toList();
            double sumLat = 0.0, sumLng = 0.0;
            int coordCnt = 0;
            for (PlanItem ci : coreItems) {
                if (ci.getLatitude() != null && ci.getLongitude() != null) {
                    sumLat += ci.getLatitude();
                    sumLng += ci.getLongitude();
                    coordCnt++;
                }
            }
            double zoneLat = coordCnt > 0 ? sumLat / coordCnt : cityLat;
            double zoneLng = coordCnt > 0 ? sumLng / coordCnt : cityLng;
            day.setZoneCenterLat(zoneLat);
            day.setZoneCenterLng(zoneLng);

            // Attach up to 4 NEARBY_ALT (corridor food / Citywalk / experience alternatives within 3.2km of zone)
            int altAdded = 0;
            if (!visitablePois.isEmpty() && !coreItems.isEmpty()) {
                List<KbCityGuideEntry> altCandidates = visitablePois.stream()
                        .filter(e -> e.getTitle() != null && !usedNormTitles.contains(normalizeTitle(e.getTitle())))
                        .filter(e -> e.getLatitude() != null && e.getLongitude() != null)
                        .filter(e -> PoiRoleClassifier.haversineKm(zoneLat, zoneLng, e.getLatitude(), e.getLongitude()) <= 3.2)
                        .sorted(Comparator
                                .comparingInt((KbCityGuideEntry e) -> {
                                    String pt = PoiType.normalize(e.getPoiType(), e.getCategory());
                                    if ("FOOD_LANDMARK".equals(pt)) return 0;
                                    if ("DISTRICT".equals(pt) || "EXPERIENCE".equals(pt)) return 1;
                                    return 2;
                                })
                                .thenComparing(Comparator.comparingDouble((KbCityGuideEntry e) ->
                                        e.getBaseScore() != null ? e.getBaseScore().doubleValue() : 60.0).reversed()))
                        .limit(4)
                        .toList();
                for (KbCityGuideEntry alt : altCandidates) {
                    PlanItem altItem = fromKbEntry(day, seq++, alt, null, stop, List.of());
                    altItem.setRoleTier("NEARBY_ALT");
                    altItem.setSourceType("SYSTEM");
                    altItem.setOptionalItem(true);
                    altItem.setLocked(false);
                    items.add(altItem);
                    usedNormTitles.add(normalizeTitle(alt.getTitle()));
                    altAdded++;
                }
            }

            // Generate crisp Zone Title & Subtitle (zero LLM hallucination, deterministic)
            day.setZoneTitle(buildZoneTitle(stop.getDisplayName(), d + 1, coreItems));
            day.setZoneSubtitle(altAdded > 0
                    ? coreItems.size() + "处必去 · " + altAdded + "处顺路备选"
                    : coreItems.size() + "处核心必去");

            drafts.add(new DayDraft(day, items));
        }
        return drafts;
    }

    private String buildZoneTitle(String cityName, int dayIndex, List<PlanItem> coreItems) {
        if (coreItems == null || coreItems.isEmpty()) {
            return cityName + "片区" + dayIndex;
        }
        List<String> shortNames = new ArrayList<>();
        for (PlanItem ci : coreItems) {
            if (ci.getTitle() == null || ci.getTitle().isBlank()) continue;
            String s = ci.getTitle().replaceAll("[（(].*?[)）]", "").trim();
            if (s.contains("与")) s = s.substring(0, s.indexOf("与")).trim();
            if (s.contains("/")) s = s.substring(0, s.indexOf("/")).trim();
            s = s.replace("民俗风貌区", "").replace("传统风貌区", "").replace("旅游区", "")
                    .replace("风景名胜区", "").replace("国家地质公园", "").replace("文创公园", "")
                    .replace("轻轨穿楼", "").replace("红岩景区", "").replace("景区", "").trim();
            if (s.length() > 5) s = s.substring(0, 5);
            if (!s.isBlank() && !shortNames.contains(s)) {
                shortNames.add(s);
            }
            if (shortNames.size() >= 2) break;
        }
        if (shortNames.isEmpty()) return cityName + "片区" + dayIndex;
        if (shortNames.size() == 1) return shortNames.get(0) + "片区";
        return shortNames.get(0) + "·" + shortNames.get(1);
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
                case "EARLY", "EARLY_BIRD": return 8 * 60;
                case "RELAXED_DAY": return 9 * 60 + 30;
                case "LATE", "LATE_OWL": return 10 * 60 + 30;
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
        it.setRoleTier("CORE");
        it.setSourceType("SYSTEM");
        it.setConstraintJson(tripGuardService.serializeConstraint(entry));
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
        it.setRoleTier("CORE");
        it.setSourceType("SYSTEM");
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
