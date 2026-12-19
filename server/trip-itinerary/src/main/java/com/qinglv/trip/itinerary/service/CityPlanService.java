package com.qinglv.trip.itinerary.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.fasterxml.jackson.core.type.TypeReference;
import com.qinglv.trip.common.error.BizException;
import com.qinglv.trip.common.error.ErrorCode;
import com.qinglv.trip.common.util.IdGenerator;
import com.qinglv.trip.common.util.JsonCodec;
import com.qinglv.trip.infrastructure.gateway.MapGateway;
import com.qinglv.trip.infrastructure.model.PlaceCandidate;
import com.qinglv.trip.itinerary.convert.CityPlanConvert;
import com.qinglv.trip.itinerary.domain.entity.CityStop;
import com.qinglv.trip.itinerary.domain.entity.DayPlan;
import com.qinglv.trip.itinerary.domain.entity.HotelZone;
import com.qinglv.trip.itinerary.domain.entity.KbCityGuideEntry;
import com.qinglv.trip.itinerary.domain.entity.PlanItem;
import com.qinglv.trip.itinerary.domain.entity.TransportLeg;
import com.qinglv.trip.itinerary.domain.entity.Trip;
import com.qinglv.trip.itinerary.domain.entity.TripVersion;
import com.qinglv.trip.itinerary.dto.AddPlanItemRequest;
import com.qinglv.trip.itinerary.dto.ReorderPlanItemsRequest;
import com.qinglv.trip.itinerary.mapper.CityStopMapper;
import com.qinglv.trip.itinerary.mapper.DayPlanMapper;
import com.qinglv.trip.itinerary.mapper.HotelZoneMapper;
import com.qinglv.trip.itinerary.mapper.PlanItemMapper;
import com.qinglv.trip.itinerary.mapper.TransportLegMapper;
import com.qinglv.trip.itinerary.mapper.TripMapper;
import com.qinglv.trip.itinerary.mapper.TripVersionMapper;
import com.qinglv.trip.itinerary.vo.CityGuideVO;
import com.qinglv.trip.itinerary.vo.DayPlanVO;
import com.qinglv.trip.itinerary.vo.PlanItemVO;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CityPlanService {

    private final TripMapper tripMapper;
    private final TripVersionMapper versionMapper;
    private final CityStopMapper cityStopMapper;
    private final DayPlanMapper dayPlanMapper;
    private final PlanItemMapper planItemMapper;
    private final HotelZoneMapper hotelZoneMapper;
    private final TransportLegMapper transportLegMapper;
    private final CityPlanLlmBuilder llmBuilder;
    private final CityPlanTemplateBuilder templateBuilder;
    private final KnowledgeBaseService knowledgeBaseService;
    private final MapGateway mapGateway;
    private final CityPlanConvert convert;
    private final JsonCodec jsonCodec;
    private final JdbcTemplate jdbcTemplate;

    public CityGuideVO getCityGuide(Long ownerId, Long tripId, String nodeKey) {
        TripContext ctx = requireStopContext(ownerId, tripId, nodeKey);
        return hydrateGuide(ctx.trip.getId(), ctx.version.getId(), ctx.stop);
    }

    @Transactional
    public CityGuideVO generateCityGuide(Long ownerId, Long tripId, String nodeKey, String pace) {
        TripContext ctx = requireStopContext(ownerId, tripId, nodeKey);
        Map<Integer, List<PlanItem>> pinnedByDayIndex = collectLockedItemsByDayIndex(ctx.version.getId(), ctx.stop.getNodeKey());
        Set<String> excludedSpotTitles = collectExcludedSpotTitles(ctx.version.getId(), ctx.stop.getNodeKey());
        clearExistingCityPlan(ctx.version.getId(), ctx.stop.getNodeKey());

        List<String> highlights = parseHighlights(ctx.stop.getHighlightsJson());
        String lookupCityName = ctx.stop.resolvedParentCity();
        List<KbCityGuideEntry> kbEntries = knowledgeBaseService.findEnabledByCity(
                ctx.stop.getCityCode(), lookupCityName);
        LocalDate arrival = resolveArrivalDate(ctx.trip, ctx.allStops, ctx.stop);
        String normalizedPace = pace == null || pace.isBlank() ? "MODERATE" : pace.trim().toUpperCase();

        TransportLeg arrivalLeg = transportLegMapper.selectOne(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, ctx.version.getId())
                .eq(TransportLeg::getToNodeKey, ctx.stop.getNodeKey())
                .last("LIMIT 1"));
        TransportLeg departureLeg = transportLegMapper.selectOne(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, ctx.version.getId())
                .eq(TransportLeg::getFromNodeKey, ctx.stop.getNodeKey())
                .last("LIMIT 1"));

        // DB-First & Grounded POI Architecture:
        // 1. Prefer admin/DB knowledge base entries (kb_city_guide_entry) as the single source of truth (<50ms, zero hallucination).
        // 2. If DB has no entries for this city yet, ground real POIs via live MapGateway (Amap) search.
        // 3. Only fall back to LLM when both DB and live MapGateway return no POIs.
        List<KbCityGuideEntry> groundedEntries = kbEntries;
        if (groundedEntries.isEmpty()) {
            List<PlaceCandidate> livePois = mapGateway.searchPlaces(ctx.stop.getDisplayName() + "景点");
            if (!livePois.isEmpty()) {
                groundedEntries = knowledgeBaseService.backfillFromLivePois(
                        ctx.stop.getCityCode(), ctx.stop.getDisplayName(),
                        ctx.stop.getLatitude(), ctx.stop.getLongitude(), livePois);
            }
        }

        Set<String> travelerTags = parseTravelerTags(ctx.trip.getTravelerTagsJson());
        UserDailySchedule userSchedule = resolveUserDailySchedule(ownerId);

        List<CityPlanTemplateBuilder.DayDraft> drafts;
        List<HotelZone> zones;
        if (!groundedEntries.isEmpty()) {
            drafts = templateBuilder.buildDays(ctx.stop, highlights, groundedEntries, ctx.version.getId(), arrival,
                    normalizedPace, arrivalLeg, departureLeg, travelerTags, pinnedByDayIndex,
                    userSchedule.preset(), userSchedule.startTime(), userSchedule.endTime(), excludedSpotTitles);
            zones = templateBuilder.buildHotelZones(ctx.stop, groundedEntries, ctx.version.getId(), arrivalLeg);
        } else {
            Optional<CityPlanLlmBuilder.GeneratedPlan> llmPlan =
                    llmBuilder.tryBuild(ctx.stop, highlights, ctx.version.getId(), arrival, normalizedPace, arrivalLeg, departureLeg);
            if (llmPlan.isPresent()) {
                drafts = llmPlan.get().days();
                zones = llmPlan.get().zones().isEmpty()
                        ? templateBuilder.buildHotelZones(ctx.stop, kbEntries, ctx.version.getId(), arrivalLeg)
                        : llmPlan.get().zones();
            } else {
                drafts = templateBuilder.buildDays(ctx.stop, highlights, kbEntries, ctx.version.getId(), arrival,
                        normalizedPace, arrivalLeg, departureLeg, travelerTags, pinnedByDayIndex,
                        userSchedule.preset(), userSchedule.startTime(), userSchedule.endTime(), excludedSpotTitles);
                zones = templateBuilder.buildHotelZones(ctx.stop, kbEntries, ctx.version.getId(), arrivalLeg);
            }
        }

        for (CityPlanTemplateBuilder.DayDraft draft : drafts) {
            dayPlanMapper.insert(draft.day());
            for (PlanItem item : draft.items()) {
                planItemMapper.insert(item);
            }
        }
        for (HotelZone zone : zones) {
            hotelZoneMapper.insert(zone);
        }
        return hydrateGuide(ctx.trip.getId(), ctx.version.getId(), ctx.stop);
    }

    @Transactional
    public PlanItemVO addPlanItem(Long ownerId, Long tripId, Long dayPlanId, AddPlanItemRequest request) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        DayPlan day = requireDayPlan(ver.getId(), dayPlanId);
        CityStop stop = cityStopMapper.selectOne(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .eq(CityStop::getNodeKey, day.getNodeKey()));

        List<PlanItem> existing = listDayItems(day.getId());
        String normNewTitle = normalizeItemTitle(request.getTitle());
        boolean existsInSameDay = existing.stream()
                .filter(it -> !"HOTEL".equalsIgnoreCase(it.getType()) && !"ANCHOR".equalsIgnoreCase(it.getPoiType()))
                .anyMatch(it -> normNewTitle.equals(normalizeItemTitle(it.getTitle())));
        if (existsInSameDay) {
            throw new BizException(ErrorCode.BAD_REQUEST, "当日行程已包含该地点，无需重复添加");
        }

        // Cross-day deduplication: block if locked on another day, otherwise migrate unlocked duplicate cleanly.
        removeDuplicateFromOtherDays(ver.getId(), day.getNodeKey(), day.getId(), request.getTitle());

        existing = listDayItems(day.getId());
        String startsAt = request.getStartsAt() != null && !request.getStartsAt().isBlank()
                ? request.getStartsAt().trim() : "15:00";

        // Always keep user-added items strictly INSIDE day boundary anchors:
        // after leading hub/hotel anchors ("抵达 ...", "入住 ...", "出发 ..."),
        // and BEFORE trailing hub/hotel anchors ("前往 ...", "返回 ...").
        int firstEditableIdx = findLeadingAnchorEndIndex(existing);
        int trailingAnchorStartIdx = findTrailingAnchorStartIndex(existing, firstEditableIdx);
        int insertIdx = resolveChronologicalInsertIndex(existing, firstEditableIdx, trailingAnchorStartIdx, startsAt);

        PlanItem item = new PlanItem();
        item.setId(IdGenerator.nextId());
        item.setDayPlanId(day.getId());
        item.setItemKey("it_" + item.getId());
        item.setSeq(insertIdx + 1);
        item.setType(normalizeType(request.getType()));
        item.setTitle(request.getTitle().trim());
        item.setPlaceRef(stop != null ? stop.getDisplayName() : null);
        item.setStartsAt(startsAt);
        item.setEndsAt(request.getEndsAt());
        item.setDurationMin(request.getDurationMin() != null && request.getDurationMin() > 0
                ? request.getDurationMin() : 90);
        item.setTicketInfo("自定义行程项");
        item.setOpenHoursStatus("开放时间待核实");
        item.setNotes(request.getNotes());
        item.setLatitude(request.getLatitude() != null ? request.getLatitude()
                : (stop != null ? stop.getLatitude() : null));
        item.setLongitude(request.getLongitude() != null ? request.getLongitude()
                : (stop != null ? stop.getLongitude() : null));
        item.setLocked(false);
        item.setOptionalItem(false);

        List<PlanItem> updatedOrder = new ArrayList<>(existing);
        updatedOrder.add(insertIdx, item);
        planItemMapper.insert(item);
        for (int i = 0; i < updatedOrder.size(); i++) {
            PlanItem cur = updatedOrder.get(i);
            int targetSeq = i + 1;
            if (!Integer.valueOf(targetSeq).equals(cur.getSeq())) {
                cur.setSeq(targetSeq);
                planItemMapper.updateById(cur);
            }
        }
        return convert.toItemVO(item);
    }

    @Transactional
    public void deletePlanItem(Long ownerId, Long tripId, Long itemId) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        PlanItem item = requireOwnedItem(ver.getId(), itemId);
        if (Boolean.TRUE.equals(item.getLocked())) {
            throw new BizException(ErrorCode.BOOKING_LOCKED, "已锁定行程项不可删除，请先解锁");
        }
        planItemMapper.deleteById(item.getId());
        List<PlanItem> remaining = listDayItems(item.getDayPlanId());
        for (int i = 0; i < remaining.size(); i++) {
            PlanItem it = remaining.get(i);
            if (!Integer.valueOf(i + 1).equals(it.getSeq())) {
                it.setSeq(i + 1);
                planItemMapper.updateById(it);
            }
        }
    }

    @Transactional
    public PlanItemVO toggleLock(Long ownerId, Long tripId, Long itemId) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        PlanItem item = requireOwnedItem(ver.getId(), itemId);
        item.setLocked(!Boolean.TRUE.equals(item.getLocked()));
        planItemMapper.updateById(item);
        return convert.toItemVO(item);
    }

    @Transactional
    public DayPlanVO reorderItems(Long ownerId, Long tripId, Long dayPlanId, ReorderPlanItemsRequest request) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        DayPlan day = requireDayPlan(ver.getId(), dayPlanId);
        List<PlanItem> existing = listDayItems(day.getId());
        if (existing.size() != request.getItemIds().size()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "排序项数量与当日行程不匹配");
        }

        Map<String, PlanItem> byId = existing.stream()
                .collect(Collectors.toMap(it -> String.valueOf(it.getId()), Function.identity()));
        Map<String, Integer> oldIndex = new HashMap<>();
        for (int i = 0; i < existing.size(); i++) {
            oldIndex.put(String.valueOf(existing.get(i).getId()), i);
        }

        int leadingEnd = findLeadingAnchorEndIndex(existing);
        int trailingStart = findTrailingAnchorStartIndex(existing, leadingEnd);
        for (int i = 0; i < request.getItemIds().size(); i++) {
            String idStr = request.getItemIds().get(i);
            PlanItem it = byId.get(idStr);
            if (it == null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "包含不属于当日的行程项：" + idStr);
            }
            Integer prevIdx = oldIndex.get(idStr);
            if (Boolean.TRUE.equals(it.getLocked()) && !Integer.valueOf(i).equals(prevIdx)) {
                throw new BizException(ErrorCode.BOOKING_LOCKED, "已锁定行程项不可移动顺序：" + it.getTitle());
            }
            boolean wasLeading = prevIdx != null && prevIdx < leadingEnd;
            boolean wasTrailing = prevIdx != null && prevIdx >= trailingStart;
            if ((wasLeading || wasTrailing) && !Integer.valueOf(i).equals(prevIdx)) {
                throw new BizException(ErrorCode.BAD_REQUEST, "枢纽站与酒店起止节点不可调换顺序");
            }
        }

        for (int i = 0; i < request.getItemIds().size(); i++) {
            PlanItem it = byId.get(request.getItemIds().get(i));
            it.setSeq(i + 1);
            planItemMapper.updateById(it);
        }
        return convert.toDayVO(day, listDayItems(day.getId()));
    }

    private boolean isLeadingBoundaryAnchor(PlanItem item) {
        if (item == null || item.getTitle() == null) return false;
        String title = item.getTitle().trim();
        if ("ANCHOR".equalsIgnoreCase(item.getPoiType()) && title.startsWith("抵达")) {
            return true;
        }
        return "HOTEL".equalsIgnoreCase(item.getType())
                && (title.startsWith("入住") || title.startsWith("出发") || title.startsWith("退房出发"));
    }

    private boolean isTrailingBoundaryAnchor(PlanItem item) {
        if (item == null || item.getTitle() == null) return false;
        String title = item.getTitle().trim();
        if ("ANCHOR".equalsIgnoreCase(item.getPoiType()) && title.startsWith("前往")) {
            return true;
        }
        return "HOTEL".equalsIgnoreCase(item.getType()) && title.startsWith("返回");
    }

    private int findLeadingAnchorEndIndex(List<PlanItem> existing) {
        int idx = 0;
        while (idx < existing.size() && isLeadingBoundaryAnchor(existing.get(idx))) {
            idx++;
        }
        return idx;
    }

    private int findTrailingAnchorStartIndex(List<PlanItem> existing, int minIndex) {
        int idx = existing.size();
        while (idx > minIndex && isTrailingBoundaryAnchor(existing.get(idx - 1))) {
            idx--;
        }
        return idx;
    }

    private int resolveChronologicalInsertIndex(List<PlanItem> existing, int firstEditableIdx,
                                                int trailingAnchorStartIdx, String newStartsAt) {
        int newMin = parseClockOrDefault(newStartsAt, 15 * 60);
        for (int i = firstEditableIdx; i < trailingAnchorStartIdx; i++) {
            int curMin = parseClockOrDefault(existing.get(i).getStartsAt(), 23 * 60 + 59);
            if (newMin < curMin) {
                return i;
            }
        }
        return trailingAnchorStartIdx;
    }

    private int parseClockOrDefault(String clock, int fallback) {
        if (clock == null || !clock.contains(":")) return fallback;
        try {
            String[] p = clock.trim().split(":");
            return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
        } catch (Exception ex) {
            return fallback;
        }
    }

    private CityGuideVO hydrateGuide(Long tripId, Long versionId, CityStop stop) {
        List<DayPlan> days = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, versionId)
                .eq(DayPlan::getNodeKey, stop.getNodeKey())
                .orderByAsc(DayPlan::getDayIndex));

        Map<Long, List<PlanItem>> itemsByDay = new HashMap<>();
        for (DayPlan day : days) {
            itemsByDay.put(day.getId(), listDayItems(day.getId()));
        }

        List<HotelZone> zones = hotelZoneMapper.selectList(new LambdaQueryWrapper<HotelZone>()
                .eq(HotelZone::getTripVersionId, versionId)
                .eq(HotelZone::getNodeKey, stop.getNodeKey()));

        return convert.toGuideVO(tripId, stop, days, itemsByDay, zones);
    }

    @Transactional
    public CityGuideVO setCustomHotel(Long ownerId, Long tripId, String nodeKey,
                                      String hotelName, Double latitude, Double longitude) {
        TripContext ctx = requireStopContext(ownerId, tripId, nodeKey);
        ctx.stop.setCustomHotelName(hotelName.trim());
        ctx.stop.setCustomHotelLat(latitude != null ? latitude : ctx.stop.getLatitude());
        ctx.stop.setCustomHotelLng(longitude != null ? longitude : ctx.stop.getLongitude());
        cityStopMapper.updateById(ctx.stop);
        return generateCityGuide(ownerId, tripId, nodeKey, "MODERATE");
    }

    @Transactional
    public PlanItemVO swapPlanItem(Long ownerId, Long tripId, Long itemId,
                                   String newTitle, String newType, String notes,
                                   Double latitude, Double longitude, boolean rainyIndoor) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        PlanItem item = requireOwnedItem(ver.getId(), itemId);
        DayPlan day = requireDayPlan(ver.getId(), item.getDayPlanId());
        CityStop stop = cityStopMapper.selectOne(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .eq(CityStop::getNodeKey, day.getNodeKey()));

        if (newTitle != null && !newTitle.isBlank()) {
            item.setTitle(newTitle.trim());
            if (newType != null && !newType.isBlank()) {
                item.setType(normalizeType(newType));
            }
            if (notes != null) {
                item.setNotes(notes);
            }
            if (latitude != null && longitude != null) {
                item.setLatitude(latitude);
                item.setLongitude(longitude);
            }
        } else if (rainyIndoor && stop != null) {
            // Rainy-day Plan B: pick an indoor museum/mall/cultural venue via live MapGateway
            List<PlaceCandidate> indoor = mapGateway.searchPlaces(stop.getDisplayName() + "博物馆");
            if (!indoor.isEmpty()) {
                PlaceCandidate pick = indoor.get(0);
                item.setTitle(pick.getName());
                item.setType("SPOT");
                item.setNotes("雨天室内 Plan B 替代推荐");
                if (pick.getLatitude() != 0.0 && pick.getLongitude() != 0.0) {
                    item.setLatitude(pick.getLatitude());
                    item.setLongitude(pick.getLongitude());
                }
            } else {
                item.setTitle(stop.getDisplayName() + "博物馆（雨天室内备选）");
                item.setNotes("雨天自动切换室内文化体验");
            }
        }
        planItemMapper.updateById(item);
        return convert.toItemVO(item);
    }

    @Transactional
    public CityGuideVO postponePlanItem(Long ownerId, Long tripId, Long itemId) {
        return updatePlanItemStatus(ownerId, tripId, itemId, "POSTPONED", "MANUAL");
    }

    @Transactional
    public CityGuideVO updatePlanItemStatus(Long ownerId, Long tripId, Long itemId,
                                            String rawStatus, String rawVisitSource) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        PlanItem item = requireOwnedItem(ver.getId(), itemId);
        DayPlan currentDay = requireDayPlan(ver.getId(), item.getDayPlanId());
        String status = rawStatus == null ? "PENDING" : rawStatus.trim().toUpperCase(Locale.ROOT);
        String source = (rawVisitSource == null || rawVisitSource.isBlank())
                ? "MANUAL" : rawVisitSource.trim().toUpperCase(Locale.ROOT);

        switch (status) {
            case "VISITED" -> {
                item.setStatus("VISITED");
                item.setVisitedAt(java.time.Instant.now());
                item.setVisitSource(source);
                item.setPostponedToDay(null);
                item.setLocked(true);
                planItemMapper.updateById(item);
            }
            case "SKIPPED" -> {
                item.setStatus("SKIPPED");
                item.setVisitedAt(null);
                item.setVisitSource(null);
                item.setPostponedToDay(null);
                planItemMapper.updateById(item);
            }
            case "PENDING" -> {
                item.setStatus("PENDING");
                item.setVisitedAt(null);
                item.setVisitSource(null);
                item.setPostponedToDay(null);
                item.setLocked(false);
                planItemMapper.updateById(item);
            }
            case "POSTPONED" -> {
                List<DayPlan> futureDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                        .eq(DayPlan::getTripVersionId, ver.getId())
                        .eq(DayPlan::getNodeKey, currentDay.getNodeKey())
                        .gt(DayPlan::getDayIndex, currentDay.getDayIndex())
                        .orderByAsc(DayPlan::getDayIndex));
                if (futureDays.isEmpty()) {
                    throw new BizException(ErrorCode.BAD_REQUEST, "已是该城市最后一天，无法顺延");
                }
                DayPlan targetDay = chooseBestFutureDayForSpot(item, futureDays);
                // Keep original item in-place as POSTPONED trace so user sees what was deferred
                item.setStatus("POSTPONED");
                item.setPostponedToDay(targetDay.getDayIndex());
                item.setVisitedAt(null);
                item.setVisitSource(null);
                planItemMapper.updateById(item);

                // Insert a fresh PENDING copy into the geographically closest future day (if not already present)
                List<PlanItem> targetItems = listDayItems(targetDay.getId());
                String normTitle = normalizeItemTitle(item.getTitle());
                boolean alreadyInTarget = targetItems.stream()
                        .filter(it -> !"POSTPONED".equalsIgnoreCase(it.getStatus()) && !"SKIPPED".equalsIgnoreCase(it.getStatus()))
                        .anyMatch(it -> normalizeItemTitle(it.getTitle()).equals(normTitle));
                if (!alreadyInTarget) {
                    int firstEditableIdx = findLeadingAnchorEndIndex(targetItems);
                    int trailingStartIdx = findTrailingAnchorStartIndex(targetItems, firstEditableIdx);
                    String targetStart = resolvePostponedStartClock(item.getStartsAt());
                    int insertIdx = resolveChronologicalInsertIndex(targetItems, firstEditableIdx, trailingStartIdx, targetStart);

                    PlanItem copy = new PlanItem();
                    copy.setId(IdGenerator.nextId());
                    copy.setDayPlanId(targetDay.getId());
                    copy.setItemKey("it_" + copy.getId());
                    copy.setSeq(insertIdx + 1);
                    copy.setType(item.getType());
                    copy.setPoiType(item.getPoiType());
                    copy.setTitle(item.getTitle());
                    copy.setPlaceRef(item.getPlaceRef());
                    copy.setStartsAt(targetStart);
                    copy.setEndsAt(item.getEndsAt());
                    copy.setDurationMin(item.getDurationMin());
                    copy.setTicketInfo(item.getTicketInfo());
                    copy.setOpenHoursStatus(item.getOpenHoursStatus());
                    copy.setNotes(item.getNotes());
                    copy.setTagsJson(item.getTagsJson());
                    copy.setLatitude(item.getLatitude());
                    copy.setLongitude(item.getLongitude());
                    copy.setLocked(true);
                    copy.setOptionalItem(false);
                    copy.setStatus("PENDING");
                    planItemMapper.insert(copy);

                    List<PlanItem> updatedTarget = new ArrayList<>(targetItems);
                    updatedTarget.add(insertIdx, copy);
                    for (int i = 0; i < updatedTarget.size(); i++) {
                        PlanItem cur = updatedTarget.get(i);
                        cur.setSeq(i + 1);
                        planItemMapper.updateById(cur);
                    }
                }
            }
            default -> throw new BizException(ErrorCode.BAD_REQUEST, "不支持的行程项状态: " + status);
        }

        CityStop stop = cityStopMapper.selectOne(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .eq(CityStop::getNodeKey, currentDay.getNodeKey()));
        return hydrateGuide(tripId, ver.getId(), stop);
    }

    private DayPlan chooseBestFutureDayForSpot(PlanItem spot, List<DayPlan> futureDays) {
        if (futureDays.size() == 1 || spot.getLatitude() == null || spot.getLongitude() == null) {
            return futureDays.get(0);
        }
        DayPlan best = futureDays.get(0);
        double bestCost = Double.MAX_VALUE;
        for (DayPlan d : futureDays) {
            List<PlanItem> existingSpots = listDayItems(d.getId()).stream()
                    .filter(it -> !"HOTEL".equalsIgnoreCase(it.getType()) && !"ANCHOR".equalsIgnoreCase(it.getPoiType()))
                    .filter(it -> !"SKIPPED".equalsIgnoreCase(it.getStatus()) && !"POSTPONED".equalsIgnoreCase(it.getStatus()))
                    .toList();
            double avgDistKm = 6.0;
            List<PlanItem> geoSpots = existingSpots.stream()
                    .filter(it -> it.getLatitude() != null && it.getLongitude() != null)
                    .toList();
            if (!geoSpots.isEmpty()) {
                double sumLat = geoSpots.stream().mapToDouble(PlanItem::getLatitude).sum() / geoSpots.size();
                double sumLng = geoSpots.stream().mapToDouble(PlanItem::getLongitude).sum() / geoSpots.size();
                avgDistKm = com.qinglv.trip.itinerary.service.scoring.PoiRoleClassifier.haversineKm(
                        spot.getLatitude(), spot.getLongitude(), sumLat, sumLng);
            }
            // Prefer geographically close day while penalizing already-packed days (>3 spots)
            double loadPenalty = Math.max(0, existingSpots.size() - 2) * 8.0;
            double totalCost = avgDistKm + loadPenalty;
            if (totalCost < bestCost) {
                bestCost = totalCost;
                best = d;
            }
        }
        return best;
    }

    private String resolvePostponedStartClock(String origStart) {
        if (origStart != null && origStart.contains(":")) {
            int mins = parseClockMinutes(origStart, 10 * 60 + 30);
            if (mins >= 17 * 60) return "18:30";
            if (mins >= 13 * 60) return "14:00";
        }
        return "10:00";
    }

    private int parseClockMinutes(String clock, int fallback) {
        try {
            String[] p = clock.trim().split(":");
            if (p.length >= 2) {
                return Integer.parseInt(p[0]) * 60 + Integer.parseInt(p[1]);
            }
        } catch (Exception ignored) {
        }
        return fallback;
    }

    @Transactional
    public void updateLegBooking(Long ownerId, Long tripId, String legKey,
                                 String carrierNo, java.math.BigDecimal actualPrice,
                                 String departureTime, String arrivalTime) {
        TripVersion ver = requireCurrentVersion(ownerId, tripId);
        TransportLeg leg = transportLegMapper.selectOne(new LambdaQueryWrapper<TransportLeg>()
                .eq(TransportLeg::getTripVersionId, ver.getId())
                .eq(TransportLeg::getLegKey, legKey)
                .last("LIMIT 1"));
        if (leg == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "交通分段不存在");
        }
        boolean timeChanged = false;
        if (carrierNo != null) leg.setActualCarrierNo(carrierNo.trim());
        if (actualPrice != null) leg.setActualPrice(actualPrice);
        if (departureTime != null && !departureTime.isBlank()) {
            leg.setDepartureTime(departureTime.trim());
            timeChanged = true;
        }
        if (arrivalTime != null && !arrivalTime.isBlank()) {
            leg.setArrivalTime(arrivalTime.trim());
            timeChanged = true;
        }
        transportLegMapper.updateById(leg);

        // If arrival/departure times changed and the adjacent city stop already had a guide generated,
        // automatically re-plan unlocked items to align with the real ticket window (preserving locked items).
        if (timeChanged) {
            for (String affectedNodeKey : List.of(leg.getFromNodeKey(), leg.getToNodeKey())) {
                if (affectedNodeKey == null || affectedNodeKey.isBlank()) continue;
                Long existingDayCount = dayPlanMapper.selectCount(new LambdaQueryWrapper<DayPlan>()
                        .eq(DayPlan::getTripVersionId, ver.getId())
                        .eq(DayPlan::getNodeKey, affectedNodeKey));
                if (existingDayCount != null && existingDayCount > 0) {
                    generateCityGuide(ownerId, tripId, affectedNodeKey, "MODERATE");
                }
            }
        }
    }

    private Set<String> parseTravelerTags(String json) {
        if (json == null || json.isBlank()) return Set.of();
        try {
            List<String> list = jsonCodec.fromJson(json, new TypeReference<>() {});
            return list == null ? Set.of() : new java.util.HashSet<>(list);
        } catch (Exception ignored) {
            return Set.of();
        }
    }

    private record UserDailySchedule(String preset, String startTime, String endTime) {}

    private UserDailySchedule resolveUserDailySchedule(Long ownerId) {
        if (ownerId == null) {
            return new UserDailySchedule("STANDARD", "09:00", "21:30");
        }
        try {
            List<UserDailySchedule> prefRows = jdbcTemplate.query(
                    "SELECT schedule_preset, daily_start_time, daily_end_time FROM user_preference WHERE user_id = ?",
                    (rs, rowNum) -> new UserDailySchedule(
                            rs.getString(1) != null ? rs.getString(1).trim().toUpperCase(Locale.ROOT) : "STANDARD",
                            rs.getString(2) != null ? rs.getString(2).trim() : "09:00",
                            rs.getString(3) != null ? rs.getString(3).trim() : "21:30"),
                    ownerId);
            if (!prefRows.isEmpty()) {
                return prefRows.get(0);
            }
        } catch (Exception ignored) {
        }
        try {
            List<String> rows = jdbcTemplate.query(
                    "SELECT departure_habit FROM sys_user WHERE id = ?",
                    (rs, rowNum) -> rs.getString(1),
                    ownerId);
            if (!rows.isEmpty() && rows.get(0) != null && !rows.get(0).isBlank()) {
                String h = rows.get(0).trim().toUpperCase(Locale.ROOT);
                return switch (h) {
                    case "EARLY", "EARLY_BIRD" -> new UserDailySchedule("EARLY_BIRD", "08:00", "21:00");
                    case "LATE", "LATE_OWL" -> new UserDailySchedule("LATE_OWL", "10:30", "22:30");
                    default -> new UserDailySchedule("STANDARD", "09:00", "21:30");
                };
            }
        } catch (Exception ignored) {
        }
        return new UserDailySchedule("STANDARD", "09:00", "21:30");
    }

    private Set<String> collectExcludedSpotTitles(Long versionId, String nodeKey) {
        List<DayPlan> oldDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, versionId)
                .eq(DayPlan::getNodeKey, nodeKey));
        if (oldDays.isEmpty()) {
            return Set.of();
        }
        Set<String> excluded = new java.util.HashSet<>();
        for (DayPlan d : oldDays) {
            for (PlanItem it : listDayItems(d.getId())) {
                if ("HOTEL".equalsIgnoreCase(it.getType()) || "ANCHOR".equalsIgnoreCase(it.getPoiType())) continue;
                String st = it.getStatus() == null ? "PENDING" : it.getStatus().toUpperCase(Locale.ROOT);
                if ("VISITED".equals(st) || "SKIPPED".equals(st)) {
                    excluded.add(normalizeItemTitle(it.getTitle()));
                }
            }
        }
        return excluded;
    }

    private Map<Integer, List<PlanItem>> collectLockedItemsByDayIndex(Long versionId, String nodeKey) {
        List<DayPlan> oldDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, versionId)
                .eq(DayPlan::getNodeKey, nodeKey)
                .orderByAsc(DayPlan::getDayIndex));
        if (oldDays.isEmpty()) {
            return Map.of();
        }
        Map<Integer, List<PlanItem>> result = new HashMap<>();
        for (DayPlan d : oldDays) {
            List<PlanItem> lockedItems = listDayItems(d.getId()).stream()
                    .filter(it -> Boolean.TRUE.equals(it.getLocked()) || "VISITED".equalsIgnoreCase(it.getStatus()))
                    .filter(it -> !"HOTEL".equalsIgnoreCase(it.getType()))
                    .filter(it -> !"ANCHOR".equalsIgnoreCase(it.getPoiType()))
                    .toList();
            if (!lockedItems.isEmpty()) {
                result.put(d.getDayIndex(), new ArrayList<>(lockedItems));
            }
        }
        return result;
    }

    private String normalizeItemTitle(String raw) {
        if (raw == null) return "";
        return raw.trim()
                .replace("（", "(")
                .replace("）", ")")
                .replaceAll("\\s+", "")
                .toLowerCase(Locale.ROOT);
    }

    private void removeDuplicateFromOtherDays(Long versionId, String nodeKey, Long targetDayId, String rawTitle) {
        String normTitle = normalizeItemTitle(rawTitle);
        if (normTitle.isEmpty()) {
            return;
        }
        List<DayPlan> cityDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, versionId)
                .eq(DayPlan::getNodeKey, nodeKey));
        for (DayPlan otherDay : cityDays) {
            if (otherDay.getId().equals(targetDayId)) {
                continue;
            }
            List<PlanItem> otherItems = listDayItems(otherDay.getId());
            boolean removed = false;
            for (PlanItem it : otherItems) {
                if ("HOTEL".equalsIgnoreCase(it.getType()) || "ANCHOR".equalsIgnoreCase(it.getPoiType())) continue;
                if (normTitle.equals(normalizeItemTitle(it.getTitle()))) {
                    if (Boolean.TRUE.equals(it.getLocked())) {
                        throw new BizException(ErrorCode.BOOKING_LOCKED, "该地点已在第" + otherDay.getDayIndex() + "天锁定，无需重复添加");
                    }
                    planItemMapper.deleteById(it.getId());
                    removed = true;
                }
            }
            if (removed) {
                List<PlanItem> remaining = listDayItems(otherDay.getId());
                for (int i = 0; i < remaining.size(); i++) {
                    PlanItem it = remaining.get(i);
                    if (!Integer.valueOf(i + 1).equals(it.getSeq())) {
                        it.setSeq(i + 1);
                        planItemMapper.updateById(it);
                    }
                }
            }
        }
    }

    private void clearExistingCityPlan(Long versionId, String nodeKey) {
        List<DayPlan> oldDays = dayPlanMapper.selectList(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, versionId)
                .eq(DayPlan::getNodeKey, nodeKey));
        for (DayPlan d : oldDays) {
            planItemMapper.delete(new LambdaQueryWrapper<PlanItem>().eq(PlanItem::getDayPlanId, d.getId()));
        }
        dayPlanMapper.delete(new LambdaQueryWrapper<DayPlan>()
                .eq(DayPlan::getTripVersionId, versionId)
                .eq(DayPlan::getNodeKey, nodeKey));
        hotelZoneMapper.delete(new LambdaQueryWrapper<HotelZone>()
                .eq(HotelZone::getTripVersionId, versionId)
                .eq(HotelZone::getNodeKey, nodeKey));
    }

    private List<PlanItem> listDayItems(Long dayPlanId) {
        return planItemMapper.selectList(new LambdaQueryWrapper<PlanItem>()
                .eq(PlanItem::getDayPlanId, dayPlanId)
                .orderByAsc(PlanItem::getSeq));
    }

    private TripContext requireStopContext(Long ownerId, Long tripId, String nodeKey) {
        Trip trip = requireOwnedTrip(ownerId, tripId);
        TripVersion ver = requireVersion(trip);
        List<CityStop> stops = cityStopMapper.selectList(new LambdaQueryWrapper<CityStop>()
                .eq(CityStop::getTripVersionId, ver.getId())
                .orderByAsc(CityStop::getSeq));
        CityStop target = stops.stream()
                .filter(s -> nodeKey.equals(s.getNodeKey()))
                .findFirst()
                .orElseThrow(() -> new BizException(ErrorCode.NOT_FOUND, "城市节点不存在：" + nodeKey));
        return new TripContext(trip, ver, target, stops);
    }

    private TripVersion requireCurrentVersion(Long ownerId, Long tripId) {
        return requireVersion(requireOwnedTrip(ownerId, tripId));
    }

    private Trip requireOwnedTrip(Long ownerId, Long tripId) {
        Trip trip = tripMapper.selectById(tripId);
        if (trip == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程不存在");
        }
        if (!trip.getOwnerId().equals(ownerId)) {
            throw new BizException(ErrorCode.FORBIDDEN);
        }
        return trip;
    }

    private TripVersion requireVersion(Trip trip) {
        TripVersion ver = versionMapper.selectOne(new LambdaQueryWrapper<TripVersion>()
                .eq(TripVersion::getTripId, trip.getId())
                .eq(TripVersion::getVersionNo, trip.getCurrentVersion()));
        if (ver == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程版本不存在");
        }
        return ver;
    }

    private DayPlan requireDayPlan(Long versionId, Long dayPlanId) {
        DayPlan day = dayPlanMapper.selectById(dayPlanId);
        if (day == null || !versionId.equals(day.getTripVersionId())) {
            throw new BizException(ErrorCode.NOT_FOUND, "日程不存在");
        }
        return day;
    }

    private PlanItem requireOwnedItem(Long versionId, Long itemId) {
        PlanItem item = planItemMapper.selectById(itemId);
        if (item == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "行程项不存在");
        }
        requireDayPlan(versionId, item.getDayPlanId());
        return item;
    }

    private List<String> parseHighlights(String json) {
        if (json == null || json.isBlank()) {
            return Collections.emptyList();
        }
        return jsonCodec.fromJson(json, new TypeReference<>() {});
    }

    private LocalDate resolveArrivalDate(Trip trip, List<CityStop> stops, CityStop target) {
        if (trip.getStartDate() == null) {
            return null;
        }
        int offsetDays = 0;
        for (CityStop s : stops) {
            if (s.getNodeKey().equals(target.getNodeKey())) {
                break;
            }
            offsetDays += s.getStayNights() == null ? 0 : s.getStayNights();
        }
        return trip.getStartDate().plusDays(offsetDays);
    }

    private String normalizeType(String raw) {
        if (raw == null) {
            return "SPOT";
        }
        return switch (raw.trim().toUpperCase()) {
            case "FOOD", "REST", "HOTEL" -> raw.trim().toUpperCase();
            default -> "SPOT";
        };
    }

    private record TripContext(Trip trip, TripVersion version, CityStop stop, List<CityStop> allStops) {
    }
}
